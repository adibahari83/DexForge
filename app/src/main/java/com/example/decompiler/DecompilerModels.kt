package com.example.decompiler

enum class FileCategory(val label: String) {
  FOLDER("Folder"),
  JAVA("Java"),
  SMALI("Smali"),
  XML("XML"),
  IMAGE("Gambar"),
  NATIVE_LIB("Native Lib"),
  DEX("DEX Bytecode"),
  RESOURCE_TABLE("Resource Table"),
  ASSET("Asset"),
  OTHER("Lainnya"),
}

enum class DecompileStage(val label: String, val basePercent: Int) {
  EXTRACTING_ZIP("Mengekstrak arsip APK & aset...", 10),
  PARSING_RESOURCES("Mengurai resources.arsc & ID resource...", 30),
  DECODING_XML("Mendekode AndroidManifest.xml & layout XML...", 45),
  DECOMPILING_DEX("Mendekompilasi classes*.dex ke Smali & Java...", 60),
  INDEXING_PROJECT("Menyusun struktur folder & laporan proyek...", 92),
}

data class DecompileProgress(
  val stage: DecompileStage,
  val percent: Int,
  val detail: String,
)

data class DecompilationStats(
  val totalFiles: Int = 0,
  val totalFolders: Int = 0,
  val javaClassesCount: Int = 0,
  val smaliClassesCount: Int = 0,
  val methodsCount: Int = 0,
  val fieldsCount: Int = 0,
  val xmlFilesCount: Int = 0,
  val resourceFilesCount: Int = 0,
  val dexFilesCount: Int = 0,
  val durationMs: Long = 0L,
)

data class ManifestSummary(
  val packageName: String = "",
  val applicationLabel: String = "",
  val versionName: String = "",
  val versionCode: String = "",
  val minSdk: String = "",
  val targetSdk: String = "",
  val permissions: List<String> = emptyList(),
  val activities: List<String> = emptyList(),
  val services: List<String> = emptyList(),
  val receivers: List<String> = emptyList(),
  val providers: List<String> = emptyList(),
)

data class DecompiledProject(
  val id: String,
  val displayName: String,
  val sourceFileName: String,
  val packageName: String,
  val versionName: String,
  val versionCode: String,
  val minSdk: String,
  val targetSdk: String,
  val apkSizeBytes: Long,
  val createdAtEpochMs: Long,
  val rootDirPath: String,
  val stats: DecompilationStats,
  val permissions: List<String>,
  val activities: List<String>,
  val services: List<String>,
  val receivers: List<String>,
  val providers: List<String>,
  val nativeAbis: List<String>,
  val signatureFiles: List<String>,
)

data class FileEntryItem(
  val name: String,
  val relativePath: String,
  val absolutePath: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val childCount: Int,
  val category: FileCategory,
)

data class CodeSearchMatch(
  val relativePath: String,
  val absolutePath: String,
  val fileName: String,
  val lineNumber: Int,
  val linePreview: String,
  val category: FileCategory,
)

data class ResourceEntry(
  val id: Int,
  val packageName: String,
  val type: String,
  val name: String,
  val value: String? = null,
)
