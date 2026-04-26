package com.example.inventoryapp.server

import com.example.inventoryapp.data.Role
import com.example.inventoryapp.security.AuthenticatedUser

/**
 * Sealed result type returned by every [InventoryServer] call.
 *
 * Modelling the boundary as a sealed class (rather than a thrown
 * exception) is deliberate. The server is a *simulation* of a remote
 * service, so its failure modes — bad credentials, insufficient role,
 * missing item, server-side error — should look to the caller exactly
 * like the response codes a real network API would return. The caller
 * pattern-matches on the result and decides how to surface it; nothing
 * is thrown across the boundary. This is the same shape Kotlin's
 * `Result<T>` provides, but explicit subclasses make each failure mode
 * grep-able and exhaustively-handleable.
 *
 * The `Failure` cases are intentionally generic at the boundary — for
 * instance, the server collapses "user does not exist" and "wrong
 * password" into the same [InvalidCredentials] response so that the
 * client cannot probe for valid usernames. (The audit log distinguishes
 * the two for the admin's later review.)
 */
sealed class ServerResult<out T> {

    /** The call succeeded; [value] is the result payload. */
    data class Success<T>(val value: T) : ServerResult<T>()

    /**
     * The call did not succeed. [reason] is one of the closed set of
     * [Failure] cases below; clients are expected to switch on it.
     */
    data class Failure(val reason: FailureReason) : ServerResult<Nothing>()
}

/**
 * Closed set of failure reasons the server can return.
 *
 *  - [InvalidCredentials]    — login attempt with unknown user or wrong
 *                              password. Same response either way.
 *  - [NotAuthenticated]      — a privileged call was made with no
 *                              active session.
 *  - [InsufficientRole]      — the active user's role does not satisfy
 *                              the role required for this operation.
 *  - [DuplicateUsername]     — sign-up attempted with an already-taken
 *                              username.
 *  - [NotFound]              — the requested item id does not exist.
 *  - [Server]                — anything else (DB error, etc).
 */
sealed class FailureReason {
    object InvalidCredentials : FailureReason()
    object NotAuthenticated : FailureReason()
    data class InsufficientRole(val required: Role, val actual: Role) : FailureReason()
    object DuplicateUsername : FailureReason()
    object NotFound : FailureReason()
    data class Server(val message: String) : FailureReason()
}

/**
 * Successful login payload — the same data carried by the [com.example.inventoryapp.security.Session].
 */
typealias LoginPayload = AuthenticatedUser
