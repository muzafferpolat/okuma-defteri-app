package com.example.model

data class ReleaseEntry(
    val versionCode: Int,
    val versionName: String,
    val date: String,
    val notes: List<String>
)

data class AppUpdateManifest(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val releases: List<ReleaseEntry>
)

data class CachedUpdateData(
    val manifest: AppUpdateManifest,
    val lastCheckedMillis: Long
)
