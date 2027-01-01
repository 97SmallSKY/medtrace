package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedTextPrimary

sealed interface MarkdownBlock {
  data class Heading(val level: Int, val text: AnnotatedString) : MarkdownBlock
  data class Paragraph(val text: AnnotatedString) : MarkdownBlock
  data class ListItem(val marker: String, val text: AnnotatedString) : MarkdownBlock
  data class Quote(val text: AnnotatedString) : MarkdownBlock
  data object Divider : MarkdownBlock
  data class Table(val rows: List<List<AnnotatedString>>) : MarkdownBlock
}

private val inlineToken = Regex("""\*\*([^*]+)\*\*|`([^`]+)`|\*([^*]+)\*""")
private val heading = Regex("""^(#{1,3})\s+(.+)""")
private val listItem = Regex("""^([-•]|\d+\.)\s+(.+)""")
private val tableSeparator = Regex(""":?-{3,}:?""")

private fun inlineText(line: String) = buildAnnotatedString {
  var start = 0
  for (match in inlineToken.findAll(line)) {
    append(line.substring(start, match.range.first))
    val style = when {
      match.groups[1] != null -> SpanStyle(fontWeight = FontWeight.Bold)
      match.groups[2] != null -> SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x14000000))
      else -> SpanStyle(fontStyle = FontStyle.Italic)
    }
    withStyle(style) { append(match.groupValues.drop(1).first { it.isNotEmpty() }) }
    start = match.range.last + 1
  }
  append(line.substring(start))
}

fun parseMarkdown(text: String): List<MarkdownBlock> = buildList {
  val lines = text.lines().map { it.trim() }
  var index = 0
  while (index < lines.size) {
    val line = lines[index++]
    val title = heading.matchEntire(line)
    val item = listItem.matchEntire(line)
    when {
      line.isEmpty() -> continue
      title != null -> add(MarkdownBlock.Heading(title.groupValues[1].length, inlineText(title.groupValues[2])))
      line == "---" -> add(MarkdownBlock.Divider)
      line.startsWith("> ") -> add(MarkdownBlock.Quote(inlineText(line.drop(2))))
      item != null -> {
        val marker = item.groupValues[1]
        add(MarkdownBlock.ListItem(if (marker == "-") "•" else marker, inlineText(item.groupValues[2])))
      }
      line.startsWith('|') && line.endsWith('|') && line.length > 1 -> {
        val rows = mutableListOf<List<AnnotatedString>>()
        var row = line
        while (true) {
          val cells = row.drop(1).dropLast(1).split('|').map { it.trim() }
          if (!cells.all { tableSeparator.matches(it) }) rows.add(cells.map(::inlineText))
          val next = lines.getOrNull(index) ?: break
          if (next.length < 2 || !next.startsWith('|') || !next.endsWith('|')) break
          row = next
          index++
        }
        if (rows.isNotEmpty()) add(MarkdownBlock.Table(rows))
      }
      else -> add(MarkdownBlock.Paragraph(inlineText(line)))
    }
  }
}

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
  val typography = MaterialTheme.typography
  Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (block in remember(text) { parseMarkdown(text) }) {
      when (block) {
        is MarkdownBlock.Heading -> Text(
          block.text, color = MedTextPrimary, fontWeight = FontWeight.Bold,
          style = when (block.level) {
            1 -> typography.titleLarge
            2 -> typography.titleMedium
            else -> typography.titleSmall
          },
        )
        is MarkdownBlock.Paragraph -> Text(block.text, color = MedTextPrimary, style = typography.bodyMedium)
        is MarkdownBlock.ListItem -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(block.marker, color = MedBlue, style = typography.bodyMedium)
          Text(block.text, color = MedTextPrimary, style = typography.bodyMedium)
        }
        is MarkdownBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min).background(MedBlueSoft)) {
          Spacer(Modifier.width(3.dp).fillMaxHeight().background(MedBlue))
          Text(block.text, Modifier.padding(8.dp), color = MedTextPrimary, style = typography.bodyMedium)
        }
        MarkdownBlock.Divider -> HorizontalDivider(color = MedDivider)
        is MarkdownBlock.Table -> Column {
          val columns = block.rows.maxOf { it.size }
          block.rows.forEachIndexed { i, row ->
            Row(Modifier.fillMaxWidth().background(if (i == 0) MedBlueSoft else Color.Transparent)) {
              repeat(columns) { col ->
                Text(row.getOrNull(col) ?: AnnotatedString(""), Modifier.weight(1f).padding(5.dp),
                  style = typography.bodySmall, color = MedTextPrimary,
                  fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
              }
            }
            HorizontalDivider(color = MedDivider)
          }
        }
      }
    }
  }
}
