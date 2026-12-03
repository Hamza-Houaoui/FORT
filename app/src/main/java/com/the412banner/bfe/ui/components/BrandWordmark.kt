package com.the412banner.bfe.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The app's brand name across headers, dialogs, About, and launcher labels. */
const val BRAND_NAME = "FORT"

/**
 * The FORT brand wordmark (Shield Badge + FORT):
 * a crisp vector fortress shield with a geometric F on the left (scaled cleanly to [fontSize])
 * paired with bold, tracked "FORT" lettering whose accent and glow follow the active palette.
 */
@Composable
fun BrandWordmark(modifier: Modifier = Modifier, fontSize: TextUnit = 20.sp) {
    val accent = MaterialTheme.colorScheme.primary
    val accent2 = MaterialTheme.colorScheme.tertiary
    val ink = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    val badgeSize = with(density) { (fontSize * 1.25f).toDp() }
    val gap = with(density) { (fontSize * 0.34f).toDp() }

    val text = remember(accent, ink, fontSize) {
        val lead = SpanStyle(
            color = accent,
            fontWeight = FontWeight.Black,
            shadow = Shadow(color = accent.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = 12f),
        )
        val rest = SpanStyle(
            color = ink,
            fontWeight = FontWeight.ExtraBold,
        )
        buildAnnotatedString {
            withStyle(lead) { append("F") }
            withStyle(rest) { append("ORT") }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        FortShieldBadge(
            accent = accent,
            accent2 = accent2,
            ink = ink,
            modifier = Modifier.size(badgeSize),
        )
        Spacer(Modifier.width(gap))
        Text(
            text = text,
            fontSize = fontSize,
            letterSpacing = fontSize * 0.14f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FortShieldBadge(
    accent: Color,
    accent2: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.06f)
            lineTo(w * 0.90f, h * 0.21f)
            lineTo(w * 0.90f, h * 0.52f)
            cubicTo(w * 0.90f, h * 0.74f, w * 0.72f, h * 0.88f, w * 0.50f, h * 0.95f)
            cubicTo(w * 0.28f, h * 0.88f, w * 0.10f, h * 0.74f, w * 0.10f, h * 0.52f)
            lineTo(w * 0.10f, h * 0.21f)
            close()
        }
        // Soft translucent shield fill
        drawPath(
            path = shield,
            brush = Brush.linearGradient(
                colors = listOf(accent.copy(alpha = 0.30f), accent2.copy(alpha = 0.16f)),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
        )
        // Crisp luminous shield border
        drawPath(
            path = shield,
            brush = Brush.linearGradient(
                colors = listOf(accent, accent2.copy(alpha = 0.85f)),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
            style = Stroke(width = (w * 0.075f).coerceAtLeast(1.2f), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Geometric F inside shield
        val letterF = Path().apply {
            moveTo(w * 0.34f, h * 0.29f)
            lineTo(w * 0.69f, h * 0.29f)
            lineTo(w * 0.69f, h * 0.40f)
            lineTo(w * 0.46f, h * 0.40f)
            lineTo(w * 0.46f, h * 0.49f)
            lineTo(w * 0.64f, h * 0.49f)
            lineTo(w * 0.64f, h * 0.60f)
            lineTo(w * 0.46f, h * 0.60f)
            lineTo(w * 0.46f, h * 0.76f)
            lineTo(w * 0.34f, h * 0.76f)
            close()
        }
        drawPath(path = letterF, color = ink)
    }
}
