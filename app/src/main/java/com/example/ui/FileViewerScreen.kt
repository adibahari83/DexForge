package com.example.ui

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSyntaxPalette
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerScreen(
  viewer: ActiveFileViewer,
  onClose: () -> Unit,
  onOpenSibling: (String) -> Unit,
  onNotifyCopied: () -> Unit,
) {
  BackHandler { onClose() }

  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  var fontSizeSp by remember { mutableFloatStateOf(12.5f) }
  var wordWrap by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      Column {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
          navigationIcon = {
            IconButton(
              onClick = onClose,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_back_button"),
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
                text = viewer.entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = viewer.entry.relativePath,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            if (viewer.content is ViewerContent.TextCode) {
              IconButton(onClick = { wordWrap = !wordWrap }) {
                Icon(
                  imageVector = Icons.Filled.WrapText,
                  contentDescription = "Word wrap",
                  tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(9.5f) }) {
                Icon(Icons.Filled.ZoomOut, contentDescription = "Perkecil teks")
              }
              IconButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(20f) }) {
                Icon(Icons.Filled.ZoomIn, contentDescription = "Perbesar teks")
              }
              IconButton(
                onClick = {
                  clipboard.setText(AnnotatedString(viewer.content.text))
                  onNotifyCopied()
                },
                modifier = Modifier.testTag("viewer_copy_button"),
              ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_copy_code))
              }
            }
            IconButton(
              onClick = {
                val file = File(viewer.entry.absolutePath)
                if (file.exists()) {
                  val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                  val shareIntent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "*/*"
                      putExtra(Intent.EXTRA_STREAM, uri)
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  context.startActivity(Intent.createChooser(shareIntent, viewer.entry.name))
                }
              },
              modifier = Modifier.testTag("viewer_share_button"),
            ) {
              Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share_file))
            }
          },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
      }
    }
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .background(MaterialTheme.colorScheme.background)
    ) {
      when (val content = viewer.content) {
        ViewerContent.Loading -> {
          CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        is ViewerContent.Error -> {
          Text(
            text = content.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
          )
        }

        is ViewerContent.ImageAsset -> {
          ImageAssetPreview(filePath = content.filePath)
        }

        is ViewerContent.BinaryHex -> {
          Column(modifier = Modifier.fillMaxSize()) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "Binary Hex Dump (8 KB pertama dari ${formatByteSize(content.totalBytes)})",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
              )
            }
            Box(
              modifier =
                Modifier.fillMaxSize()
                  .verticalScroll(rememberScrollState())
                  .horizontalScroll(rememberScrollState())
                  .padding(14.dp)
            ) {
              Text(
                text = content.hexDump,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = fontSizeSp.sp),
              )
            }
          }
        }

        is ViewerContent.TextCode -> {
          Column(modifier = Modifier.fillMaxSize()) {
            Row(
              modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 14.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${content.totalLines} baris • ${formatByteSize(viewer.entry.sizeBytes)}" +
                  if (content.isTruncated) " (pratinjau 400 KB)" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (content.siblingRelativePath != null && content.siblingLabel != null) {
                AssistChip(
                  onClick = { onOpenSibling(content.siblingRelativePath) },
                  label = { Text(content.siblingLabel, style = MaterialTheme.typography.labelSmall) },
                  leadingIcon = {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                  },
                )
              }
            }

            val palette = LocalSyntaxPalette.current
            val lines = remember(content.text) { content.text.lines() }
            val hScroll = rememberScrollState()

            LazyColumn(
              modifier =
                Modifier.fillMaxSize()
                  .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                  .padding(vertical = 8.dp),
            ) {
              itemsIndexed(lines) { idx, rawLine ->
                val highlightedLine =
                  remember(rawLine, viewer.entry.category, palette) {
                    SyntaxHighlighter.highlight(rawLine, viewer.entry.category, palette)
                  }
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)) {
                  Text(
                    text = String.format("%4d", idx + 1),
                    style =
                      MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 6f).sp,
                      ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.width(42.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = highlightedLine,
                    softWrap = wordWrap,
                    style =
                      MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 6f).sp,
                      ),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ImageAssetPreview(filePath: String) {
  val bitmapState by produceState<ImageBitmap?>(initialValue = null, key1 = filePath) {
    value =
      withContext(Dispatchers.IO) {
        BitmapFactory.decodeFile(filePath)?.asImageBitmap()
      }
  }

  val checkerLight = MaterialTheme.colorScheme.surfaceVariant
  val checkerDark = MaterialTheme.colorScheme.surface

  Column(
    modifier = Modifier.fillMaxSize().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    val bmp = bitmapState
    if (bmp == null) {
      CircularProgressIndicator()
    } else {
      Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
          Canvas(modifier = Modifier.matchParentSize()) {
            val step = 18.dp.toPx()
            val cols = (size.width / step).toInt() + 1
            val rows = (size.height / step).toInt() + 1
            for (r in 0 until rows) {
              for (c in 0 until cols) {
                val color = if ((r + c) % 2 == 0) checkerLight else checkerDark
                drawRect(
                  color = color,
                  topLeft = Offset(c * step, r * step),
                  size = Size(step, step),
                )
              }
            }
          }
          Image(
            bitmap = bmp,
            contentDescription = "Pratinjau gambar aset",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
          )
        }
      }
      Text(
        text = "${bmp.width} x ${bmp.height} px",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
      )
    }
  }
}
