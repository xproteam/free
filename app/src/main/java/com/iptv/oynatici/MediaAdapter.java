package com.iptv.oynatici;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;

/** Hem satır (canlı TV, bölümler) hem afiş ızgarası (film, dizi) görünümü için ortak adaptör. */
public class MediaAdapter extends RecyclerView.Adapter<MediaAdapter.MediaViewHolder> {

    public interface Listener {
        void onItemClick(StreamItem item);

        void onFavoriteToggle(StreamItem item);
    }

    public static final int STYLE_ROW = 0;      // satır: bölümler, favoriler, arama
    public static final int STYLE_POSTER = 1;   // afiş ızgarası: film, dizi
    public static final int STYLE_CHANNEL = 2;  // logolu kanal kartı ızgarası

    /** Satır görünümünde alt bilgiye eklenecek kısa metin (örn. «✓ İzlendi»); null/boş = ekleme. */
    public interface MetaProvider {
        String extraMeta(StreamItem item);
    }

    private MetaProvider metaProvider;

    /** Ayarlanırsa basılı tutma favoriyi doğrudan değiştirmek yerine menü açar. */
    public interface LongPressListener {
        void onItemLongPress(StreamItem item);
    }

    private LongPressListener longPressListener;
    private boolean showNumbers;

    /** Canlı kanalların başında kumandayla yazılan sıra numarası görünür. */
    void setShowNumbers(boolean show) {
        this.showNumbers = show;
    }

    void setLongPressListener(LongPressListener l) {
        this.longPressListener = l;
    }

    public void setMetaProvider(MetaProvider p) {
        this.metaProvider = p;
    }

    private List<StreamItem> items = new ArrayList<>();
    private final Listener listener;
    private final int style;
    private Favorites favorites; // null ise kalp gizlenir
    private boolean tvMode = false;

    public MediaAdapter(Favorites favorites, Listener listener) {
        this(favorites, listener, STYLE_ROW);
    }

    public MediaAdapter(Favorites favorites, Listener listener, int style) {
        this.favorites = favorites;
        this.listener = listener;
        this.style = style;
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
        tvMode = Ui.isTv(parent.getContext());
        int layout = style == STYLE_POSTER ? (tvMode ? R.layout.item_poster_tv : R.layout.item_poster)
                : style == STYLE_CHANNEL ? (tvMode ? R.layout.item_channel_tv : R.layout.item_channel)
                : (tvMode ? R.layout.item_media_tv : R.layout.item_media);
        View v = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new MediaViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull final MediaViewHolder holder, int position) {
        final StreamItem item = items.get(position);
        holder.tvTitle.setText(showNumbers && item.kind == StreamItem.Kind.LIVE
                ? (position + 1) + "  " + item.name : item.name);
        if (LockStore.marked(holder.itemView.getContext(), item)) {
            holder.tvTitle.setText("🔒 " + holder.tvTitle.getText());
        }

        if (style == STYLE_POSTER) {
            bindPoster(holder, item);
        } else if (style == STYLE_CHANNEL) {
            bindChannel(holder, item);
        } else {
            bindRow(holder, item);
        }

        if (favorites == null) {
            holder.tvFav.setVisibility(View.GONE);
        } else {
            holder.tvFav.setVisibility(View.VISIBLE);
            boolean fav = favorites.contains(item);
            boolean row = style == STYLE_ROW;
            holder.tvFav.setText(fav ? "♥" : (row ? "☆" : "♡"));
            holder.tvFav.setTextColor(fav
                    ? holder.itemView.getResources().getColor(R.color.accent)
                    : (row ? 0xFF6E727B : 0xFFFFFFFF));
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(item);
        });

        // Basılı tut (kumandada OK'a uzun bas) = favori ekle/çıkar. TV'de kalp simgesi odak almaz;
        // böylece D-pad ile liste gezerken fazladan duraklama olmaz.
        holder.tvFav.setFocusable(!tvMode);
        holder.itemView.setOnLongClickListener(v -> {
            if (favorites == null || listener == null) return false;
            if (longPressListener != null) {
                longPressListener.onItemLongPress(item);
                return true;
            }
            listener.onFavoriteToggle(item);
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < items.size() && items.get(pos) == item) {
                notifyItemChanged(pos);
            }
            return true;
        });

        holder.tvFav.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;
            StreamItem target = items.get(pos);
            if (listener != null) listener.onFavoriteToggle(target);
            // Dinleyici listeyi değiştirmiş olabilir (favori görünümü); sınırı yeniden kontrol et
            if (pos < items.size() && items.get(pos) == target) {
                notifyItemChanged(pos);
            }
        });
    }

    private void bindPoster(MediaViewHolder holder, StreamItem item) {
        String icon = item.icon.trim();
        if (!icon.isEmpty()) {
            Glide.with(holder.ivLogo.getContext())
                    .load(icon)
                    .format(DecodeFormat.PREFER_RGB_565) // ızgarada bellek kullanımını yarıya indirir
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(R.drawable.bg_poster_placeholder)
                    .error(R.drawable.bg_poster_placeholder)
                    .override(300, 450)
                    .centerCrop()
                    .into(holder.ivLogo);
        } else {
            Glide.with(holder.ivLogo.getContext()).clear(holder.ivLogo); // eski isteği iptal et
            holder.ivLogo.setImageResource(R.drawable.bg_poster_placeholder);
        }

        if (holder.tvBadge != null) {
            String r = item.rating.trim();
            if (!r.isEmpty() && !"0".equals(r) && !"0.0".equals(r)) {
                holder.tvBadge.setText(r);
                holder.tvBadge.setVisibility(View.VISIBLE);
            } else {
                holder.tvBadge.setVisibility(View.GONE);
            }
        }
    }

    private void bindChannel(MediaViewHolder holder, StreamItem item) {
        String icon = item.icon.trim();
        if (!icon.isEmpty()) {
            Glide.with(holder.ivLogo.getContext())
                    .load(icon)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .error(R.mipmap.ic_launcher_round)
                    .override(200, 200)
                    .fitCenter()
                    .into(holder.ivLogo);
        } else {
            Glide.with(holder.ivLogo.getContext()).clear(holder.ivLogo);
            holder.ivLogo.setImageResource(R.mipmap.ic_launcher_round);
        }
    }

    private void bindRow(MediaViewHolder holder, StreamItem item) {
        if (item.kind == StreamItem.Kind.LIVE) {
            holder.accentBar.setBackgroundColor(0xFFB97C52);
            holder.tvBadge.setText("CANLI");
            holder.tvBadge.setTextColor(0xFFD6966A);
        } else if (item.kind == StreamItem.Kind.VOD) {
            holder.accentBar.setBackgroundColor(0xFF7C5CE6);
            holder.tvBadge.setText("FİLM");
            holder.tvBadge.setTextColor(0xFFA48BF5);
        } else {
            holder.accentBar.setBackgroundColor(0xFF14A38B);
            holder.tvBadge.setText(item.hasDirectUrl() ? "BÖLÜM" : "DİZİ");
            holder.tvBadge.setTextColor(0xFF4CC9B0);
        }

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
                        .format(DecodeFormat.PREFER_RGB_565)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.bg_logo_placeholder)
                        .error(R.mipmap.ic_launcher_round)
                        .override(160, 160)
                        .centerCrop()
                        .into(holder.ivLogo);
            }
        } else {
            Glide.with(holder.ivLogo.getContext()).clear(holder.ivLogo);
            holder.ivLogo.setImageResource(R.mipmap.ic_launcher_round);
        }

        StringBuilder meta = new StringBuilder();
        if (!item.categoryName.isEmpty()) {
            meta.append(item.categoryName);
        }
        if (!item.ext.isEmpty()) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(item.ext.toUpperCase(java.util.Locale.ROOT));
        }
        if (!item.rating.isEmpty() && !"0".equals(item.rating) && !"0.0".equals(item.rating)) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append("★ ").append(item.rating);
        }
        if (metaProvider != null) {
            String extra = metaProvider.extraMeta(item);
            if (extra != null && !extra.isEmpty()) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append(extra);
            }
        }
        if (meta.length() == 0) {
            meta.append("ID: ").append(item.id);
        }
        holder.tvMeta.setText(meta.toString());
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class MediaViewHolder extends RecyclerView.ViewHolder {
        final View accentBar;   // yalnızca satır görünümünde
        final ImageView ivLogo;
        final TextView tvTitle;
        final TextView tvMeta;  // yalnızca satır görünümünde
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
