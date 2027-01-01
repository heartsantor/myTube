package io.github.heartsantor.mytube.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.TRANSLATION_LANGUAGES
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.remote.translationLanguage
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.Translation
import io.github.heartsantor.mytube.player.cueAt
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.formatLanguage
import io.github.heartsantor.mytube.ui.settings.ChoiceSheet
import kotlinx.coroutines.delay

private const val LOOK_EVERY_MS = 100L

/** The player shows its own captions by itself, but not these. They look the same. */
@OptIn(UnstableApi::class)
@Composable
internal fun TranslatedCaptions(translation: Translation, player: Player, settings: Settings) {
    val context = LocalContext.current
    val view = remember(context) { SubtitleView(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(translation, player, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var shown: TranscriptCue? = null
            while (true) {
                val cue = translation.cueAt(player.currentPosition)
                if (cue != shown) view.setCues(listOfNotNull(cue?.let { Cue.Builder().setText(it.text).build() }))
                shown = cue
                delay(LOOK_EVERY_MS)
            }
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize(), update = { it.follow(settings) })
}

/** Says so once when YouTube did not want to translate, and goes back to the captions of the video. */
@Composable
internal fun TellAboutRefusal(translation: Translation?, controller: PlaybackController) {
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val refused = translation?.refused == true
    LaunchedEffect(refused) {
        if (!refused) return@LaunchedEffect
        messages.show(resources.getString(R.string.translation_refused))
        controller.translateCaptions(null)
    }
}

/** All languages YouTube translates into, with the one of the phone at the top. */
@Composable
internal fun TranslationSheet(selected: String?, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val own = translationLanguage(LocalConfiguration.current.locales[0])
    val languages = remember(own) { (listOfNotNull(own) + TRANSLATION_LANGUAGES).distinct() }
    ChoiceSheet(
        stringResource(R.string.translate_to), languages, selected.orEmpty(), { formatLanguage(it) }, onDismiss,
        about = stringResource(R.string.translate_about), sorted = true, onSelect = onSelect,
    )
}
