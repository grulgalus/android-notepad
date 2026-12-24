package cz.notepad

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import java.io.ByteArrayInputStream
import java.io.File

private class Plugin(val file: File, val name: String)

private const val HOST = "https://app.local/"
private val TYPES = listOf("js", "py", "wasm")

private fun pluginDir(ctx: Context) = File(ctx.filesDir, "plugins").apply { mkdirs() }

private fun listPlugins(ctx: Context): List<Plugin> =
    pluginDir(ctx).listFiles().orEmpty().filter { it.extension in TYPES }.sortedBy { it.name }.map { f ->
        val first = if (f.extension == "wasm") "" else f.useLines { it.firstOrNull() } ?: ""
        val tag = first.removePrefix("//").removePrefix("#").trim()
        Plugin(f, if (tag.startsWith("@name ")) tag.removePrefix("@name ").trim() else f.name)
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
    val name = (ctx.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
    } ?: "plugin.js").substringAfterLast('/')
    require(name.substringAfterLast('.') in TYPES)
    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    require(bytes.size <= 4_000_000)
    File(pluginDir(ctx), name).writeBytes(bytes)
}.isSuccess

private val HARNESS = """
(async function (q) {
  const done = o => Host.done(JSON.stringify(o));
  try {
    if (q.type === 'js') {
      const m = new Function(q.code + '\n;return {a: typeof actions !== "undefined" ? actions : null, r: typeof run === "function" ? run : null};')();
      const a = m.a || { Run: m.r };
      if (q.mode === 'list') return done({ actions: Object.keys(a) });
      const r = await a[q.action](q.text);
      done(typeof r === 'object' && r !== null ? r : { text: String(r) });
    } else if (q.type === 'py') {
      const py = await loadPyodide({ indexURL: 'https://app.local/pyodide/' });
      py.globals.set('REQ', JSON.stringify(q));
      Host.done(py.runPython(q.harness));
    } else {
      const bytes = Uint8Array.from(atob(q.wasm), c => c.charCodeAt(0));
      const x = (await WebAssembly.instantiate(bytes, {})).instance.exports;
      const read = v => new TextDecoder().decode(new Uint8Array(x.memory.buffer, Number(v >> 32n), Number(v & 0xffffffffn)));
      const names = x.actions ? read(x.actions()).split('\n').filter(Boolean) : ['Run'];
      if (q.mode === 'list') return done({ actions: names });
      const input = new TextEncoder().encode(q.text);
      const p = x.alloc(input.length);
      new Uint8Array(x.memory.buffer, p, input.length).set(input);
      done({ text: read(x.run(names.indexOf(q.action), p, input.length)) });
    }
  } catch (e) { done({ error: String(e) }); }
})
""".trimIndent()

private val PY_HARNESS = """
import json
q = json.loads(REQ)
ns = {}
exec(q["code"], ns)
acts = ns.get("actions") or {"Run": ns["run"]}
if q["mode"] == "list":
    out = {"actions": list(acts)}
else:
    r = acts[q["action"]](q["text"])
    out = r if isinstance(r, dict) else {"text": str(r)}
json.dumps(out)
""".trimIndent()

private class Host(val callback: (String) -> Unit) {
    @JavascriptInterface
    fun done(result: String) = callback(result)
}

// Každé spuštění má vlastní WebView. Síť není povolená; načítají se jen soubory Pyodide z APK.
@SuppressLint("SetJavaScriptEnabled")
private fun execute(ctx: Context, file: File, mode: String, action: String, text: String, onResult: (JSONObject) -> Unit) {
    val type = file.extension
    if (type == "py" && ctx.assets.list("pyodide")?.contains("pyodide.js") != true) {
        onResult(JSONObject().put("error", tr("Python runtime is not in this build", "V tomto sestavení chybí Python")))
        return
    }
    val request = JSONObject().put("type", type).put("mode", mode).put("action", action).put("text", text)
    if (type == "wasm") request.put("wasm", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
    else request.put("code", file.readText())
    if (type == "py") request.put("harness", PY_HARNESS)

    val web = WebView(ctx)
    val main = Handler(Looper.getMainLooper())
    var finished = false
    fun finish(result: JSONObject) {
        if (finished) return
        finished = true
        web.destroy()
        onResult(result)
    }
    web.settings.javaScriptEnabled = true
    web.settings.allowFileAccess = false
    web.settings.allowContentAccess = false
    web.addJavascriptInterface(Host { res ->
        main.post { finish(runCatching { JSONObject(res) }.getOrElse { JSONObject().put("error", "bad result") }) }
    }, "Host")
    var started = false
    web.webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse {
            val url = req.url.toString()
            if (url.startsWith(HOST + "pyodide/")) {
                val mime = when (url.substringAfterLast('.')) {
                    "js" -> "text/javascript"; "wasm" -> "application/wasm"; "json" -> "application/json"
                    else -> "application/octet-stream"
                }
                val stream = runCatching { ctx.assets.open(url.removePrefix(HOST)) }.getOrNull()
                if (stream != null) return WebResourceResponse(mime, null, 200, "OK", mapOf("Access-Control-Allow-Origin" to "*"), stream)
            }
            return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (started || finished) return
            started = true
            view.evaluateJavascript("$HARNESS($request)", null)
        }
    }
    val script = if (type == "py") "<script src=\"${HOST}pyodide/pyodide.js\"></script>" else ""
    web.loadDataWithBaseURL(HOST, "<html><head>$script</head><body></body></html>", "text/html", "utf-8", null)
    main.postDelayed({ finish(JSONObject().put("error", tr("Timed out", "Vypršel čas"))) }, 30_000)
}

private fun apply(ctx: Context, vm: NotesVm, doc: Doc, before: TextFieldValue, result: JSONObject) {
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()
    if (result.has("error")) { toast(tr("Plugin failed: ", "Plugin selhal: ") + result.optString("error")); return }
    result.optJSONObject("theme")?.let { t ->
        runCatching {
            fun color(k: String) = android.graphics.Color.parseColor(t.getString(k))
            vm.updateCustom(CustomTheme(color("bg"), color("text"), color("accent"), color("bar")))
            vm.theme = 3
        }.onFailure { toast(tr("Invalid theme", "Neplatný motiv")) }
    }
    if (result.has("text") && doc.tf.text == before.text) {
        val out = result.getString("text")
        val from = before.selection.min
        val to = before.selection.max
        doc.tf = if (from != to) TextFieldValue(before.text.replaceRange(from, to, out), TextRange(from, from + out.length))
        else TextFieldValue(out, TextRange(from.coerceAtMost(out.length)))
    }
}

private fun inputOf(v: TextFieldValue) =
    if (v.selection.min != v.selection.max) v.text.substring(v.selection.min, v.selection.max) else v.text

@Composable
fun PluginDialog(vm: NotesVm, doc: Doc, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var plugins by remember { mutableStateOf(listPlugins(ctx)) }
    var open by remember { mutableStateOf<Plugin?>(null) }
    var actions by remember { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { u ->
        if (u != null) {
            if (!importPlugin(ctx, u)) Toast.makeText(ctx, tr("Pick a .js, .py or .wasm file up to 4 MB", "Vyber .js, .py nebo .wasm do 4 MB"), Toast.LENGTH_SHORT).show()
            plugins = listPlugins(ctx)
        }
    }

    fun openMenu(p: Plugin) {
        open = p; actions = null; busy = true
        execute(ctx, p.file, "list", "", "") { res ->
            busy = false
            val a = res.optJSONArray("actions")
            if (a == null) apply(ctx, vm, doc, doc.tf, res)
            actions = if (a == null) emptyList() else List(a.length()) { a.getString(it) }
        }
    }

    fun runAction(p: Plugin, name: String) {
        busy = true
        val before = doc.tf
        execute(ctx, p.file, "run", name, inputOf(before)) { res ->
            busy = false
            apply(ctx, vm, doc, before, res)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(open?.name ?: tr("Plugins", "Pluginy")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val current = open
                if (busy) {
                    CircularProgressIndicator()
                } else if (current != null) {
                    actions.orEmpty().forEach { name ->
                        Text(name, Modifier.fillMaxWidth().clickable { runAction(current, name) }.padding(vertical = 12.dp))
                    }
                } else {
                    if (plugins.isEmpty()) Text(tr("No plugins yet.", "Zatím žádné pluginy."))
                    plugins.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable { openMenu(p) }, verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, Modifier.weight(1f).padding(vertical = 12.dp))
                            Text(p.file.extension, style = MaterialTheme.typography.labelSmall)
                            IconButton({ p.file.delete(); plugins = listPlugins(ctx) }) { Icon(Icons.Default.Delete, tr("Delete", "Smazat")) }
                        }
                    }
                    TextButton({
                        EXAMPLES.forEach { (n, c) -> File(pluginDir(ctx), n).writeText(c) }
                        plugins = listPlugins(ctx)
                    }) { Text(tr("Add examples", "Přidat ukázky")) }
                }
            }
        },
        confirmButton = {
            if (open == null) TextButton({ importer.launch(arrayOf("*/*")) }) { Text("Import") }
            else TextButton({ open = null; busy = false }) { Text(tr("Back", "Zpět")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Close", "Zavřít")) } })
}
