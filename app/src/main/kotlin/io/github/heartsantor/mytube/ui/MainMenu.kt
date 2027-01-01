package io.github.heartsantor.mytube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.WhileIncognito

@Composable
private fun TabItem(tab: Tab, tabs: Tabs, modifier: Modifier, showLabel: Boolean = true) {
    val selected = tab == tabs.current
    Column(
        modifier.selectable(
            selected = selected,
            interactionSource = null,
            indication = ripple(bounded = false, radius = 36.dp),
            role = Role.Tab,
            onClick = { tabs.choose(tab) },
        ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val label = stringResource(tab.label)
        Icon(if (selected) tab.selectedIcon else tab.icon, if (showLabel) null else label, Modifier.size(24.dp))
        if (showLabel) Text(label, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Tabs.shown(): List<Tab> {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    return items.shownFor(settings.menuPages, current)
}

/** The main menu of phones. */
@Composable
fun BottomBar(tabs: Tabs, modifier: Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Row(Modifier.navigationBarsPadding().fillMaxWidth().height(52.dp).selectableGroup()) {
            tabs.shown().forEach { TabItem(it, tabs, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** The main menu of tablets and of phones held sideways. */
@Composable
fun SideBar(tabs: Tabs) {
    val lowScreen = LocalConfiguration.current.screenHeightDp < 480
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
            .width(72.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .selectableGroup()
            .padding(vertical = 4.dp),
    ) {
        tabs.shown().forEach { TabItem(it, tabs, Modifier.fillMaxWidth().height(if (lowScreen) 52.dp else 68.dp), showLabel = !lowScreen) }
    }
}

/** The main menu of televisions: icons at the side that unfold as soon as the remote moves onto them. */
@Composable
fun TvDrawer(tabs: Tabs) {
    var open by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (open) 220.dp else 64.dp, tween(150), label = "drawer")
    val entry = remember { FocusRequester() }
    // On the first page Back opens the menu. Only the next one leaves the app, so that nobody is out by accident.
    BackHandler(!open) { entry.requestFocus() }
    Box(Modifier.zIndex(1f).width(64.dp).fillMaxHeight()) {
        Column(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(width)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.background)
                .onFocusChanged { open = it.hasFocus }
                .focusProperties {
                    // Android puts the focus here when it is lost, and up from the first row of a page leads here too.
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Down || requestedFocusDirection == FocusDirection.Up) cancelFocusChange()
                        else entry.requestFocus()
                    }
                }
                .focusGroup()
                .padding(horizontal = 10.dp, vertical = 24.dp),
        ) {
            val last = tabs.items.last()
            tabs.shown().forEach { tab ->
                // The settings are needed rarely, so they keep away from the rest.
                if (tab == last) {
                    Spacer(Modifier.weight(1f))
                    WhileIncognito { onClick -> DrawerItem(stringResource(R.string.incognito_on), IncognitoIcon, open, onClick, tint = MaterialTheme.colorScheme.primary) }
                }
                val selected = tab == tabs.current
                DrawerItem(
                    stringResource(tab.label), if (selected) tab.selectedIcon else tab.icon, open, { tabs.choose(tab) },
                    (if (selected) Modifier.focusRequester(entry) else Modifier).semantics { this.selected = selected },
                    selected, selectedIcon = tab.selectedIcon,
                )
            }
        }
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectedIcon: ImageVector = icon,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val content = if (focused) colors.inverseOnSurface else tint
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    focused -> colors.inverseSurface
                    selected && open -> colors.surfaceVariant
                    else -> Color.Transparent
                },
            )
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .height(44.dp)
            .padding(start = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (focused) selectedIcon else icon, if (open) null else label, Modifier.size(22.dp), tint = content)
        if (open) Text(label, Modifier.padding(start = 16.dp), color = content, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}
