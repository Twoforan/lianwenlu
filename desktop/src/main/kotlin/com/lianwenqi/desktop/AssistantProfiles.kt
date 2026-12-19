package com.lianwenqi.desktop

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class AssistantModelProfile(
    val id: String = UUID.randomUUID().toString(),
    val provider: String = "自定义",
    val label: String = "",
    val base: String = "https://api.openai.com/v1",
    val model: String = "",
    val api: String = Api.Chat.name,
    val temperature: Double = 0.8,
    val maxTokens: Int = 4096,
    val aliases: List<String> = emptyList(), val webSearch: Boolean = false,
    val preset: String = "", val historyLimit: Int = 0,
    val accountId: String = "", val contextWindow: Int = 0, val remote: Boolean = false,
    val thinking: Thinking? = null, val personaId: String = "", val unlimitedContext: Boolean = false
) {
    val accountRef get() = accountId.ifEmpty { id }
    val bindingName get() = "$provider · $label"
    override fun toString() = bindingName
    fun validated(): AssistantModelProfile {
        require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) { "模型配置标识无效。" }
        require(provider.isNotBlank() && label.isNotBlank() && model.isNotBlank()) { "请填写供应商、配置名称和模型名称。" }
        require(provider.length <= 100 && label.length <= 300 && model.length <= 200 && base.length <= 2048) { "模型配置文字过长。" }
        val protocol = runCatching { Api.valueOf(api) }.getOrElse { throw IllegalArgumentException("请选择受支持的接口类型。") }
        protocol.url(base)
        require(temperature.isFinite() && temperature in 0.0..2.0 && maxTokens >= 0 && historyLimit >= 0 && contextWindow >= 0) { "请检查温度和最大输出 Token 数。" }
        return this
    }
}

@Serializable
internal data class Vendor(val title: String, val base: String, val api: Api = Api.Chat,
                           val id: String = UUID.randomUUID().toString()) {
    override fun toString() = title
}

@Serializable
internal data class ModelAccount(val vendorId: String, val title: String, val api: Api, val enabled: Boolean = true,
                                 val id: String = UUID.randomUUID().toString(), val protectedValue: String = "") {
    override fun toString() = title
}

internal enum class TemplateType(val title: String) {
    QUICK("快捷提示词"), MODEL("模型提示词"), PERSONA("人格档案");
    override fun toString() = title
}

@Serializable
internal data class AiTemplate(val type: TemplateType, val title: String, val content: String,
                               val id: String = UUID.randomUUID().toString(),
                               val scopes: Set<String> = setOf("聊天", "梗概", "正文", "自动化")) {
    override fun toString() = title
}

@Serializable
internal data class ProfileCatalog(
    val version: Int = 1, val profiles: List<AssistantModelProfile> = emptyList(),
    val vendors: List<Vendor> = emptyList(), val accounts: List<ModelAccount> = emptyList(),
    val templates: List<AiTemplate> = emptyList()
) {
    // Old desktop and LAN records have no credential identity. Never pool their credentials by URL.
    fun normalized(): ProfileCatalog {
        require(version in 1..2) { "模型配置文件版本暂不支持，原文件已保留。" }
        val sources = vendors.toMutableList()
        val slots = accounts.toMutableList()
        require(profiles.size <= 200) { "最多保存 200 个模型配置。" }
        profiles.forEach { profile ->
            profile.validated()
            val slot = slots.find { it.id == profile.accountRef }
            if (slot == null && profile.accountId.isEmpty()) {
                val vendor = sources.find { it.title == profile.provider && it.base == profile.base }
                    ?: Vendor(profile.provider, profile.base, Api.valueOf(profile.api), profile.id).also(sources::add)
                slots.add(ModelAccount(vendor.id, profile.label, Api.valueOf(profile.api), id = profile.id))
            } else {
                require(slot != null && slot.api.name == profile.api && sources.any {
                    it.id == slot.vendorId && it.title == profile.provider && it.base == profile.base
                }) { "模型与密钥的接口不一致。" }
            }
        }
        sources.forEach { require(it.title.isNotBlank() && it.title.length <= 100) { "请填写供应商名称（最多 100 字）。" }; it.api.url(it.base) }
        require(slots.all { slot -> slot.title.isNotBlank() && sources.any { it.id == slot.vendorId } }) { "密钥配置不完整。" }
        require(listOf(sources.map { it.id }, slots.map { it.id }, profiles.map { it.id }, templates.map { it.id }).all {
            it.distinct().size == it.size && it.none(String::isBlank)
        }) { "配置标识重复或缺失。" }
        require(profiles.distinctBy { it.bindingName }.size == profiles.size) { "同一供应商下的显示名称不能重复，请填写不同的显示名称。" }
        require(templates.all { it.title.isNotBlank() && it.content.isNotBlank() } &&
            templates.distinctBy { it.type to it.title }.size == templates.size) { "请填写标题和内容，同类标题不能重复。" }
        return copy(version = 2, vendors = sources, accounts = slots)
    }

    fun account(profile: AssistantModelProfile) = accounts.single { it.id == profile.accountRef }
    fun vendor(account: ModelAccount) = vendors.single { it.id == account.vendorId }

    fun withoutAccounts(ids: Set<String>) = copy(accounts = accounts.filterNot { it.id in ids },
        profiles = profiles.filterNot { it.accountRef in ids })

    fun withWindows(account: ModelAccount, models: List<RemoteModel>): ProfileCatalog {
        val sizes = models.associate { it.id to it.window }
        return copy(profiles = profiles.map {
            if (it.accountRef == account.id && !it.unlimitedContext && it.contextWindow == 0) it.copy(contextWindow = sizes[it.model] ?: 0) else it
        })
    }
}

private const val PROFILE_BYTES = 8 * 1024 * 1024

internal class AssistantModelProfiles(val root: Path) {
    private val format = Json { encodeDefaults = true; prettyPrint = true }
    private val file = root.resolve("model-profiles.json")
    private var snapshot = read()
    var catalog = (snapshot?.let { Json.decodeFromString<ProfileCatalog>(it) } ?: ProfileCatalog()).normalized()
        private set
    val profiles get() = catalog.profiles

    private fun read(): String? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        require(Files.isRegularFile(file, NOFOLLOW_LINKS)) { "模型配置文件不可读，原文件已保留。" }
        require(Files.size(file) <= PROFILE_BYTES) { "模型配置文件过大，原文件已保留。" }
        return Files.readString(file)
    }

    fun save(profile: AssistantModelProfile) = write(catalog.copy(profiles = profiles.filterNot { it.id == profile.id } + profile))
    fun remove(id: String) = write(catalog.copy(profiles = profiles.filterNot { it.id == id }))

    fun write(next: ProfileCatalog) {
        val old = profiles.associateBy { it.id }
        val valid = next.copy(profiles = next.profiles.map { profile ->
            val before = old[profile.id]
            val previousName = before?.bindingName?.takeIf { it != profile.bindingName }
            if (previousName == null) profile else
                profile.copy(aliases = (profile.aliases + before.aliases + previousName).distinct())
        }).normalized()
        val text = format.encodeToString(valid)
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= PROFILE_BYTES) { "模型配置和提示词库合计超过 8 MB。" }
        require(read() == snapshot) { "模型配置已被外部修改，请重新打开设置。" }
        atomicWrite(file, bytes)
        catalog = valid
        snapshot = text
    }
}

// Bind both cached and Windows-protected values to this library, account and endpoint.
private data class CredentialScope(val root: Path, val id: String, val base: String) {
    val entropy get() = "$root\n$id\n$base".toByteArray()
}
private val sessionSecrets = ConcurrentHashMap<CredentialScope, String>()
private fun Path.scope(id: String, base: String) = CredentialScope(toAbsolutePath().normalize(), id, base)

internal fun Path.cacheCredential(account: ModelAccount, base: String, value: String) {
    val scope = scope(account.id, base)
    if (value.isEmpty()) sessionSecrets.remove(scope) else sessionSecrets[scope] = value
}

internal fun Path.credential(account: ModelAccount, base: String): String {
    val scope = scope(account.id, base)
    sessionSecrets[scope]?.let { return it }
    if (account.protectedValue.isEmpty()) return ""
    return runCatching {
        val bytes = java.util.Base64.getDecoder().decode(account.protectedValue)
        val plain = com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(bytes, scope.entropy, 1, null)
        try { String(plain, Charsets.UTF_8) } finally { plain.fill(0) }
    }.getOrDefault("").also { cacheCredential(account, base, it) }
}

internal fun Path.protect(account: ModelAccount, base: String, value: String): String {
    if (value.isBlank()) return ""
    val bytes = value.toByteArray()
    return try {
        val encrypted = com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(bytes, scope(account.id, base).entropy, 1, null, null)
        java.util.Base64.getEncoder().encodeToString(encrypted)
    } catch (failure: LinkageError) {
        throw IllegalArgumentException("无法使用 Windows 加密，请取消记住密钥。", failure)
    } finally { bytes.fill(0) }
}

internal data class AssistantRuntimeModel(
    val api: Api, val base: String, val model: String, val key: String,
    val temperature: Double, val maxTokens: Int, val webSearch: Boolean = false,
    val preset: String = "", val historyLimit: Int = 0, val thinking: Thinking? = null,
    val contextWindow: Int = 0, val persona: AiTemplate? = null
) {
    override fun toString() = "AssistantRuntimeModel($api, $model, $base)"

    fun withPersona(messages: List<Pair<String, String>>, task: String): List<Pair<String, String>> {
        val selected = persona?.takeIf { task in it.scopes } ?: return messages
        val block = "【你将扮演的人格档案】\n档案名称：${selected.title}\n仅用于创作偏好，不引入故事事实，不改变任务要求、工具权限和写入确认。\n${selected.content}\n【人格档案结束】"
        val result = listOf("system" to block) + messages
        if (contextWindow > 0) {
            val estimate = result.sumOf { (_, text) -> (text.length + 3L * text.count { it.code > 127 }) / 4 + 4 }
            val output = if (maxTokens > 0) maxTokens else minOf(2048, contextWindow / 4)
            require(estimate + output + 256 <= contextWindow) { "模型上下文不足，请缩短输入或人格档案，或解除人格绑定。" }
        }
        return result
    }
}

internal fun ProfileCatalog.defaultModel(config: SessionModel) = if (config.profileId.isNotBlank())
    profiles.find { it.id == config.profileId }
else profiles.singleOrNull { it.base == config.base && it.model == config.name && it.api == config.api.name }

internal fun resolveAssistantModel(root: Path?, binding: String, config: SessionModel, modelId: String = ""): AssistantRuntimeModel {
    require(root != null || modelId.isBlank()) { "无法读取分卷压缩模型。" }
    fun current() = AssistantRuntimeModel(config.api, config.base, config.name, config.key, config.temperature, config.maxTokens)
    if (root == null) return current().copy(model = binding.ifBlank { config.name })
    val catalog = AssistantModelProfiles(root).catalog
    val requested = binding.trim()
    val default = catalog.defaultModel(config)
    val profile = if (modelId.isNotBlank()) {
        requireNotNull(catalog.profiles.find { it.id == modelId }) { "分卷压缩模型已移除，请在设置中重新选择。" }
    } else if (requested.isEmpty()) {
        require(default != null || config.profileId.isEmpty()) { "默认模型已移除，请重新选择。" }
        default ?: return current()
    } else {
        val candidates = catalog.profiles.filter { it.bindingName == requested }
            .ifEmpty { catalog.profiles.filter { requested in it.aliases } }
            .ifEmpty { catalog.profiles.filter { it.model == requested || it.label == requested } }
        if (candidates.isEmpty()) {
            require(!requested.contains(" · ")) { "本书绑定的模型配置已移除，请重新选择模型。" }
            return resolveAssistantModel(root, "", config).copy(model = requested)
        }
        candidates.singleOrNull() ?: default?.takeIf { it in candidates }
            ?: throw IllegalArgumentException("多个供应商使用同名模型，请在本书中选择完整的模型配置名称。")
    }
    val account = catalog.account(profile)
    require(account.enabled) { "密钥「${account.title}」已禁用，请先在 AI 设置中启用。" }
    val secret = root.credential(account, profile.base)
    val persona = catalog.templates.find { it.id == profile.personaId && it.type == TemplateType.PERSONA }
    require(profile.personaId.isBlank() || persona != null) { "绑定的人格档案不可用，请重新选择。" }
    return AssistantRuntimeModel(account.api, profile.base, profile.model, secret, profile.temperature, profile.maxTokens,
        profile.webSearch, profile.preset, profile.historyLimit, profile.thinking, profile.contextWindow, persona?.let {
            val prefs = root.writingPrefs()
            if (prefs.enabled) it.copy(scopes = it.scopes.intersect(prefs.scopes)) else null
        })
}

internal fun SessionModel.applyModelProfile(root: Path, profile: AssistantModelProfile, secret: String) {
    profile.validated()
    setDefault(profile)
    root.cacheCredential(ModelAccount("", "", api, id = profile.accountRef), base, secret)
    key = secret
}

internal fun SessionModel.setDefault(profile: AssistantModelProfile?) {
    val old = AssistantRuntimeModel(api, base, name, key, temperature, maxTokens)
    val oldId = profileId
    try {
        profileId = profile?.id.orEmpty()
        name = profile?.model.orEmpty()
        key = ""
        if (profile != null) {
            base = profile.base; api = Api.valueOf(profile.api)
            temperature = profile.temperature; maxTokens = profile.maxTokens
        }
        persist()
    } catch (error: Exception) {
        profileId = oldId; base = old.base; name = old.model; api = old.api
        key = old.key; temperature = old.temperature; maxTokens = old.maxTokens
        throw error
    }
}
