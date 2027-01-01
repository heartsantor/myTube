package io.github.heartsantor.mytube.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.LocalMessages

/** Like the contract of AndroidX, but the type of the file is only known when it is launched. */
internal object NewFile : ActivityResultContract<NewFile.Request, Uri?>() {
    class Request(val name: String, val mimeType: String)

    override fun createIntent(context: Context, input: Request): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType(input.mimeType)
        .putExtra(Intent.EXTRA_TITLE, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

/**
 * Opens one of Android's pages for files and folders.
 *
 * @param onMissing for devices without such a page, as many televisions are; shows a message by default
 */
@Composable
internal fun <I> rememberFilePicker(
    contract: ActivityResultContract<I, Uri?>,
    onMissing: (() -> Unit)? = null,
    onPicked: (Uri) -> Unit,
): (I) -> Unit {
    val messages = LocalMessages.current
    val missing = stringResource(R.string.no_file_picker)
    // The launcher registers again for every contract it has not seen before.
    val launcher = rememberLauncherForActivityResult(remember { contract }) { if (it != null) onPicked(it) }
    return { input ->
        try {
            launcher.launch(input)
        } catch (_: ActivityNotFoundException) {
            if (onMissing == null) messages.show(missing) else onMissing()
        }
    }
}
