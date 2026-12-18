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

    public interface Listener {
        void onItemClick(StreamItem item);

        void onFavoriteToggle(StreamItem item);
    }

    private List<StreamItem> items = new ArrayList<>();
    private final Listener listener;
    private Favorites favorites; // null ise yıldız gizlenir

    public MediaAdapter(Favorites favorites, Listener listener) {
        this.favorites = favorites;
        this.listener = listener;
    }

    public void setFavorites(Favorites favorites) {
        this.favorites = favorites;
        notifyDataSetChanged();
    }

    /** Liste referansı olduğu gibi tutulur (kopyalanmaz); çağıran sonradan değiştirmemelidir. */
    public void setItems(List<StreamItem> newItems) {
        items = newItems == null ? new ArrayList<StreamItem>() : newItems;
        notifyDataSetChanged();
    }

    public List<StreamItem> getItems() {
        return items;
    }

    @NonNull
    @Override
    public MediaViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_media, parent, false);
        return new MediaViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull final MediaViewHolder holder, int position) {
        final StreamItem item = items.get(position);
        holder.tvTitle.setText(item.name);

        if (item.kind == StreamItem.Kind.LIVE) {
            holder.accentBar.setBackgroundColor(0xFF10B981);
            holder.tvBadge.setText("CANLI");
            holder.tvBadge.setTextColor(0xFF10B981);
        } else if (item.kind == StreamItem.Kind.VOD) {
            holder.accentBar.setBackgroundColor(0xFF0EA5E9);
            holder.tvBadge.setText("FİLM");
            holder.tvBadge.setTextColor(0xFF38BDF8);
        } else {
            holder.accentBar.setBackgroundColor(0xFFF59E0B);
            holder.tvBadge.setText(item.hasDirectUrl() ? "BÖLÜM" : "DİZİ");
            holder.tvBadge.setTextColor(0xFFFBBF24);
        }

        // Geri dönüştürülen görünümde eski logo yüklemesini iptal et (yanlış logo gösterimini önler)
        Glide.with(holder.ivLogo.getContext()).clear(holder.ivLogo);
        String icon = item.icon.trim();
        if (!icon.isEmpty()) {
            if (item.kind == StreamItem.Kind.LIVE) {
                Glide.with(holder.ivLogo.getContext())
                        .load(icon)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.bg_logo_placeholder)
                        .error(R.mipmap.ic_launcher_round)
                        .override(160, 160)
                        .fitCenter()
                        .into(holder.ivLogo);
            } else {
                Glide.with(holder.ivLogo.getContext())
                        .load(icon)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.bg_logo_placeholder)
                        .error(R.mipmap.ic_launcher_round)
                        .override(160, 160)
                        .centerCrop()
                        .into(holder.ivLogo);
            }
        } else {
            holder.ivLogo.setImageResource(R.mipmap.ic_launcher_round);
        }

        StringBuilder meta = new StringBuilder();
        if (!item.categoryName.isEmpty()) {
            meta.append(item.categoryName);
        }
        if (!item.ext.isEmpty()) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(item.ext.toUpperCase());
        }
        if (!item.rating.isEmpty() && !"0".equals(item.rating) && !"0.0".equals(item.rating)) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append("★ ").append(item.rating);
        }
        if (meta.length() == 0) {
            meta.append("ID: ").append(item.id);
        }
        holder.tvMeta.setText(meta.toString());

        if (favorites == null) {
            holder.tvFav.setVisibility(View.GONE);
        } else {
            holder.tvFav.setVisibility(View.VISIBLE);
            boolean fav = favorites.contains(item);
            holder.tvFav.setText(fav ? "★" : "☆");
            holder.tvFav.setTextColor(fav ? 0xFFFACC15 : 0xFF64748B);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(item);
        });

        holder.tvFav.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;
            StreamItem target = items.get(pos);
            if (listener != null) listener.onFavoriteToggle(target);
            // Dinleyici listeyi değiştirmiş olabilir (favori sekmesi); sınırı yeniden kontrol et
            if (pos < items.size() && items.get(pos) == target) {
                notifyItemChanged(pos);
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
        final TextView tvFav;

        MediaViewHolder(@NonNull View itemView) {
            super(itemView);
            accentBar = itemView.findViewById(R.id.accentBar);
            ivLogo = itemView.findViewById(R.id.ivLogo);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvMeta = itemView.findViewById(R.id.tvMeta);
            tvBadge = itemView.findViewById(R.id.tvBadge);
            tvFav = itemView.findViewById(R.id.tvFav);
        }
    }
}
