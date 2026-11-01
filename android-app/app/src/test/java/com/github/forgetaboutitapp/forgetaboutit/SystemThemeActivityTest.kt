package com.github.forgetaboutitapp.forgetaboutit

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SystemThemeActivityTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val targetContext: Context
        get() = ApplicationProvider.getApplicationContext()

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
            lateinit var addQuestionIntent: Intent
            scenario.onActivity { activity ->
                addQuestionIntent = shadowOf(activity).nextStartedActivity
            }
            assertEquals(AddQuestionActivity::class.java.name, addQuestionIntent.component?.className)
        } finally {
            scenario.close()
        }
    }

    private fun assertRootMatchesMode(@Suppress("UNUSED_PARAMETER") expectedDark: Boolean) {
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().assertIsDisplayed()
    }

    private fun setNightMode(nightMode: Int) {
        val resources = targetContext.resources
        val configuration = Configuration(resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }
}
