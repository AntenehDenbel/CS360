package com.example.inventoryapp.data

/**
 * Role-based access control levels for the inventory backend.
 *
 * In the original CS 360 artifact, every authenticated user had identical
 * privileges — anyone with a valid login could create, edit, or delete
 * any inventory item, and there was no concept of an administrator. This
 * is the role-modeling piece of the Module Five database/security
 * enhancement. It mirrors the role design described in the Module One
 * plan (`ADMIN`, `MANAGER`, `CLERK`).
 *
 * The roles are deliberately ordered so that higher privilege levels are
 * later in the enum. This makes "does role X imply role Y" comparisons
 * trivial via [implies] without needing a separate permissions table.
 *
 * - [CLERK]   — read-only access to the inventory grid. Cannot mutate.
 * - [MANAGER] — full CRUD on inventory items.
 * - [ADMIN]   — everything MANAGER can do, plus user administration
 *               and read access to the audit log.
 *
 * Authorization is enforced **server-side** in
 * [com.example.inventoryapp.server.InventoryServer], not by the client.
 * That is the most important property: a client that lies about its role
 * still cannot perform privileged operations because the server checks
 * the session's role on every request, not the request's claims.
 */
enum class Role {
    CLERK,
    MANAGER,
    ADMIN;

    /**
     * Returns true if this role grants at least the privileges of [other].
     * For example, `ADMIN.implies(CLERK)` is true; `CLERK.implies(MANAGER)`
     * is false. This is how the server checks "is the caller allowed to
     * mutate" without enumerating each (role, action) pair.
     */
    fun implies(other: Role): Boolean = this.ordinal >= other.ordinal
}
