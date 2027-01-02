package code.name.monkey.retromusic.db

import android.app.Application
import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RoomSchemaHistoryTest {
    private lateinit var context: Context
    private val dbName = "room-schema-history.db"

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun exportedSchemasMatchEveryAvailableMigration() {
        for (version in 27..31) {
            context.deleteDatabase(dbName)
            val helper = openPreviousSchema(version, readSchema(version))
            try {
                val db = helper.writableDatabase
                when (version) {
                    27 -> MIGRATION_27_28.migrate(db)
                    28 -> MIGRATION_28_29.migrate(db)
                    29 -> MIGRATION_29_30.migrate(db)
                    30 -> MIGRATION_30_31.migrate(db)
                    31 -> MIGRATION_31_32.migrate(db)
                }
                db.version = version + 1
                assertSchema(db, readSchema(version + 1), version)
            } finally {
                helper.close()
                context.deleteDatabase(dbName)
            }
        }
    }

    private fun openPreviousSchema(version: Int, schema: JsonObject): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = createSchema(db, schema)
                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
        )

    private fun createSchema(db: SupportSQLiteDatabase, schema: JsonObject) {
        schema.getAsJsonArray("entities").forEach { item ->
            val entity = item.asJsonObject
            val tableName = entity.get("tableName").asString
            db.execSQL(entity.get("createSql").asString.replace("\u0024{TABLE_NAME}", tableName))
            entity.get("indices")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { index ->
                db.execSQL(index.asJsonObject.get("createSql").asString.replace("\u0024{TABLE_NAME}", tableName))
            }
        }
    }

    private fun assertSchema(db: SupportSQLiteDatabase, schema: JsonObject, fromVersion: Int) {
        val expectedTables = schema.getAsJsonArray("entities").map { it.asJsonObject.get("tableName").asString }.toSet()
        val actualTables = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                if (name != "android_metadata" && name != "room_master_table" && name != "sqlite_sequence") {
                    actualTables += name
                }
            }
        }
        assertEquals("Tablas desde v$fromVersion", expectedTables, actualTables)

        val expectedIndexes = mutableSetOf<String>()
        schema.getAsJsonArray("entities").forEach { item ->
            val entity = item.asJsonObject
            val tableName = entity.get("tableName").asString
            assertTable(db, entity, tableName, fromVersion)
            entity.get("indices")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { index ->
                expectedIndexes += index.asJsonObject.get("name").asString
            }
        }
        val actualIndexes = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                if (!name.startsWith("sqlite_autoindex")) actualIndexes += name
            }
        }
        assertEquals("Índices desde v$fromVersion", expectedIndexes, actualIndexes)
    }

    private fun assertTable(
        db: SupportSQLiteDatabase,
        entity: JsonObject,
        tableName: String,
        fromVersion: Int
    ) {
        val expectedFields = entity.getAsJsonArray("fields").map { it.asJsonObject }
        val actualColumns = mutableListOf<Column>()
        db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            val typeIndex = cursor.getColumnIndex("type")
            val notNullIndex = cursor.getColumnIndex("notnull")
            val primaryKeyIndex = cursor.getColumnIndex("pk")
            while (cursor.moveToNext()) {
                actualColumns += Column(
                    name = cursor.getString(nameIndex),
                    type = cursor.getString(typeIndex).uppercase(),
                    notNull = cursor.getInt(notNullIndex) == 1,
                    primaryKey = cursor.getInt(primaryKeyIndex) > 0
                )
            }
        }
        assertEquals("Columnas de $tableName desde v$fromVersion", expectedFields.size, actualColumns.size)
        val actualByName = actualColumns.associateBy { it.name }
        assertEquals(
            "Nombres de columnas de $tableName desde v$fromVersion",
            expectedFields.map { it.get("columnName").asString }.toSet(),
            actualByName.keys
        )
        val expectedPrimaryKey = entity.get("primaryKey")?.asJsonObject
            ?.getAsJsonArray("columnNames")?.map { it.asString }?.toSet().orEmpty()
        val actualPrimaryKey = actualColumns.filter { it.primaryKey }.map { it.name }.toSet()
        assertEquals("Clave de $tableName desde v$fromVersion", expectedPrimaryKey, actualPrimaryKey)
        expectedFields.forEach { field ->
            val name = field.get("columnName").asString
            val actual = actualByName.getValue(name)
            assertEquals("Tipo de $name", field.get("affinity").asString.uppercase(), actual.type)
            assertEquals(
                "Nulabilidad de $name",
                field.get("notNull")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
                actual.notNull
            )
        }
    }

    private data class Column(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val primaryKey: Boolean
    )

    private fun readSchema(version: Int): JsonObject {
        val relative = "code.name.monkey.retromusic.db.RetroDatabase/$version.json"
        val file = listOf(
            File("app/schemas/$relative"),
            File("schemas/$relative"),
            File("../app/schemas/$relative")
        ).firstOrNull { it.isFile } ?: error("No existe el schema Room v$version")
        return JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("database")
    }
}
