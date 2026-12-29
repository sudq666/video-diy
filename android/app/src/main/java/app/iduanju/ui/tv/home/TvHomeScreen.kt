package app.iduanju.ui.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.ui.Routes
import app.iduanju.ui.home.BoardCache
import app.iduanju.ui.home.HomeCacheRevision
import app.iduanju.ui.home.HomeFeedState
import app.iduanju.ui.theme.IdjThemeColors
import app.iduanju.ui.tv.TvRoutes
import app.iduanju.ui.tv.components.LocalTvOverlayHost
import app.iduanju.ui.tv.components.TvButton
import app.iduanju.ui.tv.components.TvChipRow
import app.iduanju.ui.tv.components.TvIcon
import app.iduanju.ui.tv.components.TvIconView
import app.iduanju.ui.tv.components.TvInkUnderline
import app.iduanju.ui.tv.components.TvMenuOption
import app.iduanju.ui.tv.components.TvPosterCard
import app.iduanju.ui.tv.focus.LocalTvNavigate
import app.iduanju.ui.tv.focus.TvPage
import app.iduanju.ui.tv.focus.tvFocus
import app.iduanju.ui.tv.theme.TvDimens
import kotlinx.coroutines.delay

/** 影视仓风格：一行 5 列竖版海报。 */
private const val COLUMNS = 5
private const val COLUMN_GAP_DP = 12
private const val CLOCK_REFRESH_MS = 20_000L

private const val HOME_EMPTY_KEY = "home:empty:install"

/**
 * 电视首页（影视仓风格）：顶部「当前订阅源的分类」纯文字 Tab + 图标工具条 + 5 列海报墙。
 * 「线路」与顶部分类共用同一份已启用订阅源，关掉的订阅源不会出现在任何一处。
 */
@Composable
fun TvHomeScreen(state: TvHomeState = viewModel(), feed: HomeFeedState = viewModel()) {
    val entries = rememberTvHomeEntries(feed)
    val context = state.resolve(feed, entries)
    val isContentLoading = HomeBoardLoaders(feed, context)
    val firstKey = remember(context.page?.key, context.page?.tabs) {
        categoriesOf(context).firstOrNull()?.key
    } ?: HOME_EMPTY_KEY
    TvPage(routeKey = TvRoutes.HOME, initialFocus = { firstKey }) {
        WarehouseBody(context, state, isContentLoading)
    }
}

/** 顶部分类：一个 Tab 就是一个分类，选中后网格展示该分类下的内容。 */
private data class HomeCat(val key: String, val label: String, val boardIds: List<String>)

/**
 * 分类来源规则：订阅源给了多个分组 Tab 就用分组名，并把该分组下所有榜单拼成一面墙；
 * 只给一个分组时用分组下的榜单/分类，这样不同插件都能得到「一行多个分类」的影视仓观感。
 */
private fun categoriesOf(ctx: TvHomeContext): List<HomeCat> {
    val page = ctx.page ?: return emptyList()
    if (page.tabs.size > 1) {
        return page.tabs.map { tab -> HomeCat("tab:${tab.id}", tab.label, tab.boards.map { it.id }) }
    }
    val boards = page.standaloneBoards.ifEmpty { page.tabs.firstOrNull()?.boards.orEmpty() }
    return boards.map { board -> HomeCat("board:${board.id}", board.title, listOf(board.id)) }
}

@Composable
private fun WarehouseBody(context: TvHomeContext, state: TvHomeState, isContentLoading: Boolean) {
    val navigate = LocalTvNavigate.current
    val page = context.page
    if (page == null) {
        Column(Modifier.fillMaxSize().padding(start = TvDimens.safeX, end = TvDimens.safeX, top = TvDimens.safeY)) {
            HomeEmptyState(onInstall = { navigate(TvRoutes.SOURCES) })
        }
        return
    }
    val cats = remember(page.key, page.tabs, page.standaloneBoards) { categoriesOf(context) }
    var catKey by rememberSaveable(page.key) { mutableStateOf<String?>(null) }
    val cat = cats.firstOrNull { it.key == catKey } ?: cats.firstOrNull()

    Column(Modifier.fillMaxSize().padding(start = TvDimens.safeX, end = TvDimens.safeX, top = TvDimens.safeY)) {
        HomeHeader(page.label, cats, cat?.key, onSelect = { picked ->
            catKey = picked.key
            page.tabs.firstOrNull { "tab:${it.id}" == picked.key }?.let { state.selectTab(it.id) }
        })
        HomeToolbar(context, state)
        if (page.isUnsupported) {
            HomeUnsupportedPage(page.label)
            return@Column
        }
        PosterWall(cat, isContentLoading, page.label)
    }
}

/** 顶部一行：左侧当前订阅源的分类文字 Tab，右侧日期时钟。 */
@Composable
private fun HomeHeader(sourceLabel: String, cats: List<HomeCat>, selectedKey: String?, onSelect: (HomeCat) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = TvDimens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvChipRow(Modifier.weight(1f)) {
            cats.forEach { cat ->
                HomeTextTab(cat.key, cat.label, selected = cat.key == selectedKey) { onSelect(cat) }
            }
        }
        Spacer(Modifier.width(TvDimens.spaceMd))
        Column(horizontalAlignment = Alignment.End) {
            HomeClock()
            Text(sourceLabel, color = Color.White.copy(alpha = 0.35f), fontSize = TvDimens.textSmall, fontWeight = FontWeight.Medium)
        }
    }
}

/** 影视仓式文字 Tab：未选中为灰字，选中为白字加主题色手绘下划线，聚焦时提亮。 */
@Composable
private fun HomeTextTab(key: String, label: String, selected: Boolean, onClick: () -> Unit) {
    val focus = tvFocus(key = key, onClick = onClick, shape = RoundedCornerShape(6.dp), focusScale = 1.04f)
    val color = when {
        focus.focused -> IdjThemeColors.text
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.55f)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = focus.modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Text(
            label, color = color, fontSize = TvDimens.textBody, maxLines = 1,
            fontWeight = if (selected || focus.focused) FontWeight.Bold else FontWeight.Normal,
        )
        if (selected || focus.focused) TvInkUnderline(Modifier.padding(top = 2.dp))
        else Spacer(Modifier.padding(top = 9.dp))
    }
}

/** 右上角时间：每 20 秒刷新一次。 */
@Composable
private fun HomeClock() {
    var text by remember { mutableStateOf(currentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            text = currentClock()
            delay(CLOCK_REFRESH_MS)
        }
    }
    Text(text, color = IdjThemeColors.text, fontSize = TvDimens.textBody, fontWeight = FontWeight.SemiBold)
}

private fun currentClock(): String {
    val cal = java.util.Calendar.getInstance()
    val hour = cal.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
    val minute = cal.get(java.util.Calendar.MINUTE).toString().padStart(2, '0')
    val week = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1]
    return "$hour:$minute  $week"
}

/** 图标工具条：「线路」等于切换订阅源，只列已打开的订阅源。 */
@Composable
private fun HomeToolbar(context: TvHomeContext, state: TvHomeState) {
    val navigate = LocalTvNavigate.current
    val host = LocalTvOverlayHost.current
    val openLines: () -> Unit = {
        val options = context.entries.flatMap { entry ->
            entry.pages.map { source ->
                TvMenuOption(source.key, source.label, detail = entry.label.takeIf { entry.isFolder }, isSelected = source.key == context.page?.key) {
                    state.selectPage(source.key)
                }
            }
        }
        host.menu(title = "线路", subtitle = "选择订阅源", options = options)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = TvDimens.spaceSm),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolItem("home:tool:history", "历史", TvIcon.History) { navigate(TvRoutes.HISTORY) }
        ToolItem("home:tool:search", "搜索", TvIcon.Search) { navigate(TvRoutes.SEARCH) }
        ToolItem("home:tool:discover", "找剧", TvIcon.Grid) { navigate(TvRoutes.DISCOVER) }
        ToolItem("home:tool:fav", "收藏", TvIcon.Heart) { navigate(TvRoutes.FAVORITES) }
        ToolItem("home:tool:line", "线路", TvIcon.Dns, openLines)
        ToolItem("home:tool:config", "配置", TvIcon.Filter) { navigate(TvRoutes.SOURCES) }
        ToolItem("home:tool:mine", "我的", TvIcon.Person) { navigate(TvRoutes.MINE) }
    }
}

@Composable
private fun ToolItem(key: String, label: String, icon: TvIcon, onClick: () -> Unit) {
    TvButton(key, label, onClick, icon = { TvIconView(icon, tint = IdjThemeColors.secondary, size = 15.dp) }, horizontalPadding = 12.dp)
}

/** 5 列海报墙：按屏幕宽度均分铺满；内容较多时末行给出「查看全部」。 */
@Composable
private fun PosterWall(cat: HomeCat?, isContentLoading: Boolean, sourceLabel: String) {
    val navigate = LocalTvNavigate.current
    val boardIds = cat?.boardIds.orEmpty()
    // 同一分类下可能挂多个榜单：按榜单顺序拼接，并用 seriesId 去重，避免重复海报。
    val items: List<HGSeries> = remember(boardIds, HomeCacheRevision.value) {
        val seen = LinkedHashSet<String>()
        boardIds.flatMap { id -> BoardCache.items[id].orEmpty() }.filter { seen.add(it.seriesId) }
    }
    val width = posterWidth()
    val rows = remember(items) { items.chunked(COLUMNS) }
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(top = TvDimens.spaceXl)) {
            Text(
                if (isContentLoading) "正在加载「${cat?.label ?: sourceLabel}」…" else "这个分类暂时没有内容",
                color = IdjThemeColors.secondary, fontSize = TvDimens.textBody,
            )
        }
        return
    }
    val wallTitle = cat?.label ?: sourceLabel
    LazyColumn(Modifier.fillMaxSize().padding(top = TvDimens.spaceSm)) {
        itemsIndexed(rows) { rowIndex, row ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = TvDimens.spaceMd),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP_DP.dp),
            ) {
                row.forEach { series ->
                    TvPosterCard(
                        series = series,
                        key = "home:wall:${series.seriesId}",
                        onClick = { navigate(Routes.detail(series.seriesId)) },
                        width = width,
                        zone = "home:wall",
                    )
                }
            }
            if (rowIndex == rows.lastIndex && items.size > COLUMNS * 2) {
                Row(Modifier.fillMaxWidth().padding(bottom = TvDimens.spaceLg)) {
                    TvButton("home:wall:all", "查看全部（${items.size}）", {
                        items.forEach { app.iduanju.data.Catalog.rememberPreview(it.seriesId, it.title, it.cover) }
                        navigate(TvRoutes.collection(wallTitle, items.map { it.seriesId }))
                    }, icon = { TvIconView(TvIcon.ChevronRight, tint = IdjThemeColors.secondary, size = 15.dp) })
                }
            }
        }
    }
}

/** 按屏幕宽度均分 5 列，不同分辨率电视都能铺满。 */
@Composable
private fun posterWidth(): Dp {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val available = screenWidthDp - TvDimens.safeX.value * 2 - COLUMN_GAP_DP * (COLUMNS - 1)
    return (available / COLUMNS).coerceAtLeast(96f).dp
}
