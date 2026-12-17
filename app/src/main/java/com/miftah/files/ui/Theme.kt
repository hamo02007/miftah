package com.miftah.files.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

/** لوحة الألوان: أسود ملكي + ذهبي + برجاندي */
object Lux {
    val Bg = Color(0xFF0B0B0D)
    val Card = Color(0xFF18181B)
    val Gold = Color(0xFFD4AF37)
    val GoldLight = Color(0xFFF1D98A)
    val GoldDeep = Color(0xFF9C7A1F)
    val Burgundy = Color(0xFF800020)
    val BurgundyDeep = Color(0xFF4A0E1C)
    val Wine = Color(0xFF6D1A36)
    val Danger = Color(0xFFE0566E)
    val Cream = Color(0xFFF5F5F0)
    val Dim = Color(0xA6F5F5F0)
    val Faint = Color(0x4DF5F5F0)
    val Line = Color(0x26D4AF37)

    val goldBrush: Brush = Brush.linearGradient(listOf(GoldLight, Gold, GoldDeep))
    val goldPill: Brush = Brush.verticalGradient(listOf(GoldLight, Gold))
    val wineBrush: Brush = Brush.verticalGradient(listOf(Color(0xFFA3123A), Burgundy))
    val tileBrush: Brush = Brush.linearGradient(listOf(Wine, BurgundyDeep))
}

object Fonts {
    var body: FontFamily = FontFamily.Default
        private set
    var display: FontFamily = FontFamily.Default
        private set
    val mono: FontFamily = FontFamily.Monospace
    private var ready = false

    @OptIn(ExperimentalTextApi::class)
    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val have: Set<String> = try { ctx.assets.list("fonts")?.toSet() ?: emptySet() } catch (_: Throwable) { emptySet() }
        fun f(file: String, w: FontWeight): Font? =
            if (file in have) Font(path = "fonts/$file", assetManager = ctx.assets, weight = w) else null
        val b = listOfNotNull(
            f("Tajawal-Regular.ttf", FontWeight.Normal),
            f("Tajawal-Medium.ttf", FontWeight.Medium),
            f("Tajawal-Bold.ttf", FontWeight.Bold)
        )
        if (b.isNotEmpty()) body = FontFamily(b)
        val d = listOfNotNull(f("Amiri-Regular.ttf", FontWeight.Normal), f("Amiri-Bold.ttf", FontWeight.Bold))
        display = if (d.isNotEmpty()) FontFamily(d) else body
    }
}

@OptIn(ExperimentalTextApi::class)
object Ty {
    private val dir = TextDirection.Content
    val largeTitle: TextStyle by lazy {
        TextStyle(brush = Lux.goldBrush, fontFamily = Fonts.display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 44.sp, textDirection = dir)
    }
    val title: TextStyle by lazy { TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp, textDirection = dir) }
    val nav: TextStyle by lazy { TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontWeight = FontWeight.Bold, fontSize = 16.sp, textDirection = dir) }
    val row: TextStyle by lazy { TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, textDirection = dir) }
    val body: TextStyle by lazy { TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontSize = 15.sp, lineHeight = 24.sp, textDirection = dir) }
    val caption: TextStyle by lazy { TextStyle(color = Lux.Dim, fontFamily = Fonts.body, fontSize = 12.sp, lineHeight = 17.sp, textDirection = dir) }
    val segment: TextStyle by lazy { TextStyle(fontFamily = Fonts.body, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    val gold: TextStyle by lazy { TextStyle(color = Lux.Gold, fontFamily = Fonts.body, fontWeight = FontWeight.Bold, fontSize = 14.sp, textDirection = dir) }
    val heading: TextStyle by lazy { TextStyle(color = Lux.GoldLight, fontFamily = Fonts.display, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 34.sp, textDirection = dir) }
    val mono: TextStyle by lazy { TextStyle(color = Lux.Cream, fontFamily = Fonts.mono, fontSize = 12.sp, lineHeight = 18.sp) }
}

@Composable
fun MiftahTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lux.Gold, onPrimary = Lux.Bg, secondary = Lux.Burgundy, onSecondary = Lux.Cream,
            background = Lux.Bg, onBackground = Lux.Cream, surface = Lux.Card, onSurface = Lux.Cream
        ),
        content = content
    )
}
