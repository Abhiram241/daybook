package com.daybook.app.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

/**
 * Migration coverage for the Room schema (REV-32 / REV-43).
 *
 * Only 3→4 … 6→7 are exercised here: schema v2 predates `exportSchema = true`, so there is
 * no `2.json` for MigrationTestHelper to open. The 1→2 gap is handled at runtime by
 * `fallbackToDestructiveMigrationFrom(1)` in DatabaseModule.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private companion object {
        const val TEST_DB = "migration-test"
    }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    @Throws(IOException::class)
    fun migrate3To4_addsNotifPermissionAskedColumn() {
        helper.createDatabase(TEST_DB, 3).close()

        val db = helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_3_4)

        db.query("SELECT * FROM app_settings").use { cursor ->
            assertTrue(cursor.columnNames.contains("notif_permission_asked"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate4To5_dropsColorTagColumn() {
        helper.createDatabase(TEST_DB, 4).close()

        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true, MIGRATION_4_5)

        db.query("SELECT * FROM app_settings").use { cursor ->
            assertEquals(-1, cursor.getColumnIndex("color_tag"))
            assertTrue(cursor.columnNames.contains("accent_color"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate5To6_addsProfilePhotoPathColumn() {
        helper.createDatabase(TEST_DB, 5).close()

        val db = helper.runMigrationsAndValidate(TEST_DB, 6, true, MIGRATION_5_6)

        db.query("SELECT * FROM app_settings").use { cursor ->
            assertTrue(cursor.columnNames.contains("profile_photo_path"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate6To7_addsFontChoiceColumn() {
        helper.createDatabase(TEST_DB, 6).close()

        val db = helper.runMigrationsAndValidate(TEST_DB, 7, true, MIGRATION_6_7)

        db.query("SELECT * FROM app_settings").use { cursor ->
            assertTrue(cursor.columnNames.contains("font_choice"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate7To8_addsColumnsAndCategoryTable() {
        helper.createDatabase(TEST_DB, 7).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 8, true, MIGRATION_7_8)
        db.query("SELECT * FROM habits").use { assertTrue(it.columnNames.contains("type")) }
        db.query("SELECT * FROM food_med_occurrences").use { assertTrue(it.columnNames.contains("description")) }
        db.query("SELECT * FROM food_med_tasks").use { assertTrue(it.columnNames.contains("custom_category")) }
        db.query("SELECT * FROM app_settings").use { assertTrue(it.columnNames.contains("habit_checkin_time")) }
        db.query("SELECT * FROM custom_categories").use { assertTrue(it.columnNames.contains("name")) }
    }

    /** The load-bearing one: a habit that existed at v7 must come out of the migration INDIVIDUAL. */
    @Test
    @Throws(IOException::class)
    fun migrate7To8_preservesExistingRowsAndDefaultsHabitTypeToIndividual() {
        helper.createDatabase(TEST_DB, 7).apply {
            execSQL(
                "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                    "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 8, true, MIGRATION_7_8)
        db.query("SELECT title, type, times_json FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Stretch", c.getString(0))
            assertEquals("INDIVIDUAL", c.getString(1))
            assertEquals("07:00", c.getString(2))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate8To9_addsPromptColumnAndPromptTable() {
        helper.createDatabase(TEST_DB, 8).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, MIGRATION_8_9)
        db.query("SELECT * FROM food_med_tasks").use { assertTrue(it.columnNames.contains("prompt_message")) }
        db.query("SELECT * FROM custom_prompts").use { assertTrue(it.columnNames.contains("name")) }
    }

    @Test
    @Throws(IOException::class)
    fun migrate8To9_preservesRows() {
        helper.createDatabase(TEST_DB, 8).apply {
            execSQL(
                "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id,custom_category) " +
                    "VALUES ('t1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001,NULL)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, MIGRATION_8_9)
        db.query("SELECT label, prompt_message FROM food_med_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("Lunch", c.getString(0)); assertTrue(c.isNull(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate10To11_addsOutsideFoodColumns() {
        helper.createDatabase(TEST_DB, 10).apply {
            execSQL(
                "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                    "VALUES ('t1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 11, true, MIGRATION_10_11)
        db.query("SELECT * FROM food_med_occurrences").use {
            assertTrue(it.columnNames.contains("outside_food"))
        }
        db.query("SELECT label, default_outside_food FROM food_med_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Lunch", c.getString(0))
            assertTrue(c.isNull(1))   // existing row -> NULL, i.e. OFF
        }
    }

    /**
     * v11 -> v12: adds the two `occurrence_id` indices (D6) and drops the dead `app_settings`
     * columns `backup_reminder_enabled` / `last_backup_export_at`. Populated tables must survive
     * with every value intact.
     */
    @Test
    @Throws(IOException::class)
    fun migrate11To12_addsEventIndices_dropsDeadSettingsColumns_keepsData() {
        helper.createDatabase(TEST_DB, 11).apply {
            execSQL(
                "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id,type) " +
                    "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL')"
            )
            execSQL(
                "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                    "VALUES ('t1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001)"
            )
            execSQL(
                "INSERT INTO habit_occurrences (id,habit_id,scheduled_for,status,snooze_count," +
                    "responded_at,notification_id,created_at) " +
                    "VALUES ('h1:100','h1',100,'COMPLETED',0,120,1001,1)"
            )
            execSQL(
                "INSERT INTO food_med_occurrences (id,task_id,scheduled_for,status,snooze_count," +
                    "response_text,responded_at,notification_id,created_at) " +
                    "VALUES ('t1:200','t1',200,'LOGGED',0,'soup',210,2001,1)"
            )
            execSQL(
                "INSERT INTO habit_events (occurrence_id,action,timestamp) VALUES ('h1:100','SHOWN',90)"
            )
            execSQL(
                "INSERT INTO food_med_events (occurrence_id,action,timestamp) VALUES ('t1:200','REPLIED',210)"
            )
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,backup_reminder_enabled," +
                    "last_backup_export_at,onboarding_completed,user_name,accent_color," +
                    "notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                    "VALUES (1,15,1,9999,1,'Alex','LAVENDER',1,'/tmp/p.jpg','LITERATA','08:30')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, MIGRATION_11_12)

        // Indices created.
        db.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name IN " +
                "('index_habit_events_occurrence_id','index_food_med_events_occurrence_id')"
        ).use { c -> assertEquals(2, c.count) }

        // Event rows intact.
        db.query("SELECT occurrence_id, action FROM habit_events").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("h1:100", c.getString(0)); assertEquals("SHOWN", c.getString(1))
        }
        db.query("SELECT occurrence_id FROM food_med_events").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("t1:200", c.getString(0))
        }

        // Dead columns gone, every kept value preserved.
        db.query("SELECT * FROM app_settings WHERE id = 1").use { c ->
            assertEquals(-1, c.getColumnIndex("backup_reminder_enabled"))
            assertEquals(-1, c.getColumnIndex("last_backup_export_at"))
            assertTrue(c.moveToFirst())
            assertEquals(15, c.getInt(c.getColumnIndex("default_snooze_minutes")))
            assertEquals("Alex", c.getString(c.getColumnIndex("user_name")))
            assertEquals("LAVENDER", c.getString(c.getColumnIndex("accent_color")))
            assertEquals("LITERATA", c.getString(c.getColumnIndex("font_choice")))
            assertEquals("08:30", c.getString(c.getColumnIndex("habit_checkin_time")))
            assertEquals("/tmp/p.jpg", c.getString(c.getColumnIndex("profile_photo_path")))
        }

        // Occurrence rows untouched.
        db.query("SELECT status FROM habit_occurrences WHERE id = 'h1:100'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("COMPLETED", c.getString(0))
        }
        db.query("SELECT response_text FROM food_med_occurrences WHERE id = 't1:200'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("soup", c.getString(0))
        }
    }

    // ------------------------------------------------------------------ v12 -> v13 (v0.5.3 Phase 2)

    /** Full v12 fixture: both definition tables, both occurrence tables, both event tables (incl.
     *  one ORPHANED event), app_settings. Shared by the v12->v13 cases below. */
    private fun androidx.sqlite.db.SupportSQLiteDatabase.seedV12() {
        execSQL(
            "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id,type) " +
                "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL')"
        )
        execSQL(
            "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                "VALUES ('t1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001)"
        )
        // scheduled_for = 2024-03-09 16:00:00 UTC -> local_date 2024-03-09 on a UTC emulator.
        execSQL(
            "INSERT INTO habit_occurrences (id,habit_id,scheduled_for,status,snooze_count," +
                "responded_at,notification_id,created_at) " +
                "VALUES ('h1:1710000000000','h1',1710000000000,'COMPLETED',0,1710000005000,1001,1)"
        )
        execSQL(
            "INSERT INTO food_med_occurrences (id,task_id,scheduled_for,status,snooze_count," +
                "response_text,responded_at,notification_id,created_at) " +
                "VALUES ('t1:1710000600000','t1',1710000600000,'LOGGED',0,'soup',1710000700000,2001,1)"
        )
        execSQL("INSERT INTO habit_events (occurrence_id,action,timestamp) VALUES ('h1:1710000000000','SHOWN',1709999999000)")
        execSQL("INSERT INTO habit_events (occurrence_id,action,timestamp) VALUES ('h1:1710000000000','COMPLETED',1710000005000)")
        execSQL("INSERT INTO food_med_events (occurrence_id,action,timestamp) VALUES ('t1:1710000600000','REPLIED',1710000700000)")
        // Orphaned: occurrence_id points at a row that does not exist -> item_id must stay NULL.
        execSQL("INSERT INTO food_med_events (occurrence_id,action,timestamp) VALUES ('t1:9999999999999','SHOWN',1)")
        execSQL(
            "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                "VALUES (1,15,1,'Alex','LAVENDER',1,'/tmp/p.jpg','LITERATA','08:30')"
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13_addsScheduledForIndices() {
        helper.createDatabase(TEST_DB, 12).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)
        db.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name IN " +
                "('index_habit_occurrences_scheduled_for','index_food_med_occurrences_scheduled_for'," +
                "'index_habit_occurrences_status_scheduled_for','index_food_med_occurrences_status_scheduled_for')"
        ).use { c -> assertEquals(4, c.count) }
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13_addsLocalDateAndBackfillsFromScheduledFor() {
        helper.createDatabase(TEST_DB, 12).apply { seedV12(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        // The emulator's default zone is UTC, so SQLite `localtime` == UTC here.
        val expected = Instant.ofEpochMilli(1710000000000L)
            .atZone(ZoneId.systemDefault()).toLocalDate().toString()
        db.query("SELECT local_date FROM habit_occurrences WHERE id = 'h1:1710000000000'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(!c.isNull(0))
            assertEquals(expected, c.getString(0))
        }
        // Column value must equal a fresh evaluation of the backfill expression for that row.
        db.query(
            "SELECT local_date, date(scheduled_for/1000,'unixepoch','localtime') AS expr " +
                "FROM food_med_occurrences WHERE id = 't1:1710000600000'"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(c.getString(1), c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13_addsItemIdAndBackfillsFromOccurrence() {
        helper.createDatabase(TEST_DB, 12).apply { seedV12(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        db.query("SELECT item_id FROM habit_events WHERE occurrence_id = 'h1:1710000000000' AND action = 'SHOWN'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("h1", c.getString(0))
        }
        db.query("SELECT item_id FROM food_med_events WHERE occurrence_id = 't1:1710000600000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("t1", c.getString(0))
        }
        // Orphaned event -> item_id IS NULL.
        db.query("SELECT item_id FROM food_med_events WHERE occurrence_id = 't1:9999999999999'").use { c ->
            assertTrue(c.moveToFirst()); assertTrue(c.isNull(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13_addsItemIdTimestampIndices() {
        helper.createDatabase(TEST_DB, 12).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)
        db.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name IN " +
                "('index_habit_events_item_id_timestamp','index_food_med_events_item_id_timestamp')"
        ).use { c -> assertEquals(2, c.count) }
    }

    @Test
    @Throws(IOException::class)
    fun migrate12To13_keepsEveryV12Row() {
        helper.createDatabase(TEST_DB, 12).apply { seedV12(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        db.query("SELECT title, type, times_json FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Stretch", c.getString(0)); assertEquals("INDIVIDUAL", c.getString(1)); assertEquals("07:00", c.getString(2))
        }
        db.query("SELECT label FROM food_med_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("Lunch", c.getString(0))
        }
        db.query("SELECT status FROM habit_occurrences WHERE id = 'h1:1710000000000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("COMPLETED", c.getString(0))
        }
        db.query("SELECT response_text, status FROM food_med_occurrences WHERE id = 't1:1710000600000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("soup", c.getString(0)); assertEquals("LOGGED", c.getString(1))
        }
        db.query("SELECT COUNT(*) FROM habit_events").use { c -> assertTrue(c.moveToFirst()); assertEquals(2, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM food_med_events").use { c -> assertTrue(c.moveToFirst()); assertEquals(2, c.getInt(0)) }
        db.query("SELECT default_snooze_minutes, user_name, accent_color, font_choice, habit_checkin_time FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(15, c.getInt(0)); assertEquals("Alex", c.getString(1)); assertEquals("LAVENDER", c.getString(2))
            assertEquals("LITERATA", c.getString(3)); assertEquals("08:30", c.getString(4))
        }
    }

    // ------------------------------------------------------------------ v13 -> v14 (v0.5.4 Phase 2)

    /** v13 fixture with a JOURNAL task (+ LOGGED occurrence + REPLIED event) AND a FOOD task
     *  (+ occurrence + event), plus a habit and app_settings. The D5 wipe must remove only the
     *  JOURNAL rows. */
    private fun androidx.sqlite.db.SupportSQLiteDatabase.seedV13WithJournal() {
        execSQL(
            "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id,type,local_date) " +
                "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL',NULL)"
        )
        execSQL(
            "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                "VALUES ('food1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001)"
        )
        execSQL(
            "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                "VALUES ('jrnl1','Journal','JOURNAL','AUTO','book',1,'21:00','',0,10,2002)"
        )
        // FOOD occurrence + event — must SURVIVE the migration untouched.
        execSQL(
            "INSERT INTO food_med_occurrences (id,task_id,scheduled_for,status,snooze_count," +
                "response_text,responded_at,notification_id,created_at,description,local_date) " +
                "VALUES ('food1:1710000600000','food1',1710000600000,'LOGGED',0,'soup',1710000700000,2001,1,NULL,'2024-03-09')"
        )
        execSQL(
            "INSERT INTO food_med_events (occurrence_id,action,timestamp,item_id) " +
                "VALUES ('food1:1710000600000','REPLIED',1710000700000,'food1')"
        )
        // JOURNAL occurrence + event — must be DELETED (D5).
        execSQL(
            "INSERT INTO food_med_occurrences (id,task_id,scheduled_for,status,snooze_count," +
                "response_text,responded_at,notification_id,created_at,description,local_date) " +
                "VALUES ('jrnl1:1710004200000','jrnl1',1710004200000,'LOGGED',0,'a good day'," +
                "1710004300000,2002,1,'longer notes','2024-03-09')"
        )
        execSQL(
            "INSERT INTO food_med_events (occurrence_id,action,timestamp,item_id) " +
                "VALUES ('jrnl1:1710004200000','REPLIED',1710004300000,'jrnl1')"
        )
        execSQL(
            "INSERT INTO habit_occurrences (id,habit_id,scheduled_for,status,snooze_count," +
                "responded_at,notification_id,created_at,local_date) " +
                "VALUES ('h1:1710000000000','h1',1710000000000,'COMPLETED',0,1710000005000,1001,1,'2024-03-09')"
        )
        execSQL(
            "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                "VALUES (1,15,1,'Alex','LAVENDER',1,'/tmp/p.jpg','LITERATA','08:30')"
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrate13To14_createsJournalQuestionsTableAndSeedsOneRow() {
        helper.createDatabase(TEST_DB, 13).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)
        db.query("SELECT id, text, position FROM journal_questions").use { c ->
            assertEquals(1, c.count)
            assertTrue(c.moveToFirst())
            assertEquals("seed-default-0", c.getString(0))
            assertEquals("What's on your mind?", c.getString(1))
            assertEquals(0, c.getInt(2))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate13To14_addsQaJsonColumn() {
        helper.createDatabase(TEST_DB, 13).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)
        db.query("SELECT * FROM food_med_occurrences").use {
            assertTrue(it.columnNames.contains("qa_json"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate13To14_discardsJournalOccurrenceData_keepsFoodMed() {
        helper.createDatabase(TEST_DB, 13).apply { seedV13WithJournal(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)

        // JOURNAL task's occurrence + event: GONE.
        db.query("SELECT COUNT(*) FROM food_med_occurrences WHERE task_id = 'jrnl1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM food_med_events WHERE occurrence_id = 'jrnl1:1710004200000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        // The JOURNAL *task* row itself is kept (definitions are untouched by this migration).
        db.query("SELECT COUNT(*) FROM food_med_tasks WHERE id = 'jrnl1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0))
        }
        // FOOD task's occurrence + event: INTACT, every value preserved.
        db.query(
            "SELECT response_text, status, responded_at, local_date FROM food_med_occurrences WHERE id = 'food1:1710000600000'"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("soup", c.getString(0))
            assertEquals("LOGGED", c.getString(1))
            assertEquals(1710000700000L, c.getLong(2))
            assertEquals("2024-03-09", c.getString(3))
        }
        db.query("SELECT action, item_id FROM food_med_events WHERE occurrence_id = 'food1:1710000600000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("REPLIED", c.getString(0)); assertEquals("food1", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate13To14_keepsEveryV13Row() {
        helper.createDatabase(TEST_DB, 13).apply { seedV13WithJournal(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)

        db.query("SELECT title, type FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("Stretch", c.getString(0)); assertEquals("INDIVIDUAL", c.getString(1))
        }
        db.query("SELECT status, local_date FROM habit_occurrences WHERE id = 'h1:1710000000000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("COMPLETED", c.getString(0)); assertEquals("2024-03-09", c.getString(1))
        }
        db.query("SELECT label FROM food_med_tasks WHERE id = 'food1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("Lunch", c.getString(0))
        }
        db.query("SELECT response_text, local_date FROM food_med_occurrences WHERE id = 'food1:1710000600000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("soup", c.getString(0)); assertEquals("2024-03-09", c.getString(1))
        }
        db.query("SELECT default_snooze_minutes, user_name, accent_color, font_choice, habit_checkin_time FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(15, c.getInt(0)); assertEquals("Alex", c.getString(1)); assertEquals("LAVENDER", c.getString(2))
            assertEquals("LITERATA", c.getString(3)); assertEquals("08:30", c.getString(4))
        }
    }

    // ------------------------------------------------------------------ v14 -> v15 (v0.5.5)

    @Test
    @Throws(IOException::class)
    fun migrate14To15_addsStreakColumns() {
        helper.createDatabase(TEST_DB, 14).apply {
            execSQL(
                "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id,type) " +
                    "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 15, true, MIGRATION_14_15)

        db.query("SELECT * FROM habits").use { c ->
            assertTrue(c.columnNames.contains("streak_started_at"))
            assertTrue(c.columnNames.contains("streak_longest"))
        }
        // An existing v14 habit row reads streak_longest = 0, streak_started_at = null.
        db.query("SELECT streak_started_at, streak_longest FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertEquals(0, c.getInt(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To15() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 15, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15
        )
    }

    // ------------------------------------------------------------------ v15 -> v16 (Customization)

    @Test
    @Throws(IOException::class)
    fun migrate15To16_addsAllCustomizationColumns() {
        helper.createDatabase(TEST_DB, 15).apply {
            execSQL(
                "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id,type," +
                    "streak_started_at,streak_longest) " +
                    "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL',NULL,0)"
            )
            execSQL(
                "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id) " +
                    "VALUES ('t1','Lunch','FOOD','AUTO','restaurant',1,'12:00','',0,10,2001)"
            )
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                    "VALUES (1,10,1,'Alex','LAVENDER',1,'/tmp/p.jpg','LITERATA','08:30')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 16, true, MIGRATION_15_16)

        val settingsCols = listOf(
            "week_start", "clock_24h", "calendar_default_expanded", "greeting_tone",
            "greeting_time_word", "hero_style", "habit_sort", "intake_sort", "habit_show_archived",
            "intake_show_archived", "home_hide_resolved", "reduce_motion", "quiet_hours_enabled",
            "quiet_start", "quiet_end", "streak_mode", "show_streaks", "streak_rest_days",
            "default_landing_tab", "nav_tabs"
        )
        db.query("SELECT * FROM app_settings WHERE id = 1").use { c ->
            settingsCols.forEach { assertTrue("missing $it", c.columnNames.contains(it)) }
            assertTrue(c.moveToFirst())
            // New columns read their SQL defaults on the pre-existing row.
            assertEquals("MONDAY", c.getString(c.getColumnIndex("week_start")))
            assertEquals(0, c.getInt(c.getColumnIndex("clock_24h")))
            assertEquals(0, c.getInt(c.getColumnIndex("calendar_default_expanded")))
            assertEquals("WARM", c.getString(c.getColumnIndex("greeting_tone")))
            assertEquals(1, c.getInt(c.getColumnIndex("greeting_time_word")))
            assertEquals("COUNT_LEFT", c.getString(c.getColumnIndex("hero_style")))
            assertEquals("ADDED", c.getString(c.getColumnIndex("habit_sort")))
            assertEquals("ADDED", c.getString(c.getColumnIndex("intake_sort")))
            assertEquals(0, c.getInt(c.getColumnIndex("home_hide_resolved")))
            assertEquals(0, c.getInt(c.getColumnIndex("reduce_motion")))
            assertEquals(0, c.getInt(c.getColumnIndex("quiet_hours_enabled")))
            assertEquals("22:00", c.getString(c.getColumnIndex("quiet_start")))
            assertEquals("07:00", c.getString(c.getColumnIndex("quiet_end")))
            assertEquals("STRICT", c.getString(c.getColumnIndex("streak_mode")))
            assertEquals(1, c.getInt(c.getColumnIndex("show_streaks")))
            assertEquals("", c.getString(c.getColumnIndex("streak_rest_days")))
            assertEquals("home", c.getString(c.getColumnIndex("default_landing_tab")))
            assertEquals("home,routines,foodmed", c.getString(c.getColumnIndex("nav_tabs")))
            // Pre-existing values untouched.
            assertEquals("Alex", c.getString(c.getColumnIndex("user_name")))
            assertEquals("08:30", c.getString(c.getColumnIndex("habit_checkin_time")))
        }
        // rec 8 nullable columns present + NULL on a pre-existing row.
        db.query("SELECT prompt_message, motivation FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.columnNames.contains("prompt_message"))
            assertTrue(c.columnNames.contains("motivation"))
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertTrue(c.isNull(1))
        }
        db.query("SELECT motivation FROM food_med_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.columnNames.contains("motivation"))
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To16() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 16, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16
        )
    }

    // ------------------------------------------------------------------ v16 -> v17 (Journal-as-habit)

    /** v16 fixture with ALL FOUR `food_med_tasks.type` values (FOOD/MED/CUSTOM/JOURNAL), each with
     *  one occurrence + one event, plus a habit, plus one journal_questions row. The migration must
     *  purge ONLY the JOURNAL task and its children — FOOD/MED/CUSTOM survive byte-for-byte. */
    private fun androidx.sqlite.db.SupportSQLiteDatabase.seedV16WithAllTaskTypes() {
        execSQL(
            "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                "active_days_json,is_archived,snooze_interval_minutes,notification_id,type," +
                "streak_started_at,streak_longest,prompt_message,motivation) " +
                "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL',NULL,0,NULL,NULL)"
        )
        execSQL(
            "INSERT INTO habit_occurrences (id,habit_id,scheduled_for,status,snooze_count," +
                "responded_at,notification_id,created_at,local_date) " +
                "VALUES ('h1:1710000000000','h1',1710000000000,'COMPLETED',0,1710000005000,1001,1,'2024-03-09')"
        )
        listOf("food1" to "FOOD", "med1" to "MED", "custom1" to "CUSTOM", "jrnl1" to "JOURNAL")
            .forEachIndexed { i, (id, type) ->
                val notifId = 3000 + i
                execSQL(
                    "INSERT INTO food_med_tasks (id,label,type,color_tag,icon_key,created_at,times_json," +
                        "active_days_json,is_archived,snooze_interval_minutes,notification_id,custom_category," +
                        "prompt_message,default_red_flag,default_suspected_food,default_outside_food,motivation) " +
                        "VALUES ('$id','Label $id','$type','AUTO','restaurant',1,'12:00','',0,10,$notifId," +
                        "NULL,NULL,NULL,NULL,NULL,NULL)"
                )
                execSQL(
                    "INSERT INTO food_med_occurrences (id,task_id,scheduled_for,status,snooze_count," +
                        "response_text,responded_at,notification_id,created_at,description,red_flag," +
                        "suspected_food,outside_food,local_date,qa_json) " +
                        "VALUES ('$id:1710000600000','$id',1710000600000,'LOGGED',0,'ans',1710000700000," +
                        "$notifId,1,NULL,NULL,NULL,NULL,'2024-03-09',NULL)"
                )
                execSQL(
                    "INSERT INTO food_med_events (occurrence_id,action,timestamp,item_id) " +
                        "VALUES ('$id:1710000600000','REPLIED',1710000700000,'$id')"
                )
            }
        execSQL(
            "INSERT INTO journal_questions (id,text,position) VALUES ('seed-default-0','What''s on your mind?',0)"
        )
        execSQL(
            "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                "VALUES (1,15,1,'Alex','LAVENDER',1,'/tmp/p.jpg','LITERATA','08:30')"
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrate16To17_addsJournalColumns() {
        helper.createDatabase(TEST_DB, 16).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17)
        db.query("SELECT * FROM habits").use {
            assertTrue(it.columnNames.contains("journal_questions_json"))
        }
        db.query("SELECT * FROM habit_occurrences").use {
            assertTrue(it.columnNames.contains("qa_json"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate16To17_newHabitColumnDefaultsToEmptyString() {
        helper.createDatabase(TEST_DB, 16).apply {
            execSQL(
                "INSERT INTO habits (id,title,description,color_tag,icon_key,created_at,times_json," +
                    "active_days_json,is_archived,snooze_interval_minutes,notification_id,type," +
                    "streak_started_at,streak_longest,prompt_message,motivation) " +
                    "VALUES ('h1','Stretch','','AUTO','task',1,'07:00','',0,10,1001,'INDIVIDUAL',NULL,0,NULL,NULL)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17)
        db.query("SELECT journal_questions_json FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate16To17_purgesOnlyJournalTaskAndItsChildren_childrenBeforeParent() {
        helper.createDatabase(TEST_DB, 16).apply { seedV16WithAllTaskTypes(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17)

        // JOURNAL task + its occurrence + its event: ALL gone.
        db.query("SELECT COUNT(*) FROM food_med_tasks WHERE type = 'JOURNAL'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM food_med_occurrences WHERE task_id = 'jrnl1'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM food_med_events WHERE occurrence_id = 'jrnl1:1710000600000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        // No orphans: total food_med_events / food_med_occurrences row counts drop by exactly 1 each
        // (only the JOURNAL row's children), from the 4 tasks seeded.
        db.query("SELECT COUNT(*) FROM food_med_tasks").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(3, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM food_med_occurrences").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(3, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM food_med_events").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(3, c.getInt(0))
        }
        // FOOD/MED/CUSTOM rows are byte-for-byte untouched.
        for (id in listOf("food1", "med1", "custom1")) {
            db.query("SELECT label FROM food_med_tasks WHERE id = '$id'").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("Label $id", c.getString(0))
            }
            db.query("SELECT response_text, status FROM food_med_occurrences WHERE id = '$id:1710000600000'").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("ans", c.getString(0)); assertEquals("LOGGED", c.getString(1))
            }
            db.query("SELECT action FROM food_med_events WHERE occurrence_id = '$id:1710000600000'").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("REPLIED", c.getString(0))
            }
        }
        // Habit rows (a wholly different table) are untouched.
        db.query("SELECT status FROM habit_occurrences WHERE id = 'h1:1710000000000'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals("COMPLETED", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate16To17_dropsJournalQuestionsTable() {
        helper.createDatabase(TEST_DB, 16).apply { seedV16WithAllTaskTypes(); close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17)
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='journal_questions'").use { c ->
            assertEquals(0, c.count)
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To17() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 17, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17
        )
    }

    // ------------------------------------------------------------------ v17 -> v18 (3-axis accent)

    @Test
    @Throws(IOException::class)
    fun migrate17To18_addsHabitsAndIntakeAccentColumns() {
        helper.createDatabase(TEST_DB, 17).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 18, true, MIGRATION_17_18)
        db.query("SELECT * FROM app_settings").use {
            assertTrue(it.columnNames.contains("habits_accent_color"))
            assertTrue(it.columnNames.contains("intake_accent_color"))
        }
    }

    /** The load-bearing one: an existing user's single accent must survive as BOTH new columns,
     *  not silently reset to the new fresh-install LAVENDER default (SD-2). */
    @Test
    @Throws(IOException::class)
    fun migrate17To18_copiesExistingAccentIntoBothNewColumns() {
        helper.createDatabase(TEST_DB, 17).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 18, true, MIGRATION_17_18)
        db.query("SELECT accent_color, habits_accent_color, intake_accent_color FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("CORAL", c.getString(0))
            assertEquals("CORAL", c.getString(1))
            assertEquals("CORAL", c.getString(2))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To18() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 18, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18
        )
    }

    // ------------------------------------------------------------------ v18 -> v19 (check-for-updates toggle)

    @Test
    @Throws(IOException::class)
    fun migrate18To19_addsCheckForUpdatesEnabledColumn() {
        helper.createDatabase(TEST_DB, 18).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 19, true, MIGRATION_18_19)
        db.query("SELECT * FROM app_settings").use {
            assertTrue(it.columnNames.contains("check_for_updates_enabled"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate18To19_defaultsToEnabled() {
        helper.createDatabase(TEST_DB, 18).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 19, true, MIGRATION_18_19)
        db.query("SELECT check_for_updates_enabled FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To19() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 19, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19
        )
    }

    // ------------------------------------------------------------------ v19 -> v20 (UX overhaul: theme_mode)

    @Test
    @Throws(IOException::class)
    fun migrate19To20_addsThemeModeColumn() {
        helper.createDatabase(TEST_DB, 19).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 20, true, MIGRATION_19_20)
        db.query("SELECT * FROM app_settings").use {
            assertTrue(it.columnNames.contains("theme_mode"))
        }
    }

    /** The load-bearing one: a pre-existing app_settings row must come out of the migration with
     *  theme_mode = 'DARK' and every other column byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate19To20_preservesRowsAndDefaultsDark() {
        helper.createDatabase(TEST_DB, 19).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 20, true, MIGRATION_19_20)
        db.query(
            "SELECT theme_mode, default_snooze_minutes, user_name, accent_color, font_choice, " +
                "habit_checkin_time, check_for_updates_enabled FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("DARK", c.getString(0))
            assertEquals(15, c.getInt(1))
            assertEquals("Alex", c.getString(2))
            assertEquals("CORAL", c.getString(3))
            assertEquals("LITERATA", c.getString(4))
            assertEquals("08:30", c.getString(5))
            assertEquals(0, c.getInt(6))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To20() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 20, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20
        )
    }

    // ------------------------------------------------------------- v20 -> v21 (UX refinement round)

    @Test
    @Throws(IOException::class)
    fun migrate20To21_addsDarkLightStyleAndCornerScaleColumns() {
        helper.createDatabase(TEST_DB, 20).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 21, true, MIGRATION_20_21)
        db.query("SELECT * FROM app_settings").use {
            assertTrue(it.columnNames.contains("dark_style"))
            assertTrue(it.columnNames.contains("light_style"))
            assertTrue(it.columnNames.contains("corner_scale"))
        }
    }

    /** The load-bearing one: a pre-existing app_settings row must come out of the migration with
     *  dark_style = 'CHARCOAL', light_style = 'PAPER', corner_scale = 1.0, and every other
     *  column byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate20To21_preservesRowsAndDefaultsToTodaysLook() {
        helper.createDatabase(TEST_DB, 20).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled,theme_mode) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0,'LIGHT')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 21, true, MIGRATION_20_21)
        db.query(
            "SELECT dark_style, light_style, corner_scale, theme_mode, user_name, accent_color " +
                "FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("CHARCOAL", c.getString(0))
            assertEquals("PAPER", c.getString(1))
            assertEquals(1.0, c.getDouble(2), 0.0001)
            assertEquals("LIGHT", c.getString(3))
            assertEquals("Alex", c.getString(4))
            assertEquals("CORAL", c.getString(5))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To21() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 21, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21
        )
    }

    // ------------------------------------------------------------- v21 -> v22 (Round A — Workout mode)

    /**
     * A9 (§3.5) — the six new tables + five new `app_settings` columns +
     * `workout_sessions.routine_id` all exist. R18's not-null guard extends to the five
     * `workout_routine_exercises` target columns (Ri3): a `NOT NULL DEFAULT 0` there would
     * destroy the distinction between "no target" and "a target of zero".
     */
    @Test
    @Throws(IOException::class)
    fun migrate21To22() {
        helper.createDatabase(TEST_DB, 21).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 22, true, MIGRATION_21_22)

        val newTables = setOf(
            "exercises", "workout_sessions", "workout_exercises", "workout_sets",
            "workout_routines", "workout_routine_exercises"
        )
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN " +
                "('exercises','workout_sessions','workout_exercises','workout_sets'," +
                "'workout_routines','workout_routine_exercises')"
        ).use { c ->
            val found = HashSet<String>()
            while (c.moveToNext()) found += c.getString(0)
            assertEquals(newTables, found)
        }

        db.query("SELECT * FROM app_settings").use { c ->
            listOf(
                "weight_unit", "workout_accent_color", "rest_timer_default_seconds",
                "workout_hint_state", "workout_today_card_enabled",
                // Feature addition (post-A6) — same still-unshipped MIGRATION_21_22.
                "default_exercise_group"
            ).forEach { assertTrue("missing column $it", c.columnNames.contains(it)) }
        }
        // default_exercise_group is nullable with no schema default (mirrors profile_photo_path).
        db.query("PRAGMA table_info(app_settings)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            val notNullIdx = c.getColumnIndex("notnull")
            while (c.moveToNext()) {
                if (c.getString(nameIdx) == "default_exercise_group") {
                    assertTrue("default_exercise_group must be nullable", c.getInt(notNullIdx) == 0)
                }
            }
        }
        db.query("SELECT * FROM workout_sessions").use { c ->
            assertTrue(c.columnNames.contains("routine_id"))
        }

        // Ri3/R18 — none of the five target columns may be NOT NULL.
        db.query("PRAGMA table_info(workout_routine_exercises)").use { c ->
            val notNullByName = HashMap<String, Boolean>()
            val nameIdx = c.getColumnIndex("name")
            val notNullIdx = c.getColumnIndex("notnull")
            while (c.moveToNext()) {
                notNullByName[c.getString(nameIdx)] = c.getInt(notNullIdx) != 0
            }
            listOf(
                "target_sets", "target_reps", "target_weight_kg",
                "target_duration_seconds", "target_distance_meters"
            ).forEach { col ->
                assertTrue("$col must be nullable (Ri3)", notNullByName[col] == false)
            }
        }
    }

    /** A pre-existing app_settings row must come out of the migration with every new column at
     *  its declared default, and every existing column byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate21To22_preservesExistingRowsAndDefaults() {
        helper.createDatabase(TEST_DB, 21).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled,theme_mode," +
                    "dark_style,light_style,corner_scale) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0,'LIGHT'," +
                    "'CHARCOAL','PAPER',1.0)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 22, true, MIGRATION_21_22)
        db.query(
            "SELECT user_name, weight_unit, workout_accent_color, rest_timer_default_seconds, " +
                "workout_hint_state, workout_today_card_enabled FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
            assertEquals("KG", c.getString(1))
            assertEquals("CORAL", c.getString(2))
            assertEquals(0, c.getInt(3))
            assertEquals(0, c.getInt(4))
            assertEquals(1, c.getInt(5))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To22() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 22, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22
        )
    }

    /** v22 -> v23 — only `workout_accent_color`'s schema DEFAULT changes (CORAL -> AMBER); a
     *  pre-existing row's own stored value must come through untouched, and a row that never
     *  touched the Beast Mode accent picker still reads whatever v22 had already defaulted it to
     *  (CORAL) rather than retroactively becoming AMBER. */
    @Test
    @Throws(IOException::class)
    fun migrate22To23_preservesExistingWorkoutAccentColor() {
        helper.createDatabase(TEST_DB, 22).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled,theme_mode," +
                    "dark_style,light_style,corner_scale,weight_unit,workout_accent_color," +
                    "rest_timer_default_seconds,workout_hint_state,workout_today_card_enabled) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0,'LIGHT'," +
                    "'CHARCOAL','PAPER',1.0,'KG','CORAL',0,0,1)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 23, true, MIGRATION_22_23)
        db.query("SELECT user_name, workout_accent_color FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
            assertEquals("CORAL", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To23() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 23, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23
        )
    }

    /** B2 (§7.2/§0.1) — `MIGRATION_23_24`, DB v23 -> v24: `health_days`, `health_sessions` +
     *  `app_settings.health_tab_last_mode`. Additive only. */
    @Test
    @Throws(IOException::class)
    fun migrate23To24() {
        helper.createDatabase(TEST_DB, 23).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 24, true, MIGRATION_23_24)

        val newTables = setOf("health_days", "health_sessions")
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN ('health_days','health_sessions')"
        ).use { c ->
            val found = HashSet<String>()
            while (c.moveToNext()) found += c.getString(0)
            assertEquals(newTables, found)
        }

        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing column health_tab_last_mode", c.columnNames.contains("health_tab_last_mode"))
        }

        // Ri3/R18 — none of health_days' metric columns may be NOT NULL (nullable == "no data",
        // never collapsed into zero). updated_at is deliberately excluded — it is bookkeeping, not
        // a metric value.
        db.query("PRAGMA table_info(health_days)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            val notNullIdx = c.getColumnIndex("notnull")
            val exemptColumns = setOf("local_date", "updated_at")
            while (c.moveToNext()) {
                val name = c.getString(nameIdx)
                if (name !in exemptColumns) {
                    assertTrue("health_days.$name must be nullable", c.getInt(notNullIdx) == 0)
                }
            }
        }
    }

    /** HEALTH_VITALS_RICHNESS_PLAN.md §2/§7 V1 — `MIGRATION_24_25`, DB v24 -> v25: two new
     *  nullable `health_days` columns (SpO2 min/max) + the new `health_weight_readings` table. */
    @Test
    @Throws(IOException::class)
    fun migrate24To25() {
        helper.createDatabase(TEST_DB, 24).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 25, true, MIGRATION_24_25)

        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'health_weight_readings'"
        ).use { c -> assertTrue("missing table health_weight_readings", c.moveToNext()) }

        db.query("SELECT * FROM health_days").use { c ->
            assertTrue(c.columnNames.contains("spo2_min_percent"))
            assertTrue(c.columnNames.contains("spo2_max_percent"))
        }

        // Ri3/R18 — the new health_days columns are metrics too, so nullable, same rule as every
        // other column on this table.
        db.query("PRAGMA table_info(health_days)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            val notNullIdx = c.getColumnIndex("notnull")
            while (c.moveToNext()) {
                val name = c.getString(nameIdx)
                if (name == "spo2_min_percent" || name == "spo2_max_percent") {
                    assertTrue("health_days.$name must be nullable", c.getInt(notNullIdx) == 0)
                }
            }
        }

        // health_weight_readings.weight_kg IS NOT NULL by design (§2) — a row's whole reason to
        // exist is a reading that happened.
        db.query("PRAGMA table_info(health_weight_readings)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            val notNullIdx = c.getColumnIndex("notnull")
            while (c.moveToNext()) {
                if (c.getString(nameIdx) == "weight_kg") {
                    assertTrue("health_weight_readings.weight_kg must be NOT NULL", c.getInt(notNullIdx) == 1)
                }
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To24() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 24, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To25() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 25, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25
        )
    }

    /** DAILY_REPORT_PLAN.md §3.6/§2 — `MIGRATION_25_26`, DB v25 -> v26: the new
     *  `daily_report_ai_summaries` table, plus the `nav_tabs` backfill that appends the new
     *  `"report"` tab id to every existing row that doesn't already have it. */
    @Test
    @Throws(IOException::class)
    fun migrate25To26_addsTableAndBackfillsNavTabs() {
        helper.createDatabase(TEST_DB, 25).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled,theme_mode," +
                    "dark_style,light_style,corner_scale,weight_unit,workout_accent_color," +
                    "rest_timer_default_seconds,workout_hint_state,workout_today_card_enabled,nav_tabs) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0,'LIGHT'," +
                    "'CHARCOAL','PAPER',1.0,'KG','CORAL',0,0,1,'home,foodmed')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 26, true, MIGRATION_25_26)

        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'daily_report_ai_summaries'"
        ).use { c -> assertTrue("missing table daily_report_ai_summaries", c.moveToNext()) }

        db.query("PRAGMA table_info(daily_report_ai_summaries)").use { c ->
            val cols = HashSet<String>()
            while (c.moveToNext()) cols += c.getString(c.getColumnIndex("name"))
            assertEquals(setOf("local_date", "provider", "model", "summary_text", "generated_at"), cols)
        }

        // A pre-existing row that had already hidden the Habits tab keeps that customization AND
        // gains the new tab, appended — not reset to the fresh-install default.
        db.query("SELECT user_name, nav_tabs FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
            assertEquals("home,foodmed,report", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To26() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 26, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26
        )
    }

    // ------------------------------------------------------------ v26 -> v27 (DAILY_REPORT_REDESIGN_PLAN.md §8)

    @Test
    @Throws(IOException::class)
    fun migrate26To27_addsFiveAiColumns() {
        helper.createDatabase(TEST_DB, 26).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 27, true, MIGRATION_26_27)
        db.query("SELECT * FROM app_settings").use { c ->
            listOf(
                "ai_meta_prompt", "ai_report_categories", "ai_chat_range_start",
                "ai_chat_range_end", "ai_chat_categories"
            ).forEach { assertTrue("missing $it", c.columnNames.contains(it)) }
        }
    }

    /** The load-bearing one: a pre-existing app_settings row must come out of the migration with
     *  every new column at its SQL default, and every pre-existing column byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate26To27_preservesRowsAndDefaultsToBlankPrompt_allCategoriesOn() {
        helper.createDatabase(TEST_DB, 26).apply {
            execSQL(
                "INSERT INTO app_settings (id,default_snooze_minutes,onboarding_completed,user_name," +
                    "accent_color,notif_permission_asked,profile_photo_path,font_choice,habit_checkin_time," +
                    "habits_accent_color,intake_accent_color,check_for_updates_enabled,theme_mode," +
                    "dark_style,light_style,corner_scale,weight_unit,workout_accent_color," +
                    "rest_timer_default_seconds,workout_hint_state,workout_today_card_enabled,nav_tabs) " +
                    "VALUES (1,15,1,'Alex','CORAL',1,'/tmp/p.jpg','LITERATA','08:30','CORAL','CORAL',0,'LIGHT'," +
                    "'CHARCOAL','PAPER',1.0,'KG','CORAL',0,0,1,'home,foodmed,report')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 27, true, MIGRATION_26_27)
        db.query(
            "SELECT ai_meta_prompt, ai_report_categories, ai_chat_range_start, ai_chat_range_end, " +
                "ai_chat_categories, user_name, nav_tabs FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("", c.getString(0))
            assertEquals("WORKOUT,HEALTH,INTAKE,TODO", c.getString(1))
            assertEquals("", c.getString(2))
            assertEquals("", c.getString(3))
            assertEquals("WORKOUT,HEALTH,INTAKE,TODO", c.getString(4))
            assertEquals("Alex", c.getString(5))
            assertEquals("home,foodmed,report", c.getString(6))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To27() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 27, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27
        )
    }

    // ------------------------------------------------------------ v27 -> v28 (BEAST_HEALTH_REPORT_AUDIT.md M4)

    @Test
    @Throws(IOException::class)
    fun migrate27To28_addsSettingsFingerprintColumn() {
        helper.createDatabase(TEST_DB, 27).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 28, true, MIGRATION_27_28)
        db.query("SELECT * FROM daily_report_ai_summaries").use { c ->
            assertTrue("missing settings_fingerprint", c.columnNames.contains("settings_fingerprint"))
        }
    }

    /** The load-bearing one: a pre-existing summary row must come out of the migration with the
     *  new column NULL (never a fabricated value — no fingerprint was ever recorded for it) and
     *  every pre-existing column byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate27To28_preservesRowsAndDefaultsToNullFingerprint() {
        helper.createDatabase(TEST_DB, 27).apply {
            execSQL(
                "INSERT INTO daily_report_ai_summaries (local_date,provider,model,summary_text,generated_at) " +
                    "VALUES ('2026-09-01','OPENAI','gpt-4o','Summary text',1700000000000)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 28, true, MIGRATION_27_28)
        db.query(
            "SELECT settings_fingerprint, provider, model, summary_text, generated_at " +
                "FROM daily_report_ai_summaries WHERE local_date = '2026-09-01'"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertTrue("expected NULL fingerprint for a pre-existing row", c.isNull(0))
            assertEquals("OPENAI", c.getString(1))
            assertEquals("gpt-4o", c.getString(2))
            assertEquals("Summary text", c.getString(3))
            assertEquals(1700000000000L, c.getLong(4))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To28() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 28, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28
        )
    }

    // ------------------------------------------------------------ v28 -> v29 (AI_CHAT_PROMPT_EXCLUSIONS_HEALTH_CARDS_PLAN.md §1/§2)

    @Test
    @Throws(IOException::class)
    fun migrate28To29_addsChatMetaPromptColumnAndExclusionsTable() {
        helper.createDatabase(TEST_DB, 28).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 29, true, MIGRATION_28_29)
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing ai_chat_meta_prompt", c.columnNames.contains("ai_chat_meta_prompt"))
        }
        db.query("SELECT * FROM ai_exclusions").use { c ->
            assertTrue(c.columnNames.contains("scope"))
            assertTrue(c.columnNames.contains("kind"))
            assertTrue(c.columnNames.contains("target_id"))
            assertTrue(c.columnNames.contains("created_at"))
        }
    }

    /** S3 — an existing `ai_meta_prompt` value is copied into the new `ai_chat_meta_prompt` column
     *  so Chat keeps behaving exactly as before until the user edits the new Chat box; every other
     *  pre-existing column stays byte-for-byte intact. */
    @Test
    @Throws(IOException::class)
    fun migrate28To29_copiesAiMetaPromptIntoChatMetaPromptAndPreservesRows() {
        helper.createDatabase(TEST_DB, 28).apply {
            execSQL(
                "UPDATE app_settings SET ai_meta_prompt = 'Keep it short', user_name = 'Alex' WHERE id = 1"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 29, true, MIGRATION_28_29)
        db.query("SELECT ai_meta_prompt, ai_chat_meta_prompt, user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Keep it short", c.getString(0))
            assertEquals("Keep it short", c.getString(1))
            assertEquals("Alex", c.getString(2))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate28To29_exclusionsTableAcceptsInserts() {
        helper.createDatabase(TEST_DB, 28).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 29, true, MIGRATION_28_29)
        db.execSQL(
            "INSERT INTO ai_exclusions (scope, kind, target_id, created_at) " +
                "VALUES ('CHAT', 'HABIT', 'h1', 1700000000000)"
        )
        db.query("SELECT scope, kind, target_id, created_at FROM ai_exclusions WHERE target_id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("CHAT", c.getString(0))
            assertEquals("HABIT", c.getString(1))
            assertEquals("h1", c.getString(2))
            assertEquals(1700000000000L, c.getLong(3))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To29() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 29, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29
        )
    }

    // ------------------------------------------------------------ v29 -> v30 (Health tab card visibility)

    @Test
    @Throws(IOException::class)
    fun migrate29To30_addsHealthHiddenCardsColumn() {
        helper.createDatabase(TEST_DB, 29).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 30, true, MIGRATION_29_30)
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing health_hidden_cards", c.columnNames.contains("health_hidden_cards"))
        }
        db.query("SELECT health_hidden_cards FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate29To30_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 29).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 30, true, MIGRATION_29_30)
        db.query("SELECT user_name, health_hidden_cards FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
            assertEquals("", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To30() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 30, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29,
            MIGRATION_29_30
        )
    }

    // ------------------------------------------------------------ v30 -> v31 (Hydration habit)
    // DI-2 fix (AUDIT_2026-09-16.md) — this migration shipped with no dedicated test at all; only
    // `fullOpenAtLatestVersion()` touched it, and that test builds a database from scratch at the
    // target version, where no migration ever runs — it asserted nothing. `MIGRATION_30_31` was
    // hand-verified correct against `31.json` at audit time; these tests make that verification
    // durable.

    @Test
    @Throws(IOException::class)
    fun migrate30To31_addsHydrationTableAndSettingsColumns() {
        helper.createDatabase(TEST_DB, 30).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, MIGRATION_30_31)
        db.query("SELECT * FROM hydration_days").use { c ->
            assertTrue(c.columnNames.contains("local_date"))
            assertTrue(c.columnNames.contains("amount_ml"))
            assertTrue(c.columnNames.contains("updated_at"))
        }
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing hydration_enabled", c.columnNames.contains("hydration_enabled"))
            assertTrue("missing hydration_goal_ml", c.columnNames.contains("hydration_goal_ml"))
            assertTrue("missing hydration_unit", c.columnNames.contains("hydration_unit"))
            assertTrue("missing hydration_enabled_since", c.columnNames.contains("hydration_enabled_since"))
        }
        db.query(
            "SELECT hydration_enabled, hydration_goal_ml, hydration_unit, hydration_enabled_since " +
                "FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals(2000, c.getInt(1))
            assertEquals("L", c.getString(2))
            assertEquals("", c.getString(3))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate30To31_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 30).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, MIGRATION_30_31)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
        db.execSQL(
            "INSERT INTO hydration_days (local_date, amount_ml, updated_at) VALUES ('2026-09-01', 1500, 1700000000000)"
        )
        db.query("SELECT amount_ml FROM hydration_days WHERE local_date = '2026-09-01'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1500, c.getInt(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To31() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 31, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
            MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29,
            MIGRATION_29_30, MIGRATION_30_31
        )
    }

    // ------------------------------------------------------------ v31 -> v32 (BEAST_MODE_ROUND_2026-09-16_PLAN.md §S1: items 2 + 12)

    @Test
    @Throws(IOException::class)
    fun migrate31To32_addsSessionPhotosTableAndPromptDismissedColumn() {
        helper.createDatabase(TEST_DB, 31).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 32, true, MIGRATION_31_32)
        db.query("SELECT * FROM workout_session_photos").use { c ->
            assertTrue(c.columnNames.contains("id"))
            assertTrue(c.columnNames.contains("session_id"))
            assertTrue(c.columnNames.contains("file_path"))
            assertTrue(c.columnNames.contains("order_index"))
            assertTrue(c.columnNames.contains("created_at"))
        }
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue(
                "missing exercise_details_prompt_dismissed",
                c.columnNames.contains("exercise_details_prompt_dismissed")
            )
        }
        db.query("SELECT exercise_details_prompt_dismissed FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate31To32_preservesExistingRowsAndAcceptsPhotoInserts() {
        helper.createDatabase(TEST_DB, 31).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 32, true, MIGRATION_31_32)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
        db.execSQL(
            "INSERT INTO workout_session_photos (id, session_id, file_path, order_index, created_at) " +
                "VALUES ('p1', 's1', '/data/workout_photos/workout_1.jpg', 0, 1700000000000)"
        )
        db.query("SELECT session_id, file_path FROM workout_session_photos WHERE id = 'p1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("s1", c.getString(0))
            assertEquals("/data/workout_photos/workout_1.jpg", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To32() {
        helper.createDatabase(TEST_DB, 3).close()
        // ALL_MIGRATIONS' first element is MIGRATION_2_3 — every migrateAll_3ToXX test in this file
        // starts the chain at v3 (schema v2 predates exportSchema=true, see this file's own header
        // comment), so it's dropped here exactly like it's simply never listed in the others.
        helper.runMigrationsAndValidate(TEST_DB, 32, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v33 -> v34 ([owner feedback, 2026-09-20])

    @Test
    @Throws(IOException::class)
    fun migrate33To34_addsHealthSourceAndBackfillColumns() {
        helper.createDatabase(TEST_DB, 33).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 34, true, MIGRATION_33_34)
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing health_source_activity", c.columnNames.contains("health_source_activity"))
            assertTrue("missing health_source_weight", c.columnNames.contains("health_source_weight"))
            assertTrue("missing health_source_nutrition", c.columnNames.contains("health_source_nutrition"))
            assertTrue(
                "missing activity_source_backfill_done",
                c.columnNames.contains("activity_source_backfill_done")
            )
        }
        db.query(
            "SELECT health_source_activity, health_source_weight, health_source_nutrition, " +
                "activity_source_backfill_done FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
            assertEquals(0, c.getInt(3))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate33To34_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 33).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 34, true, MIGRATION_33_34)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To34() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 34, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v34 -> v35 (owner feedback round 2, 2026-09-20)

    @Test
    @Throws(IOException::class)
    fun migrate34To35_addsPerMetricHealthSourceColumns() {
        helper.createDatabase(TEST_DB, 34).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 35, true, MIGRATION_34_35)
        db.query("SELECT * FROM app_settings").use { c ->
            listOf(
                "health_source_steps", "health_source_distance", "health_source_calories",
                "health_source_heart_rate", "health_source_spo2", "health_source_hydration"
            ).forEach { col -> assertTrue("missing $col", c.columnNames.contains(col)) }
        }
        db.query(
            "SELECT health_source_steps, health_source_distance, health_source_calories, " +
                "health_source_heart_rate, health_source_spo2, health_source_hydration FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            for (i in 0..5) assertTrue(c.isNull(i))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate34To35_seedsFromOldCombinedActivitySource() {
        helper.createDatabase(TEST_DB, 34).apply {
            execSQL("UPDATE app_settings SET health_source_activity = 'com.mi.health' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 35, true, MIGRATION_34_35)
        db.query(
            "SELECT health_source_steps, health_source_distance, health_source_calories, " +
                "health_source_heart_rate, health_source_spo2, health_source_hydration FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            for (i in 0..5) assertEquals("com.mi.health", c.getString(i))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate34To35_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 34).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 35, true, MIGRATION_34_35)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To35() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 35, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v35 -> v36 (owner feedback round 3, 2026-09-20)

    @Test
    @Throws(IOException::class)
    fun migrate35To36_addsRankedHealthSourceColumns() {
        helper.createDatabase(TEST_DB, 35).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 36, true, MIGRATION_35_36)
        db.query("SELECT * FROM app_settings").use { c ->
            listOf(
                "health_source_steps_ranked", "health_source_distance_ranked",
                "health_source_calories_ranked", "health_source_heart_rate_ranked",
                "health_source_spo2_ranked", "health_source_hydration_ranked",
                "health_source_weight_ranked", "health_source_nutrition_ranked"
            ).forEach { col -> assertTrue("missing $col", c.columnNames.contains(col)) }
        }
        db.query(
            "SELECT health_source_steps_ranked, health_source_weight_ranked, " +
                "health_source_nutrition_ranked FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            for (i in 0..2) assertTrue(c.isNull(i))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate35To36_seedsFromOldSingularColumns() {
        helper.createDatabase(TEST_DB, 35).apply {
            execSQL("UPDATE app_settings SET health_source_steps = 'com.google.android.apps.fitness', health_source_weight = 'com.mi.health' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 36, true, MIGRATION_35_36)
        db.query(
            "SELECT health_source_steps_ranked, health_source_weight_ranked FROM app_settings WHERE id = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("com.google.android.apps.fitness", c.getString(0))
            assertEquals("com.mi.health", c.getString(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate35To36_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 35).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 36, true, MIGRATION_35_36)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To36() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 36, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v36 -> v37 (Hydration-as-Intake, 2026-09-20)

    @Test
    @Throws(IOException::class)
    fun migrate36To37_addsHydrationReminderColumns() {
        helper.createDatabase(TEST_DB, 36).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 37, true, MIGRATION_36_37)
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing hydration_reminder_time", c.columnNames.contains("hydration_reminder_time"))
            assertTrue("missing hydration_task_id", c.columnNames.contains("hydration_task_id"))
        }
        db.query("SELECT hydration_reminder_time, hydration_task_id FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("21:00", c.getString(0))
            assertTrue(c.isNull(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate36To37_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 36).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 37, true, MIGRATION_36_37)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To37() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 37, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v37 -> v38 (Firebase Storage photo backup, 2026-09-20)

    @Test
    @Throws(IOException::class)
    fun migrate37To38_addsCloudPhotoColumns() {
        helper.createDatabase(TEST_DB, 37).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 38, true, MIGRATION_37_38)
        db.query("SELECT * FROM workout_session_photos").use { c ->
            assertTrue("missing cloud_path", c.columnNames.contains("cloud_path"))
            assertTrue("missing cloud_uploaded_at", c.columnNames.contains("cloud_uploaded_at"))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate37To38_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 37).apply {
            execSQL(
                "INSERT INTO workout_session_photos (id, session_id, file_path, order_index, created_at) " +
                    "VALUES ('p1', 's1', '/tmp/p1.jpg', 0, 1000)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 38, true, MIGRATION_37_38)
        db.query("SELECT file_path, cloud_path, cloud_uploaded_at FROM workout_session_photos WHERE id = 'p1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("/tmp/p1.jpg", c.getString(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To38() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 38, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v32 -> v33 (activity source apps + rest sound)
    // 32.json was repaired in the audit round (it wrongly contained activity_source_apps);
    // this test proves the repaired file matches what MIGRATION_32_33 produces.

    @Test
    @Throws(IOException::class)
    fun migrate32To33_addsActivitySourceAppsAndRestSound() {
        helper.createDatabase(TEST_DB, 32).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 33, true, MIGRATION_32_33)
        db.query("SELECT * FROM health_days").use { c ->
            assertTrue("missing activity_source_apps", c.columnNames.contains("activity_source_apps"))
        }
        db.query("SELECT * FROM app_settings").use { c ->
            assertTrue("missing rest_timer_sound_uri", c.columnNames.contains("rest_timer_sound_uri"))
        }
    }

    // -------------------------------------------------- v38 -> v39 (cooldown / notification break)

    @Test
    @Throws(IOException::class)
    fun migrate38To39_addsCooldownColumnsWithDefaults() {
        helper.createDatabase(TEST_DB, 38).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 39, true, MIGRATION_38_39)
        db.query("SELECT cooldown_days, cooldown_until_epoch FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(7, c.getInt(0))
            assertEquals(0L, c.getLong(1))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate38To39_preservesExistingRows() {
        helper.createDatabase(TEST_DB, 38).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 39, true, MIGRATION_38_39)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To39() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 39, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v39 -> v40 (multi-day snooze + indexes)

    @Test
    @Throws(IOException::class)
    fun migrate39To40_addsStartedColumnSnoozeTableAndIndexes() {
        helper.createDatabase(TEST_DB, 39).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex', cooldown_days = 12, cooldown_until_epoch = 99 WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 40, true, MIGRATION_39_40)
        db.query("SELECT user_name, cooldown_days, cooldown_until_epoch, cooldown_started_epoch FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
            assertEquals(12, c.getInt(1))
            assertEquals(99L, c.getLong(2))
            assertEquals(0L, c.getLong(3))
        }
        db.execSQL("INSERT INTO item_snoozes (item_id, item_type, started_epoch, until_epoch) VALUES ('h1', 'HABIT', 1, 2)")
        db.query("SELECT item_type, until_epoch FROM item_snoozes WHERE item_id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("HABIT", c.getString(0))
            assertEquals(2L, c.getLong(1))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name IN ('index_habit_occurrences_local_date', 'index_food_med_occurrences_local_date', 'index_habit_events_timestamp', 'index_food_med_events_timestamp')").use { c ->
            assertEquals(4, c.count)
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To40() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 40, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    // -------------------------------------------------- v40 -> v41 (Beast Mode Stretches)

    @Test
    @Throws(IOException::class)
    fun migrate40To41_createsStretchTablesWithDefaults() {
        helper.createDatabase(TEST_DB, 40).apply {
            execSQL("UPDATE app_settings SET user_name = 'Alex' WHERE id = 1")
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 41, true, MIGRATION_40_41)
        db.query("SELECT user_name FROM app_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Alex", c.getString(0))
        }
        db.execSQL("INSERT INTO stretches (id, name, duration_seconds, created_at, updated_at) VALUES ('s1', 'Neck', 30, 1, 2)")
        db.query("SELECT is_starter, repeats, notes FROM stretches WHERE id = 's1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
        }
        db.execSQL("INSERT INTO stretch_routines (id, name, created_at, updated_at) VALUES ('r1', 'Quick', 1, 2)")
        db.query("SELECT prep_seconds FROM stretch_routines WHERE id = 'r1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(5, c.getInt(0))
        }
        db.execSQL("INSERT INTO stretch_routine_items (id, routine_id, stretch_id, order_index) VALUES ('i1', 'r1', 's1', 0)")
        db.execSQL("INSERT INTO stretch_runs (id, local_date, started_at, ended_at, routine_name, status, total_stretches, completed_stretches, planned_seconds, active_seconds, created_at) VALUES ('u1', '2026-01-01', 1, 2, 'Quick', 'COMPLETED', 6, 6, 180, 200, 3)")
        db.execSQL("INSERT INTO stretch_tombstones (id, kind, deleted_at) VALUES ('s9', 'STRETCH', 5)")
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name IN ('index_stretch_routine_items_routine_id_order_index', 'index_stretch_routine_items_stretch_id', 'index_stretch_runs_local_date')").use { c ->
            assertEquals(3, c.count)
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To41() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(TEST_DB, 41, true, *ALL_MIGRATIONS.drop(1).toTypedArray())
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To8() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 8, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrateAll_3To9() {
        helper.createDatabase(TEST_DB, 3).close()
        helper.runMigrationsAndValidate(
            TEST_DB, 9, true,
            MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9
        )
    }

    /**
     * DI-2 fix (AUDIT_2026-09-16.md) — this test used to hand-list its own migrations and had
     * silently drifted stale at v28/29 (missing MIGRATION_29_30/30_31/31_32 entirely) with nothing
     * to catch it: building a database from scratch at the LATEST version never actually exercises
     * `addMigrations(...)` at all, so a stale list here asserted nothing about the newer
     * migrations. Now reads `ALL_MIGRATIONS` (Migrations.kt) — the same array
     * `DatabaseModule.provideDatabase` uses — so the two can never drift apart again; add a new
     * migration to that one array and both call sites stay correct.
     */
    @Test
    fun fullOpenAtLatestVersion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Room.databaseBuilder(context, AppDatabase::class.java, TEST_DB)
            .addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigrationFrom(1)
            .build()
            .apply { openHelper.writableDatabase; close() }
    }
}
