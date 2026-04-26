package com.example.inventoryapp.index;

import com.example.inventoryapp.data.InventoryItem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * In-memory prefix tree (Trie) keyed on inventory item names.
 *
 * <p>Each node stores an outgoing-edge map from {@code char} to child
 * node, plus the set of {@link InventoryItem} instances whose name
 * passes through that node. Storing the set on every node (rather
 * than only on terminal nodes) is what lets prefix queries return
 * results in {@code O(k + m)} time, where {@code k} is the length of
 * the search term and {@code m} is the number of matches: the lookup
 * walks {@code k} edges to find the prefix node and then reads its
 * already-collected match set.</p>
 *
 * <p>The trade-off is space. The naive alternative of doing a linear
 * scan over the full item list is {@code O(n)} per query but uses
 * zero auxiliary memory. The Trie spends roughly {@code O(\u03A3 |name|)}
 * additional bytes (the sum of all item-name lengths, times a small
 * constant for the per-node {@code HashMap}). For a warehouse-sized
 * inventory of a few thousand items, this is a few tens of kilobytes
 * of heap to convert every search from a full table scan into a
 * keystroke-latency lookup. That is the trade-off this enhancement
 * is making explicit.</p>
 *
 * <p>Comparison is case-insensitive. Searches normalize the input
 * with {@link String#toLowerCase(Locale)} using {@link Locale#ROOT}
 * so the index is locale-stable across devices.</p>
 *
 * <p>This class is not thread-safe by itself. {@link ItemIndex}
 * serializes all mutations on a single executor thread, which is
 * what makes the overall design safe in practice.</p>
 */
public final class Trie {

    /**
     * Node in the trie. {@code children} is allocated lazily because
     * the vast majority of nodes have only one or two outgoing edges,
     * and a {@code HashMap<Character, Node>} is much cheaper than a
     * 26- or 128-slot array per node when most slots stay empty.
     */
    private static final class Node {
        Map<Character, Node> children;
        /** Items whose name passes through this node. */
        Set<InventoryItem> items;

        Set<InventoryItem> itemsOrInit() {
            if (items == null) items = new HashSet<>();
            return items;
        }

        Map<Character, Node> childrenOrInit() {
            if (children == null) children = new HashMap<>();
            return children;
        }
    }

    private final Node root = new Node();
    private int size = 0;

    /** Number of distinct items currently indexed. */
    public int size() {
        return size;
    }

    /**
     * Insert (or re-register) an item under its current name.
     * Idempotent: inserting the same item twice has no effect on
     * search results, only on the internal {@code Set}'s contents.
     *
     * @param item the item to index; must have a non-null name
     */
    public void insert(InventoryItem item) {
        if (item == null || item.getName() == null) return;
        String key = normalize(item.getName());
        Node node = root;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            Node child = node.childrenOrInit().get(c);
            if (child == null) {
                child = new Node();
                node.children.put(c, child);
            }
            node = child;
            node.itemsOrInit().add(item);
        }
        size++;
    }

    /**
     * Remove an item from the trie. Walks the same path
     * {@link #insert(InventoryItem)} took and removes the item from
     * each node's set. Empty branches are pruned on the way back up
     * so the trie does not bloat over time.
     *
     * @param item the item to remove
     */
    public void remove(InventoryItem item) {
        if (item == null || item.getName() == null) return;
        String key = normalize(item.getName());
        removeAt(root, key, 0, item);
        size--;
    }

    /**
     * Recursive helper for {@link #remove(InventoryItem)}.
     *
     * @return {@code true} if {@code current} can be safely pruned by
     *         its parent (i.e. it has no items and no children left).
     */
    private boolean removeAt(Node current, String key, int depth, InventoryItem item) {
        if (depth == key.length()) {
            return canPrune(current);
        }
        if (current.children == null) return canPrune(current);
        char c = key.charAt(depth);
        Node child = current.children.get(c);
        if (child == null) return canPrune(current);
        if (child.items != null) child.items.remove(item);
        boolean prune = removeAt(child, key, depth + 1, item);
        if (prune) {
            current.children.remove(c);
            if (current.children.isEmpty()) current.children = null;
        }
        return canPrune(current);
    }

    private boolean canPrune(Node n) {
        boolean noChildren = (n.children == null || n.children.isEmpty());
        boolean noItems = (n.items == null || n.items.isEmpty());
        return noChildren && noItems;
    }

    /**
     * Return all items whose name starts with {@code prefix}, in no
     * particular order. Empty or null prefix returns an empty list
     * (it is not what the user typed and we do not want to dump the
     * full inventory into a {@code SearchView}).
     *
     * <p>Time complexity: {@code O(k + m)} where {@code k} is
     * {@code prefix.length()} and {@code m} is the number of
     * matching items. Compared to the original artifact's linear
     * scan over the full item list, this is the headline improvement
     * of the Module Four enhancement.</p>
     */
    public List<InventoryItem> wordsStartingWith(String prefix) {
        if (prefix == null || prefix.isEmpty()) return new ArrayList<>();
        String key = normalize(prefix);
        Node node = root;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (node.children == null) return new ArrayList<>();
            Node child = node.children.get(c);
            if (child == null) return new ArrayList<>();
            node = child;
        }
        Collection<InventoryItem> matches = node.items;
        return matches == null ? new ArrayList<>() : new ArrayList<>(matches);
    }

    /** Reset the trie to an empty state. Used when the index rebuilds from a fresh LiveData snapshot. */
    public void clear() {
        root.children = null;
        root.items = null;
        size = 0;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).trim();
    }
}
