package io.github.heartsantor.mytube.ui.shorts

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.QualityMode
import io.github.heartsantor.mytube.player.ShortPage
import io.github.heartsantor.mytube.player.ShortsPlayers
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.HideRows
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.SheetPageTitle
import io.github.heartsantor.mytube.ui.formatSpeed

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private enum class MenuPage { MAIN, SPEED, CAPTIONS, QUALITY }

/** Everything that is needed too rarely for a button on the picture. */
@Composable
internal fun ShortsMenu(page: ShortPage, model: ShortsViewModel, ui: ShortsUi, settings: Settings) {
    var open by remember { mutableStateOf(MenuPage.MAIN) }
    val close = { ui.sheet = null }
    AppSheet(close, page = open) {
        if (open != MenuPage.MAIN) {
            BackHandler { open = MenuPage.MAIN }
            SheetPageTitle(stringResource(open.title)) { open = MenuPage.MAIN }
        }
        when (open) {
            MenuPage.MAIN -> MainPage(page, model, ui, settings) { open = it }
            MenuPage.SPEED -> SpeedPage(model.players, close)
            MenuPage.CAPTIONS -> CaptionsPage(page, model.players, close)
            MenuPage.QUALITY -> QualityPage(model.players, close)
        }
    }
}

private val MenuPage.title: Int
    get() = when (this) {
        MenuPage.MAIN -> R.string.more_options
        MenuPage.SPEED -> R.string.speed
        MenuPage.CAPTIONS -> R.string.subtitles
        MenuPage.QUALITY -> R.string.quality
    }

@Composable
private fun MainPage(page: ShortPage, model: ShortsViewModel, ui: ShortsUi, settings: Settings, onOpen: (MenuPage) -> Unit) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val choices by model.players.choices.collectAsStateWithLifecycle()
    val video = page.video

    fun closing(action: () -> Unit): () -> Unit = {
        ui.sheet = null
        action()
    }
    ChoiceRow(stringResource(R.string.description), { ui.sheet = ShortsSheet.DESCRIPTION }, icon = Icons.AutoMirrored.Outlined.Notes)
    ChoiceRow(stringResource(R.string.speed), { onOpen(MenuPage.SPEED) }, icon = Icons.Outlined.Speed, detail = speedLabel(choices.speed))
    val caption = page.captions.find { it.selected }
    if (page.captions.isNotEmpty()) {
        ChoiceRow(
            stringResource(R.string.subtitles), { onOpen(MenuPage.CAPTIONS) },
            icon = Icons.Outlined.ClosedCaption, detail = caption?.label ?: stringResource(R.string.off),
        )
    }
    ChoiceRow(stringResource(R.string.quality), { onOpen(MenuPage.QUALITY) }, icon = Icons.Outlined.Tune, detail = stringResource(choices.quality.label))
    CheckRow(
        stringResource(R.string.shorts_play_next), settings.shortsPlayNext,
        { container.launch { this.settings.update { it.copy(shortsPlayNext = !it.shortsPlayNext) } } },
        detail = stringResource(R.string.shorts_play_next_about),
    )
    ChoiceRow(stringResource(R.string.shorts_clear_view), closing { ui.clear = true }, icon = Icons.Outlined.VisibilityOff)
    ChoiceRow(
        stringResource(R.string.shorts_normal_player),
        closing { video.copy(isShort = false).let { actions.play(it, listOf(it)) } },
        icon = Icons.Outlined.OndemandVideo,
    )
    HideRows(video, closing(model::dropWanted))
}

@Composable
private fun SpeedPage(players: ShortsPlayers, close: () -> Unit) {
    val choices by players.choices.collectAsStateWithLifecycle()
    SPEEDS.forEach { speed ->
        ChoiceRow(speedLabel(speed), { players.setSpeed(speed); close() }, selected = speed == choices.speed)
    }
}

@Composable
private fun CaptionsPage(page: ShortPage, players: ShortsPlayers, close: () -> Unit) {
    ChoiceRow(stringResource(R.string.off), { players.setCaptions(null); close() }, selected = page.captions.none { it.selected })
    page.captions.forEach { ChoiceRow(it.label, { players.setCaptions(it); close() }, selected = it.selected) }
}

@Composable
private fun QualityPage(players: ShortsPlayers, close: () -> Unit) {
    val choices by players.choices.collectAsStateWithLifecycle()
    listOf(QualityMode.AUTO, QualityMode.HIGH, QualityMode.SAVER).forEach { mode ->
        ChoiceRow(
            stringResource(mode.label), { players.setQuality(mode); close() },
            selected = mode == choices.quality, detail = mode.about?.let { stringResource(it) },
        )
    }
}

@Composable
private fun speedLabel(speed: Float) = if (speed == 1f) stringResource(R.string.speed_normal) else formatSpeed(speed)

private val QualityMode.label: Int
    get() = when (this) {
        QualityMode.HIGH -> R.string.quality_high
        QualityMode.SAVER -> R.string.quality_saver
        QualityMode.AUTO, QualityMode.FIXED -> R.string.quality_auto
    }

private val QualityMode.about: Int?
    get() = when (this) {
        QualityMode.HIGH -> R.string.shorts_quality_high_about
        QualityMode.SAVER -> R.string.shorts_quality_saver_about
        QualityMode.AUTO, QualityMode.FIXED -> null
    }
