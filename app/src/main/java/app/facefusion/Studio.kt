package app.facefusion

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.transformer.ExportException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

class Detected(val face: Face, val thumb: Bitmap)

class Picked(val uri: Uri, val video: Boolean, val preview: Bitmap, val faces: List<Detected>, val durationMs: Long = 0)

class Studio(private val ctx: Context, private val scope: CoroutineScope) {
    var settings by mutableStateOf(SettingsStore.load(ctx)); private set
    var modelsReady by mutableStateOf(Models.ready(ctx)); private set
    var source by mutableStateOf<Picked?>(null); private set
    var target by mutableStateOf<Picked?>(null); private set
    var sourceSelection by mutableStateOf(setOf<Int>()); private set
    var targetSelection by mutableStateOf(setOf<Int>()); private set
    var framePosition by mutableFloatStateOf(0.2f)
    var task by mutableStateOf<String?>(null); private set
    var progress by mutableStateOf<Float?>(null); private set
    var message by mutableStateOf<String?>(null)
    var photoOriginal by mutableStateOf<Bitmap?>(null); private set
    var photoResult by mutableStateOf<Bitmap?>(null); private set
    var videoResult by mutableStateOf<Uri?>(null); private set
    var videoAspect by mutableFloatStateOf(1f); private set
    var resultUri by mutableStateOf<Uri?>(null); private set

    val busy get() = task != null
    val canRun get() = modelsReady && !busy && source != null && target != null && sourceSelection.isNotEmpty()

    private var engine: Engine? = null
    private var engineThreads = 0
    private var job: Job? = null

    fun update(s: Settings) {
        settings = s
        SettingsStore.save(ctx, s)
    }

    private suspend fun engine(): Engine = withContext(Dispatchers.Default) {
        if (engine == null || engineThreads != settings.threads) {
            engine?.close()
            engine = Engine(ctx, settings.threads)
            engineThreads = settings.threads
        }
        engine!!
    }

    private suspend fun detect(bitmap: Bitmap): List<Detected> {
        val e = engine()
        return withContext(Dispatchers.Default) {
            e.detect(bitmap, settings.detectScore).sortedBy { it.centerX }.map { Detected(it, faceThumbnail(bitmap, it)) }
        }
    }

    private fun launch(label: String, block: suspend () -> Unit) {
        job = scope.launch {
            task = label
            progress = null
            message = null
            try {
                block()
            } catch (c: CancellationException) {
                message = "Annulé"
                throw c
            } catch (e: Throwable) {
                message = if (e is ExportException) "Erreur vidéo (${e.errorCodeName}) : ${generateSequence<Throwable>(e) { it.cause }.last().message}" else "Erreur : ${e.message}"
            } finally {
                task = null
                progress = null
            }
        }
    }

    fun downloadModels() = launch("Téléchargement des modèles") {
        Models.download(ctx, Models.required) { i, n, f -> progress = (i + f) / n }
        modelsReady = true
    }

    fun pickSource(uri: Uri) = launch("Détection des visages") {
        val bitmap = withContext(Dispatchers.Default) { decodeImage(ctx, uri, 2048) }
        val faces = detect(bitmap)
        source = Picked(uri, false, bitmap, faces)
        sourceSelection = if (faces.isEmpty()) emptySet() else setOf(faces.indices.maxBy { faces[it].face.area })
        if (faces.isEmpty()) message = "Aucun visage trouvé dans la photo source"
    }

    fun pickTarget(uri: Uri, video: Boolean) = launch("Détection des visages") {
        clearResult()
        targetSelection = emptySet()
        if (video) {
            val (frame, duration) = withContext(Dispatchers.Default) { VideoSwap.frame(ctx, uri, framePosition) }
            target = Picked(uri, true, frame, detect(frame), duration)
        } else {
            val bitmap = withContext(Dispatchers.Default) { decodeImage(ctx, uri, 2048) }
            target = Picked(uri, false, bitmap, detect(bitmap))
        }
        if (target!!.faces.isEmpty()) message = "Aucun visage détecté ici"
    }

    fun moveFrame() {
        val t = target?.takeIf { it.video } ?: return
        launch("Détection des visages") {
            val (frame, duration) = withContext(Dispatchers.Default) { VideoSwap.frame(ctx, t.uri, framePosition) }
            targetSelection = emptySet()
            target = Picked(t.uri, true, frame, detect(frame), duration)
        }
    }

    fun toggleSource(i: Int) {
        sourceSelection = if (i in sourceSelection) (if (sourceSelection.size > 1) sourceSelection - i else sourceSelection) else sourceSelection + i
    }

    fun toggleTarget(i: Int) {
        targetSelection = if (i in targetSelection) targetSelection - i else targetSelection + i
    }

    fun selectAllTargets() {
        targetSelection = emptySet()
    }

    private fun clearResult() {
        photoOriginal = null; photoResult = null; videoResult = null; resultUri = null
    }

    fun cancel() {
        job?.cancel()
    }

    fun run() = launch("Préparation") {
        clearResult()
        val s = settings
        val src = source!!
        val tgt = target!!
        if (s.enhance && !Models.has(ctx, Models.ENHANCER)) {
            task = "Téléchargement de l'amélioration"
            Models.download(ctx, listOf(Models.ENHANCER)) { _, _, f -> progress = f }
            progress = null
        }
        task = "Analyse des visages"
        val e = engine()
        val latent = withContext(Dispatchers.Default) { e.latent(sourceSelection.map { e.embedding(src.preview, src.faces[it].face) }) }
        val refs = withContext(Dispatchers.Default) { targetSelection.map { e.embedding(tgt.preview, tgt.faces[it].face) } }

        if (tgt.video) {
            task = "Traitement de la vidéo"
            val out = File(ctx.cacheDir, "out.mp4").apply { delete() }
            progress = 0f
            VideoSwap.run(ctx, tgt.uri, e, latent, refs, s, out) { progress = it / 100f }
            videoAspect = videoRatio(ctx, Uri.fromFile(out))
            val uri = saveVideo(ctx, out)
            videoResult = uri
            resultUri = uri
        } else {
            task = "Traitement de la photo"
            val original = withContext(Dispatchers.Default) { decodeImage(ctx, tgt.uri, s.photoMaxSide) }
            val result = withContext(Dispatchers.Default) { e.swapAll(original, latent, s, refs) }
            photoOriginal = original
            photoResult = result
            resultUri = saveImage(ctx, result, s.jpegQuality)
        }
        message = if (tgt.video) "Enregistré dans Films/FaceFusion" else "Enregistré dans Images/FaceFusion"
    }
}
