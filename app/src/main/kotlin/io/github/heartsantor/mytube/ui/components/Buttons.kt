package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The one thing a screen suggests to do, such as "Subscribe" or "Play all". */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    PillButton(text, onClick, modifier, icon, MaterialTheme.colorScheme.inverseSurface, MaterialTheme.colorScheme.inverseOnSurface)

@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    PillButton(text, onClick, modifier, icon, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)

@Composable
private fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, background: Color, content: Color) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .focusFrame(interaction, CircleShape)
            .clip(CircleShape)
            .background(background)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = content)
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** For dialogs, and for small things such as the answers to a comment. */
@Composable
fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    TextButton(onClick, modifier.focusFrame(interaction, CircleShape), enabled, interactionSource = interaction) { Text(text) }
}

/** An icon alone. A remote needs the frame, because the usual tint of a focused button is hard to see from a sofa. */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: Dp = 24.dp,
    tint: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick, Modifier.focusFrame(interaction, CircleShape), enabled, interactionSource = interaction) {
        Icon(icon, label, Modifier.size(size), tint.takeOrElse { LocalContentColor.current })
    }
}
