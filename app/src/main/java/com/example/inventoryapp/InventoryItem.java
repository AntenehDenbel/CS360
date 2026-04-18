package com.example.inventoryapp;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "inventory")
public class InventoryItem {

    @PrimaryKey(autoGenerate = true)
    public int id = 0;  // Default to 0 for new items

    public String name;
    public String description;
    public int quantity;

    // Constructor for creating new items
    public InventoryItem(String name, String description, int quantity) {
        this.name = name;
        this.description = description;
        this.quantity = quantity;
    }

    // Required getters - fixes "cannot find symbol" errors in adapter
    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public int getQuantity() {
        return quantity;
    }

    // Optional setters - needed for updating existing items later
    public void setName(String name) {
        this.name = name;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    // Optional: for debugging / logging
    @Override
    public String toString() {
        return name + " (Qty: " + quantity + ")";
    }
}