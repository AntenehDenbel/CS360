package com.example.inventoryapp.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * Room database for the InventoryApp.
 *
 * <p><b>Change from the original artifact:</b> the
 * {@code allowMainThreadQueries()} call has been removed from the
 * builder. Room will now throw {@code IllegalStateException} if any
 * query runs on the main thread, which forces all callers to use
 * either {@code LiveData} (which Room dispatches off-thread) or an
 * explicit background thread / coroutine. This catches bugs at
 * development time that the original code silently shipped.</p>
 *
 * <p>The singleton is constructed exactly once per process and is
 * thread-safe via double-checked locking on the class object.</p>
 */
@Database(entities = {User.class, InventoryItem.class}, version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    public abstract UserDao userDao();
    public abstract InventoryDao inventoryDao();

    private static volatile AppDatabase instance;

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            "inventory-db")
                            // allowMainThreadQueries() intentionally removed.
                            .build();
                }
            }
        }
        return instance;
    }
}
