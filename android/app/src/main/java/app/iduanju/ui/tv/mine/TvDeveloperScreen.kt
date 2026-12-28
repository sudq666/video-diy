package app.iduanju.ui.tv.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.iduanju.IdjApp
import app.iduanju.ui.theme.IdjThemeColors
import app.iduanju.ui.tv.TvRoutes
import app.iduanju.ui.tv.components.LocalTvOverlayHost
import app.iduanju.ui.tv.components.TvButton
import app.iduanju.ui.tv.components.TvGroupHeader
import app.iduanju.ui.tv.components.TvIcon
import app.iduanju.ui.tv.components.TvListGroup
import app.iduanju.ui.tv.components.TvListRow
import app.iduanju.ui.tv.components.TvToggleSwitch
import app.iduanju.ui.tv.focus.LocalTvToast
import app.iduanju.ui.tv.focus.TvPage
import app.iduanju.ui.tv.focus.TvPageShell
import app.iduanju.ui.tv.theme.TvDimens

private const val PIN_LENGTH = 4
private const val MAX_TRIES = 5
private const val PAGE_KEY = "dev:pin"

/**
 * 「我的 → 开发者模式」：整页 4 位数字密码保护。
 * 未设密码时先设置；已设密码时验证后才能看到敏感开关（显示成人片源）与「修改密码」。
 * 离开本页（返回上级）自动重新上锁。
 */
@Composable
fun TvDeveloperScreen() {
    val settings = IdjApp.instance.settings
    var unlocked by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf(if (settings.hasDevPin) Prompt.VERIFY else Prompt.SETUP_NEW) }
    var pendingNew by remember { mutableStateOf("") }
    var tries by remember { mutableIntStateOf(0) }

    // 结构在「密码键盘 ↔ 开关列表」之间切换时重新落一次焦点，避免解锁后遥控器没有焦点可走。
    val registry = app.iduanju.ui.tv.focus.LocalTvRegistry.current
    androidx.compose.runtime.LaunchedEffect(unlocked, prompt) {
        val target = if (unlocked) "dev:row:adult" else "dev:digit:1"
        repeat(6) {
            if (registry.requestFocus(target)) return@LaunchedEffect
            kotlinx.coroutines.delay(60)
        }
    }

    TvPage(routeKey = TvRoutes.DEVELOPER, initialFocus = { "dev:digit:1" }) {
        TvPageShell {
            PageHeader()
            when {
                unlocked -> UnlockedBody(
                    onWantChangePin = { prompt = Prompt.REKEY_OLD; unlocked = false },
                )
                prompt == Prompt.LOCKED -> LockedOutHint()
                else -> PinPad(
                    prompt = prompt,
                    tries = tries,
                    onSubmit = { pin ->
                        when (prompt) {
                            Prompt.VERIFY, Prompt.REKEY_OLD -> {
                                if (settings.verifyDevPin(pin)) {
                                    tries = 0
                                    if (prompt == Prompt.REKEY_OLD) prompt = Prompt.REKEY_NEW else unlocked = true
                                } else {
                                    tries += 1
                                    if (tries >= MAX_TRIES) prompt = Prompt.LOCKED
                                }
                            }
                            Prompt.SETUP_NEW, Prompt.REKEY_NEW -> {
                                pendingNew = pin
                                prompt = if (prompt == Prompt.REKEY_NEW) Prompt.REKEY_CONFIRM else Prompt.SETUP_CONFIRM
                            }
                            Prompt.SETUP_CONFIRM, Prompt.REKEY_CONFIRM -> {
                                if (pendingNew == pin) {
                                    settings.setDevPin(pin)
                                    pendingNew = ""
                                    tries = 0
                                    unlocked = true
                                } else {
                                    pendingNew = ""
                                    prompt = if (prompt == Prompt.REKEY_CONFIRM) Prompt.REKEY_NEW else Prompt.SETUP_NEW
                                }
                            }
                            Prompt.LOCKED -> Unit
                        }
                    },
                )
            }
        }
    }
}

private enum class Prompt { VERIFY, SETUP_NEW, SETUP_CONFIRM, REKEY_OLD, REKEY_NEW, REKEY_CONFIRM, LOCKED }

@Composable
private fun PageHeader() {
    Column(Modifier.padding(top = TvDimens.spaceXs, bottom = TvDimens.spaceMd)) {
        Text("开发者模式", color = IdjThemeColors.text, fontSize = TvDimens.textTitle, fontWeight = FontWeight.ExtraBold)
        Text(
            "此页面受 4 位数字密码保护，敏感开关集中在这里，主界面不会出现",
            color = IdjThemeColors.secondary, fontSize = TvDimens.textSmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** 密码键盘：4 个输入位 + 3×4 数字键盘；输满 4 位自动提交。 */
@Composable
private fun PinPad(prompt: Prompt, tries: Int, onSubmit: (String) -> Unit) {
    var input by remember(prompt) { mutableStateOf("") }
    val title = when (prompt) {
        Prompt.VERIFY -> "请输入开发者模式密码"
        Prompt.SETUP_NEW -> "首次使用，请设置 4 位数字密码"
        Prompt.SETUP_CONFIRM -> "请再输入一次确认"
        Prompt.REKEY_OLD -> "请输入当前密码"
        Prompt.REKEY_NEW -> "请输入新密码"
        Prompt.REKEY_CONFIRM -> "请再输入一次新密码"
        Prompt.LOCKED -> ""
    }
    val submit: (String) -> Unit = { pin -> onSubmit(pin); input = "" }
    Text(title, color = IdjThemeColors.text, fontSize = TvDimens.textBody, fontWeight = FontWeight.SemiBold)
    Row(Modifier.padding(vertical = TvDimens.spaceMd), horizontalArrangement = Arrangement.spacedBy(TvDimens.spaceSm)) {
        repeat(PIN_LENGTH) { index ->
            val filled = index < input.length
            Box(
                Modifier.size(width = 44.dp, height = 52.dp)
                    .background(if (filled) IdjThemeColors.accentSoft else Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (filled) "●" else "", color = IdjThemeColors.accent, fontSize = TvDimens.textTitle, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (tries > 0) {
        Text("密码错误，还可尝试 ${(MAX_TRIES - tries).coerceAtLeast(0)} 次", color = IdjThemeColors.secondary, fontSize = TvDimens.textSmall)
    }
    Spacer(Modifier.height(TvDimens.spaceMd))
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("删除", "0", "清空"))
    rows.forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(TvDimens.spaceSm), modifier = Modifier.padding(bottom = TvDimens.spaceSm)) {
            line.forEach { key ->
                TvButton("dev:digit:$key", key, {
                    when (key) {
                        "删除" -> input = input.dropLast(1)
                        "清空" -> input = ""
                        else -> if (input.length < PIN_LENGTH) {
                            input += key
                            if (input.length == PIN_LENGTH) submit(input)
                        }
                    }
                })
            }
        }
    }
    Text(
        "连续输错 $MAX_TRIES 次后本页会锁定，按返回键退出即可重新来过",
        color = Color.White.copy(alpha = 0.35f), fontSize = TvDimens.textSmall,
        modifier = Modifier.padding(top = TvDimens.spaceSm),
    )
}

@Composable
private fun LockedOutHint() {
    Column(Modifier.padding(top = TvDimens.spaceXl)) {
        Text("已连续输错 $MAX_TRIES 次，开发者模式已锁定", color = IdjThemeColors.text, fontSize = TvDimens.textTitle, fontWeight = FontWeight.Bold)
        Text("按遥控器返回键退出本页即可，重新进入后可再次尝试", color = IdjThemeColors.secondary, fontSize = TvDimens.textBody, modifier = Modifier.padding(top = 6.dp))
    }
}

/** 已验证后的内容：敏感开关 + 修改密码 + 说明。 */
@Composable
private fun UnlockedBody(onWantChangePin: () -> Unit) {
    val app = IdjApp.instance
    val settings = app.settings
    val host = LocalTvOverlayHost.current
    val toast = LocalTvToast.current
    val adult = settings.adultUnlocked
    val adultSubCount = app.plugins.subscriptions.sumOf { sub -> sub.plugins.count { it.adult == true } }
    val adultPluginCount = app.plugins.plugins.count { it.adult }

    TvGroupHeader("敏感开关")
    TvListGroup(Modifier.fillMaxWidth()) {
        TvListRow(
            key = "dev:row:adult",
            title = "显示成人片源（18+）",
            onClick = {
                if (adult) {
                    settings.adultUnlocked = false
                    toast.show("已隐藏成人片源")
                } else {
                    host.confirm(
                        title = "显示成人片源？",
                        message = "开启后首页、搜索与「线路」里才会出现 18+ 的订阅源，随时可以在本页关掉。",
                        confirmLabel = "确认开启",
                    ) {
                        settings.adultUnlocked = true
                        toast.show("已开启成人片源")
                    }
                }
            },
            icon = TvIcon.Movie,
            subtitle = if (adult) {
                "已开启 · 按 OK 立即隐藏"
            } else {
                "默认隐藏 · 已装 $adultPluginCount 个，订阅含 $adultSubCount 个"
            },
            trailing = { TvToggleSwitch(adult) },
        )
    }

    Spacer(Modifier.height(TvDimens.spaceXl))
    TvGroupHeader("密码")
    TvListGroup(Modifier.fillMaxWidth()) {
        TvListRow(
            key = "dev:row:change-pin",
            title = "修改密码",
            onClick = onWantChangePin,
            icon = TvIcon.Key,
            subtitle = "先验证当前密码，再设置新的 4 位数字密码",
        )
        TvListRow(
            key = "dev:row:relock",
            title = "离开本页后重新上锁",
            onClick = { toast.show("返回上级后本页立即重新上锁") },
            icon = TvIcon.Restore,
            subtitle = "每次从「我的」进入开发者模式都要重新输密码",
        )
    }
}
