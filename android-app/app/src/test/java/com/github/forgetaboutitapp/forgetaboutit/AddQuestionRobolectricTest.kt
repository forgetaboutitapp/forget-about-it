package com.github.forgetaboutitapp.forgetaboutit

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddQuestionRobolectricTest {
    private lateinit var context: Context
    private lateinit var database: QuestionDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DATABASE_NAME)
        database = QuestionDatabase.getInstance(context)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun questionMustContainNonWhitespaceText() {
        assertThrows(IllegalArgumentException::class.java) {
            parseQuestionInput("", "answer", "", "tag")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseQuestionInput("  \t\n", "answer", "", "tag")
        }
    }

    @Test
    fun questionsWithOnlyWhitespaceDifferencesAreDuplicates() {
        database.insertQuestion(input(question = "What  is   Kotlin?"))

        assertThrows(SQLiteConstraintException::class.java) {
            database.insertQuestion(input(question = "What is Kotlin?"))
        }
    }

    @Test
    fun answerMustContainNonWhitespaceText() {
        assertThrows(IllegalArgumentException::class.java) {
            parseQuestionInput("question", "   ", "", "tag")
        }
    }

    @Test
    fun mnemonicMayBeEmpty() {
        val question = parseQuestionInput("question", "answer", "", "tag")

        assertEquals("", question.mnemonic)
        database.insertQuestion(question)
        assertEquals(1, database.getQuestions().size)
    }

    @Test
    fun tagsRequireOneValueAndCollapseWhitespaceSeparators() {
        assertThrows(IllegalArgumentException::class.java) {
            parseQuestionInput("question", "answer", "", " \t ")
        }

        val question = parseQuestionInput("question", "answer", "", "a     b")

        assertEquals(setOf("a", "b"), question.tags)
    }

    private fun input(
        question: String,
        answer: String = "answer",
        mnemonic: String = "",
        tags: String = "tag"
    ): NewQuestion = parseQuestionInput(question, answer, mnemonic, tags)

    companion object {
        private const val DATABASE_NAME = "forget_about_it.db"
    }
}
