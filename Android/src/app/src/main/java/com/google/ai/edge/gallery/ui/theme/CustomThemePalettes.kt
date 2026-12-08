package com.google.ai.edge.gallery.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

fun catppuccinAccentColor(flavor: CatppuccinFlavor, accent: CatppuccinAccent): Color {
  val isLight = flavor == CatppuccinFlavor.LATTE
  return when (accent) {
    CatppuccinAccent.ROSEWATER -> Color(if (isLight) 0xFFDC8A78 else 0xFFF5E0DC)
    CatppuccinAccent.FLAMINGO -> Color(if (isLight) 0xFFDD7878 else 0xFFF2CDCD)
    CatppuccinAccent.PINK -> Color(if (isLight) 0xFFEA76CB else 0xFFF5C2E7)
    CatppuccinAccent.MAUVE -> Color(if (isLight) 0xFF8839EF else 0xFFCBA6F7)
    CatppuccinAccent.RED -> Color(if (isLight) 0xFFD20F39 else 0xFFF38BA8)
    CatppuccinAccent.MAROON -> Color(if (isLight) 0xFFE64553 else 0xFFEBA0AC)
    CatppuccinAccent.PEACH -> Color(if (isLight) 0xFFFE640B else 0xFFFAB387)
    CatppuccinAccent.YELLOW -> Color(if (isLight) 0xFFDF8E1D else 0xFFF9E2AF)
    CatppuccinAccent.GREEN -> Color(if (isLight) 0xFF40A02B else 0xFFA6E3A1)
    CatppuccinAccent.TEAL -> Color(if (isLight) 0xFF179299 else 0xFF94E2D5)
    CatppuccinAccent.SKY -> Color(if (isLight) 0xFF04A5E5 else 0xFF89DCEB)
    CatppuccinAccent.SAPPHIRE -> Color(if (isLight) 0xFF209FB5 else 0xFF74C7EC)
    CatppuccinAccent.BLUE -> Color(if (isLight) 0xFF1E66F5 else 0xFF89B4FA)
    CatppuccinAccent.LAVENDER -> Color(if (isLight) 0xFF7287FD else 0xFFB4BEFE)
  }
}

fun catppuccinColorScheme(flavor: CatppuccinFlavor, accent: CatppuccinAccent): ColorScheme {
  val primary = catppuccinAccentColor(flavor, accent)
  return when (flavor) {
    CatppuccinFlavor.LATTE -> lightColorScheme(
      primary = primary,
      onPrimary = Color(0xFFEFF1F5),
      primaryContainer = primary.copy(alpha = 0.20f),
      onPrimaryContainer = Color(0xFF4C4F69),
      secondary = Color(0xFF1E66F5),
      tertiary = Color(0xFF179299),
      background = Color(0xFFEFF1F5),
      onBackground = Color(0xFF4C4F69),
      surface = Color(0xFFEFF1F5),
      onSurface = Color(0xFF4C4F69),
      surfaceContainerLowest = Color(0xFFFFFFFF),
      surfaceContainerLow = Color(0xFFE6E9EF),
      surfaceContainer = Color(0xFFDCE0E8),
      surfaceContainerHigh = Color(0xFFCCD0DA),
      surfaceContainerHighest = Color(0xFFBCC0CC),
      outline = Color(0xFF7C7F93),
    )
    CatppuccinFlavor.FRAPPE -> darkColorScheme(
      primary = primary,
      onPrimary = Color(0xFF303446),
      primaryContainer = primary.copy(alpha = 0.22f),
      onPrimaryContainer = Color(0xFFC6D0F5),
      secondary = Color(0xFF8CAAEE),
      tertiary = Color(0xFF81C8BE),
      background = Color(0xFF303446),
      onBackground = Color(0xFFC6D0F5),
      surface = Color(0xFF303446),
      onSurface = Color(0xFFC6D0F5),
      surfaceContainerLowest = Color(0xFF232634),
      surfaceContainerLow = Color(0xFF292C3C),
      surfaceContainer = Color(0xFF303446),
      surfaceContainerHigh = Color(0xFF414559),
      surfaceContainerHighest = Color(0xFF51576D),
      outline = Color(0xFF737994),
    )
    CatppuccinFlavor.MACCHIATO -> darkColorScheme(
      primary = primary,
      onPrimary = Color(0xFF24273A),
      primaryContainer = primary.copy(alpha = 0.22f),
      onPrimaryContainer = Color(0xFFCAD3F5),
      secondary = Color(0xFF8AADF4),
      tertiary = Color(0xFF8BD5CA),
      background = Color(0xFF24273A),
      onBackground = Color(0xFFCAD3F5),
      surface = Color(0xFF24273A),
      onSurface = Color(0xFFCAD3F5),
      surfaceContainerLowest = Color(0xFF181926),
      surfaceContainerLow = Color(0xFF1E2030),
      surfaceContainer = Color(0xFF24273A),
      surfaceContainerHigh = Color(0xFF363A4F),
      surfaceContainerHighest = Color(0xFF494D64),
      outline = Color(0xFF6E738D),
    )
    CatppuccinFlavor.MOCHA -> darkColorScheme(
      primary = primary,
      onPrimary = Color(0xFF1E1E2E),
      primaryContainer = primary.copy(alpha = 0.22f),
      onPrimaryContainer = Color(0xFFCDD6F4),
      secondary = Color(0xFF89B4FA),
      tertiary = Color(0xFF94E2D5),
      background = Color(0xFF1E1E2E),
      onBackground = Color(0xFFCDD6F4),
      surface = Color(0xFF1E1E2E),
      onSurface = Color(0xFFCDD6F4),
      surfaceContainerLowest = Color(0xFF11111B),
      surfaceContainerLow = Color(0xFF181825),
      surfaceContainer = Color(0xFF1E1E2E),
      surfaceContainerHigh = Color(0xFF313244),
      surfaceContainerHighest = Color(0xFF45475A),
      outline = Color(0xFF6C7086),
    )
  }
}

fun draculaColorScheme(accent: DraculaAccent): ColorScheme {
  val primary = when (accent) {
    DraculaAccent.PURPLE -> Color(0xFFBD93F9)
    DraculaAccent.PINK -> Color(0xFFFF79C6)
    DraculaAccent.CYAN -> Color(0xFF8BE9FD)
    DraculaAccent.GREEN -> Color(0xFF50FA7B)
    DraculaAccent.ORANGE -> Color(0xFFFFB86C)
    DraculaAccent.RED -> Color(0xFFFF5555)
    DraculaAccent.YELLOW -> Color(0xFFF1FA8C)
  }
  return darkColorScheme(
    primary = primary,
    onPrimary = Color(0xFF282A36),
    primaryContainer = primary.copy(alpha = 0.22f),
    onPrimaryContainer = Color(0xFFF8F8F2),
    secondary = Color(0xFF8BE9FD),
    tertiary = Color(0xFFFF79C6),
    background = Color(0xFF282A36),
    onBackground = Color(0xFFF8F8F2),
    surface = Color(0xFF282A36),
    onSurface = Color(0xFFF8F8F2),
    surfaceContainerLowest = Color(0xFF1E1F29),
    surfaceContainerLow = Color(0xFF21222C),
    surfaceContainer = Color(0xFF282A36),
    surfaceContainerHigh = Color(0xFF343746),
    surfaceContainerHighest = Color(0xFF44475A),
    outline = Color(0xFF6272A4),
  )
}

fun ptyxisColorScheme(palette: PtyxisPalette): ColorScheme {
  val bg = Color(palette.background)
  val fg = Color(palette.foreground)
  val accent = Color(palette.accent)
  val surface = Color(palette.surface)
  return darkColorScheme(
    primary = accent,
    onPrimary = bg,
    primaryContainer = accent.copy(alpha = 0.22f),
    onPrimaryContainer = fg,
    secondary = Color(palette.secondary),
    tertiary = Color(palette.tertiary),
    background = bg,
    onBackground = fg,
    surface = bg,
    onSurface = fg,
    surfaceContainerLowest = bg,
    surfaceContainerLow = surface,
    surfaceContainer = surface,
    surfaceContainerHigh = surface,
    surfaceContainerHighest = surface,
    outline = fg.copy(alpha = 0.4f),
  )
}

fun ptyxisExtendedColorScheme(palette: PtyxisExtendedPalette): ColorScheme {
  val bg = Color(palette.background)
  val fg = Color(palette.foreground)
  val accent = Color(palette.accent)
  val isLight = palette == PtyxisExtendedPalette.GITHUB_LIGHT
  return if (isLight) {
    lightColorScheme(
      primary = accent,
      onPrimary = Color.White,
      primaryContainer = accent.copy(alpha = 0.16f),
      onPrimaryContainer = fg,
      background = bg,
      onBackground = fg,
      surface = bg,
      onSurface = fg,
    )
  } else {
    darkColorScheme(
      primary = accent,
      onPrimary = bg,
      primaryContainer = accent.copy(alpha = 0.22f),
      onPrimaryContainer = fg,
      background = bg,
      onBackground = fg,
      surface = bg,
      onSurface = fg,
    )
  }
}

fun buildAppTypography(fontFamily: FontFamily, fontScale: Float): Typography {
  fun TextStyle.scaled() = copy(
    fontFamily = fontFamily,
    fontSize = if (fontScale == 1.0f) fontSize else fontSize * fontScale,
    lineHeight = if (fontScale == 1.0f) lineHeight else lineHeight * fontScale,
  )
  return Typography(
    displayLarge = baseline.displayLarge.scaled(),
    displayMedium = baseline.displayMedium.scaled(),
    displaySmall = baseline.displaySmall.scaled(),
    headlineLarge = baseline.headlineLarge.scaled(),
    headlineMedium = baseline.headlineMedium.scaled(),
    headlineSmall = baseline.headlineSmall.scaled(),
    titleLarge = baseline.titleLarge.scaled(),
    titleMedium = baseline.titleMedium.scaled(),
    titleSmall = baseline.titleSmall.scaled(),
    bodyLarge = baseline.bodyLarge.scaled(),
    bodyMedium = baseline.bodyMedium.scaled(),
    bodySmall = baseline.bodySmall.scaled(),
    labelLarge = baseline.labelLarge.scaled(),
    labelMedium = baseline.labelMedium.scaled(),
    labelSmall = baseline.labelSmall.scaled(),
  )
}
