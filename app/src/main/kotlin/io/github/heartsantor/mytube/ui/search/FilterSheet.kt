package io.github.heartsantor.mytube.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.SearchDate
import io.github.heartsantor.mytube.data.remote.SearchDuration
import io.github.heartsantor.mytube.data.remote.SearchFeature
import io.github.heartsantor.mytube.data.remote.SearchOrder
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton

/** Searches again only when the user is done, because several filters are often set together. */
@Composable
fun FilterSheet(request: SearchRequest, onApply: (SearchFilters) -> Unit, onDismiss: () -> Unit) {
    var filters by remember { mutableStateOf(request.filters) }
    AppSheet(onDismiss, stringResource(R.string.search_filters), scroll = false) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Choices(R.string.search_order, SearchOrder.entries, { it == filters.order }, { it.label }) { filters = filters.copy(order = it) }
            if (request.findsVideos) {
                Choices(R.string.search_date, listOf(null) + SearchDate.entries, { it == filters.date }, { it.label }) {
                    filters = filters.copy(date = it)
                }
                Choices(R.string.search_duration, listOf(null) + SearchDuration.entries, { it == filters.duration }, { it.label }) {
                    filters = filters.copy(duration = it)
                }
                // Live has its own pill above the results.
                Choices(R.string.search_features, SearchFeature.entries - SearchFeature.LIVE, { it in filters.features }, { it.label }, Role.Checkbox) {
                    filters = filters.copy(features = if (it in filters.features) filters.features - it else filters.features + it)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            TonalButton(stringResource(R.string.search_reset), { filters = SearchFilters() }, Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.search_apply), { onDismiss(); onApply(filters) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun <T> Choices(
    title: Int,
    items: List<T>,
    isSelected: (T) -> Boolean,
    label: (T) -> Int,
    role: Role = Role.Tab,
    onClick: (T) -> Unit,
) {
    Text(
        stringResource(title),
        Modifier.padding(top = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach {
            FilterPill(stringResource(label(it)), isSelected(it), { onClick(it) }, Modifier.minimumInteractiveComponentSize(), role = role)
        }
    }
}

private val SearchOrder.label
    get() = when (this) {
        SearchOrder.RELEVANCE -> R.string.search_order_relevance
        SearchOrder.POPULARITY -> R.string.search_order_popularity
    }

private val SearchDate?.label
    get() = when (this) {
        null -> R.string.search_any
        SearchDate.TODAY -> R.string.today
        SearchDate.THIS_WEEK -> R.string.search_this_week
        SearchDate.THIS_MONTH -> R.string.search_this_month
        SearchDate.THIS_YEAR -> R.string.search_this_year
    }

private val SearchDuration?.label
    get() = when (this) {
        null -> R.string.search_any
        SearchDuration.SHORT -> R.string.search_duration_short
        SearchDuration.MEDIUM -> R.string.search_duration_medium
        SearchDuration.LONG -> R.string.search_duration_long
    }

private val SearchFeature.label
    get() = when (this) {
        SearchFeature.LIVE -> R.string.tab_live
        SearchFeature.UHD_4K -> R.string.search_feature_4k
        SearchFeature.HD -> R.string.search_feature_hd
        SearchFeature.SUBTITLES -> R.string.subtitles
        SearchFeature.CREATIVE_COMMONS -> R.string.search_feature_creative_commons
        SearchFeature.HDR -> R.string.search_feature_hdr
        SearchFeature.LOCATION -> R.string.search_feature_location
    }
