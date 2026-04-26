package com.example.inventoryapp.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.index.ItemIndex
import com.example.inventoryapp.repository.InventoryRepository

/**
 * ViewModel for the inventory grid.
 *
 * Owns the screen's UI state and routes user actions to the
 * [InventoryRepository]. The Activity does not touch the database
 * directly anymore — it only observes [visibleItems], [lowStock],
 * and [statusMessage], and forwards user actions like [addItem] and
 * [deleteItem] to this class.
 *
 * ## Module Four enhancement: indexed reads
 *
 * In Milestone Two this ViewModel exposed `items` directly from the
 * repository's LiveData. Every query (find one by id, filter by
 * name, list low-stock items) was a linear scan over that list.
 *
 * In Milestone Three, an [ItemIndex] sits between the repository
 * and the UI. The index is rebuilt whenever the repository emits a
 * new snapshot, and it answers three questions much faster than the
 * naive scan:
 *
 *   - search by name prefix (Trie):              O(k + m)
 *   - find by id (HashMap):                       O(1)
 *   - top-N low-stock items (MinHeap):            O(n log n) on read
 *
 * The UI observes [visibleItems], which is a [MediatorLiveData]
 * that combines the latest snapshot with the latest [searchQuery]
 * and applies the trie filter when the query is non-empty.
 *
 * Survives configuration changes (e.g. screen rotation) because the
 * Activity instantiates it via [ViewModelProvider], not via a
 * constructor call.
 */
class InventoryViewModel(
    private val repo: InventoryRepository
) : ViewModel() {

    /** The fully-indexed view of every item currently in the repository. */
    private val index = ItemIndex()

    /**
     * Source of truth from the repository. The MediatorLiveData
     * subscribes to this and rebuilds [index] every time it fires.
     */
    private val source: LiveData<List<InventoryItem>> = repo.observeAll()

    /** Current search box text. Empty string means "no filter". */
    private val _searchQuery = MutableLiveData<String>("")
    val searchQuery: LiveData<String> = _searchQuery

    /**
     * What the RecyclerView actually displays. This is the original
     * full list when [searchQuery] is empty, or the trie-filtered
     * subset when the user has typed something. Recomputes whenever
     * either input changes.
     */
    val visibleItems: LiveData<List<InventoryItem>> = MediatorLiveData<List<InventoryItem>>().apply {
        addSource(source) { items ->
            // Repository emitted a new snapshot — rebuild the index, then re-apply the filter.
            index.rebuildFrom(items)
            value = applyCurrentFilter(items)
        }
        addSource(_searchQuery) { _ ->
            value = applyCurrentFilter(source.value)
        }
    }

    /**
     * The N lowest-stock items, derived from the heap. Recomputed
     * when the repository emits, which is also when the index is
     * rebuilt.
     */
    val lowStock: LiveData<List<InventoryItem>> = MediatorLiveData<List<InventoryItem>>().apply {
        addSource(source) { _ ->
            // Top 50 is plenty for the SMS-alert pipeline; in practice
            // we only fire on items at quantity 0, but pulling more
            // gives the UI room to grow into a "near out of stock" view.
            value = index.lowStockTop(50).filter { it.quantity <= 0 }
        }
    }

    private val _statusMessage = MutableLiveData<String?>()
    val statusMessage: LiveData<String?> = _statusMessage

    private fun applyCurrentFilter(items: List<InventoryItem>?): List<InventoryItem> {
        val query = _searchQuery.value.orEmpty()
        if (query.isBlank()) return items ?: emptyList()
        return index.search(query)
    }

    /** Called by the Activity's SearchView OnQueryTextListener. */
    fun setSearchQuery(query: String?) {
        _searchQuery.value = query.orEmpty()
    }

    /**
     * Direct O(1) lookup by Room primary key. Used by deep-link or
     * notification-tap flows that know an item id but do not have
     * a reference to the item itself.
     */
    fun findById(id: Int): InventoryItem? = index.findById(id)

    /** Add a new item from the bottom-sheet form. */
    fun addItem(name: String, description: String, quantity: Int) {
        if (name.isBlank()) {
            _statusMessage.postValue("Item name is required")
            return
        }
        val safeQty = if (quantity < 0) 0 else quantity
        val item = InventoryItem(name.trim(), description, safeQty)
        repo.add(item) {
            _statusMessage.postValue("Item added")
        }
    }

    /**
     * Delete an item. Routes through the repository so the deletion
     * actually persists — the original adapter mutated only the
     * in-memory list, which was the delete bug surfaced in Milestone One.
     */
    fun deleteItem(item: InventoryItem) {
        repo.delete(item) {
            _statusMessage.postValue("Item deleted")
        }
    }

    /** Set quantity to a specific value (used by the +/- bottom sheet). */
    fun setQuantity(item: InventoryItem, newQuantity: Int) {
        val safeQty = if (newQuantity < 0) 0 else newQuantity
        item.quantity = safeQty
        repo.update(item) {
            _statusMessage.postValue("Quantity updated")
        }
    }

    /** Adjust quantity by a delta (used by the +/- bottom sheet). */
    fun adjustQuantity(item: InventoryItem, delta: Int) {
        repo.adjustQuantity(item.id, delta) {
            _statusMessage.postValue("Quantity adjusted")
        }
    }

    /** Called by the Activity once a status message has been shown. */
    fun clearStatusMessage() {
        _statusMessage.postValue(null)
    }

    /**
     * Factory that the Activity uses to construct this ViewModel with
     * its repository dependency injected. This is the manual-DI
     * equivalent of `@HiltViewModel`.
     */
    class Factory(
        private val repo: InventoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(InventoryViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return InventoryViewModel(repo) as T
        }
    }
}
