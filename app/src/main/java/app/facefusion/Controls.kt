package app.facefusion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

object Palette {
    val Bg = Color(0xFF0D0D10)
    val Card = Color(0xFF16161B)
    val Card2 = Color(0xFF202127)
    val Line = Color(0xFF2A2B33)
    val Text = Color(0xFFF3F3F5)
    val Muted = Color(0xFF8B8C97)
    val Accent = Color(0xFFD7FF3A)
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Card2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) Palette.Accent else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Palette.Bg else Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp)
            if (description != null) Text(description, fontSize = 12.sp, color = Palette.Muted)
        }
        Box(
            Modifier.padding(start = 14.dp).size(46.dp, 28.dp).clip(RoundedCornerShape(14.dp))
                .background(if (checked) Palette.Accent else Palette.Card2)
                .border(1.dp, if (checked) Palette.Accent else Palette.Line, RoundedCornerShape(14.dp)),
        ) {
            Box(
                Modifier.padding(start = if (checked) 21.dp else 3.dp, top = 3.dp).size(20.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (checked) Palette.Bg else Palette.Muted),
            )
        }
    }
}

@Composable
fun SliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, description: String? = null,
    scale: Float = 1f, onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Row {
            Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${(value * scale).roundToInt()}$unit", fontSize = 14.sp, color = Palette.Accent, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Palette.Accent, activeTrackColor = Palette.Accent,
                inactiveTrackColor = Palette.Line,
            ),
        )
        if (description != null) Text(description, fontSize = 12.sp, color = Palette.Muted)
    }
}

@Composable
fun ChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Text(label, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        Segmented(options, selected, onSelect)
    }
}

@Composable
fun Section(title: String, subtitle: String, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("  $subtitle", fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
            Text(if (open) "⌃" else "⌄", color = Palette.Muted)
        }
        AnimatedVisibility(open) { Column { content() } }
    }
}

@Composable
fun Heading(index: String, title: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(index, color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = Palette.Muted, fontSize = 12.sp)
    }
}
