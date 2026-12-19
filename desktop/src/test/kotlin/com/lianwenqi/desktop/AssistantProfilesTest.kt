package com.lianwenqi.desktop

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssistantProfilesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun profileBindingSelectsProviderAndUsesOnlyItsSessionCredential() {
        val root = temp.newFolder().toPath()
        val store = AssistantModelProfiles(root)
        val first = AssistantModelProfile(provider = "甲供应商", label = "写作", base = "https://first.example/v1", model = "shared")
        val second = AssistantModelProfile(provider = "乙供应商", label = "思考", base = "https://second.example/v1", model = "shared", api = Api.Responses.name)
        store.save(first); store.save(second)
        val config = SessionModel()
        config.applyModelProfile(root, first, "first-session-secret")
        val configured = resolveAssistantModel(root, first.bindingName, config)
        assertEquals(first.base, configured.base)
        assertEquals("first-session-secret", configured.key)
        val other = resolveAssistantModel(root, second.bindingName, config)
        assertEquals(second.base, other.base)
        assertEquals(Api.Responses, other.api)
        assertEquals("", other.key)
        config.applyModelProfile(root, second, "second-session-secret")
        assertEquals("first-session-secret", resolveAssistantModel(root, first.bindingName, config).key)
        assertEquals("second-session-secret", resolveAssistantModel(root, "", config).key)
        val saved = Files.readString(root.resolve("model-profiles.json"))
        assertFalse(saved.contains("secret"))
        assertFalse(saved.contains("key"))
        assertFalse(configured.toString().contains("first-session-secret"))
    }

    @Test fun renamedBindingsAndUniqueLegacyModelNamesResolveWithoutChangingDefault() {
        val root = temp.newFolder().toPath()
        val store = AssistantModelProfiles(root)
        val profile = AssistantModelProfile(provider = "本地", label = "原配置", base = "http://localhost:1234/v1", model = "local-model")
        store.save(profile)
        val config = SessionModel()
        store.save(profile.copy(label = "改名"))
        assertEquals(profile.model, resolveAssistantModel(root, profile.bindingName, config).model)
        assertEquals(profile.model, resolveAssistantModel(root, "local-model", config).model)
        assertEquals("", config.name)
        assertThrows(IllegalArgumentException::class.java) { resolveAssistantModel(root, "已移除 · 配置", config) }
    }

    @Test fun ambiguousLegacyNamesAndConcurrentEditsAreRejected() {
        val root = temp.newFolder().toPath()
        val store = AssistantModelProfiles(root)
        val first = AssistantModelProfile(provider = "甲", label = "模型", base = "https://first.example/v1", model = "shared")
        val second = first.copy(id = java.util.UUID.randomUUID().toString(), provider = "乙", base = "https://second.example/v1")
        store.save(first); store.save(second)
        assertThrows(IllegalArgumentException::class.java) { resolveAssistantModel(root, "shared", SessionModel()) }
        val stale = AssistantModelProfiles(root)
        store.remove(first.id)
        assertThrows(IllegalArgumentException::class.java) { stale.save(second.copy(label = "新名")) }
        assertEquals(listOf(second.id), AssistantModelProfiles(root).profiles.map { it.id })
    }
}
