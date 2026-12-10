package dev.spese.tracker

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom

@RunWith(AndroidJUnit4::class)
class EncryptedStorageTest {
    @Test fun encryptedRoomReopensAndRejectsWrongKey() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "cipher-test-${java.util.UUID.randomUUID()}.db"
        val pass = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val wrong = pass.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
        System.loadLibrary("sqlcipher")
        fun open(key: ByteArray) = Room.databaseBuilder(ctx, AppDb::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        try {
            val db = open(pass)
            try {
                db.openHelper.writableDatabase.query("PRAGMA cipher_version").use {
                    assertTrue(it.moveToFirst()); assertFalse(it.getString(0).isNullOrBlank())
                }
                db.dao().insert(Expense(amountCents = 1234, merchant = "CIPHER_TEST_MARKER", category = "Altro", isCash = false, timestamp = 1L))
            } finally { db.close() }
            val file = ctx.getDatabasePath(name)
            val bytes = file.readBytes()
            assertTrue(bytes.size > 16)
            assertFalse(bytes.copyOfRange(0, 16).contentEquals("SQLite format 3\u0000".toByteArray()))
            assertFalse(bytes.toString(Charsets.ISO_8859_1).contains("CIPHER_TEST_MARKER"))
            val again = open(pass)
            try { assertEquals("CIPHER_TEST_MARKER", again.dao().snapshot().single().merchant) }
            finally { again.close() }
            val rejected = open(wrong)
            try {
                val result = runCatching { rejected.dao().snapshot() }
                assertTrue("Wrong key must not open the database", result.isFailure)
            } finally { rejected.close() }
        } finally { pass.fill(0); wrong.fill(0); ctx.deleteDatabase(name) }
    }
}
