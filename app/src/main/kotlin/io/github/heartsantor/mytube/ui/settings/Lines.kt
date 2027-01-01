package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.focusFrame
import kotlin.math.roundToInt

/**
 * One thing on a settings page. Pages only describe what is on them: [SettingsList] draws it and the
 * search reads it. The id is the text resource it begins with.
 */
sealed interface Item {
    @get:StringRes val id: Int
}

class Heading(override val id: Int) : Item

class Note(override val id: Int) : Item

/** Something to look at, such as an example. */
class Picture(override val id: Int, val content: @Composable () -> Unit) : Item

/** What can be changed or opened. [words] are other names people may search for. */
sealed interface Line : Item {
    @get:StringRes val about: Int?
    @get:StringRes val words: Int?
}

/** @param blocked says why the line has no effect at the moment, or null when it has */
class SwitchLine(
    override val id: Int,
    override val about: Int? = null,
    override val words: Int? = null,
    val blocked: (Settings) -> Int? = { null },
    val isOn: (Settings) -> Boolean,
    val set: Settings.(Boolean) -> Settings,
) : Line

/**
 * @param label names an option; the lists of countries and languages get their names only when needed
 * @param detail explains an option
 * @param sorted for long lists of names: orders all options but the first and adds a search field
 * @param slider for values along a scale; a remote chooses them from a list all the same
 * @param color marks the line with a dot and moves the short value to its end
 */
class ChoiceLine<T>(
    override val id: Int,
    override val about: Int? = null,
    override val words: Int? = null,
    val blocked: (Settings) -> Int? = { null },
    val options: (Settings) -> List<T>,
    val get: (Settings) -> T,
    val set: Settings.(T) -> Settings,
    val detail: Resources.(T) -> String? = { null },
    val sorted: Boolean = false,
    val slider: Boolean = false,
    val color: Color? = null,
    val label: Resources.(T) -> String,
) : Line

/** @param target a route, or the address of a web page */
class LinkLine(
    override val id: Int,
    override val about: Int? = null,
    override val words: Int? = null,
    val target: Any,
    val value: @Composable () -> String? = { null },
) : Line

/** For what needs more than one setting. */
class OtherLine(
    override val id: Int,
    override val about: Int? = null,
    override val words: Int? = null,
    val content: @Composable () -> Unit,
) : Line

private val LineShape = RoundedCornerShape(8.dp)

/** A line that opens or does something; without [onClick] it only tells something. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    about: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    color: Color? = null,
    end: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val action = if (onClick == null) Modifier.semantics(mergeDescendants = true) { }.focusable(LocalIsTv.current, interaction)
    else Modifier.clickable(interaction, ripple(), enabled, role = Role.Button, onClick = onClick)
    LineFrame(title, about, value, enabled, color, interaction, modifier, action) {
        if (end != null) {
            Text(end, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    about: String? = null,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val action = Modifier.toggleable(checked, interaction, ripple(), enabled, Role.Switch, onChange)
    LineFrame(title, about, null, enabled, null, interaction, modifier, action) {
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun LineFrame(
    title: String,
    about: String?,
    value: String?,
    enabled: Boolean,
    color: Color?,
    interaction: MutableInteractionSource,
    modifier: Modifier,
    action: Modifier,
    end: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().focusFrame(interaction, LineShape).clip(LineShape).then(action)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) Box(Modifier.size(12.dp).background(color, CircleShape))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                Modifier.alpha(if (enabled) 1f else 0.5f),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            listOfNotNull(value, about).forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        end()
    }
}

@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A remote can only scroll to what can have the focus, so on a TV a text takes it too. */
@Composable
fun NoteText(text: String, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text,
        modifier.focusFrame(interaction, LineShape).focusable(LocalIsTv.current, interaction).padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Draws [line] and changes the setting behind it. */
@Composable
fun <T> ChoiceSetting(line: ChoiceLine<T>, settings: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    val resources = LocalResources.current
    val title = stringResource(line.id)
    val blocked = line.blocked(settings)
    val selected = line.get(settings)
    val label = remember(line, selected, resources) { line.label(resources, selected) }
    if (line.slider && !LocalIsTv.current) {
        SliderRow(title, line.options(settings), selected, { line.label(resources, it) }) { value -> onChange { line.set(it, value) } }
        return
    }
    var open by remember { mutableStateOf(false) }
    SettingRow(
        title,
        // Kinds always say what they are. Elsewhere the explanation is in the list of options, to keep the page calm.
        about = (if (line.color != null) line.about else blocked)?.let { stringResource(it) },
        value = label.takeIf { line.color == null && blocked == null },
        end = label.takeIf { line.color != null && blocked == null },
        color = line.color,
        enabled = blocked == null,
        onClick = { open = true },
    )
    if (open) {
        ChoiceSheet(
            title = title,
            about = line.about?.let { stringResource(it) },
            options = line.options(settings),
            selected = selected,
            label = line.label,
            detail = line.detail,
            sorted = line.sorted,
            onDismiss = { open = false },
        ) { value -> onChange { line.set(it, value) } }
    }
}

@Composable
private fun <T> SliderRow(title: String, options: List<T>, selected: T, label: (T) -> String, onChange: (T) -> Unit) {
    val index = options.indexOf(selected).coerceAtLeast(0)
    // Follows the finger at once; the stored value comes back a moment later.
    var position by remember(index) { mutableFloatStateOf(index.toFloat()) }
    val shown = label(options[position.roundToInt()])
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(shown, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Slider(
            position,
            {
                if (it.roundToInt() != position.roundToInt()) onChange(options[it.roundToInt()])
                position = it
            },
            Modifier.semantics { contentDescription = title; stateDescription = shown },
            valueRange = 0f..options.lastIndex.toFloat(),
            steps = (options.size - 2).coerceAtLeast(0),
        )
    }
}
