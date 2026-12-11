package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.decompiler.ApkDecompilerEngine
import com.example.decompiler.CodeSearchMatch
import com.example.decompiler.DecompileProgress
import com.example.decompiler.DecompiledProject
import com.example.decompiler.FileCategory
import com.example.decompiler.FileEntryItem
import com.example.github.GitHubClient
import com.example.github.GitHubRepo
import com.example.github.GitHubUploadOptions
import com.example.github.GitHubUploadProgress
import com.example.github.GitHubUploadResult
import com.example.github.SecureTokenStore
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WorkspaceTab {
  OVERVIEW,
  EXPLORER,
  SEARCH,
  MANIFEST,
}

sealed interface ViewerContent {
  data object Loading : ViewerContent
  data class TextCode(
    val text: String,
    val totalLines: Int,
    val isTruncated: Boolean,
    val siblingRelativePath: String? = null,
    val siblingLabel: String? = null,
  ) : ViewerContent
  data class ImageAsset(val filePath: String) : ViewerContent
  data class BinaryHex(val hexDump: String, val totalBytes: Long) : ViewerContent
  data class Error(val message: String) : ViewerContent
}

data class ActiveFileViewer(
  val entry: FileEntryItem,
  val content: ViewerContent,
)

data class DecompilerUiState(
  val projects: List<DecompiledProject> = emptyList(),
  val isLoadingProjects: Boolean = true,
  val activeProject: DecompiledProject? = null,
  val activeTab: WorkspaceTab = WorkspaceTab.OVERVIEW,
  val decompileProgress: DecompileProgress? = null,
  val isExporting: Boolean = false,
  val currentRelPath: String = "",
  val directoryEntries: List<FileEntryItem> = emptyList(),
  val fileFilterCategory: FileCategory? = null,
  val fileSearchQuery: String = "",
  val isLoadingFiles: Boolean = false,
  val codeSearchQuery: String = "",
  val codeSearchMatches: List<CodeSearchMatch> = emptyList(),
  val isSearchingCode: Boolean = false,
  val manifestText: String = "",
  val activeViewer: ActiveFileViewer? = null,
  val snackbarMessage: String? = null,
  val forceDarkTheme: Boolean? = true, // Default sleek dark studio theme, user can toggle
  val github: GitHubUiState = GitHubUiState(),
)

data class GitHubUiState(
  val isSheetOpen: Boolean = false,
  val connectedUsername: String? = null,
  val isConnecting: Boolean = false,
  val isLoadingRepos: Boolean = false,
  val repos: List<GitHubRepo> = emptyList(),
  val selectedRepo: GitHubRepo? = null,
  val createNewRepoMode: Boolean = true,
  val newRepoName: String = "",
  val newRepoDescription: String = "",
  val newRepoPrivate: Boolean = true,
  val uploadOptions: GitHubUploadOptions = GitHubUploadOptions(),
  val estimatedFileCount: Int = 0,
  val estimatedTotalBytes: Long = 0L,
  val uploadProgress: GitHubUploadProgress? = null,
  val uploadResult: GitHubUploadResult? = null,
  val errorMessage: String? = null,
)

class DecompilerViewModel(application: Application) : AndroidViewModel(application) {
  private val engine = ApkDecompilerEngine(application.applicationContext)
  private val tokenStore = SecureTokenStore(application.applicationContext)
  private val gitHubClient = GitHubClient()

  private val _uiState =
    MutableStateFlow(
      DecompilerUiState(
        github = GitHubUiState(connectedUsername = tokenStore.getUsername())
      )
    )
  val uiState: StateFlow<DecompilerUiState> = _uiState.asStateFlow()

  private var searchJob: Job? = null

  init {
    refreshProjects()
  }

  fun refreshProjects() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingProjects = true) }
      val list = engine.loadSavedProjects()
      _uiState.update { it.copy(projects = list, isLoadingProjects = false) }
    }
  }

  fun toggleTheme() {
    _uiState.update { state ->
      val next = !(state.forceDarkTheme ?: true)
      state.copy(forceDarkTheme = next)
    }
  }

  fun clearSnackbar() {
    _uiState.update { it.copy(snackbarMessage = null) }
  }

  fun decompilePickedApk(uri: Uri) {
    if (_uiState.value.decompileProgress != null) return
    val name = resolveFileName(uri)
    viewModelScope.launch {
      try {
        val project =
          engine.decompileFromUri(uri, name) { progress ->
            _uiState.update { it.copy(decompileProgress = progress) }
          }
        val list = engine.loadSavedProjects()
        _uiState.update {
          it.copy(
            projects = list,
            decompileProgress = null,
            snackbarMessage = "Dekompilasi selesai: ${project.stats.javaClassesCount} kelas Java & ${project.stats.totalFiles} file diekstrak.",
          )
        }
        openProject(project)
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            decompileProgress = null,
            snackbarMessage = "Gagal mendekompilasi APK: ${t.message ?: t.javaClass.simpleName}",
          )
        }
      }
    }
  }

  fun decompileSelfApk() {
    if (_uiState.value.decompileProgress != null) return
    val ctx = getApplication<Application>()
    val sourceDir = ctx.applicationInfo.sourceDir
    if (sourceDir.isNullOrBlank()) {
      _uiState.update { it.copy(snackbarMessage = "Lokasi APK aplikasi tidak tersedia.") }
      return
    }
    val sourceApk = File(sourceDir)
    if (!sourceApk.exists() || !sourceApk.canRead()) {
      _uiState.update { it.copy(snackbarMessage = "File APK aplikasi tidak dapat dibaca di perangkat.") }
      return
    }
    viewModelScope.launch {
      try {
        val project =
          engine.decompileApkFile(sourceApk, "DexForge_demo.apk") { progress ->
            _uiState.update { it.copy(decompileProgress = progress) }
          }
        val list = engine.loadSavedProjects()
        _uiState.update {
          it.copy(
            projects = list,
            decompileProgress = null,
            snackbarMessage = "Demo APK berhasil didekompilasi (${project.stats.javaClassesCount} kelas).",
          )
        }
        openProject(project)
      } catch (e: CancellationException) {
        throw e
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            decompileProgress = null,
            snackbarMessage = "Gagal mendekompilasi demo APK: ${t.message ?: t.javaClass.simpleName}",
          )
        }
      }
    }
  }

  fun openProject(project: DecompiledProject) {
    _uiState.update {
      it.copy(
        activeProject = project,
        activeTab = WorkspaceTab.OVERVIEW,
        currentRelPath = "",
        fileFilterCategory = null,
        fileSearchQuery = "",
        codeSearchQuery = "",
        codeSearchMatches = emptyList(),
        activeViewer = null,
      )
    }
    loadDirectory("")
    loadManifestText(project)
  }

  fun closeProject() {
    _uiState.update {
      it.copy(
        activeProject = null,
        activeViewer = null,
        directoryEntries = emptyList(),
        manifestText = "",
      )
    }
  }

  fun deleteProject(project: DecompiledProject) {
    viewModelScope.launch {
      engine.deleteProject(project)
      val list = engine.loadSavedProjects()
      _uiState.update { state ->
        state.copy(
          projects = list,
          activeProject = if (state.activeProject?.id == project.id) null else state.activeProject,
          snackbarMessage = "Proyek ${project.displayName} dihapus.",
        )
      }
    }
  }

  fun selectTab(tab: WorkspaceTab) {
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun jumpToPath(relPath: String) {
    _uiState.update {
      it.copy(
        activeTab = WorkspaceTab.EXPLORER,
        fileFilterCategory = null,
        fileSearchQuery = "",
      )
    }
    loadDirectory(relPath)
  }

  fun loadDirectory(relPath: String) {
    val project = _uiState.value.activeProject ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingFiles = true, currentRelPath = relPath) }
      val entries = engine.listDirectory(project.rootDirPath, relPath)
      _uiState.update { it.copy(directoryEntries = entries, isLoadingFiles = false) }
    }
  }

  fun navigateUpFolder(): Boolean {
    val cur = _uiState.value.currentRelPath
    if (cur.isEmpty()) return false
    val parent = if (cur.contains('/')) cur.substringBeforeLast('/') else ""
    loadDirectory(parent)
    return true
  }

  fun setFileFilter(category: FileCategory?, query: String = _uiState.value.fileSearchQuery) {
    val project = _uiState.value.activeProject ?: return
    _uiState.update { it.copy(fileFilterCategory = category, fileSearchQuery = query) }
    if (category == null && query.isBlank()) {
      loadDirectory(_uiState.value.currentRelPath)
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingFiles = true) }
      val entries = engine.listAllFilesByCategory(project.rootDirPath, category, query)
      _uiState.update { it.copy(directoryEntries = entries, isLoadingFiles = false) }
    }
  }

  fun updateCodeSearchQuery(query: String) {
    _uiState.update { it.copy(codeSearchQuery = query) }
    searchJob?.cancel()
    val project = _uiState.value.activeProject ?: return
    if (query.trim().length < 2) {
      _uiState.update { it.copy(codeSearchMatches = emptyList(), isSearchingCode = false) }
      return
    }
    searchJob =
      viewModelScope.launch {
        delay(220)
        _uiState.update { it.copy(isSearchingCode = true) }
        val matches = engine.searchCodeInProject(project.rootDirPath, query)
        _uiState.update { it.copy(codeSearchMatches = matches, isSearchingCode = false) }
      }
  }

  fun openFileEntry(entry: FileEntryItem) {
    if (entry.isDirectory) {
      _uiState.update { it.copy(fileFilterCategory = null, fileSearchQuery = "") }
      loadDirectory(entry.relativePath)
      return
    }
    val project = _uiState.value.activeProject ?: return
    _uiState.update { it.copy(activeViewer = ActiveFileViewer(entry, ViewerContent.Loading)) }

    viewModelScope.launch {
      val content = readFileForViewer(project, entry)
      _uiState.update { state ->
        if (state.activeViewer?.entry?.relativePath == entry.relativePath) {
          state.copy(activeViewer = ActiveFileViewer(entry, content))
        } else state
      }
    }
  }

  fun openFileByRelativePath(relativePath: String) {
    val project = _uiState.value.activeProject ?: return
    val file = File(project.rootDirPath, relativePath)
    if (!file.exists()) return
    val ext = file.extension.lowercase()
    val cat =
      when {
        ext == "java" -> FileCategory.JAVA
        ext == "smali" -> FileCategory.SMALI
        ext == "xml" -> FileCategory.XML
        ext in setOf("png", "jpg", "jpeg", "webp") -> FileCategory.IMAGE
        else -> FileCategory.OTHER
      }
    openFileEntry(
      FileEntryItem(
        name = file.name,
        relativePath = relativePath,
        absolutePath = file.absolutePath,
        isDirectory = false,
        sizeBytes = file.length(),
        childCount = 0,
        category = cat,
      )
    )
  }

  fun closeFileViewer() {
    _uiState.update { it.copy(activeViewer = null) }
  }

  fun exportZip(destUri: Uri) {
    val project = _uiState.value.activeProject ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      try {
        val count = engine.exportProjectAsZip(project, destUri)
        _uiState.update {
          it.copy(
            isExporting = false,
            snackbarMessage = "Berhasil mengekspor $count file ke arsip ZIP.",
          )
        }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(isExporting = false, snackbarMessage = "Gagal ekspor ZIP: ${e.message}")
        }
      }
    }
  }

  fun exportToFolder(treeUri: Uri) {
    val project = _uiState.value.activeProject ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      try {
        val count = engine.exportProjectToFolder(project, treeUri)
        _uiState.update {
          it.copy(
            isExporting = false,
            snackbarMessage = "Berhasil mengekstrak $count file beserta foldernya ke tujuan.",
          )
        }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(isExporting = false, snackbarMessage = "Gagal ekspor folder: ${e.message}")
        }
      }
    }
  }

  fun openGitHubSheet() {
    val project = _uiState.value.activeProject ?: return
    val defaultRepoSlug =
      "dexforge-${project.displayName.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').ifBlank { "apk" }}"
    val savedUser = tokenStore.getUsername()
    _uiState.update { state ->
      val currentGh = state.github
      state.copy(
        github =
          currentGh.copy(
            isSheetOpen = true,
            connectedUsername = savedUser,
            newRepoName = currentGh.newRepoName.ifBlank { defaultRepoSlug },
            newRepoDescription =
              currentGh.newRepoDescription.ifBlank {
                "Decompiled APK ${project.packageName} v${project.versionName}"
              },
            errorMessage = null,
          )
      )
    }
    recalculateUploadEstimate()
    if (savedUser != null && _uiState.value.github.repos.isEmpty()) {
      refreshGitHubRepos()
    }
  }

  fun closeGitHubSheet() {
    _uiState.update { state ->
      state.copy(github = state.github.copy(isSheetOpen = false, errorMessage = null))
    }
  }

  fun connectGitHubToken(rawToken: String) {
    val token = rawToken.trim()
    if (token.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(github = it.github.copy(isConnecting = true, errorMessage = null)) }
      try {
        val user = gitHubClient.verifyToken(token)
        tokenStore.saveToken(token, user.login)
        _uiState.update {
          it.copy(
            github =
              it.github.copy(
                isConnecting = false,
                connectedUsername = user.login,
                errorMessage = null,
              )
          )
        }
        refreshGitHubRepos()
      } catch (e: Exception) {
        _uiState.update {
          it.copy(
            github =
              it.github.copy(
                isConnecting = false,
                errorMessage = "Token tidak valid atau gagal terhubung: ${e.message}",
              )
          )
        }
      }
    }
  }

  fun disconnectGitHub() {
    tokenStore.clear()
    _uiState.update { state ->
      state.copy(
        github =
          state.github.copy(
            connectedUsername = null,
            repos = emptyList(),
            selectedRepo = null,
            uploadResult = null,
            errorMessage = null,
          )
      )
    }
  }

  fun refreshGitHubRepos() {
    val token = tokenStore.getToken() ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(github = it.github.copy(isLoadingRepos = true, errorMessage = null)) }
      try {
        val repos = gitHubClient.listRepositories(token)
        _uiState.update { state ->
          val currentSel = state.github.selectedRepo
          state.copy(
            github =
              state.github.copy(
                isLoadingRepos = false,
                repos = repos,
                selectedRepo = currentSel ?: repos.firstOrNull(),
              )
          )
        }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(
            github =
              it.github.copy(
                isLoadingRepos = false,
                errorMessage = "Gagal memuat repositori: ${e.message}",
              )
          )
        }
      }
    }
  }

  fun selectGitHubRepo(repo: GitHubRepo) {
    _uiState.update { it.copy(github = it.github.copy(selectedRepo = repo, errorMessage = null)) }
  }

  fun setCreateNewRepoMode(enabled: Boolean) {
    _uiState.update { it.copy(github = it.github.copy(createNewRepoMode = enabled, errorMessage = null)) }
  }

  fun updateNewRepoFields(name: String, description: String, isPrivate: Boolean) {
    _uiState.update {
      it.copy(
        github =
          it.github.copy(
            newRepoName = name,
            newRepoDescription = description,
            newRepoPrivate = isPrivate,
            errorMessage = null,
          )
      )
    }
  }

  fun updateGitHubUploadOptions(options: GitHubUploadOptions) {
    _uiState.update { it.copy(github = it.github.copy(uploadOptions = options, errorMessage = null)) }
    recalculateUploadEstimate()
  }

  fun resetGitHubUploadResult() {
    _uiState.update { it.copy(github = it.github.copy(uploadResult = null, errorMessage = null)) }
  }

  fun startGitHubUpload() {
    val project = _uiState.value.activeProject ?: return
    val gh = _uiState.value.github
    val token = tokenStore.getToken()
    if (token.isNullOrBlank()) {
      _uiState.update {
        it.copy(
          github =
            it.github.copy(
              connectedUsername = null,
              errorMessage = "Sesi token GitHub berakhir, silakan hubungkan ulang.",
            )
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          github =
            it.github.copy(
              uploadProgress = GitHubUploadProgress("Menyiapkan repositori...", 0, gh.estimatedFileCount, ""),
              uploadResult = null,
              errorMessage = null,
            )
        )
      }
      try {
        val targetRepo =
          if (gh.createNewRepoMode) {
            gitHubClient.createRepository(
              token = token,
              name = gh.newRepoName.trim(),
              description = gh.newRepoDescription.trim(),
              isPrivate = gh.newRepoPrivate,
            )
          } else {
            gh.selectedRepo ?: error("Pilih repositori tujuan terlebih dahulu.")
          }

        val result =
          gitHubClient.uploadProjectToGitHub(
            token = token,
            repo = targetRepo,
            project = project,
            options = gh.uploadOptions,
          ) { progress ->
            _uiState.update { state ->
              state.copy(github = state.github.copy(uploadProgress = progress))
            }
          }

        _uiState.update { state ->
          val updatedRepos =
            if (gh.createNewRepoMode) listOf(targetRepo) + state.github.repos
            else state.github.repos
          state.copy(
            github =
              state.github.copy(
                repos = updatedRepos,
                selectedRepo = targetRepo,
                createNewRepoMode = false,
                uploadProgress = null,
                uploadResult = result,
                errorMessage = null,
              ),
            snackbarMessage = "Proyek berhasil diunggah ke ${result.repoFullName}!",
          )
        }
      } catch (e: Exception) {
        _uiState.update { state ->
          state.copy(
            github =
              state.github.copy(
                uploadProgress = null,
                errorMessage = "Gagal upload ke GitHub: ${e.message ?: "Kesalahan jaringan"}",
              )
          )
        }
      }
    }
  }

  private fun recalculateUploadEstimate() {
    val project = _uiState.value.activeProject ?: return
    val options = _uiState.value.github.uploadOptions
    viewModelScope.launch(Dispatchers.IO) {
      val candidates = gitHubClient.collectUploadCandidates(project, options)
      val totalBytes = candidates.sumOf { it.sizeBytes }
      _uiState.update { state ->
        state.copy(
          github =
            state.github.copy(
              estimatedFileCount = candidates.size,
              estimatedTotalBytes = totalBytes,
            )
        )
      }
    }
  }

  private fun loadManifestText(project: DecompiledProject) {
    viewModelScope.launch(Dispatchers.IO) {
      val manifestFile = File(project.rootDirPath, "AndroidManifest.xml")
      val text =
        if (manifestFile.exists()) manifestFile.readText(StandardCharsets.UTF_8)
        else "<!-- AndroidManifest.xml tidak tersedia -->"
      _uiState.update { it.copy(manifestText = text) }
    }
  }

  private suspend fun readFileForViewer(
    project: DecompiledProject,
    entry: FileEntryItem,
  ): ViewerContent =
    withContext(Dispatchers.IO) {
      try {
        val file = File(entry.absolutePath)
        if (!file.exists()) return@withContext ViewerContent.Error("File tidak ditemukan.")
        val ext = file.extension.lowercase()
        if (ext in setOf("png", "jpg", "jpeg", "webp", "gif")) {
          return@withContext ViewerContent.ImageAsset(file.absolutePath)
        }
        val textExts =
          setOf("java", "smali", "xml", "json", "txt", "pro", "properties", "mf", "sf", "cfg", "html")
        if (ext in textExts || isMostlyText(file)) {
          val maxBytes = 400_000
          val rawBytes =
            file.inputStream().use { inp ->
              val buf = ByteArray(maxBytes)
              val read = inp.read(buf)
              if (read <= 0) ByteArray(0) else buf.copyOf(read)
            }
          val text = String(rawBytes, StandardCharsets.UTF_8)
          val truncated = file.length() > maxBytes
          val lines = text.count { it == '\n' } + 1

          var siblingPath: String? = null
          var siblingLabel: String? = null
          if (entry.relativePath.startsWith("sources/") && ext == "java") {
            val candidate = "smali/" + entry.relativePath.removePrefix("sources/").removeSuffix(".java") + ".smali"
            if (File(project.rootDirPath, candidate).exists()) {
              siblingPath = candidate
              siblingLabel = "Lihat Smali"
            }
          } else if (entry.relativePath.startsWith("smali/") && ext == "smali") {
            val candidate = "sources/" + entry.relativePath.removePrefix("smali/").removeSuffix(".smali") + ".java"
            if (File(project.rootDirPath, candidate).exists()) {
              siblingPath = candidate
              siblingLabel = "Lihat Java"
            }
          }

          return@withContext ViewerContent.TextCode(
            text = text,
            totalLines = lines,
            isTruncated = truncated,
            siblingRelativePath = siblingPath,
            siblingLabel = siblingLabel,
          )
        }

        // Binary Hex Dump (first 8 KB)
        val dumpBytes =
          file.inputStream().use { inp ->
            val buf = ByteArray(8192)
            val read = inp.read(buf)
            if (read <= 0) ByteArray(0) else buf.copyOf(read)
          }
        return@withContext ViewerContent.BinaryHex(
          hexDump = formatHexDump(dumpBytes),
          totalBytes = file.length(),
        )
      } catch (e: Exception) {
        ViewerContent.Error(e.message ?: "Gagal membaca file.")
      }
    }

  private fun isMostlyText(file: File): Boolean {
    val sample =
      file.inputStream().use { inp ->
        val buf = ByteArray(512)
        val n = inp.read(buf)
        if (n <= 0) return true
        buf.copyOf(n)
      }
    var bad = 0
    for (b in sample) {
      val c = b.toInt() and 0xFF
      if (c == 0) return false
      if (c < 9 || (c in 14..31)) bad++
    }
    return bad < sample.size / 10
  }

  private fun formatHexDump(bytes: ByteArray): String {
    val sb = StringBuilder(bytes.size * 4)
    var offset = 0
    while (offset < bytes.size) {
      sb.append(String.format("%08X  ", offset))
      val lineEnd = (offset + 16).coerceAtMost(bytes.size)
      for (i in offset until offset + 16) {
        if (i < lineEnd) sb.append(String.format("%02X ", bytes[i].toInt() and 0xFF))
        else sb.append("   ")
        if (i == offset + 7) sb.append(' ')
      }
      sb.append(" |")
      for (i in offset until lineEnd) {
        val c = bytes[i].toInt() and 0xFF
        sb.append(if (c in 32..126) c.toChar() else '.')
      }
      sb.append("|\n")
      offset += 16
    }
    return sb.toString()
  }

  private fun resolveFileName(uri: Uri): String {
    val cr = getApplication<Application>().contentResolver
    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) {
          val n = cursor.getString(idx)
          if (!n.isNullOrBlank()) return n
        }
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "paket.apk" } ?: "paket.apk"
  }
}
