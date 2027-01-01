package io.github.heartsantor.mytube.data.remote

import androidx.compose.runtime.Immutable
import java.util.Locale

/** Subtitles in one language. */
@Immutable
data class Caption(val url: String, val label: String, val language: String, val automatic: Boolean)

/** Written by a person beats written by a machine, but a language the user reads beats both. */
internal fun bestCaption(captions: List<Caption>, languages: List<String>): Caption? {
    val byPeopleFirst = captions.sortedBy { it.automatic }
    return languages.firstNotNullOfOrNull { wanted -> byPeopleFirst.find { it.language.primary == wanted.primary } }
        // Automatic subtitles are in the language that is spoken, and other languages were made from that.
        ?: captions.find { it.automatic }?.let { spoken -> byPeopleFirst.find { it.language.primary == spoken.language.primary } }
        ?: captions.firstOrNull()
}

private val String.primary get() = substringBefore('-').lowercase()

/** What YouTube translates captions into. Some of its codes are old ones. */
val TRANSLATION_LANGUAGES = (
    "af ak am ar as ay az be bg bho bn bs ca ceb co cs cy da de dv ee el en eo es et eu fa fi fil fr fy ga gd gl gn gu ha haw hi hmn hr " +
        "ht hu hy id ig is it iw ja jv ka kk km kn ko kri ku ky la lb lg ln lo lt lv mg mi mk ml mn mr ms mt my ne nl no nso ny om or pa " +
        "pl ps pt qu ro ru rw sa sd si sk sl sm sn so sq sr st su sv sw ta te tg th ti tk tr ts tt ug uk ur uz vi xh yi yo zh-Hans zh-Hant zu"
    ).split(' ')

/** The code of [TRANSLATION_LANGUAGES] for the language of [locale], or null if YouTube does not know it. */
fun translationLanguage(locale: Locale): String? = when (val code = locale.language) {
    "he" -> "iw"
    "in" -> "id"
    "ji" -> "yi"
    "nb", "nn" -> "no"
    "tl" -> "fil"
    "zh" -> if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
    else -> code
}.takeIf { it in TRANSLATION_LANGUAGES }
