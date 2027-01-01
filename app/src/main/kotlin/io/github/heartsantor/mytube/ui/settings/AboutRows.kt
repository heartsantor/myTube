package io.github.heartsantor.mytube.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.BuildConfig
import io.github.heartsantor.mytube.R

@Composable
internal fun VersionRow() = SettingRow(stringResource(R.string.version), value = BuildConfig.VERSION_NAME)

private class Credit(val name: String, val license: String, val url: String)

private const val APACHE = "Apache License 2.0"

/** Everything that is part of the finished app. */
private val libraries = listOf(
    Credit("AndroidX, Jetpack Compose, Media3, Room, WorkManager", APACHE, "https://github.com/androidx"),
    Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", APACHE, "https://github.com/Kotlin"),
    Credit("NewPipeExtractor", "GNU General Public License 3.0", "https://github.com/TeamNewPipe/NewPipeExtractor"),
    Credit("Coil", APACHE, "https://github.com/coil-kt/coil"),
    Credit("OkHttp, Okio", APACHE, "https://github.com/square/okhttp"),
    Credit("Guava", APACHE, "https://github.com/google/guava"),
    Credit("jsoup", "MIT License", "https://github.com/jhy/jsoup"),
    Credit("nanojson", "MIT License or $APACHE", "https://github.com/TeamNewPipe/nanojson"),
    Credit("Rhino", "Mozilla Public License 2.0", "https://github.com/mozilla/rhino"),
    Credit("Protocol Buffers", "BSD 3-Clause License", "https://github.com/protocolbuffers/protobuf"),
    Credit("desugar_jdk_libs", "GNU General Public License 2.0 with Classpath Exception", "https://github.com/google/desugar_jdk_libs"),
)

@Composable
internal fun LicensesPage() {
    val open = rememberOpener()
    val services = listOf(
        Credit("SponsorBlock", "CC BY-NC-SA 4.0", "https://sponsor.ajay.app"),
        Credit("DeArrow", stringResource(R.string.credit_dearrow), "https://dearrow.ajay.app"),
        Credit("Return YouTube Dislike", stringResource(R.string.credit_dislikes), "https://returnyoutubedislike.com"),
    )
    LazyColumn(
        Modifier.widthIn(max = 720.dp).fillMaxSize(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
    ) {
        items(libraries) { SettingRow(it.name, value = it.license) { open(it.url) } }
        item { GroupTitle(stringResource(R.string.credit_data)) }
        items(services) { SettingRow(it.name, value = it.license) { open(it.url) } }
    }
}
