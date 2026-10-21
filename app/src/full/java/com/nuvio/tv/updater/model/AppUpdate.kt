package com.nuvio.tv.updater.model

data class AppUpdate(
    val tag: String,
    val title: String,
    val notes: String,
    val releaseUrl: String?,
    val assetId: Long,
    val assetName: String,
    val assetSizeBytes: Long?
)
