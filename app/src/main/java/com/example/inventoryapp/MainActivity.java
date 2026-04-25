package com.example.inventoryapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.inventoryapp.viewmodel.LoginViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Login screen.
 *
 * <p>This Activity is now intentionally thin: it knows how to find
 * its views, how to read user input, and how to forward that input
 * to {@link LoginViewModel}. It does not know what database is
 * behind authentication, does not own a thread, and does not call
 * any DAO.</p>
 *
 * <p>Compared to the original artifact, every {@code new Thread()}
 * call and every direct {@code AppDatabase.getInstance(this)} call
 * has been removed.</p>
 */
public class MainActivity extends AppCompatActivity {

    private TextInputEditText etUsername;
    private TextInputEditText etPassword;

    private LoginViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }

        etUsername = findViewById(R.id.et_username);
        etPassword = findViewById(R.id.et_password);
        MaterialButton btnLogin = findViewById(R.id.btn_login);
        MaterialButton btnCreateAccount = findViewById(R.id.btn_create_account);

        // Pull the repository out of the Application-scoped DI container
        // and hand it to the ViewModel via its Factory.
        InventoryApplication app = (InventoryApplication) getApplication();
        viewModel = new ViewModelProvider(
                this,
                new LoginViewModel.Factory(app.getUserRepository())
        ).get(LoginViewModel.class);

        // Observe one-shot status messages (errors, account-created notice).
        viewModel.getStatusMessage().observe(this, message -> {
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                viewModel.clearStatusMessage();
            }
        });

        // Observe the auth result for navigation. Anything other than
        // SUCCESS is communicated via statusMessage above.
        viewModel.getAuthResult().observe(this, result -> {
            if (result == LoginViewModel.AuthResult.SUCCESS) {
                Toast.makeText(this, "Login Successful!", Toast.LENGTH_SHORT).show();
                viewModel.resetAuthResult();
                startActivity(new Intent(this, InventoryActivity.class));
                finish();
            }
        });

        btnLogin.setOnClickListener(v -> viewModel.login(
                etUsername.getText() == null ? "" : etUsername.getText().toString(),
                etPassword.getText() == null ? "" : etPassword.getText().toString()
        ));

        btnCreateAccount.setOnClickListener(v -> viewModel.createAccount(
                etUsername.getText() == null ? "" : etUsername.getText().toString(),
                etPassword.getText() == null ? "" : etPassword.getText().toString()
        ));
    }
}
