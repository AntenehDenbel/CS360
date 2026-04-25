package com.example.inventoryapp;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.inventoryapp.data.InventoryItem;
import com.example.inventoryapp.repository.InventoryRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory fake of {@link InventoryRepository} used by ViewModel
 * unit tests. Runs every callback synchronously on the calling
 * thread, which is exactly what we want for a deterministic test.
 *
 * <p>This class is the payoff of putting the repository behind an
 * interface: the ViewModel never knows it is talking to a fake,
 * and we can verify business rules (validation, delete-actually-
 * persists, quantity clamping) without spinning up Room.</p>
 */
public class FakeInventoryRepository implements InventoryRepository {

    private final List<InventoryItem> backing = new ArrayList<>();
    private final MutableLiveData<List<InventoryItem>> all = new MutableLiveData<>();
    private final MutableLiveData<List<InventoryItem>> lowStock = new MutableLiveData<>();
    private int nextId = 1;

    public int addCount = 0;
    public int updateCount = 0;
    public int deleteCount = 0;

    public FakeInventoryRepository() {
        publish();
    }

    private void publish() {
        all.setValue(new ArrayList<>(backing));
        List<InventoryItem> low = new ArrayList<>();
        for (InventoryItem item : backing) {
            if (item.getQuantity() <= 0) low.add(item);
        }
        lowStock.setValue(low);
    }

    @Override
    public LiveData<List<InventoryItem>> observeAll() {
        return all;
    }

    @Override
    public LiveData<List<InventoryItem>> observeLowStock() {
        return lowStock;
    }

    @Override
    public void add(InventoryItem item, Runnable onComplete) {
        item.id = nextId++;
        backing.add(item);
        addCount++;
        publish();
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void update(InventoryItem item, Runnable onComplete) {
        for (int i = 0; i < backing.size(); i++) {
            if (backing.get(i).id == item.id) {
                backing.set(i, item);
                break;
            }
        }
        updateCount++;
        publish();
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void delete(InventoryItem item, Runnable onComplete) {
        backing.removeIf(i -> i.id == item.id);
        deleteCount++;
        publish();
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void adjustQuantity(int itemId, int delta, Runnable onComplete) {
        for (InventoryItem item : backing) {
            if (item.id == itemId) {
                int newQty = item.getQuantity() + delta;
                if (newQty < 0) newQty = 0;
                item.setQuantity(newQty);
                break;
            }
        }
        updateCount++;
        publish();
        if (onComplete != null) onComplete.run();
    }

    public List<InventoryItem> snapshot() {
        return new ArrayList<>(backing);
    }
}
