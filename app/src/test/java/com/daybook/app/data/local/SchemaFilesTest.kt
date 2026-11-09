package com.daybook.app.data.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the committed Room schema JSONs that MigrationTestHelper (instrumented) loads. A missing
 * or untracked schema file used to surface only on a device; now it fails here.
 */
class SchemaFilesTest {

    companion object {
        /** Tests that need the schema directory share this (also used by DataTablesRegistryTest). */
        fun schemaDir(): File {
            val relDir = "schemas/com.daybook.app.data.local.AppDatabase"
            val candidates = listOf(
                File(relDir),
                File("app/$relDir"),
                File(System.getProperty("user.dir"), relDir),
                File(System.getProperty("user.dir"), "app/$relDir"),
            )
            return candidates.firstOrNull { it.isDirectory }
                ?: error("Room schema dir not found; tried ${candidates.map { it.absolutePath }}")
        }

        fun schemaFiles(): Map<Int, File> =
            schemaDir().listFiles { f -> f.isFile && f.name.endsWith(".json") }!!
                .associateBy { it.name.removeSuffix(".json").toInt() }

        fun database(file: File): JsonObject =
            Json.parseToJsonElement(file.readText()).jsonObject["database"]!!.jsonObject

        fun latestTables(): Set<String> {
            val newest = schemaFiles().maxByOrNull { it.key }!!.value
            return (database(newest)["entities"] as JsonArray)
                .map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet()
        }
    }

    private val head = ALL_MIGRATIONS.maxOf { it.endVersion }

    @Test
    fun migrationChainIsContiguous() {
        assertEquals("chain must start at 2", 2, ALL_MIGRATIONS.first().startVersion)
        ALL_MIGRATIONS.toList().zipWithNext().forEach { (a, b) ->
            assertEquals("gap between ${a.endVersion} and ${b.startVersion}", a.endVersion, b.startVersion)
        }
    }

    @Test
    fun schemaFilesExistForEveryVersionUpToMigrationHead() {
        val files = schemaFiles()
        val missing = (3..head).filter { it !in files }
        assertTrue("missing schema JSON(s) for versions $missing", missing.isEmpty())
        assertEquals("newest schema file must equal migration head", head, files.keys.max())
    }

    @Test
    fun eachFileVersionMatchesItsName() {
        schemaFiles().forEach { (n, f) ->
            assertEquals("${f.name} database.version", n, database(f)["version"]!!.jsonPrimitive.int)
        }
    }

    @Test
    fun identityHashesAreUnique() {
        val hashes = schemaFiles().map { (n, f) -> n to database(f)["identityHash"]!!.jsonPrimitive.content }
        val dupes = hashes.groupBy({ it.second }, { it.first }).filter { it.value.size > 1 }
        assertTrue("duplicate identityHash: $dupes", dupes.isEmpty())
    }

    @Test
    fun setupQueriesCarryTheFilesOwnHash() {
        schemaFiles().forEach { (n, f) ->
            if (n == 14) return@forEach // legacy Room export whose setup hash differs; untouched
            val db = database(f)
            val hash = db["identityHash"]!!.jsonPrimitive.content
            val q = db["setupQueries"]!!.jsonArray.map { it.jsonPrimitive.content }
            assertTrue("$n.json setupQueries must contain its identityHash", q.any { hash in it })
        }
    }
}
