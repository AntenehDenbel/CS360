package com.example.inventoryapp;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

public class InventoryActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private InventoryAdapter adapter;
    private List<InventoryItem> itemList = new ArrayList<>();
    private FloatingActionButton fabAdd;

    private AppDatabase db;
    private LiveData<List<InventoryItem>> allItemsLive;

    private static final int SMS_PERMISSION_CODE = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_inventory);

        recyclerView = findViewById(R.id.recycler_grid);
        fabAdd = findViewById(R.id.fab_add);

        // Setup RecyclerView
        recyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        adapter = new InventoryAdapter(itemList, this::showAdjustQuantityDialog); // Tap card to adjust
        recyclerView.setAdapter(adapter);

        db = AppDatabase.getInstance(this);

        // Load all items - auto update UI
        allItemsLive = db.inventoryDao().getAllItems();
        allItemsLive.observe(this, items -> {
            itemList.clear();
            if (items != null) itemList.addAll(items);
            adapter.notifyDataSetChanged();
        });

        // FIXED: Trigger SMS when ANY item reaches 0 (including on add/update)
        db.inventoryDao().getZeroStockItems().observe(this, zeroStockItems -> {
            if (zeroStockItems == null || zeroStockItems.isEmpty()) return;

            boolean hasPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                    == PackageManager.PERMISSION_GRANTED;

            if (hasPermission) {
                SmsManager sms = SmsManager.getDefault();
                for (InventoryItem item : zeroStockItems) {
                    String message = "LOW STOCK ALERT: \"" + item.getName() + "\" is out of stock!";
                    // For emulator/demo: show toast instead of real SMS
                    Toast.makeText(this, "SMS Alert: " + message, Toast.LENGTH_LONG).show();
                    // Uncomment below for real SMS on physical device
                    // sms.sendTextMessage("YOUR_PHONE_NUMBER", null, message, null, null);
                }
            }
            // If no permission, do nothing (graceful degradation)
        });

        fabAdd.setOnClickListener(v -> showAddItemDialog());
    }

    // Add new item
    private void showAddItemDialog() {
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_add, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(view);

        TextInputEditText etName = view.findViewById(R.id.et_item_name);
        TextInputEditText etQuantity = view.findViewById(R.id.et_quantity);
        MaterialButton btnSave = view.findViewById(R.id.btn_save_item);

        btnSave.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String qtyStr = etQuantity.getText().toString().trim();

            if (name.isEmpty()) {
                etName.setError("Required");
                return;
            }

            int quantity = qtyStr.isEmpty() ? 0 : Integer.parseInt(qtyStr);

            InventoryItem item = new InventoryItem(name, "Added from app", quantity);

            new Thread(() -> {
                db.inventoryDao().insert(item);
                runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(this, "Item added!", Toast.LENGTH_SHORT).show();
                });
            }).start();
        });

        dialog.show();
    }

    // NEW: Adjust quantity when card is tapped
    private void showAdjustQuantityDialog(int position) {
        InventoryItem item = itemList.get(position);

        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_adjust, null); // We'll create this layout
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(view);

        TextInputEditText etCurrentQty = view.findViewById(R.id.et_current_quantity);
        MaterialButton btnPlus = view.findViewById(R.id.btn_plus);
        MaterialButton btnMinus = view.findViewById(R.id.btn_minus);
        MaterialButton btnSave = view.findViewById(R.id.btn_save_adjust);

        etCurrentQty.setText(String.valueOf(item.getQuantity()));

        btnPlus.setOnClickListener(v -> {
            int qty = Integer.parseInt(etCurrentQty.getText().toString());
            etCurrentQty.setText(String.valueOf(qty + 1));
        });

        btnMinus.setOnClickListener(v -> {
            int qty = Integer.parseInt(etCurrentQty.getText().toString());
            if (qty > 0) etCurrentQty.setText(String.valueOf(qty - 1));
        });

        btnSave.setOnClickListener(v -> {
            int newQty = Integer.parseInt(etCurrentQty.getText().toString());
            item.setQuantity(newQty);

            new Thread(() -> {
                db.inventoryDao().update(item);
                runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(this, "Quantity updated", Toast.LENGTH_SHORT).show();
                });
            }).start();
        });

        dialog.show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_inventory, menu);
        return true;
    }

    // Handle menu icon click
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_sms_toggle) {
            toggleSmsPermission();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // FULL TOGGLE LOGIC - this is the key part
    private void toggleSmsPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED) {
            // Already granted → ask to disable
            new AlertDialog.Builder(this)
                    .setTitle("Disable SMS Alerts")
                    .setMessage("SMS low-stock alerts are currently ENABLED.\n\nDo you want to turn them off?")
                    .setPositiveButton("Yes, Disable", (dialog, which) -> {
                        // Open app settings
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        Uri uri = Uri.fromParts("package", getPackageName(), null);
                        intent.setData(uri);
                        startActivity(intent);
                        Toast.makeText(this, "In Settings → Permissions → disable 'SMS'", Toast.LENGTH_LONG).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            // Not granted → request permission
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.SEND_SMS},
                    SMS_PERMISSION_CODE);
        }
    }

    // Handle permission result
    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == SMS_PERMISSION_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "SMS Alerts now ENABLED", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "SMS Alerts remain DISABLED", Toast.LENGTH_SHORT).show();
            }
        }
    }
}