package com.zaoba.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 主题状态。
 *
 * [dark] 故意不是 state：它由 [ZaobaTheme] 每次重组时写入，
 * 再靠 `key(dark, scheme)` 强制整棵子树重建。这样颜色可以用顶层 getter，
 * 不必把几十处引用改成 CompositionLocal。
 */
object Palette {
    /** 0 = 跟随系统，1 = 日间，2 = 夜间 */
    var mode by mutableIntStateOf(0)

    /** 0 = 雾蓝，1 = 石墨，2 = 暖沙 */
    var scheme by mutableIntStateOf(0)

    /** 当前是否深色。只在 ZaobaTheme 里写 */
    var dark: Boolean = true
}

private fun brandOf(scheme: Int, dark: Boolean): Color = when (scheme) {
    // 石墨：纯中性，不抢内容
    1 -> if (dark) Color(0xFFB9BFC6) else Color(0xFF474D55)
    // 暖沙：低饱和沙褐，比金色沉
    2 -> if (dark) Color(0xFFD9BD93) else Color(0xFF8A6438)
    // 雾蓝：默认
    else -> if (dark) Color(0xFFA8C4E8) else Color(0xFF3E6FA8)
}

private fun brandDimOf(scheme: Int, dark: Boolean): Color = when (scheme) {
    1 -> if (dark) Color(0xFF6C7279) else Color(0xFFA6ACB4)
    2 -> if (dark) Color(0xFF8A7350) else Color(0xFFC7AE87)
    else -> if (dark) Color(0xFF5A6E88) else Color(0xFF9DB8D6)
}

val Brand: Color get() = brandOf(Palette.scheme, Palette.dark)
val BrandDim: Color get() = brandDimOf(Palette.scheme, Palette.dark)
val BrandGhost: Color get() = Brand.copy(alpha = if (Palette.dark) 0.12f else 0.09f)

val BgDeep: Color get() = if (Palette.dark) Color(0xFF14181F) else Color(0xFFF7F8F6)
val Surface1: Color get() = if (Palette.dark) Color(0xFF1C2129) else Color(0xFFFFFFFF)
val Surface2: Color get() = if (Palette.dark) Color(0xFF252B34) else Color(0xFFEFF1ED)
val Surface3: Color get() = if (Palette.dark) Color(0xFF2E3540) else Color(0xFFE5E8E2)
val Border: Color get() = if (Palette.dark) Color(0xFF2E343D) else Color(0xFFDFE2DC)

val TextMain: Color get() = if (Palette.dark) Color(0xFFE7E9EC) else Color(0xFF1A1C20)
val TextDim: Color get() = if (Palette.dark) Color(0xFF9BA2AC) else Color(0xFF5C6169)
val TextFaint: Color get() = if (Palette.dark) Color(0xFF7C848F) else Color(0xFF858B93)

private fun schemeFor(dark: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = Brand,
            onPrimary = BgDeep,
            primaryContainer = Color(0xFF25303D),
            onPrimaryContainer = Brand,
            background = BgDeep,
            onBackground = TextMain,
            surface = Surface1,
            onSurface = TextMain,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextDim,
            outline = Border,
            error = Color(0xFFD98B7A),
            onError = Color(0xFF1A0B08)
        )
    } else {
        lightColorScheme(
            primary = Brand,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD8E4F2),
            onPrimaryContainer = Color(0xFF1B3A5C),
            background = BgDeep,
            onBackground = TextMain,
            surface = Surface1,
            onSurface = TextMain,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextDim,
            outline = Border,
            error = Color(0xFFB3453A),
            onError = Color(0xFFFFFFFF)
        )
    }

/** 统一卡片刻法：底色 + 极细描边。只靠色块会显得平，加线才有层次 */
fun Modifier.card(bg: Color = Surface1, radius: Dp = 16.dp): Modifier = this
    .background(bg, RoundedCornerShape(radius))
    .border(0.5.dp, Border, RoundedCornerShape(radius))

@Composable
fun ZaobaTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (Palette.mode) {
        1 -> false
        2 -> true
        else -> systemDark
    }
    Palette.dark = dark

    val scheme = remember(dark, Palette.scheme) { schemeFor(dark) }

    MaterialTheme(colorScheme = scheme) {
        // 颜色是顶层 getter，不经过 colorScheme，必须靠 key 强制重建才生效
        key(dark, Palette.scheme) { content() }
    }
}
