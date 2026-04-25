package com.example.inventoryapp.repository;

import com.example.inventoryapp.data.User;

/**
 * Contract for user/authentication data access.
 *
 * <p>Same rationale as {@link InventoryRepository}: the UI depends on
 * the contract, not the storage technology, so credentials can move
 * to a hashed/cloud-backed store in Module Five without changes here.</p>
 *
 * <p>Each method is asynchronous. Results are returned via a
 * one-shot callback invoked on the repository's executor thread —
 * the caller (the ViewModel) is responsible for marshalling back
 * to the main thread before touching UI.</p>
 */
public interface UserRepository {

    interface Callback<T> {
        void onResult(T value);
    }

    /** Returns the matching user, or null if credentials are invalid. */
    void authenticate(String username, String password, Callback<User> callback);

    /** Creates a new user. The callback receives true on success,
     *  false if the username is already taken. */
    void createAccount(String username, String password, Callback<Boolean> callback);
}
