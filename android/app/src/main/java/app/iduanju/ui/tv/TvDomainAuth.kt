package app.iduanju.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.components.DomainAuthHost
import app.iduanju.ui.theme.IdjThemeColors
import app.iduanju.ui.tv.components.TvButton
import app.iduanju.ui.tv.components.TvButtonTone
import app.iduanju.ui.tv.theme.TvDimens

/**
 * TV 域名授权确认面板：作为主树 TvOverlayHost 的 Center 弹层内容渲染，
 * 按钮走 TV 焦点体系，可被遥控器聚焦并显示高亮环；不再使用 Compose 独立 Dialog（脱离主树焦点 scope）。
 */
@Composable
internal fun TvDomainAuthPanel(req: DomainAuthHost.Pending) {
    val c = IdjThemeColors
    Column(verticalArrangement = Arrangement.spacedBy(TvDimens.spaceLg)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(c.bg.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                req.host,
                color = c.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
            )
        }

        req.wildcard?.let {
            Text(
                "授权范围：$it（含子域名）",
                color = c.tertiary,
                fontSize = TvDimens.textSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(
            "授权后会自动保存到该插件的「域名权限」列表。",
            color = c.secondary,
            fontSize = TvDimens.textSmall,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TvDimens.spaceMd)) {
            if (req.wildcard != null) {
                TvButton(
                    "domain:wildcard", "允许子域名", tone = TvButtonTone.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { req.finish(DomainAuthHost.Decision.ALLOW_WILDCARD) },
                )
                TvButton(
                    "domain:host", "仅允许本站", tone = TvButtonTone.Glass,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { req.finish(DomainAuthHost.Decision.ALLOW_HOST) },
                )
            } else {
                TvButton(
                    "domain:host", "允许本站", tone = TvButtonTone.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { req.finish(DomainAuthHost.Decision.ALLOW_HOST) },
                )
            }
            TvButton(
                "domain:deny", "拒绝", tone = TvButtonTone.Glass,
                modifier = Modifier.fillMaxWidth(),
                onClick = { req.finish(DomainAuthHost.Decision.DENY) },
            )
        }
    }
}
