package app.lattice.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import app.lattice.data.Attachment
import app.lattice.data.GeneratedFiles

fun copyText(context: Context,text: String) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Lattice",text)) }
data class MarkdownBlock(val type: String,val text: String,val language: String = "",val sourceStart: Int = 0)
fun markdownBlocks(text: String,sourceOffset: Int = 0): List<MarkdownBlock> {
    val result = mutableListOf<MarkdownBlock>(); val lines = text.lines(); var i = 0
    var offset = sourceOffset
    val starts = lines.map { line -> offset.also { offset += line.length+1 } }
    while(i < lines.size) {
        val line = lines[i]; val start = starts[i]
        if(line.startsWith("```")) {
            val bodyStart = (start+line.length+1).coerceAtMost(sourceOffset+text.length)
            val lang = line.removePrefix("```").trim(); val code = mutableListOf<String>(); i++
            while(i < lines.size && !lines[i].startsWith("```")) { code += lines[i]; i++ }
            result += MarkdownBlock("code",code.joinToString("\n"),lang,bodyStart)
        } else if(line.contains('|') && i + 1 < lines.size && tableAlignments(line,lines[i+1]) != null) {
            val table = mutableListOf(line,lines[i+1]); i += 2
            while(i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) { table += lines[i]; i++ }
            result += MarkdownBlock("table",table.joinToString("\n"),sourceStart = start); continue
        } else if(line.startsWith('#')) {
            val heading = line.trimStart('#',' ')
            result += MarkdownBlock("heading",heading,sourceStart = start+line.length-heading.length)
        }
        else if(line.startsWith("> ")) result += MarkdownBlock("quote",line.removePrefix("> "),sourceStart = start+2)
        else if(line.trim() in listOf("---","***","___")) result += MarkdownBlock("rule","",sourceStart = start)
        else if(line.isNotBlank()) result += MarkdownBlock("text",line,sourceStart = start)
        else if(result.lastOrNull()?.type != "space") result += MarkdownBlock("space","",sourceStart = start)
        i++
    }
    return result
}
/** Keep completed paragraphs/fences; only parse the changing tail of an appended stream. */
class IncrementalMarkdown {
    private var source = ""
    private var committed = 0
    private val stable = mutableListOf<MarkdownBlock>()
    fun update(text: String): List<MarkdownBlock> {
        if(!text.startsWith(source)) { committed = 0; stable.clear() }
        source = text
        val tail = text.substring(committed)
        var fence = false; var cursor = 0; var boundary = 0
        for(line in tail.splitToSequence('\n')) {
            val next = cursor + line.length + 1
            if(next > tail.length) break
            if(line.startsWith("```")) fence = !fence
            if(!fence && line.isBlank()) boundary = next
            cursor = next
        }
        fun merge(target: MutableList<MarkdownBlock>,blocks: List<MarkdownBlock>) {
            blocks.forEach { if(it.type != "space" || target.lastOrNull()?.type != "space") target += it }
        }
        if(boundary > 0) { merge(stable,markdownBlocks(tail.substring(0,boundary),committed)); committed += boundary }
        return stable.toMutableList().also { if(committed < text.length) merge(it,markdownBlocks(text.substring(committed),committed)) }
    }
}
@Composable private fun inline(text: String,onFile: (Attachment) -> Unit): RenderedInline {
    val primary = MaterialTheme.colorScheme.primary
    return remember(text,primary,onFile) { renderMarkdownInline(text,primary,onFile) }
}
internal data class RenderedInline(val text: AnnotatedString,val sourceOffsets: List<Int>) {
    fun fadingCharacters(sourceStart: Int) = sourceOffsets.count { it >= sourceStart }
}
internal fun markdownInline(text: String,primary: Color,onFile: (Attachment) -> Unit): AnnotatedString = renderMarkdownInline(text,primary,onFile).text
internal fun renderMarkdownInline(text: String,primary: Color,onFile: (Attachment) -> Unit): RenderedInline {
    val positions = mutableListOf<Int>()
    val annotated = buildAnnotatedString {
    fun literal(value: String,start: Int) { append(value); value.indices.forEach { positions += start+it } }
    fun render(source: String,offset: Int = 0,depth: Int = 0) {
        if(depth >= 8) { literal(source,offset); return }
            val re = Regex("(\\*\\*(.+?)\\*\\*|`([^`]+)`|(?<!!)\\[([^]\\n]+)]\\((<[^>\\n]+>|[^\\s)]+)(?:[ \\t]+\"[^\"\\n]*\")?\\))")
            var last = 0
            re.findAll(source).forEach { m ->
                literal(source.substring(last,m.range.first),offset+last)
                val escaped = source.take(m.range.first).takeLastWhile { it == '\\' }.length%2 != 0
                when {
                    escaped -> literal(m.value,offset+m.range.first)
                    // Bold is a container, not literal text: links and code inside
                    // it must retain their semantics instead of leaking Markdown.
                    m.groupValues[2].isNotBlank() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { render(m.groupValues[2],offset+m.groups[2]!!.range.first,depth + 1) }
                    m.groupValues[3].isNotBlank() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace,background = primary.copy(alpha = .09f))) { literal(m.groupValues[3],offset+m.groups[3]!!.range.first) }
                    else -> {
                        val uri = m.groupValues[5].removeSurrounding("<",">")
                        val file = GeneratedFiles.fromLink(uri,m.groupValues[4])
                        val styles = TextLinkStyles(style = SpanStyle(color = primary,fontWeight = FontWeight.Medium))
                        when {
                            file != null -> withLink(LinkAnnotation.Clickable(uri,styles) { onFile(file) }) { literal(m.groupValues[4],offset+m.groups[4]!!.range.first) }
                            uri.startsWith("https://") || uri.startsWith("http://") -> withLink(LinkAnnotation.Url(uri,styles)) { literal(m.groupValues[4],offset+m.groups[4]!!.range.first) }
                            else -> literal(m.value,offset+m.range.first)
                        }
                    }
                }
                last = m.range.last + 1
            }
            literal(source.substring(last),offset+last)
    }
    render(text)
    }
    return RenderedInline(annotated,positions)
}
@Composable fun RichText(text: String,modifier: Modifier = Modifier,streaming: Boolean = false) {
    val reveal = rememberProgressiveText(text,streaming)
    val parser = remember { IncrementalMarkdown() }
    val blocks = remember(reveal.text) { parser.update(reveal.text) }
    var selected by remember { mutableStateOf<Attachment?>(null) }
    val onFile = remember { { file: Attachment -> selected = file } }
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            blocks.forEach { block ->
                val effect = reveal.reveal.offset(block.sourceStart)
                when(block.type) {
                    "code" -> StreamCodeBlock(block.text,block.language,streaming = streaming && block == blocks.lastOrNull(),reveal = effect,
                        copySource = { markdownBlocks(text).firstOrNull { it.type == "code" && it.sourceStart == block.sourceStart }?.text ?: block.text })
                    "heading" -> StreamMarkdown(block.text,onFile,reveal = effect,style = MaterialTheme.typography.titleMedium,modifier = Modifier.padding(top = 12.dp,bottom = 5.dp))
                    "space" -> Spacer(Modifier.height(8.dp))
                    "rule" -> HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    "quote" -> Row(Modifier.padding(vertical = 6.dp).height(IntrinsicSize.Min)) { Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary.copy(alpha = .35f))); StreamMarkdown(block.text,onFile,reveal = effect,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(start = 12.dp)) }
                    "table" -> MarkdownTable(block.text,onFile,reveal = effect)
                    else -> StreamMarkdown(block.text,onFile,reveal = effect,style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    selected?.let { file -> AlertDialog(onDismissRequest = { selected = null },title = { Text("Attachment") },text = { AttachmentFileRow(file) },confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }) }
}
@Composable private fun StreamMarkdown(text: String,onFile: (Attachment) -> Unit,modifier: Modifier = Modifier,reveal: TextReveal = TextReveal(),sourceOffsets: List<Int>? = null,
    style: TextStyle = LocalTextStyle.current,color: Color = Color.Unspecified,fontWeight: FontWeight? = null,textAlign: TextAlign? = null) {
    val rendered = inline(text,onFile)
    val offsets = if(sourceOffsets == null) rendered.sourceOffsets else rendered.sourceOffsets.map { sourceOffsets[it] }
    StreamText(rendered.text,modifier,reveal.map(offsets),style,color,fontWeight = fontWeight,textAlign = textAlign)
}
@Composable private fun StreamText(text: AnnotatedString,modifier: Modifier = Modifier,glyphs: List<GlyphReveal?> = emptyList(),
    style: TextStyle = LocalTextStyle.current,color: Color = Color.Unspecified,fontFamily: FontFamily? = null,fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,fontWeight: FontWeight? = null,textAlign: TextAlign? = null) {
    val layout = remember { StreamingTextLayout() }
    Text(text,modifier.streamingFade(layout,glyphs),style = style,color = color,fontFamily = fontFamily,
        fontSize = fontSize,lineHeight = lineHeight,fontWeight = fontWeight,textAlign = textAlign,onTextLayout = { layout.value = it })
}
@Composable fun CodeBlock(text: String,language: String = "",modifier: Modifier = Modifier,streaming: Boolean = false) {
    StreamCodeBlock(text,language,modifier,streaming)
}
@Composable private fun StreamCodeBlock(text: String,language: String = "",modifier: Modifier = Modifier,streaming: Boolean = false,reveal: TextReveal = TextReveal(),copySource: () -> String = { text }) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(text) { copied = false }
    val label = when(language.lowercase()) {
        "md","markdown" -> "Markdown"; "kt","kotlin" -> "Kotlin"; "js","javascript" -> "JavaScript"
        "ts","typescript" -> "TypeScript"; "py","python" -> "Python"; "json" -> "JSON"; "html" -> "HTML"
        "css" -> "CSS"; "sh","bash","shell" -> "Shell"; "" -> "Code"; else -> language
    }
    Surface(modifier.fillMaxWidth().padding(vertical = 8.dp),shape = RoundedCornerShape(24.dp),color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(.7.dp,MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp,end = 7.dp,top = 3.dp),horizontalArrangement = Arrangement.SpaceBetween,verticalAlignment = Alignment.CenterVertically) {
                Text(label,style = MaterialTheme.typography.labelLarge,color = MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = { copyText(context,copySource()); copied = true }) { Icon(Icons.Outlined.ContentCopy,if(copied) "Code copied" else "Copy code",Modifier.size(20.dp)) }
            }
            StreamText(if(streaming) AnnotatedString(text) else syntax(text,language),glyphs = reveal.map(text.indices.toList()),fontFamily = FontFamily.Monospace,fontSize = 13.sp,lineHeight = 21.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp,end = 16.dp,top = 8.dp,bottom = 22.dp))
        }
    }
}
@Composable private fun syntax(text: String,language: String): AnnotatedString {
    val accent = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.red < .5f
    val stringColor = if(dark) Color(0xFFE6BF86) else Color(0xFF865D18)
    val commentColor = if(dark) Color(0xFFA3A3A3) else Color(0xFF666666)
    val markdownColor = if(dark) Color(0xFFE49DE5) else Color(0xFF962D98)
    return remember(text,language,accent,dark) { buildAnnotatedString {
        append(text)
        Regex("\\b(fun|val|var|class|if|else|return|import|package|const|let|function|def|from|true|false|null|suspend|data|async|await)\\b").findAll(text).forEach { addStyle(SpanStyle(color = accent,fontWeight = FontWeight.SemiBold),it.range.first,it.range.last+1) }
        Regex("\"[^\"\\n]*\"|'[^'\\n]*'").findAll(text).forEach { addStyle(SpanStyle(color = stringColor),it.range.first,it.range.last+1) }
        Regex("(?m)^\\s*//.*$|/\\*[\\s\\S]*?\\*/").findAll(text).forEach { addStyle(SpanStyle(color = commentColor),it.range.first,it.range.last+1) }
        if(language.lowercase() in listOf("md","markdown")) Regex("(?m)^#{1,6} .*$|^```.*$").findAll(text).forEach { addStyle(SpanStyle(color = markdownColor),it.range.first,it.range.last+1) }
        text.lines().fold(0) { offset,line -> if(line.startsWith('+')) addStyle(SpanStyle(color = Color(0xFF65A477)),offset,offset+line.length) else if(line.startsWith('-')) addStyle(SpanStyle(color = Color(0xFFCC7870)),offset,offset+line.length); offset+line.length+1 }
    } }
}
@Composable internal fun MarkdownTable(text: String,onFile: (Attachment) -> Unit = {},reveal: TextReveal = TextReveal()) {
    val table = remember(text) { parseTable(text) } ?: return
    Column(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()).border(1.dp,MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(8.dp))) {
        table.rows.forEachIndexed { index,row ->
            Row(Modifier.height(IntrinsicSize.Min).background(if(index == 0) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)) {
                row.forEachIndexed { column,cell ->
                    StreamMarkdown(cell,onFile,reveal = reveal,sourceOffsets = table.cells[index][column].sourceOffsets,modifier = Modifier.width(160.dp).padding(12.dp),fontWeight = if(index == 0) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = when(table.alignments[column]) { TableAlignment.Left -> TextAlign.Left; TableAlignment.Center -> TextAlign.Center; TableAlignment.Right -> TextAlign.Right },style = MaterialTheme.typography.bodyMedium)
                }
            }
            if(index < table.rows.lastIndex) HorizontalDivider()
        }
    }
}
