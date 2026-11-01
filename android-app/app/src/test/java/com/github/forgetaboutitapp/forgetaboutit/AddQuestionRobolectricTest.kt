package com.github.forgetaboutitapp.forgetaboutit

import android.content.Context
import android.os.SystemClock
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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
    fun editingQuestionUpdatesContentAndModificationDateButPreservesIdAndCreationDate() {
        database.insertQuestion(input(question = "What is Kotlin?"))
        val originalQuestion = database.getQuestions().single()
        SystemClock.sleep(10)

        assertTrue(
            database.updateQuestion(
                originalQuestion.questionId,
                input(
                    question = "What is Android?",
                    answer = "An updated answer",
                    tags = "updated-tag another-tag"
                )
            )
        )

        val updatedQuestion = database.getQuestions().single()
        assertEquals(originalQuestion.questionId, updatedQuestion.questionId)
        assertEquals("What is Android?", updatedQuestion.question)
        assertEquals("An updated answer", updatedQuestion.answer)
        assertEquals(setOf("updated-tag", "another-tag"), updatedQuestion.tags)
        assertTrue(updatedQuestion.latestModifications > originalQuestion.latestModifications)
        assertEquals(originalQuestion.timeAdded, updatedQuestion.timeAdded)
    }

    @Test
    fun editingThenAddingOriginalQuestionKeepsBothQuestions() {
        val originalId = database.insertQuestion(input(question = "Q1", answer = "A1"))
        assertTrue(database.updateQuestion(originalId, input(question = "Q2", answer = "A2")))
        val newQuestionId = database.insertQuestion(input(question = "Q1", answer = "B"))

        val questions = database.getQuestions().associateBy { it.question }
        assertEquals(2, questions.size)
        assertEquals("A2", questions.getValue("Q2").answer)
        assertEquals("B", questions.getValue("Q1").answer)
        assertEquals(originalId, questions.getValue("Q2").questionId)
        assertEquals(newQuestionId, questions.getValue("Q1").questionId)
        assertNotEquals(originalId, newQuestionId)
    }

    @Test
    fun schedulerTableAndCurrentSchedulerSettingAreCreated() {
        val schedulerColumns = database.readableDatabase.rawQuery(
            "PRAGMA table_info(scheduler)",
            null
        ).use { cursor ->
            buildMap {
                while (cursor.moveToNext()) {
                    put(
                        cursor.getString(cursor.getColumnIndexOrThrow("name")),
                        cursor.getString(cursor.getColumnIndexOrThrow("dflt_value"))
                    )
                }
            }
        }
        assertEquals(10, schedulerColumns.size)
        assertTrue(schedulerColumns.containsKey("id"))
        assertEquals("'{}'", schedulerColumns["settings_schema"])
        assertEquals("'{}'", schedulerColumns["settings_value"])

        database.readableDatabase.query(
            "settings",
            arrayOf("current_scheduler"),
            null,
            null,
            null,
            null,
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow("current_scheduler")))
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
