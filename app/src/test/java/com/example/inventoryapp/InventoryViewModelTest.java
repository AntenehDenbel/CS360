package com.example.inventoryapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;

import com.example.inventoryapp.data.InventoryItem;
import com.example.inventoryapp.viewmodel.InventoryViewModel;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;

/**
 * Unit tests for {@link InventoryViewModel}.
 *
 * <p>These tests run on the JVM, not on an emulator, because all the
 * Android-specific machinery (Activity, RecyclerView, Room) has been
 * isolated behind interfaces. This is the second-largest payoff of
 * the MVVM refactor (after the bug fixes): business logic is now
 * testable in milliseconds instead of minutes.</p>
 *
 * <p>{@link InstantTaskExecutorRule} runs LiveData updates
 * synchronously on the calling thread so the test can assert on
 * {@code getValue()} immediately after a call.</p>
 */
public class InventoryViewModelTest {

    @Rule
    public InstantTaskExecutorRule instantTaskExecutorRule = new InstantTaskExecutorRule();

    private FakeInventoryRepository fakeRepo;
    private InventoryViewModel viewModel;

    @Before
    public void setUp() {
        fakeRepo = new FakeInventoryRepository();
        viewModel = new InventoryViewModel(fakeRepo);
    }

    @Test
    public void addItem_withValidName_persistsItem() {
        viewModel.addItem("Hammer", "Tool", 3);

        assertEquals(1, fakeRepo.addCount);
        List<InventoryItem> items = fakeRepo.snapshot();
        assertEquals(1, items.size());
        assertEquals("Hammer", items.get(0).getName());
        assertEquals(3, items.get(0).getQuantity());
    }

    @Test
    public void addItem_withBlankName_doesNotPersist() {
        viewModel.addItem("   ", "Tool", 3);

        assertEquals(0, fakeRepo.addCount);
        assertEquals(0, fakeRepo.snapshot().size());
        assertNotNull(viewModel.getStatusMessage().getValue());
    }

    @Test
    public void addItem_withNegativeQuantity_clampsToZero() {
        viewModel.addItem("Wrench", "Tool", -5);

        assertEquals(1, fakeRepo.addCount);
        assertEquals(0, fakeRepo.snapshot().get(0).getQuantity());
    }

    /**
     * The original artifact's bug: clicking delete removed an item
     * from the adapter list but never invoked the DAO. The fix is
     * that delete now goes through the ViewModel, which goes through
     * the repository, which actually persists the deletion.
     */
    @Test
    public void deleteItem_actuallyPersists_fixForOriginalBug() {
        viewModel.addItem("Screwdriver", "Tool", 1);
        InventoryItem inserted = fakeRepo.snapshot().get(0);

        viewModel.deleteItem(inserted);

        assertEquals(1, fakeRepo.deleteCount);
        assertTrue("Item should be removed from the data store",
                fakeRepo.snapshot().isEmpty());
    }

    @Test
    public void setQuantity_updatesItem() {
        viewModel.addItem("Pliers", "Tool", 5);
        InventoryItem inserted = fakeRepo.snapshot().get(0);

        viewModel.setQuantity(inserted, 12);

        assertEquals(12, fakeRepo.snapshot().get(0).getQuantity());
    }

    @Test
    public void setQuantity_negativeValue_clampsToZero() {
        viewModel.addItem("Saw", "Tool", 5);
        InventoryItem inserted = fakeRepo.snapshot().get(0);

        viewModel.setQuantity(inserted, -10);

        assertEquals(0, fakeRepo.snapshot().get(0).getQuantity());
    }

    @Test
    public void adjustQuantity_byNegativeDelta_clampsAtZero() {
        viewModel.addItem("Drill", "Tool", 2);
        InventoryItem inserted = fakeRepo.snapshot().get(0);

        viewModel.adjustQuantity(inserted, -10);

        assertEquals(0, fakeRepo.snapshot().get(0).getQuantity());
    }

    @Test
    public void lowStock_reflectsItemsAtZero() {
        viewModel.addItem("InStock", "x", 5);
        viewModel.addItem("OutOfStock", "x", 0);

        List<InventoryItem> low = viewModel.getLowStock().getValue();
        assertNotNull(low);
        assertEquals(1, low.size());
        assertEquals("OutOfStock", low.get(0).getName());
    }
}
