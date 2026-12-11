package com.example.decompiler

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ApkDecompilerEngine(private val context: Context) {

  private val projectsRoot: File
    get() = File(context.filesDir, "decompiled").apply { mkdirs() }

  suspend fun decompileFromUri(
    uri: Uri,
    displayFileName: String,
    onProgress: (DecompileProgress) -> Unit,
  ): DecompiledProject =
    withContext(Dispatchers.IO) {
      val tempApk = File(context.cacheDir, "import_${System.currentTimeMillis()}.apk")
      try {
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(tempApk).use { output -> input.copyTo(output) }
        } ?: error("Tidak dapat membuka file APK dari URI yang dipilih.")

        decompileApkFile(tempApk, displayFileName, onProgress)
      } finally {
        tempApk.delete()
      }
    }

  suspend fun decompileApkFile(
    apkFile: File,
    sourceFileName: String,
    onProgress: (DecompileProgress) -> Unit,
  ): DecompiledProject =
    withContext(Dispatchers.IO) {
      val startedAt = System.currentTimeMillis()
      val projectId = UUID.randomUUID().toString().take(12)
      val projectDir = File(projectsRoot, projectId).apply { mkdirs() }
      val originalDir = File(projectDir, "original").apply { mkdirs() }

      val apkSize = apkFile.length()
      var rawManifestBytes: ByteArray? = null
      var rawArscBytes: ByteArray? = null
      val dexFiles = ArrayList<Pair<String, File>>()
      val binaryXmlCandidates = ArrayList<Pair<String, File>>()
      val nativeAbis = LinkedHashSet<String>()
      val signatureFiles = ArrayList<String>()
      var resourceFilesCount = 0

      // 1. Extract APK ZIP entries safely
      onProgress(DecompileProgress(DecompileStage.EXTRACTING_ZIP, 10, "Membuka $sourceFileName..."))
      var extractedEntries = 0
      ZipInputStream(BufferedInputStream(FileInputStream(apkFile), 65536)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          if (!entry.isDirectory) {
            val cleanName = sanitizeZipPath(entry.name)
            if (cleanName.isNotEmpty()) {
              extractedEntries++
              val rawBytes =
                if (cleanName == "AndroidManifest.xml" ||
                  cleanName == "resources.arsc" ||
                  (cleanName.startsWith("res/") && cleanName.endsWith(".xml"))
                ) {
                  zis.readBytes()
                } else null

              if (cleanName == "AndroidManifest.xml" && rawBytes != null) {
                rawManifestBytes = rawBytes
                File(originalDir, cleanName).apply { parentFile?.mkdirs() }.writeBytes(rawBytes)
              } else if (cleanName == "resources.arsc" && rawBytes != null) {
                rawArscBytes = rawBytes
                File(originalDir, cleanName).apply { parentFile?.mkdirs() }.writeBytes(rawBytes)
              } else {
                val outTarget =
                  if (cleanName.startsWith("classes") && cleanName.endsWith(".dex")) {
                    val f = File(File(originalDir, "dex").apply { mkdirs() }, cleanName)
                    dexFiles.add(cleanName to f)
                    f
                  } else {
                    val f = File(projectDir, cleanName).apply { parentFile?.mkdirs() }
                    if (cleanName.startsWith("res/") && cleanName.endsWith(".xml") && rawBytes != null) {
                      f.writeBytes(rawBytes)
                      binaryXmlCandidates.add(cleanName to f)
                    }
                    f
                  }

                if (rawBytes == null) {
                  outTarget.parentFile?.mkdirs()
                  FileOutputStream(outTarget).use { fos -> zis.copyTo(fos) }
                }

                if (cleanName.startsWith("res/")) resourceFilesCount++
                if (cleanName.startsWith("lib/")) {
                  val parts = cleanName.split('/')
                  if (parts.size >= 3) nativeAbis.add(parts[1])
                }
                if (cleanName.startsWith("META-INF/") &&
                  (cleanName.endsWith(".RSA") || cleanName.endsWith(".DSA") || cleanName.endsWith(".EC") || cleanName.endsWith(".SF"))
                ) {
                  signatureFiles.add(cleanName)
                }
              }

              if (extractedEntries % 40 == 0) {
                onProgress(
                  DecompileProgress(
                    DecompileStage.EXTRACTING_ZIP,
                    (12 + (extractedEntries % 16)).coerceAtMost(28),
                    "Mengekstrak $extractedEntries file ($cleanName)...",
                  )
                )
              }
            }
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }

      // 2. Parse resources.arsc
      onProgress(
        DecompileProgress(
          DecompileStage.PARSING_RESOURCES,
          32,
          "Mengurai tabel resource (${rawArscBytes?.size ?: 0} byte)...",
        )
      )
      val arscResult = rawArscBytes?.let { ArscParser.parse(it) } ?: ArscParseResult()
      val valuesDir = File(projectDir, "res/values").apply { mkdirs() }
      var xmlCount = 0
      if (arscResult.stringsXml.isNotEmpty()) {
        File(valuesDir, "strings.xml").writeText(arscResult.stringsXml, StandardCharsets.UTF_8)
        xmlCount++
      }
      if (arscResult.colorsXml.isNotEmpty()) {
        File(valuesDir, "colors.xml").writeText(arscResult.colorsXml, StandardCharsets.UTF_8)
        xmlCount++
      }
      if (arscResult.publicXml.isNotEmpty()) {
        File(valuesDir, "public.xml").writeText(arscResult.publicXml, StandardCharsets.UTF_8)
        xmlCount++
      }

      // 3. Decode AndroidManifest.xml and res/**/*.xml
      onProgress(
        DecompileProgress(
          DecompileStage.DECODING_XML,
          45,
          "Mendekode AndroidManifest.xml & ${binaryXmlCandidates.size} file XML...",
        )
      )
      val decodedManifest =
        rawManifestBytes?.let { AxmlDecoder.decode(it, arscResult.resourceMap) }
          ?: "<!-- AndroidManifest.xml tidak ditemukan dalam arsip APK -->\n"
      File(projectDir, "AndroidManifest.xml").writeText(decodedManifest, StandardCharsets.UTF_8)
      xmlCount++

      val manifestSummary = AxmlDecoder.parseManifestSummary(decodedManifest, arscResult.resourceMap)

      binaryXmlCandidates.forEachIndexed { idx, (relName, xmlFile) ->
        val raw = xmlFile.readBytes()
        if (AxmlDecoder.isBinaryXml(raw)) {
          val decoded = AxmlDecoder.decode(raw, arscResult.resourceMap)
          xmlFile.writeText(decoded, StandardCharsets.UTF_8)
        }
        xmlCount++
        if (idx % 25 == 0 && binaryXmlCandidates.isNotEmpty()) {
          val pct = 45 + (idx * 13 / binaryXmlCandidates.size)
          onProgress(DecompileProgress(DecompileStage.DECODING_XML, pct, "Mendekode $relName"))
        }
      }

      // 4. Parse and decompile classes*.dex using streaming per-class emission
      val sourcesRoot = File(projectDir, "sources").apply { mkdirs() }
      val smaliRoot = File(projectDir, "smali").apply { mkdirs() }
      val createdDirs = HashSet<String>(512)
      var javaClasses = 0
      var smaliClasses = 0
      var totalMethods = 0
      var totalFields = 0

      val sortedDex = dexFiles.sortedBy { it.first }
      sortedDex.forEachIndexed { dexIdx, (dexName, dexFile) ->
        onProgress(
          DecompileProgress(
            DecompileStage.DECOMPILING_DEX,
            60 + (dexIdx * 28 / sortedDex.size.coerceAtLeast(1)),
            "Memuat bytecode $dexName...",
          )
        )
        val counts =
          decompileSingleDex(
            dexName = dexName,
            dexFile = dexFile,
            dexIdx = dexIdx,
            totalDexCount = sortedDex.size.coerceAtLeast(1),
            sourcesRoot = sourcesRoot,
            smaliRoot = smaliRoot,
            createdDirs = createdDirs,
            resourceMap = arscResult.resourceMap,
            onProgress = onProgress,
          )
        javaClasses += counts[0]
        smaliClasses += counts[1]
        totalMethods += counts[2]
        totalFields += counts[3]
      }

      // 5. Index project folder stats & persist metadata
      onProgress(
        DecompileProgress(
          DecompileStage.INDEXING_PROJECT,
          95,
          "Menyusun struktur folder dan metadata proyek...",
        )
      )

      val displayName =
        manifestSummary.applicationLabel.ifBlank {
          sourceFileName.removeSuffix(".apk").ifBlank { manifestSummary.packageName.ifBlank { "Proyek APK" } }
        }
      val pkgName = manifestSummary.packageName.ifBlank { arscResult.packageName.ifBlank { "tidak.diketahui" } }

      // Write human-readable report inside project root so exported folder/ZIP includes it
      val duration = System.currentTimeMillis() - startedAt
      val (fileCount, folderCount) = countTree(projectDir)

      val stats =
        DecompilationStats(
          totalFiles = fileCount,
          totalFolders = folderCount,
          javaClassesCount = javaClasses,
          smaliClassesCount = smaliClasses,
          methodsCount = totalMethods,
          fieldsCount = totalFields,
          xmlFilesCount = xmlCount,
          resourceFilesCount = resourceFilesCount,
          dexFilesCount = sortedDex.size,
          durationMs = duration,
        )

      val project =
        DecompiledProject(
          id = projectId,
          displayName = displayName,
          sourceFileName = sourceFileName,
          packageName = pkgName,
          versionName = manifestSummary.versionName.ifBlank { "-" },
          versionCode = manifestSummary.versionCode.ifBlank { "-" },
          minSdk = manifestSummary.minSdk.ifBlank { "-" },
          targetSdk = manifestSummary.targetSdk.ifBlank { "-" },
          apkSizeBytes = apkSize,
          createdAtEpochMs = System.currentTimeMillis(),
          rootDirPath = projectDir.absolutePath,
          stats = stats,
          permissions = manifestSummary.permissions,
          activities = manifestSummary.activities,
          services = manifestSummary.services,
          receivers = manifestSummary.receivers,
          providers = manifestSummary.providers,
          nativeAbis = nativeAbis.sorted(),
          signatureFiles = signatureFiles.sorted(),
        )

      saveProjectMetadata(project)
      onProgress(DecompileProgress(DecompileStage.INDEXING_PROJECT, 100, "Selesai!"))
      project
    }

  suspend fun loadSavedProjects(): List<DecompiledProject> =
    withContext(Dispatchers.IO) {
      val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
      dirs
        .mapNotNull { dir ->
          val metaFile = File(dir, ".dexforge_meta.json")
          if (!metaFile.exists()) null else runCatching { readMetadataJson(metaFile, dir) }.getOrNull()
        }
        .sortedByDescending { it.createdAtEpochMs }
    }

  suspend fun deleteProject(project: DecompiledProject) =
    withContext(Dispatchers.IO) {
      File(project.rootDirPath).deleteRecursively()
    }

  suspend fun listDirectory(projectRootPath: String, relativeDir: String): List<FileEntryItem> =
    withContext(Dispatchers.IO) {
      val root = File(projectRootPath).canonicalFile
      val target =
        if (relativeDir.isBlank()) root else File(root, relativeDir).canonicalFile
      if (!target.path.startsWith(root.path) || !target.exists() || !target.isDirectory) {
        return@withContext emptyList()
      }
      val children = target.listFiles()?.filter { it.name != ".dexforge_meta.json" } ?: emptyList()
      children
        .map { file ->
          val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
          FileEntryItem(
            name = file.name,
            relativePath = rel,
            absolutePath = file.absolutePath,
            isDirectory = file.isDirectory,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            childCount = if (file.isDirectory) (file.list()?.size ?: 0) else 0,
            category = classifyFile(file, rel),
          )
        }
        .sortedWith(compareByDescending<FileEntryItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

  suspend fun listAllFilesByCategory(
    projectRootPath: String,
    categoryFilter: FileCategory?,
    query: String,
  ): List<FileEntryItem> =
    withContext(Dispatchers.IO) {
      val root = File(projectRootPath).canonicalFile
      if (!root.exists()) return@withContext emptyList()
      val q = query.trim().lowercase()
      val results = ArrayList<FileEntryItem>()

      root
        .walkTopDown()
        .filter { it.isFile && it.name != ".dexforge_meta.json" }
        .forEach { file ->
          val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
          val cat = classifyFile(file, rel)
          val matchesCat = categoryFilter == null || cat == categoryFilter
          val matchesQuery = q.isEmpty() || rel.lowercase().contains(q)
          if (matchesCat && matchesQuery) {
            results.add(
              FileEntryItem(
                name = file.name,
                relativePath = rel,
                absolutePath = file.absolutePath,
                isDirectory = false,
                sizeBytes = file.length(),
                childCount = 0,
                category = cat,
              )
            )
          }
          if (results.size >= 400) return@forEach
        }
      results.sortedBy { it.relativePath.lowercase() }
    }

  suspend fun searchCodeInProject(
    projectRootPath: String,
    query: String,
    maxResults: Int = 120,
  ): List<CodeSearchMatch> =
    withContext(Dispatchers.IO) {
      val q = query.trim()
      if (q.length < 2) return@withContext emptyList()
      val root = File(projectRootPath).canonicalFile
      if (!root.exists()) return@withContext emptyList()

      val matches = ArrayList<CodeSearchMatch>()
      val textExts = setOf("java", "smali", "xml", "json", "txt", "properties", "pro")
      for (file in root.walkTopDown()) {
        if (!file.isFile || file.name == ".dexforge_meta.json") continue
        if (file.extension.lowercase() !in textExts) continue
        if (file.length() > 1_500_000L) continue

        val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
        val cat = classifyFile(file, rel)
        var lineNum = 0
        file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
          for (line in lines) {
            lineNum++
            if (line.contains(q, ignoreCase = true)) {
              matches.add(
                CodeSearchMatch(
                  relativePath = rel,
                  absolutePath = file.absolutePath,
                  fileName = file.name,
                  lineNumber = lineNum,
                  linePreview = line.trim().take(160),
                  category = cat,
                )
              )
              if (matches.size >= maxResults) return@useLines
            }
          }
        }
        if (matches.size >= maxResults) break
      }
      matches
    }

  suspend fun exportProjectAsZip(project: DecompiledProject, destUri: Uri): Int =
    withContext(Dispatchers.IO) {
      val root = File(project.rootDirPath).canonicalFile
      var count = 0
      context.contentResolver.openOutputStream(destUri)?.use { os ->
        ZipOutputStream(BufferedOutputStream(os, 65536)).use { zos ->
          for (file in root.walkTopDown()) {
            if (!file.isFile || file.name == ".dexforge_meta.json") continue
            val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
            zos.putNextEntry(ZipEntry(rel))
            FileInputStream(file).use { fis -> fis.copyTo(zos) }
            zos.closeEntry()
            count++
          }
        }
      } ?: error("Gagal menulis file ZIP ke tujuan.")
      count
    }

  suspend fun exportProjectToFolder(project: DecompiledProject, treeUri: Uri): Int =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val baseDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
      val projectFolderName =
        "${project.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_decompiled"
      val targetRootUri =
        DocumentsContract.createDocument(
          resolver,
          baseDocUri,
          DocumentsContract.Document.MIME_TYPE_DIR,
          projectFolderName,
        ) ?: error("Tidak dapat membuat folder tujuan di penyimpanan.")

      val dirCache = HashMap<String, Uri>()
      dirCache[""] = targetRootUri

      fun ensureDir(relDir: String): Uri {
        dirCache[relDir]?.let { return it }
        val parentRel = relDir.substringBeforeLast('/', "")
        val dirName = relDir.substringAfterLast('/')
        val parentUri = ensureDir(parentRel)
        val created =
          DocumentsContract.createDocument(
            resolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            dirName,
          ) ?: error("Gagal membuat folder $relDir")
        dirCache[relDir] = created
        return created
      }

      val root = File(project.rootDirPath).canonicalFile
      var exportedCount = 0
      for (file in root.walkTopDown()) {
        if (!file.isFile || file.name == ".dexforge_meta.json") continue
        val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
        val parentRel = rel.substringBeforeLast('/', "")
        val parentUri = ensureDir(parentRel)
        val mime = guessMimeType(file.name)
        val fileUri =
          DocumentsContract.createDocument(resolver, parentUri, mime, file.name)
            ?: continue
        resolver.openOutputStream(fileUri)?.use { out ->
          FileInputStream(file).use { inp -> inp.copyTo(out) }
        }
        exportedCount++
      }
      exportedCount
    }

  private fun guessMimeType(name: String): String =
    when (name.substringAfterLast('.', "").lowercase()) {
      "java", "smali", "txt", "pro" -> "text/plain"
      "xml" -> "text/xml"
      "json" -> "application/json"
      "png" -> "image/png"
      "jpg", "jpeg" -> "image/jpeg"
      "webp" -> "image/webp"
      else -> "application/octet-stream"
    }

  private fun classifyFile(file: File, relPath: String): FileCategory {
    if (file.isDirectory) return FileCategory.FOLDER
    val ext = file.extension.lowercase()
    return when {
      ext == "java" -> FileCategory.JAVA
      ext == "smali" -> FileCategory.SMALI
      ext == "xml" -> FileCategory.XML
      ext in setOf("png", "jpg", "jpeg", "webp", "gif") -> FileCategory.IMAGE
      ext == "so" -> FileCategory.NATIVE_LIB
      ext == "dex" -> FileCategory.DEX
      ext == "arsc" -> FileCategory.RESOURCE_TABLE
      relPath.startsWith("assets/") -> FileCategory.ASSET
      else -> FileCategory.OTHER
    }
  }

  private fun sanitizeZipPath(raw: String): String {
    val normalized = raw.replace('\\', '/').trimStart('/')
    val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
    return parts.joinToString("/")
  }

  private fun countTree(root: File): Pair<Int, Int> {
    var files = 0
    var folders = 0
    for (f in root.walkTopDown()) {
      if (f == root || f.name == ".dexforge_meta.json") continue
      if (f.isDirectory) folders++ else files++
    }
    return files to folders
  }

  private fun saveProjectMetadata(project: DecompiledProject) {
    val json = JSONObject().apply {
      put("id", project.id)
      put("displayName", project.displayName)
      put("sourceFileName", project.sourceFileName)
      put("packageName", project.packageName)
      put("versionName", project.versionName)
      put("versionCode", project.versionCode)
      put("minSdk", project.minSdk)
      put("targetSdk", project.targetSdk)
      put("apkSizeBytes", project.apkSizeBytes)
      put("createdAtEpochMs", project.createdAtEpochMs)
      put(
        "stats",
        JSONObject().apply {
          put("totalFiles", project.stats.totalFiles)
          put("totalFolders", project.stats.totalFolders)
          put("javaClassesCount", project.stats.javaClassesCount)
          put("smaliClassesCount", project.stats.smaliClassesCount)
          put("methodsCount", project.stats.methodsCount)
          put("fieldsCount", project.stats.fieldsCount)
          put("xmlFilesCount", project.stats.xmlFilesCount)
          put("resourceFilesCount", project.stats.resourceFilesCount)
          put("dexFilesCount", project.stats.dexFilesCount)
          put("durationMs", project.stats.durationMs)
        },
      )
      put("permissions", JSONArray(project.permissions))
      put("activities", JSONArray(project.activities))
      put("services", JSONArray(project.services))
      put("receivers", JSONArray(project.receivers))
      put("providers", JSONArray(project.providers))
      put("nativeAbis", JSONArray(project.nativeAbis))
      put("signatureFiles", JSONArray(project.signatureFiles))
    }
    File(project.rootDirPath, ".dexforge_meta.json").writeText(json.toString(2), StandardCharsets.UTF_8)
  }

  private fun readMetadataJson(file: File, dir: File): DecompiledProject {
    val json = JSONObject(file.readText(StandardCharsets.UTF_8))
    val s = json.optJSONObject("stats") ?: JSONObject()
    fun JSONArray?.toStrList(): List<String> {
      if (this == null) return emptyList()
      return List(length()) { optString(it) }.filter { it.isNotEmpty() }
    }
    return DecompiledProject(
      id = json.optString("id", dir.name),
      displayName = json.optString("displayName", dir.name),
      sourceFileName = json.optString("sourceFileName", "app.apk"),
      packageName = json.optString("packageName", ""),
      versionName = json.optString("versionName", "-"),
      versionCode = json.optString("versionCode", "-"),
      minSdk = json.optString("minSdk", "-"),
      targetSdk = json.optString("targetSdk", "-"),
      apkSizeBytes = json.optLong("apkSizeBytes", 0L),
      createdAtEpochMs = json.optLong("createdAtEpochMs", dir.lastModified()),
      rootDirPath = dir.absolutePath,
      stats =
        DecompilationStats(
          totalFiles = s.optInt("totalFiles"),
          totalFolders = s.optInt("totalFolders"),
          javaClassesCount = s.optInt("javaClassesCount"),
          smaliClassesCount = s.optInt("smaliClassesCount"),
          methodsCount = s.optInt("methodsCount"),
          fieldsCount = s.optInt("fieldsCount"),
          xmlFilesCount = s.optInt("xmlFilesCount"),
          resourceFilesCount = s.optInt("resourceFilesCount"),
          dexFilesCount = s.optInt("dexFilesCount"),
          durationMs = s.optLong("durationMs"),
        ),
      permissions = json.optJSONArray("permissions").toStrList(),
      activities = json.optJSONArray("activities").toStrList(),
      services = json.optJSONArray("services").toStrList(),
      receivers = json.optJSONArray("receivers").toStrList(),
      providers = json.optJSONArray("providers").toStrList(),
      nativeAbis = json.optJSONArray("nativeAbis").toStrList(),
      signatureFiles = json.optJSONArray("signatureFiles").toStrList(),
    )
  }

  private fun decompileSingleDex(
    dexName: String,
    dexFile: File,
    dexIdx: Int,
    totalDexCount: Int,
    sourcesRoot: File,
    smaliRoot: File,
    createdDirs: HashSet<String>,
    resourceMap: Map<Int, ResourceEntry>,
    onProgress: (DecompileProgress) -> Unit,
  ): IntArray {
    DexFileParser(MappedFileSource(dexFile)).use { parser ->
      if (!parser.isValid) return intArrayOf(0, 0, 0, 0)

      var javaClasses = 0
      var smaliClasses = 0
      var totalMethods = 0
      var totalFields = 0
      val totalClasses = parser.classCount.coerceAtLeast(1)

      parser.forEachClass { cIdx, cls ->
        val relClassPath = DalvikOpcodes.classPathOfDescriptor(cls.descriptor)
        if (relClassPath.isNotEmpty() && !relClassPath.contains("..")) {
          val javaFile = File(sourcesRoot, "$relClassPath.java")
          val smaliFile = File(smaliRoot, "$relClassPath.smali")

          javaFile.parentFile?.let { dir ->
            if (createdDirs.add(dir.absolutePath)) dir.mkdirs()
          }
          smaliFile.parentFile?.let { dir ->
            if (createdDirs.add(dir.absolutePath)) dir.mkdirs()
          }

          val javaCode =
            runCatching { DexCodeEmitter.emitJava(cls, parser, resourceMap) }
              .getOrElse { "// Gagal mendekompilasi ${cls.descriptor}: ${it.message}\n" }
          val smaliCode =
            runCatching { DexCodeEmitter.emitSmali(cls, parser) }
              .getOrElse { "# Gagal mendisassembler ${cls.descriptor}: ${it.message}\n" }

          javaFile.writeText(javaCode, StandardCharsets.UTF_8)
          smaliFile.writeText(smaliCode, StandardCharsets.UTF_8)

          javaClasses++
          smaliClasses++
          totalMethods += cls.directMethods.size + cls.virtualMethods.size
          totalFields += cls.staticFields.size + cls.instanceFields.size
        }

        if (cIdx % 60 == 0) {
          val base = 60 + (dexIdx * 30 / totalDexCount)
          val sub = (cIdx * 30 / totalClasses / totalDexCount)
          onProgress(
            DecompileProgress(
              DecompileStage.DECOMPILING_DEX,
              (base + sub).coerceAtMost(91),
              "Dekompilasi $dexName: $cIdx/${parser.classCount} kelas...",
            )
          )
        }
      }

      return intArrayOf(javaClasses, smaliClasses, totalMethods, totalFields)
    }
  }
}
