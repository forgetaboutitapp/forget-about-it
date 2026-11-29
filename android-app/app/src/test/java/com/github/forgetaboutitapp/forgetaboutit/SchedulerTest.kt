package com.github.forgetaboutitapp.forgetaboutit

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SchedulerTest {
    @Test
    fun parseSchedulerReadsMetadataAndDecodesData() {
        val scheduler = parseScheduler(
            """
            [{
                "name": "Default",
                "description": "A scheduler",
                "version": "v0.0.1",
                "version-id": 0,
                "release": true,
                "license": "MIT",
                "source-url": "https://example.com/repo.json",
                "minimal-release-version": 0,
                "filename": "scheduler.wasm",
                "settings-schema": "{\"id\":\"new-cards\"}",
                "settings-default-value": "{\"new-cards\":10}"
            }]
            """.trimIndent()
        )

        assertEquals(0, scheduler.id)
        assertEquals("Default", scheduler.name)
        assertEquals("https://example.com/repo.json", scheduler.sourceUrl)
        assertEquals("scheduler.wasm", scheduler.filename)
        assertEquals("{\"id\":\"new-cards\"}", scheduler.settingsSchema)
        assertEquals("{\"new-cards\":10}", scheduler.settingsValue)
    }

    @Test
    fun parseSchedulerSelectsHighestVersionId() {
        val scheduler = parseScheduler(
            """
            [
                {"name":"Older","description":"old","version":"v1","version-id":2,"release":true,"license":"MIT","source-url":"https://example.com/old","minimal-release-version":0,"filename":"old.wasm","settings-schema":"{}","settings-default-value":"{}"},
                {"name":"Newest","description":"new","version":"v3","version-id":10,"release":true,"license":"MIT","source-url":"https://example.com/new","minimal-release-version":0,"filename":"new.wasm","settings-schema":"{}","settings-default-value":"{}"},
                {"name":"Middle","description":"middle","version":"v2","version-id":5,"release":true,"license":"MIT","source-url":"https://example.com/middle","minimal-release-version":0,"filename":"middle.wasm","settings-schema":"{}","settings-default-value":"{}"}
            ]
            """.trimIndent()
        )

        assertEquals(10, scheduler.id)
        assertEquals("Newest", scheduler.name)
        assertEquals("new.wasm", scheduler.filename)
    }

    @Test
    fun parseSchedulerCanExcludeHigherDebugEdition() {
        val json = """
            [
                {"name":"Release","description":"release","version":"aff3d32","version-id":8,"release":true,"license":"MIT","source-url":"https://example.com/release","minimal-release-version":0,"filename":"release.wasm","settings-schema":"{}","settings-default-value":"{}"},
                {"name":"Debug","description":"debug","version":"def456","version-id":12,"release":false,"license":"MIT","source-url":"https://example.com/debug","minimal-release-version":0,"filename":"debug.wasm","settings-schema":"{}","settings-default-value":"{}"}
            ]
        """.trimIndent()

        assertEquals("Release", parseScheduler(json).name)
        assertEquals("Debug", parseScheduler(json, includeDebugEditions = true).name)
    }
}
