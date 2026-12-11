package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.decompiler.ApkDecompilerEngine
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("DexForge", appName)
  }

  @Test
  fun `engine extracts and decompiles apk into folder tree`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val engine = ApkDecompilerEngine(context)

    val tempApk = File(context.cacheDir, "sample_test.apk")
    ZipOutputStream(FileOutputStream(tempApk)).use { zos ->
      zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
      zos.write(
        """<?xml version="1.0" encoding="utf-8"?><manifest package="com.test.app" android:versionName="1.2" android:versionCode="5"><application android:label="TestApp" /></manifest>"""
          .toByteArray(StandardCharsets.UTF_8)
      )
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("assets/info.json"))
      zos.write("""{"hello":"world"}""".toByteArray(StandardCharsets.UTF_8))
      zos.closeEntry()
    }

    val project = engine.decompileApkFile(tempApk, "sample_test.apk") {}
    assertEquals("com.test.app", project.packageName)
    assertEquals("TestApp", project.displayName)
    assertEquals("1.2", project.versionName)

    val rootEntries = engine.listDirectory(project.rootDirPath, "")
    assertTrue(rootEntries.any { it.name == "AndroidManifest.xml" })
    assertTrue(rootEntries.any { it.name == "assets" && it.isDirectory })
    assertTrue(rootEntries.any { it.name == "sources" && it.isDirectory })
    assertTrue(rootEntries.any { it.name == "smali" && it.isDirectory })

    val searchHits = engine.searchCodeInProject(project.rootDirPath, "com.test.app")
    assertTrue(searchHits.isNotEmpty())
  }
}
