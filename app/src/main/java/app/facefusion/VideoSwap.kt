@file:OptIn(UnstableApi::class)

package app.facefusion

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.effect.TextureOverlay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

object VideoSwap {
    // Chaque image de la vidéo est extraite, traitée par le moteur, puis réinjectée en plein cadre par Transformer (qui gère aussi l'audio)
    fun frame(ctx: Context, uri: Uri, fraction: Float): Pair<Bitmap, Long> {
        val retriever = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        try {
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val bitmap = retriever.getFrameAtTime((duration * 1000 * fraction).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!
            val scale = minOf(1f, 1600f / maxOf(bitmap.width, bitmap.height))
            return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) to duration
        } finally {
            retriever.release()
        }
    }

    suspend fun run(
        ctx: Context, input: Uri, engine: Engine, latent: FloatArray, targets: List<FloatArray>,
        settings: Settings, output: File, onProgress: (Int) -> Unit,
    ) {
        val retriever = MediaMetadataRetriever().apply { setDataSource(ctx, input) }
        try {
            fun meta(key: Int) = retriever.extractMetadata(key)!!.toInt()
            val rotated = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            val width = if (rotated) meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) else meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = if (rotated) meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) else meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val outHeight = (if (settings.videoHeight == 0) height else minOf(height, settings.videoHeight)) / 2 * 2
            val outWidth = (width * outHeight / height) / 2 * 2

            val frameSettings = settings.copy(enhance = settings.enhance && settings.enhanceVideo)
            val overlay = object : BitmapOverlay() {
                override fun getBitmap(presentationTimeUs: Long): Bitmap {
                    val frame = retriever.getScaledFrameAtTime(presentationTimeUs, MediaMetadataRetriever.OPTION_CLOSEST, outWidth, outHeight)
                        ?: return Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                    return engine.swapAll(frame, latent, frameSettings, targets)
                }
            }

            val item = EditedMediaItem.Builder(MediaItem.fromUri(input))
                .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(outHeight), OverlayEffect(listOf<TextureOverlay>(overlay)))))
                .build()

            coroutineScope {
                lateinit var transformer: Transformer
                val finished = CompletableDeferred<Unit>()
                val bitrate = (outWidth * outHeight * 30 * listOf(0.07, 0.12, 0.2)[settings.bitrate]).toInt()
                val encoder = DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .build()
                transformer = Transformer.Builder(ctx)
                    .setEncoderFactory(encoder)
                    .setMuxerFactory(InAppMp4Muxer.Factory())
                    .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            finished.complete(Unit)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            finished.completeExceptionally(exportException)
                        }
                    })
                    .build()
                transformer.start(item, output.path)
                val holder = ProgressHolder()
                val poller = launch {
                    while (true) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                        delay(500)
                    }
                }
                try {
                    finished.await()
                } finally {
                    poller.cancel()
                    if (!finished.isCompleted) transformer.cancel()
                }
            }
        } finally {
            retriever.release()
        }
    }
}
