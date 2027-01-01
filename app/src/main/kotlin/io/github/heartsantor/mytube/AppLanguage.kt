package io.github.heartsantor.mytube

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/** The language of the app's own texts. From Android 13 on the system keeps it, before that the app does. */
object AppLanguage {
    /** Those with a translation. null is the language of the device. */
    val choices: List<String?> = listOf(null, "en", "bn")

    fun chosen(context: Context): String? =
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.takeUnless { it.isEmpty }?.get(0)?.language
        } else {
            preferences(context).getString(KEY, null)
        }

    /** Draws the app again in the new language. */
    fun choose(activity: Activity, language: String?) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(language.orEmpty())
            return
        }
        preferences(activity).edit { putString(KEY, language) }
        val resources = activity.applicationContext.resources
        // Otherwise notifications would keep the old language until the app is started again.
        @Suppress("DEPRECATION")
        resources.updateConfiguration(Configuration(resources.configuration).apply { use(language) }, resources.displayMetrics)
        activity.recreate()
    }

    /** For everything that has texts and is created by the system: the app, its activity and its service. */
    fun localized(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val language = preferences(base).getString(KEY, null) ?: return base
        return base.createConfigurationContext(Configuration().apply { use(language) })
    }

    private fun Configuration.use(language: String?) {
        val locale = language?.let(Locale::forLanguageTag) ?: Resources.getSystem().configuration.locales[0]
        // Numbers and dates are written the way of this one.
        Locale.setDefault(locale)
        setLocale(locale)
    }

    private fun preferences(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    private const val KEY = "language"
}
