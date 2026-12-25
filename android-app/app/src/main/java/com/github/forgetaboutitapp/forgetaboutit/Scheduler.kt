package com.github.forgetaboutitapp.forgetaboutit

import org.json.JSONArray
import java.net.URL

internal data class Scheduler(
    val id: Long,
    val name: String,
    val description: String,
    val version: String,
    val filename: String,
    val license: String,
    val sourceUrl: String,
    val minimumReleaseVersion: Long,
    val data: ByteArray,
    val settingsSchema: String,
    val settingsValue: String
)

internal data class SchedulerEdition(
    val id: Long,
    val version: String,
    val release: Boolean
)

internal fun downloadScheduler(url: URL = URL(DEFAULT_SCHEDULER_URL)): String =
    url.openStream().bufferedReader().use { it.readText() }

internal fun downloadSchedulerFile(filename: String, indexUrl: URL = URL(DEFAULT_SCHEDULER_URL)): ByteArray {
    require(filename.isNotBlank()) { "Scheduler filename must not be empty" }
    val fileUrl = URL(indexUrl, filename)
    return fileUrl.openStream().use { it.readBytes() }
}

internal fun schedulerEditions(
    downloadedScheduler: String,
    includeDebugEditions: Boolean = false
): List<SchedulerEdition> {
    val schedulers = JSONArray(downloadedScheduler)
    return (0 until schedulers.length())
        .map(schedulers::getJSONObject)
        .filter { includeDebugEditions || it.optBoolean("release", true) }
        .map {
            SchedulerEdition(
                id = it.getLong("version-id"),
                version = it.getString("version"),
                release = it.optBoolean("release", true)
            )
        }
        .sortedByDescending { it.id }
}

internal fun parseScheduler(
    downloadedScheduler: String,
    includeDebugEditions: Boolean = false,
    versionId: Long? = null
): Scheduler {
    val schedulers = JSONArray(downloadedScheduler)
    val scheduler = (0 until schedulers.length())
        .map(schedulers::getJSONObject)
        .filter { includeDebugEditions || it.optBoolean("release", true) }
        .also { require(it.isNotEmpty()) { "No matching scheduler editions found" } }
        .let { editions ->
            if (versionId == null) editions.maxBy { it.getLong("version-id") }
            else editions.firstOrNull { it.getLong("version-id") == versionId }
                ?: throw IllegalArgumentException("Selected scheduler version is not available")
        }
    return Scheduler(
        id = scheduler.getLong("version-id"),
        name = scheduler.getString("name"),
        description = scheduler.getString("description"),
        version = scheduler.getString("version"),
        filename = scheduler.getString("filename"),
        license = scheduler.getString("license"),
        sourceUrl = scheduler.getString("source-url"),
        minimumReleaseVersion = scheduler.getLong("minimal-release-version"),
        data = byteArrayOf(),
        settingsSchema = scheduler.getString("settings-schema"),
        settingsValue = scheduler.getString("settings-default-value")
    )
}

internal const val DEFAULT_SCHEDULER_URL =
    "https://forgetaboutitapp.github.io/my-algorithm/index.json"
