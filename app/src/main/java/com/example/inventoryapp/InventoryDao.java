package com.example.inventoryapp;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface InventoryDao {
    @Insert
    void insert(InventoryItem item);

    @Update
    void update(InventoryItem item);

    @Delete
    void delete(InventoryItem item);

    @Query("SELECT * FROM inventory")
    LiveData<List<InventoryItem>> getAllItems();

    @Query("SELECT * FROM inventory WHERE quantity <= 0")
    LiveData<List<InventoryItem>> getZeroStockItems();
}