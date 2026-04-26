package com.example.inventoryapp.security

import com.example.inventoryapp.data.Role

/**
 * Process-scoped record of the currently authenticated user.
 *
 * ## Why this is needed in Module Five
 *
 * In the original artifact and through Milestones Two and Three, the
 * concept of "who is logged in" effectively did not exist beyond the
 * implicit fact that `MainActivity` had successfully authenticated
 * before launching `InventoryActivity`. The user identity was never
 * carried forward, which meant:
 *
 *   1. Mutations could not be attributed to a specific user (so an
 *      audit log was impossible — see [com.example.inventoryapp.data.AuditEntry]).
 *   2. There was no way to enforce role-based authorization, because
 *      no role was associated with the active session.
 *
 * The new server architecture fixes both. [InventoryServer] requires
 * a [Session] on every privileged request and refuses to act if one is
 * absent or has the wrong role.
 *
 * ## Why "process-scoped" and not persistent
 *
 * The session is held in memory only and cleared on app process death.
 * The user logs back in next launch. This is intentional for an
 * inventory application: a warehouse Android device that's been left
 * unattended should not silently still be authenticated as the manager
 * who used it last shift. A real production app would add an idle
 * timeout on top of this; the model is the same.
 *
 * ## Threading
 *
 * Reads and writes are guarded by `@Synchronized`. The set is rare
 * (login / logout); reads are constant from the server thread. The
 * synchronization cost is irrelevant in practice.
 */
class Session {

    /**
     * The currently authenticated user record, or null if no one is
     * logged in. The server refuses every privileged request when this
     * is null.
     */
    @get:Synchronized
    @set:Synchronized
    var current: AuthenticatedUser? = null
        private set

    @Synchronized
    fun login(user: AuthenticatedUser) {
        current = user
    }

    @Synchronized
    fun logout() {
        current = null
    }

    @Synchronized
    fun isLoggedIn(): Boolean = current != null

    /**
     * Convenience for the UI: "is there anyone with at least the role
     * required to perform [needed]". Server still re-checks on the
     * actual call — this method is purely for UI affordance (e.g. hide
     * a Delete button from a CLERK).
     */
    @Synchronized
    fun hasRole(needed: Role): Boolean {
        val u = current ?: return false
        return u.role.implies(needed)
    }
}

/**
 * Snapshot of the authenticated user, scoped to a single login.
 *
 * Deliberately does **not** include the password hash or salt — those
 * never leave the persistence layer. The session only carries the
 * minimum identifying information needed to attribute audit events
 * and check authorization.
 */
data class AuthenticatedUser(
    val id: Int,
    val username: String,
    val role: Role
)
