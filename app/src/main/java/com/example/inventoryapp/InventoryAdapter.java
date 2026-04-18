package com.example.inventoryapp;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class InventoryAdapter extends RecyclerView.Adapter<InventoryAdapter.ViewHolder> {

    private final List<InventoryItem> items;
    private final OnItemClickListener listener;

    // Interface for handling card tap (quantity adjustment)
    public interface OnItemClickListener {
        void onItemClick(int position);
    }

    // Constructor - now takes click listener for card tap
    public InventoryAdapter(List<InventoryItem> items, OnItemClickListener listener) {
        this.items = items;
        this.listener = listener;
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
        holder.tvQuantity.setText("Quantity: " + item.getQuantity());

        // Highlight zero stock in red
        if (item.getQuantity() == 0) {
            holder.tvQuantity.setTextColor(
                    holder.itemView.getContext().getResources().getColor(android.R.color.holo_red_dark)
            );
        } else {
            holder.tvQuantity.setTextColor(
                    holder.itemView.getContext().getResources().getColor(android.R.color.black)
            );
        }

        // Card tap → open quantity adjustment
        holder.itemView.setOnClickListener(v -> listener.onItemClick(position));

        // Delete button
        holder.btnDelete.setOnClickListener(v -> {
            // We'll handle delete in InventoryActivity (passed via constructor)
            // But we still need to remove from list for immediate UI feedback
            int currentPosition = holder.getAdapterPosition();
            if (currentPosition != RecyclerView.NO_POSITION) {
                items.remove(currentPosition);
                notifyItemRemoved(currentPosition);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    // ViewHolder class
    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvName;
        TextView tvDescription;
        TextView tvQuantity;
        Button btnDelete;

        ViewHolder(View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_item_name);
            tvDescription = itemView.findViewById(R.id.tv_description);
            tvQuantity = itemView.findViewById(R.id.tv_quantity);
            btnDelete = itemView.findViewById(R.id.btn_delete);
        }
    }
}