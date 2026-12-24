package cz.notepad

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Parser ----------
sealed interface Block
class Heading(val level: Int, val text: String) : Block
class Para(val text: String) : Block
class Bullet(val text: String, val depth: Int, val checked: Boolean?) : Block
class Numbered(val n: String, val text: String, val depth: Int) : Block
class Quote(val text: String) : Block
class Code(val text: String) : Block
object Rule : Block

private val HEADING = Regex("^#{1,6} .*")
private val RULE = Regex("^([-*_])\\1{2,}$")
private val BULLET = Regex("^[-*+] .*")
private val NUMBER = Regex("^\\d+[.)] .*")
private val LINK = Regex("""\[([^\]]+)]\(([^)\s]+)\)""")

fun parseMd(src: String): List<Block> {
    val out = mutableListOf<Block>()
    val lines = src.lines()
    val para = StringBuilder()
    fun flush() { if (para.isNotEmpty()) { out += Para(para.toString().trim()); para.clear() } }
    var i = 0
    while (i < lines.size) {
        val line = lines[i].trimEnd()
        val t = line.trimStart()
        val depth = (line.length - t.length) / 2
        when {
            t.startsWith("```") -> {
                flush()
                val buf = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) { buf.appendLine(lines[i]); i++ }
                out += Code(buf.toString().trimEnd())
            }
            t.isBlank() -> flush()
            HEADING.matches(t) -> { flush(); val n = t.takeWhile { it == '#' }.length; out += Heading(n, t.drop(n).trim()) }
            RULE.matches(t.replace(" ", "")) -> { flush(); out += Rule }
            t.startsWith(">") -> { flush(); out += Quote(t.removePrefix(">").trim()) }
            BULLET.matches(t) -> {
                flush()
                var s = t.drop(2); var c: Boolean? = null
                if (s.startsWith("[ ] ")) { c = false; s = s.drop(4) }
                else if (s.startsWith("[x] ", ignoreCase = true)) { c = true; s = s.drop(4) }
                out += Bullet(s, depth, c)
            }
            NUMBER.matches(t) -> { flush(); out += Numbered(t.takeWhile { it.isDigit() }, t.substringAfter(' '), depth) }
            else -> { if (para.isNotEmpty()) para.append(' '); para.append(t) }
        }
        i++
    }
    flush()
    return out
}

class MdStyle(val link: Color, val codeBg: Color)

fun inlineMd(s: String, st: MdStyle): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        var handled = false
        fun pair(marker: String, style: SpanStyle, recurse: Boolean = true) {
            if (handled || !s.startsWith(marker, i)) return
            val e = s.indexOf(marker, i + marker.length)
            if (e <= i + marker.length) return
            val inner = s.substring(i + marker.length, e)
            withStyle(style) { if (recurse) append(inlineMd(inner, st)) else append(inner) }
            i = e + marker.length
            handled = true
        }
        pair("**", SpanStyle(fontWeight = FontWeight.Bold))
        pair("~~", SpanStyle(textDecoration = TextDecoration.LineThrough))
        pair("`", SpanStyle(fontFamily = FontFamily.Monospace, background = st.codeBg), false)
        pair("*", SpanStyle(fontStyle = FontStyle.Italic))
        if (!handled && s[i] == '[') {
            val m = LINK.matchAt(s, i)
            if (m != null) {
                val link = LinkAnnotation.Url(m.groupValues[2],
                    TextLinkStyles(SpanStyle(color = st.link, textDecoration = TextDecoration.Underline)))
                withLink(link) { append(m.groupValues[1]) }
                i += m.value.length
                handled = true
            }
        }
        if (!handled) { append(s[i]); i++ }
    }
}

// ---------- Náhled ----------
@Composable
fun MarkdownPreview(src: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val ty = MaterialTheme.typography
    val st = MdStyle(cs.primary, cs.surfaceContainerHighest)
    val blocks = remember(src) { parseMd(src) }
    SelectionContainer {
        Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (blocks.isEmpty()) Text(tr("Empty document", "Prázdný dokument"), color = cs.onSurfaceVariant)
            blocks.forEach { b ->
                when (b) {
                    is Heading -> Text(inlineMd(b.text, st), style = when (b.level) {
                        1 -> ty.headlineMedium; 2 -> ty.headlineSmall; 3 -> ty.titleLarge; 4 -> ty.titleMedium; else -> ty.titleSmall
                    }.copy(fontWeight = FontWeight.Bold))
                    is Para -> Text(inlineMd(b.text, st), style = ty.bodyLarge)
                    is Bullet -> Row(Modifier.padding(start = (b.depth * 16).dp)) {
                        Text(when (b.checked) { null -> "•"; true -> "☑"; false -> "☐" }, Modifier.width(24.dp), style = ty.bodyLarge)
                        Text(inlineMd(b.text, st), style = ty.bodyLarge)
                    }
                    is Numbered -> Row(Modifier.padding(start = (b.depth * 16).dp)) {
                        Text("${b.n}.", Modifier.widthIn(min = 24.dp).padding(end = 6.dp), style = ty.bodyLarge)
                        Text(inlineMd(b.text, st), style = ty.bodyLarge)
                    }
                    is Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(cs.primary))
                        Text(inlineMd(b.text, st), Modifier.padding(start = 12.dp), style = ty.bodyLarge.copy(fontStyle = FontStyle.Italic), color = cs.onSurfaceVariant)
                    }
                    is Code -> CodeBlock(b.text)
                    Rule -> HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
            fontFamily = FontFamily.Monospace, fontSize = 14.sp)
    }
}

// ---------- Zvýraznění v editoru ----------
private val BOLD = Regex("""\*\*[^*\n]+\*\*""")
private val CODE = Regex("""`[^`\n]+`""")
private val LIST_MARK = Regex("^([-*+]|\\d+[.)]) ")

class MdHighlight(private val cs: ColorScheme) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val b = AnnotatedString.Builder(s)
        var pos = 0
        var fence = false
        for (line in s.split('\n')) {
            val end = pos + line.length
            val t = line.trimStart()
            val indent = line.length - t.length
            if (t.startsWith("```")) {
                fence = !fence
                b.addStyle(SpanStyle(color = cs.tertiary), pos, end)
            } else if (fence) {
                b.addStyle(SpanStyle(background = cs.surfaceContainerHighest), pos, end)
            } else {
                when {
                    t.startsWith("#") -> b.addStyle(SpanStyle(color = cs.primary, fontWeight = FontWeight.Bold), pos, end)
                    t.startsWith(">") -> b.addStyle(SpanStyle(color = cs.onSurfaceVariant, fontStyle = FontStyle.Italic), pos, end)
                    LIST_MARK.containsMatchIn(t) -> b.addStyle(SpanStyle(color = cs.primary, fontWeight = FontWeight.Bold), pos + indent, pos + indent + t.indexOf(' '))
                }
                for (m in BOLD.findAll(line)) b.addStyle(SpanStyle(fontWeight = FontWeight.Bold), pos + m.range.first, pos + m.range.last + 1)
                for (m in CODE.findAll(line)) b.addStyle(SpanStyle(background = cs.surfaceContainerHighest), pos + m.range.first, pos + m.range.last + 1)
            }
            pos = end + 1
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

// ---------- Formátovací lišta ----------
@Composable
fun FormatBar(doc: Doc) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
        Fmt("H") { doc.heading() }
        Fmt("B") { doc.wrap("**") }
        Fmt("I") { doc.wrap("*") }
        Fmt("S") { doc.wrap("~~") }
        Fmt("`") { doc.wrap("`") }
        Fmt("•") { doc.lineEdit(0, "- ") }
        Fmt("1.") { doc.lineEdit(0, "1. ") }
        Fmt("☐") { doc.lineEdit(0, "- [ ] ") }
        Fmt(">") { doc.lineEdit(0, "> ") }
        Fmt(tr("Link", "Odkaz")) { doc.wrap("[", "](https://)") }
        Fmt("```") { doc.wrap("```\n", "\n```") }
    }
}

@Composable
private fun Fmt(label: String, onClick: () -> Unit) {
    TextButton(onClick, contentPadding = PaddingValues(horizontal = 12.dp)) {
        Text(label, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

internal fun Doc.wrap(pre: String, post: String = pre) {
    val t = tf.text; val s = tf.selection.min; val e = tf.selection.max
    tf = TextFieldValue(t.substring(0, s) + pre + t.substring(s, e) + post + t.substring(e),
        androidx.compose.ui.text.TextRange(s + pre.length, e + pre.length))
}

private fun Doc.lineEdit(remove: Int, insert: String) {
    val t = tf.text; val s = tf.selection.min
    val ls = t.lastIndexOf('\n', s - 1) + 1
    val d = insert.length - remove
    tf = TextFieldValue(t.substring(0, ls) + insert + t.substring(ls + remove),
        androidx.compose.ui.text.TextRange((tf.selection.start + d).coerceAtLeast(ls), (tf.selection.end + d).coerceAtLeast(ls)))
}

private fun Doc.heading() {
    val t = tf.text; val s = tf.selection.min
    val ls = t.lastIndexOf('\n', s - 1) + 1
    val n = t.drop(ls).takeWhile { it == '#' }.length
    when {
        n == 0 -> lineEdit(0, "# ")
        n < 3 -> lineEdit(0, "#")
        else -> lineEdit(n + if (t.getOrNull(ls + n) == ' ') 1 else 0, "")
    }
}
