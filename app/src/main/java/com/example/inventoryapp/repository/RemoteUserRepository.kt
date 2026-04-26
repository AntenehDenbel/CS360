package com.example.inventoryapp.repository

import com.example.inventoryapp.data.User
import com.example.inventoryapp.server.FailureReason
import com.example.inventoryapp.server.InventoryServer
import com.example.inventoryapp.server.ServerResult

/**
 * Server-backed implementation of [UserRepository].
 *
 * Like [RemoteInventoryRepository], this class exists to swap the
 * Module Two Room-backed user authentication path for one that goes
 * through [InventoryServer]. The server is what actually verifies
 * passwords (constant-time PBKDF2 comparison via
 * [com.example.inventoryapp.security.PasswordHasher]) and creates
 * sessions; this class is just the adapter that exposes that
 * functionality to the existing [UserRepository] callback contract
 * the [com.example.inventoryapp.viewmodel.LoginViewModel] expects.
 *
 * ## A note on the User adapter object returned by authenticate
 *
 * The [UserRepository] contract says `authenticate` returns a [User]
 * or null. To keep the contract unchanged for Milestone Five, this
 * class constructs a sentinel [User] containing only the fields the
 * LoginViewModel actually reads (id and username). The hash and salt
 * are intentionally left as empty strings — the ViewModel never
 * touches them, and storing the real values in a transient object
 * passed back to the UI would be unnecessary exposure of secrets.
 * If a future enhancement broadens [UserRepository.authenticate]'s
 * return type, this adapter goes away.
 */
class RemoteUserRepository(
    private val server: InventoryServer
) : UserRepository {

    override fun authenticate(
        username: String,
        password: String,
        callback: UserRepository.Callback<User>
    ) {
        server.login(username, password) { result ->
            when (result) {
                is ServerResult.Success -> {
                    val payload = result.value
                    val sentinel = User(
                        username = payload.username,
                        passwordHash = "",
                        passwordSalt = "",
                        role = payload.role,
                        id = payload.id
                    )
                    callback.onResult(sentinel)
                }
                is ServerResult.Failure -> callback.onResult(null)
            }
        }
    }

    override fun createAccount(
        username: String,
        password: String,
        callback: UserRepository.Callback<Boolean>
    ) {
        server.register(username, password) { result ->
            when (result) {
                is ServerResult.Success -> callback.onResult(true)
                is ServerResult.Failure -> {
                    // Only "username taken" should report false; other
                    // failures (server errors) also report false but
                    // are logged for the developer's benefit.
                    if (result.reason !is FailureReason.DuplicateUsername) {
                        System.err.println(
                            "[RemoteUserRepository] register failed: ${result.reason}"
                        )
                    }
                    callback.onResult(false)
                }
            }
        }
    }
}
