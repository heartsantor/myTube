package io.github.heartsantor.mytube.player

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import io.github.heartsantor.mytube.data.settings.Settings
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MobileDataNoticeTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `tells once for every change to mobile data`() = runTest {
        val notice = MobileDataNotice(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "told.preferences_pb") })
        var told = 0
        notice.follow(flowOf(true)) { told++ }
        assertEquals(1, told)
        // The app was started again in the same network.
        notice.follow(flowOf(true)) { told++ }
        assertEquals(1, told)
        notice.follow(flowOf(false)) { told++ }
        notice.follow(flowOf(true)) { told++ }
        assertEquals(2, told)
    }

    @Test
    fun `says nothing when the connection changes before a video plays`() = runTest {
        val notice = MobileDataNotice(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "told.preferences_pb") })
        val waits = Job()
        var told = 0
        val connections = flow {
            emit(true)
            waits.join()
            emit(false)
        }
        notice.follow(connections) {
            waits.complete()
            awaitCancellation()
        }
        notice.follow(flowOf(true)) { told++ }
        assertEquals(1, told)
    }

    @Test
    fun `names the limit of the settings or what was chosen for the video`() {
        val settings = Settings(maxHeightMobile = 720)
        assertEquals(720, mobileDataLines(settings, TrackOptions()))
        assertEquals(480, mobileDataLines(settings.copy(dataSaver = true), TrackOptions()))
        assertEquals(360, mobileDataLines(settings, TrackOptions(QualityMode.SAVER)))
        assertNull(mobileDataLines(settings.copy(maxHeightMobile = 0), TrackOptions()))
        assertNull(mobileDataLines(settings, TrackOptions(QualityMode.HIGH)))
        val chosen = QualityOption(TrackGroup(Format.Builder().build()), 0, lines = 1080, fps = 30, hdr = false, codec = "", bitrate = 0)
        assertEquals(1080, mobileDataLines(settings, TrackOptions(QualityMode.FIXED, selectedQuality = chosen)))
    }
}
