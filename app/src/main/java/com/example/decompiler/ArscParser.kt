package com.example.decompiler

import java.nio.charset.StandardCharsets

internal data class ArscParseResult(
  val packageName: String = "",
  val resourceMap: Map<Int, ResourceEntry> = emptyMap(),
  val stringsXml: String = "",
  val colorsXml: String = "",
  val publicXml: String = "",
)

internal object ArscParser {
  private const val RES_STRING_POOL_TYPE = 0x0001
  private const val RES_TABLE_TYPE = 0x0002
  private const val RES_TABLE_PACKAGE_TYPE = 0x0200
  private const val RES_TABLE_TYPE_TYPE = 0x0201
  private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202
  private const val RES_TABLE_LIBRARY_TYPE = 0x0203

  private const val FLAG_SPARSE = 0x01
  private const val FLAG_OFFSET16 = 0x02

  private const val TYPE_NULL = 0x00
  private const val TYPE_REFERENCE = 0x01
  private const val TYPE_ATTRIBUTE = 0x02
  private const val TYPE_STRING = 0x03
  private const val TYPE_FLOAT = 0x04
  private const val TYPE_DIMENSION = 0x05
  private const val TYPE_FRACTION = 0x06
  private const val TYPE_INT_DEC = 0x10
  private const val TYPE_INT_HEX = 0x11
  private const val TYPE_INT_BOOLEAN = 0x12
  private const val TYPE_FIRST_COLOR_INT = 0x1C
  private const val TYPE_LAST_COLOR_INT = 0x1F

  fun parse(bytes: ByteArray): ArscParseResult {
    if (bytes.size < 12) return ArscParseResult()
    val reader = BinaryReader(bytes)
    val tableType = reader.readUShort()
    val tableHeaderSize = reader.readUShort()
    val tableSize = reader.readInt()
    if (tableType != RES_TABLE_TYPE || tableSize <= 0) return ArscParseResult()

    val packageCount = reader.readInt()
    reader.seek(tableHeaderSize)

    var globalStrings: List<String> = emptyList()
    var mainPackageName = ""
    val resourceMap = LinkedHashMap<Int, ResourceEntry>()

    var parsedPackages = 0
    while (reader.hasRemaining(8)) {
      val chunkStart = reader.pos
      val chunkType = reader.readUShort()
      val headerSize = reader.readUShort()
      val chunkSize = reader.readInt()
      if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

      when (chunkType) {
        RES_STRING_POOL_TYPE -> {
          globalStrings = parseStringPool(bytes, chunkStart)
        }
        RES_TABLE_PACKAGE_TYPE -> {
          if (parsedPackages < packageCount.coerceAtLeast(1)) {
            val pkgResult = parsePackage(bytes, chunkStart, chunkSize, headerSize, globalStrings)
            if (mainPackageName.isEmpty() && pkgResult.first.isNotEmpty()) {
              mainPackageName = pkgResult.first
            }
            for (entry in pkgResult.second) {
              if (!resourceMap.containsKey(entry.id) || entry.value != null) {
                resourceMap[entry.id] = entry
              }
            }
            parsedPackages++
          }
        }
      }
      reader.seek(chunkStart + chunkSize)
    }

    val stringsXml = buildStringsXml(resourceMap.values)
    val colorsXml = buildColorsXml(resourceMap.values)
    val publicXml = buildPublicXml(resourceMap.values)

    return ArscParseResult(
      packageName = mainPackageName,
      resourceMap = resourceMap,
      stringsXml = stringsXml,
      colorsXml = colorsXml,
      publicXml = publicXml,
    )
  }

  private fun parsePackage(
    bytes: ByteArray,
    chunkStart: Int,
    chunkSize: Int,
    headerSize: Int,
    globalStrings: List<String>,
  ): Pair<String, List<ResourceEntry>> {
    val reader = BinaryReader(bytes, chunkStart + 8)
    val pkgId = reader.readInt()
    val nameBytes = reader.readBytes(256)
    val pkgName = decodeUtf16ZeroTerminated(nameBytes)
    val typeStringsOffset = reader.readInt()
    reader.readInt() // lastPublicType
    val keyStringsOffset = reader.readInt()
    reader.readInt() // lastPublicKey

    val typeStrings =
      if (typeStringsOffset > 0 && chunkStart + typeStringsOffset < chunkStart + chunkSize) {
        parseStringPool(bytes, chunkStart + typeStringsOffset)
      } else {
        emptyList()
      }

    val keyStrings =
      if (keyStringsOffset > 0 && chunkStart + keyStringsOffset < chunkStart + chunkSize) {
        parseStringPool(bytes, chunkStart + keyStringsOffset)
      } else {
        emptyList()
      }

    val entries = ArrayList<ResourceEntry>()
    val pkgEnd = (chunkStart + chunkSize).coerceAtMost(bytes.size)
    reader.seek(chunkStart + headerSize.coerceAtLeast(288))

    while (reader.pos + 8 <= pkgEnd) {
      val subStart = reader.pos
      val subType = reader.readUShort()
      val subHeaderSize = reader.readUShort()
      val subSize = reader.readInt()
      if (subSize < 8 || subStart + subSize > pkgEnd) break

      if (subType == RES_TABLE_TYPE_TYPE) {
        val typeId = reader.readUByte()
        val flags = reader.readUByte()
        reader.readUShort() // reserved
        val entryCount = reader.readInt()
        val entriesStart = reader.readInt()
        val typeName = typeStrings.getOrElse(typeId - 1) { "type_$typeId" }

        val isSparse = (flags and FLAG_SPARSE) != 0
        val isOffset16 = (flags and FLAG_OFFSET16) != 0

        val offsetsStart = subStart + subHeaderSize
        val dataBase = subStart + entriesStart
        val safeCount = entryCount.coerceIn(0, 200_000)

        for (i in 0 until safeCount) {
          val entryIdx: Int
          val relOffset: Int
          if (isSparse) {
            val pos = offsetsStart + i * 4
            if (pos + 4 > subStart + subSize) break
            entryIdx = reader.readUShortAt(pos)
            val off16 = reader.readUShortAt(pos + 2)
            relOffset = if (off16 == 0xFFFF) -1 else off16 * 4
          } else if (isOffset16) {
            val pos = offsetsStart + i * 2
            if (pos + 2 > subStart + subSize) break
            entryIdx = i
            val off16 = reader.readUShortAt(pos)
            relOffset = if (off16 == 0xFFFF) -1 else off16 * 4
          } else {
            val pos = offsetsStart + i * 4
            if (pos + 4 > subStart + subSize) break
            entryIdx = i
            relOffset = reader.readIntAt(pos)
          }

          if (relOffset == -1) continue
          val entryPos = dataBase + relOffset
          if (entryPos + 8 > subStart + subSize) continue

          val entryReader = BinaryReader(bytes, entryPos)
          val resEntrySize = entryReader.readUShort()
          val resEntryFlags = entryReader.readUShort()
          val keyIndex = entryReader.readInt()
          val entryName = keyStrings.getOrElse(keyIndex) { "res_${entryIdx}" }
          val resId = (pkgId shl 24) or (typeId shl 16) or (entryIdx and 0xFFFF)

          var resolvedVal: String? = null
          val isComplex = (resEntryFlags and 0x0001) != 0
          val isCompact = (resEntryFlags and 0x0008) != 0

          if (isCompact && resEntrySize >= 8) {
            val dataType = resEntryFlags shr 8
            val data = entryReader.readIntAt(entryPos + 4)
            val compactKeyIdx = resEntryFlags and 0xFFFF
            val compactName = keyStrings.getOrElse(compactKeyIdx) { entryName }
            val valueStr = formatResValue(dataType, data, globalStrings)
            entries.add(ResourceEntry(resId, pkgName, typeName, compactName, valueStr))
            continue
          }

          if (!isComplex && entryPos + 16 <= subStart + subSize) {
            entryReader.skip(2) // Res_value.size
            entryReader.skip(1) // res0
            val dataType = entryReader.readUByte()
            val data = entryReader.readInt()
            resolvedVal = formatResValue(dataType, data, globalStrings)
          }

          entries.add(ResourceEntry(resId, pkgName, typeName, entryName, resolvedVal))
        }
      } else if (subType == RES_TABLE_TYPE_SPEC_TYPE || subType == RES_TABLE_LIBRARY_TYPE) {
        // Skipped; offsets are handled by subSize
      }

      reader.seek(subStart + subSize)
    }

    return pkgName to entries
  }

  private fun formatResValue(dataType: Int, data: Int, globalStrings: List<String>): String? {
    return when (dataType) {
      TYPE_NULL -> null
      TYPE_STRING -> globalStrings.getOrNull(data)
      TYPE_INT_DEC -> data.toString()
      TYPE_INT_HEX -> String.format("0x%08x", data)
      TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
      TYPE_REFERENCE -> String.format("@0x%08x", data)
      TYPE_ATTRIBUTE -> String.format("?0x%08x", data)
      TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
      in TYPE_FIRST_COLOR_INT..TYPE_LAST_COLOR_INT -> String.format("#%08X", data)
      TYPE_DIMENSION -> decodeDimension(data)
      TYPE_FRACTION -> decodeFraction(data)
      else -> null
    }
  }

  private fun decodeDimension(data: Int): String {
    val units = arrayOf("px", "dp", "sp", "pt", "in", "mm")
    val value = complexToFloat(data)
    val unitIdx = data and 0x0F
    val unit = units.getOrElse(unitIdx) { "px" }
    return if (value == value.toLong().toFloat()) "${value.toLong()}$unit" else "$value$unit"
  }

  private fun decodeFraction(data: Int): String {
    val units = arrayOf("%", "%p")
    val value = complexToFloat(data) * 100f
    val unitIdx = data and 0x0F
    val unit = units.getOrElse(unitIdx) { "%" }
    return "$value$unit"
  }

  private fun complexToFloat(complex: Int): Float {
    val mantissa = (complex and 0xFFFFFF00.toInt()) shr 8
    val radix = (complex shr 4) and 0x03
    val multipliers = floatArrayOf(1f / 1f, 1f / (1 shl 7), 1f / (1 shl 15), 1f / (1 shl 23))
    return mantissa * multipliers[radix]
  }

  internal fun parseStringPool(bytes: ByteArray, chunkStart: Int): List<String> {
    if (chunkStart + 28 > bytes.size) return emptyList()
    val reader = BinaryReader(bytes, chunkStart)
    val type = reader.readUShort()
    val headerSize = reader.readUShort()
    val chunkSize = reader.readInt()
    if (type != RES_STRING_POOL_TYPE && type != 0x0001) return emptyList()

    val stringCount = reader.readInt().coerceIn(0, 500_000)
    reader.readInt() // styleCount
    val flags = reader.readInt()
    val stringsStart = reader.readInt()
    reader.readInt() // stylesStart

    val isUtf8 = (flags and (1 shl 8)) != 0
    val offsetsStart = chunkStart + headerSize
    val poolDataStart = chunkStart + stringsStart
    val chunkEnd = (chunkStart + chunkSize).coerceAtMost(bytes.size)

    val out = ArrayList<String>(stringCount)
    for (i in 0 until stringCount) {
      val offPos = offsetsStart + i * 4
      if (offPos + 4 > chunkEnd) break
      val strRelOffset = reader.readIntAt(offPos)
      val strPos = poolDataStart + strRelOffset
      if (strPos < 0 || strPos >= chunkEnd) {
        out.add("")
        continue
      }
      val str =
        if (isUtf8) readPoolUtf8(bytes, strPos, chunkEnd)
        else readPoolUtf16(bytes, strPos, chunkEnd)
      out.add(str)
    }
    return out
  }

  private fun readPoolUtf8(bytes: ByteArray, start: Int, limit: Int): String {
    var p = start
    if (p >= limit) return ""
    // Skip UTF-16 char length (1 or 2 bytes)
    val b0 = bytes[p++].toInt() and 0xFF
    if ((b0 and 0x80) != 0 && p < limit) p++
    if (p >= limit) return ""
    // Read UTF-8 byte length (1 or 2 bytes)
    val l0 = bytes[p++].toInt() and 0xFF
    val byteLen =
      if ((l0 and 0x80) != 0 && p < limit) {
        val l1 = bytes[p++].toInt() and 0xFF
        ((l0 and 0x7F) shl 8) or l1
      } else {
        l0
      }
    val safeLen = byteLen.coerceIn(0, (limit - p).coerceAtLeast(0))
    return String(bytes, p, safeLen, StandardCharsets.UTF_8)
  }

  private fun readPoolUtf16(bytes: ByteArray, start: Int, limit: Int): String {
    var p = start
    if (p + 2 > limit) return ""
    val u0 = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
    p += 2
    val charLen =
      if ((u0 and 0x8000) != 0 && p + 2 <= limit) {
        val u1 = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
        p += 2
        ((u0 and 0x7FFF) shl 16) or u1
      } else {
        u0
      }
    val byteLen = (charLen * 2).coerceIn(0, (limit - p).coerceAtLeast(0))
    return String(bytes, p, byteLen, StandardCharsets.UTF_16LE)
  }

  private fun decodeUtf16ZeroTerminated(bytes: ByteArray): String {
    val sb = StringBuilder()
    var i = 0
    while (i + 1 < bytes.size) {
      val ch = (bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8)
      if (ch == 0) break
      sb.append(ch.toChar())
      i += 2
    }
    return sb.toString()
  }

  private fun buildStringsXml(entries: Collection<ResourceEntry>): String {
    val strings = entries.filter { it.type == "string" && it.value != null }
    if (strings.isEmpty()) return ""
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
    for (entry in strings) {
      sb.append("    <string name=\"")
        .append(escapeXml(entry.name))
        .append("\">")
        .append(escapeXml(entry.value ?: ""))
        .append("</string>\n")
    }
    sb.append("</resources>\n")
    return sb.toString()
  }

  private fun buildColorsXml(entries: Collection<ResourceEntry>): String {
    val colors = entries.filter { it.type == "color" && it.value != null }
    if (colors.isEmpty()) return ""
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
    for (entry in colors) {
      sb.append("    <color name=\"")
        .append(escapeXml(entry.name))
        .append("\">")
        .append(escapeXml(entry.value ?: ""))
        .append("</color>\n")
    }
    sb.append("</resources>\n")
    return sb.toString()
  }

  private fun buildPublicXml(entries: Collection<ResourceEntry>): String {
    if (entries.isEmpty()) return ""
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
    for (entry in entries.sortedBy { it.id }) {
      sb.append("    <public type=\"")
        .append(escapeXml(entry.type))
        .append("\" name=\"")
        .append(escapeXml(entry.name))
        .append("\" id=\"")
        .append(String.format("0x%08x", entry.id))
        .append("\" />\n")
    }
    sb.append("</resources>\n")
    return sb.toString()
  }

  internal fun escapeXml(input: String): String {
    val sb = StringBuilder(input.length)
    for (c in input) {
      when (c) {
        '&' -> sb.append("&amp;")
        '<' -> sb.append("&lt;")
        '>' -> sb.append("&gt;")
        '"' -> sb.append("&quot;")
        '\'' -> sb.append("&apos;")
        else -> sb.append(c)
      }
    }
    return sb.toString()
  }
}
