package com.example.inventoryapp.repository;

import com.example.inventoryapp.data.User;
import com.example.inventoryapp.data.UserDao;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Room-backed implementation of {@link UserRepository}.
 */
public class RoomUserRepository implements UserRepository {

    private final UserDao dao;
    private final ExecutorService executor;

    public RoomUserRepository(UserDao dao) {
        this.dao = dao;
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public void authenticate(String username, String password, Callback<User> callback) {
        executor.execute(() -> {
            User user = dao.authenticate(username, password);
            callback.onResult(user);
        });
    }

    @Override
    public void createAccount(String username, String password, Callback<Boolean> callback) {
        executor.execute(() -> {
            User existing = dao.getUserByUsernameSync(username);
            if (existing != null) {
                callback.onResult(false);
                return;
            }
            dao.insert(new User(username, password));
            callback.onResult(true);
        });
    }
}
