package com.example.vehiclesafetyrecalltracker.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.vehiclesafetyrecalltracker.R;
import com.example.vehiclesafetyrecalltracker.model.RecallItem;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView Adapter for displaying recall list items in a structured layout.
 *
 * Requirement 2:
 * Renders each recall's campaign number, vehicle info, component, short summary,
 * and toggles the "SAVED" badge based on local database status.
 */
public class RecallAdapter extends RecyclerView.Adapter<RecallAdapter.RecallViewHolder> {

    /** Click listener interface for handling recall selection events. */
    public interface OnRecallClickListener {
        void onRecallClick(RecallItem item);
    }

    private final List<RecallItem> items = new ArrayList<>();
    private final OnRecallClickListener listener;

    /** Constructor accepting an item click listener. */
    public RecallAdapter(OnRecallClickListener listener) {
        this.listener = listener;
    }

    /** Updates adapter dataset and notifies RecyclerView of changes. */
    public void setItems(List<RecallItem> newItems) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RecallViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recall, parent, false);
        return new RecallViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecallViewHolder holder, int position) {
        RecallItem item = items.get(position);
        holder.bind(item, listener);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** ViewHolder inner class holding references to item row views. */
    static class RecallViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvCampaignNumber;
        private final TextView tvVehicleInfo;
        private final TextView tvComponent;
        private final TextView tvSummary;
        private final TextView tvSavedBadge;

        public RecallViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCampaignNumber = itemView.findViewById(R.id.tvCampaignNumber);
            tvVehicleInfo = itemView.findViewById(R.id.tvVehicleInfo);
            tvComponent = itemView.findViewById(R.id.tvComponent);
            tvSummary = itemView.findViewById(R.id.tvSummary);
            tvSavedBadge = itemView.findViewById(R.id.tvSavedBadge);
        }

        /** Binds recall data to the item row views. */
        public void bind(RecallItem item, OnRecallClickListener listener) {
            tvCampaignNumber.setText(item.getCampaignNumber() != null && !item.getCampaignNumber().isEmpty()
                    ? "Campaign #" + item.getCampaignNumber()
                    : "Campaign N/A");

            String vehicleStr = item.getModelYear() + " " + item.getMake() + " " + item.getModel();
            tvVehicleInfo.setText(vehicleStr.trim());

            tvComponent.setText("Component: " + (item.getComponent() != null ? item.getComponent() : "N/A"));
            tvSummary.setText(item.getSummary() != null ? item.getSummary() : "No summary available.");

            // Display "SAVED" badge if item exists in Room DB
            if (item.isSaved()) {
                tvSavedBadge.setVisibility(View.VISIBLE);
            } else {
                tvSavedBadge.setVisibility(View.GONE);
            }

            // Set item click listener to trigger detail view modal
            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onRecallClick(item);
                }
            });
        }
    }
}
