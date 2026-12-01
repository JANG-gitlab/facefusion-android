package app.facefusion

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(s: Settings, onChange: (Settings) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.Card,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text("Réglages", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 14.dp))
            Segmented(listOf("Rapide", "Équilibré", "Max"), s.presetIndex) { onChange(s.withPreset(it)) }
            Text(
                if (s.presetIndex < 0) "Réglages personnalisés" else "Préréglage actif",
                color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )

            Section("Qualité", "Netteté et résolution", startOpen = true) {
                SwitchRow("Amélioration du visage", "Plus net, plus lent. Télécharge 340 Mo au premier usage.", s.enhance) { onChange(s.copy(enhance = it)) }
                if (s.enhance) SliderRow("Intensité de l'amélioration", s.enhanceBlend, 0f..1f, " %", scale = 100f) { onChange(s.copy(enhanceBlend = it)) }
                SwitchRow("Harmoniser les couleurs", "Rapproche le teint du visage de celui de la scène.", s.colorMatch) { onChange(s.copy(colorMatch = it)) }
                ChoiceRow("Résolution photo max", listOf("1080", "2048", "4096"), listOf(1080, 2048, 4096).indexOf(s.photoMaxSide)) {
                    onChange(s.copy(photoMaxSide = listOf(1080, 2048, 4096)[it]))
                }
                SliderRow("Qualité JPEG", s.jpegQuality.toFloat(), 70f..100f, "") { onChange(s.copy(jpegQuality = it.toInt())) }
            }

            Section("Fusion", "Masque et fondu") {
                SliderRow("Opacité du visage", s.opacity, 0f..1f, " %", scale = 100f) { onChange(s.copy(opacity = it)) }
                SliderRow("Flou des bords", s.maskBlur, 0f..1f, " %", scale = 100f) { onChange(s.copy(maskBlur = it)) }
                SliderRow("Marge haut", s.padTop.toFloat(), 0f..30f, " %") { onChange(s.copy(padTop = it.toInt())) }
                SliderRow("Marge bas", s.padBottom.toFloat(), 0f..30f, " %") { onChange(s.copy(padBottom = it.toInt())) }
                SliderRow("Marge gauche", s.padLeft.toFloat(), 0f..30f, " %") { onChange(s.copy(padLeft = it.toInt())) }
                SliderRow("Marge droite", s.padRight.toFloat(), 0f..30f, " %") { onChange(s.copy(padRight = it.toInt())) }
            }

            Section("Visages", "Détection et sélection") {
                SliderRow(
                    "Sensibilité de détection", s.detectScore, 0.2f..0.9f, " %", scale = 100f,
                    description = "Plus bas, plus de visages repérés (et de faux positifs).",
                ) { onChange(s.copy(detectScore = it)) }
                SliderRow(
                    "Précision de reconnaissance", s.similarity, 0.2f..0.7f, " %", scale = 100f,
                    description = "Pour cibler une personne précise dans une vidéo.",
                ) { onChange(s.copy(similarity = it)) }
                SliderRow("Visages max par image", s.maxFaces.toFloat(), 1f..10f, "") { onChange(s.copy(maxFaces = it.toInt())) }
            }

            Section("Vidéo", "Export") {
                ChoiceRow("Résolution max", listOf("480p", "720p", "1080p", "Originale"), listOf(480, 720, 1080, 0).indexOf(s.videoHeight)) {
                    onChange(s.copy(videoHeight = listOf(480, 720, 1080, 0)[it]))
                }
                ChoiceRow("Qualité d'encodage", listOf("Économe", "Standard", "Élevée"), s.bitrate) { onChange(s.copy(bitrate = it)) }
                SwitchRow("Amélioration en vidéo", "Très lent sur téléphone, à réserver aux clips courts.", s.enhanceVideo) { onChange(s.copy(enhanceVideo = it)) }
            }

            Section("Avancé", "Performance") {
                SliderRow(
                    "Threads de calcul", s.threads.toFloat(), 1f..8f, "",
                    description = "Plus de threads, plus rapide mais plus chaud.",
                ) { onChange(s.copy(threads = it.toInt())) }
            }

            OutlinedButton(onClick = { onChange(Settings()) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text("Réinitialiser les réglages", color = Palette.Muted)
            }
        }
    }
}
