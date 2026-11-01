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
        createSchedulerTables(db)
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
                2 -> createSchedulerTables(db)
                3 -> {
                    db.execSQL(
                        "ALTER TABLE $SCHEDULER_TABLE ADD COLUMN \"settings-schema\" TEXT NOT NULL DEFAULT ''"
                    )
                    db.execSQL(
                        "ALTER TABLE $SCHEDULER_TABLE ADD COLUMN \"settings-value\" TEXT NOT NULL DEFAULT ''"
                    )
                }
                4 -> {
                    db.execSQL(
                        "ALTER TABLE $SCHEDULER_TABLE RENAME COLUMN \"settings-schema\" TO $SCHEDULER_SETTINGS_SCHEMA_COLUMN"
                    )
                    db.execSQL(
                        "ALTER TABLE $SCHEDULER_TABLE RENAME COLUMN \"settings-value\" TO $SCHEDULER_SETTINGS_VALUE_COLUMN"
                    )
                    db.execSQL(
                        "UPDATE $SCHEDULER_TABLE SET $SCHEDULER_SETTINGS_SCHEMA_COLUMN = '{}', $SCHEDULER_SETTINGS_VALUE_COLUMN = '{}' WHERE $SCHEDULER_SETTINGS_SCHEMA_COLUMN = '' OR $SCHEDULER_SETTINGS_VALUE_COLUMN = ''"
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

    fun hasScheduler(): Boolean = readableDatabase.query(
        SCHEDULER_TABLE,
        arrayOf(SCHEDULER_ID_COLUMN),
        null,
        null,
        null,
        null,
        null,
        "1"
    ).use { it.moveToFirst() }

    fun insertScheduler(scheduler: Scheduler) {
        val database = writableDatabase
        database.beginTransaction()
        try {
            database.insertOrThrow(
                SCHEDULER_TABLE,
                null,
                ContentValues().apply {
                    put(SCHEDULER_ID_COLUMN, scheduler.id)
                    put(SCHEDULER_NAME_COLUMN, scheduler.name)
                    put(SCHEDULER_DESCRIPTION_COLUMN, scheduler.description)
                    put(SCHEDULER_VERSION_COLUMN, scheduler.version)
                    put(SCHEDULER_LICENSE_COLUMN, scheduler.license)
                    put(SCHEDULER_SOURCE_URL_COLUMN, scheduler.sourceUrl)
                    put(SCHEDULER_MINIMUM_RELEASE_VERSION_COLUMN, scheduler.minimumReleaseVersion)
                    put(SCHEDULER_DATA_COLUMN, scheduler.data)
                    put(SCHEDULER_SETTINGS_SCHEMA_COLUMN, scheduler.settingsSchema)
                    put(SCHEDULER_SETTINGS_VALUE_COLUMN, scheduler.settingsValue)
                }
            )
            database.update(
                SETTINGS_TABLE,
                ContentValues().apply { put(CURRENT_SCHEDULER_COLUMN, scheduler.id) },
                "id = 1",
                null
            )
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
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

    private fun createSchedulerTables(database: SQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE $SCHEDULER_TABLE (
                $SCHEDULER_ID_COLUMN INTEGER NOT NULL PRIMARY KEY,
                $SCHEDULER_NAME_COLUMN TEXT NOT NULL,
                $SCHEDULER_DESCRIPTION_COLUMN TEXT NOT NULL,
                $SCHEDULER_VERSION_COLUMN TEXT NOT NULL,
                $SCHEDULER_LICENSE_COLUMN TEXT NOT NULL,
                $SCHEDULER_SOURCE_URL_COLUMN TEXT NOT NULL,
                $SCHEDULER_MINIMUM_RELEASE_VERSION_COLUMN INTEGER NOT NULL,
                $SCHEDULER_DATA_COLUMN BLOB NOT NULL,
                $SCHEDULER_SETTINGS_SCHEMA_COLUMN TEXT NOT NULL DEFAULT '{}',
                $SCHEDULER_SETTINGS_VALUE_COLUMN TEXT NOT NULL DEFAULT '{}'
            )
            """.trimIndent()
        )
        database.execSQL(
            """
            CREATE TABLE $SETTINGS_TABLE (
                id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1),
                $CURRENT_SCHEDULER_COLUMN INTEGER DEFAULT NULL,
                FOREIGN KEY ($CURRENT_SCHEDULER_COLUMN)
                    REFERENCES $SCHEDULER_TABLE($SCHEDULER_ID_COLUMN)
                    ON DELETE SET NULL
            )
            """.trimIndent()
        )
        database.execSQL("INSERT INTO $SETTINGS_TABLE (id) VALUES (1)")
    }

    companion object {
        private const val DATABASE_NAME = "forget_about_it.db"
        private const val DATABASE_VERSION = 5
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
        private const val SCHEDULER_TABLE = "scheduler"
        private const val SCHEDULER_ID_COLUMN = "id"
        private const val SCHEDULER_NAME_COLUMN = "name"
        private const val SCHEDULER_DESCRIPTION_COLUMN = "description"
        private const val SCHEDULER_VERSION_COLUMN = "version"
        private const val SCHEDULER_LICENSE_COLUMN = "license"
        private const val SCHEDULER_SOURCE_URL_COLUMN = "source_url"
        private const val SCHEDULER_MINIMUM_RELEASE_VERSION_COLUMN = "minimum_release_version"
        private const val SCHEDULER_DATA_COLUMN = "data"
        private const val SCHEDULER_SETTINGS_SCHEMA_COLUMN = "settings_schema"
        private const val SCHEDULER_SETTINGS_VALUE_COLUMN = "settings_value"
        private const val SETTINGS_TABLE = "settings"
        private const val CURRENT_SCHEDULER_COLUMN = "current_scheduler"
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
