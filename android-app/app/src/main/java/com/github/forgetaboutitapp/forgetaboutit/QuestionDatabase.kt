package com.github.forgetaboutitapp.forgetaboutit

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.nio.ByteBuffer
import java.security.MessageDigest

internal data class NewQuestion(
    val question: String,
    val answer: String,
    val mnemonic: String,
    val tags: Set<String>
)

internal data class QuestionRecord(
    val questionId: Long,
    val question: String,
    val answer: String,
    val mnemonic: String,
    val tags: Set<String>,
    val timeAdded: Long,
    val latestModifications: Long
)

internal class QuestionDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE questions (
                question_id INTEGER NOT NULL PRIMARY KEY,
                question TEXT NOT NULL,
                answer TEXT NOT NULL,
                mnemonic TEXT NOT NULL,
                time_added INTEGER NOT NULL,
                latest_modifications INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE tags (
                tag TEXT NOT NULL PRIMARY KEY
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE question_tags (
                question_id INTEGER NOT NULL,
                tag TEXT NOT NULL,
                PRIMARY KEY (question_id, tag),
                FOREIGN KEY (question_id) REFERENCES questions(question_id) ON DELETE CASCADE,
                FOREIGN KEY (tag) REFERENCES tags(tag) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_question_tags_tag ON question_tags(tag)")
        db.execSQL("CREATE INDEX index_questions_time_added ON questions(time_added)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        var version = oldVersion
        while (version < newVersion) {
            when (version) {
                1 -> {
                    db.execSQL(
                        "ALTER TABLE $QUESTIONS_TABLE ADD COLUMN $LATEST_MODIFICATIONS_COLUMN INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "UPDATE $QUESTIONS_TABLE SET $LATEST_MODIFICATIONS_COLUMN = $TIME_ADDED_COLUMN"
                    )
                }
                else -> error("Missing migration from database version $version")
            }
            version++
        }
    }

    fun insertQuestion(question: NewQuestion): Long {
        val database = writableDatabase
        val questionId = database.findAvailableQuestionId(question.question)
        val now = System.currentTimeMillis()
        database.beginTransaction()
        try {
            database.insertOrThrow(
                QUESTIONS_TABLE,
                null,
                ContentValues().apply {
                    put(QUESTION_ID_COLUMN, questionId)
                    put(QUESTION_COLUMN, question.question)
                    put(ANSWER_COLUMN, question.answer)
                    put(MNEMONIC_COLUMN, question.mnemonic)
                    put(TIME_ADDED_COLUMN, now)
                    put(LATEST_MODIFICATIONS_COLUMN, now)
                }
            )
            question.tags.forEach { tag ->
                database.insertWithOnConflict(
                    TAGS_TABLE,
                    null,
                    ContentValues().apply { put(TAG_COLUMN, tag) },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
                database.insertOrThrow(
                    QUESTION_TAGS_TABLE,
                    null,
                    ContentValues().apply {
                        put(QUESTION_ID_COLUMN, questionId)
                        put(TAG_COLUMN, tag)
                    }
                )
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        return questionId
    }

    fun getQuestions(): List<QuestionRecord> {
        val database = readableDatabase
        val questions = mutableListOf<QuestionRecord>()
        database.query(
            QUESTIONS_TABLE,
            arrayOf(
                QUESTION_ID_COLUMN,
                QUESTION_COLUMN,
                ANSWER_COLUMN,
                MNEMONIC_COLUMN,
                TIME_ADDED_COLUMN,
                LATEST_MODIFICATIONS_COLUMN
            ),
            null,
            null,
            null,
            null,
            "$TIME_ADDED_COLUMN DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val questionId = cursor.getLong(cursor.getColumnIndexOrThrow(QUESTION_ID_COLUMN))
                val tags = database.query(
                    QUESTION_TAGS_TABLE,
                    arrayOf(TAG_COLUMN),
                    "$QUESTION_ID_COLUMN = ?",
                    arrayOf(questionId.toString()),
                    null,
                    null,
                    TAG_COLUMN
                ).use { tagCursor ->
                    buildSet {
                        while (tagCursor.moveToNext()) {
                            add(tagCursor.getString(tagCursor.getColumnIndexOrThrow(TAG_COLUMN)))
                        }
                    }
                }
                questions += QuestionRecord(
                    questionId = questionId,
                    question = cursor.getString(cursor.getColumnIndexOrThrow(QUESTION_COLUMN)),
                    answer = cursor.getString(cursor.getColumnIndexOrThrow(ANSWER_COLUMN)),
                    mnemonic = cursor.getString(cursor.getColumnIndexOrThrow(MNEMONIC_COLUMN)),
                    tags = tags,
                    timeAdded = cursor.getLong(cursor.getColumnIndexOrThrow(TIME_ADDED_COLUMN)),
                    latestModifications = cursor.getLong(
                        cursor.getColumnIndexOrThrow(LATEST_MODIFICATIONS_COLUMN)
                    )
                )
            }
        }
        return questions
    }

    fun deleteQuestion(questionId: Long) {
        writableDatabase.delete(
            QUESTIONS_TABLE,
            "$QUESTION_ID_COLUMN = ?",
            arrayOf(questionId.toString())
        )
    }

    fun updateQuestion(questionId: Long, question: NewQuestion): Boolean {
        val existingQuestion = getQuestions().firstOrNull { it.questionId == questionId } ?: return false
        val database = writableDatabase
        val latestModifications = System.currentTimeMillis()
        database.beginTransaction()
        try {
            database.delete(
                QUESTIONS_TABLE,
                "$QUESTION_ID_COLUMN = ?",
                arrayOf(questionId.toString())
            )
            database.insertOrThrow(
                QUESTIONS_TABLE,
                null,
                ContentValues().apply {
                    put(QUESTION_ID_COLUMN, questionId)
                    put(QUESTION_COLUMN, question.question)
                    put(ANSWER_COLUMN, question.answer)
                    put(MNEMONIC_COLUMN, question.mnemonic)
                    put(TIME_ADDED_COLUMN, existingQuestion.timeAdded)
                    put(LATEST_MODIFICATIONS_COLUMN, latestModifications)
                }
            )
            question.tags.forEach { tag ->
                database.insertWithOnConflict(
                    TAGS_TABLE,
                    null,
                    ContentValues().apply { put(TAG_COLUMN, tag) },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
                database.insertOrThrow(
                    QUESTION_TAGS_TABLE,
                    null,
                    ContentValues().apply {
                        put(QUESTION_ID_COLUMN, questionId)
                        put(TAG_COLUMN, tag)
                    }
                )
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        return true
    }

    override fun close() {
        synchronized(lock) {
            if (instance === this) {
                instance = null
            }
        }
        super.close()
    }

    private fun SQLiteDatabase.findAvailableQuestionId(question: String): Long {
        var questionId = question.toQuestionId()
        while (true) {
            query(
                QUESTIONS_TABLE,
                arrayOf(QUESTION_COLUMN),
                "$QUESTION_ID_COLUMN = ?",
                arrayOf(questionId.toString()),
                null,
                null,
                null
            ).use { cursor ->
                if (!cursor.moveToFirst()) {
                    return questionId
                }
                if (cursor.getString(cursor.getColumnIndexOrThrow(QUESTION_COLUMN)) == question) {
                    throw SQLiteConstraintException("Question already exists.")
                }
            }
            questionId++
        }
    }

    companion object {
        private const val DATABASE_NAME = "forget_about_it.db"
        private const val DATABASE_VERSION = 2
        private const val QUESTIONS_TABLE = "questions"
        private const val TAGS_TABLE = "tags"
        private const val QUESTION_TAGS_TABLE = "question_tags"
        private const val QUESTION_ID_COLUMN = "question_id"
        private const val QUESTION_COLUMN = "question"
        private const val ANSWER_COLUMN = "answer"
        private const val MNEMONIC_COLUMN = "mnemonic"
        private const val TAG_COLUMN = "tag"
        private const val TIME_ADDED_COLUMN = "time_added"
        private const val LATEST_MODIFICATIONS_COLUMN = "latest_modifications"
        private val lock = Any()
        private var instance: QuestionDatabase? = null

        private fun String.toQuestionId(): Long {
            val digest = MessageDigest.getInstance("SHA-256").digest(toByteArray(Charsets.UTF_8))
            return ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long
        }

        fun getInstance(context: Context): QuestionDatabase = synchronized(lock) {
            instance ?: QuestionDatabase(context.applicationContext).also { instance = it }
        }
    }
}
