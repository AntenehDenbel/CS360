package com.example.inventoryapp.repository;

import androidx.lifecycle.LiveData;

import com.example.inventoryapp.data.InventoryItem;

import java.util.List;

/**
 * Contract for inventory data access.
 *
 * <p>The UI layer ({@code InventoryViewModel}, and ultimately the
 * Activities and Fragments) depends only on this interface, never on
 * a concrete implementation. This is the boundary that lets the
 * Module Five enhancement swap the Room-backed implementation for a
 * server-mediated one without touching the UI.</p>
 *
 * <p>Read paths return {@link LiveData} so the UI can observe changes
 * lifecycle-safely. Write paths are exposed as plain methods that the
 * ViewModel must invoke from a background thread (in this enhancement,
 * a single-thread {@code Executor} owned by the implementation).</p>
 *
 * <h2>What changed in Module Five</h2>
 *
 * <p>The contract itself is unchanged. The implementation that
 * {@link com.example.inventoryapp.InventoryApplication} now wires in
 * is {@link RemoteInventoryRepository}, which routes every mutation
 * through {@link com.example.inventoryapp.server.InventoryServer} so
 * authentication, role-based access control, and audit logging are
 * enforced on the server side. Reads still come from the local
 * {@link com.example.inventoryapp.data.InventoryDao}'s LiveData,
 * which acts as the offline-first read cache. The previous
 * {@link RoomInventoryRepository} is preserved in the source tree as
 * a comparison point.</p>
 */
public interface InventoryRepository {

    LiveData<List<InventoryItem>> observeAll();

    LiveData<List<InventoryItem>> observeLowStock();

    /**
     * Insert a new item. Runs asynchronously on the repository's
     * background executor; the {@code onComplete} callback is invoked
     * on that same background thread when the write finishes.
     *
     * @param item the item to insert
     * @param onComplete optional callback, may be {@code null}
     */
    void add(InventoryItem item, Runnable onComplete);

    /**
     * Update an existing item.
     */
    void update(InventoryItem item, Runnable onComplete);

    /**
     * Delete an item. <b>This is the path that fixes the original
     * artifact's delete bug</b>: in the original code the adapter
     * removed items from the in-memory list but never called the DAO,
     * so deletes did not persist. All deletes now go through this
     * repository method.
     */
    void delete(InventoryItem item, Runnable onComplete);

    /**
     * Adjust the quantity of an item by a signed delta.
     * If the resulting quantity would be negative, it is clamped to 0.
     */
    void adjustQuantity(int itemId, int delta, Runnable onComplete);
}
