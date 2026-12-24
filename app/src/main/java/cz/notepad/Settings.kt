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
            title = { Text(tr("Settings", "Nastavení")) },
            navigationIcon = { IconButton({ vm.showSettings = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Zpět")) } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Section(tr("Appearance", "Vzhled"))
            Choice(tr("Language", "Jazyk"), listOf("English", "Čeština"), if (Lang.cs) 1 else 0) { Lang.cs = it == 1 }
            Choice(tr("Theme", "Téma"), listOf(tr("System", "Systém"), tr("Light", "Světlé"), tr("Dark", "Tmavé"), tr("Custom", "Vlastní")), vm.theme) { vm.theme = it }
            if (vm.theme == 3) CustomThemeEditor(vm)
            else SwitchRow(tr("Wallpaper colors", "Barvy podle tapety"), vm.dynamic) { vm.dynamic = it }

            Section("Editor")
            Choice(tr("Font", "Písmo"), listOf("Monospace", tr("Sans serif", "Bezpatkové"), tr("Serif", "Patkové")), vm.font) { vm.font = it }
            Text(tr("Font size", "Velikost písma") + ": ${vm.fontSize.roundToInt()} sp", Modifier.padding(top = 8.dp))
            Slider(vm.fontSize, { vm.fontSize = it }, valueRange = 12f..28f, steps = 15)
            Text(tr("Sample text Aa 123", "Ukázka textu Aa 123"), fontSize = vm.fontSize.sp, fontFamily = fontFor(vm.font))
            SwitchRow(tr("Word wrap", "Zalamovat řádky"), vm.wrap) { vm.wrap = it }

            Section("Markdown")
            SwitchRow(tr("Syntax highlighting in editor", "Barevné zvýraznění v editoru"), vm.highlight) { vm.highlight = it }

            Section(tr("Other", "Ostatní"))
            SwitchRow(tr("Status bar (line, column, characters)", "Stavový řádek (řádek, sloupec, znaky)"), vm.statusBar) { vm.statusBar = it }
            Section(tr("Keyboard shortcuts", "Klávesové zkratky"))
            listOf(
                "Ctrl+N / Ctrl+T" to tr("New tab", "Nová karta"),
                "Ctrl+O" to tr("Open", "Otevřít"),
                "Ctrl+S" to tr("Save", "Uložit"),
                "Ctrl+Shift+S" to tr("Save as", "Uložit jako"),
                "Ctrl+W" to tr("Close tab", "Zavřít kartu"),
                "Ctrl+(Shift+)Tab" to tr("Switch tabs", "Přepnout kartu"),
                "Ctrl+F" to tr("Find", "Hledat"),
                "Ctrl+B / Ctrl+I" to tr("Bold / italic (markdown)", "Tučné / kurzíva (markdown)"),
                "Ctrl+P" to tr("Markdown preview", "Náhled markdownu"),
                "Ctrl + / - / 0" to tr("Font size", "Velikost písma"),
                "Ctrl+," to tr("Settings", "Nastavení")
            ).forEach { (keys, action) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(keys, Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                    Text(action, Modifier.weight(1f))
                }
            }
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
