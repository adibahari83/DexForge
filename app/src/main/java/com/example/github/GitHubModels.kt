package com.example.github

data class GitHubUser(
  val login: String,
  val name: String,
  val avatarUrl: String,
)

data class GitHubRepo(
  val id: Long,
  val name: String,
  val fullName: String,
  val ownerLogin: String,
  val isPrivate: Boolean,
  val defaultBranch: String,
  val htmlUrl: String,
)

data class GitHubUploadOptions(
  val includeJavaSources: Boolean = true,
  val includeSmali: Boolean = false,
  val includeResourcesAndAssets: Boolean = true,
  val includeOriginalBinaries: Boolean = false,
  val targetSubfolder: String = "",
  val commitMessage: String = "",
)

data class GitHubUploadCandidate(
  val repoRelativePath: String,
  val localFilePath: String,
  val sizeBytes: Long,
  val generatedContent: String? = null,
)

data class GitHubUploadProgress(
  val phase: String,
  val completedFiles: Int,
  val totalFiles: Int,
  val currentFile: String,
)

data class GitHubUploadResult(
  val repoFullName: String,
  val branch: String,
  val commitSha: String,
  val htmlUrl: String,
  val uploadedFilesCount: Int,
)
