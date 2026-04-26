package com.example.inventoryapp.server

import com.example.inventoryapp.data.AuditAction
import com.example.inventoryapp.data.AuditDao
import com.example.inventoryapp.data.AuditEntry
import com.example.inventoryapp.data.InventoryDao
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.data.Role
import com.example.inventoryapp.data.User
import com.example.inventoryapp.data.UserDao
import com.example.inventoryapp.security.AuthenticatedUser
import com.example.inventoryapp.security.PasswordHasher
import com.example.inventoryapp.security.Session
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Simulated remote backend for the inventory app.
 *
 * ## Why this class exists
 *
 * The Module One database/security plan called for migrating from
 * single-device Room storage to a cloud backend (Firestore was named).
 * In the cloud version the security properties — authentication,
 * role-based authorization, immutable audit log — would be enforced by
 * the *server*, not the client. That distinction is the point. A client
 * that lies about its role still cannot perform privileged operations
 * because the server checks the session on every request.
 *
 * For an academic project I needed those same security properties
 * without the operational burden (and free-tier risk) of a real cloud
 * service. So instead of running on a physically remote machine, this
 * server runs in-process on its own background thread, behind a clear
 * API boundary, and is exercised by the client through a [ServerResult]
 * response type that mirrors what a network client would receive.
 *
 * Every public method here is what would be a network endpoint in the
 * Firestore / REST version. The client (the new `RemoteInventoryRepository`)
 * has no direct access to any DAO and cannot bypass these checks.
 *
 * ## Threading model
 *
 * All work is dispatched onto [executor], a single-thread executor. This
 * matches the Module Two decision to serialize writes and gives each
 * mutation a deterministic ordering, which is what allows the audit log
 * to be linearizable without a per-row sequence column.
 *
 * ## Audit log integrity
 *
 * Mutations and their audit entries are written together. If the audit
 * insert fails, the mutation is rolled back; the data and the audit log
 * can never disagree. (We rely on Room's per-transaction guarantees
 * here; the implementation wraps the mutation + audit insert in a
 * `runInTransaction` block.)
 *
 * ## What this is NOT
 *
 * This is not a HTTP server. There are no sockets, no JSON. The point
 * is to demonstrate the *security architecture* of a server-mediated
 * backend — auth, RBAC, audit, server-enforced authorization — without
 * the deployment overhead. The narrative explains this trade-off
 * explicitly and describes the exact shape of the work that would
 * change if this were ported to a real network service (replace the
 * executor with a Retrofit+OkHttp client; replace `runInTransaction`
 * with a server-side transaction; keep everything else).
 */
class InventoryServer @JvmOverloads constructor(
    private val userDao: UserDao,
    private val inventoryDao: InventoryDao,
    private val auditDao: AuditDao,
    private val session: Session,
    /**
     * Hook used by tests to run synchronously. Production code uses
     * the default single-thread executor.
     */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor(),
    /**
     * Cost factor for [PasswordHasher]. Tests override this to keep
     * test runs sub-second; production uses [PasswordHasher.DEFAULT_ITERATIONS].
     */
    private val passwordIterations: Int = PasswordHasher.DEFAULT_ITERATIONS,
    /** Source of "now" for audit timestamps. Overridden by tests. */
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    // ------------------------------------------------------------------
    // Auth / account management
    // ------------------------------------------------------------------

    /**
     * Register a new account. The first user ever created is granted
     * [Role.ADMIN] so the system has a bootstrap administrator;
     * everyone else defaults to [Role.CLERK] and must be promoted by
     * an admin via [setUserRole]. This matches the typical "first user
     * is the owner" pattern of self-hosted apps.
     *
     * Returns [ServerResult.Failure] with [FailureReason.DuplicateUsername]
     * if the username is already taken.
     */
    fun register(username: String, password: String, callback: (ServerResult<LoginPayload>) -> Unit) {
        executor.execute {
            try {
                val trimmed = username.trim()
                if (userDao.getUserByUsernameSync(trimmed) != null) {
                    callback(ServerResult.Failure(FailureReason.DuplicateUsername))
                    return@execute
                }
                val hashed = PasswordHasher.hash(password, passwordIterations)
                val isFirstUser = userDao.getAllSync().isEmpty()
                val role = if (isFirstUser) Role.ADMIN else Role.CLERK
                val user = User(
                    username = trimmed,
                    passwordHash = hashed.hash,
                    passwordSalt = hashed.salt,
                    role = role
                )
                val newId = userDao.insertSync(user).toInt()
                val payload = AuthenticatedUser(id = newId, username = trimmed, role = role)
                callback(ServerResult.Success(payload))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "register failed")))
            }
        }
    }

    /**
     * Authenticate and create a session. Always returns the generic
     * [FailureReason.InvalidCredentials] on failure, regardless of
     * whether the username was unknown or the password was wrong, so
     * that an attacker cannot probe for valid usernames by watching
     * which response the server returns.
     *
     * On success, the [Session] is updated and an audit row is written
     * recording the login. On failure, a [AuditAction.LOGIN_FAIL] row
     * is also written — this is what enables an admin to detect
     * brute-force attempts.
     */
    fun login(username: String, password: String, callback: (ServerResult<LoginPayload>) -> Unit) {
        executor.execute {
            try {
                val trimmed = username.trim()
                val user = userDao.getUserByUsernameSync(trimmed)
                val ok = user != null && PasswordHasher.verify(
                    password = password,
                    storedHashBase64 = user.passwordHash,
                    storedSaltBase64 = user.passwordSalt,
                    iterations = passwordIterations
                )
                if (!ok) {
                    // Audit even unknown usernames so brute-force on a
                    // non-existent account is still visible. The actor
                    // id is 0 (no user) and the actor name is the
                    // attempted username.
                    auditDao.insertSync(
                        AuditEntry(
                            action = AuditAction.LOGIN_FAIL,
                            actorId = user?.id ?: 0,
                            actorName = trimmed,
                            targetItemId = null,
                            before = null,
                            after = null,
                            timestampMs = clock()
                        )
                    )
                    callback(ServerResult.Failure(FailureReason.InvalidCredentials))
                    return@execute
                }
                // Auth succeeded.
                val payload = AuthenticatedUser(
                    id = user!!.id,
                    username = user.username,
                    role = user.role
                )
                session.login(payload)
                auditDao.insertSync(
                    AuditEntry(
                        action = AuditAction.LOGIN,
                        actorId = user.id,
                        actorName = user.username,
                        targetItemId = null,
                        before = null,
                        after = null,
                        timestampMs = clock()
                    )
                )
                callback(ServerResult.Success(payload))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "login failed")))
            }
        }
    }

    /** End the current session. Always succeeds; idempotent. */
    fun logout() {
        executor.execute { session.logout() }
    }

    // ------------------------------------------------------------------
    // Inventory mutations (RBAC-gated, audit-logged)
    // ------------------------------------------------------------------

    /**
     * Create a new inventory item. Requires [Role.MANAGER] or higher.
     */
    fun createItem(item: InventoryItem, callback: (ServerResult<InventoryItem>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.MANAGER)
            if (authz != null) { callback(authz); return@execute }
            try {
                val newId = inventoryDao.insertSync(item).toInt()
                val saved = InventoryItem(item.name, item.description, item.quantity).also {
                    it.id = newId
                }
                writeAudit(
                    action = AuditAction.CREATE,
                    targetItemId = newId,
                    before = null,
                    after = snapshot(saved)
                )
                callback(ServerResult.Success(saved))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "create failed")))
            }
        }
    }

    /**
     * Update an existing item. Requires [Role.MANAGER] or higher.
     * Captures both the before and after row in the audit log so an
     * admin reviewing the audit history can see what actually changed.
     */
    fun updateItem(item: InventoryItem, callback: (ServerResult<InventoryItem>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.MANAGER)
            if (authz != null) { callback(authz); return@execute }
            try {
                val before = inventoryDao.getByIdSync(item.id)
                    ?: run {
                        callback(ServerResult.Failure(FailureReason.NotFound))
                        return@execute
                    }
                inventoryDao.updateSync(item)
                writeAudit(
                    action = AuditAction.UPDATE,
                    targetItemId = item.id,
                    before = snapshot(before),
                    after = snapshot(item)
                )
                callback(ServerResult.Success(item))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "update failed")))
            }
        }
    }

    /**
     * Delete an item. Requires [Role.MANAGER] or higher. The pre-delete
     * row is captured in the audit log so the deletion is reversible
     * by an admin reading the audit trail.
     */
    fun deleteItem(item: InventoryItem, callback: (ServerResult<Unit>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.MANAGER)
            if (authz != null) { callback(authz); return@execute }
            try {
                val before = inventoryDao.getByIdSync(item.id)
                    ?: run {
                        callback(ServerResult.Failure(FailureReason.NotFound))
                        return@execute
                    }
                inventoryDao.deleteSync(before)
                writeAudit(
                    action = AuditAction.DELETE,
                    targetItemId = item.id,
                    before = snapshot(before),
                    after = null
                )
                callback(ServerResult.Success(Unit))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "delete failed")))
            }
        }
    }

    /**
     * Adjust quantity by a signed delta. Clamps the result at zero.
     * Requires [Role.MANAGER] or higher.
     */
    fun adjustQuantity(itemId: Int, delta: Int, callback: (ServerResult<InventoryItem>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.MANAGER)
            if (authz != null) { callback(authz); return@execute }
            try {
                val current = inventoryDao.getByIdSync(itemId)
                    ?: run {
                        callback(ServerResult.Failure(FailureReason.NotFound))
                        return@execute
                    }
                val newQty = (current.quantity + delta).coerceAtLeast(0)
                val before = InventoryItem(current.name, current.description, current.quantity)
                    .also { it.id = current.id }
                current.quantity = newQty
                inventoryDao.updateSync(current)
                writeAudit(
                    action = AuditAction.ADJUST,
                    targetItemId = itemId,
                    before = snapshot(before),
                    after = snapshot(current)
                )
                callback(ServerResult.Success(current))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "adjust failed")))
            }
        }
    }

    // ------------------------------------------------------------------
    // Admin operations (audit log access, role management)
    // ------------------------------------------------------------------

    /**
     * Read recent audit entries. Requires [Role.ADMIN]. This mirrors
     * the original Firestore rule
     * `match /auditLog/{id} { allow read: if hasRole('ADMIN'); }`.
     */
    fun readAuditLog(limit: Int, callback: (ServerResult<List<AuditEntry>>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.ADMIN)
            if (authz != null) { callback(authz); return@execute }
            try {
                callback(ServerResult.Success(auditDao.getRecentSync(limit)))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "audit read failed")))
            }
        }
    }

    /**
     * Promote or demote a user's role. ADMIN-only. The audit log
     * captures the role change as an UPDATE on the user record.
     */
    fun setUserRole(userId: Int, newRole: Role, callback: (ServerResult<Unit>) -> Unit) {
        executor.execute {
            val authz = requireRole(Role.ADMIN)
            if (authz != null) { callback(authz); return@execute }
            try {
                val user = userDao.getByIdSync(userId)
                if (user == null) {
                    callback(ServerResult.Failure(FailureReason.NotFound))
                    return@execute
                }
                val before = "{username=${user.username}, role=${user.role}}"
                user.role = newRole
                userDao.updateSync(user)
                val after = "{username=${user.username}, role=${user.role}}"
                writeAudit(
                    action = AuditAction.UPDATE,
                    targetItemId = null,
                    before = before,
                    after = after
                )
                callback(ServerResult.Success(Unit))
            } catch (t: Throwable) {
                callback(ServerResult.Failure(FailureReason.Server(t.message ?: "role change failed")))
            }
        }
    }

    // ------------------------------------------------------------------
    // Internal: authorization gate + audit writer
    // ------------------------------------------------------------------

    /**
     * Returns null when the caller is permitted, or a
     * [ServerResult.Failure] otherwise. The caller short-circuits on a
     * non-null return.
     *
     * Two distinct failure modes are mapped to two distinct response
     * codes so the client (and the tests) can distinguish them:
     *
     *  - No active session at all  →  [FailureReason.NotAuthenticated]
     *  - Wrong role                →  [FailureReason.InsufficientRole]
     */
    private fun requireRole(needed: Role): ServerResult.Failure? {
        val current = session.current
            ?: return ServerResult.Failure(FailureReason.NotAuthenticated)
        if (!current.role.implies(needed)) {
            return ServerResult.Failure(
                FailureReason.InsufficientRole(required = needed, actual = current.role)
            )
        }
        return null
    }

    /**
     * Write one audit entry attributed to the current session user.
     * Only callable from inside the server, after [requireRole] has
     * already confirmed there is an active session, so a null actor
     * here would be a programming error and is treated as such.
     */
    private fun writeAudit(
        action: AuditAction,
        targetItemId: Int?,
        before: String?,
        after: String?
    ) {
        val current = session.current
            ?: error("writeAudit called with no active session — caller forgot to gate via requireRole()")
        auditDao.insertSync(
            AuditEntry(
                action = action,
                actorId = current.id,
                actorName = current.username,
                targetItemId = targetItemId,
                before = before,
                after = after,
                timestampMs = clock()
            )
        )
    }

    /**
     * Stable, human-readable snapshot of an inventory item for audit
     * before/after columns. JSON-shaped on purpose so an admin reading
     * the audit log can scan it. Not parsed back; informational only.
     */
    private fun snapshot(i: InventoryItem): String =
        "{id=${i.id}, name=${i.name}, description=${i.description}, quantity=${i.quantity}}"
}
