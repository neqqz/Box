package com.google.ai.edge.gallery.ui.translator

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TranslatorLanguage(
  val name: String,
  val code: String,
)

val SUPPORTED_TRANSLATOR_LANGUAGES = listOf(
  TranslatorLanguage("English", "en"),
  TranslatorLanguage("Spanish", "es"),
  TranslatorLanguage("French", "fr"),
  TranslatorLanguage("German", "de"),
  TranslatorLanguage("Italian", "it"),
  TranslatorLanguage("Portuguese", "pt"),
  TranslatorLanguage("Chinese (Mandarin)", "zh"),
  TranslatorLanguage("Japanese", "ja"),
  TranslatorLanguage("Korean", "ko"),
  TranslatorLanguage("Hindi", "hi"),
  TranslatorLanguage("Arabic", "ar"),
  TranslatorLanguage("Russian", "ru"),
  TranslatorLanguage("Vietnamese", "vi"),
  TranslatorLanguage("Thai", "th"),
  TranslatorLanguage("Indonesian", "id"),
  TranslatorLanguage("Turkish", "tr"),
  TranslatorLanguage("Polish", "pl"),
  TranslatorLanguage("Dutch", "nl"),
  TranslatorLanguage("Ukrainian", "uk"),
  TranslatorLanguage("Filipino", "fil"),
  TranslatorLanguage("Greek", "el"),
  TranslatorLanguage("Hebrew", "he"),
  TranslatorLanguage("Swedish", "sv"),
  TranslatorLanguage("Czech", "cs"),
)

enum class TranslatorTurnSide {
  A,
  B,
}

data class TranslatorTurn(
  val id: String,
  val side: TranslatorTurnSide,
  val sourceText: String,
  val translatedText: String,
  val isStreaming: Boolean = false,
)

data class TranslatorUiState(
  val langA: TranslatorLanguage = SUPPORTED_TRANSLATOR_LANGUAGES[0],
  val langB: TranslatorLanguage = SUPPORTED_TRANSLATOR_LANGUAGES[1],
  val activeSide: TranslatorTurnSide? = null,
  val turns: List<TranslatorTurn> = emptyList(),
  val statusMessage: String = "",
  val isTranslating: Boolean = false,
  val autoSpeak: Boolean = true,
  val autoMode: Boolean = false,
)

@HiltViewModel
class TranslatorViewModel @Inject constructor() : ViewModel() {
  private val _uiState = MutableStateFlow(TranslatorUiState())
  val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

  private var tts: TextToSpeech? = null
  private var ttsReady = false

  fun initPreferences(context: Context) {
    val prefs = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    val codeA = prefs.getString("translator_lang_a", "en") ?: "en"
    val codeB = prefs.getString("translator_lang_b", "es") ?: "es"
    val langA = SUPPORTED_TRANSLATOR_LANGUAGES.find { it.code == codeA } ?: SUPPORTED_TRANSLATOR_LANGUAGES[0]
    val langB = SUPPORTED_TRANSLATOR_LANGUAGES.find { it.code == codeB } ?: SUPPORTED_TRANSLATOR_LANGUAGES[1]
    val speak = prefs.getBoolean("translator_speak", true)
    val auto = prefs.getBoolean("translator_auto", false)
    _uiState.update { it.copy(langA = langA, langB = langB, autoSpeak = speak, autoMode = auto) }
  }

  fun setLanguage(context: Context, side: TranslatorTurnSide, language: TranslatorLanguage) {
    val prefs = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    val key = if (side == TranslatorTurnSide.A) "translator_lang_a" else "translator_lang_b"
    prefs.edit().putString(key, language.code).apply()
    _uiState.update { state ->
      if (side == TranslatorTurnSide.A) state.copy(langA = language) else state.copy(langB = language)
    }
  }

  fun swapLanguages(context: Context) {
    val current = _uiState.value
    setLanguage(context, TranslatorTurnSide.A, current.langB)
    setLanguage(context, TranslatorTurnSide.B, current.langA)
  }

  fun setAutoSpeak(enabled: Boolean, context: Context? = null) {
    _uiState.update { it.copy(autoSpeak = enabled) }
    context?.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
      ?.edit()?.putBoolean("translator_speak", enabled)?.apply()
    if (!enabled) {
      try {
        tts?.stop()
      } catch (_: Throwable) {}
    }
  }

  fun setAutoMode(context: Context, enabled: Boolean) {
    _uiState.update { it.copy(autoMode = enabled) }
    context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
      .edit().putBoolean("translator_auto", enabled).apply()
    if (!enabled) {
      try {
        tts?.stop()
      } catch (_: Throwable) {}
    }
  }

  fun clearTurns() {
    _uiState.update { it.copy(turns = emptyList(), statusMessage = "") }
  }

  fun speak(context: Context, text: String, languageCode: String) {
    if (text.isBlank()) return
    if (tts == null) {
      tts = TextToSpeech(context.applicationContext) { status ->
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
          tts?.language = Locale.forLanguageTag(languageCode)
          tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "translator_${System.currentTimeMillis()}")
        }
      }
    } else if (ttsReady) {
      tts?.language = Locale.forLanguageTag(languageCode)
      tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "translator_${System.currentTimeMillis()}")
    }
  }

  override fun onCleared() {
    super.onCleared()
    try {
      tts?.stop()
      tts?.shutdown()
    } catch (_: Throwable) {
    }
    tts = null
  }
}
