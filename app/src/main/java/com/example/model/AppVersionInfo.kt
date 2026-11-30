package com.example.model

import com.example.BuildConfig

object AppVersionInfo {
    // Always increment versionCode in app/build.gradle.kts on every feature/change request.
    val CURRENT_VERSION_CODE: Int get() = BuildConfig.VERSION_CODE
    val CURRENT_VERSION_NAME: String get() = BuildConfig.VERSION_NAME

    const val RELEASE_BADGE: String = "LAN Auto-Scan • v3.1"
    const val FALLBACK_UPDATE_URL: String =
        "https://ais-pre-pn7oc3cups3cwajd6tqqwg-1009237562520.asia-southeast1.run.app"
}

data class PeerVersionNotice(
    val localVersionCode: Int,
    val localVersionName: String,
    val latestVersionCode: Int,
    val latestVersionName: String,
    val sourcePlayerName: String,
    val updateUrl: String
)
