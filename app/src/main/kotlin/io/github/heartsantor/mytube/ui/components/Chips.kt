package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R

private val ChipShape = RoundedCornerShape(8.dp)

/**
 * One filter above a list. The chosen one is inverted, so it stands out without color.
 *
 * @param role for a screen reader: a tab when only one of a row can be chosen, a checkbox when several can be,
 * a button when a tap changes or opens something else
 */
@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    role: Role = Role.Tab,
    onHold: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .focusFrame(interaction, ChipShape)
            .clip(ChipShape)
            .background(if (selected) colors.inverseSurface else colors.surfaceVariant)
            .combinedClickable(
                interaction, ripple(), role = role,
                onLongClickLabel = onHold?.let { stringResource(R.string.more_options) }, onLongClick = onHold,
                onClick = onClick,
            )
            .semantics {
                if (role == Role.Tab) this.selected = selected
                if (role == Role.Checkbox) toggleableState = ToggleableState(selected)
            }
            .heightIn(min = 32.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (selected) colors.inverseOnSurface else colors.onSurface
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = color)
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/** A row of filters that scrolls sideways. */
@Composable
fun <T> PillRow(
    items: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    state: LazyListState = rememberLazyListState(),
    /** What holding an item does, if anything. */
    onHold: (T) -> (() -> Unit)? = { null },
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    LazyRow(
        modifier,
        state,
        contentPadding = PaddingValues(horizontal = padding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) item("leading") { leading() }
        itemsIndexed(items) { _, item -> FilterPill(label(item), item == selected, { onSelect(item) }, onHold = onHold(item)) }
        if (trailing != null) item("trailing") { trailing() }
    }
}

/** A round-ended button such as "Like" or "Share" below a video. */
@Composable
fun ActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    active: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .focusFrame(interaction, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        Icon(icon, contentDescription, Modifier.size(20.dp), tint = color)
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}
