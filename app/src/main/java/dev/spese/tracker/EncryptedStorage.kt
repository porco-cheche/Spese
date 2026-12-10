
package dev.spese.tracker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Per-install random database passphrase, wrapped by a separate non-exportable Keystore key. */
internal object EncryptedStorage {
    const val name = "spese-encrypted.db"

    private const val alias = "spese_database_wrap_v1"

    private val aad =
        "dev.spese.tracker/database-key/v1".toByteArray(Charsets.UTF_8)

    private val suffixes = listOf("", "-wal", "-shm", "-journal")

    fun legacyPresent(c: Context): Boolean =
        suffixes.any {
            c.getDatabasePath("spese.db$it").exists()
        }

    private fun existing(c: Context): Boolean =
        suffixes.any {
            c.getDatabasePath("$name$it").exists()
        }

    private fun wrappingKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }

        (store.getKey(alias, null) as? SecretKey)?.let {
            return it
        }

        check(create && !store.containsAlias(alias)) {
            "Database wrapping key unavailable"
        }

        return KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        ).apply {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or
                        KeyProperties.PURPOSE_DECRYPT
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE
                    )
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
        }.generateKey()
    }

    @Synchronized
    private fun passphrase(c: Context): ByteArray {
        val baseFile = File(c.noBackupFilesDir, "database-key-v1")
        val file = AtomicFile(baseFile)
        val legacyBackup = File(baseFile.path + ".bak")

        // Check the underlying file and legacy recovery file.
        if (baseFile.exists() || legacyBackup.exists()) {
            val blob = file.readFully()

            try {
                check(blob.size == 61 && blob[0] == 1.toByte()) {
                    "Invalid key envelope"
                }

                return Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(
                        Cipher.DECRYPT_MODE,
                        wrappingKey(false),
                        GCMParameterSpec(
                            128,
                            blob.copyOfRange(1, 13)
                        )
                    )

                    updateAAD(aad)

                    doFinal(blob, 13, 48).also {
                        check(it.size == 32)
                    }
                }
            } finally {
                blob.fill(0)
            }
        }

        // Never silently replace a lost key for an existing database.
        check(!existing(c)) {
            "Database key envelope missing"
        }

        val secret = ByteArray(32).also {
            SecureRandom().nextBytes(it)
        }

        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")

            cipher.init(
                Cipher.ENCRYPT_MODE,
                wrappingKey(true)
            )

            cipher.updateAAD(aad)

            check(cipher.iv.size == 12)

            val blob =
                byteArrayOf(1) + cipher.iv + cipher.doFinal(secret)

            try {
                val stream = file.startWrite()

                try {
                    stream.write(blob)
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
            } finally {
                blob.fill(0)
            }

            return secret

        } catch (e: Exception) {
            secret.fill(0)
            throw e
        }
    }

    fun factory(c: Context): SupportOpenHelperFactory {
        check(!legacyPresent(c)) {
            "Legacy database requires explicit reset"
        }

        System.loadLibrary("sqlcipher")

        // Factory owns the bytes for reopening connections.
        // Never persist or log them in plaintext.
        return SupportOpenHelperFactory(passphrase(c))
    }
}
