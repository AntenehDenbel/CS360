package com.example.inventoryapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

public class MainActivity extends AppCompatActivity {

    // UI components
    private TextInputEditText etUsername;
    private TextInputEditText etPassword;
    private MaterialButton btnLogin;
    private MaterialButton btnCreateAccount;

    // Database instance
    private AppDatabase db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Optional: Hide action bar title to keep login screen clean
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }

        // Initialize views using explicit IDs from activity_main.xml
        etUsername = findViewById(R.id.et_username);
        etPassword = findViewById(R.id.et_password);
        btnLogin = findViewById(R.id.btn_login);
        btnCreateAccount = findViewById(R.id.btn_create_account);

        // Get database instance
        db = AppDatabase.getInstance(this);

        // Login button - authenticate existing user
        btnLogin.setOnClickListener(v -> {
            String username = etUsername.getText().toString().trim();
            String password = etPassword.getText().toString().trim();

            if (username.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please enter both username and password", Toast.LENGTH_SHORT).show();
                return;
            }

            // Run database query on background thread
            new Thread(() -> {
                User user = db.userDao().authenticate(username, password);
                runOnUiThread(() -> {
                    if (user != null) {
                        Toast.makeText(MainActivity.this, "Login Successful!", Toast.LENGTH_SHORT).show();
                        // Navigate to inventory screen
                        startActivity(new Intent(MainActivity.this, InventoryActivity.class));
                        finish(); // Prevent going back to login
                    } else {
                        Toast.makeText(MainActivity.this, "Invalid username or password", Toast.LENGTH_SHORT).show();
                    }
                });
            }).start();
        });

        // Create Account button - register new user
        btnCreateAccount.setOnClickListener(v -> {
            String username = etUsername.getText().toString().trim();
            String password = etPassword.getText().toString().trim();

            if (username.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please enter both username and password", Toast.LENGTH_SHORT).show();
                return;
            }

            if (password.length() < 4) {
                Toast.makeText(this, "Password must be at least 4 characters", Toast.LENGTH_SHORT).show();
                return;
            }

            // Check for existing username and insert new user on background thread
            new Thread(() -> {
                User existingUser = db.userDao().getUserByUsernameSync(username);
                if (existingUser != null) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this,
                            "Username already exists. Choose another.", Toast.LENGTH_SHORT).show());
                } else {
                    User newUser = new User(username, password);
                    db.userDao().insert(newUser);
                    runOnUiThread(() -> Toast.makeText(MainActivity.this,
                            "Account created successfully! You can now log in.", Toast.LENGTH_LONG).show());
                }
            }).start();
        });
    }
}