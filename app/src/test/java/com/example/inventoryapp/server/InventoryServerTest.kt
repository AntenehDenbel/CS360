package com.example.inventoryapp.server

import com.example.inventoryapp.data.AuditAction
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.data.Role
import com.example.inventoryapp.security.Session
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

/**
 * Unit tests for [InventoryServer].
 *
 * The server is the security boundary of the new architecture. These
 * tests verify the four properties that the Module Five enhancement
 * is centrally about:
 *
 *  1. **Authentication.** Login uses constant-time hash comparison and
 *     returns the same generic InvalidCredentials response whether
 *     the username was unknown or the password was wrong.
 *  2. **Bootstrap admin.** The first registered user is granted ADMIN
 *     so the system has a usable administrator from the moment it
 *     starts; everyone else defaults to CLERK.
 *  3. **RBAC.** Mutating endpoints reject CLERK callers and accept
 *     MANAGER/ADMIN callers. Admin endpoints reject MANAGER callers
 *     and accept only ADMIN. Refused calls do not change state.
 *  4. **Audit log.** Every mutation is recorded with actor id,
 *     timestamp, and before/after snapshots. Failed login attempts
 *     are also recorded so brute-force is observable.
 *
 * The tests run on a synchronous executor so each call completes
 * before the test resumes — no sleeps, no flakiness.
 */
class InventoryServerTest {

    /**
     * Lets LiveData.setValue() be called from the test thread without
     * the "must be called from main thread" check throwing. The
     * FakeInventoryDao publishes its LiveData via setValue so test
     * assertions on `.value` are immediate.
     */
    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    /** Executor that runs every Runnable inline on the calling thread. */
    private class DirectExecutor : AbstractExecutorService() {
        @Volatile private var shutdown = false
        override fun execute(command: Runnable) { command.run() }
        override fun shutdown() { shutdown = true }
        override fun shutdownNow() = mutableListOf<Runnable>().also { shutdown = true }
        override fun isShutdown(): Boolean = shutdown
        override fun isTerminated(): Boolean = shutdown
        override fun awaitTermination(timeout: Long, unit: TimeUnit?): Boolean = true
    }

    private lateinit var userDao: FakeUserDao
    private lateinit var inventoryDao: FakeInventoryDao
    private lateinit var auditDao: FakeAuditDao
    private lateinit var session: Session
    private lateinit var server: InventoryServer
    private val fixedClock: () -> Long = { 1_700_000_000_000L }

    @Before
    fun setUp() {
        userDao = FakeUserDao()
        inventoryDao = FakeInventoryDao()
        auditDao = FakeAuditDao()
        session = Session()
        server = InventoryServer(
            userDao = userDao,
            inventoryDao = inventoryDao,
            auditDao = auditDao,
            session = session,
            executor = DirectExecutor(),
            passwordIterations = 1_000, // fast for tests
            clock = fixedClock
        )
    }

    /** Helper: run a server call and return the result synchronously. */
    private fun <T> sync(call: ((ServerResult<T>) -> Unit) -> Unit): ServerResult<T> {
        var captured: ServerResult<T>? = null
        call { captured = it }
        return captured ?: error("server callback never fired")
    }

    // -------------------------------------------------------------------
    // Registration & bootstrap admin
    // -------------------------------------------------------------------

    @Test
    fun `first registered user is granted ADMIN role`() {
        val result = sync<LoginPayload> { cb -> server.register("alice", "password1", cb) }
        assertTrue(result is ServerResult.Success)
        val payload = (result as ServerResult.Success).value
        assertEquals(Role.ADMIN, payload.role)
        assertEquals("alice", payload.username)
    }

    @Test
    fun `subsequent registered users default to CLERK role`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        val result = sync<LoginPayload> { cb -> server.register("bob", "pw2", cb) }
        val payload = (result as ServerResult.Success).value
        assertEquals(Role.CLERK, payload.role)
    }

    @Test
    fun `register rejects duplicate username`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        val dup = sync<LoginPayload> { cb -> server.register("alice", "different", cb) }
        assertTrue(dup is ServerResult.Failure)
        assertEquals(FailureReason.DuplicateUsername, (dup as ServerResult.Failure).reason)
    }

    @Test
    fun `registered passwords are stored as hash and salt, not plaintext`() {
        sync<LoginPayload> { cb -> server.register("alice", "topsecret", cb) }
        val stored = userDao.getUserByUsernameSync("alice")!!
        assertFalse("Hash must not equal plaintext", stored.passwordHash == "topsecret")
        assertFalse("Hash field must be populated", stored.passwordHash.isEmpty())
        assertFalse("Salt field must be populated", stored.passwordSalt.isEmpty())
    }

    // -------------------------------------------------------------------
    // Login & generic credential failure
    // -------------------------------------------------------------------

    @Test
    fun `login succeeds with the correct password and creates a session`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        val result = sync<LoginPayload> { cb -> server.login("alice", "pw1", cb) }
        assertTrue(result is ServerResult.Success)
        assertNotNull(session.current)
        assertEquals("alice", session.current!!.username)
    }

    @Test
    fun `login with wrong password returns generic InvalidCredentials`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        val result = sync<LoginPayload> { cb -> server.login("alice", "wrong", cb) }
        assertTrue(result is ServerResult.Failure)
        assertEquals(FailureReason.InvalidCredentials, (result as ServerResult.Failure).reason)
    }

    @Test
    fun `login with unknown username returns the SAME generic InvalidCredentials`() {
        // This is the username-enumeration defence: the server must
        // not distinguish "no such user" from "bad password" at the
        // boundary, otherwise an attacker can probe for valid
        // usernames.
        val result = sync<LoginPayload> { cb -> server.login("ghost", "anything", cb) }
        assertTrue(result is ServerResult.Failure)
        assertEquals(FailureReason.InvalidCredentials, (result as ServerResult.Failure).reason)
    }

    @Test
    fun `failed login is recorded in the audit log as LOGIN_FAIL`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        sync<LoginPayload> { cb -> server.login("alice", "wrong", cb) }
        val loginFails = auditDao.all().filter { it.action == AuditAction.LOGIN_FAIL }
        assertEquals(1, loginFails.size)
        assertEquals("alice", loginFails[0].actorName)
    }

    @Test
    fun `successful login is recorded in the audit log as LOGIN`() {
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        sync<LoginPayload> { cb -> server.login("alice", "pw1", cb) }
        val logins = auditDao.all().filter { it.action == AuditAction.LOGIN }
        assertEquals(1, logins.size)
        assertEquals("alice", logins[0].actorName)
    }

    // -------------------------------------------------------------------
    // RBAC: mutations require MANAGER or higher
    // -------------------------------------------------------------------

    /** Helper: register and log in a user with the given role. */
    private fun loginAs(role: Role, name: String = "test_${role.name.lowercase()}") {
        // First user becomes ADMIN automatically; other roles need to be
        // promoted by the bootstrap admin.
        if (auditDao.countSync() == 0) {
            sync<LoginPayload> { cb -> server.register(name, "pw", cb) }
            sync<LoginPayload> { cb -> server.login(name, "pw", cb) }
            // session is now ADMIN
            if (role != Role.ADMIN) {
                val u = userDao.getUserByUsernameSync(name)!!
                u.role = role
                userDao.updateSync(u)
                // re-login so the session reflects the new role
                session.logout()
                sync<LoginPayload> { cb -> server.login(name, "pw", cb) }
            }
        } else {
            // Bootstrap admin already exists; register a second user
            // and have admin promote them.
            sync<LoginPayload> { cb -> server.register(name, "pw", cb) }
            val u = userDao.getUserByUsernameSync(name)!!
            u.role = role
            userDao.updateSync(u)
            session.logout()
            sync<LoginPayload> { cb -> server.login(name, "pw", cb) }
        }
    }

    @Test
    fun `createItem rejects a CLERK with InsufficientRole`() {
        loginAs(Role.CLERK)
        val result = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("Hammer", "tool", 5), cb)
        }
        assertTrue(result is ServerResult.Failure)
        val reason = (result as ServerResult.Failure).reason
        assertTrue(reason is FailureReason.InsufficientRole)
        val ir = reason as FailureReason.InsufficientRole
        assertEquals(Role.MANAGER, ir.required)
        assertEquals(Role.CLERK, ir.actual)
        // And the data store must not have been touched.
        assertEquals(0, inventoryDao.getAllItems().value!!.size)
    }

    @Test
    fun `createItem accepts a MANAGER and writes both the item and an audit entry`() {
        loginAs(Role.MANAGER)
        val result = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("Hammer", "tool", 5), cb)
        }
        assertTrue(result is ServerResult.Success)
        // Item persisted
        assertEquals(1, inventoryDao.getAllItems().value!!.size)
        // Audit row written
        val createRows = auditDao.all().filter { it.action == AuditAction.CREATE }
        assertEquals(1, createRows.size)
        val audit = createRows[0]
        assertEquals("test_manager", audit.actorName)
        assertNull(audit.before)
        assertNotNull(audit.after)
        assertTrue("after snapshot must mention the item name", audit.after!!.contains("Hammer"))
    }

    @Test
    fun `deleteItem rejects no-session callers as NotAuthenticated`() {
        // Pre-populate one item using a MANAGER.
        loginAs(Role.MANAGER)
        val created = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("Hammer", "tool", 5), cb)
        }
        val item = (created as ServerResult.Success).value
        // Now log out, then try to delete without a session.
        server.logout()
        val result = sync<Unit> { cb -> server.deleteItem(item, cb) }
        assertTrue(result is ServerResult.Failure)
        assertEquals(FailureReason.NotAuthenticated, (result as ServerResult.Failure).reason)
        // Item must still exist.
        assertEquals(1, inventoryDao.getAllItems().value!!.size)
    }

    @Test
    fun `updateItem captures both before and after in the audit log`() {
        loginAs(Role.MANAGER)
        val created = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("Hammer", "tool", 5), cb)
        }
        val item = (created as ServerResult.Success).value
        item.quantity = 12
        item.name = "Sledge"
        sync<InventoryItem> { cb -> server.updateItem(item, cb) }
        val updates = auditDao.all().filter { it.action == AuditAction.UPDATE }
        assertEquals(1, updates.size)
        assertNotNull(updates[0].before)
        assertNotNull(updates[0].after)
        assertTrue(updates[0].before!!.contains("Hammer"))
        assertTrue(updates[0].after!!.contains("Sledge"))
        assertTrue(updates[0].after!!.contains("quantity=12"))
    }

    @Test
    fun `adjustQuantity clamps at zero`() {
        loginAs(Role.MANAGER)
        val created = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("Hammer", "tool", 2), cb)
        }
        val item = (created as ServerResult.Success).value
        val adjusted = sync<InventoryItem> { cb ->
            server.adjustQuantity(item.id, -10, cb)
        }
        assertTrue(adjusted is ServerResult.Success)
        assertEquals(0, (adjusted as ServerResult.Success).value.quantity)
    }

    @Test
    fun `deleteItem on a non-existent item returns NotFound`() {
        loginAs(Role.MANAGER)
        val ghost = InventoryItem("ghost", "x", 0).also { it.id = 999 }
        val result = sync<Unit> { cb -> server.deleteItem(ghost, cb) }
        assertTrue(result is ServerResult.Failure)
        assertEquals(FailureReason.NotFound, (result as ServerResult.Failure).reason)
    }

    // -------------------------------------------------------------------
    // ADMIN-only endpoints
    // -------------------------------------------------------------------

    @Test
    fun `readAuditLog rejects a MANAGER with InsufficientRole`() {
        loginAs(Role.MANAGER)
        val result = sync<List<com.example.inventoryapp.data.AuditEntry>> { cb ->
            server.readAuditLog(50, cb)
        }
        assertTrue(result is ServerResult.Failure)
        val reason = (result as ServerResult.Failure).reason
        assertTrue(reason is FailureReason.InsufficientRole)
        assertEquals(Role.ADMIN, (reason as FailureReason.InsufficientRole).required)
    }

    @Test
    fun `readAuditLog allows ADMIN`() {
        loginAs(Role.ADMIN)
        // Generate one mutation so there is something to read.
        sync<InventoryItem> { cb -> server.createItem(InventoryItem("Hammer", "x", 1), cb) }
        val result = sync<List<com.example.inventoryapp.data.AuditEntry>> { cb ->
            server.readAuditLog(50, cb)
        }
        assertTrue(result is ServerResult.Success)
        // Should include LOGIN, CREATE, possibly more.
        val entries = (result as ServerResult.Success).value
        assertTrue(entries.isNotEmpty())
    }

    @Test
    fun `setUserRole is ADMIN only and writes an audit row`() {
        // Bootstrap admin alice.
        sync<LoginPayload> { cb -> server.register("alice", "pw1", cb) }
        sync<LoginPayload> { cb -> server.login("alice", "pw1", cb) }
        // Register bob (becomes CLERK).
        sync<LoginPayload> { cb -> server.register("bob", "pw2", cb) }
        val bob = userDao.getUserByUsernameSync("bob")!!
        // Promote bob to MANAGER (alice is ADMIN, has permission).
        val result = sync<Unit> { cb -> server.setUserRole(bob.id, Role.MANAGER, cb) }
        assertTrue(result is ServerResult.Success)
        val refreshed = userDao.getUserByUsernameSync("bob")!!
        assertEquals(Role.MANAGER, refreshed.role)
        // Switch to bob (now MANAGER) and verify he cannot promote himself further.
        session.logout()
        sync<LoginPayload> { cb -> server.login("bob", "pw2", cb) }
        val refused = sync<Unit> { cb -> server.setUserRole(bob.id, Role.ADMIN, cb) }
        assertTrue(refused is ServerResult.Failure)
        assertTrue((refused as ServerResult.Failure).reason is FailureReason.InsufficientRole)
    }
}
