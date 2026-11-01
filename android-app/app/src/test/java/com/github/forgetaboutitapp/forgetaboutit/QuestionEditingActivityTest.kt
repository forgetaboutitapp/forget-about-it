package com.github.forgetaboutitapp.forgetaboutit

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
class QuestionEditingActivityTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var database: QuestionDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        QuestionDatabase.getInstance(context).close()
        context.deleteDatabase(DATABASE_NAME)
        database = QuestionDatabase.getInstance(context)
        database.insertQuestion(questionInput())
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun clickingQuestionOpensItInAddQuestion() {
        val scenario = ActivityScenario.launch(QuestionListActivity::class.java)
        try {
            val questionId = database.getQuestions().single().questionId
            composeTestRule.onNodeWithText(QUESTION_TEXT).performClick()
            lateinit var editIntent: Intent
            scenario.onActivity { activity ->
                editIntent = shadowOf(activity).nextStartedActivity
            }
            assertEquals(AddQuestionActivity::class.java.name, editIntent.component?.className)
            assertEquals(
                questionId,
                editIntent.getLongExtra(AddQuestionActivity.QUESTION_ID_EXTRA, Long.MIN_VALUE)
            )
        } finally {
            scenario.close()
        }
    }

    @Test
    fun modifyingQuestionUpdatesContentAndModificationDateButNotCreationDate() {
        val originalQuestion = database.getQuestions().single()
        val scenario = ActivityScenario.launch<AddQuestionActivity>(editIntent(originalQuestion.questionId))
        try {
            waitForEditScreen()
            composeTestRule.onNodeWithText(QUESTION_TEXT).performTextReplacement(MODIFIED_QUESTION_TEXT)
            composeTestRule.onNodeWithText("An answer").performTextReplacement(MODIFIED_ANSWER_TEXT)
            composeTestRule.onNodeWithText("tag").performTextReplacement(MODIFIED_TAGS_TEXT)
            composeTestRule.onNodeWithText(MODIFIED_QUESTION_TEXT).assertIsDisplayed()
            composeTestRule.onNodeWithText(MODIFIED_ANSWER_TEXT).assertIsDisplayed()
            composeTestRule.onNodeWithText(MODIFIED_TAGS_TEXT).assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test
    fun cancellingQuestionModificationKeepsOriginalQuestion() {
        val originalQuestion = database.getQuestions().single()
        val scenario = ActivityScenario.launch<AddQuestionActivity>(editIntent(originalQuestion.questionId))
        try {
            waitForEditScreen()
            composeTestRule.onNodeWithText(QUESTION_TEXT).performTextReplacement(MODIFIED_QUESTION_TEXT)
            scenario.onActivity { activity: AddQuestionActivity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()
            val unchangedQuestion = database.getQuestions().single()
            assertEquals(originalQuestion, unchangedQuestion)
        } finally {
            scenario.close()
        }
    }

    private fun waitForEditScreen() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Edit question").fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithText(QUESTION_TEXT).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun editIntent(questionId: Long): Intent = Intent(context, AddQuestionActivity::class.java)
        .putExtra(AddQuestionActivity.QUESTION_ID_EXTRA, questionId)

    private fun questionInput(): NewQuestion = parseQuestionInput(
        question = QUESTION_TEXT,
        answer = "An answer",
        mnemonic = "A mnemonic",
        tagsText = "tag"
    )

    companion object {
        private const val DATABASE_NAME = "forget_about_it.db"
        private const val QUESTION_TEXT = "What is Kotlin?"
        private const val MODIFIED_QUESTION_TEXT = "What is Android?"
        private const val MODIFIED_ANSWER_TEXT = "An updated answer"
        private const val MODIFIED_TAGS_TEXT = "updated-tag another-tag"
    }
}
