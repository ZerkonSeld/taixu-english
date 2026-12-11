package top.wkbin.taixu.core.database

import android.database.Cursor
import androidx.room.withTransaction
import kotlinx.serialization.json.*
import top.wkbin.taixu.core.model.BackupRecords

interface DatabaseBackupRepository {
    suspend fun snapshot(): BackupRecords
    suspend fun validate(records: BackupRecords)
    suspend fun merge(expected: BackupRecords, records: BackupRecords, operationId: String, prepare: suspend () -> Unit): Int
    suspend fun committed(operationId: String): Boolean
}

/** SQL only lives behind this persistence port. Names and shapes come from a fixed table allowlist. */
class RoomDatabaseBackupRepository(private val database: AppDatabase) : DatabaseBackupRepository {
    private val sql get() = database.openHelper.writableDatabase

    override suspend fun snapshot(): BackupRecords = database.withTransaction {
        check(sql.query("SELECT COUNT(*) FROM harness_operations").use { it.moveToFirst(); it.getLong(0) == 0L }) {
            "Stop running Agent tasks before backing up or restoring"
        }
        BackupRecords(BackupRecordPolicy.tables.associateWith { table ->
            sql.query("SELECT * FROM `$table`").use { cursor -> buildList {
                while (cursor.moveToNext()) {
                    check(size < 100_000) { "Record count exceeds the backup limit" }
                    add(JsonObject(cursor.columnNames.mapIndexed { index, name -> name to cursor.value(index) }.toMap()))
                }
            } }
        })
    }

    override suspend fun validate(records: BackupRecords) {
        require(records.tables.keys == BackupRecordPolicy.tables.toSet()) { "Backup data categories incomplete or incompatible" }
        require(records.tables.values.sumOf { it.size } <= 100_000) { "Record count exceeds the backup limit" }
        records.tables.forEach { (table, rows) ->
            val columns = sql.query("PRAGMA table_info(`$table`)").use { cursor -> buildList {
                while (cursor.moveToNext()) add(Column(cursor.getString(1), cursor.getString(2), cursor.getInt(3) != 0))
            } }
            val keys = mutableSetOf<String>()
            rows.forEach { row ->
                require(row.keys == columns.map { it.name }.toSet()) { "Backup fields incompatible with the current version" }
                columns.forEach { column ->
                    val value = row.getValue(column.name)
                    require(value is JsonPrimitive && !(column.required && value == JsonNull)) { "Invalid backup field type" }
                    if (value != JsonNull) require(when (column.type) {
                        "INTEGER" -> !value.jsonPrimitive.isString && (value.jsonPrimitive.longOrNull != null || value.jsonPrimitive.booleanOrNull != null)
                        "REAL" -> !value.jsonPrimitive.isString && value.jsonPrimitive.doubleOrNull?.isFinite() == true
                        "TEXT" -> value.jsonPrimitive.isString
                        else -> false
                    }) { "Invalid backup field type" }
                }
                require(keys.add(BackupRecordPolicy.key(table, row))) { "Backup contains duplicate records" }
            }
        }
        validateLinks(records)
    }

    override suspend fun merge(expected: BackupRecords, records: BackupRecords, operationId: String, prepare: suspend () -> Unit): Int =
        database.withTransaction {
            check(snapshot() == expected) { "Data changed; select the backup again and preview" }
            validate(records)
            var count = 0
            BackupRecordPolicy.tables.forEach { table ->
                records.tables.getValue(table).sortedBy { it["sequence"]?.jsonPrimitive?.longOrNull ?: 0 }.forEach { row ->
                    val values = row.filterKeys { it != "sequence" || table !in setOf("harness_entries", "harness_usage") }
                    sql.execSQL("INSERT INTO `$table` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.keys.joinToString { "?" }})",
                        values.values.map<JsonElement, Any?> { value -> if (value == JsonNull) null else value.jsonPrimitive.let {
                            when {
                                it.isString -> it.content
                                it.booleanOrNull != null -> if (it.booleanOrNull == true) 1 else 0
                                else -> it.longOrNull ?: it.doubleOrNull
                            }
                        } }.toTypedArray())
                    count++
                }
            }
            prepare()
            sql.execSQL("INSERT OR REPLACE INTO backup_restore_receipt(id, operationId) VALUES(1, ?)", arrayOf(operationId))
            database.invalidationTracker.refreshAsync()
            count
        }

    override suspend fun committed(operationId: String): Boolean = sql.query("SELECT operationId FROM backup_restore_receipt WHERE id=1").use {
        it.moveToFirst() && it.getString(0) == operationId
    }

    private fun validateLinks(records: BackupRecords) {
        val sessions = records.tables["harness_sessions"].orEmpty().mapTo(mutableSetOf()) { it["id"] }
        val entries = records.tables["harness_entries"].orEmpty().associateBy { it["id"] }
        BackupRecordPolicy.sessionChildren.forEach { table -> records.tables[table].orEmpty().forEach { row ->
            require(row["sessionId"] in sessions) { "Backup session links incomplete" }
        } }
        entries.values.forEach { row ->
            val parent = row["parentId"]
            require(parent == JsonNull || (parent in entries && entries[parent]?.get("sessionId") == row["sessionId"])) { "Backup message chain incomplete" }
        }
        records.tables["harness_lanes"].orEmpty().forEach { row ->
            val leaf = row["leafId"]
            require(leaf == JsonNull || entries[leaf]?.get("sessionId") == row["sessionId"]) { "Backup session branches incomplete" }
        }
        val groups = records.tables["model_groups"].orEmpty().mapTo(mutableSetOf()) { it["id"] }
        records.tables["model_group_members"].orEmpty().forEach { row ->
            require(row["groupId"] in groups) { "Backup model group member links incomplete" }
        }
    }

    private data class Column(val name: String, val type: String, val required: Boolean)
    private fun Cursor.value(index: Int): JsonPrimitive = when (getType(index)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull
        Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(getLong(index))
        Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(getDouble(index))
        Cursor.FIELD_TYPE_STRING -> JsonPrimitive(getString(index))
        else -> error("This data type does not support backup")
    }
}
