package com.example.inventoryapp;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.inventoryapp.data.InventoryItem;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter for the inventory grid.
 *
 * <p><b>Bug fix from the original artifact:</b> the original adapter's
 * delete handler mutated its in-memory list and called
 * {@code notifyItemRemoved} but never invoked the DAO. Deleted items
 * silently reappeared on the next LiveData refresh because they were
 * never actually removed from the database.</p>
 *
 * <p>This version owns no mutation logic at all. Both card taps and
 * delete-button taps are delegated to a single
 * {@link InventoryActionListener}, which the Activity implements by
 * routing the action through the ViewModel. The list itself is
 * replaced wholesale via {@link #submitList(List)} whenever LiveData
 * emits — there is now exactly one source of truth.</p>
 */
public class InventoryAdapter extends RecyclerView.Adapter<InventoryAdapter.ViewHolder> {

    /** Delegate for user actions on a card. The Activity implements this. */
    public interface InventoryActionListener {
        void onItemClick(InventoryItem item);
        void onItemDelete(InventoryItem item);
    }

    private final List<InventoryItem> items = new ArrayList<>();
    private final InventoryActionListener listener;

    public InventoryAdapter(InventoryActionListener listener) {
        this.listener = listener;
    }

    /**
     * Replace the adapter's data with a new list. Called from the
     * Activity's LiveData observer.
     */
    public void submitList(List<InventoryItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_inventory, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        InventoryItem item = items.get(position);

        holder.tvName.setText(item.getName());
        holder.tvDescription.setText(item.getDescription());
        holder.tvQuantity.setText(
                holder.itemView.getContext().getString(R.string.quantity_label, item.getQuantity())
        );

        // Highlight zero stock in red, restore default otherwise.
        if (item.getQuantity() == 0) {
            holder.tvQuantity.setTextColor(
                    holder.itemView.getContext().getResources().getColor(android.R.color.holo_red_dark)
            );
        } else {
            holder.tvQuantity.setTextColor(
                    holder.itemView.getContext().getResources().getColor(android.R.color.black)
            );
        }

        holder.itemView.setOnClickListener(v -> listener.onItemClick(item));
        holder.btnDelete.setOnClickListener(v -> listener.onItemDelete(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvDescription;
        final TextView tvQuantity;
        final MaterialButton btnDelete;

        ViewHolder(View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_item_name);
            tvDescription = itemView.findViewById(R.id.tv_description);
            tvQuantity = itemView.findViewById(R.id.tv_quantity);
            btnDelete = itemView.findViewById(R.id.btn_delete);
        }
    }
}
