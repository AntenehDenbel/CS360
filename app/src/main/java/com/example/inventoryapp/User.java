package com.example.inventoryapp;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "users")
public class User {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public String username;
    public String password; // In real app, hash this! But for class, plain is acceptable

    public User(String username, String password) {
        this.username = username;
        this.password = password;
    }
}