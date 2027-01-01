package io.github.heartsantor.mytube.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.AppLanguage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import java.util.Locale

@Composable
internal fun LanguageRow() {
    val activity = LocalActivity.current ?: return
    val chosen = remember(activity) { AppLanguage.chosen(activity) }
    var choosing by remember { mutableStateOf(false) }
    SettingRow(stringResource(R.string.app_language), value = nameOf(chosen)) { choosing = true }
    if (choosing) AppSheet({ choosing = false }, stringResource(R.string.app_language)) {
        AppLanguage.choices.forEach { language ->
            ChoiceRow(nameOf(language), { choosing = false; AppLanguage.choose(activity, language) }, selected = language == chosen)
        }
    }
}

/** Each language in its own words, so that people find theirs whatever is set. */
@Composable
private fun nameOf(language: String?): String =
    language?.let(Locale::forLanguageTag)?.let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } } ?: stringResource(R.string.same_as_device)
