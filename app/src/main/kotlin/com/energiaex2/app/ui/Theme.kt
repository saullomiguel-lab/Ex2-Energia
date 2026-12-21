package com.energiaex2.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Paleta de cores do Energia EX2, modo claro e escuro. */
@Immutable
data class Palette(
    val scr: Color, val ink: Color, val muted: Color, val line: Color,
    val card: Color, val card2: Color, val blue: Color, val track: Color, val tog: Color,
    val batt: Color, val e1: Color, val e2: Color, val e3: Color, val e4: Color, val idle: Color,
    val ok: Color, val test: Color, val miss: Color, val dark: Boolean,
)

val DarkPalette = Palette(
    scr = Color(0xFF121418), ink = Color(0xFFE7E9ED), muted = Color(0xFF959BA5), line = Color(0xFF2B2F36),
    card = Color(0xFF1E2127), card2 = Color(0xFF262A31), blue = Color(0xFF2F6BFF), track = Color(0xFF30343C), tog = Color(0xFF454A53),
    batt = Color(0xFF3FD15F), e1 = Color(0xFF3FD15F), e2 = Color(0xFF5B8CFF), e3 = Color(0xFFA27CF5), e4 = Color(0xFFF5B544), idle = Color(0xFF3A3E46),
    ok = Color(0xFF3CC96B), test = Color(0xFFF0A930), miss = Color(0xFFF2665F), dark = true,
)

val LightPalette = Palette(
    scr = Color(0xFFE9EDF2), ink = Color(0xFF1A1E25), muted = Color(0xFF6B727D), line = Color(0xFFD2D7DF),
    card = Color(0xFFF5F7FA), card2 = Color(0xFFFFFFFF), blue = Color(0xFF1F5EF2), track = Color(0xFFE0E4EA), tog = Color(0xFFC5CAD2),
    batt = Color(0xFF25B24C), e1 = Color(0xFF22B04B), e2 = Color(0xFF2F6BFF), e3 = Color(0xFF8B5CF6), e4 = Color(0xFFE8930C), idle = Color(0xFFC9CED6),
    ok = Color(0xFF1C9A47), test = Color(0xFFC77E06), miss = Color(0xFFCF3F38), dark = false,
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

object T {
    val c: Palette @Composable get() = LocalPalette.current
}

@Composable
fun EnergiaTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette, content = content)
}
