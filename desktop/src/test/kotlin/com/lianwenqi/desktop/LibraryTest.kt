package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.newId
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun reopenKeepsDeviceAndBookIdentitiesAndSeparateBackups() {
        val root = temp.newFolder().toPath()
        val a = newBook("风", "第一稿🌙")
        val b = a.copy(intro = "第二稿")
        val c = b.copy(title = "云")
        val peer = Library.open(root).use { lib ->
            assertThrows(IllegalStateException::class.java) { Library.open(root) }
            lib.save(a, null)
            lib.save(b)
            lib.save(c, b, sync = true)
            lib.save(c)
            lib.desktopId
        }
        Library.open(root).use { lib ->
            assertEquals(peer, lib.desktopId)
            assertEquals(listOf(c), lib.shelf())
            fun backup(which: String) = Json.decodeFromString<BookDraft>(Files.readString(root.resolve("backups/${a.id}.$which.json")))
            assertEquals(a, backup("previous"))
            assertEquals(b, backup("before-sync"))
        }
    }

    @Test fun receivingNeverOverwritesAnExistingBookOrADamagedFile() {
        val root = temp.newFolder().toPath()
        val a = newBook("同名", "原稿")
        val b = newBook("同名", "另一份")
        Library.open(root).use { lib ->
            lib.save(a, null)
            lib.save(b, null)
            assertEquals(2, lib.shelf().size)
            assertThrows(IllegalStateException::class.java) { lib.save(a, null, true) }
            assertThrows(IllegalStateException::class.java) { lib.save(a.copy(chapters = emptyList()), a, true) }
            lib.save(a.copy(title = "本机改名"))
            assertThrows(IllegalStateException::class.java) { lib.save(a, a, true) }
        }
        val path = root.resolve("books/${a.id}.json")
        Files.writeString(path, "损坏")
        Library.open(root).use { lib ->
            assertEquals(b, lib.shelf().single())
            assertEquals(listOf(path.fileName.toString()), lib.unreadable)
            assertThrows(IllegalStateException::class.java) { lib.save(a, null, true) }
            assertEquals("损坏", Files.readString(path))
        }
    }

    @Test(timeout = 15_000) fun stalePreviewCannotOverwriteNewerDesktopText() {
        val root = temp.newFolder().toPath()
        val original = newBook("江畔", "共同版本")
        fun revise(content: String) = original.copy(chapters = listOf(original.chapters.single().copy(content = content)))
        val newer = revise("电脑在预览后保存的内容")
        Library.open(root).use { lib ->
            lib.save(original)
            com.lianwenqi.sync.LanHost(java.net.InetAddress.getByName("127.0.0.1")).use { host ->
                val served = java.util.concurrent.CompletableFuture.supplyAsync {
                    runCatching { host.serve(lib.desktopId, original) { lib.save(it, original, sync = true) } }
                }
                com.lianwenqi.sync.LanConnection().use { phone ->
                    assertEquals(original, phone.preview(host.endpoint, host.code).draft)
                    lib.save(newer)
                    assertThrows(IllegalStateException::class.java) { phone.submit(revise("手机改稿")) }
                }
                assertTrue(served.get(5, java.util.concurrent.TimeUnit.SECONDS).exceptionOrNull() is IllegalStateException)
            }
        }
        Library.open(root).use { assertEquals(newer, it.shelf().single()) }
    }

    @Test fun externalChangesAreNotReplacedByAutosave() {
        val root = temp.newFolder().toPath()
        val book = newBook("初稿")
        Library.open(root).use { lib ->
            lib.save(book)
            val file = root.resolve("books/${book.id}.json")
            val changed = Files.readString(file).replace("初稿", "外部修改")
            Files.writeString(file, changed)
            assertThrows(IllegalStateException::class.java) { lib.save(book.copy(title = "覆盖")) }
            assertEquals(changed, Files.readString(file))
        }
    }

    @Test fun exportIncludesAllVolumesAndUnassignedChaptersWithoutSummaries() {
        val a = newBook("星河", "第一段")
        val full = a.copy(chapters = a.chapters + DraftChapter(title = "附录", summary = "勿导出", content = "结尾"))
        val text = full.asText()
        assertTrue(text.indexOf("第1卷") in 0 until text.indexOf("第一段"))
        assertTrue(text.indexOf("附录") in 0 until text.indexOf("结尾"))
        assertFalse(text.contains("勿导出"))
    }

    @Test fun providerRequestsUseOnlyTheExplicitPromptAndParseAllWireFormats() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val received = java.util.concurrent.LinkedBlockingQueue<String>()
        server.createContext("/v1/") { exchange ->
            received.add(exchange.requestBody.bufferedReader().use { it.readText() })
            val result = when (exchange.requestURI.path) {
                "/v1/chat/completions" -> """{"choices":[{"message":{"content":"回复甲"}}]}"""
                "/v1/responses" -> """{"output":[{"content":[{"type":"output_text","text":"回复乙"}]}]}"""
                "/v1/messages" -> """{"content":[{"type":"text","text":"回复丙"}]}"""
                else -> "{}"
            }.toByteArray()
            exchange.sendResponseHeaders(200, result.size.toLong())
            exchange.responseBody.use { it.write(result) }
        }
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            for (api in Api.entries) {
                val prompt = "输入 ${newId()}"
                val request = api.request("http://127.0.0.1:${server.address.port}/v1/", "local", "", prompt)
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                val body = Json.parseToJsonElement(received.remove()).jsonObject
                val input = if (api == Api.Responses) body.getValue("input")
                    else body.getValue("messages").jsonArray.single().jsonObject.getValue("content")
                assertEquals(prompt, input.jsonPrimitive.content)
                val expected = when (api) {
                    Api.Chat -> "回复甲"
                    Api.Responses -> "回复乙"
                    Api.Anthropic -> "回复丙"
                }
                assertEquals(expected, api.extract(response.body()))
                assertFalse(request.headers().firstValue("Authorization").isPresent)
                assertThrows(IllegalArgumentException::class.java) { api.url("http://example.invalid/v1") }
            }
        } finally { server.stop(0) }
    }
}
