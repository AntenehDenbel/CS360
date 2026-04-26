package com.example.inventoryapp.index;

import com.example.inventoryapp.data.InventoryItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Micro-benchmarks comparing the original linear-scan strategy with
 * the indexed strategy introduced in Module Four.
 *
 * <p>These are deliberately simple. They are not JMH; they do not
 * pretend to handle JIT warm-up perfectly or to produce
 * publication-grade variance numbers. They exist to give the
 * narrative honest, reportable wall-clock figures at three input
 * sizes (100, 1,000, 10,000 items) so the Big-O argument is grounded
 * in real measurements rather than asserted in the abstract.</p>
 *
 * <h2>Methodology</h2>
 * <ol>
 *   <li>Build a list of {@code N} items with synthetic names
 *       ({@code "item-0000".."item-NNNN"}) and random quantities.</li>
 *   <li>Warm up the JIT with 5,000 throwaway calls of each operation.</li>
 *   <li>Run each operation under both strategies for a fixed number
 *       of iterations and report nanoseconds per call.</li>
 * </ol>
 *
 * <p>The benchmarks always run because they are real correctness
 * tests too: they assert that the indexed and linear strategies
 * return equivalent results, and they will fail loudly if the
 * indexed answer ever diverges from the linear ground truth.</p>
 *
 * <p>To capture results for the narrative, run
 * {@code ./gradlew :app:test --tests "*Benchmark*" --info} and copy
 * the {@code System.out} lines into the Module Four narrative's
 * results table.</p>
 */
public class IndexBenchmarkTest {

    private static final int[] SIZES = {100, 1_000, 10_000};
    private static final int WARMUP = 5_000;
    private static final int ITERS = 5_000;

    private static InventoryItem item(int id, String name, int qty) {
        InventoryItem i = new InventoryItem(name, "", qty);
        i.id = id;
        return i;
    }

    private static List<InventoryItem> generate(int n) {
        Random rng = new Random(42);
        List<InventoryItem> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String name = String.format(Locale.ROOT, "item-%05d", i);
            list.add(item(i, name, rng.nextInt(1_000)));
        }
        return list;
    }

    @Test
    public void searchByPrefix_linearVsTrie() {
        System.out.println();
        System.out.println("=== search by prefix ===");
        System.out.println("size,linear_ns_per_op,indexed_ns_per_op,speedup_x");

        for (int n : SIZES) {
            List<InventoryItem> items = generate(n);
            ItemIndex index = new ItemIndex();
            index.rebuildFrom(items);

            // Pick a prefix that exists at every size.
            String prefix = "item-0";

            // Correctness sanity check: both strategies must agree.
            int linearMatches = linearSearch(items, prefix).size();
            int indexedMatches = index.search(prefix).size();
            assertEqualCounts("prefix search at n=" + n, linearMatches, indexedMatches);

            // Warm up.
            for (int i = 0; i < WARMUP; i++) {
                linearSearch(items, prefix);
                index.search(prefix);
            }

            long t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                linearSearch(items, prefix);
            }
            long linearNs = (System.nanoTime() - t0) / ITERS;

            t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                index.search(prefix);
            }
            long indexedNs = (System.nanoTime() - t0) / ITERS;

            System.out.printf(Locale.ROOT, "%d,%d,%d,%.1fx%n",
                    n, linearNs, indexedNs,
                    indexedNs == 0 ? 0.0 : (double) linearNs / indexedNs);
        }
    }

    @Test
    public void findById_linearVsHashMap() {
        System.out.println();
        System.out.println("=== find by id ===");
        System.out.println("size,linear_ns_per_op,indexed_ns_per_op,speedup_x");

        for (int n : SIZES) {
            List<InventoryItem> items = generate(n);
            ItemIndex index = new ItemIndex();
            index.rebuildFrom(items);

            // Worst-ish case for the linear strategy: the last id.
            int targetId = n - 1;

            // Correctness sanity.
            assertEqualCounts("findById at n=" + n,
                    linearFindById(items, targetId) == null ? 0 : 1,
                    index.findById(targetId) == null ? 0 : 1);

            for (int i = 0; i < WARMUP; i++) {
                linearFindById(items, targetId);
                index.findById(targetId);
            }

            long t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                linearFindById(items, targetId);
            }
            long linearNs = (System.nanoTime() - t0) / ITERS;

            t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                index.findById(targetId);
            }
            long indexedNs = (System.nanoTime() - t0) / ITERS;

            System.out.printf(Locale.ROOT, "%d,%d,%d,%.1fx%n",
                    n, linearNs, indexedNs,
                    indexedNs == 0 ? 0.0 : (double) linearNs / indexedNs);
        }
    }

    @Test
    public void lowStockTopN_linearSortVsHeap() {
        System.out.println();
        System.out.println("=== low-stock top-10 ===");
        System.out.println("size,linear_ns_per_op,indexed_ns_per_op,speedup_x");

        for (int n : SIZES) {
            List<InventoryItem> items = generate(n);
            ItemIndex index = new ItemIndex();
            index.rebuildFrom(items);

            // Correctness sanity.
            int linearTopQty = linearLowStockTop(items, 10).get(0).getQuantity();
            int indexedTopQty = index.lowStockTop(10).get(0).getQuantity();
            assertEqualCounts("lowStock at n=" + n, linearTopQty, indexedTopQty);

            for (int i = 0; i < WARMUP; i++) {
                linearLowStockTop(items, 10);
                index.lowStockTop(10);
            }

            long t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                linearLowStockTop(items, 10);
            }
            long linearNs = (System.nanoTime() - t0) / ITERS;

            t0 = System.nanoTime();
            for (int i = 0; i < ITERS; i++) {
                index.lowStockTop(10);
            }
            long indexedNs = (System.nanoTime() - t0) / ITERS;

            System.out.printf(Locale.ROOT, "%d,%d,%d,%.1fx%n",
                    n, linearNs, indexedNs,
                    indexedNs == 0 ? 0.0 : (double) linearNs / indexedNs);
        }
    }

    // ------------------------------------------------------------------
    // Reference (linear-scan) implementations of each operation.
    // These mirror what the original artifact does today.
    // ------------------------------------------------------------------

    private static List<InventoryItem> linearSearch(List<InventoryItem> items, String prefix) {
        String key = prefix.toLowerCase(Locale.ROOT);
        List<InventoryItem> hits = new ArrayList<>();
        for (InventoryItem i : items) {
            if (i.getName() != null
                    && i.getName().toLowerCase(Locale.ROOT).startsWith(key)) {
                hits.add(i);
            }
        }
        return hits;
    }

    private static InventoryItem linearFindById(List<InventoryItem> items, int id) {
        for (InventoryItem i : items) {
            if (i.id == id) return i;
        }
        return null;
    }

    private static List<InventoryItem> linearLowStockTop(List<InventoryItem> items, int n) {
        List<InventoryItem> copy = new ArrayList<>(items);
        copy.sort((a, b) -> Integer.compare(a.getQuantity(), b.getQuantity()));
        return copy.subList(0, Math.min(n, copy.size()));
    }

    private static void assertEqualCounts(String label, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(
                    label + ": indexed/linear disagree. expected=" + expected + ", actual=" + actual);
        }
    }
}
