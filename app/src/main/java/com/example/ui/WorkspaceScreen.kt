package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.decompiler.CodeSearchMatch
import com.example.decompiler.DecompiledProject
import com.example.decompiler.FileCategory
import com.example.decompiler.FileEntryItem
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSyntaxPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
  uiState: DecompilerUiState,
  project: DecompiledProject,
  onBackHome: () -> Unit,
  onSelectTab: (WorkspaceTab) -> Unit,
  onNavigateFolder: (String) -> Unit,
  onNavigateUpFolder: () -> Boolean,
  onSetFileFilter: (FileCategory?, String) -> Unit,
  onOpenFile: (FileEntryItem) -> Unit,
  onJumpToPath: (String) -> Unit,
  onSearchCode: (String) -> Unit,
  onOpenSearchMatch: (String) -> Unit,
  onExportZip: () -> Unit,
  onExportFolder: () -> Unit,
  onUploadGitHub: () -> Unit,
  onNotifyCopied: () -> Unit,
) {
  BackHandler {
    if (uiState.activeTab == WorkspaceTab.EXPLORER &&
      uiState.fileFilterCategory == null &&
      uiState.fileSearchQuery.isBlank() &&
      onNavigateUpFolder()
    ) {
      return@BackHandler
    }
    onBackHome()
  }

  val navItems =
    listOf(
      Triple(WorkspaceTab.OVERVIEW, stringResource(R.string.tab_overview), Icons.Filled.Dashboard),
      Triple(WorkspaceTab.EXPLORER, stringResource(R.string.tab_explorer), Icons.Filled.FolderOpen),
      Triple(WorkspaceTab.SEARCH, stringResource(R.string.tab_search), Icons.Filled.Search),
      Triple(WorkspaceTab.MANIFEST, stringResource(R.string.tab_manifest), Icons.Filled.Description),
    )

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      topBar = {
        Column {
          TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            navigationIcon = {
              IconButton(
                onClick = onBackHome,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("workspace_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = stringResource(R.string.cd_back),
                )
              }
            },
            title = {
              Column {
                Text(
                  text = project.displayName,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = project.packageName,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            },
            actions = {
              IconButton(
                onClick = onExportZip,
                enabled = !uiState.isExporting,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("export_zip_button"),
              ) {
                Icon(Icons.Filled.Archive, contentDescription = stringResource(R.string.action_export_zip))
              }
              IconButton(
                onClick = onExportFolder,
                enabled = !uiState.isExporting,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("export_folder_button"),
              ) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = stringResource(R.string.action_export_folder))
              }
              FilledTonalButton(
                onClick = onUploadGitHub,
                enabled = !uiState.isExporting,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.padding(end = 8.dp).testTag("github_upload_button"),
              ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("GitHub", style = MaterialTheme.typography.labelMedium)
              }
            },
          )
          if (uiState.isExporting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
          ) {
            navItems.forEach { (tab, label, icon) ->
              NavigationBarItem(
                selected = uiState.activeTab == tab,
                onClick = { onSelectTab(tab) },
                icon = { Icon(icon, contentDescription = label) },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxHeight(),
          ) {
            Spacer(modifier = Modifier.height(8.dp))
            navItems.forEach { (tab, label, icon) ->
              NavigationRailItem(
                selected = uiState.activeTab == tab,
                onClick = { onSelectTab(tab) },
                icon = { Icon(icon, contentDescription = label) },
                label = { Text(label) },
                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          when (uiState.activeTab) {
            WorkspaceTab.OVERVIEW ->
              OverviewTab(
                project = project,
                onJumpToPath = onJumpToPath,
                onOpenManifest = { onSelectTab(WorkspaceTab.MANIFEST) },
                onExportZip = onExportZip,
                onExportFolder = onExportFolder,
                onUploadGitHub = onUploadGitHub,
              )
            WorkspaceTab.EXPLORER ->
              ExplorerTab(
                currentRelPath = uiState.currentRelPath,
                entries = uiState.directoryEntries,
                filterCategory = uiState.fileFilterCategory,
                searchQuery = uiState.fileSearchQuery,
                isLoading = uiState.isLoadingFiles,
                onNavigateFolder = onNavigateFolder,
                onSetFilter = onSetFileFilter,
                onOpenFile = onOpenFile,
              )
            WorkspaceTab.SEARCH ->
              SearchCodeTab(
                query = uiState.codeSearchQuery,
                matches = uiState.codeSearchMatches,
                isSearching = uiState.isSearchingCode,
                onQueryChange = onSearchCode,
                onOpenMatch = onOpenSearchMatch,
              )
            WorkspaceTab.MANIFEST ->
              ManifestTab(
                manifestText = uiState.manifestText,
                onNotifyCopied = onNotifyCopied,
              )
          }
        }
      }
    }
  }
}

@Composable
private fun OverviewTab(
  project: DecompiledProject,
  onJumpToPath: (String) -> Unit,
  onOpenManifest: () -> Unit,
  onExportZip: () -> Unit,
  onExportFolder: () -> Unit,
  onUploadGitHub: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onUploadGitHub),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector = Icons.Filled.CloudUpload,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(26.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text("Simpan Langsung ke GitHub", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
              Text(
                "Push seluruh folder kode, XML & resource dalam satu commit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          FilledTonalButton(onClick = onUploadGitHub, shape = RoundedCornerShape(10.dp)) {
            Text("Upload")
          }
        }
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatBox("Total File", "${project.stats.totalFiles}", "${project.stats.totalFolders} folder", Modifier.weight(1f))
        StatBox("Kelas Java", "${project.stats.javaClassesCount}", "${project.stats.methodsCount} metode", Modifier.weight(1f))
      }
    }
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatBox("File XML", "${project.stats.xmlFilesCount}", "${project.stats.resourceFilesCount} res aset", Modifier.weight(1f))
        StatBox("File DEX", "${project.stats.dexFilesCount}", "${project.stats.durationMs} ms proses", Modifier.weight(1f))
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
          onClick = onExportZip,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Ekspor ZIP", maxLines = 1)
        }
        FilledTonalButton(
          onClick = onExportFolder,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Ekspor Folder", maxLines = 1)
        }
      }
    }

    item {
      Text(
        text = "Akses Cepat Struktur Hasil Ekstraksi",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickShortcutCard("sources/", "Java Code", Icons.Filled.Code, Modifier.weight(1f)) {
          onJumpToPath("sources")
        }
        QuickShortcutCard("smali/", "Bytecode", Icons.Filled.Memory, Modifier.weight(1f)) {
          onJumpToPath("smali")
        }
        QuickShortcutCard("res/", "Resources", Icons.Filled.Image, Modifier.weight(1f)) {
          onJumpToPath("res")
        }
        QuickShortcutCard("Manifest", "XML", Icons.Filled.Description, Modifier.weight(1f)) {
          onOpenManifest()
        }
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Informasi Paket APK", style = MaterialTheme.typography.titleSmall)
          InfoRow("File Sumber", project.sourceFileName)
          InfoRow("Package ID", project.packageName)
          InfoRow("Versi", "${project.versionName} (code ${project.versionCode})")
          InfoRow("SDK", "minSdk ${project.minSdk} • targetSdk ${project.targetSdk}")
          InfoRow("Ukuran APK", formatByteSize(project.apkSizeBytes))
          InfoRow("Native ABI", if (project.nativeAbis.isEmpty()) "Pure Dalvik/ART" else project.nativeAbis.joinToString(", "))
          InfoRow("Sertifikat", if (project.signatureFiles.isEmpty()) "Tidak terdeteksi" else project.signatureFiles.joinToString(", "))
          InfoRow("Diekstrak", formatTimestamp(project.createdAtEpochMs))
        }
      }
    }

    if (project.permissions.isNotEmpty()) {
      item {
        ExpandableListCard(
          title = "Izin Aplikasi (${project.permissions.size})",
          icon = Icons.Filled.Security,
          items = project.permissions,
        )
      }
    }

    if (project.activities.isNotEmpty()) {
      item {
        ExpandableListCard(
          title = "Activities (${project.activities.size})",
          icon = Icons.Filled.Code,
          items = project.activities,
        )
      }
    }

    if (project.services.isNotEmpty() || project.receivers.isNotEmpty() || project.providers.isNotEmpty()) {
      item {
        ExpandableListCard(
          title = "Services, Receivers & Providers",
          icon = Icons.Filled.Memory,
          items = project.services.map { "[Service] $it" } +
            project.receivers.map { "[Receiver] $it" } +
            project.providers.map { "[Provider] $it" },
        )
      }
    }
  }
}

@Composable
private fun StatBox(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
  Card(
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        value,
        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFamily),
        color = MaterialTheme.colorScheme.primary,
      )
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun QuickShortcutCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
  ) {
    Column(
      modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.height(6.dp))
      Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
    Text(
      value,
      style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun ExpandableListCard(title: String, icon: ImageVector, items: List<String>) {
  Card(
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
      }
      Spacer(modifier = Modifier.height(4.dp))
      items.take(25).forEach { entry ->
        Text(
          text = entry,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (items.size > 25) {
        Text(
          text = "... dan ${items.size - 25} lainnya di AndroidManifest.xml",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun ExplorerTab(
  currentRelPath: String,
  entries: List<FileEntryItem>,
  filterCategory: FileCategory?,
  searchQuery: String,
  isLoading: Boolean,
  onNavigateFolder: (String) -> Unit,
  onSetFilter: (FileCategory?, String) -> Unit,
  onOpenFile: (FileEntryItem) -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    // Search & filter controls
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { onSetFilter(filterCategory, it) },
        placeholder = { Text(stringResource(R.string.search_files_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("explorer_search_input"),
      )

      val filterOptions =
        listOf(
          null to "Semua",
          FileCategory.JAVA to "Java",
          FileCategory.SMALI to "Smali",
          FileCategory.XML to "XML",
          FileCategory.IMAGE to "Gambar",
          FileCategory.NATIVE_LIB to "Native .so",
          FileCategory.DEX to "DEX",
        )
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(filterOptions) { (cat, label) ->
          FilterChip(
            selected = filterCategory == cat,
            onClick = { onSetFilter(cat, searchQuery) },
            label = { Text(label) },
          )
        }
      }

      // Breadcrumbs when browsing folders
      if (filterCategory == null && searchQuery.isBlank()) {
        val segments = if (currentRelPath.isBlank()) emptyList() else currentRelPath.split('/')
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          BreadcrumbChip(label = "root", icon = Icons.Filled.Home, isCurrent = segments.isEmpty()) {
            onNavigateFolder("")
          }
          segments.forEachIndexed { idx, seg ->
            val pathSoFar = segments.take(idx + 1).joinToString("/")
            Text("/", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BreadcrumbChip(label = seg, icon = null, isCurrent = idx == segments.lastIndex) {
              onNavigateFolder(pathSoFar)
            }
          }
        }
      }
    }

    if (isLoading) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
    }

    if (!isLoading && entries.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
          text = "Tidak ada file atau folder yang cocok.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(entries, key = { it.relativePath }) { entry ->
          FileEntryRow(
            entry = entry,
            showFullRelPath = filterCategory != null || searchQuery.isNotBlank(),
            onClick = { onOpenFile(entry) },
          )
        }
      }
    }
  }
}

@Composable
private fun BreadcrumbChip(
  label: String,
  icon: ImageVector?,
  isCurrent: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun FileEntryRow(
  entry: FileEntryItem,
  showFullRelPath: Boolean,
  onClick: () -> Unit,
) {
  val icon =
    when {
      entry.isDirectory -> Icons.Filled.Folder
      entry.category == FileCategory.JAVA || entry.category == FileCategory.SMALI -> Icons.Filled.Code
      entry.category == FileCategory.XML -> Icons.Filled.Description
      entry.category == FileCategory.IMAGE -> Icons.Filled.Image
      else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
  val iconTint =
    when {
      entry.isDirectory -> MaterialTheme.colorScheme.tertiary
      entry.category == FileCategory.JAVA -> MaterialTheme.colorScheme.primary
      entry.category == FileCategory.SMALI -> MaterialTheme.colorScheme.secondary
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .testTag("file_row_${entry.name}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = if (entry.isDirectory) stringResource(R.string.cd_folder_icon) else stringResource(R.string.cd_file_icon),
        tint = iconTint,
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.name,
          style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (showFullRelPath) {
          Text(
            text = entry.relativePath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      if (entry.isDirectory) {
        Text(
          text = "${entry.childCount} item",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Column(horizontalAlignment = Alignment.End) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Text(
              text = categoryBadgeLabel(entry.category),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = formatByteSize(entry.sizeBytes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun SearchCodeTab(
  query: String,
  matches: List<CodeSearchMatch>,
  isSearching: Boolean,
  onQueryChange: (String) -> Unit,
  onOpenMatch: (String) -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
    OutlinedTextField(
      value = query,
      onValueChange = onQueryChange,
      placeholder = { Text(stringResource(R.string.search_code_hint)) },
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth().testTag("global_code_search_input"),
    )
    Spacer(modifier = Modifier.height(10.dp))
    if (isSearching) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
      Spacer(modifier = Modifier.height(8.dp))
    }

    if (query.trim().length < 2) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
          text = "Ketik minimal 2 karakter untuk mencari di seluruh file Java, Smali, dan XML.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else if (!isSearching && matches.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
          text = "Tidak ditemukan kecocokan untuk \"$query\".",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(matches) { match ->
          Card(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onOpenMatch(match.relativePath) },
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = match.relativePath,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = "L${match.lineNumber}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                )
              }
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = match.linePreview,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ManifestTab(
  manifestText: String,
  onNotifyCopied: () -> Unit,
) {
  val clipboard = LocalClipboardManager.current
  val palette = LocalSyntaxPalette.current
  val highlighted = remember(manifestText, palette) {
    SyntaxHighlighter.highlight(manifestText, FileCategory.XML, palette)
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "AndroidManifest.xml (Decoded)",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
      FilledTonalButton(
        onClick = {
          clipboard.setText(AnnotatedString(manifestText))
          onNotifyCopied()
        },
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_copy_code), style = MaterialTheme.typography.labelMedium)
      }
    }

    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .verticalScroll(rememberScrollState())
          .horizontalScroll(rememberScrollState())
          .padding(14.dp)
    ) {
      Text(
        text = highlighted,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily, lineHeight = 19.sp),
      )
    }
  }
}
