package com.example.inventoryapp.security

import com.example.inventoryapp.data.Role

/**
 * Conceptual model of authorization failure modes.
 *
 * ## Note: not currently thrown
 *
 * The [com.example.inventoryapp.server.InventoryServer] does not throw
 * exceptions across its boundary. It returns
 * [com.example.inventoryapp.server.ServerResult.Failure] instead, with
 * one of the [com.example.inventoryapp.server.FailureReason] subclasses
 * naming the cause. That is the right shape for a simulated remote
 * service: a real network client would receive an HTTP status code, not
 * a thrown exception, so we model the same.
 *
 * This sealed class exists as a parallel, in-process exception type
 * for callers that prefer the throws/try-catch idiom (e.g. a future
 * coroutine-based server wrapper that wants to use `try { server.x() }`
 * rather than callbacks). It is preserved so that adding such a wrapper
 * later does not need to invent a new exception hierarchy.
 *
 * ## The two cases
 *
 *  - [NotAuthenticated] — there is no active session at all. The server
 *    refuses everything except login and registration.
 *  - [InsufficientRole] — there is an active session, but the user's
 *    role does not satisfy the required role for this operation.
 */
sealed class AuthorizationException(message: String) : RuntimeException(message) {

    class NotAuthenticated :
        AuthorizationException("No active session. Login required.")

    class InsufficientRole(val required: Role, val actual: Role) :
        AuthorizationException(
            "Operation requires role $required or higher; caller has $actual"
        )
}
