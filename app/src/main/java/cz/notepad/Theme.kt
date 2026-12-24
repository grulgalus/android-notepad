package cz.notepad

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlin.math.roundToInt

data class CustomTheme(
    val bg: Int = 0xFF101418.toInt(),
    val text: Int = 0xFFE3E3E8.toInt(),
    val accent: Int = 0xFF7AB8FF.toInt(),
    val bar: Int = 0xFF1C2228.toInt()
) {
    val isDark get() = Color(bg).luminance() < 0.5f

    fun toJson() = JSONObject().put("bg", bg).put("text", text).put("accent", accent).put("bar", bar).toString()

    fun scheme(): ColorScheme {
        val b = Color(bg); val t = Color(text); val a = Color(accent); val l = Color(bar)
        val soft = a.copy(alpha = 0.25f).compositeOver(b)
        val onA = if (a.luminance() < 0.4f) Color.White else Color.Black
        return (if (isDark) darkColorScheme() else lightColorScheme()).copy(
            primary = a, onPrimary = onA, tertiary = a,
            background = b, onBackground = t, surface = b, onSurface = t,
            onSurfaceVariant = t.copy(alpha = 0.75f), outline = t.copy(alpha = 0.5f),
            surfaceContainerLow = l, surfaceContainer = l, surfaceContainerHigh = l, surfaceContainerHighest = l,
            secondaryContainer = soft, onSecondaryContainer = t
        )
    }

    companion object {
        fun fromJson(s: String) = JSONObject(s).let {
            CustomTheme(it.getInt("bg"), it.getInt("text"), it.getInt("accent"), it.getInt("bar"))
        }
    }
}

@Composable
fun CustomThemeEditor(vm: NotesVm) {
    var editing by remember { mutableStateOf<Int?>(null) }
    val ctx = LocalContext.current
    fun toast(ok: Boolean, msg: String) {
        Toast.makeText(ctx, if (ok) msg else tr("Failed", "Nepovedlo se"), Toast.LENGTH_SHORT).show()
    }
    val exporter = rememberLauncherForActivityResult(CreateDocument("application/json")) { u ->
        if (u != null) toast(vm.exportTheme(u), tr("Theme exported", "Motiv exportován"))
    }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { u ->
        if (u != null) toast(vm.importTheme(u), tr("Theme imported", "Motiv načten"))
    }
    val c = vm.custom
    val rows = listOf(tr("Background", "Pozadí") to c.bg, "Text" to c.text, tr("Accent", "Zvýraznění") to c.accent, tr("Bars", "Lišty") to c.bar)

    rows.forEachIndexed { i, (label, value) ->
        Row(Modifier.fillMaxWidth().clickable { editing = i }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(Color(value), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
            Text(label, Modifier.weight(1f).padding(start = 12.dp))
            Text(String.format("#%06X", value and 0xFFFFFF))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ exporter.launch("motiv.json") }) { Text("Export") }
        OutlinedButton({ importer.launch(arrayOf("*/*")) }) { Text("Import") }
        TextButton({ vm.updateCustom(CustomTheme()) }) { Text(tr("Reset", "Obnovit")) }
    }

    editing?.let { i ->
        ColorDialog(rows[i].first, rows[i].second, { editing = null }) { new ->
            vm.updateCustom(when (i) { 0 -> c.copy(bg = new); 1 -> c.copy(text = new); 2 -> c.copy(accent = new); else -> c.copy(bar = new) })
            editing = null
        }
    }
}

@Composable
private fun ColorDialog(title: String, initial: Int, onDismiss: () -> Unit, onOk: (Int) -> Unit) {
    var r by remember { mutableFloatStateOf(((initial shr 16) and 255).toFloat()) }
    var g by remember { mutableFloatStateOf(((initial shr 8) and 255).toFloat()) }
    var b by remember { mutableFloatStateOf((initial and 255).toFloat()) }
    val color = 0xFF000000.toInt() or (r.roundToInt() shl 16) or (g.roundToInt() shl 8) or b.roundToInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().height(48.dp).background(Color(color)))
                Text(tr("Red", "Červená") + " ${r.roundToInt()}")
                Slider(r, { r = it }, valueRange = 0f..255f)
                Text(tr("Green", "Zelená") + " ${g.roundToInt()}")
                Slider(g, { g = it }, valueRange = 0f..255f)
                Text(tr("Blue", "Modrá") + " ${b.roundToInt()}")
                Slider(b, { b = it }, valueRange = 0f..255f)
            }
        },
        confirmButton = { TextButton({ onOk(color) }) { Text(tr("Apply", "Použít")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "Zrušit")) } })
}
