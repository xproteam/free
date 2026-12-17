package com.iptv.oynatici;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;

public class MediaAdapter extends RecyclerView.Adapter<MediaAdapter.MediaViewHolder> {

    public interface OnItemClickListener {
        void onItemClick(MediaItem item);
    }

    private final List<MediaItem> items = new ArrayList<>();
    private final OnItemClickListener listener;

    public MediaAdapter(OnItemClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<MediaItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public MediaViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_media, parent, false);
        return new MediaViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull MediaViewHolder holder, int position) {
        MediaItem item = items.get(position);
        holder.tvTitle.setText(item.name);

        if (item.kind == MediaItem.Kind.LIVE) {
            holder.accentBar.setBackgroundColor(0xFF10B981);
            holder.tvBadge.setText("CANLI");
            holder.tvBadge.setTextColor(0xFF10B981);
        } else if (item.kind == MediaItem.Kind.VOD) {
            holder.accentBar.setBackgroundColor(0xFF0EA5E9);
            holder.tvBadge.setText("4K / VOD");
            holder.tvBadge.setTextColor(0xFF38BDF8);
        } else {
            holder.accentBar.setBackgroundColor(0xFFF59E0B);
            holder.tvBadge.setText("DİZİ");
            holder.tvBadge.setTextColor(0xFFFBBF24);
        }

        // Kanal logosu / Film & Dizi afişini Glide ile yükle
        if (item.streamIcon != null && !item.streamIcon.trim().isEmpty()) {
            Glide.with(holder.ivLogo.getContext())
                    .load(item.streamIcon.trim())
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(R.drawable.bg_logo_placeholder)
                    .error(R.mipmap.ic_launcher_round)
                    .centerCrop()
                    .into(holder.ivLogo);
        } else {
            holder.ivLogo.setImageResource(R.mipmap.ic_launcher_round);
        }

        StringBuilder meta = new StringBuilder();
        if (item.groupTitle != null && !item.groupTitle.isEmpty()) {
            meta.append(item.groupTitle);
        }
        if (item.ext != null && !item.ext.isEmpty()) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(item.ext.toUpperCase());
        }
        if (item.rating != null && !item.rating.isEmpty() && !"0".equals(item.rating)) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append("★ ").append(item.rating);
        }
        if (meta.length() == 0) {
            meta.append("ID: ").append(item.id);
        }

        holder.tvMeta.setText(meta.toString());
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onItemClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class MediaViewHolder extends RecyclerView.ViewHolder {
        final View accentBar;
        final ImageView ivLogo;
        final TextView tvTitle;
        final TextView tvMeta;
        final TextView tvBadge;

        MediaViewHolder(@NonNull View itemView) {
            super(itemView);
            accentBar = itemView.findViewById(R.id.accentBar);
            ivLogo = itemView.findViewById(R.id.ivLogo);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvMeta = itemView.findViewById(R.id.tvMeta);
            tvBadge = itemView.findViewById(R.id.tvBadge);
        }
    }
}
