package com.eplaytime.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eplaytime.app.data.database.PlayTimeDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ScheduledTaskMigrationTest {
    @Test fun populatedV11PreservesEveryTableAndAddsScheduleDefaults() = migrate(11)
    @Test fun populatedV8RunsFullForwardMigrationChain() = migrate(8)

    private fun migrate(version: Int) = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "audia-migration-${UUID.randomUUID()}"
        val entities = JSONObject(instrumentation.context.assets.open(
            "com.eplaytime.app.data.database.PlayTimeDatabase/11.json"
        ).bufferedReader().use { it.readText() }).getJSONObject("database").getJSONArray("entities")
        val expected = mutableMapOf<String, Map<String, String?>>()
        var room: PlayTimeDatabase? = null
        try {
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    if (version == 8 && table in setOf("playlists", "playlist_items", "saved_queues", "saved_queue_items")) continue
                    var sql = entity.getString("createSql").replace("\${TABLE_NAME}", table)
                    // v8's unchanged tables use the captured v11 schema; only the schedule grew in v9/v10.
                    if (version == 8 && table == "scheduled_tasks") sql = sql.substringBefore(", `contentType`") + ")"
                    old.execSQL(sql)
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) for (j in 0 until indices.length()) {
                        old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                    val values = ContentValues()
                    old.rawQuery("PRAGMA table_info(`$table`)", null).use { columns ->
                        while (columns.moveToNext()) {
                            val field = columns.getString(columns.getColumnIndexOrThrow("name"))
                            val type = columns.getString(columns.getColumnIndexOrThrow("type"))
                            when {
                                type == "TEXT" -> values.put(field, "preserved-$table-$field")
                                type == "REAL" -> values.put(field, 0.56)
                                else -> values.put(field, 42L)
                            }
                        }
                    }
                    if (table == "scheduled_tasks") {
                        values.put("hour", 8); values.put("minute", 30); values.put("isEnabled", 1)
                        values.put("targetVolume", 0.56); values.put("repeatDays", "MON,WED")
                        if (version == 11) { values.put("fadeInSeconds", 10); values.put("stopAfterMinutes", 30) }
                    }
                    old.insertOrThrow(table, null, values)
                    old.rawQuery("SELECT * FROM `$table`", null).use { row ->
                        assertTrue(row.moveToFirst())
                        expected[table] = row.columnNames.associateWith { row.getString(row.getColumnIndexOrThrow(it)) }
                    }
                }
                old.version = version
            }
            room = Room.databaseBuilder(context, PlayTimeDatabase::class.java, name)
                .addMigrations(PlayTimeDatabase.MIGRATION_8_9, PlayTimeDatabase.MIGRATION_9_10,
                    PlayTimeDatabase.MIGRATION_10_11, PlayTimeDatabase.MIGRATION_11_12).build()
            val upgraded = room.openHelper.writableDatabase // Room validates the complete migrated schema.
            expected.forEach { (table, fields) -> upgraded.query("SELECT * FROM `$table`").use { row ->
                assertTrue(row.moveToFirst())
                fields.forEach { (field, value) -> assertEquals("$table.$field", value, row.getString(row.getColumnIndexOrThrow(field))) }
                assertFalse(row.moveToNext())
            } }
            val task = room.scheduledTaskDao().getTaskById(42)!!
            assertEquals(0.56f, task.targetVolume, 0.0001f)
            assertEquals("MON,WED", task.repeatDays)
            assertEquals(10, task.fadeOutSeconds)
            assertEquals(0L, task.activePositionMs)
            assertEquals(0L, task.stopAtEpochMs)
            assertEquals(-1, task.appliedSystemVolume)
            assertFalse(task.isPreview)
        } finally {
            room?.close()
            context.deleteDatabase(name)
        }
    }
}
