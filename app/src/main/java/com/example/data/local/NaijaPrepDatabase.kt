package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        QuestionEntity::class,
        MistakeEntryEntity::class,
        ActiveExamEntity::class,
        ExamHistoryEntity::class,
        BookmarkedQuestionEntity::class,
        CachedAiExplanationEntity::class,
        CachedTopicLessonEntity::class,
        FlaggedQuestionEntity::class,
        QuestionReportEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class NaijaPrepDatabase : RoomDatabase() {
    abstract fun questionDao(): QuestionDao
    abstract fun mistakeDao(): MistakeDao
    abstract fun activeExamDao(): ActiveExamDao
    abstract fun examHistoryDao(): ExamHistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun aiCacheDao(): AiCacheDao
    abstract fun topicLessonDao(): TopicLessonDao
    abstract fun flagDao(): FlaggedQuestionDao
    abstract fun questionReportDao(): QuestionReportDao

    companion object {
        @Volatile
        private var INSTANCE: NaijaPrepDatabase? = null

        /**
         * v1 -> v2 adds spaced-repetition fields to mistakes and per-question
         * timing fields to the active exam / history tables.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mistake_entries ADD COLUMN easeFactor REAL NOT NULL DEFAULT 2.5")
                db.execSQL("ALTER TABLE mistake_entries ADD COLUMN intervalDays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mistake_entries ADD COLUMN repetitions INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mistake_entries ADD COLUMN dueEpochDay INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE mistake_entries SET dueEpochDay = CAST(lastMissedAt / 86400000 AS INTEGER) " +
                        "WHERE mastered = 0"
                )
                db.execSQL("ALTER TABLE active_exam_state ADD COLUMN timeSpentJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE exam_history ADD COLUMN timingJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        /**
         * v2 -> v3 adds isPracticeMode & elapsedSeconds for Practice Mode (Instant Feedback) support.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE active_exam_state ADD COLUMN isPracticeMode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE active_exam_state ADD COLUMN elapsedSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE exam_history ADD COLUMN isPracticeMode INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v3 -> v4 adds performance indexes.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_questions_subject ON questions(subject)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_questions_source ON questions(source)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_questions_subject_source ON questions(subject, source)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_questions_topic ON questions(topic)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mistake_entries_mastered ON mistake_entries(mastered)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mistake_entries_dueEpochDay ON mistake_entries(dueEpochDay)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_exam_history_completedAt ON exam_history(completedAt)")
            }
        }

        /** v4 -> v5 adds mistake topics, bookmarks and the AI explanation cache. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE mistake_entries ADD COLUMN topic TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bookmarked_questions (
                        questionId TEXT NOT NULL PRIMARY KEY,
                        subject TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        savedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bookmarked_questions_subject ON bookmarked_questions(subject)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_ai_explanations (
                        cacheKey TEXT NOT NULL PRIMARY KEY,
                        questionId TEXT NOT NULL,
                        explanationText TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_cached_ai_explanations_questionId ON cached_ai_explanations(questionId)"
                )
            }
        }

        /** v5 -> v6 caches AI deep-dive topic lessons for offline reading. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_topic_lessons (
                        cacheKey TEXT NOT NULL PRIMARY KEY,
                        subjectSlug TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        lessonText TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_cached_topic_lessons_subject_topic " +
                        "ON cached_topic_lessons(subjectSlug, topic)"
                )
            }
        }

        /** v6 -> v7 adds flagged questions and question reports (student tools). */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS flagged_questions (
                        questionId TEXT NOT NULL,
                        subject TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        flaggedAt INTEGER NOT NULL,
                        PRIMARY KEY(questionId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_flagged_questions_subject " +
                        "ON flagged_questions(subject)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS question_reports (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        questionId TEXT NOT NULL,
                        subject TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        note TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_question_reports_questionId " +
                        "ON question_reports(questionId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_question_reports_createdAt " +
                        "ON question_reports(createdAt)"
                )
            }
        }

        fun getInstance(context: Context): NaijaPrepDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NaijaPrepDatabase::class.java,
                    "naijaprep_utme.db"
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7
                )
                    // WAL keeps exam grading, mistake writes and snapshots fast: one fsync
                    // per transaction instead of the slow default journal.
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
