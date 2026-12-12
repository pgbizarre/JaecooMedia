package com.jaecoo.media.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLang(val code: String, val label: String) {
    TH("th", "TH"),
    EN("en", "EN")
}

object AppLangManager {
    private const val PREF_NAME = "jaecoo_lang_prefs"
    private const val KEY_LANG = "app_lang"

    private val _lang = MutableStateFlow(AppLang.TH)
    val lang: StateFlow<AppLang> = _lang.asStateFlow()

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANG, AppLang.TH.code)
        _lang.value = if (saved == AppLang.EN.code) AppLang.EN else AppLang.TH
    }

    fun setLang(context: Context, newLang: AppLang) {
        _lang.value = newLang
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, newLang.code)
            .apply()
    }

    fun toggle(context: Context) {
        val next = if (_lang.value == AppLang.TH) AppLang.EN else AppLang.TH
        setLang(context, next)
    }

    fun pick(th: String, en: String): String =
        if (_lang.value == AppLang.EN) en else th
}

val LocalAppLang = compositionLocalOf { AppLang.TH }

@Composable
@ReadOnlyComposable
fun tr(th: String, en: String): String =
    if (LocalAppLang.current == AppLang.EN) en else th
