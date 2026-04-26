package com.example.inventoryapp.server

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.inventoryapp.data.AuditDao
import com.example.inventoryapp.data.AuditEntry
import com.example.inventoryapp.data.InventoryDao
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.data.User
import com.example.inventoryapp.data.UserDao
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory fake implementations of the three DAOs the server needs.
 *
 * These exist only for unit tests. They mimic Room's auto-generated
 * primary key behaviour (call insertSync, get back a fresh integer id)
 * so that audit-log attribution and the Session id continue to be
 * realistic in the test environment.
 *
 * The Application code uses the real Room implementations; nothing
 * outside the test source set ever sees these classes.
 */

class FakeUserDao : UserDao {
    private val nextId = AtomicInteger(1)
    private val byId = LinkedHashMap<Int, User>()
    private val byName = HashMap<String, User>()

    override fun insertSync(user: User): Long {
        val id = nextId.getAndIncrement()
        user.id = id
        // Defensive copy so external mutation does not corrupt the DAO state.
        val stored = user.copy()
        byId[id] = stored
        byName[stored.username] = stored
        return id.toLong()
    }

    override fun updateSync(user: User) {
        val existing = byId[user.id] ?: return
        // Replace the stored row; since user references may share, copy out.
        val updated = user.copy()
        byId[updated.id] = updated
        byName[updated.username] = updated
        // If username changed (we don't currently support that, but defend)
        if (existing.username != updated.username) {
            byName.remove(existing.username)
        }
    }

    override fun getUserByUsernameSync(username: String?): User? {
        if (username == null) return null
        // Return a copy so the caller cannot reach in and mutate the DAO state.
        return byName[username]?.copy()
    }

    override fun getByIdSync(id: Int): User? = byId[id]?.copy()

    override fun getAllSync(): MutableList<User> =
        byId.values.map { it.copy() }.toMutableList()
}

class FakeInventoryDao : InventoryDao {
    private val nextId = AtomicInteger(1)
    private val byId = LinkedHashMap<Int, InventoryItem>()
    private val allItemsLive = MutableLiveData<List<InventoryItem>>(emptyList())
    private val zeroStockLive = MutableLiveData<List<InventoryItem>>(emptyList())

    override fun insert(item: InventoryItem) {
        insertSync(item)
    }

    override fun insertSync(item: InventoryItem): Long {
        val id = nextId.getAndIncrement()
        item.id = id
        byId[id] = clone(item)
        publish()
        return id.toLong()
    }

    override fun update(item: InventoryItem) { updateSync(item) }
    override fun updateSync(item: InventoryItem) {
        if (!byId.containsKey(item.id)) return
        byId[item.id] = clone(item)
        publish()
    }

    override fun delete(item: InventoryItem) { deleteSync(item) }
    override fun deleteSync(item: InventoryItem) {
        byId.remove(item.id)
        publish()
    }

    override fun getAllItems(): LiveData<List<InventoryItem>> = allItemsLive
    override fun getZeroStockItems(): LiveData<List<InventoryItem>> = zeroStockLive
    override fun getByIdSync(id: Int): InventoryItem? = byId[id]?.let { clone(it) }

    private fun publish() {
        // setValue (not postValue) so the LiveData is updated synchronously
        // on the calling thread. Tests must install InstantTaskExecutorRule
        // so the main-thread check does not throw.
        allItemsLive.value = byId.values.map { clone(it) }
        zeroStockLive.value = byId.values.filter { it.quantity <= 0 }.map { clone(it) }
    }

    private fun clone(i: InventoryItem): InventoryItem {
        val copy = InventoryItem(i.name, i.description, i.quantity)
        copy.id = i.id
        return copy
    }
}

class FakeAuditDao : AuditDao {
    private val nextId = AtomicLong(1)
    private val rows = mutableListOf<AuditEntry>()

    override fun insertSync(entry: AuditEntry): Long {
        val id = nextId.getAndIncrement()
        entry.id = id
        rows.add(entry.copy())
        return id
    }

    override fun getRecentSync(limit: Int): MutableList<AuditEntry> =
        rows.sortedByDescending { it.timestampMs }.take(limit).map { it.copy() }.toMutableList()

    override fun observeRecent(limit: Int): LiveData<List<AuditEntry>> {
        val live = MutableLiveData<List<AuditEntry>>()
        // setValue, not postValue: under InstantTaskExecutorRule the
        // value is visible to the test on the next read.
        live.value = getRecentSync(limit)
        return live
    }

    override fun countSync(): Int = rows.size

    /** Test-only helper: snapshot of all audit entries in insertion order. */
    fun all(): List<AuditEntry> = rows.toList()
}
