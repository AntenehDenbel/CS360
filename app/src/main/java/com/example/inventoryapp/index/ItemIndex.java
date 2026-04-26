package com.example.inventoryapp.index;

import com.example.inventoryapp.data.InventoryItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * In-memory index over the inventory, coordinating three data
 * structures so each access pattern in the app gets the cheapest
 * possible lookup:
 *
 * <ul>
 *   <li><b>{@link Trie}</b> on item name &mdash; prefix search in
 *       {@code O(k + m)}, replacing the original linear scan over
 *       the full item list.</li>
 *   <li><b>{@code HashMap<Integer, InventoryItem>}</b> on item id
 *       &mdash; {@code O(1)} direct lookup, used when a UI event
 *       (card tap, deep-link) needs a specific item by primary key.</li>
 *   <li><b>{@link MinHeap}</b> on quantity ascending &mdash;
 *       {@code O(log n)} mutation, on-demand top-N read in
 *       {@code O(n log n)} on a heap copy. This replaces the
 *       original {@code SELECT * WHERE quantity <= 0} that re-scanned
 *       the full table on every change. The improvement is that the
 *       cost has moved from per-mutation (which fires constantly) to
 *       per-read of the dashboard (which fires rarely).</li>
 * </ul>
 *
 * <h2>Why redundant indices?</h2>
 *
 * <p>Each of the three structures answers a different question, and
 * each one is the wrong shape for the other two questions. A single
 * sorted list, for example, gives you fast top-N by quantity but is
 * useless for "items starting with H". This is the classic database
 * trade-off &mdash; multiple indices over the same data &mdash;
 * applied in-memory on the client.</p>
 *
 * <h2>Cache invalidation</h2>
 *
 * <p>The hard part of maintaining redundant indices is not building
 * them; it is keeping them consistent. Every mutation
 * ({@link #upsert}, {@link #remove}, {@link #rebuildFrom}) is
 * implemented so that the three structures all reflect the same
 * post-state, or none of them do. Mutations are expected to happen
 * on a single thread (the repository's executor) which is what makes
 * this safe without explicit synchronization.</p>
 *
 * <h2>What this class deliberately does NOT do</h2>
 *
 * <p>This index is a pure read-side accelerator. It never writes to
 * Room, never observes {@code LiveData}, and never knows about
 * Android. The repository owns persistence; the ViewModel owns UI
 * state; this class owns one job: answer queries fast.</p>
 */
public final class ItemIndex {

    private final Trie prefixIndex = new Trie();
    private final Map<Integer, InventoryItem> byId = new HashMap<>();
    private final MinHeap byQuantity = new MinHeap();

    /** Number of items currently indexed. */
    public int size() {
        return byId.size();
    }

    // ------------------------------------------------------------------
    // Read paths
    // ------------------------------------------------------------------

    /**
     * Items whose name starts with {@code prefix}, case-insensitive.
     * Time complexity: {@code O(k + m)} where {@code k = prefix.length()}
     * and {@code m} is the number of matches. This is the headline
     * win over the original artifact's linear scan.
     */
    public List<InventoryItem> search(String prefix) {
        return prefixIndex.wordsStartingWith(prefix);
    }

    /**
     * Direct lookup by Room primary key.
     * Time complexity: {@code O(1)} expected (HashMap).
     */
    public InventoryItem findById(int id) {
        return byId.get(id);
    }

    /**
     * The {@code n} items with the lowest quantity, ascending.
     * Replaces the original {@code SELECT * WHERE quantity <= 0}
     * full-table re-scan path.
     */
    public List<InventoryItem> lowStockTop(int n) {
        return byQuantity.peekTopN(n);
    }

    // ------------------------------------------------------------------
    // Write paths (consistency-critical)
    // ------------------------------------------------------------------

    /**
     * Insert or update an item across all three indices. If an item
     * with the same id is already present, it is fully replaced
     * before being re-indexed; this avoids the classic bug where the
     * trie still has the old name as a key after a rename.
     */
    public void upsert(InventoryItem item) {
        if (item == null) return;
        InventoryItem existing = byId.get(item.id);
        if (existing != null) {
            // Remove first so the trie does not retain the previous name
            // and so the heap's position map is updated cleanly.
            prefixIndex.remove(existing);
            byQuantity.remove(existing);
        }
        byId.put(item.id, item);
        prefixIndex.insert(item);
        byQuantity.insert(item);
    }

    /**
     * Remove an item from all three indices. Idempotent.
     */
    public void remove(InventoryItem item) {
        if (item == null) return;
        InventoryItem existing = byId.remove(item.id);
        if (existing == null) return;
        prefixIndex.remove(existing);
        byQuantity.remove(existing);
    }

    /**
     * Replace the entire contents of the index with the given list.
     * Called when a fresh snapshot arrives from {@code LiveData} on
     * app launch or after a large update. {@code O(n log n)} overall.
     */
    public void rebuildFrom(List<InventoryItem> items) {
        prefixIndex.clear();
        byId.clear();
        byQuantity.clear();
        if (items == null) return;
        for (InventoryItem item : items) {
            byId.put(item.id, item);
            prefixIndex.insert(item);
            byQuantity.insert(item);
        }
    }

    /** Snapshot of all currently indexed items, in no particular order. */
    public List<InventoryItem> snapshot() {
        return new ArrayList<>(byId.values());
    }
}
