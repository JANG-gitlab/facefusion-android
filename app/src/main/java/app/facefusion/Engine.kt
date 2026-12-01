package app.facefusion

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class Face(val box: FloatArray, val landmarks: FloatArray) {
    val area get() = (box[2] - box[0]) * (box[3] - box[1])
    val centerX get() = (box[0] + box[2]) / 2
}

class Engine(private val ctx: Context, threads: Int) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) }
    private val dir = Models.dir(ctx)
    private val detector = session(Models.DETECTOR)
    private val recognizer = session(Models.RECOGNIZER)
    private val swapperLazy = lazy { session(Models.SWAPPER) }
    private val enhancerLazy = lazy { session(Models.ENHANCER) }
    private val emap = FloatArray(512 * 512).also {
        val bytes = ctx.assets.open("emap.bin").use { s -> s.readBytes() }
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it)
    }
    private val enhanceMask by lazy { boxMask(512, 0.3f, intArrayOf(0, 0, 0, 0)) }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var maskKey: List<Number> = emptyList()
    private var maskCache = FloatArray(0)

    private fun session(name: String) = env.createSession(File(dir, name).path, options)

    fun detect(src: Bitmap, threshold: Float): List<Face> {
        val ratio = min(DETECT / src.width.toFloat(), DETECT / src.height.toFloat())
        val w = (src.width * ratio).toInt()
        val h = (src.height * ratio).toInt()
        val pixels = IntArray(w * h)
        Bitmap.createScaledBitmap(src, w, h, true).getPixels(pixels, 0, w, 0, 0, w, h)

        val plane = DETECT * DETECT
        val input = FloatArray(3 * plane) { -127.5f / 128f }
        for (y in 0 until h) for (x in 0 until w) {
            val p = pixels[y * w + x]
            val i = y * DETECT + x
            input[i] = ((p and 0xFF) - 127.5f) / 128f
            input[plane + i] = (((p shr 8) and 0xFF) - 127.5f) / 128f
            input[2 * plane + i] = (((p shr 16) and 0xFF) - 127.5f) / 128f
        }

        val out = run(detector, "input" to tensor(input, 1, 3, DETECT, DETECT), 20 * ANCHORS)
        val candidates = (0 until ANCHORS)
            .filter { out[4 * ANCHORS + it] > threshold }
            .sortedByDescending { out[4 * ANCHORS + it] }
            .map { i ->
                val cx = out[i]; val cy = out[ANCHORS + i]; val bw = out[2 * ANCHORS + i]; val bh = out[3 * ANCHORS + i]
                val landmarks = FloatArray(10) { k -> out[(5 + (k / 2) * 3 + k % 2) * ANCHORS + i] / ratio }
                Face(floatArrayOf((cx - bw / 2) / ratio, (cy - bh / 2) / ratio, (cx + bw / 2) / ratio, (cy + bh / 2) / ratio), landmarks)
            }
        val kept = mutableListOf<Face>()
        for (c in candidates) if (kept.none { iou(it.box, c.box) > 0.4f }) kept += c
        return kept
    }

    fun embedding(src: Bitmap, face: Face): FloatArray {
        val (crop, _) = align(src, face.landmarks, TEMPLATE_112, 112)
        val pixels = IntArray(112 * 112)
        crop.getPixels(pixels, 0, 112, 0, 0, 112, 112)
        val plane = 112 * 112
        val input = FloatArray(3 * plane)
        for (i in pixels.indices) {
            val p = pixels[i]
            input[i] = ((p shr 16) and 0xFF) / 127.5f - 1f
            input[plane + i] = ((p shr 8) and 0xFF) / 127.5f - 1f
            input[2 * plane + i] = (p and 0xFF) / 127.5f - 1f
        }
        return normalize(run(recognizer, "input" to tensor(input, 1, 3, 112, 112), 512))
    }

    // Moyenne des identités puis projection par la matrice emap propre à inswapper
    fun latent(embeddings: List<FloatArray>): FloatArray {
        val mean = normalize(FloatArray(512) { j -> embeddings.sumOf { it[j].toDouble() }.toFloat() / embeddings.size })
        return FloatArray(512) { j ->
            var s = 0f
            for (i in 0 until 512) s += mean[i] * emap[i * 512 + j]
            s
        }
    }

    fun swapAll(frame: Bitmap, latent: FloatArray, s: Settings, targets: List<FloatArray> = emptyList()): Bitmap {
        val result = frame.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        var faces = detect(frame, s.detectScore).sortedByDescending { it.area }
        if (targets.isNotEmpty()) {
            faces = faces.filter { f -> embedding(frame, f).let { e -> targets.any { dot(it, e) >= s.similarity } } }
        }
        faces = faces.take(s.maxFaces)

        for (face in faces) {
            val (crop, matrix) = align(frame, face.landmarks, TEMPLATE_128, 128)
            canvas.drawBitmap(swapCrop(crop, latent, s), Matrix().also { matrix.invert(it) }, paint)
        }
        if (s.enhance) for (face in faces) enhance(result, canvas, face, s.enhanceBlend)
        return result
    }

    private fun swapCrop(crop: Bitmap, latent: FloatArray, s: Settings): Bitmap {
        val n = 128 * 128
        val pixels = IntArray(n)
        crop.getPixels(pixels, 0, 128, 0, 0, 128, 128)
        val input = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = pixels[i]
            input[i] = ((p shr 16) and 0xFF) / 255f
            input[n + i] = ((p shr 8) and 0xFF) / 255f
            input[2 * n + i] = (p and 0xFF) / 255f
        }
        val swapper = swapperLazy.value
        val out = tensor(input, 1, 3, 128, 128).use { target ->
            tensor(latent, 1, 512).use { source ->
                swapper.run(mapOf("target" to target, "source" to source)).use { r ->
                    (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(3 * n).also { b.get(it) } }
                }
            }
        }
        val mask = mask(s)
        if (s.colorMatch) matchColors(input, out, mask, n)
        val argb = IntArray(n) { i ->
            val r = (out[i] * 255f).roundToInt().coerceIn(0, 255)
            val g = (out[n + i] * 255f).roundToInt().coerceIn(0, 255)
            val b = (out[2 * n + i] * 255f).roundToInt().coerceIn(0, 255)
            ((mask[i] * s.opacity * 255f).roundToInt() shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(argb, 128, 128, Bitmap.Config.ARGB_8888)
    }

    // Recale moyenne et écart-type de chaque canal du visage généré sur ceux du visage d'origine
    private fun matchColors(original: FloatArray, swapped: FloatArray, mask: FloatArray, n: Int) {
        for (c in 0 until 3) {
            var count = 0; var mo = 0.0; var ms = 0.0
            for (i in 0 until n) if (mask[i] > 0.5f) { mo += original[c * n + i]; ms += swapped[c * n + i]; count++ }
            if (count == 0) continue
            mo /= count; ms /= count
            var vo = 0.0; var vs = 0.0
            for (i in 0 until n) if (mask[i] > 0.5f) {
                vo += (original[c * n + i] - mo) * (original[c * n + i] - mo)
                vs += (swapped[c * n + i] - ms) * (swapped[c * n + i] - ms)
            }
            val gain = (sqrt(vo / count) / max(sqrt(vs / count), 1e-4)).coerceIn(0.5, 2.0)
            for (i in 0 until n) swapped[c * n + i] = ((swapped[c * n + i] - ms) * gain + mo).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun enhance(result: Bitmap, canvas: Canvas, face: Face, blend: Float) {
        val session = enhancerLazy.value
        val (crop, matrix) = align(result, face.landmarks, TEMPLATE_512, 512)
        val n = 512 * 512
        val pixels = IntArray(n)
        crop.getPixels(pixels, 0, 512, 0, 0, 512, 512)
        val input = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = pixels[i]
            input[i] = (((p shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
            input[n + i] = (((p shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
            input[2 * n + i] = ((p and 0xFF) / 255f - 0.5f) / 0.5f
        }
        val out = run(session, session.inputNames.first() to tensor(input, 1, 3, 512, 512), 3 * n)
        val argb = IntArray(n) { i ->
            val r = ((out[i].coerceIn(-1f, 1f) + 1f) / 2f * 255f).roundToInt()
            val g = ((out[n + i].coerceIn(-1f, 1f) + 1f) / 2f * 255f).roundToInt()
            val b = ((out[2 * n + i].coerceIn(-1f, 1f) + 1f) / 2f * 255f).roundToInt()
            ((enhanceMask[i] * blend * 255f).roundToInt() shl 24) or (r shl 16) or (g shl 8) or b
        }
        canvas.drawBitmap(Bitmap.createBitmap(argb, 512, 512, Bitmap.Config.ARGB_8888), Matrix().also { matrix.invert(it) }, paint)
    }

    private fun mask(s: Settings): FloatArray {
        val key = listOf(s.maskBlur, s.padTop, s.padRight, s.padBottom, s.padLeft)
        if (key != maskKey) {
            maskCache = boxMask(128, s.maskBlur, intArrayOf(s.padTop, s.padRight, s.padBottom, s.padLeft))
            maskKey = key
        }
        return maskCache
    }

    private fun align(src: Bitmap, landmarks: FloatArray, template: FloatArray, size: Int): Pair<Bitmap, Matrix> {
        val matrix = similarity(landmarks, template, size)
        val crop = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(crop).drawBitmap(src, matrix, paint)
        return crop to matrix
    }

    private fun run(session: OrtSession, input: Pair<String, OnnxTensor>, size: Int): FloatArray =
        input.second.use { t ->
            session.run(mapOf(input.first to t)).use { r ->
                (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(size).also { b.get(it) } }
            }
        }

    private fun tensor(data: FloatArray, vararg shape: Int) =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape.map { it.toLong() }.toLongArray())

    override fun close() {
        detector.close(); recognizer.close()
        if (swapperLazy.isInitialized()) swapperLazy.value.close()
        if (enhancerLazy.isInitialized()) enhancerLazy.value.close()
        options.close()
    }

    companion object {
        private const val DETECT = 640
        private const val ANCHORS = 8400

        private val TEMPLATE_112 = floatArrayOf(
            0.34191607f, 0.46157411f, 0.65653393f, 0.45983393f, 0.50022500f,
            0.64050536f, 0.37097589f, 0.82469196f, 0.63151696f, 0.82325089f,
        )
        private val TEMPLATE_128 = floatArrayOf(
            0.36167656f, 0.40387734f, 0.63696719f, 0.40235469f, 0.50019687f,
            0.56044219f, 0.38710391f, 0.72160547f, 0.61507734f, 0.72034453f,
        )
        private val TEMPLATE_512 = floatArrayOf(
            0.37691676f, 0.46864664f, 0.62285697f, 0.46912813f, 0.50123859f,
            0.61331904f, 0.39308822f, 0.72541100f, 0.61150205f, 0.72490465f,
        )

        fun dot(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in a.indices) s += a[i] * b[i]
            return s
        }

        private fun normalize(v: FloatArray): FloatArray {
            val norm = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
            return FloatArray(v.size) { v[it] / norm }
        }

        private fun iou(a: FloatArray, b: FloatArray): Float {
            val w = min(a[2], b[2]) - max(a[0], b[0])
            val h = min(a[3], b[3]) - max(a[1], b[1])
            if (w <= 0 || h <= 0) return 0f
            val inter = w * h
            return inter / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter)
        }

        // Similitude (rotation, échelle, translation) par moindres carrés entre les 5 repères et le gabarit
        private fun similarity(src: FloatArray, template: FloatArray, size: Int): Matrix {
            val dst = FloatArray(10) { template[it] * size }
            var msx = 0f; var msy = 0f; var mdx = 0f; var mdy = 0f
            for (i in 0 until 5) { msx += src[2 * i] / 5; msy += src[2 * i + 1] / 5; mdx += dst[2 * i] / 5; mdy += dst[2 * i + 1] / 5 }
            var num1 = 0f; var num2 = 0f; var den = 0f
            for (i in 0 until 5) {
                val sx = src[2 * i] - msx; val sy = src[2 * i + 1] - msy
                val dx = dst[2 * i] - mdx; val dy = dst[2 * i + 1] - mdy
                num1 += sx * dx + sy * dy
                num2 += sx * dy - sy * dx
                den += sx * sx + sy * sy
            }
            val a = num1 / den
            val b = num2 / den
            return Matrix().apply {
                setValues(floatArrayOf(a, -b, mdx - (a * msx - b * msy), b, a, mdy - (b * msx + a * msy), 0f, 0f, 1f))
            }
        }

        // Masque rectangulaire à bords flous, marges en pourcentage (haut, droite, bas, gauche)
        private fun boxMask(size: Int, blurRatio: Float, pad: IntArray): FloatArray {
            val blur = (size * 0.5f * blurRatio).toInt()
            val edge = max(blur / 2, 1)
            val top = max(edge, size * pad[0] / 100)
            val right = max(edge, size * pad[1] / 100)
            val bottom = max(edge, size * pad[2] / 100)
            val left = max(edge, size * pad[3] / 100)
            val m = FloatArray(size * size) { i ->
                val x = i % size; val y = i / size
                if (x < left || y < top || x >= size - right || y >= size - bottom) 0f else 1f
            }
            if (blur == 0) return m
            val sigma = blur * 0.25f
            val radius = ceil(3 * sigma).toInt()
            val kernel = FloatArray(2 * radius + 1) { exp(-((it - radius) * (it - radius)) / (2 * sigma * sigma)) }
            val total = kernel.sum()
            for (i in kernel.indices) kernel[i] /= total
            val tmp = FloatArray(m.size)
            for (y in 0 until size) for (x in 0 until size) {
                var s = 0f
                for (k in -radius..radius) s += m[y * size + (x + k).coerceIn(0, size - 1)] * kernel[k + radius]
                tmp[y * size + x] = s
            }
            for (y in 0 until size) for (x in 0 until size) {
                var s = 0f
                for (k in -radius..radius) s += tmp[(y + k).coerceIn(0, size - 1) * size + x] * kernel[k + radius]
                m[y * size + x] = s
            }
            return m
        }
    }
}
