package com.example.decompiler

import java.nio.charset.StandardCharsets

internal object AxmlDecoder {
  private const val CHUNK_AXML_FILE = 0x00080003
  private const val CHUNK_STRING_POOL = 0x001C0001
  private const val CHUNK_RESOURCE_MAP = 0x00080180
  private const val CHUNK_XML_START_NAMESPACE = 0x00100100
  private const val CHUNK_XML_END_NAMESPACE = 0x00100101
  private const val CHUNK_XML_START_TAG = 0x00100102
  private const val CHUNK_XML_END_TAG = 0x00100103
  private const val CHUNK_XML_TEXT = 0x00100104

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

  fun isBinaryXml(bytes: ByteArray): Boolean {
    if (bytes.size < 8) return false
    val magic =
      (bytes[0].toInt() and 0xFF) or
        ((bytes[1].toInt() and 0xFF) shl 8) or
        ((bytes[2].toInt() and 0xFF) shl 16) or
        ((bytes[3].toInt() and 0xFF) shl 24)
    return magic == CHUNK_AXML_FILE
  }

  fun decode(bytes: ByteArray, resourceMap: Map<Int, ResourceEntry> = emptyMap()): String {
    if (!isBinaryXml(bytes)) {
      return String(bytes, StandardCharsets.UTF_8)
    }

    val reader = BinaryReader(bytes)
    reader.readInt() // magic CHUNK_AXML_FILE
    val fileSize = reader.readInt().coerceAtMost(bytes.size)

    var strings: List<String> = emptyList()
    var resourceIds: IntArray = IntArray(0)
    val namespaces = LinkedHashMap<String, String>() // uri -> prefix
    val pendingNamespaces = ArrayList<Pair<String, String>>()
    val xml = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
    var indent = 0
    var openTagPendingClose = false

    while (reader.pos + 8 <= fileSize) {
      val chunkStart = reader.pos
      val chunkType = reader.readInt()
      val chunkSize = reader.readInt()
      if (chunkSize < 8 || chunkStart + chunkSize > fileSize) break

      when (chunkType) {
        CHUNK_STRING_POOL -> {
          strings = parseAxmlStringPool(bytes, chunkStart)
        }
        CHUNK_RESOURCE_MAP -> {
          val count = (chunkSize - 8) / 4
          resourceIds = IntArray(count) { reader.readInt() }
        }
        CHUNK_XML_START_NAMESPACE -> {
          reader.readInt() // lineNumber
          reader.readInt() // comment
          val prefixIdx = reader.readInt()
          val uriIdx = reader.readInt()
          val prefix = strings.getOrElse(prefixIdx) { "ns" }
          val uri = strings.getOrElse(uriIdx) { "" }
          if (uri.isNotEmpty()) {
            namespaces[uri] = prefix
            pendingNamespaces.add(prefix to uri)
          }
        }
        CHUNK_XML_END_NAMESPACE -> {
          reader.readInt() // lineNumber
          reader.readInt() // comment
          reader.readInt() // prefix
          val uriIdx = reader.readInt()
          val uri = strings.getOrElse(uriIdx) { "" }
          namespaces.remove(uri)
        }
        CHUNK_XML_START_TAG -> {
          if (openTagPendingClose) {
            xml.append(">\n")
          }
          reader.readInt() // lineNumber
          reader.readInt() // comment
          val nsIdx = reader.readInt()
          val nameIdx = reader.readInt()
          val attrStart = reader.readUShort()
          val attrSize = reader.readUShort()
          val attrCount = reader.readUShort()
          reader.readUShort() // idIndex
          reader.readUShort() // classIndex
          reader.readUShort() // styleIndex

          val tagName = qualifyName(nsIdx, nameIdx, strings, namespaces)
          appendIndent(xml, indent)
          xml.append('<').append(tagName)

          if (pendingNamespaces.isNotEmpty()) {
            for ((prefix, uri) in pendingNamespaces) {
              xml.append(' ')
                .append("xmlns:")
                .append(prefix)
                .append("=\"")
                .append(ArscParser.escapeXml(uri))
                .append('"')
            }
            pendingNamespaces.clear()
          }

          val attrsBase = chunkStart + 16 + attrStart
          val step = attrSize.coerceAtLeast(20)
          for (i in 0 until attrCount) {
            val attrPos = attrsBase + i * step
            if (attrPos + 20 > chunkStart + chunkSize) break
            val attrReader = BinaryReader(bytes, attrPos)
            val attrNsIdx = attrReader.readInt()
            val attrNameIdx = attrReader.readInt()
            val rawValueIdx = attrReader.readInt()
            val valueSizeAndRes0 = attrReader.readUShort()
            attrReader.readUByte() // res0
            val valueType = attrReader.readUByte()
            val valueData = attrReader.readInt()
            val _unused = valueSizeAndRes0

            val attrName = resolveAttrName(attrNsIdx, attrNameIdx, strings, namespaces, resourceIds)
            val attrVal =
              formatAttrValue(
                valueType = valueType,
                valueData = valueData,
                rawValueIdx = rawValueIdx,
                strings = strings,
                resourceMap = resourceMap,
                attrName = attrName,
              )

            if (attrCount > 2) {
              xml.append('\n')
              appendIndent(xml, indent + 1)
            } else {
              xml.append(' ')
            }
            xml.append(attrName).append("=\"").append(ArscParser.escapeXml(attrVal)).append('"')
          }

          openTagPendingClose = true
          indent++
        }
        CHUNK_XML_END_TAG -> {
          indent = (indent - 1).coerceAtLeast(0)
          reader.readInt() // lineNumber
          reader.readInt() // comment
          val nsIdx = reader.readInt()
          val nameIdx = reader.readInt()
          val tagName = qualifyName(nsIdx, nameIdx, strings, namespaces)
          if (openTagPendingClose) {
            xml.append(" />\n")
            openTagPendingClose = false
          } else {
            appendIndent(xml, indent)
            xml.append("</").append(tagName).append(">\n")
          }
        }
        CHUNK_XML_TEXT -> {
          if (openTagPendingClose) {
            xml.append(">\n")
            openTagPendingClose = false
          }
          reader.readInt() // lineNumber
          reader.readInt() // comment
          val textIdx = reader.readInt()
          val text = strings.getOrElse(textIdx) { "" }.trim()
          if (text.isNotEmpty()) {
            appendIndent(xml, indent)
            xml.append(ArscParser.escapeXml(text)).append('\n')
          }
        }
      }

      reader.seek(chunkStart + chunkSize)
    }

    if (openTagPendingClose) {
      xml.append(" />\n")
    }
    return xml.toString()
  }

  fun parseManifestSummary(
    decodedManifestXml: String,
    resourceMap: Map<Int, ResourceEntry> = emptyMap(),
  ): ManifestSummary {
    val pkg =
      Regex("""package="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()
    val versionName =
      Regex("""android:versionName="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()
    val versionCode =
      Regex("""android:versionCode="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()
    val minSdk =
      Regex("""android:minSdkVersion="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()
    val targetSdk =
      Regex("""android:targetSdkVersion="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()

    var appLabel =
      Regex("""<application[^>]*android:label="([^"]+)"""")
        .find(decodedManifestXml)
        ?.groupValues
        ?.getOrNull(1)
        .orEmpty()
    if (appLabel.startsWith("@string/")) {
      val key = appLabel.removePrefix("@string/")
      val resolved = resourceMap.values.firstOrNull { it.type == "string" && it.name == key }?.value
      if (!resolved.isNullOrBlank()) {
        appLabel = resolved
      }
    }

    val permissions =
      Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
        .findAll(decodedManifestXml)
        .map { it.groupValues[1] }
        .distinct()
        .toList()

    val activities = extractComponentNames(decodedManifestXml, "activity")
    val services = extractComponentNames(decodedManifestXml, "service")
    val receivers = extractComponentNames(decodedManifestXml, "receiver")
    val providers = extractComponentNames(decodedManifestXml, "provider")

    return ManifestSummary(
      packageName = pkg,
      applicationLabel = appLabel,
      versionName = versionName,
      versionCode = versionCode,
      minSdk = minSdk,
      targetSdk = targetSdk,
      permissions = permissions,
      activities = activities,
      services = services,
      receivers = receivers,
      providers = providers,
    )
  }

  private fun extractComponentNames(xml: String, tag: String): List<String> {
    val pattern = Regex("""<$tag\b[^>]*android:name="([^"]+)"""")
    return pattern.findAll(xml).map { it.groupValues[1] }.distinct().toList()
  }

  private fun parseAxmlStringPool(bytes: ByteArray, chunkStart: Int): List<String> {
    if (chunkStart + 28 > bytes.size) return emptyList()
    val reader = BinaryReader(bytes, chunkStart + 8)
    val stringCount = reader.readInt().coerceIn(0, 500_000)
    reader.readInt() // styleCount
    val flags = reader.readInt()
    val stringsStart = reader.readInt()
    reader.readInt() // stylesStart
    val chunkSize = reader.readIntAt(chunkStart + 4)

    val isUtf8 = (flags and (1 shl 8)) != 0
    val offsetsStart = chunkStart + 28
    val poolDataStart = chunkStart + stringsStart
    val chunkEnd = (chunkStart + chunkSize).coerceAtMost(bytes.size)

    val out = ArrayList<String>(stringCount)
    for (i in 0 until stringCount) {
      val offPos = offsetsStart + i * 4
      if (offPos + 4 > chunkEnd) break
      val relOffset = reader.readIntAt(offPos)
      val strPos = poolDataStart + relOffset
      if (strPos < 0 || strPos >= chunkEnd) {
        out.add("")
        continue
      }
      if (isUtf8) {
        var p = strPos
        val b0 = bytes[p++].toInt() and 0xFF
        if ((b0 and 0x80) != 0 && p < chunkEnd) p++
        if (p >= chunkEnd) {
          out.add("")
          continue
        }
        val l0 = bytes[p++].toInt() and 0xFF
        val byteLen =
          if ((l0 and 0x80) != 0 && p < chunkEnd) {
            val l1 = bytes[p++].toInt() and 0xFF
            ((l0 and 0x7F) shl 8) or l1
          } else {
            l0
          }
        val safeLen = byteLen.coerceIn(0, (chunkEnd - p).coerceAtLeast(0))
        out.add(String(bytes, p, safeLen, StandardCharsets.UTF_8))
      } else {
        var p = strPos
        if (p + 2 > chunkEnd) {
          out.add("")
          continue
        }
        val u0 = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
        p += 2
        val charLen =
          if ((u0 and 0x8000) != 0 && p + 2 <= chunkEnd) {
            val u1 = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
            p += 2
            ((u0 and 0x7FFF) shl 16) or u1
          } else {
            u0
          }
        val byteLen = (charLen * 2).coerceIn(0, (chunkEnd - p).coerceAtLeast(0))
        out.add(String(bytes, p, byteLen, StandardCharsets.UTF_16LE))
      }
    }
    return out
  }

  private fun qualifyName(
    nsIdx: Int,
    nameIdx: Int,
    strings: List<String>,
    namespaces: Map<String, String>,
  ): String {
    val name = strings.getOrElse(nameIdx) { "unknown" }
    if (nsIdx < 0) return name
    val nsUri = strings.getOrNull(nsIdx).orEmpty()
    val prefix = namespaces[nsUri]
    return if (!prefix.isNullOrEmpty()) "$prefix:$name" else name
  }

  private fun resolveAttrName(
    nsIdx: Int,
    nameIdx: Int,
    strings: List<String>,
    namespaces: Map<String, String>,
    resourceIds: IntArray,
  ): String {
    val rawName = strings.getOrElse(nameIdx) { "" }
    val name =
      if (rawName.isNotEmpty()) {
        rawName
      } else {
        val resId = resourceIds.getOrNull(nameIdx) ?: 0
        FRAMEWORK_ATTR_MAP[resId] ?: String.format("attr_0x%08x", resId)
      }
    if (nsIdx < 0) return name
    val nsUri = strings.getOrNull(nsIdx).orEmpty()
    val prefix =
      namespaces[nsUri]
        ?: if (nsUri == "http://schemas.android.com/apk/res/android") "android" else null
    return if (!prefix.isNullOrEmpty()) "$prefix:$name" else name
  }

  private fun formatAttrValue(
    valueType: Int,
    valueData: Int,
    rawValueIdx: Int,
    strings: List<String>,
    resourceMap: Map<Int, ResourceEntry>,
    attrName: String,
  ): String {
    if (valueType == TYPE_STRING) {
      return strings.getOrElse(valueData) {
        if (rawValueIdx >= 0) strings.getOrElse(rawValueIdx) { "" } else ""
      }
    }
    if (valueType == TYPE_REFERENCE) {
      val entry = resourceMap[valueData]
      if (entry != null) {
        return "@${entry.type}/${entry.name}"
      }
      val sysAttr = FRAMEWORK_STYLE_MAP[valueData]
      return sysAttr ?: String.format("@0x%08x", valueData)
    }
    if (valueType == TYPE_ATTRIBUTE) {
      val entry = resourceMap[valueData]
      if (entry != null) return "?${entry.type}/${entry.name}"
      val fw = FRAMEWORK_ATTR_MAP[valueData]
      return if (fw != null) "?android:attr/$fw" else String.format("?0x%08x", valueData)
    }
    if (valueType == TYPE_INT_BOOLEAN) {
      return if (valueData != 0) "true" else "false"
    }
    if (valueType == TYPE_INT_DEC) {
      if (attrName == "android:launchMode") {
        return when (valueData) {
          0 -> "standard"
          1 -> "singleTop"
          2 -> "singleTask"
          3 -> "singleInstance"
          else -> valueData.toString()
        }
      }
      return valueData.toString()
    }
    if (valueType == TYPE_INT_HEX) {
      return String.format("0x%x", valueData)
    }
    if (valueType == TYPE_FLOAT) {
      return java.lang.Float.intBitsToFloat(valueData).toString()
    }
    if (valueType in TYPE_FIRST_COLOR_INT..TYPE_LAST_COLOR_INT) {
      return String.format("#%08X", valueData)
    }
    if (valueType == TYPE_DIMENSION) {
      val units = arrayOf("px", "dp", "sp", "pt", "in", "mm")
      val mantissa = (valueData and 0xFFFFFF00.toInt()) shr 8
      val radix = (valueData shr 4) and 0x03
      val mult = floatArrayOf(1f, 1f / 128f, 1f / 32768f, 1f / 8388608f)[radix]
      val v = mantissa * mult
      val u = units.getOrElse(valueData and 0x0F) { "px" }
      return if (v == v.toLong().toFloat()) "${v.toLong()}$u" else "$v$u"
    }
    if (valueType == TYPE_FRACTION) {
      val units = arrayOf("%", "%p")
      val mantissa = (valueData and 0xFFFFFF00.toInt()) shr 8
      val radix = (valueData shr 4) and 0x03
      val mult = floatArrayOf(1f, 1f / 128f, 1f / 32768f, 1f / 8388608f)[radix]
      val v = mantissa * mult * 100f
      return "$v${units.getOrElse(valueData and 0x0F) { "%" }}"
    }
    if (valueType == TYPE_NULL) return ""
    return if (rawValueIdx >= 0) strings.getOrElse(rawValueIdx) { "" } else valueData.toString()
  }

  private fun appendIndent(sb: StringBuilder, indent: Int) {
    repeat(indent) { sb.append("    ") }
  }

  private val FRAMEWORK_ATTR_MAP =
    mapOf(
      0x01010000 to "theme",
      0x01010001 to "label",
      0x01010002 to "icon",
      0x01010003 to "name",
      0x01010006 to "permission",
      0x0101000e to "persistent",
      0x0101000f to "enabled",
      0x01010010 to "exported",
      0x01010011 to "process",
      0x01010012 to "taskAffinity",
      0x01010013 to "multiprocess",
      0x01010014 to "finishOnTaskLaunch",
      0x01010015 to "clearTaskOnLaunch",
      0x01010016 to "stateNotNeeded",
      0x01010017 to "excludeFromRecents",
      0x01010018 to "authorities",
      0x01010019 to "syncable",
      0x0101001a to "initOrder",
      0x0101001b to "grantUriPermissions",
      0x0101001c to "priority",
      0x0101001d to "launchMode",
      0x0101001e to "screenOrientation",
      0x0101001f to "configChanges",
      0x01010020 to "description",
      0x01010024 to "value",
      0x01010025 to "resource",
      0x010100d0 to "id",
      0x010100d4 to "background",
      0x010100d5 to "padding",
      0x010100f4 to "layout_width",
      0x010100f5 to "layout_height",
      0x010100f6 to "layout_margin",
      0x010100af to "gravity",
      0x010100c4 to "orientation",
      0x01010095 to "textSize",
      0x01010098 to "textColor",
      0x01010119 to "src",
      0x0101014f to "text",
      0x0101020c to "minSdkVersion",
      0x0101021b to "versionCode",
      0x0101021c to "versionName",
      0x0101022b to "windowSoftInputMode",
      0x01010270 to "targetSdkVersion",
      0x01010280 to "allowBackup",
      0x010103af to "supportsRtl",
      0x0101052c to "roundIcon",
      0x01010572 to "appComponentFactory",
      0x0101054e to "compileSdkVersion",
      0x0101054f to "compileSdkVersionCodename",
    )

  private val FRAMEWORK_STYLE_MAP =
    mapOf(
      0x01030005 to "@android:style/Theme.NoTitleBar",
      0x01030006 to "@android:style/Theme.NoTitleBar.Fullscreen",
      0x01030128 to "@android:style/Theme.Holo",
      0x01030224 to "@android:style/Theme.Material.Light",
      0x01030237 to "@android:style/Theme.DeviceDefault.NoActionBar",
    )
}
