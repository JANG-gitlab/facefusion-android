package app.facefusion

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import java.io.File

fun decodeImage(ctx: Context, uri: Uri, maxSide: Int): Bitmap {
    val source = ImageDecoder.createSource(ctx.contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = maxOf(info.size.width, info.size.height).toFloat() / maxSide
        if (scale > 1f) decoder.setTargetSize((info.size.width / scale).toInt(), (info.size.height / scale).toInt())
    }
    return bitmap.copy(Bitmap.Config.ARGB_8888, true)
}

fun saveImage(ctx: Context, bitmap: Bitmap, quality: Int): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "facefusion_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FaceFusion")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
    ctx.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    return uri
}

fun saveVideo(ctx: Context, video: File): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "facefusion_${System.currentTimeMillis()}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/FaceFusion")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
    ctx.contentResolver.openOutputStream(uri)!!.use { out -> video.inputStream().use { it.copyTo(out) } }
    return uri
}

fun videoRatio(ctx: Context, uri: Uri): Float {
    val retriever = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
    try {
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toFloat()
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toFloat()
        val rotated = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)!!.toInt() % 180 != 0
        return if (rotated) h / w else w / h
    } finally {
        retriever.release()
    }
}

fun faceThumbnail(src: Bitmap, face: Face): Bitmap {
    val cx = (face.box[0] + face.box[2]) / 2
    val cy = (face.box[1] + face.box[3]) / 2
    val half = maxOf(face.box[2] - face.box[0], face.box[3] - face.box[1]) * 0.8f
    val left = (cx - half).toInt().coerceIn(0, src.width - 2)
    val top = (cy - half).toInt().coerceIn(0, src.height - 2)
    val side = minOf((half * 2).toInt(), src.width - left, src.height - top).coerceAtLeast(1)
    return Bitmap.createScaledBitmap(Bitmap.createBitmap(src, left, top, side, side), 160, 160, true)
}
