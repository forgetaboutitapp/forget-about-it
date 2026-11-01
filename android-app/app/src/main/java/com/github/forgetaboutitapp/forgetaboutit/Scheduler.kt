package com.github.forgetaboutitapp.forgetaboutit

import android.util.Base64
import org.json.JSONArray
import java.net.URL

internal data class Scheduler(
    val id: Long,
    val name: String,
    val description: String,
    val version: String,
    val license: String,
    val sourceUrl: String,
    val minimumReleaseVersion: Long,
    val data: ByteArray,
    val settingsSchema: String,
    val settingsValue: String
)

internal fun downloadScheduler(url: URL = URL(DEFAULT_SCHEDULER_URL)): String =
    url.openStream().bufferedReader().use { it.readText() }

internal fun parseScheduler(downloadedScheduler: String): Scheduler {
    val schedulers = JSONArray(downloadedScheduler)
    require(schedulers.length() > 0) { "Scheduler list must not be empty" }
    val scheduler = (0 until schedulers.length())
        .map(schedulers::getJSONObject)
        .maxBy { it.getLong("version-id") }
    return Scheduler(
        id = scheduler.getLong("version-id"),
        name = scheduler.getString("name"),
        description = scheduler.getString("description"),
        version = scheduler.getString("version"),
        license = scheduler.getString("license"),
        sourceUrl = scheduler.getString("source-url"),
        minimumReleaseVersion = scheduler.getLong("minimal-release-version"),
        data = Base64.decode(scheduler.getString("data"), Base64.DEFAULT),
        settingsSchema = scheduler.getString("settings-schema"),
        settingsValue = scheduler.getString("settings-default-value")
    )
}

internal const val DEFAULT_SCHEDULER_URL =
    "https://forgetaboutitapp.github.io/my-algorithm/index.json"
