package com.example.github

import android.util.Base64
import com.example.decompiler.DecompiledProject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GitHubClient(
  private val baseUrl: String = "https://api.github.com",
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(45, TimeUnit.SECONDS)
      .writeTimeout(45, TimeUnit.SECONDS)
      .build(),
) {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  suspend fun verifyToken(token: String): GitHubUser =
    withContext(Dispatchers.IO) {
      val body = executeJson("GET", "$baseUrl/user", token)
      GitHubUser(
        login = body.getString("login"),
        name = body.optString("name").ifBlank { body.getString("login") },
        avatarUrl = body.optString("avatar_url"),
      )
    }

  suspend fun listRepositories(token: String): List<GitHubRepo> =
    withContext(Dispatchers.IO) {
      val arr =
        executeJsonArray(
          "GET",
          "$baseUrl/user/repos?sort=updated&affiliation=owner,collaborator&per_page=40",
          token,
        )
      List(arr.length()) { idx ->
        parseRepo(arr.getJSONObject(idx))
      }
    }

  suspend fun createRepository(
    token: String,
    name: String,
    description: String,
    isPrivate: Boolean,
  ): GitHubRepo =
    withContext(Dispatchers.IO) {
      val payload =
        JSONObject().apply {
          put("name", name.trim())
          put("description", description.trim())
          put("private", isPrivate)
          put("auto_init", true)
        }
      val obj = executeJson("POST", "$baseUrl/user/repos", token, payload)
      parseRepo(obj)
    }

  fun collectUploadCandidates(
    project: DecompiledProject,
    options: GitHubUploadOptions,
  ): List<GitHubUploadCandidate> {
    val root = File(project.rootDirPath).canonicalFile
    if (!root.exists()) return emptyList()

    val prefix = sanitizeSubfolder(options.targetSubfolder)
    fun withPrefix(relPath: String): String =
      if (prefix.isEmpty()) relPath else "$prefix/$relPath"

    val out = ArrayList<GitHubUploadCandidate>()
    for (file in root.walkTopDown()) {
      if (!file.isFile || file.name == ".dexforge_meta.json") continue
      // Skip oversized binary blobs (>20MB) so GitHub API rejects don't fail the whole tree
      if (file.length() > 20L * 1024L * 1024L) continue

      val rel = file.canonicalFile.relativeTo(root).path.replace(File.separatorChar, '/')
      val include =
        when {
          rel.startsWith("sources/") -> options.includeJavaSources
          rel.startsWith("smali/") -> options.includeSmali
          rel.startsWith("original/") -> options.includeOriginalBinaries
          else -> options.includeResourcesAndAssets
        }
      if (include) {
        out.add(
          GitHubUploadCandidate(
            repoRelativePath = withPrefix(rel),
            localFilePath = file.absolutePath,
            sizeBytes = file.length(),
          )
        )
      }
    }

    // Add a clean README.md summarizing the decompiled APK if not already present
    val readmePath = withPrefix("README.md")
    if (out.none { it.repoRelativePath.equals(readmePath, ignoreCase = true) }) {
      val readmeContent = buildReadmeSummary(project, options)
      out.add(
        0,
        GitHubUploadCandidate(
          repoRelativePath = readmePath,
          localFilePath = "",
          sizeBytes = readmeContent.toByteArray(StandardCharsets.UTF_8).size.toLong(),
          generatedContent = readmeContent,
        ),
      )
    }

    return out.sortedBy { it.repoRelativePath }
  }

  suspend fun uploadProjectToGitHub(
    token: String,
    repo: GitHubRepo,
    project: DecompiledProject,
    options: GitHubUploadOptions,
    onProgress: (GitHubUploadProgress) -> Unit,
  ): GitHubUploadResult =
    withContext(Dispatchers.IO) {
      val candidates = collectUploadCandidates(project, options)
      require(candidates.isNotEmpty()) { "Tidak ada file yang dipilih untuk diunggah." }

      val branch = repo.defaultBranch.ifBlank { "main" }
      val owner = repo.ownerLogin
      val repoName = repo.name

      onProgress(GitHubUploadProgress("Memeriksa branch $branch...", 0, candidates.size, ""))

      // 1. Resolve HEAD commit SHA & tree SHA (initializing empty repo if needed)
      val headCommitSha = ensureBranchInitialized(token, owner, repoName, branch)
      val headCommitObj = executeJson("GET", "$baseUrl/repos/$owner/$repoName/git/commits/$headCommitSha", token)
      val baseTreeSha = headCommitObj.getJSONObject("tree").getString("sha")

      // 2. Upload blobs concurrently (max 4 in-flight)
      val semaphore = Semaphore(4)
      val completed = AtomicInteger(0)

      val treeEntries = coroutineScope {
        candidates
          .map { item ->
            async {
              semaphore.withPermit {
                val bytes =
                  if (item.generatedContent != null) {
                    item.generatedContent.toByteArray(StandardCharsets.UTF_8)
                  } else {
                    File(item.localFilePath).readBytes()
                  }
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val blobPayload =
                  JSONObject().apply {
                    put("content", b64)
                    put("encoding", "base64")
                  }
                val blobResp =
                  executeJson("POST", "$baseUrl/repos/$owner/$repoName/git/blobs", token, blobPayload)
                val blobSha = blobResp.getString("sha")
                val done = completed.incrementAndGet()
                if (done == 1 || done % 3 == 0 || done == candidates.size) {
                  onProgress(
                    GitHubUploadProgress(
                      phase = "Mengunggah file ($done/${candidates.size})...",
                      completedFiles = done,
                      totalFiles = candidates.size,
                      currentFile = item.repoRelativePath,
                    )
                  )
                }
                JSONObject().apply {
                  put("path", item.repoRelativePath)
                  put("mode", "100644")
                  put("type", "blob")
                  put("sha", blobSha)
                }
              }
            }
          }
          .awaitAll()
      }

      // 3. Create Git Tree (chunked if huge, or single tree when <= 2500 entries)
      onProgress(
        GitHubUploadProgress(
          phase = "Menyusun struktur folder Git Tree...",
          completedFiles = candidates.size,
          totalFiles = candidates.size,
          currentFile = "",
        )
      )

      var currentTreeSha = baseTreeSha
      val chunkSize = 800
      for (chunk in treeEntries.chunked(chunkSize)) {
        val treeArray = JSONArray()
        chunk.forEach { treeArray.put(it) }
        val treePayload =
          JSONObject().apply {
            put("base_tree", currentTreeSha)
            put("tree", treeArray)
          }
        val treeResp =
          executeJson("POST", "$baseUrl/repos/$owner/$repoName/git/trees", token, treePayload)
        currentTreeSha = treeResp.getString("sha")
      }

      // 4. Create Commit
      onProgress(
        GitHubUploadProgress(
          phase = "Membuat commit ke branch $branch...",
          completedFiles = candidates.size,
          totalFiles = candidates.size,
          currentFile = "",
        )
      )
      val commitMsg =
        options.commitMessage.trim().ifBlank {
          "Upload decompiled APK ${project.displayName} (${project.packageName} v${project.versionName})"
        }
      val commitPayload =
        JSONObject().apply {
          put("message", commitMsg)
          put("tree", currentTreeSha)
          put("parents", JSONArray().put(headCommitSha))
        }
      val commitResp =
        executeJson("POST", "$baseUrl/repos/$owner/$repoName/git/commits", token, commitPayload)
      val newCommitSha = commitResp.getString("sha")

      // 5. Update branch reference
      val refPayload =
        JSONObject().apply {
          put("sha", newCommitSha)
          put("force", false)
        }
      executeJson("PATCH", "$baseUrl/repos/$owner/$repoName/git/refs/heads/$branch", token, refPayload)

      val prefix = sanitizeSubfolder(options.targetSubfolder)
      val targetUrl =
        if (prefix.isEmpty()) repo.htmlUrl
        else "${repo.htmlUrl}/tree/$branch/$prefix"

      GitHubUploadResult(
        repoFullName = repo.fullName,
        branch = branch,
        commitSha = newCommitSha,
        htmlUrl = targetUrl,
        uploadedFilesCount = candidates.size,
      )
    }

  private suspend fun ensureBranchInitialized(
    token: String,
    owner: String,
    repoName: String,
    branch: String,
  ): String {
    // Newly created auto_init repos may take a moment for ref propagation
    repeat(3) { attempt ->
      val refResult = runCatching {
        executeJson("GET", "$baseUrl/repos/$owner/$repoName/git/ref/heads/$branch", token)
      }
      refResult.getOrNull()?.let { obj ->
        return obj.getJSONObject("object").getString("sha")
      }
      if (attempt < 2) delay(450)
    }

    // Empty repository: bootstrap an initial commit via Contents API
    val initContent =
      Base64.encodeToString(
        "# $repoName\n\nDiinisialisasi oleh DexForge.\n".toByteArray(StandardCharsets.UTF_8),
        Base64.NO_WRAP,
      )
    val initPayload =
      JSONObject().apply {
        put("message", "Initial commit")
        put("content", initContent)
        put("branch", branch)
      }
    val putResp =
      executeJson("PUT", "$baseUrl/repos/$owner/$repoName/contents/README.md", token, initPayload)
    return putResp.getJSONObject("commit").getString("sha")
  }

  private fun parseRepo(obj: JSONObject): GitHubRepo {
    val ownerObj = obj.optJSONObject("owner")
    val fullName = obj.getString("full_name")
    val ownerLogin = ownerObj?.optString("login")?.ifBlank { fullName.substringBefore('/') }
      ?: fullName.substringBefore('/')
    return GitHubRepo(
      id = obj.getLong("id"),
      name = obj.getString("name"),
      fullName = fullName,
      ownerLogin = ownerLogin,
      isPrivate = obj.optBoolean("private", false),
      defaultBranch = obj.optString("default_branch", "main").ifBlank { "main" },
      htmlUrl = obj.getString("html_url"),
    )
  }

  private fun sanitizeSubfolder(raw: String): String {
    return raw
      .replace('\\', '/')
      .split('/')
      .map { it.trim() }
      .filter { it.isNotEmpty() && it != "." && it != ".." }
      .joinToString("/")
  }

  private fun buildReadmeSummary(project: DecompiledProject, options: GitHubUploadOptions): String {
    return buildString {
      append("# ").append(project.displayName).append("\n\n")
      append("Proyek hasil dekompilasi dan ekstraksi APK menggunakan **DexForge**.\n\n")
      append("| Informasi | Nilai |\n")
      append("|---|---|\n")
      append("| Package ID | `").append(project.packageName).append("` |\n")
      append("| Versi | `").append(project.versionName).append("` (code `").append(project.versionCode).append("`) |\n")
      append("| SDK | minSdk `").append(project.minSdk).append("`, targetSdk `").append(project.targetSdk).append("` |\n")
      append("| Kelas Java | ").append(project.stats.javaClassesCount).append(" |\n")
      append("| File XML | ").append(project.stats.xmlFilesCount).append(" |\n")
      append("| File Sumber | `").append(project.sourceFileName).append("` |\n\n")
      append("## Cakupan Ekspor\n")
      append("- Java Sources (`sources/`): ").append(if (options.includeJavaSources) "Disertakan" else "Tidak").append('\n')
      append("- Smali Bytecode (`smali/`): ").append(if (options.includeSmali) "Disertakan" else "Tidak").append('\n')
      append("- Resources & Manifest (`AndroidManifest.xml`, `res/`, `assets/`): ").append(if (options.includeResourcesAndAssets) "Disertakan" else "Tidak").append('\n')
      append("- Binary Asli (`original/`): ").append(if (options.includeOriginalBinaries) "Disertakan" else "Tidak").append('\n')
    }
  }

  private fun executeJson(
    method: String,
    url: String,
    token: String,
    payload: JSONObject? = null,
  ): JSONObject {
    val raw = executeRaw(method, url, token, payload)
    return if (raw.isBlank()) JSONObject() else JSONObject(raw)
  }

  private fun executeJsonArray(
    method: String,
    url: String,
    token: String,
  ): JSONArray {
    val raw = executeRaw(method, url, token, null)
    return if (raw.isBlank()) JSONArray() else JSONArray(raw)
  }

  private fun executeRaw(
    method: String,
    url: String,
    token: String,
    payload: JSONObject?,
  ): String {
    val builder =
      Request.Builder()
        .url(url)
        .header("Authorization", "Bearer ${token.trim()}")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "DexForge-Android")

    val reqBody = payload?.toString()?.toRequestBody(jsonMediaType)
    when (method) {
      "GET" -> builder.get()
      "POST" -> builder.post(reqBody ?: "{}".toRequestBody(jsonMediaType))
      "PUT" -> builder.put(reqBody ?: "{}".toRequestBody(jsonMediaType))
      "PATCH" -> builder.patch(reqBody ?: "{}".toRequestBody(jsonMediaType))
      else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
    }

    httpClient.newCall(builder.build()).execute().use { resp ->
      val respBody = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        val msg =
          runCatching { JSONObject(respBody).optString("message") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "HTTP ${resp.code}"
        throw IOException("GitHub API (${resp.code}): $msg")
      }
      return respBody
    }
  }
}
