package com.example.inventoryapp.index;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.inventoryapp.data.InventoryItem;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Unit tests for {@link ItemIndex}.
 *
 * <p>The ItemIndex's correctness contract is that all three internal
 * structures stay consistent under arbitrary mutation. These tests
 * exercise that contract directly: insert, update (rename), update
 * (quantity), remove, and rebuild.</p>
 */
public class ItemIndexTest {

    private ItemIndex index;

    private static InventoryItem item(int id, String name, int qty) {
        InventoryItem i = new InventoryItem(name, "", qty);
        i.id = id;
        return i;
    }

    @Before
    public void setUp() {
        index = new ItemIndex();
    }

    @Test
    public void emptyIndex_allReadsReturnEmptyOrNull() {
        assertEquals(0, index.size());
        assertTrue(index.search("anything").isEmpty());
        assertNull(index.findById(42));
        assertTrue(index.lowStockTop(5).isEmpty());
    }

    @Test
    public void upsert_populatesAllThreeIndices() {
        InventoryItem hammer = item(1, "Hammer", 5);
        index.upsert(hammer);

        assertEquals(1, index.size());
        assertEquals(hammer, index.findById(1));
        assertEquals(1, index.search("ham").size());
        assertEquals(hammer, index.lowStockTop(1).get(0));
    }

    @Test
    public void upsert_existingItem_replacesCleanlyAcrossAllStructures() {
        InventoryItem hammer = item(1, "Hammer", 5);
        index.upsert(hammer);

        // Same id, new name and quantity.
        InventoryItem renamed = item(1, "Helmet", 100);
        index.upsert(renamed);

        // Trie must NOT still match the old name.
        assertTrue("Old name must be evicted from trie",
                index.search("hammer").isEmpty());
        // New name must work.
        assertEquals(1, index.search("helm").size());
        // Heap must reflect the new quantity.
        assertEquals(100, index.lowStockTop(1).get(0).getQuantity());
        // ID lookup must return the latest object.
        assertEquals("Helmet", index.findById(1).getName());
    }

    @Test
    public void remove_dropsItemFromAllStructures() {
        index.upsert(item(1, "Hammer", 5));
        index.upsert(item(2, "Helmet", 3));

        index.remove(item(1, "Hammer", 5));

        assertNull(index.findById(1));
        assertTrue(index.search("hammer").isEmpty());
        assertEquals(1, index.search("hel").size());
        assertEquals(1, index.lowStockTop(5).size());
    }

    @Test
    public void rebuildFrom_replacesEntireIndex() {
        index.upsert(item(1, "Hammer", 5));
        index.upsert(item(2, "Helmet", 3));

        List<InventoryItem> snapshot = Arrays.asList(
                item(10, "Wrench", 2),
                item(11, "Drill", 1),
                item(12, "Saw", 7));
        index.rebuildFrom(snapshot);

        assertEquals(3, index.size());
        assertNull(index.findById(1)); // old gone
        assertNotNull(index.findById(10));
        assertTrue(index.search("hamm").isEmpty());
        assertEquals(1, index.search("wre").size());
        // Heap must reflect new contents (Drill at qty 1 is lowest).
        assertEquals("Drill", index.lowStockTop(1).get(0).getName());
    }

    @Test
    public void rebuildFrom_null_yieldsEmptyIndex() {
        index.upsert(item(1, "Hammer", 5));
        index.rebuildFrom(null);
        assertEquals(0, index.size());
    }

    @Test
    public void lowStockTop_returnsAscendingByQuantity() {
        index.upsert(item(1, "A", 9));
        index.upsert(item(2, "B", 1));
        index.upsert(item(3, "C", 5));
        index.upsert(item(4, "D", 0));

        List<InventoryItem> top = index.lowStockTop(3);
        assertEquals(0, top.get(0).getQuantity());
        assertEquals(1, top.get(1).getQuantity());
        assertEquals(5, top.get(2).getQuantity());
    }

    @Test
    public void searchRespectsCaseInsensitivity() {
        index.upsert(item(1, "Hammer", 5));
        assertEquals(1, index.search("HAM").size());
        assertEquals(1, index.search("ham").size());
    }

    @Test
    public void upsert_quantityChange_updatesHeap() {
        InventoryItem a = item(1, "A", 100);
        index.upsert(a);
        index.upsert(item(2, "B", 1));

        // Drop A's quantity below B's via upsert.
        a.setQuantity(0);
        index.upsert(a);

        // Now A should be at the top of the heap.
        assertEquals("A", index.lowStockTop(1).get(0).getName());
    }
}
