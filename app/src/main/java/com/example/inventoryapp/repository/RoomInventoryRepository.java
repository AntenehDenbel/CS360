package com.example.inventoryapp.repository;

import androidx.lifecycle.LiveData;

import com.example.inventoryapp.data.InventoryDao;
import com.example.inventoryapp.data.InventoryItem;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Room-backed implementation of {@link InventoryRepository}.
 *
 * <p>Owns a single-thread {@code ExecutorService} for all write
 * operations. This replaces the original artifact's pattern of
 * spawning a fresh {@code new Thread()} on every database write,
 * which was unsafe (no lifecycle awareness, no back-pressure, no
 * coordination across writes).</p>
 *
 * <p>A single-thread executor is intentional: it serializes writes
 * against the same SQLite database file, which avoids interleaved
 * partial writes and gives a deterministic ordering for the
 * audit-log feature scheduled in Module Five.</p>
 */
public class RoomInventoryRepository implements InventoryRepository {

    private final InventoryDao dao;
    private final ExecutorService writeExecutor;

    public RoomInventoryRepository(InventoryDao dao) {
        this.dao = dao;
        this.writeExecutor = Executors.newSingleThreadExecutor();
    }

    @Override
    public LiveData<List<InventoryItem>> observeAll() {
        return dao.getAllItems();
    }

    @Override
    public LiveData<List<InventoryItem>> observeLowStock() {
        return dao.getZeroStockItems();
    }

    @Override
    public void add(InventoryItem item, Runnable onComplete) {
        writeExecutor.execute(() -> {
            dao.insert(item);
            if (onComplete != null) onComplete.run();
        });
    }

    @Override
    public void update(InventoryItem item, Runnable onComplete) {
        writeExecutor.execute(() -> {
            dao.update(item);
            if (onComplete != null) onComplete.run();
        });
    }

    @Override
    public void delete(InventoryItem item, Runnable onComplete) {
        writeExecutor.execute(() -> {
            dao.delete(item);
            if (onComplete != null) onComplete.run();
        });
    }

    @Override
    public void adjustQuantity(int itemId, int delta, Runnable onComplete) {
        writeExecutor.execute(() -> {
            InventoryItem current = dao.getByIdSync(itemId);
            if (current == null) {
                if (onComplete != null) onComplete.run();
                return;
            }
            int newQty = current.getQuantity() + delta;
            if (newQty < 0) newQty = 0;
            current.setQuantity(newQty);
            dao.update(current);
            if (onComplete != null) onComplete.run();
        });
    }
}
