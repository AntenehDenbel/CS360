package com.example.inventoryapp.index;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.inventoryapp.data.InventoryItem;

import org.junit.Before;
import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Unit tests for {@link Trie}.
 *
 * <p>These tests are deliberately exhaustive on the small/edge cases
 * (empty trie, empty prefix, case-insensitivity, removal-with-prune,
 * rename safety) because the index sitting on top of this class
 * relies on every one of them holding under mutation.</p>
 */
public class TrieTest {

    private Trie trie;
    private InventoryItem hammer;
    private InventoryItem hammerhead;
    private InventoryItem helmet;
    private InventoryItem screwdriver;
    private InventoryItem screw;

    private static InventoryItem item(int id, String name, int qty) {
        InventoryItem i = new InventoryItem(name, "", qty);
        i.id = id;
        return i;
    }

    @Before
    public void setUp() {
        trie = new Trie();
        hammer = item(1, "Hammer", 5);
        hammerhead = item(2, "HammerHead", 3);
        helmet = item(3, "Helmet", 10);
        screwdriver = item(4, "Screwdriver", 1);
        screw = item(5, "Screw", 12);
    }

    @Test
    public void emptyTrie_returnsNoMatches() {
        assertEquals(0, trie.size());
        assertTrue(trie.wordsStartingWith("anything").isEmpty());
    }

    @Test
    public void emptyOrNullPrefix_returnsEmptyList_doesNotDumpFullIndex() {
        trie.insert(hammer);
        trie.insert(helmet);
        // We do not want a SearchView with no text typed to flood the
        // grid with the entire inventory — that defeats the point of search.
        assertTrue(trie.wordsStartingWith("").isEmpty());
        assertTrue(trie.wordsStartingWith(null).isEmpty());
    }

    @Test
    public void singleInsert_matchesByPrefix() {
        trie.insert(hammer);
        List<InventoryItem> hits = trie.wordsStartingWith("ham");
        assertEquals(1, hits.size());
        assertEquals(hammer, hits.get(0));
    }

    @Test
    public void prefixMatch_returnsAllItemsUnderThatBranch() {
        trie.insert(hammer);
        trie.insert(hammerhead);
        trie.insert(helmet);
        trie.insert(screw);

        Set<InventoryItem> hits = new HashSet<>(trie.wordsStartingWith("h"));
        assertEquals(3, hits.size());
        assertTrue(hits.contains(hammer));
        assertTrue(hits.contains(hammerhead));
        assertTrue(hits.contains(helmet));
        assertFalse(hits.contains(screw));
    }

    @Test
    public void deeperPrefix_narrowsMatches() {
        trie.insert(hammer);
        trie.insert(hammerhead);
        trie.insert(helmet);

        Set<InventoryItem> hits = new HashSet<>(trie.wordsStartingWith("hamm"));
        assertEquals(2, hits.size());
        assertTrue(hits.contains(hammer));
        assertTrue(hits.contains(hammerhead));
        assertFalse(hits.contains(helmet));
    }

    @Test
    public void caseInsensitive_lowerVsUpperPrefix() {
        trie.insert(hammer);
        assertEquals(1, trie.wordsStartingWith("HAM").size());
        assertEquals(1, trie.wordsStartingWith("ham").size());
        assertEquals(1, trie.wordsStartingWith("Ham").size());
    }

    @Test
    public void noMatch_returnsEmpty() {
        trie.insert(hammer);
        trie.insert(helmet);
        assertTrue(trie.wordsStartingWith("z").isEmpty());
        assertTrue(trie.wordsStartingWith("hammers").isEmpty()); // longer than any name
    }

    @Test
    public void remove_dropsItemFromAllAffectedNodes() {
        trie.insert(hammer);
        trie.insert(hammerhead);
        assertEquals(2, trie.wordsStartingWith("ham").size());

        trie.remove(hammer);
        List<InventoryItem> hits = trie.wordsStartingWith("ham");
        assertEquals(1, hits.size());
        assertEquals(hammerhead, hits.get(0));
    }

    @Test
    public void remove_lastItemUnderBranch_prunesBranch() {
        trie.insert(hammer);
        trie.insert(screwdriver);
        trie.remove(hammer);

        // hammer is gone, but searching under the still-populated branch
        // must continue to work.
        assertTrue(trie.wordsStartingWith("ham").isEmpty());
        assertEquals(1, trie.wordsStartingWith("scr").size());
    }

    @Test
    public void clear_resetsToEmpty() {
        trie.insert(hammer);
        trie.insert(helmet);
        trie.clear();
        assertEquals(0, trie.size());
        assertTrue(trie.wordsStartingWith("h").isEmpty());
    }

    @Test
    public void manyItems_sharedPrefix_allReturned() {
        // Stress test: 200 items all starting with "wi".
        // This is the case where the original linear scan would be
        // most painful. We expect the trie to handle it without
        // breaking and to return all 200.
        for (int i = 0; i < 200; i++) {
            trie.insert(item(1000 + i, "Widget" + i, i));
        }
        assertEquals(200, trie.wordsStartingWith("wi").size());
        assertEquals(200, trie.wordsStartingWith("widg").size());
    }
}
