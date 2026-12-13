package com.example.rideassistant.data

import java.io.File
import java.io.IOException
import java.security.SecureRandom

/** Encrypts and decrypts the database key. The real one lives in the Android Keystore. */
interface KeyWrapper {
    @Throws(Exception::class)
    fun wrap(plain: ByteArray, associatedData: ByteArray): ByteArray

    @Throws(Exception::class)
    fun unwrap(wrapped: ByteArray, associatedData: ByteArray): ByteArray
}

sealed interface KeyOutcome {
    /** [key] is a fresh copy each time. The caller may wipe it. */
    class Ready(val key: ByteArray, val created: Boolean) : KeyOutcome

    /** The key file exists but cannot be used. Nothing was overwritten or deleted. */
    class Unreadable(val reason: String, val cause: Throwable?) : KeyOutcome
}

/**
 * Keeps the random 32-byte database key on disk, wrapped by a [KeyWrapper], so the file alone
 * is useless. It never replaces a key file it cannot read: a corrupt file or a Keystore failure
 * returns [KeyOutcome.Unreadable] and leaves the rider's data intact for an explicit reset.
 */
class DatabaseKeyStore(
    private val file: File,
    private val wrapper: KeyWrapper,
    private val random: SecureRandom = SecureRandom(),
) {
    fun exists(): Boolean = file.exists()

    fun loadOrCreate(): KeyOutcome {
        if (!file.exists()) return create()
        val wrapped = try {
            file.readBytes()
        } catch (e: IOException) {
            return KeyOutcome.Unreadable("The key file could not be read.", e)
        }
        if (wrapped.isEmpty()) return KeyOutcome.Unreadable("The key file is empty.", null)
        return try {
            val key = wrapper.unwrap(wrapped, ASSOCIATED_DATA)
            if (key.size != KEY_BYTES) {
                key.fill(0)
                KeyOutcome.Unreadable("The stored key has the wrong length.", null)
            } else {
                KeyOutcome.Ready(key, created = false)
            }
        } catch (e: Exception) {
            KeyOutcome.Unreadable("The stored key could not be unlocked.", e)
        }
    }

    private fun create(): KeyOutcome {
        val key = ByteArray(KEY_BYTES).also { random.nextBytes(it) }
        return try {
            val wrapped = wrapper.wrap(key, ASSOCIATED_DATA)
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeBytes(wrapped)
            if (!temp.renameTo(file)) {
                temp.delete()
                throw IOException("Could not move the key file into place.")
            }
            KeyOutcome.Ready(key, created = true)
        } catch (e: Exception) {
            key.fill(0)
            KeyOutcome.Unreadable("A new key could not be stored.", e)
        }
    }

    /** Remove the key file. Only the explicit reset path calls this. */
    fun delete(): Boolean = !file.exists() || file.delete()

    companion object {
        const val KEY_BYTES = 32
        val ASSOCIATED_DATA = "ride-assistant-db-key-v1".toByteArray(Charsets.UTF_8)
    }
}
