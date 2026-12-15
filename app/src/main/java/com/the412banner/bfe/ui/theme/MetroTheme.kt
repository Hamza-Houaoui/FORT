package com.the412banner.bfe.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.the412banner.bfe.R

/**
 * Windows Phone 8 / 8.1 Metro visual primitives adapted from MetroWinLauncher:
 *  - Pure OLED #000000 dark / #FFFFFF light ground, #1F1F1F / #E6E6E6 flat surfaces
 *  - Zero rounded corners (0.dp RectangleShape everywhere)
 *  - Selawik (open-source Segoe WP / Segoe UI metric-compatible font, SIL OFL 1.1)
 *  - The 21 authentic Windows Phone 8.1 accent colours
 *  - Classic Windows Phone bottom Command Bar (circular 2.dp-outlined buttons + lowercase labels)
 */

enum class MetroAccent(val label: String, val color: Color) {
    LIME("Lime", Color(0xFFA4C400)),
    GREEN("Green", Color(0xFF60A917)),
    EMERALD("Emerald", Color(0xFF008A00)),
    TEAL("Teal", Color(0xFF00ABA9)),
    CYAN("Cyan", Color(0xFF1BA1E2)),
    COBALT("Cobalt", Color(0xFF0050EF)),
    INDIGO("Indigo", Color(0xFF6A00FF)),
    VIOLET("Violet", Color(0xFFAA00FF)),
    PINK("Pink", Color(0xFFF472D0)),
    MAGENTA("Magenta", Color(0xFFD80073)),
    CRIMSON("Crimson", Color(0xFFA20025)),
    RED("Red", Color(0xFFE51400)),
    ORANGE("Orange", Color(0xFFFA6800)),
    AMBER("Amber", Color(0xFFF0A30A)),
    YELLOW("Yellow", Color(0xFFD8C100)),
    BROWN("Brown", Color(0xFF825A2C)),
    OLIVE("Olive", Color(0xFF6D8764)),
    STEEL("Steel", Color(0xFF647687)),
    MAUVE("Mauve", Color(0xFF76608A)),
    SIENNA("Sienna", Color(0xFF7A3B3F)),
    TAUPE("Taupe", Color(0xFF87794E)),
    ;

    companion object {
        val DEFAULT = CYAN
    }
}

val MetroFont = FontFamily(
    Font(R.font.selawik_light, FontWeight.Light),
    Font(R.font.selawik_regular, FontWeight.Normal),
    Font(R.font.selawik_semibold, FontWeight.SemiBold),
    Font(R.font.selawik_semibold, FontWeight.Medium),
    Font(R.font.selawik_semibold, FontWeight.Bold),
)

/** Sharp, flat Windows Phone corners (0.dp everywhere). */
val MetroShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

val MetroTypography = Typography(
    displayLarge = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 48.sp, lineHeight = 54.sp),
    displayMedium = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 40.sp, lineHeight = 46.sp),
    displaySmall = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 32.sp, lineHeight = 38.sp),
    headlineLarge = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = MetroFont, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 14.sp),
)

private val MetroDanger = Color(0xFFE51400)

internal fun metroColorScheme(dark: Boolean, metroAccent: MetroAccent): ColorScheme {
    val accent = metroAccent.color
    val onAccent = Color.White
    return if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent,
            onPrimaryContainer = onAccent,
            secondary = accent,
            onSecondary = onAccent,
            secondaryContainer = Color(0xFF1F1F1F),
            onSecondaryContainer = Color.White,
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = Color(0xFF1F1F1F),
            onTertiaryContainer = Color.White,
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF1F1F1F),
            onSurfaceVariant = Color(0xFF999999),
            surfaceTint = accent,
            outline = Color(0xFF4D4D4D),
            outlineVariant = Color(0xFF2B2B2B),
            error = MetroDanger,
            onError = Color.White,
            errorContainer = Color(0xFF5A0800),
            onErrorContainer = Color.White,
            inverseSurface = Color.White,
            inverseOnSurface = Color.Black,
            inversePrimary = accent,
            scrim = Color.Black,
            surfaceBright = Color(0xFF2B2B2B),
            surfaceDim = Color(0xFF000000),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF0D0D0D),
            surfaceContainer = Color(0xFF171717),
            surfaceContainerHigh = Color(0xFF1F1F1F),
            surfaceContainerHighest = Color(0xFF2B2B2B),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent,
            onPrimaryContainer = onAccent,
            secondary = accent,
            onSecondary = onAccent,
            secondaryContainer = Color(0xFFE6E6E6),
            onSecondaryContainer = Color(0xFF212121),
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = Color(0xFFE6E6E6),
            onTertiaryContainer = Color(0xFF212121),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF212121),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF212121),
            surfaceVariant = Color(0xFFE6E6E6),
            onSurfaceVariant = Color(0xFF666666),
            surfaceTint = accent,
            outline = Color(0xFFB3B3B3),
            outlineVariant = Color(0xFFD6D6D6),
            error = MetroDanger,
            onError = Color.White,
            errorContainer = lerp(Color.White, MetroDanger, 0.14f),
            onErrorContainer = Color(0xFF7A0A00),
            inverseSurface = Color(0xFF1F1F1F),
            inverseOnSurface = Color.White,
            inversePrimary = accent,
            scrim = Color.Black,
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFF0F0F0),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF5F5F5),
            surfaceContainer = Color(0xFFEBEBEB),
            surfaceContainerHigh = Color(0xFFE6E6E6),
            surfaceContainerHighest = Color(0xFFD6D6D6),
        )
    }
}

/** One circular-outlined action in Windows Phone's bottom [MetroCommandBar]. */
data class MetroCommandItem(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val menu: (@Composable () -> Unit)? = null,
    val drawableRes: Int? = null,
    val tintOverride: Color? = null,
)

/**
 * Authentic Windows Phone bottom AppBar / Command Bar (matching MetroWinLauncher's `FilesBar`):
 * flat `#1F1F1F` / `#E6E6E6` bar with 34.dp circular 2.dp-outlined icon buttons and lowercase labels.
 */
@Composable
fun MetroCommandBar(
    items: List<MetroCommandItem>,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.surfaceContainerHigh)
            .navigationBarsPadding()
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val fg = when {
                !item.enabled -> cs.onSurfaceVariant.copy(alpha = 0.35f)
                item.tintOverride != null -> item.tintOverride
                item.selected -> cs.primary
                else -> cs.onSurface
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 56.dp)
                        .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .border(2.dp, fg, CircleShape)
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.drawableRes != null) {
                            Icon(
                                painter = painterResource(item.drawableRes),
                                contentDescription = item.label,
                                tint = fg,
                                modifier = Modifier.size(19.dp),
                            )
                        } else {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = fg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = item.label.lowercase(),
                        fontFamily = MetroFont,
                        fontSize = 11.sp,
                        color = if (item.selected) cs.primary else cs.onSurfaceVariant.copy(alpha = if (item.enabled) 1f else 0.4f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                item.menu?.invoke()
            }
        }
    }
}

/**
 * Windows Phone 8.1 21-colour flat square accent picker for Settings → Appearance → Accent colour.
 */
@Composable
fun MetroAccentPicker(
    selected: MetroAccent,
    onPick: (MetroAccent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        MetroAccent.entries.forEach { accent ->
            val isSelected = accent == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(56.dp)
                    .clickable(role = Role.RadioButton, onClick = { onPick(accent) }),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(accent.color)
                        .then(
                            if (isSelected) Modifier.border(2.5.dp, cs.onBackground)
                            else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = accent.label,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = accent.label,
                    fontFamily = MetroFont,
                    fontSize = 11.sp,
                    color = if (isSelected) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Authentic Windows Phone page header shared across every sub-tab (Main storage, Documents,
 * Images, Apps, Cloud, Remote, Wi-Fi Sharing, Settings) when [isMetro] is active:
 *  - Pure OLED #000000 / #FFFFFF ground (no grey Material app bar)
 *  - Uppercase `FORT` micro-header + back button + right-aligned action icons
 *  - Huge 36.sp Selawik Light lowercase page title + optional subtitle
 */
@Composable
fun MetroPageHeader(
    title: String,
    subtitle: String? = null,
    kicker: String = "FORT",
    onBack: (() -> Unit)? = null,
    backIcon: ImageVector = Icons.Filled.ArrowBack,
    actions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.background)
            .statusBarsPadding()
            .padding(start = if (onBack != null) 8.dp else 20.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(backIcon, contentDescription = "Back", tint = cs.onBackground, modifier = Modifier.size(20.dp))
                }
            }
            Text(
                text = kicker.uppercase(),
                fontFamily = MetroFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.6.sp,
                color = cs.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        Text(
            text = title.lowercase(),
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light,
            fontSize = 42.sp,
            lineHeight = 46.sp,
            color = cs.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (onBack != null) 12.dp else 0.dp, end = 8.dp),
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = if (onBack != null) 12.dp else 0.dp, end = 8.dp, top = 2.dp),
            )
        }
    }
}

/**
 * Authentic Windows Phone 8.1 sharp 0.dp toggle switch:
 * rectangular 2.dp-outlined track that fills with accent when ON, and a sharp sliding thumb.
 */
@Composable
fun MetroToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val thumbX by animateDpAsState(
        targetValue = if (checked) 36.dp else 0.dp,
        animationSpec = tween(140),
        label = "metro_toggle",
    )
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier = modifier
            .size(width = 50.dp, height = 22.dp)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .border(2.dp, cs.onBackground.copy(alpha = alpha))
                .padding(3.dp),
        ) {
            if (checked) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .background(cs.primary.copy(alpha = alpha)),
                )
            }
        }
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(width = 14.dp, height = 22.dp)
                .background(cs.onBackground.copy(alpha = alpha)),
        )
    }
}

/**
 * Authentic Windows Phone 8.1 indeterminate 5-dot horizontal running progress indicator.
 */
@Composable
fun MetroProgressDots(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "metro_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "metro_dots_phase",
    )
    Canvas(modifier = modifier.fillMaxWidth().height(6.dp)) {
        val dot = 4.dp.toPx()
        val w = size.width
        for (i in 0 until 5) {
            val t = ((phase - i * 0.08f) % 1f + 1f) % 1f
            // Fast-in, slow-middle, fast-out WP curve
            val eased = when {
                t < 0.25f -> (t / 0.25f) * 0.35f
                t < 0.75f -> 0.35f + ((t - 0.25f) / 0.5f) * 0.30f
                else -> 0.65f + ((t - 0.75f) / 0.25f) * 0.35f
            }
            val x = eased * (w + dot * 2) - dot
            if (x in -dot..w) {
                drawRect(accent, Offset(x, (size.height - dot) / 2f), Size(dot, dot))
            }
        }
    }
}

/**
 * Authentic Windows Phone 8.1 full-width sharp 0.dp top toast banner in accent color.
 */
@Composable
fun MetroSnackbar(data: SnackbarData) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cs.primary)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = data.visuals.message,
            fontFamily = MetroFont,
            fontSize = 15.sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        data.visuals.actionLabel?.let { action ->
            Text(
                text = action.uppercase(),
                fontFamily = MetroFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Color.White,
                modifier = Modifier
                    .clickable { data.performAction() }
                    .padding(start = 14.dp),
            )
        }
    }
}
