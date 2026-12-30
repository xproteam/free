package com.iptv.oynatici;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Sol taraftaki kategori paneli (ad + yayın sayısı). */
public class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.VH> {

    public static final class Entry {
        public final String id;
        public final String title;
        public final int count;

        public Entry(String id, String title, int count) {
            this.id = id;
            this.title = title;
            this.count = count;
        }
    }

    public interface Listener {
        void onCategorySelected(String id);
    }

    private List<Entry> entries = new ArrayList<>();
    private String selectedId = "";
    private final Listener listener;

    interface LongPressListener {
        boolean onCategoryLongPress(String id);
    }

    private LongPressListener longPress;

    void setLongPressListener(LongPressListener l) {
        this.longPress = l;
    }

    public CategoryAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setEntries(List<Entry> list, String selectedId) {
        this.entries = list;
        this.selectedId = selectedId;
        notifyDataSetChanged();
    }

    public void setSelectedId(String id) {
        this.selectedId = id;
        notifyDataSetChanged();
    }

    int selectedPosition() {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(selectedId)) return i;
        }
        return 0;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(Ui.isTv(parent.getContext()) ? R.layout.item_category_tv : R.layout.item_category, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        final int at = position;
        holder.itemView.setOnLongClickListener(v ->
                longPress != null && at < entries.size() && longPress.onCategoryLongPress(entries.get(at).id));
        final Entry e = entries.get(position);
        holder.tvName.setText(e.title);
        holder.tvCount.setText(String.valueOf(e.count));
        boolean selected = e.id.equals(selectedId);
        holder.itemView.setBackgroundResource(selected ? R.drawable.bg_cat_selected : 0);
        holder.tvName.setTextColor(selected ? 0xFFFFFFFF : 0xFFCDD0DA);
        holder.tvCount.setTextColor(selected ? 0xFFFFFFFF : 0xFF858A99);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onCategorySelected(e.id);
        });
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvCount;

        VH(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvCatName);
            tvCount = itemView.findViewById(R.id.tvCatCount);
        }
    }
}
