package me.magnum.melonds.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import me.magnum.melonds.R

val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
    Font(R.font.space_grotesk, FontWeight.ExtraBold),
)

val SpaceGroteskExtraBold = FontFamily(
    Font(R.font.space_grotesk, FontWeight.ExtraBold),
)

@Volatile
private var cachedSpaceGroteskExtraBoldTypeface: Typeface? = null

fun spaceGroteskExtraBoldTypeface(context: Context): Typeface {
    cachedSpaceGroteskExtraBoldTypeface?.let { return it }
    val base = runCatching { ResourcesCompat.getFont(context, R.font.space_grotesk) }.getOrNull()
        ?: Typeface.create("sans-serif", Typeface.BOLD)
    val bold = Typeface.create(base, Typeface.BOLD)
    cachedSpaceGroteskExtraBoldTypeface = bold
    return bold
}

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

val WatermelonMono = FontFamily.Monospace
