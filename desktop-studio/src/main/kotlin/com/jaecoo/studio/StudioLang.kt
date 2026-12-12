package com.jaecoo.studio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import java.util.prefs.Preferences

enum class StudioLang(val code: String, val label: String) {
    TH("th", "TH"),
    EN("en", "EN")
}

object StudioLangStore {
    private val prefs: Preferences = Preferences.userNodeForPackage(StudioLangStore::class.java)
    private const val KEY_LANG = "studio_lang"

    fun load(): StudioLang {
        val v = prefs.get(KEY_LANG, StudioLang.TH.code)
        return if (v == StudioLang.EN.code) StudioLang.EN else StudioLang.TH
    }

    fun save(lang: StudioLang) {
        prefs.put(KEY_LANG, lang.code)
    }
}

val LocalStudioLang = compositionLocalOf { StudioLang.TH }

@Composable
@ReadOnlyComposable
fun tr(th: String, en: String): String =
    if (LocalStudioLang.current == StudioLang.EN) en else th
