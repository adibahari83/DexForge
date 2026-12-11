package com.example.ui

import com.example.decompiler.FileCategory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatByteSize(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
  val mb = kb / 1024.0
  return String.format(Locale.US, "%.2f MB", mb)
}

internal fun formatTimestamp(epochMs: Long): String {
  val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
  return sdf.format(Date(epochMs))
}

internal fun categoryBadgeLabel(category: FileCategory): String =
  when (category) {
    FileCategory.FOLDER -> "DIR"
    FileCategory.JAVA -> "JAVA"
    FileCategory.SMALI -> "SMALI"
    FileCategory.XML -> "XML"
    FileCategory.IMAGE -> "IMG"
    FileCategory.NATIVE_LIB -> "SO"
    FileCategory.DEX -> "DEX"
    FileCategory.RESOURCE_TABLE -> "ARSC"
    FileCategory.ASSET -> "ASSET"
    FileCategory.OTHER -> "FILE"
  }
