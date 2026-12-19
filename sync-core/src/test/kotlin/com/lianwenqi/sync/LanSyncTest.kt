package com.lianwenqi.sync

import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class LanSyncTest {
    private val pc = newId()
    private val v = DraftVolume(title = "起")
    private val a = DraftChapter(volumeId = v.id, title = "风", content = "春日🌙", summary = "第一幕")
    private val b = DraftChapter(title = "雨", content = "旧稿", order = 1)
    private val original = BookDraft(title = "云外", volumes = listOf(v), chapters = listOf(a, b),
        outlines = listOf(DraftOutline(category = "旧闻", title = "习俗", content = "节日", pinned = true)))

    @Test fun independentEditsMergeAndMissingEntriesComeBack() {
        val added = DraftChapter(title = "花", order = 2)
        val phone = original.copy(chapters = listOf(a.copy(summary = "手机"), added), outlines = emptyList())
        val desktop = original.copy(intro = "简介", chapters = listOf(b.copy(content = "电脑"), a))
        val plan = MergePlan(phone, desktop, original.fingerprints())
        assertEquals(2, plan.toDesktop)
        assertEquals(3, plan.toPhone)
        val result = plan.resolve()
        assertEquals(listOf(a.copy(summary = "手机"), b.copy(content = "电脑"), added), result.chapters)
        assertEquals(original.outlines, result.outlines)
        assertEquals(desktop.intro, result.intro)
        val repeat = MergePlan(result, result, result.fingerprints())
        assertEquals(0, repeat.toDesktop + repeat.toPhone + repeat.conflicts.size)
        assertEquals(result, repeat.resolve())
    }

    @Test fun simultaneousEditsRequireExplicitChoiceEvenWithNoBaseline() {
        val phone = original.copy(title = "甲", chapters = listOf(a.copy(content = "手机"), b))
        val desk = original.copy(title = "乙", chapters = listOf(a.copy(content = "电脑"), b))
        for (base in listOf(original.fingerprints(), emptyMap())) {
            val plan = MergePlan(phone, desk, base)
            assertEquals(2, plan.conflicts.size)
            assertThrows(IllegalArgumentException::class.java) { plan.resolve(mapOf(a.id to MergePlan.Keep.PHONE)) }
            assertEquals(phone.copy(title = "乙"), plan.resolve(mapOf(a.id to MergePlan.Keep.PHONE, original.id to MergePlan.Keep.DESKTOP)))
        }
    }

    @Test fun primaryOnlyResolvesConflicts() {
        val phone = original.copy(title = "甲", chapters = listOf(a.copy(summary = "手机"), b))
        val desk = original.copy(title = "乙", chapters = listOf(a, b.copy(content = "电脑")))
        val plan = MergePlan(phone, desk, original.fingerprints())
        assertTrue(plan.defaults(null).isEmpty())
        for (side in MergePlan.Keep.entries) {
            val result = plan.resolve(plan.defaults(side))
            assertEquals(if (side == MergePlan.Keep.PHONE) "甲" else "乙", result.title)
            assertEquals(listOf(phone.chapters.first(), desk.chapters.last()), result.chapters)
        }
    }

    @Test fun discoverOnlyActiveSession() {
        val local = InetAddress.getByName("127.0.0.1")
        LanDiscovery.advertise(local, 12345, "书房 PC").use {
            assertEquals(listOf(LanPeer("书房 PC", "127.0.0.1:12345")), LanDiscovery.search(local))
        }
        assertNull(LanDiscovery.parse("LWL-HERE/3 old 12345 PC", "new", local))
        assertNull(LanDiscovery.parse("LWL-HERE/3 x 0 PC", "x", local))
        assertNull(LanDiscovery.parse("LWL-HERE/3 x 12345 PC", "x", InetAddress.getByName("8.8.8.8")))
    }

    @Test fun rejectUnrelatedOrInvalidDraftsWithoutTruncation() {
        assertThrows(IllegalArgumentException::class.java) { MergePlan(original, original.copy(id = newId()), emptyMap()) }
        assertThrows(IllegalArgumentException::class.java) { MergePlan(null, null, emptyMap()) }
        for (bad in listOf(a.copy(id = v.id), a.copy(volumeId = newId()), a.copy(content = "文".repeat(200_001)))) {
            assertThrows(IllegalArgumentException::class.java) { original.copy(chapters = listOf(bad)).validated() }
        }
        assertEquals(original, MergePlan(null, original, emptyMap()).resolve())
    }

    @Test fun restrictAddressToLiteralLocalIpv4() {
        assertEquals(8751, LanAddress.endpoint("192.168.1.2:8751").port)
        for (bad in listOf("example.org:123", "8.8.8.8:123", "0.0.0.0:1", "10.0.0.1:0", "10.0.0.1:65536", "192.168.1.256:1")) {
            assertThrows(IllegalArgumentException::class.java) { LanAddress.endpoint(bad) }
        }
    }

    private fun host() = LanHost(InetAddress.getByName("127.0.0.1"))

    @Test(timeout = 15_000) fun encryptedRoundTripIncludesBothDirectionsAndLargeUnicodeText() {
        val phone = original.copy(chapters = listOf(a, b.copy(content = "文".repeat(199_998) + "🌕")))
        val desk = original.copy(chapters = listOf(a.copy(summary = "新梗概"), b))
        host().use { host ->
            var stored: BookDraft? = null
            val done = CompletableFuture.supplyAsync { host.serve(pc, desk) { stored = it } }
            LanConnection().use { link ->
                val preview = link.preview(host.endpoint, host.code.lowercase().replace('-', ' '), "随身手机")
                assertEquals("随身手机", host.phoneName)
                assertEquals(LanOffer(pc, desk), preview)
                val merged = MergePlan(phone, preview.draft, original.fingerprints()).resolve()
                link.submit(merged)
                link.acknowledge()
            }
            assertTrue(done.get(5, TimeUnit.SECONDS))
            assertEquals(listOf(desk.chapters.first(), phone.chapters.last()), stored?.chapters)
        }
    }

    @Test(timeout = 15_000) fun wrongCodeCannotReadDraftAndCancellingPreviewDoesNotWrite() {
        host().use { host ->
            val done = CompletableFuture.supplyAsync { runCatching { host.serve(pc, original) { fail("unexpected write") } } }
            val wrong = (if (host.code.first() == 'A') "B" else "A") + host.code.drop(1)
            LanConnection().use { link -> assertThrows(IOException::class.java) { link.preview(host.endpoint, wrong) } }
            LanConnection().use { link -> assertEquals(original, link.preview(host.endpoint, host.code).draft) }
            assertTrue(done.get(5, TimeUnit.SECONDS).exceptionOrNull() is IOException)
        }
    }

    @Test(timeout = 15_000) fun failedDesktopWriteCannotBeAcknowledgedAsSuccess() {
        host().use { host ->
            val done = CompletableFuture.supplyAsync { runCatching { host.serve(pc, null) { error("磁盘已满") } } }
            LanConnection().use { link ->
                assertNull(link.preview(host.endpoint, host.code).draft)
                assertThrows(IllegalStateException::class.java) { link.submit(original) }
            }
            assertEquals("磁盘已满", done.get(5, TimeUnit.SECONDS).exceptionOrNull()?.message)
        }
    }

    @Test(timeout = 15_000) fun missingReceiptIsReportedAndRetryIsIdempotent() {
        host().use { host ->
            var saved: BookDraft? = null
            val done = CompletableFuture.supplyAsync { host.serve(pc, null) { saved = it } }
            LanConnection().use { link ->
                link.preview(host.endpoint, host.code)
                link.submit(original)
            }
            assertFalse(done.get(5, TimeUnit.SECONDS))
            assertEquals(original, saved)
            assertEquals(original, MergePlan(original, saved, emptyMap()).resolve())
        }
    }
}
