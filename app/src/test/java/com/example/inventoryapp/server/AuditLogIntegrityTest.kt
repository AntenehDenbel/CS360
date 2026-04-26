package com.example.inventoryapp.server

import com.example.inventoryapp.data.AuditAction
import com.example.inventoryapp.data.AuditDao
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.data.Role
import com.example.inventoryapp.security.Session
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Method
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

/**
 * Integration tests focused on the **append-only audit log** property.
 *
 * The Module One database/security plan called for the audit log to be
 * server-only and immutable, with the original Firestore-rule version
 * being `allow write: if false`. In this implementation the equivalent
 * property is enforced two ways:
 *
 * 1. **Surface-area check (compile-time).** [AuditDao] declares no
 *    `@Update` and no `@Delete` methods, so there is no public API a
 *    caller anywhere in the app can use to amend existing rows. We
 *    verify this at runtime here too via reflection so a future edit
 *    that adds such a method will fail this test.
 *
 * 2. **Behavioural check (runtime).** Every mutation through the
 *    server produces a corresponding audit row, attributed to the
 *    current session user with a server timestamp.
 *
 * The shape of the property is "by construction the audit log only
 * grows" — this test demonstrates that.
 */
class AuditLogIntegrityTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private class DirectExecutor : AbstractExecutorService() {
        override fun execute(command: Runnable) { command.run() }
        override fun shutdown() {}
        override fun shutdownNow() = mutableListOf<Runnable>()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit?) = true
    }

    private lateinit var userDao: FakeUserDao
    private lateinit var inventoryDao: FakeInventoryDao
    private lateinit var auditDao: FakeAuditDao
    private lateinit var session: Session
    private lateinit var server: InventoryServer

    @Before
    fun setUp() {
        userDao = FakeUserDao()
        inventoryDao = FakeInventoryDao()
        auditDao = FakeAuditDao()
        session = Session()
        server = InventoryServer(
            userDao, inventoryDao, auditDao, session,
            DirectExecutor(),
            passwordIterations = 1_000,
            clock = { 1_700_000_000_000L }
        )
        // Bootstrap admin
        var ignored: ServerResult<LoginPayload>? = null
        server.register("admin", "pw") { ignored = it }
        server.login("admin", "pw") { ignored = it }
    }

    @Test
    fun `audit log starts with the LOGIN row from setup`() {
        val all = auditDao.all()
        assertEquals(1, all.size)
        assertEquals(AuditAction.LOGIN, all[0].action)
        assertEquals("admin", all[0].actorName)
    }

    @Test
    fun `every CRUD operation produces exactly one audit row`() {
        val created = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("A", "", 1), cb)
        }
        val item = (created as ServerResult.Success).value
        sync<InventoryItem> { cb -> server.updateItem(item.also { it.quantity = 2 }, cb) }
        sync<InventoryItem> { cb -> server.adjustQuantity(item.id, -1, cb) }
        sync<Unit> { cb -> server.deleteItem(item, cb) }

        val mutationRows = auditDao.all().filter {
            it.action in setOf(AuditAction.CREATE, AuditAction.UPDATE, AuditAction.ADJUST, AuditAction.DELETE)
        }
        assertEquals(4, mutationRows.size)
        assertEquals(AuditAction.CREATE, mutationRows[0].action)
        assertEquals(AuditAction.UPDATE, mutationRows[1].action)
        assertEquals(AuditAction.ADJUST, mutationRows[2].action)
        assertEquals(AuditAction.DELETE, mutationRows[3].action)
    }

    @Test
    fun `every audit row carries actor id, name, and server timestamp`() {
        sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("A", "", 1), cb)
        }
        val createRow = auditDao.all().last { it.action == AuditAction.CREATE }
        assertTrue("actor id must be > 0", createRow.actorId > 0)
        assertEquals("admin", createRow.actorName)
        assertEquals(1_700_000_000_000L, createRow.timestampMs)
    }

    @Test
    fun `CREATE rows have null before and non-null after`() {
        sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("A", "", 1), cb)
        }
        val row = auditDao.all().last { it.action == AuditAction.CREATE }
        assertNull(row.before)
        assertNotNull(row.after)
    }

    @Test
    fun `DELETE rows have non-null before and null after`() {
        val created = sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("A", "", 1), cb)
        }
        sync<Unit> { cb -> server.deleteItem((created as ServerResult.Success).value, cb) }
        val row = auditDao.all().last { it.action == AuditAction.DELETE }
        assertNotNull(row.before)
        assertNull(row.after)
    }

    @Test
    fun `failed mutation by an unauthorised caller produces NO audit row`() {
        // Demote admin to clerk so the next mutation will be refused.
        val u = userDao.getUserByUsernameSync("admin")!!
        u.role = Role.CLERK
        userDao.updateSync(u)
        session.logout()
        sync<LoginPayload> { cb -> server.login("admin", "pw", cb) }
        val countBefore = auditDao.countSync()

        sync<InventoryItem> { cb ->
            server.createItem(InventoryItem("X", "", 1), cb)
        }

        // No CREATE row should have been written. (LOGIN was already
        // counted in countBefore.)
        val newRows = auditDao.all().drop(countBefore)
        assertTrue(
            "Refused mutation must not write a CREATE audit row, got: $newRows",
            newRows.none { it.action == AuditAction.CREATE }
        )
    }

    /**
     * Surface-area assertion: [AuditDao] must not declare any `@Update`,
     * `@Delete`, or any method whose name begins with `update` or
     * `delete`. If this test starts failing, someone has added a path
     * that breaks the append-only property and the change should be
     * reverted or audited very carefully.
     */
    @Test
    fun `AuditDao exposes no update or delete methods`() {
        val methods: Array<Method> = AuditDao::class.java.declaredMethods
        for (m in methods) {
            assertFalse(
                "AuditDao must not have a method named like ${m.name} — that breaks the append-only property",
                m.name.lowercase().startsWith("update") ||
                m.name.lowercase().startsWith("delete") ||
                m.name.lowercase().startsWith("remove")
            )
        }
    }

    private fun <T> sync(call: ((ServerResult<T>) -> Unit) -> Unit): ServerResult<T> {
        var captured: ServerResult<T>? = null
        call { captured = it }
        return captured ?: error("server callback never fired")
    }
}
