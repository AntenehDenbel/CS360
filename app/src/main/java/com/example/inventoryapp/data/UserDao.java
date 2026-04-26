package com.example.inventoryapp.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

/**
 * Data Access Object for the {@code users} table.
 *
 * <h2>What changed in Module Five</h2>
 *
 * <p>The original CS 360 artifact's {@code authenticate(username, password)}
 * method has been removed. That method ran the literal SQL query</p>
 *
 * <pre>
 *   SELECT * FROM users
 *   WHERE username = :username AND password = :password
 *   LIMIT 1
 * </pre>
 *
 * <p>against the plaintext password column. Removing it has two effects:
 * authentication can no longer happen at the DAO layer (it has been
 * lifted into {@link com.example.inventoryapp.server.InventoryServer},
 * which performs constant-time {@code PBKDF2} hash comparison via
 * {@link com.example.inventoryapp.security.PasswordHasher}); and the
 * column referenced by the query no longer exists, because
 * {@link User} now stores {@code passwordHash} and {@code passwordSalt}
 * instead.</p>
 *
 * <p>The remaining query, {@link #getUserByUsernameSync(String)}, is
 * the one piece of database access the new server actually needs in
 * order to run a verification: look the user up by username, then
 * pass their stored hash and salt into {@code PasswordHasher.verify}.
 * Note that the query no longer touches a password column at all.</p>
 */
@Dao
public interface UserDao {

    /**
     * Insert a fully-prepared User row (with hash + salt + role
     * already populated by the server). Returns the auto-generated id
     * so the server can attribute subsequent audit events.
     */
    @Insert
    long insertSync(User user);

    /**
     * Update an existing user (used by the admin role-management
     * path). Synchronous because the server's executor is already on
     * a background thread.
     */
    @androidx.room.Update
    void updateSync(User user);

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    User getUserByUsernameSync(String username);

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    User getByIdSync(int id);

    @Query("SELECT * FROM users")
    List<User> getAllSync();
}
