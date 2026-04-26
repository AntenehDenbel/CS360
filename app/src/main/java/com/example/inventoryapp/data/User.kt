package com.example.inventoryapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity for an application user.
 *
 * ## What changed in Module Five
 *
 * In the original CS 360 artifact, this class had a single `password`
 * field that stored credentials in **plain text**. The class itself
 * carried the comment "In real app, hash this! But for class, plain is
 * acceptable" — a comment I want to disown explicitly: plaintext storage
 * was wrong then and it is wrong now.
 *
 * The Module Five enhancement removes the plaintext field entirely and
 * replaces it with two new columns:
 *
 *  - [passwordHash] — the PBKDF2-HMAC-SHA-256 derivation of the
 *    user-supplied password, base64-encoded.
 *  - [passwordSalt] — a 16-byte cryptographically random salt, generated
 *    fresh per user, base64-encoded.
 *
 * Both fields are produced by
 * [com.example.inventoryapp.security.PasswordHasher] at account-creation
 * time, and the original password is never stored anywhere. A database
 * dump now leaks salts and hashes, not passwords.
 *
 * ## Roles
 *
 * The new [role] field captures the user's privilege level, used by
 * [com.example.inventoryapp.server.InventoryServer] to enforce
 * server-side role-based access control on every mutating request.
 *
 * ## Migration note
 *
 * Because this is a destructive schema change (the `password` column is
 * removed and two new ones are added), the Room database version is
 * bumped from 1 to 2 and configured with `fallbackToDestructiveMigration()`.
 * For an academic single-device project this is acceptable; in a
 * production deployment we would write an explicit `Migration(1, 2)`
 * that re-prompts existing users to set a password.
 */
@Entity(tableName = "users")
data class User(
    var username: String,
    var passwordHash: String,
    var passwordSalt: String,
    var role: Role = Role.CLERK,
    @PrimaryKey(autoGenerate = true) var id: Int = 0
)
