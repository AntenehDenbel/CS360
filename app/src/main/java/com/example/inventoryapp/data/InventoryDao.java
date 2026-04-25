package com.example.inventoryapp.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/**
 * Data Access Object for the {@code inventory} table.
 *
 * <p>This interface is intentionally narrow: it exposes the raw CRUD
 * operations and observable queries the rest of the app needs, and
 * nothing else. Higher-level coordination (validation, threading,
 * audit hooks) lives in
 * {@link com.example.inventoryapp.repository.InventoryRepository}.</p>
 */
@Dao
public interface InventoryDao {

    @Insert
    void insert(InventoryItem item);

    @Update
    void update(InventoryItem item);

    @Delete
    void delete(InventoryItem item);

    @Query("SELECT * FROM inventory")
    LiveData<List<InventoryItem>> getAllItems();

    @Query("SELECT * FROM inventory WHERE quantity <= 0")
    LiveData<List<InventoryItem>> getZeroStockItems();

    /**
     * Synchronous lookup used by the repository on a background thread
     * (e.g. when adjusting quantity by a delta). Calling this on the
     * main thread will throw because main-thread queries are now
     * disabled on the Room builder.
     */
    @Query("SELECT * FROM inventory WHERE id = :id LIMIT 1")
    InventoryItem getByIdSync(int id);
}
