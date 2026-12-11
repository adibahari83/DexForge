package com.example

import com.example.decompiler.DecompilationStats
import com.example.decompiler.DecompiledProject
import com.example.github.GitHubClient
import com.example.github.GitHubUploadOptions
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubClientTest {

  @Test
  fun collectUploadCandidatesRespectsScopeFlagsAndSubfolderSanitization() {
    val tmpDir = createTempDirectory("gh_test_").toFile()
    try {
      File(tmpDir, "AndroidManifest.xml").writeText("<manifest/>")
      File(tmpDir, "sources/com/app/Main.java").apply { parentFile?.mkdirs() }.writeText("class Main {}")
      File(tmpDir, "smali/com/app/Main.smali").apply { parentFile?.mkdirs() }.writeText(".class Lcom/app/Main;")
      File(tmpDir, "original/classes.dex").apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(1, 2, 3))
      File(tmpDir, ".dexforge_meta.json").writeText("{}")

      val project =
        DecompiledProject(
          id = "p1",
          displayName = "DemoApp",
          sourceFileName = "demo.apk",
          packageName = "com.app",
          versionName = "1.0",
          versionCode = "1",
          minSdk = "24",
          targetSdk = "35",
          apkSizeBytes = 1024L,
          createdAtEpochMs = 0L,
          rootDirPath = tmpDir.absolutePath,
          stats = DecompilationStats(totalFiles = 4, javaClassesCount = 1),
          permissions = emptyList(),
          activities = emptyList(),
          services = emptyList(),
          receivers = emptyList(),
          providers = emptyList(),
          nativeAbis = emptyList(),
          signatureFiles = emptyList(),
        )

      val client = GitHubClient()
      val candidates =
        client.collectUploadCandidates(
          project,
          GitHubUploadOptions(
            includeJavaSources = true,
            includeSmali = false,
            includeResourcesAndAssets = true,
            includeOriginalBinaries = false,
            targetSubfolder = "/../exported/v1/",
          ),
        )

      val paths = candidates.map { it.repoRelativePath }
      assertTrue(paths.contains("exported/v1/AndroidManifest.xml"))
      assertTrue(paths.contains("exported/v1/sources/com/app/Main.java"))
      assertTrue(paths.contains("exported/v1/README.md"))
      assertFalse(paths.any { it.contains("Main.smali") })
      assertFalse(paths.any { it.contains("classes.dex") })
      assertFalse(paths.any { it.contains(".dexforge_meta.json") })
    } finally {
      tmpDir.deleteRecursively()
    }
  }
}
