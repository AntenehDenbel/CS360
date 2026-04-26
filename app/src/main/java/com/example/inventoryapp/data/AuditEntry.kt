package com.example.inventoryapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One immutable record of a state-changing operation on the server.
 *
 * ## Why this exists
 *
 * The original CS 360 artifact had no audit story at all — there was no
 * way to answer "who deleted that item, and when?" The Module Five
 * enhancement closes this gap with an append-only audit log that is
 * written by [com.example.inventoryapp.server.InventoryServer] on every
 * mutation and never written by any other code.
 *
 * ## Append-only enforcement
 *
 * The original Module One plan called for a Firestore security rule
 * `allow write: if false` on the `auditLog` collection, which would
 * have made the constraint server-enforced at the database level.
 * Local SQLite has no equivalent of that rule. The next-best thing,
 * which is what we ship, is to make the audit DAO's `insert` method
 * package-internal to the `server` package. By Java/Kotlin visibility
 * rules, no UI / ViewModel / repository code outside the server can
 * call it. The server is the only writer, and it never offers a
 * delete or update method, so existing rows are immutable.
 *
 * ## Read access
 *
 * Reads via [AuditDao.getRecentSync] are open to the repository layer
 * but the higher-level [com.example.inventoryapp.server.InventoryServer]
 * gates them on the [Role.ADMIN] role, mirroring the original Firestore
 * rule:
 *
 * ```
 * match /auditLog/{id} {
 *     allow read:  if hasRole('ADMIN');
 *     allow write: if false;       // server-only, immutable
 * }
 * ```
 *
 * @property action       which mutation occurred ([AuditAction])
 * @property actorId      which user id performed it
 * @property actorName    snapshot of the username at the time (in case
 *                        the user is later renamed)
 * @property targetItemId the inventory item id touched, or null for
 *                        operations that are not item-scoped
 * @property before       human-readable JSON-ish snapshot of the row
 *                        prior to the change, or null for CREATE
 * @property after        human-readable JSON-ish snapshot of the row
 *                        after the change, or null for DELETE
 * @property timestampMs  server clock, milliseconds since epoch
 */
@Entity(tableName = "audit_log")
data class AuditEntry(
    var action: AuditAction,
    var actorId: Int,
    var actorName: String,
    var targetItemId: Int?,
    var before: String?,
    var after: String?,
    var timestampMs: Long,
    @PrimaryKey(autoGenerate = true) var id: Long = 0
)

/**
 * Closed set of operations the server records. Stored as a string so
 * that adding a new action does not invalidate existing rows.
 *
 *   - [CREATE]    — a new inventory item was inserted.
 *   - [UPDATE]    — an existing item was edited (rename, description).
 *   - [DELETE]    — an existing item was removed.
 *   - [ADJUST]    — quantity was changed (delta or absolute).
 *   - [LOGIN]     — a user authenticated successfully.
 *   - [LOGIN_FAIL] — an authentication attempt failed (invaluable for
 *                   detecting brute-force).
 */
enum class AuditAction { CREATE, UPDATE, DELETE, ADJUST, LOGIN, LOGIN_FAIL }
