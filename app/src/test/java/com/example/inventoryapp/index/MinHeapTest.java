package com.example.inventoryapp.index;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.inventoryapp.data.InventoryItem;

import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Random;

/**
 * Unit tests for {@link MinHeap}.
 *
 * <p>The interesting properties to verify here are:</p>
 * <ul>
 *   <li>The heap returns items in ascending quantity order.</li>
 *   <li>{@code siftUpdate} correctly re-positions an item whose
 *       quantity changed, in either direction.</li>
 *   <li>{@code remove} of a non-leaf element does not corrupt the
 *       position map (this was the trickiest bit to get right).</li>
 *   <li>A randomized stress test agrees with a sorted reference list.</li>
 * </ul>
 */
public class MinHeapTest {

    private MinHeap heap;

    private static InventoryItem item(int id, int qty) {
        InventoryItem i = new InventoryItem("item-" + id, "", qty);
        i.id = id;
        return i;
    }

    @Before
    public void setUp() {
        heap = new MinHeap();
    }

    @Test
    public void empty_peekReturnsEmptyList() {
        assertTrue(heap.isEmpty());
        assertTrue(heap.peekTopN(5).isEmpty());
    }

    @Test
    public void singleInsert_isTop() {
        heap.insert(item(1, 7));
        List<InventoryItem> top = heap.peekTopN(1);
        assertEquals(1, top.size());
        assertEquals(7, top.get(0).getQuantity());
    }

    @Test
    public void multipleInserts_topNIsAscending() {
        heap.insert(item(1, 5));
        heap.insert(item(2, 1));
        heap.insert(item(3, 9));
        heap.insert(item(4, 3));
        heap.insert(item(5, 0));

        List<InventoryItem> top = heap.peekTopN(3);
        assertEquals(3, top.size());
        assertEquals(0, top.get(0).getQuantity());
        assertEquals(1, top.get(1).getQuantity());
        assertEquals(3, top.get(2).getQuantity());
    }

    @Test
    public void peekTopN_largerThanHeap_returnsAll() {
        heap.insert(item(1, 5));
        heap.insert(item(2, 1));
        List<InventoryItem> top = heap.peekTopN(50);
        assertEquals(2, top.size());
    }

    @Test
    public void siftUpdate_quantityDecreased_movesToTop() {
        InventoryItem a = item(1, 100);
        heap.insert(item(2, 5));
        heap.insert(item(3, 1));
        heap.insert(a);
        // a starts at the bottom; after dropping its quantity it should be at the top.
        a.setQuantity(0);
        heap.siftUpdate(a);

        List<InventoryItem> top = heap.peekTopN(1);
        assertEquals(a, top.get(0));
    }

    @Test
    public void siftUpdate_quantityIncreased_movesDown() {
        InventoryItem a = item(1, 0);
        heap.insert(a);
        heap.insert(item(2, 5));
        heap.insert(item(3, 10));
        // a is at the top with qty 0. Bumping it to qty 50 should
        // demote it past the others.
        a.setQuantity(50);
        heap.siftUpdate(a);

        List<InventoryItem> top = heap.peekTopN(3);
        assertEquals(50, top.get(2).getQuantity());
        assertEquals(a, top.get(2));
    }

    @Test
    public void remove_arbitraryNonLeaf_keepsHeapValid() {
        InventoryItem a = item(1, 5);
        InventoryItem b = item(2, 1);
        InventoryItem c = item(3, 9);
        InventoryItem d = item(4, 3);
        heap.insert(a);
        heap.insert(b);
        heap.insert(c);
        heap.insert(d);

        heap.remove(b); // remove the current top
        assertEquals(3, heap.size());

        List<InventoryItem> top = heap.peekTopN(3);
        assertEquals(3, top.get(0).getQuantity()); // d
        assertEquals(5, top.get(1).getQuantity()); // a
        assertEquals(9, top.get(2).getQuantity()); // c
    }

    @Test
    public void clear_resetsToEmpty() {
        heap.insert(item(1, 5));
        heap.insert(item(2, 1));
        heap.clear();
        assertTrue(heap.isEmpty());
        assertTrue(heap.peekTopN(10).isEmpty());
    }

    /**
     * Randomized stress test: build a heap from 500 random quantities,
     * apply 200 random updates, then verify the top-N matches a
     * naively sorted reference list.
     */
    @Test
    public void stressTest_agreesWithSortedReference() {
        Random rng = new Random(42); // fixed seed for reproducibility
        int n = 500;

        InventoryItem[] items = new InventoryItem[n];
        for (int i = 0; i < n; i++) {
            items[i] = item(i, rng.nextInt(1000));
            heap.insert(items[i]);
        }

        // Apply 200 random quantity updates.
        for (int k = 0; k < 200; k++) {
            int idx = rng.nextInt(n);
            items[idx].setQuantity(rng.nextInt(1000));
            heap.siftUpdate(items[idx]);
        }

        java.util.List<InventoryItem> reference = new java.util.ArrayList<>(java.util.Arrays.asList(items));
        reference.sort((x, y) -> Integer.compare(x.getQuantity(), y.getQuantity()));

        List<InventoryItem> top10 = heap.peekTopN(10);
        for (int i = 0; i < 10; i++) {
            assertEquals("Mismatch at top-N index " + i,
                    reference.get(i).getQuantity(),
                    top10.get(i).getQuantity());
        }
    }
}
