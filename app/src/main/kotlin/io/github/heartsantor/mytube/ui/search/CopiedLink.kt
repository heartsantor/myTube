package io.github.heartsantor.mytube.ui.search

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier
import io.github.heartsantor.mytube.model.YouTubeIds

/** An address the user has copied in another app, such as from a chat. */
internal class CopiedLink(private val context: Context) {
    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    /**
     * From Android 12 on, the system tells the user when an app reads what was copied. Therefore only the kind of
     * text is asked for there, and the text itself when the user wants to open it.
     */
    fun exists(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return read() != null
        val about = clipboard.primaryClipDescription ?: return false
        return about.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
            about.getConfidenceScore(TextClassifier.TYPE_URL) > 0.5f
    }

    fun read(): YouTubeIds.Link? =
        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.let(YouTubeIds::parse)
}
