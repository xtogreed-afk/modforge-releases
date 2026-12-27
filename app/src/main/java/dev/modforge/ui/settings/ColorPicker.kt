package dev.modforge.ui.settings

import dev.modforge.tr
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

private val PRESETS = listOf(
    tr("Зелёный", "Green") to 0xFF2E7D32, tr("Бирюзовый", "Teal") to 0xFF00897B, tr("Синий", "Blue") to 0xFF1E5AD9, tr("Фиолетовый", "Purple") to 0xFF7B3FE4,
    tr("Розовый", "Pink") to 0xFFD81B60, tr("Красный", "Red") to 0xFFD32F2F, tr("Оранжевый", "Orange") to 0xFFEF6C00, tr("Жёлтый", "Yellow") to 0xFFF9A825,
)

private fun hsv(argb: Int) = FloatArray(3).also { AndroidColor.colorToHSV(argb, it) }
private fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

@Composable
fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    var hue by remember { mutableFloatStateOf(hsv(color)[0]) }
    var saturation by remember { mutableFloatStateOf(hsv(color)[1]) }
    var code by remember { mutableStateOf(hex(color)) }

    fun pick(argb: Int) {
        hue = hsv(argb)[0]
        saturation = hsv(argb)[1]
        code = hex(argb)
        onChange(argb)
    }

    fun slide(h: Float, s: Float) {
        hue = h
        saturation = s
        val argb = AndroidColor.HSVToColor(floatArrayOf(h, s, 0.85f))
        code = hex(argb)
        onChange(argb)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PRESETS.forEach { (name, value) ->
                val argb = value.toInt()
                val selected = argb == color
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .selectable(selected, role = Role.RadioButton) { pick(argb) }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) { if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White) }
            }
        }

        Text(tr("Оттенок", "Hue"))
        Strip(List(13) { Color(AndroidColor.HSVToColor(floatArrayOf(it * 30f, 0.8f, 0.9f))) })
        Slider(value = hue, onValueChange = { slide(it, saturation) }, valueRange = 0f..360f)

        Text(tr("Насыщенность", "Saturation"))
        Strip(listOf(0f, 1f).map { Color(AndroidColor.HSVToColor(floatArrayOf(hue, it, 0.85f))) })
        Slider(value = saturation, onValueChange = { slide(hue, it) })

        OutlinedTextField(
            value = code,
            onValueChange = { text ->
                code = text.take(7)
                val digits = code.removePrefix("#")
                if (digits.length == 6 && digits.all { it.digitToIntOrNull(16) != null }) {
                    val argb = 0xFF000000.toInt() or digits.toInt(16)
                    hue = hsv(argb)[0]
                    saturation = hsv(argb)[1]
                    onChange(argb)
                }
            },
            label = { Text(tr("Код цвета", "Color code")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            textStyle = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun Strip(colors: List<Color>) {
    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Brush.horizontalGradient(colors)))
}
