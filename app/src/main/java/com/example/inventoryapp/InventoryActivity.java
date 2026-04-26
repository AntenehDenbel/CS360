package com.example.inventoryapp;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.inventoryapp.data.InventoryItem;
import com.example.inventoryapp.viewmodel.InventoryViewModel;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Inventory grid screen.
 *
 * <p>In the original artifact this Activity was ~200 lines and owned
 * the database handle, raw {@code Thread} creation, the SMS-permission
 * lifecycle, dialog inflation, and UI binding all at once.</p>
 *
 * <p>In Milestone Two it became thin: it inflates views and dialogs,
 * routes user input to {@link InventoryViewModel}, and handles
 * Android-only concerns (permissions, system-settings Intents).</p>
 *
 * <p><b>Module Four addition:</b> the toolbar now hosts a
 * {@link SearchView}. Every keystroke is forwarded into the
 * ViewModel, which in turn delegates to the {@code ItemIndex}'s
 * Trie. The grid observes {@code visibleItems} (rather than the raw
 * full list), so filtering is automatic and the Activity does not
 * have to know how the filter is implemented.</p>
 */
public class InventoryActivity extends AppCompatActivity
        implements InventoryAdapter.InventoryActionListener {

    private static final int SMS_PERMISSION_CODE = 100;

    private InventoryAdapter adapter;
    private InventoryViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_inventory);

        RecyclerView recyclerView = findViewById(R.id.recycler_grid);
        FloatingActionButton fabAdd = findViewById(R.id.fab_add);

        adapter = new InventoryAdapter(this);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        recyclerView.setAdapter(adapter);

        // Get repository from Application-scoped container, hand to ViewModel.
        InventoryApplication app = (InventoryApplication) getApplication();
        viewModel = new ViewModelProvider(
                this,
                new InventoryViewModel.Factory(app.getInventoryRepository())
        ).get(InventoryViewModel.class);

        // The grid observes the *filtered* list so the Trie-backed search
        // works automatically. When the search box is empty, this is just
        // the full list.
        viewModel.getVisibleItems().observe(this, items -> adapter.submitList(items));

        // Low-stock SMS pipeline. Permission and OS-level concerns stay here;
        // the ViewModel only tells us *which* items are at zero stock.
        viewModel.getLowStock().observe(this, zeroStockItems -> {
            if (zeroStockItems == null || zeroStockItems.isEmpty()) return;
            boolean hasPermission = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
            if (hasPermission) {
                for (InventoryItem item : zeroStockItems) {
                    String msg = "LOW STOCK ALERT: \"" + item.getName() + "\" is out of stock!";
                    // Demo path: surface as a toast. Real SMS path is left
                    // commented for physical-device testing.
                    Toast.makeText(this, "SMS Alert: " + msg, Toast.LENGTH_LONG).show();
                }
            }
        });

        // One-shot status messages from the ViewModel (added/updated/deleted).
        viewModel.getStatusMessage().observe(this, message -> {
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                viewModel.clearStatusMessage();
            }
        });

        fabAdd.setOnClickListener(v -> showAddItemDialog());
    }

    // --- Toolbar / SearchView wiring ----------------------------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_inventory, menu);

        // Module Four: hook up the SearchView.
        MenuItem searchItem = menu.findItem(R.id.action_search);
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                searchView.setQueryHint(getString(R.string.search_hint));
                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        viewModel.setSearchQuery(query);
                        return true;
                    }
                    @Override
                    public boolean onQueryTextChange(String newText) {
                        // Type-ahead: every keystroke updates the filter.
                        // The Trie inside ItemIndex makes this O(k + m)
                        // instead of O(n) per keystroke.
                        viewModel.setSearchQuery(newText);
                        return true;
                    }
                });
                // When the user collapses the SearchView, clear the filter.
                searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
                    @Override public boolean onMenuItemActionExpand(@NonNull MenuItem item) { return true; }
                    @Override public boolean onMenuItemActionCollapse(@NonNull MenuItem item) {
                        viewModel.setSearchQuery("");
                        return true;
                    }
                });
            }
        }
        return true;
    }

    // --- InventoryAdapter.InventoryActionListener ----------------------

    @Override
    public void onItemClick(InventoryItem item) {
        showAdjustQuantityDialog(item);
    }

    @Override
    public void onItemDelete(InventoryItem item) {
        viewModel.deleteItem(item);
    }

    // --- Dialogs --------------------------------------------------------

    private void showAddItemDialog() {
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_add, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(view);

        TextInputEditText etName = view.findViewById(R.id.et_item_name);
        TextInputEditText etQuantity = view.findViewById(R.id.et_quantity);
        MaterialButton btnSave = view.findViewById(R.id.btn_save_item);

        btnSave.setOnClickListener(v -> {
            String name = etName.getText() == null ? "" : etName.getText().toString().trim();
            String qtyStr = etQuantity.getText() == null ? "" : etQuantity.getText().toString().trim();

            int quantity = 0;
            if (!qtyStr.isEmpty()) {
                try {
                    quantity = Integer.parseInt(qtyStr);
                } catch (NumberFormatException e) {
                    etQuantity.setError("Enter a valid number");
                    return;
                }
            }

            viewModel.addItem(name, "Added from app", quantity);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void showAdjustQuantityDialog(InventoryItem item) {
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_adjust, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(view);

        TextInputEditText etCurrentQty = view.findViewById(R.id.et_current_quantity);
        MaterialButton btnPlus = view.findViewById(R.id.btn_plus);
        MaterialButton btnMinus = view.findViewById(R.id.btn_minus);
        MaterialButton btnSave = view.findViewById(R.id.btn_save_adjust);

        etCurrentQty.setText(String.valueOf(item.getQuantity()));

        btnPlus.setOnClickListener(v -> {
            int qty = parseQty(etCurrentQty);
            etCurrentQty.setText(String.valueOf(qty + 1));
        });

        btnMinus.setOnClickListener(v -> {
            int qty = parseQty(etCurrentQty);
            if (qty > 0) etCurrentQty.setText(String.valueOf(qty - 1));
        });

        btnSave.setOnClickListener(v -> {
            int newQty = parseQty(etCurrentQty);
            viewModel.setQuantity(item, newQty);
            dialog.dismiss();
        });

        dialog.show();
    }

    private int parseQty(TextInputEditText et) {
        try {
            return Integer.parseInt(et.getText() == null ? "0" : et.getText().toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // --- SMS permission --------------------------------------------------

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_sms_toggle) {
            toggleSmsPermission();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void toggleSmsPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this)
                    .setTitle("Disable SMS Alerts")
                    .setMessage("SMS low-stock alerts are currently ENABLED.\n\nDo you want to turn them off?")
                    .setPositiveButton("Yes, Disable", (dialog, which) -> {
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        Uri uri = Uri.fromParts("package", getPackageName(), null);
                        intent.setData(uri);
                        startActivity(intent);
                        Toast.makeText(this,
                                "In Settings -> Permissions -> disable 'SMS'",
                                Toast.LENGTH_LONG).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.SEND_SMS},
                    SMS_PERMISSION_CODE);
        }
    }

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
