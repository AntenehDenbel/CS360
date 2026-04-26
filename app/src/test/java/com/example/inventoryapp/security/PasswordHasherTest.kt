package com.example.inventoryapp.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [PasswordHasher].
 *
 * These are JVM tests — the hasher has zero Android dependencies, so
 * the tests run in the standard JUnit harness without an emulator.
 *
 * The test iteration count is set very low (1,000) so the suite runs
 * in a couple of seconds. The production code uses
 * [PasswordHasher.DEFAULT_ITERATIONS] (120,000), which is correct for
 * defense against offline brute-force but slow for testing.
 */
class PasswordHasherTest {

    private val testIterations = 1_000

    @Test
    fun `hash output is non-empty and decodable`() {
        val result = PasswordHasher.hash("hunter2", testIterations)
        assertTrue(result.hash.isNotEmpty())
        assertTrue(result.salt.isNotEmpty())
        assertEquals(testIterations, result.iterations)
    }

    @Test
    fun `same password hashed twice produces different hashes due to random salt`() {
        // This is the entire point of salting: an attacker who steals
        // the database cannot tell from the hashes which users share
        // passwords.
        val a = PasswordHasher.hash("hunter2", testIterations)
        val b = PasswordHasher.hash("hunter2", testIterations)
        assertNotEquals("Salts must differ across calls", a.salt, b.salt)
        assertNotEquals("Hashes must differ across calls", a.hash, b.hash)
    }

    @Test
    fun `verify accepts the correct password`() {
        val pw = "correct horse battery staple"
        val h = PasswordHasher.hash(pw, testIterations)
        assertTrue(PasswordHasher.verify(pw, h.hash, h.salt, testIterations))
    }

    @Test
    fun `verify rejects the wrong password`() {
        val h = PasswordHasher.hash("correct", testIterations)
        assertFalse(PasswordHasher.verify("incorrect", h.hash, h.salt, testIterations))
    }

    @Test
    fun `verify rejects a password that differs only by a trailing space`() {
        // Sanity: passwords are not trimmed by the hasher. The login
        // path may choose to trim usernames but never passwords.
        val h = PasswordHasher.hash("hunter2", testIterations)
        assertFalse(PasswordHasher.verify("hunter2 ", h.hash, h.salt, testIterations))
    }

    @Test
    fun `verify rejects when the iteration count does not match`() {
        // If the stored iteration count and the verification iteration
        // count diverge, the derived bytes will not match, so verify
        // must return false rather than crashing.
        val h = PasswordHasher.hash("hunter2", testIterations)
        assertFalse(
            "Different iteration counts must produce different hashes",
            PasswordHasher.verify("hunter2", h.hash, h.salt, testIterations + 1)
        )
    }

    @Test
    fun `verify returns false on malformed stored hash instead of throwing`() {
        // Defense in depth: a corrupted database row should fail auth
        // gracefully, not crash the auth path.
        assertFalse(PasswordHasher.verify("hunter2", "not-base64!!", "not-base64!!", testIterations))
    }

    @Test
    fun `verify returns false on empty candidate password`() {
        val h = PasswordHasher.hash("hunter2", testIterations)
        assertFalse(PasswordHasher.verify("", h.hash, h.salt, testIterations))
    }

    @Test
    fun `hash refuses to hash an empty password`() {
        try {
            PasswordHasher.hash("", testIterations)
            throw AssertionError("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun `constantTimeEquals returns true for identical arrays`() {
        val a = byteArrayOf(1, 2, 3, 4, 5)
        val b = byteArrayOf(1, 2, 3, 4, 5)
        assertTrue(PasswordHasher.constantTimeEquals(a, b))
    }

    @Test
    fun `constantTimeEquals returns false for different lengths`() {
        val a = byteArrayOf(1, 2, 3)
        val b = byteArrayOf(1, 2, 3, 4)
        assertFalse(PasswordHasher.constantTimeEquals(a, b))
    }

    @Test
    fun `constantTimeEquals returns false when bytes differ`() {
        val a = byteArrayOf(1, 2, 3, 4, 5)
        val b = byteArrayOf(1, 2, 3, 4, 6)
        assertFalse(PasswordHasher.constantTimeEquals(a, b))
    }

    @Test
    fun `constantTimeEquals returns false when the difference is in the first byte`() {
        // The naive Arrays.equals would short-circuit at index 0 and
        // return after one iteration. Our implementation must process
        // all bytes regardless. We cannot easily test the timing
        // property, but we can at least confirm correctness on the
        // first-byte-differs case.
        val a = byteArrayOf(0, 2, 3, 4, 5)
        val b = byteArrayOf(1, 2, 3, 4, 5)
        assertFalse(PasswordHasher.constantTimeEquals(a, b))
    }
}
