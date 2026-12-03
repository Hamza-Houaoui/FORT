package com.the412banner.bfe.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.the412banner.bfe.ui.theme.GlassLevel
import com.the412banner.bfe.ui.theme.LocalGlass
import com.the412banner.bfe.ui.theme.LocalHazeState
import com.the412banner.bfe.ui.theme.LocalReducedMotion
import com.the412banner.bfe.ui.theme.glass
import com.the412banner.bfe.ui.theme.glassShadow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * The 6 selectable glassmorphism bottom navigation bar tap-feedback styles.
 * Configured in Settings → Appearance → Navigation bar and applied to both Home and File Manager bars.
 */
enum class NavBarStyle(val id: String, val label: String, val subtitle: String) {
    LIQUID_GLASS("liquid_glass", "Liquid Glass", "Soft, smooth, buttery morph"),
    NEON_LENS("neon_lens", "Neon Lens", "Glowing neon lens on tap"),
    BOUNCE("bounce", "Bounce", "Bouncy elastic pop-up bubble"),
    NEON_WAVE("neon_wave", "Neon Wave", "Top neon border ripples upward"),
    SPOTLIGHT("spotlight", "Spotlight", "Focused light beam on active tab"),
    FLOATING("floating", "Floating", "Glowing button lifts above bar"),
    ;

    companion object {
        val DEFAULT = LIQUID_GLASS
        fun byId(id: String?): NavBarStyle = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** Persisted [NavBarStyle] backed by default SharedPreferences + Compose state for live switching. */
object NavBarSettings {
    private const val PREF_KEY = "nav_bar_style"

    var style by mutableStateOf(NavBarStyle.DEFAULT)
        private set

    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        style = NavBarStyle.byId(prefs.getString(PREF_KEY, null))
        loaded = true
    }

    fun setStyle(ctx: Context, next: NavBarStyle) {
        style = next
        loaded = true
        PreferenceManager.getDefaultSharedPreferences(ctx)
            .edit()
            .putString(PREF_KEY, next.id)
            .apply()
    }
}

/** One item in [AnimatedGlassNavBar]. */
data class NavBarItem(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val highlighted: Boolean = false,
    val menu: (@Composable () -> Unit)? = null,
)

/**
 * Glassmorphism floating bottom navigation bar with 6 selectable tap-feedback styles ([NavBarStyle]).
 * Colors automatically follow the active palette's `primary` accent and Aurora [LocalGlass] tokens.
 */
@Composable
fun AnimatedGlassNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    style: NavBarStyle = NavBarSettings.style,
    compact: Boolean = items.size > 5,
    useHaze: Boolean = true,
) {
    if (items.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val reduced = LocalReducedMotion.current
    val g = LocalGlass.current
    val accent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val indexSpec = remember(style, reduced) {
        if (reduced) tween<Float>(0)
        else when (style) {
            NavBarStyle.LIQUID_GLASS -> spring(dampingRatio = 0.78f, stiffness = 360f)
            NavBarStyle.NEON_LENS -> spring(dampingRatio = 0.70f, stiffness = 420f)
            NavBarStyle.BOUNCE -> spring(dampingRatio = 0.48f, stiffness = 320f)
            NavBarStyle.NEON_WAVE -> spring(dampingRatio = 0.72f, stiffness = 340f)
            NavBarStyle.SPOTLIGHT -> spring(dampingRatio = 0.78f, stiffness = 440f)
            NavBarStyle.FLOATING -> spring(dampingRatio = 0.60f, stiffness = 360f)
        }
    }
    val animIndex by animateFloatAsState(safeIndex.toFloat(), indexSpec, label = "navIdx")
    val travel = abs(animIndex - safeIndex.toFloat()).coerceIn(0f, 1.5f)

    val barHeight = if (compact) 58.dp else 62.dp
    val needsHeadroom = style == NavBarStyle.BOUNCE || style == NavBarStyle.FLOATING || style == NavBarStyle.NEON_WAVE
    val headroom by animateDpAsState(if (needsHeadroom) 24.dp else 4.dp, label = "navHeadroom")
    val pillShape = RoundedCornerShape(32.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight + headroom),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val pillWidth = maxWidth
        val slotWidth = pillWidth / items.size
        val haze = if (useHaze) LocalHazeState.current else null

        // ── Base Glass Pill Container ──
        val baseModifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .glassShadow(pillShape, g.shadow, spread = 12.dp)
            .glass(pillShape, GlassLevel.Floating, haze = haze)

        Box(modifier = baseModifier) {
            // Style-specific background & glow overlays drawn inside the pill
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val slotPx = w / items.size
                val cx = (animIndex + 0.5f) * slotPx
                val cy = h / 2f

                when (style) {
                    NavBarStyle.LIQUID_GLASS -> {
                        val stretch = 1f + travel * 0.24f
                        val capW = (slotPx * 0.86f * stretch).coerceAtMost(w * 0.42f)
                        val capH = (h * 0.80f) / (1f + travel * 0.08f)
                        val left = (cx - capW / 2f).coerceIn(4.dp.toPx(), w - capW - 4.dp.toPx())
                        val top = cy - capH / 2f
                        val r = capH / 2f
                        // Soft frosted droplet fill
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to accent.copy(alpha = if (g.palette.dark) 0.34f else 0.24f),
                                0.55f to Color.White.copy(alpha = if (g.palette.dark) 0.14f else 0.45f),
                                1f to accent.copy(alpha = if (g.palette.dark) 0.22f else 0.14f),
                                startY = top,
                                endY = top + capH,
                            ),
                            topLeft = Offset(left, top),
                            size = Size(capW, capH),
                            cornerRadius = CornerRadius(r, r),
                        )
                        // Specular glass rim
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (g.palette.dark) 0.55f else 0.85f),
                                1f to accent.copy(alpha = 0.28f),
                                startY = top,
                                endY = top + capH,
                            ),
                            topLeft = Offset(left, top),
                            size = Size(capW, capH),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }

                    NavBarStyle.NEON_LENS -> {
                        val lensW = slotPx * 0.86f
                        val lensH = h * 0.78f
                        val left = cx - lensW / 2f
                        val top = cy - lensH / 2f
                        val r = lensH / 2f
                        // Outer neon halo glow
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to accent.copy(alpha = 0.45f),
                                0.65f to accent.copy(alpha = 0.14f),
                                1f to Color.Transparent,
                                center = Offset(cx, cy),
                                radius = lensW * 0.85f,
                            ),
                            radius = lensW * 0.85f,
                            center = Offset(cx, cy),
                        )
                        // Translucent dark neon lens fill
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to accent.copy(alpha = 0.30f),
                                1f to accent.copy(alpha = 0.12f),
                                startY = top,
                                endY = top + lensH,
                            ),
                            topLeft = Offset(left, top),
                            size = Size(lensW, lensH),
                            cornerRadius = CornerRadius(r, r),
                        )
                        // Bright neon border
                        drawRoundRect(
                            color = accent.copy(alpha = 0.85f),
                            topLeft = Offset(left, top),
                            size = Size(lensW, lensH),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }

                    NavBarStyle.SPOTLIGHT -> {
                        val topBeamW = (slotPx * 0.36f).coerceAtLeast(18.dp.toPx())
                        val botBeamW = slotPx * 0.92f
                        // Glowing top emitter bar
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(cx - topBeamW / 2f, 0f),
                            size = Size(topBeamW, 3.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                        // Soft trapezoid light cone shining down
                        val beam = Path().apply {
                            moveTo(cx - topBeamW / 2f, 2.dp.toPx())
                            lineTo(cx + topBeamW / 2f, 2.dp.toPx())
                            lineTo(cx + botBeamW / 2f, h)
                            lineTo(cx - botBeamW / 2f, h)
                            close()
                        }
                        drawPath(
                            path = beam,
                            brush = Brush.verticalGradient(
                                0f to accent.copy(alpha = if (g.palette.dark) 0.44f else 0.30f),
                                0.65f to accent.copy(alpha = if (g.palette.dark) 0.14f else 0.10f),
                                1f to Color.Transparent,
                                startY = 0f,
                                endY = h,
                            ),
                        )
                    }

                    NavBarStyle.BOUNCE -> {
                        // Subtle glowing indicator dot anchored inside the bar under the popped bubble
                        drawCircle(
                            color = accent,
                            radius = 2.6.dp.toPx(),
                            center = Offset(cx, h - 7.dp.toPx()),
                        )
                    }

                    NavBarStyle.NEON_WAVE, NavBarStyle.FLOATING -> {
                        // Subtle under-glow inside the bar at cx
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to accent.copy(alpha = 0.24f),
                                1f to Color.Transparent,
                                center = Offset(cx, if (style == NavBarStyle.FLOATING) 8.dp.toPx() else cy),
                                radius = slotPx * 0.7f,
                            ),
                            radius = slotPx * 0.7f,
                            center = Offset(cx, if (style == NavBarStyle.FLOATING) 8.dp.toPx() else cy),
                        )
                    }
                }
            }
        }

        // ── Style 4: NEON WAVE — luminous pill border that bends upward into a wave crest above cx ──
        if (style == NavBarStyle.NEON_WAVE) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight + headroom),
            ) {
                val w = size.width
                val topY = headroom.toPx()
                val h = barHeight.toPx()
                val r = h / 2f
                val slotPx = w / items.size
                val cx = (animIndex + 0.5f) * slotPx
                val waveH = 11.dp.toPx()
                val sigma = (slotPx * 0.40f).coerceAtLeast(18.dp.toPx())

                val wavePath = Path().apply {
                    // Top edge from left corner to right corner with smooth Gaussian wave bump at cx
                    val steps = 72
                    val startX = r
                    val endX = w - r
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = startX + (endX - startX) * t
                        val dx = x - cx
                        val bump = waveH * exp(-(dx * dx) / (2f * sigma * sigma))
                        val y = topY - bump
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    // Right semicircle -> bottom edge -> left semicircle
                    cubicTo(w - r * 0.45f, topY, w, topY + r * 0.45f, w, topY + r)
                    cubicTo(w, topY + h - r * 0.45f, w - r * 0.45f, topY + h, w - r, topY + h)
                    lineTo(r, topY + h)
                    cubicTo(r * 0.45f, topY + h, 0f, topY + h - r * 0.45f, 0f, topY + r)
                    cubicTo(0f, topY + r * 0.45f, r * 0.45f, topY, r, topY)
                    close()
                }
                // Soft outer neon glow
                drawPath(
                    path = wavePath,
                    color = accent.copy(alpha = 0.28f),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                // Crisp inner neon stroke
                drawPath(
                    path = wavePath,
                    brush = Brush.horizontalGradient(
                        0f to accent.copy(alpha = 0.55f),
                        (cx / w).coerceIn(0.05f, 0.95f) to Color.White.copy(alpha = 0.95f),
                        1f to accent.copy(alpha = 0.55f),
                    ),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        // ── Style 3 (BOUNCE) & Style 6 (FLOATING): Elevated pop-out indicator above the bar ──
        if (style == NavBarStyle.BOUNCE || style == NavBarStyle.FLOATING) {
            val bubbleSize = if (compact) 40.dp else 44.dp
            val popY = if (style == NavBarStyle.BOUNCE) -(barHeight - 8.dp) else -(barHeight - 16.dp)
            val bubbleScale by animateFloatAsState(
                targetValue = if (travel > 0.08f) 0.86f else 1f,
                animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.45f, stiffness = 420f),
                label = "popScale",
            )
            val activeItem = items[safeIndex]
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        val centerPx = ((animIndex + 0.5f) * slotWidth.toPx())
                        IntOffset((centerPx - bubbleSize.toPx() / 2f).roundToInt(), popY.roundToPx())
                    }
                    .size(bubbleSize)
                    .graphicsLayer { scaleX = bubbleScale; scaleY = bubbleScale }
                    .clip(CircleShape)
                    .background(
                        if (style == NavBarStyle.FLOATING) {
                            Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.72f)))
                        } else {
                            Brush.verticalGradient(
                                listOf(
                                    accent.copy(alpha = 0.36f),
                                    g.floatingSolid.copy(alpha = 0.94f),
                                ),
                            )
                        },
                    )
                    .border(
                        width = 1.5.dp,
                        color = if (style == NavBarStyle.FLOATING) Color.White.copy(alpha = 0.55f) else accent.copy(alpha = 0.85f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = activeItem.icon,
                    contentDescription = null,
                    tint = if (style == NavBarStyle.FLOATING) MaterialTheme.colorScheme.onPrimary else Color.White,
                    modifier = Modifier.size(if (compact) 19.dp else 21.dp),
                )
            }
        }

        // ── Interactive Item Row ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { i, item ->
                val isSelected = i == safeIndex
                val poppedOut = isSelected && (style == NavBarStyle.BOUNCE || style == NavBarStyle.FLOATING)
                val waveLift = if (isSelected && style == NavBarStyle.NEON_WAVE) (-3).dp else 0.dp
                val liftDp by animateDpAsState(waveLift, label = "waveLift")
                val iconScale by animateFloatAsState(
                    targetValue = when {
                        poppedOut -> 0.01f
                        isSelected && style == NavBarStyle.LIQUID_GLASS -> 1.08f
                        isSelected && style == NavBarStyle.NEON_LENS -> 1.10f
                        isSelected && style == NavBarStyle.SPOTLIGHT -> 1.08f
                        else -> 1f
                    },
                    animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.55f, stiffness = 420f),
                    label = "icoScale",
                )
                val tint by animateColorAsState(
                    targetValue = when {
                        !item.enabled -> muted.copy(alpha = 0.36f)
                        isSelected -> if (style == NavBarStyle.NEON_LENS || style == NavBarStyle.SPOTLIGHT || style == NavBarStyle.NEON_WAVE) Color.White else accent
                        item.highlighted -> accent
                        else -> onSurface.copy(alpha = 0.78f)
                    },
                    label = "icoTint",
                )
                val labelColor by animateColorAsState(
                    targetValue = when {
                        !item.enabled -> muted.copy(alpha = 0.36f)
                        isSelected -> accent
                        item.highlighted -> accent
                        else -> muted
                    },
                    label = "lblTint",
                )
                val interaction = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(
                            enabled = item.enabled,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = item.onClick,
                        )
                        .semantics {
                            selected = isSelected
                            contentDescription = item.label
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .offset(y = liftDp)
                            .padding(horizontal = 2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (compact) 20.dp else 22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                    alpha = if (poppedOut) 0f else 1f
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(if (compact) 19.dp else 21.dp),
                            )
                        }
                        Spacer(Modifier.height(if (compact) 2.dp else 3.dp))
                        Text(
                            text = item.label,
                            fontSize = if (compact) 9.sp else 10.sp,
                            lineHeight = if (compact) 11.sp else 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = labelColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                alpha = if (isSelected && style == NavBarStyle.BOUNCE) 0f else 1f
                            },
                        )
                    }
                    // Optional dropdown menu anchored to this exact tab slot
                    item.menu?.invoke()
                }
            }
        }
    }
}
