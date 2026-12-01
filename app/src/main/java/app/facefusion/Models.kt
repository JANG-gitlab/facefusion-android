package app.facefusion

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

object Models {
    private const val BASE = "https://github.com/facefusion/facefusion-assets/releases/download/models-3.0.0/"

    const val DETECTOR = "yoloface_8n.onnx"
    const val RECOGNIZER = "arcface_w600k_r50.onnx"
    const val SWAPPER = "inswapper_128.onnx"
    const val ENHANCER = "gfpgan_1.4.onnx"

    val required = listOf(DETECTOR, RECOGNIZER, SWAPPER)

    fun dir(ctx: Context) = File(ctx.filesDir, "models").apply { mkdirs() }

    fun has(ctx: Context, name: String) = File(dir(ctx), name).exists()

    fun ready(ctx: Context) = required.all { has(ctx, it) }

    suspend fun download(ctx: Context, names: List<String>, onProgress: (index: Int, count: Int, fraction: Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val missing = names.filterNot { has(ctx, it) }
            missing.forEachIndexed { index, name ->
                val part = File(dir(ctx), "$name.part")
                val conn = URL(BASE + name).openConnection()
                val total = conn.contentLengthLong.toFloat()
                conn.getInputStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(1 shl 16)
                        var done = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            onProgress(index, missing.size, done / total)
                        }
                    }
                }
                part.renameTo(File(dir(ctx), name))
            }
        }
}
