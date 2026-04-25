package com.example.inventoryapp;

import android.app.Application;

import com.example.inventoryapp.data.AppDatabase;
import com.example.inventoryapp.repository.InventoryRepository;
import com.example.inventoryapp.repository.RoomInventoryRepository;
import com.example.inventoryapp.repository.RoomUserRepository;
import com.example.inventoryapp.repository.UserRepository;

/**
 * Application-scoped service container.
 *
 * <p>This class fills the role a dependency-injection framework
 * (e.g. Hilt or Dagger) would normally fill in a larger codebase.
 * It is constructed once by the Android runtime, owns the
 * {@link AppDatabase} singleton, and exposes the
 * {@link InventoryRepository} and {@link UserRepository} instances
 * that the rest of the app needs.</p>
 *
 * <p>The benefit, compared to the original artifact's pattern of
 * {@code AppDatabase.getInstance(this)} inside each Activity, is
 * that the Activities no longer know <i>how</i> their dependencies
 * are constructed — they only know <i>that</i> they have them. That
 * is what makes the Module Five swap to a Firestore-backed
 * repository a one-line change in this file.</p>
 *
 * <p>Registered in {@code AndroidManifest.xml} via
 * {@code android:name=".InventoryApplication"}.</p>
 */
public class InventoryApplication extends Application {

    private InventoryRepository inventoryRepository;
    private UserRepository userRepository;

    @Override
    public void onCreate() {
        super.onCreate();
        AppDatabase db = AppDatabase.getInstance(this);
        inventoryRepository = new RoomInventoryRepository(db.inventoryDao());
        userRepository = new RoomUserRepository(db.userDao());
    }

    public InventoryRepository getInventoryRepository() {
        return inventoryRepository;
    }

    public UserRepository getUserRepository() {
        return userRepository;
    }
}
