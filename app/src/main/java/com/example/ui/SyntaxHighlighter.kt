package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.decompiler.FileCategory

data class SyntaxPalette(
  val keyword: Color,
  val type: Color,
  val string: Color,
  val comment: Color,
  val number: Color,
  val tag: Color,
  val attr: Color,
  val directive: Color,
  val baseText: Color,
)

object SyntaxHighlighter {
  private val javaKeywords =
    setOf(
      "package", "import", "public", "private", "protected", "static", "final", "class",
      "interface", "enum", "extends", "implements", "void", "return", "new", "if", "else",
      "try", "catch", "finally", "throw", "throws", "for", "while", "do", "switch", "case",
      "break", "continue", "instanceof", "this", "super", "var", "true", "false", "null",
      "boolean", "byte", "short", "char", "int", "long", "float", "double", "abstract",
      "synchronized", "native", "volatile", "transient", "goto",
    )

  fun highlight(code: String, category: FileCategory, palette: SyntaxPalette): AnnotatedString {
    // Bound highlighting to first 45,000 chars for instant 60fps rendering on large classes
    val safeCode = if (code.length > 45_000) code.substring(0, 45_000) else code
    return when (category) {
      FileCategory.XML -> highlightXml(safeCode, palette)
      FileCategory.SMALI -> highlightSmali(safeCode, palette)
      else -> highlightJava(safeCode, palette)
    }
  }

  private fun highlightJava(code: String, p: SyntaxPalette): AnnotatedString {
    return buildAnnotatedString {
      append(code)
      // Strings
      Regex(""""([^"\\]|\\.)*"""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.string), m.range.first, m.range.last + 1)
      }
      // Numbers & hex
      Regex("""\b(0x[0-9a-fA-F]+|\d+L?)\b""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.number), m.range.first, m.range.last + 1)
      }
      // Keywords
      Regex("""\b[a-z]+\b""").findAll(code).forEach { m ->
        if (m.value in javaKeywords) {
          addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
        }
      }
      // PascalCase Types
      Regex("""\b[A-Z][A-Za-z0-9_]*\b""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.type), m.range.first, m.range.last + 1)
      }
      // Comments (applied last so they override keywords inside comments)
      Regex("""//[^\n]*|/\*[\s\S]*?\*/""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.comment), m.range.first, m.range.last + 1)
      }
    }
  }

  private fun highlightSmali(code: String, p: SyntaxPalette): AnnotatedString {
    return buildAnnotatedString {
      append(code)
      // Directives (.class, .super, .method, .locals, etc.)
      Regex("""\.[a-z-]+""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.directive, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
      }
      // Types L...;
      Regex("""L[A-Za-z0-9_/$]+;""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.type), m.range.first, m.range.last + 1)
      }
      // Registers v0, p0
      Regex("""\b[vp]\d+\b""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.keyword), m.range.first, m.range.last + 1)
      }
      // Labels :L...
      Regex(""":\w+""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.attr), m.range.first, m.range.last + 1)
      }
      // Strings
      Regex(""""([^"\\]|\\.)*"""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.string), m.range.first, m.range.last + 1)
      }
      // Comments
      Regex("""#[^\n]*""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.comment), m.range.first, m.range.last + 1)
      }
    }
  }

  private fun highlightXml(code: String, p: SyntaxPalette): AnnotatedString {
    return buildAnnotatedString {
      append(code)
      // Tags
      Regex("""</?[A-Za-z0-9_.:-]+|/?>""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.tag, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
      }
      // Attribute names
      Regex("""\b[A-Za-z0-9_]+:[A-Za-z0-9_]+|\b(package|name|type|id)(?==)""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.attr), m.range.first, m.range.last + 1)
      }
      // Attribute values
      Regex(""""[^"]*"""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.string), m.range.first, m.range.last + 1)
      }
      // Comments
      Regex("""<!--[\s\S]*?-->""").findAll(code).forEach { m ->
        addStyle(SpanStyle(color = p.comment), m.range.first, m.range.last + 1)
      }
    }
  }
}
