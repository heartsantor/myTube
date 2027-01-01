package io.github.heartsantor.mytube.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

/** There is no SQLite on the computer that runs the tests, so they look at what it is told to do. */
class MigrationTest {
    private val statements = mutableListOf<String>()

    private val connection = object : SQLiteConnection {
        override fun prepare(sql: String): SQLiteStatement {
            statements += sql
            return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SQLiteStatement::class.java)) { _, method, _ ->
                if (method.returnType == Boolean::class.javaPrimitiveType) false else null
            } as SQLiteStatement
        }

        override fun close() = Unit
    }

    @Test
    fun `everything of the first version is kept`() {
        AppDatabase_AutoMigration_1_2_Impl().migrate(connection)
        // Only this table is built anew. The group of a channel becomes the first line of its groups.
        assertEquals(
            listOf("INSERT INTO `_new_subscriptions` (`channelId`,`name`,`avatar`,`subscribedAt`,`groupNames`) SELECT `channelId`,`name`,`avatar`,`subscribedAt`,`groupName` FROM `subscriptions`"),
            statements.filter { it.startsWith("INSERT") },
        )
        assertEquals(listOf("DROP TABLE `subscriptions`"), statements.filter { it.startsWith("DROP") || it.startsWith("DELETE") })
        assertEquals(listOf("Films"), SubscriptionEntity("UC1", "Blender", null, 1, groupNames = "Films").groups)
    }
}
