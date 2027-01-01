package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.backup.BackupManager
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    private fun channels(text: String) = BackupManager.parseSubscriptions(text, now = 0).map { it.channelId to it.name }

    @Test
    fun `reads the Google Takeout file`() {
        val csv = "Channel Id,Channel Url,Channel Title\r\n" +
            "UC1,http://www.youtube.com/channel/UC1,Blender\r\n" +
            "UC2,http://www.youtube.com/channel/UC2,\"Cooking, slowly \"\"well\"\"\"\r\n\r\n" +
            "UC1,http://www.youtube.com/channel/UC1,Blender\r\n"
        assertEquals(listOf("UC1" to "Blender", "UC2" to "Cooking, slowly \"well\""), channels(csv))
    }

    @Test
    fun `reads the NewPipe file and skips other services`() {
        val json = """{"app_version":"0.27","subscriptions":[
            {"service_id":0,"url":"https://www.youtube.com/channel/UC1","name":"Blender"},
            {"service_id":1,"url":"https://soundcloud.com/someone","name":"Someone"}]}"""
        assertEquals(listOf("UC1" to "Blender"), channels(json))
    }
}
