package com.example.inventoryapp.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.inventoryapp.data.InventoryItem
import com.example.inventoryapp.repository.InventoryRepository

/**
 * ViewModel for the inventory grid.
 *
 * Owns the screen's UI state and routes user actions to the
 * [InventoryRepository]. The Activity does not touch the database
 * directly anymore — it only observes [items], [lowStock], and
 * [statusMessage], and forwards user actions like [addItem] and
 * [deleteItem] to this class.
 *
 * Survives configuration changes (e.g. screen rotation) because the
 * Activity instantiates it via [ViewModelProvider], not via a
 * constructor call. That is the second-largest win of the MVVM
 * refactor after the testability one: the original artifact lost
 * any in-flight state on rotation.
 */
class InventoryViewModel(
    private val repo: InventoryRepository
) : ViewModel() {

    /** All items, observed by the RecyclerView. */
    val items: LiveData<List<InventoryItem>> = repo.observeAll()

    /** Items at zero stock, observed by the SMS-alert pipeline. */
    val lowStock: LiveData<List<InventoryItem>> = repo.observeLowStock()

    private val _statusMessage = MutableLiveData<String?>()
    val statusMessage: LiveData<String?> = _statusMessage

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
