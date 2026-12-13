package com.example.rideassistant.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom

class DatabaseKeyStoreTest {
    @get:Rule val temp = TemporaryFolder()

    /** Stand-in for the Keystore: reversible, checks the associated data, reveals nothing about the key. */
    private class FakeWrapper(var failUnwrap: Boolean = false, var failWrap: Boolean = false) : KeyWrapper {
        override fun wrap(plain: ByteArray, associatedData: ByteArray): ByteArray {
            if (failWrap) throw IllegalStateException("keystore locked")
            return byteArrayOf(0x42) + plain.map { (it.toInt() xor 0x5A).toByte() } + associatedData.size.toByte()
        }

        override fun unwrap(wrapped: ByteArray, associatedData: ByteArray): ByteArray {
            if (failUnwrap) throw IllegalStateException("key invalidated")
            check(wrapped.first() == 0x42.toByte() && wrapped.last().toInt() == associatedData.size) { "tampered" }
            return wrapped.copyOfRange(1, wrapped.size - 1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }

    private fun file() = File(temp.root, "ride_db_key.bin")

    @Test
    fun firstUseCreatesAThirtyTwoByteKeyAndOnlyTheWrappedFormIsStored() {
        val store = DatabaseKeyStore(file(), FakeWrapper())
        val out = store.loadOrCreate() as KeyOutcome.Ready
        assertTrue(out.created)
        assertEquals(32, out.key.size)
        val stored = file().readBytes()
        assertFalse("plain key is on disk", String(stored, Charsets.ISO_8859_1).contains(String(out.key, Charsets.ISO_8859_1)))
    }

    @Test
    fun theSameKeyComesBackNextTime() {
        val first = DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate() as KeyOutcome.Ready
        val second = DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate() as KeyOutcome.Ready
        assertFalse(second.created)
        assertArrayEquals(first.key, second.key)
    }

    @Test
    fun keysDifferBetweenInstallations() {
        val a = DatabaseKeyStore(File(temp.root, "a"), FakeWrapper(), SecureRandom()).loadOrCreate() as KeyOutcome.Ready
        val b = DatabaseKeyStore(File(temp.root, "b"), FakeWrapper(), SecureRandom()).loadOrCreate() as KeyOutcome.Ready
        assertFalse(a.key.contentEquals(b.key))
    }

    @Test
    fun aKeystoreFailureIsReportedAndNothingIsOverwritten() {
        DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate()
        val before = file().readBytes()
        val out = DatabaseKeyStore(file(), FakeWrapper(failUnwrap = true)).loadOrCreate()
        assertTrue(out is KeyOutcome.Unreadable)
        assertArrayEquals(before, file().readBytes())
    }

    @Test
    fun aCorruptFileIsReportedAndKept() {
        file().writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate() is KeyOutcome.Unreadable)
        assertArrayEquals(byteArrayOf(1, 2, 3), file().readBytes())
    }

    @Test
    fun anEmptyFileIsReportedAndKept() {
        file().writeBytes(ByteArray(0))
        assertTrue(DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate() is KeyOutcome.Unreadable)
        assertTrue(file().exists())
    }

    @Test
    fun aKeyOfTheWrongLengthIsRejected() {
        file().writeBytes(FakeWrapper().wrap(ByteArray(16), DatabaseKeyStore.ASSOCIATED_DATA))
        assertTrue(DatabaseKeyStore(file(), FakeWrapper()).loadOrCreate() is KeyOutcome.Unreadable)
    }

    @Test
    fun aWrapFailureLeavesNoKeyFile() {
        val out = DatabaseKeyStore(file(), FakeWrapper(failWrap = true)).loadOrCreate()
        assertTrue(out is KeyOutcome.Unreadable)
        assertFalse(file().exists())
        assertFalse(File(temp.root, "ride_db_key.bin.tmp").exists())
    }

    @Test
    fun deleteRemovesTheKeyOnlyWhenAsked() {
        val store = DatabaseKeyStore(file(), FakeWrapper())
        store.loadOrCreate()
        assertTrue(store.exists())
        assertTrue(store.delete())
        assertFalse(store.exists())
        assertTrue(store.delete())
    }
}
