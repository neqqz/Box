/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.theme

import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontFamily
import com.google.ai.edge.gallery.proto.Theme

enum class CustomTheme(val key: String) {
  SYSTEM("system"),
  LIGHT("light"),
  CATPPUCCIN("catppuccin"),
  DRACULA("dracula"),
  PTYXIS("ptyxis"),
  PTYXIS_EXTENDED("ptyxis_extended");

  companion object {
    fun fromKey(key: String?): CustomTheme =
      entries.find { it.key == key } ?: SYSTEM
  }
}

enum class CatppuccinFlavor(val displayName: String, val key: String) {
  LATTE("Latte", "latte"),
  FRAPPE("Frappé", "frappe"),
  MACCHIATO("Macchiato", "macchiato"),
  MOCHA("Mocha", "mocha");

  companion object {
    fun fromKey(key: String?): CatppuccinFlavor =
      entries.find { it.key == key } ?: MOCHA
  }
}

enum class CatppuccinAccent(val displayName: String, val key: String) {
  ROSEWATER("Rosewater", "rosewater"),
  FLAMINGO("Flamingo", "flamingo"),
  PINK("Pink", "pink"),
  MAUVE("Mauve", "mauve"),
  RED("Red", "red"),
  MAROON("Maroon", "maroon"),
  PEACH("Peach", "peach"),
  YELLOW("Yellow", "yellow"),
  GREEN("Green", "green"),
  TEAL("Teal", "teal"),
  SKY("Sky", "sky"),
  SAPPHIRE("Sapphire", "sapphire"),
  BLUE("Blue", "blue"),
  LAVENDER("Lavender", "lavender");

  companion object {
    fun fromKey(key: String?): CatppuccinAccent =
      entries.find { it.key == key } ?: MAUVE
  }
}

enum class DraculaAccent(val displayName: String, val key: String) {
  PURPLE("Purple", "purple"),
  PINK("Pink", "pink"),
  CYAN("Cyan", "cyan"),
  GREEN("Green", "green"),
  ORANGE("Orange", "orange"),
  RED("Red", "red"),
  YELLOW("Yellow", "yellow");

  companion object {
    fun fromKey(key: String?): DraculaAccent =
      entries.find { it.key == key } ?: PURPLE
  }
}

enum class PtyxisPalette(
  val key: String,
  val displayName: String,
  val background: Long,
  val foreground: Long,
  val accent: Long,
  val secondary: Long,
  val tertiary: Long,
  val surface: Long,
) {
  FAIRY_FLOSS("fairy_floss", "Fairy Floss", 0xFF5A5475, 0xFFF8F8F2, 0xFFFFB8D1, 0xFFC5A3FF, 0xFFF8F8F2, 0xFF494563),
  NORD("nord", "Nord", 0xFF2E3440, 0xFFD8DEE9, 0xFF88C0D0, 0xFF81A1C1, 0xFF8FBCBB, 0xFF3B4252),
  BIM("bim", "Bim", 0xFF012838, 0xFFA9B1D6, 0xFF5FB3B3, 0xFFF5B800, 0xFFA9C555, 0xFF0A3749),
  BORLAND("borland", "Borland", 0xFF0000A4, 0xFFFFFF4E, 0xFFFFFF4E, 0xFFFFB6FD, 0xFF98FB98, 0xFF000080),
  C64("c64", "C64", 0xFF40318D, 0xFF7869C4, 0xFF67B6BD, 0xFFBFCE72, 0xFF8B5429, 0xFF352879),
  COBALT_NEON("cobalt_neon", "Cobalt Neon", 0xFF142838, 0xFF8FF586, 0xFF8FF586, 0xFF3BA0FF, 0xFFE93C5C, 0xFF1B364B),
  GRASS("grass", "Grass", 0xFF13773D, 0xFFFFF0A5, 0xFFE6BD00, 0xFF00C27B, 0xFFFFF0A5, 0xFF0E5E2F),
  HOMEBREW_OCEAN("homebrew_ocean", "Homebrew Ocean", 0xFF224FBC, 0xFFFFFFFF, 0xFF00B4B2, 0xFF00B400, 0xFF999900, 0xFF1B3F96),
  MONO_AMBER("mono_amber", "Mono Amber", 0xFF2B1E00, 0xFFFF9400, 0xFFFF9400, 0xFFFF9400, 0xFFFF9400, 0xFF3B2900),
  MONO_RED("mono_red", "Mono Red", 0xFF2B0000, 0xFFFF3600, 0xFFFF3600, 0xFFFF3600, 0xFFFF3600, 0xFF3B0000),
  SYNTHWAVE("synthwave", "Synthwave", 0xFF262335, 0xFFFFFFFF, 0xFFFF7EDB, 0xFF03EDF9, 0xFFFEDE5D, 0xFF342F48);

  companion object {
    fun fromKey(key: String?): PtyxisPalette =
      entries.find { it.key == key } ?: NORD
  }
}

enum class PtyxisExtendedPalette(
  val key: String,
  val displayName: String,
  val background: Long,
  val foreground: Long,
  val accent: Long,
) {
  SOLARIZED("solarized", "Solarized", 0xFF002B36, 0xFF839496, 0xFF268BD2),
  GRUVBOX("gruvbox", "Gruvbox", 0xFF282828, 0xFFEBDBB2, 0xFFFABD2F),
  TOKYO_NIGHT("tokyo_night", "Tokyo Night", 0xFF1A1B26, 0xFFC0CAF5, 0xFF7AA2F7),
  EVERFOREST("everforest", "Everforest", 0xFF2D353B, 0xFFD3C6AA, 0xFFA7C080),
  KANAGAWA("kanagawa", "Kanagawa", 0xFF1F1F28, 0xFFDCD7BA, 0xFF7E9CD8),
  GITHUB("github", "GitHub", 0xFF0D1117, 0xFF8B949E, 0xFF58A6FF),
  GITHUB_LIGHT("github_light", "GitHub Light", 0xFFF6F8FA, 0xFF24292E, 0xFF0366D6),
  AYU_MIRAGE("ayu_mirage", "Ayu Mirage", 0xFF1F2430, 0xFFCBCCC6, 0xFFFFCC66),
  MONOKAI("monokai", "Monokai", 0xFF272822, 0xFFF8F8F2, 0xFFA6E22E);

  companion object {
    fun fromKey(key: String?): PtyxisExtendedPalette =
      entries.find { it.key == key } ?: SOLARIZED
  }
}

enum class AppFont(
  val key: String,
  val displayName: String,
  val fontFamily: FontFamily,
) {
  NUNITO("nunito", "Nunito (default)", NunitoFontFamily),
  ALICE("alice", "Alice", AliceFontFamily),
  CORMORANT_GARAMOND("cormorant_garamond", "Cormorant Garamond", CormorantGaramondFontFamily),
  DOTGOTHIC16("dotgothic16", "DotGothic16", DotGothic16FontFamily),
  IBM_PLEX_MONO("ibm_plex_mono", "IBM Plex Mono", IbmPlexMonoFontFamily),
  IBM_PLEX_SERIF("ibm_plex_serif", "IBM Plex Serif", IbmPlexSerifFontFamily),
  INSTRUMENT_SERIF("instrument_serif", "Instrument Serif", InstrumentSerifFontFamily),
  PLAYFAIR_DISPLAY("playfair_display", "Playfair Display", PlayfairDisplayFontFamily),
  PRESS_START_2P("press_start_2p", "Press Start 2P", PressStart2PFontFamily),
  QUICKSAND("quicksand", "Quicksand", QuicksandFontFamily),
  SPACE_GROTESK("space_grotesk", "Space Grotesk", SpaceGroteskFontFamily),
  TURRET_ROAD("turret_road", "Turret Road", TurretRoadFontFamily),
  VIAODA_LIBRE("viaoda_libre", "Viaoda Libre", ViaodaLibreFontFamily);

  companion object {
    fun fromKey(key: String?): AppFont? =
      if (key.isNullOrEmpty()) null else entries.find { it.key == key }
  }
}

object ThemeSettings {
  private const val PREFS_NAME = "box_settings"

  val themeOverride = mutableStateOf(Theme.THEME_AUTO)
  val customTheme = mutableStateOf(CustomTheme.SYSTEM)
  val catppuccinFlavor = mutableStateOf(CatppuccinFlavor.MOCHA)
  val catppuccinAccent = mutableStateOf(CatppuccinAccent.MAUVE)
  val draculaAccent = mutableStateOf(DraculaAccent.PURPLE)
  val ptyxisPalette = mutableStateOf(PtyxisPalette.NORD)
  val ptyxisExtendedPalette = mutableStateOf(PtyxisExtendedPalette.SOLARIZED)
  val appFont = mutableStateOf(AppFont.NUNITO)
  val chatFont = mutableStateOf<AppFont?>(null)
  val quickActionsFont = mutableStateOf<AppFont?>(null)
  val categoryTabsFont = mutableStateOf<AppFont?>(null)
  val fontScale = mutableFloatStateOf(1.0f)
  val monochromeAccents = mutableStateOf(false)

  fun loadFromPreferences(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    customTheme.value = CustomTheme.fromKey(prefs.getString("custom_theme", "system"))
    catppuccinFlavor.value = CatppuccinFlavor.fromKey(prefs.getString("catppuccin_flavor", "mocha"))
    catppuccinAccent.value = CatppuccinAccent.fromKey(prefs.getString("catppuccin_accent", "mauve"))
    draculaAccent.value = DraculaAccent.fromKey(prefs.getString("dracula_accent", "purple"))
    ptyxisPalette.value = PtyxisPalette.fromKey(prefs.getString("ptyxis_palette", "nord"))
    ptyxisExtendedPalette.value =
      PtyxisExtendedPalette.fromKey(prefs.getString("ptyxis_palette_extended", "solarized"))
    appFont.value = AppFont.fromKey(prefs.getString("app_font", "nunito")) ?: AppFont.NUNITO
    chatFont.value = AppFont.fromKey(prefs.getString("chat_font", ""))
    quickActionsFont.value = AppFont.fromKey(prefs.getString("quick_actions_font", ""))
    categoryTabsFont.value = AppFont.fromKey(prefs.getString("category_tabs_font", ""))
    fontScale.floatValue = prefs.getFloat("font_scale", 1.0f)
    monochromeAccents.value = prefs.getBoolean("monochrome_accents", false)
  }
}
