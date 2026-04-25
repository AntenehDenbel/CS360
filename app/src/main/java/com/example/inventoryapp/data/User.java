package com.example.inventoryapp.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Room entity representing an application user account.
 *
 * <p><b>NOTE on the {@code password} field:</b> in the original CS 360
 * artifact this field stored plaintext passwords. Hashing is intentionally
 * deferred to the Module Five (Databases & Security) enhancement, where
 * BCrypt salting will replace plaintext storage as part of the migration
 * to Firestore. The Module Three enhancement focuses on architecture, not
 * credential storage, so the field is unchanged here on purpose.</p>
 */
@Entity(tableName = "users")
public class User {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public String username;
    public String password;

    public User(String username, String password) {
        this.username = username;
        this.password = password;
    }
}
