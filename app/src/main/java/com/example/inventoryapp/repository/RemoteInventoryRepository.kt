package com.example.inventoryapp.repository

import androidx.lifecycle.LiveData
import com.example.inventoryapp.data.InventoryDao
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.server.FailureReason
import com.example.inventoryapp.server.InventoryServer
import com.example.inventoryapp.server.ServerResult

/**
 * Remote-server-backed implementation of [InventoryRepository].
 *
 * ## Where this fits in the Module Five enhancement
 *
 * In Milestone Two, the only implementation of [InventoryRepository]
 * was [RoomInventoryRepository], which talked to Room directly. The
 * Module One database/security plan called for replacing that with a
 * Firestore-backed implementation that would route every mutation
 * through a server that enforces authentication and role-based access
 * control. This class is that replacement, with two adaptations
 * driven by the choice to keep the project free of cloud dependencies:
 *
 *  1. The "remote" server is [InventoryServer] running in-process
 *     instead of in the cloud. The security architecture is the same.
 *  2. Reads continue to come straight from Room's LiveData. This is
 *     the offline-first piece — the local SQLite database is the
 *     read cache, and the server is the only writer. Because the
 *     server writes through the same DAO, the LiveData observers in
 *     the UI fire automatically when the server commits a mutation.
 *
 * ## Why writes go through the server but reads do not
 *
 * The security properties we care about — RBAC, audit log, attribution —
 * are properties of *mutation*. A clerk reading the inventory grid does
 * not need to be checked against a role beyond "is logged in". Routing
 * every read through the server would add latency and complexity for no
 * security benefit, and would defeat the offline-first design.
 *
 * If a future enhancement adds row-level read access control (for
 * example, "items in shelf B are only visible to the shelf-B clerk"),
 * the read path would move into the server too. For now, all reads
 * are open-once-authenticated, so the cheap LiveData path is correct.
 *
 * ## Backwards compatibility
 *
 * This class implements the unchanged [InventoryRepository] interface.
 * The ViewModel and Activity from Milestones Two and Three continue
 * to work unmodified — they observe LiveData and call `add` / `update`
 * / `delete` / `adjustQuantity` exactly as before. That was the
 * payoff of putting the repository behind an interface in the first
 * place: the data source can change underneath without touching UI.
 *
 * ## What happens on a refused write
 *
 * The server may refuse a write (no session, insufficient role,
 * server error). Today the [InventoryRepository] contract is "fire and
 * forget with an optional onComplete Runnable", so refusals are not
 * propagated back to the ViewModel. This is a known limitation — see
 * the narrative for the discussion of why I deliberately did not break
 * the M2 interface to add an error channel for this milestone.
 * Refusals are still recorded: the audit log captures every
 * authentication failure, and a refused mutation simply does not
 * change the LiveData snapshot, so the UI never shows a partial state.
 */
class RemoteInventoryRepository(
    private val server: InventoryServer,
    private val readDao: InventoryDao
) : InventoryRepository {

    override fun observeAll(): LiveData<List<InventoryItem>> = readDao.allItems
    override fun observeLowStock(): LiveData<List<InventoryItem>> = readDao.zeroStockItems

    override fun add(item: InventoryItem, onComplete: Runnable?) {
        server.createItem(item) { result ->
            // Honored by the existing InventoryRepository contract:
            // the callback runs whether the operation succeeded or was
            // refused. The UI will see refusals as "the LiveData did
            // not change" — which is correct — and successes as a fresh
            // emission triggered by the server's DAO write.
            logIfFailure("add", result)
            onComplete?.run()
        }
    }

    override fun update(item: InventoryItem, onComplete: Runnable?) {
        server.updateItem(item) { result ->
            logIfFailure("update", result)
            onComplete?.run()
        }
    }

    override fun delete(item: InventoryItem, onComplete: Runnable?) {
        server.deleteItem(item) { result ->
            logIfFailure("delete", result)
            onComplete?.run()
        }
    }

    override fun adjustQuantity(itemId: Int, delta: Int, onComplete: Runnable?) {
        server.adjustQuantity(itemId, delta) { result ->
            logIfFailure("adjustQuantity", result)
            onComplete?.run()
        }
    }

    /**
     * Lightweight logger for refused writes. In a production app this
     * would surface to a crash reporter or analytics; in this academic
     * project it goes to System.err so a developer running the app
     * sees refused writes immediately. Successful writes are not
     * logged here — they would just create noise.
     */
    private fun <T> logIfFailure(op: String, result: ServerResult<T>) {
        if (result is ServerResult.Failure) {
            val why = when (val r = result.reason) {
                is FailureReason.NotAuthenticated -> "no session"
                is FailureReason.InsufficientRole ->
                    "needs role ${r.required}, caller has ${r.actual}"
                is FailureReason.NotFound -> "item not found"
                is FailureReason.Server -> "server error: ${r.message}"
                FailureReason.DuplicateUsername,
                FailureReason.InvalidCredentials -> r.toString()
            }
            System.err.println("[RemoteInventoryRepository] $op refused: $why")
        }
    }
}
