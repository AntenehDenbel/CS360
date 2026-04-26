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

    /**
     * Module Five addition: synchronous insert that returns the new
     * auto-generated row id. The server uses the returned id to write
     * the corresponding audit entry that captures "user X created
     * item Y at timestamp T". Without this we could append CREATE
     * audit rows that pointed at a null target id.
     */
    @Insert
    long insertSync(InventoryItem item);

    @Update
    void update(InventoryItem item);

    /** Synchronous update used by the server's mutation pipeline. */
    @Update
    void updateSync(InventoryItem item);

    @Delete
    void delete(InventoryItem item);

    /** Synchronous delete used by the server's mutation pipeline. */
    @Delete
    void deleteSync(InventoryItem item);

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
