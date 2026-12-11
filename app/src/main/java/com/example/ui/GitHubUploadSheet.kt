package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.github.GitHubRepo
import com.example.github.GitHubUploadOptions
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubUploadSheet(
  ghState: GitHubUiState,
  onDismiss: () -> Unit,
  onConnectToken: (String) -> Unit,
  onDisconnect: () -> Unit,
  onRefreshRepos: () -> Unit,
  onSelectRepo: (GitHubRepo) -> Unit,
  onSetCreateMode: (Boolean) -> Unit,
  onUpdateNewRepo: (String, String, Boolean) -> Unit,
  onUpdateOptions: (GitHubUploadOptions) -> Unit,
  onStartUpload: () -> Unit,
  onResetResult: () -> Unit,
  onNotifyCopied: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current

  ModalBottomSheet(
    onDismissRequest = {
      if (ghState.uploadProgress == null) onDismiss()
    },
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(38.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Filled.CloudUpload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text =
              if (ghState.connectedUsername == null) stringResource(R.string.github_connect_title)
              else stringResource(R.string.github_upload_title),
            style = MaterialTheme.typography.titleMedium,
          )
        }

        if (ghState.connectedUsername != null && ghState.uploadProgress == null) {
          TextButton(onClick = onDisconnect, modifier = Modifier.testTag("github_disconnect_button")) {
            Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Putuskan")
          }
        }
      }

      if (ghState.errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = ghState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      when {
        ghState.uploadResult != null -> {
          val res = ghState.uploadResult
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Berhasil Disimpan ke GitHub!", style = MaterialTheme.typography.titleSmall)
              }
              Text(
                text = "${res.repoFullName} (${res.branch})",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "${res.uploadedFilesCount} file diunggah • Commit ${res.commitSha.take(7)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(res.htmlUrl))
                    context.startActivity(intent)
                  },
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("github_open_browser_button"),
                ) {
                  Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(stringResource(R.string.github_open_repo))
                }
                OutlinedButton(
                  onClick = {
                    clipboard.setText(AnnotatedString(res.htmlUrl))
                    onNotifyCopied()
                  },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Filled.ContentCopy, contentDescription = "Salin URL", modifier = Modifier.size(16.dp))
                }
              }
              TextButton(onClick = onResetResult, modifier = Modifier.align(Alignment.End)) {
                Text("Upload Ulang / Repo Lain")
              }
            }
          }
        }

        ghState.uploadProgress != null -> {
          val prog = ghState.uploadProgress
          val ratio =
            if (prog.totalFiles > 0) prog.completedFiles.toFloat() / prog.totalFiles.toFloat()
            else 0f
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().testTag("github_upload_progress_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(prog.phase, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
              LinearProgressIndicator(
                progress = { ratio.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
              )
              if (prog.currentFile.isNotEmpty()) {
                Text(
                  text = prog.currentFile,
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        ghState.connectedUsername == null -> {
          GitHubTokenConnectSection(
            isConnecting = ghState.isConnecting,
            onConnect = onConnectToken,
            onOpenTokenPage = {
              val url = "https://github.com/settings/tokens/new?scopes=repo&description=DexForge"
              context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            },
          )
        }

        else -> {
          GitHubUploadConfigSection(
            ghState = ghState,
            onRefreshRepos = onRefreshRepos,
            onSelectRepo = onSelectRepo,
            onSetCreateMode = onSetCreateMode,
            onUpdateNewRepo = onUpdateNewRepo,
            onUpdateOptions = onUpdateOptions,
            onStartUpload = onStartUpload,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
private fun GitHubTokenConnectSection(
  isConnecting: Boolean,
  onConnect: (String) -> Unit,
  onOpenTokenPage: () -> Unit,
) {
  var tokenInput by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      text =
        "Masukkan Personal Access Token (classic/fine-grained dengan izin repo) agar DexForge dapat membuat repositori dan mengunggah folder hasil dekompilasi secara langsung. Token dienkripsi menggunakan Android Keystore.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedButton(
      onClick = onOpenTokenPage,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
    ) {
      Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("Buat Token GitHub (scope: repo)")
    }

    OutlinedTextField(
      value = tokenInput,
      onValueChange = { tokenInput = it },
      label = { Text(stringResource(R.string.github_token_hint)) },
      leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
      trailingIcon = {
        IconButton(onClick = { showToken = !showToken }) {
          Icon(
            imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (showToken) "Sembunyikan token" else "Tampilkan token",
          )
        }
      },
      visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth().testTag("github_token_input"),
    )

    Button(
      onClick = { onConnect(tokenInput) },
      enabled = tokenInput.trim().isNotEmpty() && !isConnecting,
      shape = RoundedCornerShape(12.dp),
      contentPadding = PaddingValues(vertical = 14.dp),
      modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("github_connect_button"),
    ) {
      if (isConnecting) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        Spacer(modifier = Modifier.width(8.dp))
      }
      Text(if (isConnecting) "Memverifikasi..." else "Hubungkan Akun GitHub")
    }
  }
}

@Composable
private fun GitHubUploadConfigSection(
  ghState: GitHubUiState,
  onRefreshRepos: () -> Unit,
  onSelectRepo: (GitHubRepo) -> Unit,
  onSetCreateMode: (Boolean) -> Unit,
  onUpdateNewRepo: (String, String, Boolean) -> Unit,
  onUpdateOptions: (GitHubUploadOptions) -> Unit,
  onStartUpload: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Terhubung sebagai @${ghState.connectedUsername}",
          style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text = "${ghState.estimatedFileCount} file (${formatByteSize(ghState.estimatedTotalBytes)})",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = ghState.createNewRepoMode,
        onClick = { onSetCreateMode(true) },
        label = { Text("Buat Repo Baru") },
      )
      FilterChip(
        selected = !ghState.createNewRepoMode,
        onClick = { onSetCreateMode(false) },
        label = { Text("Pilih Repo yang Ada") },
      )
    }

    if (ghState.createNewRepoMode) {
      OutlinedTextField(
        value = ghState.newRepoName,
        onValueChange = { onUpdateNewRepo(it, ghState.newRepoDescription, ghState.newRepoPrivate) },
        label = { Text("Nama Repositori Baru") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("github_new_repo_name"),
      )
      OutlinedTextField(
        value = ghState.newRepoDescription,
        onValueChange = { onUpdateNewRepo(ghState.newRepoName, it, ghState.newRepoPrivate) },
        label = { Text("Deskripsi (opsional)") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text("Repositori Privat", style = MaterialTheme.typography.bodyMedium)
          Text("Hanya akun Anda yang dapat melihat kode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
          checked = ghState.newRepoPrivate,
          onCheckedChange = { onUpdateNewRepo(ghState.newRepoName, ghState.newRepoDescription, it) },
        )
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Daftar Repositori", style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = onRefreshRepos, enabled = !ghState.isLoadingRepos) {
          Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang repositori")
        }
      }
      if (ghState.isLoadingRepos) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
      }
      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 170.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(ghState.repos, key = { it.id }) { repo ->
          val selected = ghState.selectedRepo?.id == repo.id
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectRepo(repo) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (repo.isPrivate) Icons.Filled.Lock else Icons.Filled.Public,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = repo.fullName,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = repo.defaultBranch,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    OutlinedTextField(
      value = ghState.uploadOptions.targetSubfolder,
      onValueChange = { onUpdateOptions(ghState.uploadOptions.copy(targetSubfolder = it)) },
      label = { Text("Subfolder di Repo (kosongkan = root)") },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
      value = ghState.uploadOptions.commitMessage,
      onValueChange = { onUpdateOptions(ghState.uploadOptions.copy(commitMessage = it)) },
      label = { Text("Pesan Commit (opsional)") },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth(),
    )

    Text("Folder & File yang Disertakan:", style = MaterialTheme.typography.labelLarge)
    Column {
      ScopeCheckboxRow("Kode Java (sources/)", ghState.uploadOptions.includeJavaSources) {
        onUpdateOptions(ghState.uploadOptions.copy(includeJavaSources = it))
      }
      ScopeCheckboxRow("Manifest, XML, Res & Assets", ghState.uploadOptions.includeResourcesAndAssets) {
        onUpdateOptions(ghState.uploadOptions.copy(includeResourcesAndAssets = it))
      }
      ScopeCheckboxRow("Smali Bytecode (smali/)", ghState.uploadOptions.includeSmali) {
        onUpdateOptions(ghState.uploadOptions.copy(includeSmali = it))
      }
      ScopeCheckboxRow("Biner DEX & ARSC Asli (original/)", ghState.uploadOptions.includeOriginalBinaries) {
        onUpdateOptions(ghState.uploadOptions.copy(includeOriginalBinaries = it))
      }
    }

    val canUpload =
      ghState.estimatedFileCount > 0 &&
        if (ghState.createNewRepoMode) ghState.newRepoName.trim().isNotEmpty()
        else ghState.selectedRepo != null

    Button(
      onClick = onStartUpload,
      enabled = canUpload,
      shape = RoundedCornerShape(12.dp),
      contentPadding = PaddingValues(vertical = 14.dp),
      modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("github_start_upload_button"),
    ) {
      Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("Upload ${ghState.estimatedFileCount} File ke GitHub")
    }
  }
}

@Composable
private fun ScopeCheckboxRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    Text(text = label, style = MaterialTheme.typography.bodyMedium)
  }
}
