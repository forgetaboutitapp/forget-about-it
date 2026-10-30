package com.github.forgetaboutitapp.forgetaboutit

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal data class QuestionRecord(
    val questionId: Long,
    val question: String,
    val answer: String,
    val mnemonic: String,
    val tags: Set<String>,
    val timeAdded: Long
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
                time_added INTEGER NOT NULL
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
                else -> error("Missing migration from database version $version")
            }
            version++
        }
    }

    fun insertQuestion(question: QuestionRecord) {
        val database = writableDatabase
        database.beginTransaction()
        try {
            database.insertOrThrow(
                QUESTIONS_TABLE,
                null,
                ContentValues().apply {
                    put(QUESTION_ID_COLUMN, question.questionId)
                    put(QUESTION_COLUMN, question.question)
                    put(ANSWER_COLUMN, question.answer)
                    put(MNEMONIC_COLUMN, question.mnemonic)
                    put(TIME_ADDED_COLUMN, question.timeAdded)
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
                        put(QUESTION_ID_COLUMN, question.questionId)
                        put(TAG_COLUMN, tag)
                    }
                )
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (instance === this) {
                instance = null
            }
        }
        super.close()
    }

    companion object {
        private const val DATABASE_NAME = "forget_about_it.db"
        private const val DATABASE_VERSION = 1
        private const val QUESTIONS_TABLE = "questions"
        private const val TAGS_TABLE = "tags"
        private const val QUESTION_TAGS_TABLE = "question_tags"
        private const val QUESTION_ID_COLUMN = "question_id"
        private const val QUESTION_COLUMN = "question"
        private const val ANSWER_COLUMN = "answer"
        private const val MNEMONIC_COLUMN = "mnemonic"
        private const val TAG_COLUMN = "tag"
        private const val TIME_ADDED_COLUMN = "time_added"
        private val lock = Any()
        private var instance: QuestionDatabase? = null

        fun getInstance(context: Context): QuestionDatabase = synchronized(lock) {
            instance ?: QuestionDatabase(context.applicationContext).also { instance = it }
        }
    }
}
