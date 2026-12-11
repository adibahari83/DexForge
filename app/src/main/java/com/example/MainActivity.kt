package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DecompilerViewModel
import com.example.ui.FileViewerScreen
import com.example.ui.GitHubUploadSheet
import com.example.ui.HomeScreen
import com.example.ui.WorkspaceScreen
import com.example.ui.theme.DexForgeTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val vm: DecompilerViewModel = viewModel()
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      val snackbarHostState = remember { SnackbarHostState() }
      val scope = rememberCoroutineScope()

      val apkPickerLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
          if (uri != null) {
            vm.decompilePickedApk(uri)
          }
        }

      val exportZipLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.CreateDocument("application/zip"),
        ) { uri ->
          if (uri != null) {
            vm.exportZip(uri)
          }
        }

      val exportFolderLauncher =
        rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
          if (uri != null) {
            vm.exportToFolder(uri)
          }
        }

      LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
          snackbarHostState.showSnackbar(msg)
          vm.clearSnackbar()
        }
      }

      DexForgeTheme(darkTheme = uiState.forceDarkTheme ?: true) {
        Scaffold(
          modifier = Modifier.fillMaxSize(),
          snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
          val activeViewer = uiState.activeViewer
          val activeProject = uiState.activeProject

          when {
            activeViewer != null -> {
              FileViewerScreen(
                viewer = activeViewer,
                onClose = { vm.closeFileViewer() },
                onOpenSibling = { relPath -> vm.openFileByRelativePath(relPath) },
                onNotifyCopied = {
                  scope.launch { snackbarHostState.showSnackbar("Kode disalin ke clipboard.") }
                },
              )
            }
            activeProject != null -> {
              WorkspaceScreen(
                uiState = uiState,
                project = activeProject,
                onBackHome = { vm.closeProject() },
                onSelectTab = { vm.selectTab(it) },
                onNavigateFolder = { vm.loadDirectory(it) },
                onNavigateUpFolder = { vm.navigateUpFolder() },
                onSetFileFilter = { cat, q -> vm.setFileFilter(cat, q) },
                onOpenFile = { vm.openFileEntry(it) },
                onJumpToPath = { vm.jumpToPath(it) },
                onSearchCode = { vm.updateCodeSearchQuery(it) },
                onOpenSearchMatch = { relPath -> vm.openFileByRelativePath(relPath) },
                onExportZip = {
                  val cleanName =
                    activeProject.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                  exportZipLauncher.launch("${cleanName}_decompiled.zip")
                },
                onExportFolder = {
                  exportFolderLauncher.launch(null)
                },
                onUploadGitHub = {
                  vm.openGitHubSheet()
                },
                onNotifyCopied = {
                  scope.launch { snackbarHostState.showSnackbar("AndroidManifest.xml disalin ke clipboard.") }
                },
              )
            }
            else -> {
              HomeScreen(
                uiState = uiState,
                onPickApk = {
                  apkPickerLauncher.launch(
                    arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")
                  )
                },
                onDemoSelfApk = { vm.decompileSelfApk() },
                onOpenProject = { vm.openProject(it) },
                onDeleteProject = { vm.deleteProject(it) },
                onToggleTheme = { vm.toggleTheme() },
                modifier = Modifier.padding(innerPadding),
              )
            }
          }

          if (uiState.github.isSheetOpen) {
            GitHubUploadSheet(
              ghState = uiState.github,
              onDismiss = { vm.closeGitHubSheet() },
              onConnectToken = { vm.connectGitHubToken(it) },
              onDisconnect = { vm.disconnectGitHub() },
              onRefreshRepos = { vm.refreshGitHubRepos() },
              onSelectRepo = { vm.selectGitHubRepo(it) },
              onSetCreateMode = { vm.setCreateNewRepoMode(it) },
              onUpdateNewRepo = { name, desc, priv -> vm.updateNewRepoFields(name, desc, priv) },
              onUpdateOptions = { vm.updateGitHubUploadOptions(it) },
              onStartUpload = { vm.startGitHubUpload() },
              onResetResult = { vm.resetGitHubUploadResult() },
              onNotifyCopied = {
                scope.launch { snackbarHostState.showSnackbar("URL repositori disalin ke clipboard.") }
              },
            )
          }
        }
      }
    }
  }
}
