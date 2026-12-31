package app.iduanju.ui.tv

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.iduanju.ui.components.LocalReduceMotion
import app.iduanju.ui.components.rememberSystemReduceMotion
import app.iduanju.ui.tv.components.LocalTvOverlayHost
import app.iduanju.ui.tv.components.TvOverlay
import app.iduanju.ui.tv.components.TvOverlayHost
import app.iduanju.ui.tv.components.TvOverlayLayer
import app.iduanju.ui.tv.components.TvOverlaySpec
import app.iduanju.ui.tv.components.TvOverlayVariant
import app.iduanju.ui.tv.components.TvToastView
import app.iduanju.ui.tv.focus.LocalTvAtTabRoot
import app.iduanju.ui.tv.focus.LocalTvHooks
import app.iduanju.ui.tv.focus.LocalTvRegistry
import app.iduanju.ui.tv.focus.LocalTvToast
import app.iduanju.ui.tv.focus.RAIL_CATCH_ALL
import app.iduanju.ui.tv.focus.TvFocusEngine
import app.iduanju.ui.tv.focus.TvFocusRegistry
import app.iduanju.ui.tv.focus.TvKeyDispatcher
import app.iduanju.ui.tv.focus.TvKeyHooks
import app.iduanju.ui.tv.focus.TvToast

private const val EXIT_CONFIRM_WINDOW_MS = 2_000L
private const val EXIT_HINT = "再按一次返回键退出"

/**
 * 电视端根组合：侧栏 + 独立 NavHost + 弹层宿主 + 轻提示；根节点的预览按键按原型 app.js 的顺序分发。
 */
@Composable
fun TvApp(activity: TvActivity) {
    val registry = remember { TvFocusRegistry() }
    val hooks = remember { TvKeyHooks() }
    val overlays = remember { TvOverlayHost(registry) }
    val toast = remember { TvToast() }
    val nav = rememberNavController()
    val tab = rememberTabState(nav)
    val exit = remember { TvExitGuard(activity, toast) }
    val dispatcher = remember(registry, hooks, overlays) { TvKeyDispatcher(registry, hooks, { overlays.top?.onKey }) { TvFocusEngine.focusContent(registry) } }
    val updater = app.iduanju.IdjApp.instance.updater
    val back: () -> Unit = {
        // 域名授权确认框优先接管返回键：返回即拒绝，解除阻塞等待。
        val authPending = app.iduanju.ui.components.DomainAuthHost.pending
        if (authPending != null) {
            authPending.finish(app.iduanju.ui.components.DomainAuthHost.Decision.DENY)
        } else if (updater.offer != null) {
            // 顶层更新弹窗优先接管返回键（下载中也允许退出）。
            updater.onBackRequest()
        } else when {
            overlays.closeTop() -> Unit
            hooks.pageBack?.invoke() == true -> Unit
            !tab.isAtRoot -> {
                // 二级页先直接退回到首页这一层；退不动（栈状态不一致）时兜底清空栈回到首页。
                if (!nav.popBackStack(TvRoutes.HOME, inclusive = false)) {
                    nav.navigate(TvRoutes.HOME) {
                        popUpTo(nav.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            else -> backAtTabRoot(registry, nav, tab.current, exit)
        }
    }
    SideEffect { activity.onBackKey = { dispatcher.preview(it, back) } }
    DisposableEffect(activity) { onDispose { activity.onBackKey = null } }
    LaunchedEffect(tab.route) { exit.reset() }
    LaunchedEffect(Unit) { updater.autoCheck() }
    // 更新弹窗走主树 TvOverlayHost 弹层，按钮纳入 TV 焦点体系（可聚焦、有高亮环），不再用独立 Dialog。
    val updateLayer = remember { mutableStateOf<TvOverlay?>(null) }
    LaunchedEffect(updater.offer) {
        val current = updateLayer.value
        if (updater.offer != null) {
            if (current == null) {
                val layer = overlays.open(
                    TvOverlaySpec(
                        title = app.iduanju.update.updaterDialogTitle(updater),
                        subtitle = app.iduanju.update.updaterDialogSubtitle(updater),
                        variant = TvOverlayVariant.Center,
                        autofocusKey = "update:cancel",
                    ) { app.iduanju.update.TvUpdatePanel(updater) },
                )
                updateLayer.value = layer
            }
        } else {
            if (current != null) overlays.close(current)
            updateLayer.value = null
        }
    }
    // 域名授权确认框走主树 TvOverlayHost 弹层，按钮纳入 TV 焦点体系（可聚焦、有高亮环），不再用独立 Dialog。
    val authLayer = remember { mutableStateOf<TvOverlay?>(null) }
    LaunchedEffect(app.iduanju.ui.components.DomainAuthHost.pending) {
        val current = authLayer.value
        val req = app.iduanju.ui.components.DomainAuthHost.pending
        if (req != null) {
            if (current == null) {
                val focusKey = if (req.wildcard != null) "domain:wildcard" else "domain:host"
                val layer = overlays.open(
                    TvOverlaySpec(
                        title = "允许插件访问新域名？",
                        subtitle = "插件「${req.pluginName}」请求访问未声明的公网域名",
                        variant = TvOverlayVariant.Center,
                        autofocusKey = focusKey,
                    ) { TvDomainAuthPanel(req) },
                )
                authLayer.value = layer
            }
        } else {
            if (current != null) overlays.close(current)
            authLayer.value = null
        }
    }
    TvAppShell(TvAppModel(registry, hooks, overlays, toast, nav, tab.current, tab.isAtRoot, dispatcher, back))
    // 在 NavHost 之后注册，系统返回也先处理弹层和当前页。
    BackHandler(onBack = back)
}

private class TabState(val route: String, val current: String, val isAtRoot: Boolean)

/** 当前路由与所在一级 Tab；二级页返回后侧栏仍指向最近停留的 Tab。 */
@Composable
private fun rememberTabState(nav: NavHostController): TabState {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: TvRoutes.HOME
    val isAtRoot = route in TvRoutes.TABS
    var lastTab by rememberSaveable { mutableStateOf(TvRoutes.HOME) }
    val current = if (isAtRoot) route else lastTab
    SideEffect { if (isAtRoot) lastTab = route }
    return remember(route, current) { TabState(route, current, isAtRoot) }
}

/** TvAppShell 需要的全部状态，避免超长参数列表。 */
private class TvAppModel(
    val registry: TvFocusRegistry, val hooks: TvKeyHooks, val overlays: TvOverlayHost, val toast: TvToast,
    val nav: NavHostController, val currentTab: String, val isAtTabRoot: Boolean,
    val dispatcher: TvKeyDispatcher, val back: () -> Unit,
)

@Composable
private fun TvAppShell(m: TvAppModel) {
    CompositionLocalProvider(
        LocalTvRegistry provides m.registry, LocalTvHooks provides m.hooks,
        LocalTvOverlayHost provides m.overlays, LocalTvToast provides m.toast,
        LocalTvAtTabRoot provides m.isAtTabRoot,
        LocalReduceMotion provides rememberSystemReduceMotion(),
    ) {
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { m.dispatcher.preview(it) { m.back() } }) {
            TvAppBody(m)
            TvOverlayLayer(m.overlays)
            TvToastView(m.toast)
            app.iduanju.ui.components.SiteVerifyHostOverlay()
        }
    }
}

@Composable
private fun TvAppBody(m: TvAppModel) {
    Box(Modifier.fillMaxSize().background(Color(0xFF0A0A0C))) {
        TvNavHost(m.nav, Modifier.fillMaxSize())
    }
}

/** Tab 根页面的返回：不在首页 → 回首页；已在首页 → 再按一次退出（影视仓布局无侧栏）。 */
private fun backAtTabRoot(registry: TvFocusRegistry, nav: NavHostController, currentTab: String, exit: TvExitGuard) {
    if (currentTab != TvRoutes.HOME) {
        switchTab(nav, registry, TvRoutes.HOME)
        return
    }
    exit.pressAgain()
}

/** 切换一级 Tab，保留各 Tab 的记忆，焦点停在侧栏。 */
private fun switchTab(nav: NavHostController, registry: TvFocusRegistry, route: String) {
    val currentRoute = nav.currentDestination?.route ?: return
    if (currentRoute == route || currentRoute !in TvRoutes.TABS) return
    registry.pageScope?.isPageFocusRestoreCancelled = true
    registry.skipInitialFocus = true
    nav.navigate(route) {
        popUpTo(nav.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** 「再按一次返回键退出」：2 秒内再按一次才退出应用（开发说明 §8 第 5 条）。 */
class TvExitGuard(private val activity: ComponentActivity, private val toast: TvToast) {
    private var armedAt = 0L

    fun reset() { armedAt = 0L }

    fun pressAgain() {
        val now = System.currentTimeMillis()
        if (now - armedAt < EXIT_CONFIRM_WINDOW_MS) {
            activity.finish()
            return
        }
        armedAt = now
        toast.show(EXIT_HINT)
    }
}
