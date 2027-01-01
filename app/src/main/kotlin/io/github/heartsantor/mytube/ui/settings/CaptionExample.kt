package io.github.heartsantor.mytube.ui.settings

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.CaptionBackground
import io.github.heartsantor.mytube.ui.LocalContainer

/** A small picture with captions as they will look in a video. */
@OptIn(UnstableApi::class)
@Composable
internal fun CaptionExample() {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    BoxWithConstraints(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 400.dp).fillMaxWidth().aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF7FA3B8), Color(0xFFC9B48C), Color(0xFF6C7A55)))),
        Alignment.BottomCenter,
    ) {
        // Captions are sized by the height of the video, not by the font size of the device.
        val size = with(LocalDensity.current) { (maxHeight * SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * settings.subtitleScale).toSp() }
        Text(
            stringResource(R.string.captions_example),
            Modifier.padding(horizontal = 12.dp).padding(bottom = maxHeight * SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
                .background(
                    when (settings.captionBackground) {
                        CaptionBackground.NONE -> Color.Transparent
                        CaptionBackground.TRANSPARENT -> Color.Black.copy(alpha = 0.65f)
                        CaptionBackground.SOLID -> Color.Black
                    },
                )
                .padding(horizontal = 4.dp),
            style = TextStyle(
                color = Color(settings.captionColor),
                fontSize = size,
                lineHeight = size * 1.25f,
                textAlign = TextAlign.Center,
                shadow = if (settings.captionBackground == CaptionBackground.NONE) Shadow(Color.Black, blurRadius = 6f) else null,
            ),
        )
    }
}
