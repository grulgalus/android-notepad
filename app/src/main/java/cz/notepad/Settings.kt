package cz.notepad

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

fun fontFor(i: Int): FontFamily = when (i) {
    1 -> FontFamily.SansSerif
    2 -> FontFamily.Serif
    else -> FontFamily.Monospace
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: NotesVm) {
    BackHandler { vm.showSettings = false }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Nastavení") },
            navigationIcon = { IconButton({ vm.showSettings = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Section("Vzhled")
            Choice("Téma", listOf("Systém", "Světlé", "Tmavé", "Vlastní"), vm.theme) { vm.theme = it }
            if (vm.theme == 3) CustomThemeEditor(vm)
            else SwitchRow("Barvy podle tapety", vm.dynamic) { vm.dynamic = it }

            Section("Editor")
            Choice("Písmo", listOf("Monospace", "Bezpatkové", "Patkové"), vm.font) { vm.font = it }
            Text("Velikost písma: ${vm.fontSize.roundToInt()} sp", Modifier.padding(top = 8.dp))
            Slider(vm.fontSize, { vm.fontSize = it }, valueRange = 12f..28f, steps = 15)
            Text("Ukázka textu Aa 123", fontSize = vm.fontSize.sp, fontFamily = fontFor(vm.font))
            SwitchRow("Zalamovat řádky", vm.wrap) { vm.wrap = it }

            Section("Markdown")
            SwitchRow("Barevné zvýraznění v editoru", vm.highlight) { vm.highlight = it }

            Section("Ostatní")
            SwitchRow("Stavový řádek (řádek, sloupec, znaky)", vm.statusBar) { vm.statusBar = it }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
private fun Choice(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, o -> FilterChip(selected == i, { onSelect(i) }, { Text(o) }) }
        }
    }
}
