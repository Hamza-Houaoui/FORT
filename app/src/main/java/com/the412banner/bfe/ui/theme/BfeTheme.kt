package com.the412banner.bfe.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.preference.PreferenceManager

/**
 * BFE's Material 3 theme, in two looks chosen in Settings → Appearance → Look ([UiStyle]):
 *  - CLASSIC: the original navy + blue brand scheme below with EVERY role filled in (the
 *    surfaceContainer family included, so toolbars and cards never fall back to the baseline purple
 *    tints), plus optional Material You dynamic color on Android 12+. Unchanged from before the
 *    Aurora Glass redesign.
 *  - AURORA: frosted glass over a living backdrop, coloured by a [BfePalette] (AuroraTheme.kt).
 * Both follow the System / Light / Dark choice. Screens read MaterialTheme tokens, so the colours of
 * anything that is not look-specific follow whichever look is active; [LocalUiStyle] tells
 * look-specific chrome which variant to draw.
 */
private val Accent = Color(0xFF3B82F6)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1F4A8F),
    onPrimaryContainer = Color(0xFFD9E3FF),
    secondary = Color(0xFFA9C2E8),
    onSecondary = Color(0xFF14304F),
    secondaryContainer = Color(0xFF223A5A),
    onSecondaryContainer = Color(0xFFD4E3FF),
    tertiary = Color(0xFF7FD3C4),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF0E4F47),
    onTertiaryContainer = Color(0xFFA0F0E0),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF0B1220),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF1B2434),
    onSurfaceVariant = Color(0xFFA3AEC0),
    surfaceTint = Accent,
    outline = Color(0xFF2E3A4E),
    outlineVariant = Color(0xFF243044),
    error = Color(0xFFFF8A7A),
    onError = Color(0xFF5C0F06),
    errorContainer = Color(0xFF7D1D12),
    onErrorContainer = Color(0xFFFFDAD4),
    inverseSurface = Color(0xFFE6EAF2),
    inverseOnSurface = Color(0xFF16202B),
    inversePrimary = Color(0xFF2563EB),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A3446),
    surfaceDim = Color(0xFF0B1220),
    surfaceContainerLowest = Color(0xFF070C16),
    surfaceContainerLow = Color(0xFF101828),
    surfaceContainer = Color(0xFF141D2E),
    surfaceContainerHigh = Color(0xFF1B2537),
    surfaceContainerHighest = Color(0xFF232E42),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0A2A66),
    secondary = Color(0xFF4F617D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD9E4F6),
    onSecondaryContainer = Color(0xFF0C1D33),
    tertiary = Color(0xFF00897B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB8F0E6),
    onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF16202B),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF16202B),
    surfaceVariant = Color(0xFFE3E8EF),
    onSurfaceVariant = Color(0xFF4F5B6A),
    surfaceTint = Color(0xFF2563EB),
    outline = Color(0xFFC3CBD6),
    outlineVariant = Color(0xFFDDE3EA),
    error = Color(0xFFC0392B),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD4),
    onErrorContainer = Color(0xFF410001),
    inverseSurface = Color(0xFF2A3340),
    inverseOnSurface = Color(0xFFEFF2F6),
    inversePrimary = Color(0xFF7AA7FF),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD9DEE5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9FAFC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFF2F6),
    surfaceContainerHighest = Color(0xFFE7EBF0),
)

/** Theme choices persisted in the default prefs and observable by Compose. */
object ThemeSettings {
    enum class Mode { SYSTEM, LIGHT, DARK }

    private const val PREF_MODE = "theme_mode"
    private const val PREF_DYNAMIC = "theme_dynamic_color"
    private const val PREF_STYLE = "ui_look"
    private const val PREF_PALETTE = "theme_palette"
    private const val PREF_METRO_ACCENT = "metro_accent"

    var mode by mutableStateOf(Mode.SYSTEM)
        private set
    var dynamicColor by mutableStateOf(false)
        private set
    /** The look. Windows Phone (Metro) by default; user can switch to Aurora Glass or Classic. */
    var style by mutableStateOf(UiStyle.METRO)
        private set
    /** Aurora / Classic colour palette. */
    var palette by mutableStateOf(BfePalette.NEUTRAL)
        private set
    /** Authentic Windows Phone 8.1 accent colour used in [UiStyle.METRO]. */
    var metroAccent by mutableStateOf(MetroAccent.DEFAULT)
        private set
    private var loaded = false

    val dynamicSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun load(ctx: Context) {
        if (loaded) return
        val p = PreferenceManager.getDefaultSharedPreferences(ctx)
        mode = runCatching { Mode.valueOf(p.getString(PREF_MODE, Mode.SYSTEM.name)!!) }.getOrDefault(Mode.SYSTEM)
        dynamicColor = p.getBoolean(PREF_DYNAMIC, false)
        style = runCatching { UiStyle.valueOf(p.getString(PREF_STYLE, UiStyle.METRO.name)!!) }.getOrDefault(UiStyle.METRO)
        palette = runCatching { BfePalette.valueOf(p.getString(PREF_PALETTE, BfePalette.NEUTRAL.name)!!) }.getOrDefault(BfePalette.NEUTRAL)
        metroAccent = runCatching { MetroAccent.valueOf(p.getString(PREF_METRO_ACCENT, MetroAccent.DEFAULT.name)!!) }.getOrDefault(MetroAccent.DEFAULT)
        loaded = true
    }

    fun setMode(ctx: Context, m: Mode) {
        mode = m
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(PREF_MODE, m.name).apply()
    }

    fun setDynamic(ctx: Context, on: Boolean) {
        dynamicColor = on
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putBoolean(PREF_DYNAMIC, on).apply()
    }

    fun setStyle(ctx: Context, s: UiStyle) {
        style = s
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(PREF_STYLE, s.name).apply()
    }

    fun setPalette(ctx: Context, p: BfePalette) {
        palette = p
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(PREF_PALETTE, p.name).apply()
    }

    fun setMetroAccent(ctx: Context, a: MetroAccent) {
        metroAccent = a
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(PREF_METRO_ACCENT, a.name).apply()
    }
}

/** The three looks: Windows Phone (Metro), Aurora Glass, and Classic. */
enum class UiStyle(val label: String) { METRO("Win Phone"), AURORA("Aurora"), CLASSIC("Classic") }

/** Which look the current screen is drawn in. Look-specific chrome branches on this. */
val LocalUiStyle = staticCompositionLocalOf { UiStyle.METRO }

/** True while the Aurora Glass look is active. */
val isAurora: Boolean
    @Composable @ReadOnlyComposable get() = LocalUiStyle.current == UiStyle.AURORA

/** True while the Windows Phone (Metro) look is active. */
val isMetro: Boolean
    @Composable @ReadOnlyComposable get() = LocalUiStyle.current == UiStyle.METRO

/**
 * Wraps a screen in BFE's theme. [style] overrides the persisted look (previews). [edgeToEdge] is set
 * by the main activity, whose root draws the Aurora backdrop behind the status and navigation bars and
 * pads its content for them; in Classic the window goes back to fitting the system bars as before.
 *
 * [forceDark] = true pins the dark scheme whatever Settings says — the photo viewer and video player
 * always draw their controls over a black backdrop.
 *
 * [content] is called from ONE place whatever the look, so switching looks recomposes the app in place
 * (panes, selections and the clipboard survive) instead of rebuilding it.
 */
@Composable
fun BfeTheme(style: UiStyle? = null, edgeToEdge: Boolean = false, forceDark: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    ThemeSettings.load(context)
    val look = style ?: ThemeSettings.style
    val dark = forceDark || when (ThemeSettings.mode) {
        ThemeSettings.Mode.SYSTEM -> isSystemInDarkTheme()
        ThemeSettings.Mode.LIGHT -> false
        ThemeSettings.Mode.DARK -> true
    }
    val view = LocalView.current
    // The window's own soft-input mode before Aurora asked for adjustResize, restored for Classic.
    val originalSoftInput = remember {
        if (view.isInEditMode) 0 else (view.context as? Activity)?.window?.attributes?.softInputMode ?: 0
    }
    // Whether this theme turned the window edge-to-edge (so Classic only undoes what Aurora did).
    val windowMode = remember { WindowModeHolder() }
    val aurora = if (look == UiStyle.AURORA) rememberAuroraLook(dark) else null

    val scheme = aurora?.scheme ?: when {
        look == UiStyle.METRO -> metroColorScheme(dark, ThemeSettings.metroAccent)
        ThemeSettings.dynamicColor && ThemeSettings.dynamicSupported ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> classicColorScheme(dark, ThemeSettings.palette)
    }

    // System bars follow the app. Metro: pure #000000/#FFFFFF ground. Classic: status bar takes the
    // toolbar colour, nav bar the page background. Aurora: transparent edge-to-edge over backdrop.
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            if (aurora != null) {
                aurora.applyToWindow(window, edgeToEdge, originalSoftInput)
                windowMode.edgeToEdge = edgeToEdge
            } else {
                if (windowMode.edgeToEdge) {
                    // Back from Aurora: the window fits the system bars again, keyboard behaviour as before.
                    WindowCompat.setDecorFitsSystemWindows(window, true)
                    window.setSoftInputMode(originalSoftInput)
                    windowMode.edgeToEdge = false
                }
                window.statusBarColor = if (look == UiStyle.METRO) scheme.background.toArgb() else scheme.surfaceContainer.toArgb()
                window.navigationBarColor = if (look == UiStyle.METRO) scheme.surfaceContainerHigh.toArgb() else scheme.background.toArgb()
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    val reduced = rememberReducedMotion()
    CompositionLocalProvider(
        LocalUiStyle provides look,
        LocalGlass provides (aurora?.glass ?: LocalGlass.current),
        LocalReducedMotion provides reduced,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = when (look) {
                UiStyle.AURORA -> aurora?.shapes ?: MaterialTheme.shapes
                UiStyle.METRO -> MetroShapes
                UiStyle.CLASSIC -> MaterialTheme.shapes
            },
            typography = if (look == UiStyle.METRO) MetroTypography else MaterialTheme.typography,
            content = content,
        )
    }
}

/** Plain (non-observable) memo of what the theme last did to the window. */
private class WindowModeHolder(var edgeToEdge: Boolean = false)

/**
 * Classic color scheme with optional [BfePalette] accent applied to buttons, button contours
 * (`outline` / `outlineVariant`), containers, and icons. [BfePalette.NEUTRAL] keeps BFE's exact
 * original navy + blue Classic colors unchanged.
 */
private fun classicColorScheme(dark: Boolean, palette: BfePalette) =
    (if (dark) DarkColors else LightColors).let { base ->
        if (palette == BfePalette.NEUTRAL) return@let base
        val p = paletteColors(palette, dark)
        val accent = p.accent
        val onAccent = p.onAccent
        val accent2 = p.accent2
        if (dark) {
            base.copy(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = lerp(base.surfaceContainerHigh, accent, 0.30f),
                onPrimaryContainer = lerp(accent, base.onSurface, 0.55f),
                secondary = lerp(accent, base.onSurfaceVariant, 0.35f),
                onSecondary = onAccent,
                secondaryContainer = lerp(base.surfaceContainerHigh, accent, 0.22f),
                onSecondaryContainer = lerp(accent, base.onSurface, 0.65f),
                tertiary = accent2,
                onTertiary = onAccent,
                tertiaryContainer = lerp(base.surfaceContainerHigh, accent2, 0.24f),
                onTertiaryContainer = lerp(accent2, base.onSurface, 0.55f),
                surfaceTint = accent,
                outline = lerp(base.outline, accent, 0.72f),
                outlineVariant = lerp(base.outlineVariant, accent, 0.42f),
                inversePrimary = lerp(accent, Color.Black, 0.30f),
            )
        } else {
            base.copy(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = lerp(Color.White, accent, 0.16f),
                onPrimaryContainer = lerp(accent, base.onSurface, 0.45f),
                secondary = lerp(accent, base.onSurfaceVariant, 0.35f),
                onSecondary = onAccent,
                secondaryContainer = lerp(Color.White, accent, 0.14f),
                onSecondaryContainer = lerp(accent, base.onSurface, 0.50f),
                tertiary = accent2,
                onTertiary = onAccent,
                tertiaryContainer = lerp(Color.White, accent2, 0.16f),
                onTertiaryContainer = lerp(accent2, base.onSurface, 0.45f),
                surfaceTint = accent,
                outline = lerp(base.outline, accent, 0.72f),
                outlineVariant = lerp(base.outlineVariant, accent, 0.40f),
                inversePrimary = lerp(accent, Color.White, 0.35f),
            )
        }
    }
