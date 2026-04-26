package com.example.inventoryapp.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

/**
 * Room database for the InventoryApp.
 *
 * <h2>Module Five changes</h2>
 *
 * <ol>
 *   <li><b>Schema version bumped from 1 to 2.</b> The {@link User}
 *       entity has been replaced with a Kotlin {@code data class} that
 *       drops the plaintext {@code password} column and adds three new
 *       columns: {@code passwordHash}, {@code passwordSalt}, and
 *       {@code role}. This is a destructive change to the
 *       {@code users} table.</li>
 *
 *   <li><b>New {@link AuditEntry} entity registered.</b> The audit log
 *       is the new immutable, append-only record of every mutation the
 *       server performs. It backs the audit-history feature called for
 *       in the Module One database/security plan.</li>
 *
 *   <li><b>{@link Converters} registered via {@code @TypeConverters}.</b>
 *       Required to persist the {@link Role} enum on the User entity.</li>
 *
 *   <li><b>{@code fallbackToDestructiveMigration()} configured.</b> A
 *       proper {@code Migration(1, 2)} would walk every existing user
 *       and either nuke their password or re-prompt them on next login.
 *       For an academic single-device project that has no production
 *       users, dropping and recreating the schema is the right choice
 *       and is documented as such in the narrative.</li>
 * </ol>
 *
 * <p>The Module Three property — main-thread queries throw rather than
 * silently working — is preserved unchanged.</p>
 */
@Database(
        entities = {User.class, InventoryItem.class, AuditEntry.class},
        version = 2,
        exportSchema = false
)
@TypeConverters(Converters.class)
public abstract class AppDatabase extends RoomDatabase {

    public abstract UserDao userDao();
    public abstract InventoryDao inventoryDao();
    public abstract AuditDao auditDao();

    private static volatile AppDatabase instance;

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "inventory-db")
                            // allowMainThreadQueries() intentionally remains absent.
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return instance;
    }
}
