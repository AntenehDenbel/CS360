package com.example.inventoryapp.index;

import com.example.inventoryapp.data.InventoryItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Binary min-heap of {@link InventoryItem} ordered by quantity
 * ascending, with an auxiliary {@code itemId -> heapIndex} map that
 * supports {@code O(log n)} updates of an arbitrary item.
 *
 * <p>The straightforward approach to "give me the top-N low-stock
 * items" would be to call {@code Collections.sort} on the full list
 * every time the inventory changes, which is {@code O(n log n)} per
 * mutation. The original artifact does effectively the same thing
 * by re-running the {@code WHERE quantity <= 0} query against Room
 * on every change. This heap replaces that pattern with:</p>
 *
 * <ul>
 *   <li>{@link #insert(InventoryItem)} — {@code O(log n)} amortized</li>
 *   <li>{@link #remove(InventoryItem)} — {@code O(log n)}</li>
 *   <li>{@link #siftUpdate(InventoryItem)} — {@code O(log n)} when an
 *       existing item's quantity changes</li>
 *   <li>{@link #peekTopN(int)} — {@code O(n log n)} on the heap copy.
 *       This is intentionally simple. The dashboard reads top-N
 *       far less often than the inventory mutates, so paying for a
 *       sort on read is cheaper overall than maintaining an
 *       always-sorted view. If top-N becomes a hot path, the
 *       standard improvement is to extract from a clone of the
 *       heap {@code N} times in {@code O(N log n)}.</li>
 * </ul>
 *
 * <p>The price is the auxiliary {@link #positions} map: roughly one
 * {@code Map.Entry} per indexed item, on the order of a few dozen
 * bytes per entry. For a few thousand items this is a small and
 * well-bounded memory cost.</p>
 *
 * <p>Java already ships {@code PriorityQueue}, but its
 * {@code remove(Object)} is {@code O(n)} because it has to scan the
 * heap array linearly to find the element. We need to update items
 * by id in {@code O(log n)}, so this implementation maintains its
 * own position map alongside the heap array.</p>
 *
 * <p>Not thread-safe by itself; serialized externally by
 * {@link ItemIndex}.</p>
 */
public final class MinHeap {

    /** Comparator used to order items. Quantity ascending; ties broken by id for stability. */
    private static final Comparator<InventoryItem> BY_QUANTITY =
            Comparator.comparingInt(InventoryItem::getQuantity)
                      .thenComparingInt(i -> i.id);

    private final List<InventoryItem> heap = new ArrayList<>();

    /**
     * Maps {@code item.id -> current index in heap[]}.
     * This is what makes {@link #siftUpdate(InventoryItem)} run in
     * {@code O(log n)} instead of {@code O(n)}.
     */
    private final Map<Integer, Integer> positions = new HashMap<>();

    public int size() {
        return heap.size();
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    /** Insert an item. Time complexity: {@code O(log n)}. */
    public void insert(InventoryItem item) {
        if (item == null) return;
        if (positions.containsKey(item.id)) {
            siftUpdate(item);
            return;
        }
        heap.add(item);
        int idx = heap.size() - 1;
        positions.put(item.id, idx);
        siftUp(idx);
    }

    /**
     * Remove an item from the heap. Time complexity: {@code O(log n)}
     * (constant-time lookup via {@link #positions}, then a single sift).
     */
    public void remove(InventoryItem item) {
        if (item == null) return;
        Integer idx = positions.remove(item.id);
        if (idx == null) return;
        int last = heap.size() - 1;
        if (idx == last) {
            heap.remove(last);
            return;
        }
        InventoryItem moved = heap.get(last);
        heap.set(idx, moved);
        positions.put(moved.id, idx);
        heap.remove(last);
        // The moved item could be larger or smaller than its new neighbors.
        siftDown(idx);
        siftUp(idx);
    }

    /**
     * Re-heapify after an existing item's quantity has changed. The
     * caller is expected to have already mutated {@code item.quantity}
     * before invoking this method. The combination of
     * {@code siftDown} + {@code siftUp} from a single position is
     * {@code O(log n)}.
     */
    public void siftUpdate(InventoryItem item) {
        if (item == null) return;
        Integer idx = positions.get(item.id);
        if (idx == null) {
            insert(item);
            return;
        }
        siftDown(idx);
        siftUp(idx);
    }

    /**
     * Peek at the top-{@code N} lowest-quantity items without
     * mutating the heap. Implemented by copying the heap array,
     * sorting it (since heap order is not the same as sort order),
     * and returning the first {@code N} elements.
     *
     * <p>Time complexity: {@code O(n log n)} on the copy. For
     * "show me the 10 lowest-stock items" with {@code n} in the
     * thousands, this is fine — but if this becomes a hot path in
     * the future, the standard improvement is to extract from a
     * {@code clone()} of the heap {@code N} times in
     * {@code O(N log n)}.</p>
     */
    public List<InventoryItem> peekTopN(int n) {
        if (n <= 0 || heap.isEmpty()) return new ArrayList<>();
        List<InventoryItem> sorted = new ArrayList<>(heap);
        sorted.sort(BY_QUANTITY);
        if (n >= sorted.size()) return sorted;
        return new ArrayList<>(sorted.subList(0, n));
    }

    /** Reset to empty. Used when {@link ItemIndex} rebuilds from a fresh snapshot. */
    public void clear() {
        heap.clear();
        positions.clear();
    }

    // ------------------------------------------------------------------
    // Internal heap mechanics
    // ------------------------------------------------------------------

    private void siftUp(int idx) {
        while (idx > 0) {
            int parent = (idx - 1) >>> 1;
            if (BY_QUANTITY.compare(heap.get(idx), heap.get(parent)) < 0) {
                swap(idx, parent);
                idx = parent;
            } else break;
        }
    }

    private void siftDown(int idx) {
        int n = heap.size();
        while (true) {
            int left = 2 * idx + 1;
            int right = 2 * idx + 2;
            int smallest = idx;
            if (left < n && BY_QUANTITY.compare(heap.get(left), heap.get(smallest)) < 0) {
                smallest = left;
            }
            if (right < n && BY_QUANTITY.compare(heap.get(right), heap.get(smallest)) < 0) {
                smallest = right;
            }
            if (smallest == idx) return;
            swap(idx, smallest);
            idx = smallest;
        }
    }

    private void swap(int i, int j) {
        InventoryItem a = heap.get(i);
        InventoryItem b = heap.get(j);
        heap.set(i, b);
        heap.set(j, a);
        positions.put(a.id, j);
        positions.put(b.id, i);
    }
}
