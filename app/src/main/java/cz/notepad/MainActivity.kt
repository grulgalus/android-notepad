package cz.notepad

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject

class Doc(val id: Long, name: String, text: String, uri: Uri?, saved: String = text) {
    var name by mutableStateOf(name)
    var uri by mutableStateOf(uri)
    var saved by mutableStateOf(saved)
    var tf by mutableStateOf(TextFieldValue(text))
    var preview by mutableStateOf(false)
    val isMd get() = name.endsWith(".md", true) || name.endsWith(".markdown", true)
    val dirty get() = tf.text != saved
}

class NotesVm(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("session", 0)
    val docs = mutableStateListOf<Doc>()
    var current by mutableIntStateOf(0)
    var wrap by mutableStateOf(prefs.getBoolean("wrap", true))
    var theme by mutableIntStateOf(prefs.getInt("theme", 0))          // 0 systém, 1 světlé, 2 tmavé
    var dynamic by mutableStateOf(prefs.getBoolean("dynamic", true))
    var font by mutableIntStateOf(prefs.getInt("font", 0))            // 0 mono, 1 sans, 2 serif
    var fontSize by mutableFloatStateOf(prefs.getFloat("fontSize", 16f))
    var statusBar by mutableStateOf(prefs.getBoolean("status", true))
    var highlight by mutableStateOf(prefs.getBoolean("hl", true))
    var showSettings by mutableStateOf(false)
    var shortcut by mutableStateOf<Pair<Int, Boolean>?>(null)   // klávesa + Shift

    // Vlastní motiv: /data/data/cz.notepad/files/theme.json
    private val themeFile = java.io.File(app.filesDir, "theme.json")
    var custom by mutableStateOf(runCatching { CustomTheme.fromJson(themeFile.readText()) }.getOrDefault(CustomTheme()))

    fun updateCustom(c: CustomTheme) { custom = c; runCatching { themeFile.writeText(c.toJson()) } }

    fun exportTheme(uri: Uri): Boolean = runCatching {
        app.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(custom.toJson()) }
    }.isSuccess

    fun importTheme(uri: Uri): Boolean = runCatching {
        val json = app.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        updateCustom(CustomTheme.fromJson(json))
    }.isSuccess

    init {
        Lang.cs = prefs.getBoolean("cs", false)
        runCatching {
            val a = JSONArray(prefs.getString("docs", "[]"))
            for (i in 0 until a.length()) a.getJSONObject(i).let {
                docs += Doc(it.getLong("id"), it.getString("name"), it.getString("text"),
                    it.optString("uri").takeIf { u -> u.isNotEmpty() }?.let(Uri::parse), it.getString("saved"))
            }
            current = prefs.getInt("current", 0).coerceIn(0, (docs.size - 1).coerceAtLeast(0))
        }
        if (docs.isEmpty()) add()
    }

    fun add(name: String = tr("Untitled", "Bez názvu")) { docs += Doc(System.nanoTime(), name, "", null); current = docs.lastIndex }

    fun close(i: Int) {
        if (i !in docs.indices) return
        docs.removeAt(i)
        if (i < current) current--
        if (docs.isEmpty()) add()
        current = current.coerceIn(0, docs.lastIndex)
    }

    fun persist() {
        val a = JSONArray()
        docs.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("text", it.tf.text)
            .put("uri", it.uri?.toString() ?: "").put("saved", it.saved)) }
        prefs.edit().putString("docs", a.toString()).putInt("current", current).putBoolean("wrap", wrap)
            .putInt("theme", theme).putBoolean("dynamic", dynamic).putInt("font", font)
            .putFloat("fontSize", fontSize).putBoolean("status", statusBar).putBoolean("hl", highlight).putBoolean("cs", Lang.cs).apply()
    }

    fun openUri(uri: Uri) {
        docs.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }?.let { current = it; return }
        runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val text = runCatching { app.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }.getOrNull() ?: return
        val name = app.contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: tr("File", "Soubor")
        docs += Doc(System.nanoTime(), name, text, uri); current = docs.lastIndex
    }

    fun addText(text: String) {
        docs += Doc(System.nanoTime(), tr("Untitled", "Bez názvu"), text, null, saved = ""); current = docs.lastIndex
    }

    // false = zápis se nepovedl (např. správce souborů dal jen právo ke čtení)
    fun saveTo(doc: Doc, uri: Uri): Boolean {
        return runCatching { app.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(doc.tf.text) } }
            .onSuccess {
                doc.uri = uri; doc.saved = doc.tf.text
                app.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) doc.name = c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                }
            }.isSuccess
    }
}

class MainActivity : ComponentActivity() {
    private val vm: NotesVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            val ctx = LocalContext.current
            val dark = when (vm.theme) { 1 -> false; 2 -> true; 3 -> vm.custom.isDark; else -> isSystemInDarkTheme() }
            val scheme = when {
                vm.theme == 3 -> vm.custom.scheme()
                vm.dynamic && dark -> dynamicDarkColorScheme(ctx)
                vm.dynamic -> dynamicLightColorScheme(ctx)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
                onDispose { }
            }
            MaterialTheme(colorScheme = scheme) {
                val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openUri) }
                val saveTxt = rememberLauncherForActivityResult(CreateDocument("text/plain")) { u ->
                    u?.let { vm.saveTo(vm.docs[vm.current], it) }
                }
                val saveMd = rememberLauncherForActivityResult(CreateDocument("text/markdown")) { u ->
                    u?.let { vm.saveTo(vm.docs[vm.current], it) }
                }
                if (vm.showSettings) SettingsScreen(vm) else NotepadScreen(vm,
                    onOpen = { open.launch(arrayOf("*/*")) },
                    onSave = { d, forceAs ->
                        val u = d.uri
                        if (forceAs || u == null || !vm.saveTo(d, u))
                            if (d.isMd) saveMd.launch(d.name) else saveTxt.launch(d.name.removeSuffix(".txt") + ".txt")
                    })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    // Otevření ze správce souborů (VIEW) a sdílení z jiných aplikací (SEND)
    private fun handle(i: Intent?) {
        if (i == null) return
        when (i.action) {
            Intent.ACTION_VIEW -> i.data?.let(vm::openUri)
            Intent.ACTION_SEND -> {
                val stream = IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
                val text = i.getStringExtra(Intent.EXTRA_TEXT)
                if (stream != null) vm.openUri(stream) else if (text != null) vm.addText(text)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.isCtrlPressed && !event.isAltPressed && !vm.showSettings && event.keyCode in SHORTCUT_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.shortcut = event.keyCode to event.isShiftPressed
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() { vm.persist(); super.onStop() }
}

@Composable
fun NotepadScreen(vm: NotesVm, onOpen: () -> Unit, onSave: (Doc, Boolean) -> Unit) {
    val doc = vm.docs[vm.current]
    var menu by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Int?>(null) }
    var showPlugins by remember { mutableStateOf(false) }

    LaunchedEffect(vm.shortcut) {
        val (key, shift) = vm.shortcut ?: return@LaunchedEffect
        vm.shortcut = null
        if (confirm != null || showPlugins) return@LaunchedEffect
        val d = vm.docs[vm.current]
        val editingMd = d.isMd && !d.preview
        when (key) {
            KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_T -> vm.add()
            KeyEvent.KEYCODE_O -> onOpen()
            KeyEvent.KEYCODE_S -> onSave(d, shift)
            KeyEvent.KEYCODE_W -> if (d.dirty) confirm = vm.current else vm.close(vm.current)
            KeyEvent.KEYCODE_TAB -> vm.current = (vm.current + (if (shift) -1 else 1) + vm.docs.size) % vm.docs.size
            KeyEvent.KEYCODE_F -> find = !find
            KeyEvent.KEYCODE_B -> if (editingMd) d.wrap("**")
            KeyEvent.KEYCODE_I -> if (editingMd) d.wrap("*")
            KeyEvent.KEYCODE_P -> if (d.isMd) d.preview = !d.preview
            KeyEvent.KEYCODE_COMMA -> vm.showSettings = true
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> vm.fontSize = (vm.fontSize + 1f).coerceAtMost(28f)
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> vm.fontSize = (vm.fontSize - 1f).coerceAtLeast(12f)
            KeyEvent.KEYCODE_0 -> vm.fontSize = 16f
        }
        Unit
    }
    val cs = MaterialTheme.colorScheme
    val hl = remember(cs) { MdHighlight(cs) }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.statusBarsPadding()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Vlastní panel karet: ScrollableTabRow z Material 3 padal při přidání karty
                        val tabs = rememberLazyListState()
                        LaunchedEffect(vm.current, vm.docs.size) { tabs.animateScrollToItem(vm.current.coerceAtLeast(0)) }
                        LazyRow(Modifier.weight(1f).padding(start = 8.dp, top = 6.dp), state = tabs, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(vm.docs, key = { _, d -> d.id }) { i, d ->
                                Surface(
                                    onClick = { vm.current = i },
                                    color = if (i == vm.current) MaterialTheme.colorScheme.background else Color0,
                                    shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                                ) {
                                    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text((if (d.dirty) "● " else "") + d.name, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                                        IconButton({ if (d.dirty) confirm = i else vm.close(i) }, Modifier.size(32.dp)) {
                                            Icon(Icons.Default.Close, tr("Close", "Zavřít"), Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                        IconButton({ vm.add() }) { Icon(Icons.Default.Add, tr("New tab", "Nová karta")) }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(tr("Open…", "Otevřít…")) }, { menu = false; onOpen() })
                                DropdownMenuItem({ Text(tr("New markdown tab", "Nová markdown karta")) }, { menu = false; vm.add(tr("Untitled.md", "Bez názvu.md")) })
                                DropdownMenuItem({ Text(tr("Save", "Uložit")) }, { menu = false; onSave(doc, false) })
                                DropdownMenuItem({ Text(tr("Save as…", "Uložit jako…")) }, { menu = false; onSave(doc, true) })
                                DropdownMenuItem({ Text(tr("Find", "Hledat")) }, { menu = false; find = !find })
                                DropdownMenuItem(
                                    { Text(tr("Word wrap", "Zalamovat řádky")) },
                                    { vm.wrap = !vm.wrap; menu = false },
                                    trailingIcon = { Checkbox(vm.wrap, null) })
                                DropdownMenuItem({ Text(tr("Plugins…", "Pluginy…")) }, { menu = false; showPlugins = true })
                                DropdownMenuItem({ Text(tr("Settings", "Nastavení")) }, { menu = false; vm.showSettings = true })
                            }
                        }
                    }
                    if (find) Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text(tr("Find…", "Hledat…")) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { findNext(doc, query) }))
                        IconButton({ findNext(doc, query) }) { Icon(Icons.Default.Search, tr("Next", "Další")) }
                    }
                }
            }
        },
        bottomBar = {
            val t = doc.tf.text; val s = doc.tf.selection.start.coerceIn(0, t.length)
            val line = t.substring(0, s).count { it == '\n' } + 1
            val col = s - (t.lastIndexOf('\n', s - 1) + 1) + 1
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.navigationBarsPadding()) {
                    if (doc.isMd && !doc.preview) FormatBar(doc)
                    if (vm.statusBar || doc.isMd) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.statusBar) Text(tr("Ln $line, Col $col · ${t.length} chars", "Ř $line, S $col · ${t.length} znaků"), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.weight(1f))
                        if (doc.isMd) {
                            FilterChip(!doc.preview, { doc.preview = false }, { Text(tr("Edit", "Psát")) })
                            FilterChip(doc.preview, { doc.preview = true }, { Text(tr("Preview", "Náhled")) })
                        }
                    }
                }
            }
        }
    ) { pad ->
        if (doc.isMd && doc.preview) {
            MarkdownPreview(doc.tf.text, Modifier.padding(pad).fillMaxSize())
        } else key(doc.id) {
            val vs = rememberScrollState(); val hs = rememberScrollState()
            BasicTextField(
                value = doc.tf, onValueChange = { doc.tf = it },
                visualTransformation = if (doc.isMd && vm.highlight) hl else VisualTransformation.None,
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = vm.fontSize.sp, lineHeight = (vm.fontSize * 1.45f).sp, fontFamily = fontFor(vm.font)),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.padding(pad).fillMaxSize().verticalScroll(vs)
                    .then(if (vm.wrap) Modifier else Modifier.horizontalScroll(hs)).padding(16.dp)
            )
        }
    }

    if (showPlugins) PluginDialog(vm, doc) { showPlugins = false }

    confirm?.let { i ->
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(tr("Close without saving?", "Zavřít bez uložení?")) },
            text = { Text(tr("Changes in “${vm.docs[i].name}” will be lost.", "Změny v „${vm.docs[i].name}“ budou ztraceny.")) },
            confirmButton = { TextButton({ vm.close(i); confirm = null }) { Text(tr("Close", "Zavřít")) } },
            dismissButton = { TextButton({ confirm = null }) { Text(tr("Cancel", "Zrušit")) } })
    }
}

private val SHORTCUT_KEYS = setOf(
    KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_W,
    KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_P,
    KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD,
    KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_0
)

private val Color0 = androidx.compose.ui.graphics.Color.Transparent

private fun findNext(doc: Doc, q: String) {
    if (q.isEmpty()) return
    val t = doc.tf.text
    val i = t.indexOf(q, doc.tf.selection.end, ignoreCase = true).takeIf { it >= 0 } ?: t.indexOf(q, 0, ignoreCase = true)
    if (i >= 0) doc.tf = doc.tf.copy(selection = TextRange(i, i + q.length))
}
