package app.facefusion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

// Les modèles et les médias de test sont copiés dans filesDir via adb avant le lancement
@RunWith(AndroidJUnit4::class)
class PipelineTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun file(name: String) = File(ctx.filesDir, name)
    private fun bitmap(name: String) = BitmapFactory.decodeFile(file(name).path).copy(Bitmap.Config.ARGB_8888, true)

    @Test
    fun photoSwapChangesTheFace() {
        Engine(ctx, 4).use { engine ->
            val source = bitmap("p0.jpg")
            val latent = engine.detect(source, 0.5f).maxByOrNull { it.area }?.let { engine.latent(listOf(engine.embedding(source, it))) }
            assertNotNull(latent)
            val target = bitmap("p1.jpg")
            val result = engine.swapAll(target, latent!!, Settings())
            file("photo_out.jpg").outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            assertEquals(target.width, result.width)
            val a = IntArray(target.width * target.height).also { target.getPixels(it, 0, target.width, 0, 0, target.width, target.height) }
            val b = IntArray(a.size).also { result.getPixels(it, 0, result.width, 0, 0, result.width, result.height) }
            assertTrue(a.indices.count { a[it] != b[it] } > a.size / 20)
        }
    }

    @Test
    fun videoSwapProducesFile() = runBlocking {
        Engine(ctx, 4).use { engine ->
            val source = bitmap("p0.jpg")
            val latent = engine.latent(listOf(engine.embedding(source, engine.detect(source, 0.5f).maxByOrNull { it.area }!!)))
            val out = file("video_out.mp4").apply { delete() }
            withContext(Dispatchers.Main) {
                VideoSwap.run(ctx, Uri.fromFile(file("test.mp4")), engine, latent, emptyList(), Settings(), out) {}
            }
            assertTrue(out.length() > 10_000)
        }
    }
}
