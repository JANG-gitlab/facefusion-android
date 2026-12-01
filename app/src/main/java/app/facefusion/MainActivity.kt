package app.facefusion

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Palette.Accent, onPrimary = Palette.Bg, background = Palette.Bg, onBackground = Palette.Text,
                    surface = Palette.Card, onSurface = Palette.Text,
                ),
            ) { App() }
        }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val studio = remember { Studio(ctx.applicationContext, scope) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    val pickSource = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(studio::pickSource) }
    val pickTarget = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        uri?.let { studio.pickTarget(it, ctx.contentResolver.getType(it)?.startsWith("video") == true) }
    }

    Scaffold(containerColor = Palette.Bg, bottomBar = { RunBar(studio) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Face Fusion", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { settingsOpen = true }, border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Line)) {
                    Text("Réglages", color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (!studio.modelsReady) {
                ModelsCard(studio)
            } else {
                Heading("01", "Visage source", studio.source?.let { "${it.faces.size} visage(s) détecté(s)" })
                MediaCard("PHOTO", "Choisir la photo du visage à utiliser", studio.source?.preview, enabled = !studio.busy) {
                    pickSource.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                }
                studio.source?.let { src ->
                    FaceStrip(src.faces, studio.sourceSelection, showAll = false, onAll = {}, onToggle = studio::toggleSource)
                    val n = studio.sourceSelection.size
                    Hint(if (n > 1) "Mélange de $n visages (moyenne des identités)" else "Touche plusieurs visages pour les mélanger")
                }

                Spacer(22)
                Heading("02", "Cible", studio.target?.let { "${it.faces.size} visage(s) détecté(s)" })
                val target = studio.target
                MediaCard(
                    if (target?.video == true) "VIDÉO · ${target.durationMs / 60000}:%02d".format(target.durationMs / 1000 % 60) else "PHOTO OU VIDÉO",
                    "Choisir la photo ou la vidéo à modifier", target?.preview, enabled = !studio.busy,
                ) { pickTarget.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo)) }
                if (target != null) {
                    if (target.video) {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Image de référence", color = Palette.Muted, fontSize = 12.sp)
                            Slider(
                                value = studio.framePosition, onValueChange = { studio.framePosition = it },
                                onValueChangeFinished = studio::moveFrame, enabled = !studio.busy,
                                modifier = Modifier.weight(1f).padding(start = 12.dp),
                                colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.Line),
                            )
                        }
                    }
                    FaceStrip(target.faces, studio.targetSelection, showAll = true, onAll = studio::selectAllTargets, onToggle = studio::toggleTarget)
                    val n = studio.targetSelection.size
                    Hint(if (n > 0) "$n visage(s) ciblé(s), les autres restent intacts" else "Tous les visages seront remplacés")
                }

                if (studio.photoResult != null || studio.videoResult != null) {
                    Spacer(22)
                    Heading("03", "Résultat", if (studio.photoResult != null) "Maintiens pour comparer" else null)
                    ResultCard(studio)
                }
            }
        }
    }

    if (settingsOpen) SettingsSheet(studio.settings, studio::update) { settingsOpen = false }
}

@Composable
private fun Spacer(height: Int) = androidx.compose.foundation.layout.Spacer(Modifier.height(height.dp))

@Composable
private fun Hint(text: String) = Text(text, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun ModelsCard(studio: Studio) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Palette.Card).border(1.dp, Palette.Line, RoundedCornerShape(26.dp)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Premier lancement", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "L'app télécharge les modèles d'IA (environ 740 Mo, une seule fois). Tout le traitement se fait ensuite sur ton téléphone, sans connexion.",
            color = Palette.Muted, fontSize = 14.sp,
        )
        Button(
            onClick = studio::downloadModels, enabled = !studio.busy, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Bg),
        ) { Text("Télécharger les modèles", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun MediaCard(tag: String, hint: String, bitmap: Bitmap?, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.75f).clip(shape).background(Palette.Card).border(1.dp, Palette.Line, shape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        if (bitmap == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Palette.Accent), contentAlignment = Alignment.Center) {
                    Text("+", color = Palette.Bg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                Text(hint, color = Palette.Muted, fontSize = 13.sp)
            }
        } else {
            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            Text(
                "Changer", color = Palette.Bg, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(CircleShape).background(Palette.Accent).padding(horizontal = 13.dp, vertical = 6.dp),
            )
        }
        Text(
            tag, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(CircleShape).background(Color(0xAA000000)).padding(horizontal = 11.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun FaceStrip(faces: List<Detected>, selected: Set<Int>, showAll: Boolean, onAll: () -> Unit, onToggle: (Int) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showAll) item {
            val on = selected.isEmpty()
            Text(
                "Tous", color = if (on) Palette.Bg else Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.height(58.dp).clip(CircleShape).background(if (on) Palette.Accent else Palette.Card)
                    .border(1.dp, if (on) Palette.Accent else Palette.Line, CircleShape).clickable(onClick = onAll)
                    .padding(horizontal = 16.dp).wrapCenter(),
            )
        }
        itemsIndexed(faces) { i, d ->
            val on = i in selected
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp).clickable { onToggle(i) }) {
                Image(
                    d.thumb.asImageBitmap(), null,
                    Modifier.size(58.dp).clip(CircleShape).border(3.dp, if (on) Palette.Accent else Palette.Line, CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Text("${i + 1}", color = if (on) Palette.Text else Palette.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

private fun Modifier.wrapCenter() = this.then(Modifier.padding(top = 17.dp))

@Composable
private fun ResultCard(studio: Studio) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(26.dp)
    val result = studio.photoResult
    if (result != null) {
        var showOriginal by remember { mutableStateOf(false) }
        val shown = if (showOriginal) studio.photoOriginal ?: result else result
        Box(
            Modifier.fillMaxWidth().clip(shape).border(1.dp, Palette.Line, shape).pointerInput(Unit) {
                detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
            },
        ) {
            Image(shown.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            Text(
                if (showOriginal) "ORIGINAL" else "RÉSULTAT", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(CircleShape).background(Color(0xAA000000)).padding(horizontal = 11.dp, vertical = 5.dp),
            )
        }
    }
    studio.videoResult?.let { uri ->
        AndroidView(
            factory = { c ->
                VideoView(c).apply {
                    setVideoURI(uri)
                    setOnPreparedListener { it.isLooping = true; start() }
                    setOnClickListener { if (isPlaying) pause() else start() }
                }
            },
            modifier = Modifier.fillMaxWidth().aspectRatio(studio.videoAspect).clip(shape).border(1.dp, Palette.Line, shape),
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            onClick = {
                studio.resultUri?.let { uri ->
                    val mime = if (studio.videoResult != null) "video/mp4" else "image/jpeg"
                    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(send, null))
                }
            },
            modifier = Modifier.weight(1f), border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Line),
        ) { Text("Partager", color = Palette.Text) }
    }
}

@Composable
private fun RunBar(studio: Studio) {
    Column(Modifier.fillMaxWidth().background(Palette.Bg).navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 10.dp)) {
        val message = studio.message
        if (message != null && !studio.busy) {
            Text(message, color = Palette.Accent, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(studio.settings.summary, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        }
        val progress = studio.progress
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(if (studio.canRun || studio.busy) Palette.Accent else Palette.Accent.copy(alpha = 0.3f))
                .clickable(enabled = studio.canRun, onClick = studio::run),
            contentAlignment = Alignment.Center,
        ) {
            if (studio.busy && progress != null) {
                LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxSize(),
                    color = Color(0x33000000), trackColor = Color.Transparent, drawStopIndicator = {},
                )
            }
            Text(
                if (studio.busy) studio.task + (progress?.let { " " + (it * 100).toInt() + " %" } ?: "...") else "Lancer le swap",
                color = Palette.Bg, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
            )
        }
        if (studio.busy) TextButton(onClick = studio::cancel, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Annuler", color = Palette.Muted)
        }
    }
}
