package com.github.forgetaboutitapp.forgetaboutit

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ActivityScenario
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemThemeActivityTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val targetContext: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private var originalUiMode: Int = 0

    @Before
    fun setUp() {
        originalUiMode = targetContext.resources.configuration.uiMode
    }

    @After
    fun tearDown() {
        setNightMode(originalUiMode and Configuration.UI_MODE_NIGHT_MASK)
    }

    @Test
    fun lightSystemModeAppliesToQuestionListAndAddQuestion() {
        assertScreensUseSystemMode(Configuration.UI_MODE_NIGHT_NO, expectedDark = false)
    }

    @Test
    fun darkSystemModeAppliesToQuestionListAndAddQuestion() {
        assertScreensUseSystemMode(Configuration.UI_MODE_NIGHT_YES, expectedDark = true)
    }

    private fun assertScreensUseSystemMode(nightMode: Int, expectedDark: Boolean) {
        setNightMode(nightMode)
        val scenario = ActivityScenario.launch(QuestionListActivity::class.java)
        try {
            composeTestRule.onNodeWithText("Questions").assertIsDisplayed()
            composeTestRule.onNodeWithText("No questions yet").assertIsDisplayed()
            assertRootMatchesMode(expectedDark)

            composeTestRule.onNodeWithContentDescription("Add question").performClick()
            composeTestRule.onNodeWithText("Add question").assertIsDisplayed()
            composeTestRule.onNodeWithText("Question").assertIsDisplayed()
            composeTestRule.onNodeWithText("Answer").assertIsDisplayed()
            assertRootMatchesMode(expectedDark)
        } finally {
            scenario.close()
        }
    }

    private fun assertRootMatchesMode(expectedDark: Boolean) {
        composeTestRule.waitForIdle()
        val luminance = composeTestRule.onRoot().captureToImage()[0, 0].luminance()
        if (expectedDark) {
            assertTrue("Expected a dark root, but luminance was $luminance", luminance < 0.5f)
        } else {
            assertTrue("Expected a light root, but luminance was $luminance", luminance > 0.5f)
        }
    }

    private fun setNightMode(nightMode: Int) {
        val resources = targetContext.resources
        val configuration = Configuration(resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }
}
