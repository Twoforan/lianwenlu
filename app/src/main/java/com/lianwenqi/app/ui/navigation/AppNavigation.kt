package com.lianwenqi.app.ui.navigation

import com.lianwenqi.app.ui.theme.LocalFrostedGlass
import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.FrostedPage
import androidx.compose.animation.EnterTransition
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.Job
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.lianwenqi.app.ui.LocalWindowLayout
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette
import androidx.navigation.NavType
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.lianwenqi.app.agent.ui.AgentChatMode
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.update.UpdateCheckResult
import androidx.compose.runtime.saveable.rememberSaveable
import com.lianwenqi.app.creativepersona.ui.CreativePersonaScreen
import com.lianwenqi.app.creativepersona.ui.CreativePersonaDetailScreen
import com.lianwenqi.app.ui.screens.AboutDocumentScreen
import com.lianwenqi.app.ui.screens.AboutScreen
import com.lianwenqi.app.ui.screens.AiChatScreen
import com.lianwenqi.app.ui.screens.AiToolsScreen
import com.lianwenqi.app.ui.screens.BookDetailScreen
import com.lianwenqi.app.ui.screens.BookSearchScreen
import com.lianwenqi.app.ui.screens.BookshelfScreen
import com.lianwenqi.app.ui.screens.TxtImportScreen
import com.lianwenqi.app.ui.screens.ChapterEditorScreen
import com.lianwenqi.app.ui.screens.CheckUpdateScreen
import com.lianwenqi.app.ui.screens.DataBackupScreen
import com.lianwenqi.app.ui.screens.DataRecoveryScreen
import com.lianwenqi.app.ui.screens.LanSyncScreen
import com.lianwenqi.app.ui.screens.ManualGuideScreen
import com.lianwenqi.app.ui.screens.MemoryProgressScreen
import com.lianwenqi.app.ui.screens.MemorySettingsScreen
import com.lianwenqi.app.ui.screens.PersonalizationSettingsScreen
import com.lianwenqi.app.ui.screens.BackgroundRunningSettingsScreen
import com.lianwenqi.app.ui.screens.PrefixManageScreen
import com.lianwenqi.app.ui.screens.ReaderScreen
import com.lianwenqi.app.ui.screens.SettingsScreen
import com.lianwenqi.app.ui.screens.settingsTabTint
import com.lianwenqi.app.ui.screens.StorageManagementScreen
import com.lianwenqi.app.ui.screens.StyleNewProfileScreen
import com.lianwenqi.app.ui.screens.StyleProfileDetailScreen
import com.lianwenqi.app.ui.screens.StyleSampleManageScreen
import com.lianwenqi.app.ui.screens.StyleSampleStyleScreen
import com.lianwenqi.app.ui.screens.StyleSettingsScreen
import com.lianwenqi.app.ui.screens.StyleTagLibraryScreen
import com.lianwenqi.app.ui.screens.VolumeCompressionSettingsScreen
import com.lianwenqi.app.ui.screens.UpdateInstallationEffect

object Routes {
    const val SHELL = "shell"
    const val TXT_IMPORT = "txt_import"
    const val BOOK = "book/{bookId}"
    const val EDITOR = "editor/{bookId}/{chapterId}"
    const val READER = "reader/{bookId}/{chapterId}?resume={resume}&agentSessionId={agentSessionId}&agentPreviewMessageId={agentPreviewMessageId}"
    const val BOOK_SEARCH = "booksearch/{bookId}"
    const val AI_TOOLS = "aitools"
    const val PREFIX_MANAGE = "prefix"
    const val MEMORY = "memory"
    const val MEMORY_PROGRESS = "memoryprogress"
    const val STYLE = "style"
    const val CREATIVE_PERSONA = "creative-persona"
    const val CREATIVE_PERSONA_DETAIL = "creative-persona/{profileId}"
    /** 新建文风档案：样本导入与文风分析独立页 */
    const val STYLE_NEW = "stylenew"
    const val STYLE_DETAIL = "style/{profileId}"
    /** 全局用户标签库 */
    const val STYLE_TAGS = "styletags"
    /** 文风档案专属标签库 */
    const val STYLE_PROFILE_TAGS = "styletags/{profileId}"
    /** 文风档案下的样本管理 */
    const val STYLE_SAMPLES = "stylesamples/{profileId}"
    /** 进入样本管理并直接打开导入弹窗 */
    const val STYLE_SAMPLES_IMPORT = "stylesamples/{profileId}/import"
    /** 文风样本样式详情 */
    const val STYLE_SAMPLE_STYLE = "stylesample/{sampleId}"
    const val UPDATE = "update"
    const val ABOUT = "about"
    const val MANUAL = "manual"
    /** 分卷压缩全局默认设置 */
    const val COMPRESSION_SETTINGS = "compression"
    /** 个性化设置：书架背景图等外观配置 */
    const val PERSONALIZATION = "personalization"
    /** 后台运行与系统电池优化权限 */
    const val BACKGROUND_RUNNING = "background-running"
    /** 本机存储占用与按需清理 */
    const val STORAGE_MANAGEMENT = "storage-management"
    /** 独立数据备份页 */
    const val DATA_BACKUP = "data-backup"
    const val LAN_SYNC = "lan-sync"
    /** 独立数据恢复页 */
    const val DATA_RECOVERY = "data-recovery"

    fun book(id: Long) = "book/$id"
    fun editor(bookId: Long, chapterId: Long) = "editor/$bookId/$chapterId"
    fun reader(
        bookId: Long,
        chapterId: Long,
        resume: Boolean = false,
        agentSessionId: Long? = null,
        agentPreviewMessageId: Long? = null
    ) = buildString {
        append("reader/$bookId/$chapterId?resume=$resume")
        if (agentSessionId != null && agentPreviewMessageId != null) {
            append("&agentSessionId=$agentSessionId&agentPreviewMessageId=$agentPreviewMessageId")
        }
    }
    fun bookSearch(bookId: Long) = "booksearch/$bookId"
    fun styleProfile(profileId: Long) = "style/$profileId"
    fun creativePersonaProfile(profileId: Long) = "creative-persona/$profileId"
    fun styleProfileTags(profileId: Long) = "styletags/$profileId"
    fun styleSamples(profileId: Long) = "stylesamples/$profileId"
    fun styleSamplesImport(profileId: Long) = "stylesamples/$profileId/import"
    fun styleSampleStyle(sampleId: Long) = "stylesample/$sampleId"
}

@Composable
fun RootNavHost(openDistillationRequest: Long = 0L) {
    UpdateInstallationEffect()
    val checker = LocalContext.current.appContainer.updateChecker
    var startupChecked by rememberSaveable { mutableStateOf(false) }
    var startupResult by remember { mutableStateOf<UpdateCheckResult.Newer?>(null) }
    val rootNav = rememberNavController()
    LaunchedEffect(rootNav) {
        if (startupChecked) return@LaunchedEffect
        val result = checker.check()
        startupChecked = true
        if (result is UpdateCheckResult.Newer && rootNav.currentDestination?.route != Routes.UPDATE) {
            startupResult = result
            rootNav.navigate(Routes.UPDATE)
        }
    }
    val sourceView = androidx.compose.ui.platform.LocalView.current
    val entryScope = rememberCoroutineScope()
    var entryImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var sourcePosition by remember { mutableStateOf(Offset.Zero) }
    var capturedPosition by remember { mutableStateOf(Offset.Zero) }
    var preparingEntry by remember { mutableStateOf(false) }
    var readerReady by remember { mutableStateOf(false) }
    var entryTarget by remember { mutableStateOf<NavBackStackEntry?>(null) }
    var entryToken by remember { mutableIntStateOf(0) }
    var captureJob by remember { mutableStateOf<Job?>(null) }
    val currentEntry by rootNav.currentBackStackEntryAsState()
    val configuration = LocalConfiguration.current
    val sourceBackground = androidx.compose.material3.MaterialTheme.colorScheme.background
    val beginReaderEntry: (String, () -> Unit) -> Unit = remember(sourceView, rootNav) {
        { _, commit ->
            if (!preparingEntry && entryImage == null) {
                preparingEntry = true
                val token = ++entryToken
                val source = rootNav.currentBackStackEntry
                val position = sourcePosition
                captureJob = entryScope.launch {
                    try {
                        val image = try {
                            withTimeoutOrNull(500) { captureReaderSource(sourceView) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        } catch (_: OutOfMemoryError) {
                            null
                        }
                        if (token == entryToken && rootNav.currentBackStackEntry === source) {
                            readerReady = false
                            capturedPosition = position
                            entryImage = image
                            commit()
                            entryTarget = rootNav.currentBackStackEntry.takeIf {
                                it !== source && it?.destination?.route == Routes.READER
                            }
                            if (entryTarget == null) entryImage = null
                        }
                    } finally {
                        if (token == entryToken) preparingEntry = false
                    }
                }
            }
        }
    }
    LaunchedEffect(currentEntry) {
        if (entryTarget != null && currentEntry !== entryTarget) {
            entryToken++
            entryImage = null
            entryTarget = null
        }
    }
    LaunchedEffect(configuration.orientation, configuration.screenWidthDp, configuration.densityDpi) {
        // 旋转、宽度或显示密度变化时放弃旧坐标系；系统栏收起会改变可用高度。
        entryToken++
        captureJob?.cancel()
        preparingEntry = false
        entryImage = null
        entryTarget = null
    }
    LaunchedEffect(openDistillationRequest) {
        if (openDistillationRequest > 0 && rootNav.currentDestination?.route != Routes.STYLE_NEW) {
            // Reuse an existing task page when possible; otherwise give notification navigation a useful back target.
            if (!rootNav.popBackStack(Routes.STYLE_NEW, false)) {
                if (rootNav.currentDestination?.route != Routes.STYLE && !rootNav.popBackStack(Routes.STYLE, false)) {
                    rootNav.navigate(Routes.STYLE) { launchSingleTop = true }
                }
                rootNav.navigate(Routes.STYLE_NEW) { launchSingleTop = true }
            }
        }
    }
    CompositionLocalProvider(LocalReaderEntry provides beginReaderEntry) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { sourcePosition = it.positionInWindow() }) {
    NavHost(
        navController = rootNav,
        startDestination = Routes.SHELL,
        // Consume IME space once, before screens measure their scrollable content.
        modifier = Modifier.fillMaxSize().imePadding()
            .onPreviewKeyEvent { entryImage != null }
            .then(if (entryImage != null) Modifier.clearAndSetSemantics { } else Modifier)
    ) {
        guardedComposable(rootNav, Routes.SHELL) { _, navigation -> MainShell(navigation) }

        guardedComposable(rootNav, Routes.TXT_IMPORT) { _, navigation ->
            TxtImportScreen(
                onBack = { navigation.popBackStack() },
                onOpenBook = { bookId ->
                    if (navigation.isCurrent) {
                        rootNav.navigate(Routes.book(bookId)) {
                            popUpTo(Routes.TXT_IMPORT) { inclusive = true }
                        }
                    }
                }
            )
        }

        settingsComposable(rootNav, Routes.AI_TOOLS) { _, navigation ->
            AiToolsScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.PREFIX_MANAGE) { _, navigation ->
            PrefixManageScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.MEMORY) { _, navigation ->
            MemorySettingsScreen(
                onBack = { navigation.popBackStack() },
                onOpenProgress = { navigation.navigate(Routes.MEMORY_PROGRESS) }
            )
        }

        settingsComposable(rootNav, Routes.MEMORY_PROGRESS) { _, navigation ->
            MemoryProgressScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.CREATIVE_PERSONA) { _, navigation ->
            CreativePersonaScreen(
                onBack = { navigation.popBackStack() },
                onOpenProfile = { navigation.navigate(Routes.creativePersonaProfile(it)) },
            )
        }

        settingsComposable(
            rootNav,
            Routes.CREATIVE_PERSONA_DETAIL,
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) { entry, navigation ->
            CreativePersonaDetailScreen(
                profileId = entry.arguments?.getLong("profileId") ?: 0L,
                onBack = { navigation.popBackStack() },
                onOpenProfile = { navigation.navigate(Routes.creativePersonaProfile(it)) }
            )
        }

        settingsComposable(rootNav, Routes.STYLE) { _, navigation ->
            StyleSettingsScreen(
                onBack = { navigation.popBackStack() },
                onCreateProfile = { navigation.navigate(Routes.STYLE_NEW) },
                onOpenProfile = { profileId -> navigation.navigate(Routes.styleProfile(profileId)) },
                onOpenProfileTags = { profileId ->
                    navigation.navigate(Routes.styleProfileTags(profileId))
                },
                onOpenSampleStyle = { sampleId ->
                    navigation.navigate(Routes.styleSampleStyle(sampleId))
                },
                onOpenGlobalTags = { navigation.navigate(Routes.STYLE_TAGS) },
                onOpenSamples = { profileId -> navigation.navigate(Routes.styleSamples(profileId)) }
            )
        }

        settingsComposable(rootNav, Routes.STYLE_NEW) { _, navigation ->
            StyleNewProfileScreen(
                onBack = { navigation.popBackStack() },
                onDone = { navigation.popBackStack() }
            )
        }

        settingsComposable(
            rootNav,
            Routes.STYLE_SAMPLE_STYLE,
            arguments = listOf(navArgument("sampleId") { type = NavType.LongType })
        ) { entry, navigation ->
            StyleSampleStyleScreen(
                sampleId = entry.arguments?.getLong("sampleId") ?: 0L,
                onBack = { navigation.popBackStack() },
                onOpenSamples = { profileId -> navigation.navigate(Routes.styleSamples(profileId)) }
            )
        }

        settingsComposable(
            rootNav,
            Routes.STYLE_DETAIL,
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) { entry, navigation ->
            StyleProfileDetailScreen(
                profileId = entry.arguments?.getLong("profileId") ?: 0L,
                onBack = { navigation.popBackStack() },
                onOpenTags = { profileId -> navigation.navigate(Routes.styleProfileTags(profileId)) },
                onOpenSamples = { profileId -> navigation.navigate(Routes.styleSamples(profileId)) }
            )
        }

        settingsComposable(rootNav, Routes.STYLE_TAGS) { _, navigation ->
            StyleTagLibraryScreen(
                scope = 0L,
                title = "全局标签库",
                subtitle = "全局用户标签库：只有你能新增、修改和删除；AI 只会读取和使用这里的标签。",
                onBack = { navigation.popBackStack() }
            )
        }

        settingsComposable(
            rootNav,
            Routes.STYLE_PROFILE_TAGS,
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) { entry, navigation ->
            val profileId = entry.arguments?.getLong("profileId") ?: 0L
            StyleTagLibraryScreen(
                scope = profileId,
                title = "档案标签库",
                subtitle = "当前文风档案专属标签库：与其它档案隔离；AI 分析样本时只能新增标签，不会修改或删除已有标签。",
                onBack = { navigation.popBackStack() }
            )
        }

        settingsComposable(
            rootNav,
            Routes.STYLE_SAMPLES,
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) { entry, navigation ->
            StyleSampleManageScreen(
                profileId = entry.arguments?.getLong("profileId") ?: 0L,
                onBack = { navigation.popBackStack() }
            )
        }

        settingsComposable(
            rootNav,
            Routes.STYLE_SAMPLES_IMPORT,
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) { entry, navigation ->
            StyleSampleManageScreen(
                profileId = entry.arguments?.getLong("profileId") ?: 0L,
                onBack = { navigation.popBackStack() },
                autoOpenImport = true
            )
        }

        dialog(
            route = Routes.UPDATE,
            dialogProperties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) { entry ->
            val navigation = remember(rootNav, entry) {
                ScreenNavigation(rootNav, entry)
            }
            val initialResult = remember(entry) { startupResult }
            LaunchedEffect(entry) { startupResult = null }
            CheckUpdateScreen(initialResult = initialResult, onBack = { navigation.popBackStack() })
        }

        aboutDestinations(rootNav)

        settingsComposable(rootNav, Routes.COMPRESSION_SETTINGS) { _, navigation ->
            VolumeCompressionSettingsScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.PERSONALIZATION) { _, navigation ->
            PersonalizationSettingsScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.BACKGROUND_RUNNING) { _, navigation ->
            BackgroundRunningSettingsScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.STORAGE_MANAGEMENT) { _, navigation ->
            StorageManagementScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.LAN_SYNC) { _, navigation ->
            LanSyncScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.DATA_BACKUP) { _, navigation ->
            DataBackupScreen(onBack = { navigation.popBackStack() })
        }

        settingsComposable(rootNav, Routes.DATA_RECOVERY) { _, navigation ->
            DataRecoveryScreen(onBack = { navigation.popBackStack() })
        }

        guardedComposable(
            rootNav,
            Routes.BOOK,
            arguments = listOf(navArgument("bookId") { type = NavType.LongType })
        ) { entry, navigation ->
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            BookDetailScreen(
                bookId = bookId,
                onBack = { navigation.popBackStack() },
                onOpenChapter = { chapterId -> navigation.navigate(Routes.editor(bookId, chapterId)) }
            )
        }

        guardedComposable(
            rootNav,
            Routes.EDITOR,
            arguments = listOf(
                navArgument("bookId") { type = NavType.LongType },
                navArgument("chapterId") { type = NavType.LongType }
            )
        ) { entry, navigation ->
            ChapterEditorScreen(
                bookId = entry.arguments?.getLong("bookId") ?: 0L,
                chapterId = entry.arguments?.getLong("chapterId") ?: 0L,
                onBack = { navigation.popBackStack() },
                onPreview = { bId, cId -> navigation.navigate(Routes.reader(bId, cId)) },
                onOpenBookSearch = { bId -> navigation.navigate(Routes.bookSearch(bId)) }
            )
        }

        guardedComposable(
            rootNav,
            Routes.BOOK_SEARCH,
            arguments = listOf(navArgument("bookId") { type = NavType.LongType })
        ) { entry, navigation ->
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            BookSearchScreen(
                bookId = bookId,
                onBack = { navigation.popBackStack() },
                onOpenChapter = { chapterId -> navigation.navigate(Routes.editor(bookId, chapterId)) }
            )
        }

        guardedComposable(
            rootNav,
            Routes.READER,
            // 先完整铺出阅读底色，避免旧页面在系统栏收起时透过淡入层一起拉伸。
            enterTransition = { EnterTransition.None },
            arguments = listOf(
                navArgument("bookId") { type = NavType.LongType },
                navArgument("chapterId") { type = NavType.LongType },
                navArgument("resume") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("agentSessionId") {
                    type = NavType.LongType
                    defaultValue = 0L
                },
                navArgument("agentPreviewMessageId") {
                    type = NavType.LongType
                    defaultValue = 0L
                }
            )
        ) { entry, navigation ->
            ReaderScreen(
                bookId = entry.arguments?.getLong("bookId") ?: 0L,
                chapterId = entry.arguments?.getLong("chapterId") ?: 0L,
                resume = entry.arguments?.getBoolean("resume") ?: false,
                agentPreviewSessionId = entry.arguments?.getLong("agentSessionId")?.takeIf { it > 0L },
                agentPreviewMessageId = entry.arguments?.getLong("agentPreviewMessageId")?.takeIf { it > 0L },
                entering = entryImage != null && entryTarget === entry,
                onReady = { if (rootNav.currentBackStackEntry === entry && entryTarget === entry) readerReady = true },
                onBack = { navigation.popBackStack() }
            )
        }
    }
    entryImage?.let { image ->
        val target = entryTarget
        ReaderEntryOverlay(
            image = image,
            offset = capturedPosition - sourcePosition,
            background = sourceBackground,
            ready = readerReady,
            onDismiss = { if (entryImage === image) entryImage = null },
            onBack = {
                entryToken++
                entryImage = null
                entryTarget = null
                if (target != null && rootNav.currentBackStackEntry === target) rootNav.popBackStack()
            }
        )
    }
    BackHandler(enabled = preparingEntry) {
        entryToken++
        captureJob?.cancel()
        preparingEntry = false
    }
    }
    }
}

private val AboutItem.route: String
    get() = when (this) {
        AboutItem.MANUAL -> Routes.MANUAL
        AboutItem.UPDATE -> Routes.UPDATE
        else -> "${Routes.ABOUT}/$name"
    }

internal fun NavGraphBuilder.aboutDestinations(controller: NavHostController) {
    settingsComposable(controller, Routes.ABOUT) { _, navigation ->
        val checker = LocalContext.current.appContainer.updateChecker
        AboutScreen(
            version = remember(checker) { checker.currentVersionName() },
            onBack = navigation::popBackStack,
            onOpen = { navigation.navigate(it.route) }
        )
    }
    // 检查更新沿用启动检查和设置页快捷入口共用的弹窗路由。
    AboutItem.entries.filterNot { it == AboutItem.UPDATE }.forEach { item ->
        settingsComposable(controller, item.route) { _, navigation ->
            if (item == AboutItem.MANUAL) ManualGuideScreen(onBack = navigation::popBackStack)
            else AboutDocumentScreen(item, onBack = navigation::popBackStack)
        }
    }
}

private fun NavGraphBuilder.settingsComposable(
    controller: NavHostController,
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry, ScreenNavigation) -> Unit
) = guardedComposable(controller, route, arguments) { entry, navigation ->
    val wallpaper by LocalContext.current.appContainer.prefs.settingsBackgroundImage.collectAsState(initial = null)
    FrostedPage(wallpaper) { content(entry, navigation) }
}

@Composable
private fun MainShell(shellNavigation: ScreenNavigation) {
    val tabState = rememberMainTabState(shellNavigation)
    val context = LocalContext.current
    val prefs = context.appContainer.prefs
    val night by prefs.nightMode.collectAsState(initial = false)
    // 订阅跟随壳层而非当前标签。换页时只选择已读出的路径，不能把重新订阅的初始 null 当作无壁纸。
    val frosted = LocalFrostedGlass.current
    val settings by prefs.settingsBackgroundImage.collectAsState(initial = null)
    // 关闭磨砂时书架和聊天自行绘制背景，壳层只负责设置页。
    val settingsOnly = if (!frosted && tabState.settledRoute == "settings") settings else null
    val wallpapers = if (frosted) {
        val shelf by prefs.shelfBackgroundImage.collectAsState(initial = null)
        val mode by prefs.aiChatMode.collectAsState(initial = null)
        val chat by prefs.aiChatBackgroundImage.collectAsState(initial = null)
        val agent by prefs.agentBackgroundImage.collectAsState(initial = null)
        tabs.map { tab ->
            when (tab.route) {
                "bookshelf" -> shelf
                "ai" -> when (mode) {
                    AgentChatMode.AGENT -> agent
                    null -> null
                    else -> chat
                }
                "settings" -> settings
                else -> null
            }
        }
    } else listOf(settingsOnly)

    // 输入法弹出时隐藏底部导航栏，避免它占位导致输入框与键盘之间出现大块空白
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val rail = LocalWindowLayout.current.rail
    FrostedPage(wallpapers, position = { tabState.position }) {
    Scaffold(
        containerColor = if (appColors.frosted || settingsOnly != null) Color.Transparent else appColors.page,
        // 各 Tab 页自带 TopAppBar 处理状态栏 Insets，外层不再重复贡献顶部内边距
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!rail && !imeVisible) ShelfBottomBar(tabState, night)
        }
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
        if (rail) ShelfRail(tabState)
        val settingsIndex = tabs.indexOfFirst { it.route == "settings" }
        val pagerModifier = Modifier.weight(1f).settingsTabTint { tabState.selectionFraction(settingsIndex) }
        MainTabHost(tabState, pagerModifier, swipeEnabled = !imeVisible) { route, navigation ->
            when (route) {
                "bookshelf" -> BookshelfScreen(
                    active = navigation.isSettled,
                    onOpenBook = { navigation.navigateInParent(Routes.book(it)) },
                    onImportTxt = { navigation.navigateInParent(Routes.TXT_IMPORT) },
                    onPreviewBook = { bId, cId ->
                        // 全书预览：恢复上次阅读进度；迟到的查询回调也要检查来源 Tab。
                        navigation.navigateInParent(Routes.reader(bId, cId, resume = true))
                    },
                    onOpenAi = { navigation.selectTab("ai") }
                )
                "ai" -> AiChatScreen(
                    active = navigation.isSettled,
                    initialBookId = null,
                    onPreviewBook = { bookId, chapterId ->
                        navigation.navigateInParent(Routes.reader(bookId, chapterId))
                    },
                    onPreviewDraft = { target ->
                        navigation.navigateInParent(
                            Routes.reader(
                                target.bookId,
                                target.chapterId,
                                agentSessionId = target.sessionId,
                                agentPreviewMessageId = target.messageId
                            )
                        )
                    }
                )
                "settings" -> SettingsScreen(
                    onOpenAiTools = { navigation.navigateInParent(Routes.AI_TOOLS) },
                    onOpenPrefix = { navigation.navigateInParent(Routes.PREFIX_MANAGE) },
                    onOpenMemory = { navigation.navigateInParent(Routes.MEMORY) },
                    onOpenStyle = { navigation.navigateInParent(Routes.STYLE) },
                    onOpenCreativePersona = { navigation.navigateInParent(Routes.CREATIVE_PERSONA) },
                    onOpenAbout = { navigation.navigateInParent(Routes.ABOUT) },
                    onOpenUpdate = { navigation.navigateInParent(Routes.UPDATE) },
                    onOpenCompression = { navigation.navigateInParent(Routes.COMPRESSION_SETTINGS) },
                    onOpenPersonalization = { navigation.navigateInParent(Routes.PERSONALIZATION) },
                    onOpenBackgroundRunning = { navigation.navigateInParent(Routes.BACKGROUND_RUNNING) },
                    onOpenStorage = { navigation.navigateInParent(Routes.STORAGE_MANAGEMENT) },
                    onOpenLanSync = { navigation.navigateInParent(Routes.LAN_SYNC) },
                    onOpenBackup = { navigation.navigateInParent(Routes.DATA_BACKUP) },
                    onOpenRestore = { navigation.navigateInParent(Routes.DATA_RECOVERY) }
                )
            }
        }
        }
    }
    }
}

@Composable
private fun ShelfRail(state: MainTabState) {
    val normal = appColors.muted
    val accent = appColors.accent
    val highlight = appColors.accentSoft
    Column(
        Modifier.fillMaxHeight().frostedBackdrop().background(appColors.surface)
            .windowInsetsPadding(WindowInsets.systemBars).width(80.dp)
            .verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = state.selectedRoute == tab.route
            Column(
                Modifier.width(68.dp).clip(RoundedCornerShape(16.dp))
                    .drawBehind { drawRect(highlight, alpha = state.selectionFraction(index)) }
                    .selectable(selected, role = Role.Tab) { state.select(tab.route) }.padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TabIconAndLabel(tab, rail = true) { lerp(normal, accent, state.selectionFraction(index)) }
            }
        }
    }
}

/** 图标和文字只在绘制时读取滑动进度，避免每帧重组导航栏。 */
@Composable
private fun TabIconAndLabel(tab: TabItem, rail: Boolean, color: () -> Color) {
    val painter = painterResource(tab.iconRes)
    val slotHeight = if (rail) tab.iconHeight else 22.dp
    Box(Modifier.height(slotHeight), contentAlignment = Alignment.Center) {
        // 三个矢量图都是方形画布，沿用 Image 默认等比居中显示。
        Spacer(Modifier.size(minOf(tab.iconWidth, tab.iconHeight, slotHeight))
            .semantics {
                contentDescription = tab.label
                role = Role.Image
            }
            .drawBehind { with(painter) { draw(size, colorFilter = ColorFilter.tint(color())) } })
    }
    Spacer(Modifier.height(if (rail) 6.dp else 4.dp))
    BasicText(
        text = tab.label,
        style = LocalTextStyle.current.copy(fontSize = if (rail) 12.sp else 11.sp, fontWeight = FontWeight.Medium),
        color = { color() },
        maxLines = 1
    )
}

/** 底部导航保留顶部分割线，选中项通过图标和文字颜色区分。 */
@Composable
private fun ShelfBottomBar(state: MainTabState, night: Boolean) {
    val background = if (night && !appColors.frosted) appColors.page else appColors.surface
    val borderColor = appPalette(night).rim
    val selectedColor = appPalette(night).accent
    val normalColor = appPalette(night).muted
    val tabWidth = 90.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .frostedBackdrop()
            .background(background)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(borderColor))
        Row(
            modifier = Modifier.fillMaxWidth().height(69.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = state.selectedRoute == tab.route
                Column(
                    modifier = Modifier
                        .width(tabWidth)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected, role = Role.Tab) { state.select(tab.route) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TabIconAndLabel(tab, rail = false) {
                        lerp(normalColor, selectedColor, state.selectionFraction(index))
                    }
                }
            }
        }
    }
}
