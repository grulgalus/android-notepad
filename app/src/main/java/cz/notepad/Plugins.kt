package cz.notepad

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File

private class Plugin(val file: File, val name: String)

private fun pluginDir(ctx: Context) = File(ctx.filesDir, "plugins").apply { mkdirs() }

private fun listPlugins(ctx: Context): List<Plugin> =
    pluginDir(ctx).listFiles().orEmpty().filter { it.name.endsWith(".js") }.sortedBy { it.name }.map { f ->
        val first = f.useLines { it.firstOrNull() } ?: ""
        Plugin(f, if (first.startsWith("// @name ")) first.removePrefix("// @name ").trim() else f.name)
    }

private val EXAMPLES get() = mapOf(
    "uppercase.js" to """// @name ${tr("Uppercase", "Velká písmena")}
function run(text) { return text.toUpperCase(); }
""",
    "sort-lines.js" to """// @name ${tr("Sort lines", "Seřadit řádky")}
function run(text) { return text.split('\n').sort((a, b) => a.localeCompare(b)).join('\n'); }
""",
    "insert-date.js" to """// @name ${tr("Insert date at top", "Vložit datum na začátek")}
function run(text) { return new Date().toLocaleDateString() + '\n' + text; }
"""
)

private fun importPlugin(ctx: Context, uri: Uri): Boolean = runCatching {
    var name = ctx.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
    } ?: "plugin.js"
    name = name.substringAfterLast('/')
    require(name.endsWith(".js"))
    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    require(bytes.size < 200_000)
    File(pluginDir(ctx), name).writeBytes(bytes)
}.isSuccess

// Plugin běží v izolovaném WebView bez sítě a bez přístupu k souborům. Dostane jen text.
@SuppressLint("SetJavaScriptEnabled")
private fun runPlugin(ctx: Context, code: String, doc: Doc) {
    val before = doc.tf
    val from = before.selection.min
    val to = before.selection.max
    val hasSelection = from != to
    val input = if (hasSelection) before.text.substring(from, to) else before.text
    val js = "(function(){try{\n" + code + "\n;return JSON.stringify({r:String(run(" + JSONObject.quote(input) +
        "))});}catch(e){return JSON.stringify({e:String(e)});}})()"

    val web = WebView(ctx)
    web.settings.javaScriptEnabled = true
    web.settings.blockNetworkLoads = true
    web.settings.allowFileAccess = false
    web.settings.allowContentAccess = false
    var started = false
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            if (started) return
            started = true
            view.evaluateJavascript(js) { res ->
                val json = runCatching { JSONObject(JSONTokener(res).nextValue() as String) }.getOrNull()
                if (json != null && json.has("r") && doc.tf.text == before.text) {
                    val out = json.getString("r")
                    doc.tf = if (hasSelection)
                        TextFieldValue(before.text.replaceRange(from, to, out), TextRange(from, from + out.length))
                    else TextFieldValue(out, TextRange(from.coerceAtMost(out.length)))
                } else {
                    Toast.makeText(ctx, tr("Plugin failed: ", "Plugin selhal: ") + (json?.optString("e") ?: tr("error in code", "chyba v kódu")), Toast.LENGTH_LONG).show()
                }
                view.destroy()
            }
        }
    }
    web.loadData("<html></html>", "text/html", "utf-8")
}

@Composable
fun PluginDialog(doc: Doc, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var plugins by remember { mutableStateOf(listPlugins(ctx)) }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { u ->
        if (u != null) {
            if (!importPlugin(ctx, u)) Toast.makeText(ctx, tr("Pick a .js file under 200 kB", "Vyber soubor .js do 200 kB"), Toast.LENGTH_SHORT).show()
            plugins = listPlugins(ctx)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Plugins", "Pluginy")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (plugins.isEmpty()) Text(tr("None yet. Import your own .js or add the examples.", "Zatím žádné. Přidej vlastní .js nebo ukázky."))
                plugins.forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable { runPlugin(ctx, p.file.readText(), doc); onDismiss() },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, Modifier.weight(1f).padding(vertical = 12.dp))
                        IconButton({ p.file.delete(); plugins = listPlugins(ctx) }) { Icon(Icons.Default.Delete, tr("Delete", "Smazat")) }
                    }
                }
                TextButton({
                    EXAMPLES.forEach { (n, c) -> File(pluginDir(ctx), n).writeText(c) }
                    plugins = listPlugins(ctx)
                }) { Text(tr("Add examples", "Přidat ukázky")) }
            }
        },
        confirmButton = { TextButton({ importer.launch(arrayOf("*/*")) }) { Text("Import .js") } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Close", "Zavřít")) } })
}
