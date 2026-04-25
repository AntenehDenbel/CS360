package com.example.inventoryapp.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

/**
 * Data Access Object for the {@code users} table.
 *
 * <p>Authentication logic is currently a literal username/password match,
 * which is appropriate for this milestone (architecture focus) but is
 * scheduled to be replaced with BCrypt-hashed credentials in the
 * Module Five (Databases & Security) enhancement.</p>
 */
@Dao
public interface UserDao {

    @Insert
    void insert(User user);

    @Query("SELECT * FROM users WHERE username = :username AND password = :password LIMIT 1")
    User authenticate(String username, String password);

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    User getUserByUsernameSync(String username);
}
