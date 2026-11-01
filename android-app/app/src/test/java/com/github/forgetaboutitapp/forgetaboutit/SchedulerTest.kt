package com.github.forgetaboutitapp.forgetaboutit

import org.junit.Assert.assertArrayEquals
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
                "license": "MIT",
                "source-url": "https://example.com/repo.json",
                "minimal-release-version": 0,
                "data": "AQID",
                "settings-schema": "{\"id\":\"new-cards\"}",
                "settings-default-value": "{\"new-cards\":10}"
            }]
            """.trimIndent()
        )

        assertEquals(0, scheduler.id)
        assertEquals("Default", scheduler.name)
        assertEquals("https://example.com/repo.json", scheduler.sourceUrl)
        assertArrayEquals(byteArrayOf(1, 2, 3), scheduler.data)
        assertEquals("{\"id\":\"new-cards\"}", scheduler.settingsSchema)
        assertEquals("{\"new-cards\":10}", scheduler.settingsValue)
    }

    @Test
    fun parseSchedulerSelectsHighestVersionId() {
        val scheduler = parseScheduler(
            """
            [
                {"name":"Older","description":"old","version":"v1","version-id":2,"license":"MIT","source-url":"https://example.com/old","minimal-release-version":0,"data":"AQ==","settings-schema":"{}","settings-default-value":"{}"},
                {"name":"Newest","description":"new","version":"v3","version-id":10,"license":"MIT","source-url":"https://example.com/new","minimal-release-version":0,"data":"Ag==","settings-schema":"{}","settings-default-value":"{}"},
                {"name":"Middle","description":"middle","version":"v2","version-id":5,"license":"MIT","source-url":"https://example.com/middle","minimal-release-version":0,"data":"Aw==","settings-schema":"{}","settings-default-value":"{}"}
            ]
            """.trimIndent()
        )

        assertEquals(10, scheduler.id)
        assertEquals("Newest", scheduler.name)
        assertArrayEquals(byteArrayOf(2), scheduler.data)
    }
}
