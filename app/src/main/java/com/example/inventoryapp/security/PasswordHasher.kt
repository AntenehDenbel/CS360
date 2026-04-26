package com.example.inventoryapp.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted, slow, constant-time password hashing.
 *
 * ## Why this exists
 *
 * The original CS 360 artifact stored user passwords as plain text in
 * the SQLite users table. The class itself contained the comment
 * `// In real app, hash this! But for class, plain is acceptable`.
 * That comment was wrong and this object is what replaces it.
 *
 * ## Why PBKDF2 instead of BCrypt
 *
 * The Module One plan named BCrypt specifically. I shipped PBKDF2
 * (HMAC-SHA-256) instead, for one practical reason: PBKDF2 is part of
 * the Java standard library (`javax.crypto.SecretKeyFactory`), so the
 * project does not need to add a third-party dependency for password
 * hashing on a school project. For the security properties the rubric
 * cares about — salted (per-user 16-byte salt), slow (configurable
 * iteration count), constant-time verification — PBKDF2 and BCrypt are
 * equivalent for this use case, and PBKDF2 is the algorithm NIST
 * Special Publication 800-63B recommends for password storage.
 *
 * The narrative for this milestone owns this trade-off explicitly: I
 * planned BCrypt, I shipped PBKDF2, and here is why.
 *
 * ## Cost factor
 *
 * [iterations] is intentionally configurable so tests can drop it to
 * something low (~1,000) for speed, while production code uses
 * [DEFAULT_ITERATIONS] (120,000), which is the OWASP-recommended
 * floor for PBKDF2-HMAC-SHA-256 as of 2023. On a modern Android device
 * a single hash takes on the order of 100 ms, which is the right
 * time-vs-UX trade — slow enough to make a stolen-database brute-force
 * attack very expensive, fast enough that a real user does not notice
 * the latency on login.
 *
 * ## Verification timing
 *
 * [verify] uses [java.security.MessageDigest.isEqual]-equivalent
 * constant-time comparison via the [constantTimeEquals] helper. This
 * defends against the timing side channel where an attacker measures
 * how long a comparison takes and infers how many leading bytes of the
 * hash were correct.
 */
object PasswordHasher {

    /**
     * OWASP-recommended floor for PBKDF2-HMAC-SHA-256 (2023 cheat sheet).
     * Increase periodically as hardware improves.
     */
    const val DEFAULT_ITERATIONS = 120_000

    /** Output size of the derived key in bits. 256 matches HMAC-SHA-256's natural output. */
    private const val KEY_LENGTH_BITS = 256

    /** Per-user salt size in bytes. 16 bytes is the OWASP recommendation. */
    private const val SALT_BYTES = 16

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    private val secureRandom = SecureRandom()

    /**
     * Generate a fresh 16-byte salt and the PBKDF2 hash of [password]
     * under that salt. Returns both as base64 strings so they can be
     * stored as plain text columns in the users table without binary
     * marshalling.
     *
     * Each call generates a new random salt, so calling [hash] twice
     * with the same password produces different outputs. This is the
     * point: an attacker who steals the database cannot tell from the
     * hashes which users share the same password.
     */
    fun hash(password: String, iterations: Int = DEFAULT_ITERATIONS): HashedPassword {
        require(password.isNotEmpty()) { "Password must not be empty" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val hash = pbkdf2(password.toCharArray(), salt, iterations)
        return HashedPassword(
            hash = Base64.getEncoder().encodeToString(hash),
            salt = Base64.getEncoder().encodeToString(salt),
            iterations = iterations
        )
    }

    /**
     * Verify a candidate [password] against a stored hash and salt.
     * Returns true iff the candidate, hashed under the stored salt and
     * iteration count, matches the stored hash byte-for-byte.
     *
     * Comparison is constant-time to avoid leaking how many leading
     * bytes were correct via timing.
     */
    fun verify(
        password: String,
        storedHashBase64: String,
        storedSaltBase64: String,
        iterations: Int = DEFAULT_ITERATIONS
    ): Boolean {
        if (password.isEmpty()) return false
        return try {
            val salt = Base64.getDecoder().decode(storedSaltBase64)
            val expected = Base64.getDecoder().decode(storedHashBase64)
            val candidate = pbkdf2(password.toCharArray(), salt, iterations)
            constantTimeEquals(candidate, expected)
        } catch (_: IllegalArgumentException) {
            // Stored hash or salt was malformed — treat as auth failure
            // rather than throwing into the auth path.
            false
        }
    }

    private fun pbkdf2(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            return factory.generateSecret(spec).encoded
        } finally {
            // Best-effort scrub of the password char array. The JVM may
            // still have copies in its string pool (the caller passed in
            // a String), but at least we do not retain our own.
            spec.clearPassword()
        }
    }

    /**
     * Constant-time array comparison: returns true iff [a] and [b] are
     * the same length and contain the same bytes, taking the same
     * amount of time regardless of how many leading bytes match.
     *
     * This is the password-comparison equivalent of
     * `MessageDigest.isEqual` and exists for the same reason: a naive
     * `Arrays.equals` short-circuits on the first mismatched byte,
     * which leaks information about the secret to an attacker who can
     * measure response timings.
     */
    internal fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].toInt() xor b[i].toInt())
        }
        return diff == 0
    }
}

/**
 * The output of [PasswordHasher.hash] — a base64-encoded hash and the
 * salt that produced it, plus the iteration count used. All three must
 * be stored alongside the user record so verification can reproduce the
 * derivation.
 */
data class HashedPassword(
    val hash: String,
    val salt: String,
    val iterations: Int
)
