package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListPopupWindow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Sonuç veren son aramalar; boş arama kutusuna dokununca listelenir. */
final class RecentSearches {

    private static final int MAX = 8;
    private static final String CLEAR = "✕  Aramaları temizle";

    private RecentSearches() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_search", Context.MODE_PRIVATE);
    }

    private static List<String> list(Context c) {
        String s = sp(c).getString("q", "");
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    static void add(Context c, String query) {
        String q = query.replace('\n', ' ').trim();
        if (q.length() < 2 || ChildMode.enabled(c)) return;
        List<String> l = list(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).equalsIgnoreCase(q)) l.remove(i);
        }
        l.add(0, q);
        while (l.size() > MAX) l.remove(l.size() - 1);
        sp(c).edit().putString("q", android.text.TextUtils.join("\n", l)).apply();
    }

    static void attach(final EditText et) {
        final Context c = et.getContext();
        final ListPopupWindow[] popup = {null};
        final View.OnClickListener open = v -> {
            if (et.length() > 0 || ChildMode.enabled(c) || !et.isAttachedToWindow()) return;
            if (popup[0] != null && popup[0].isShowing()) return;
            final List<String> items = list(c);
            if (items.isEmpty()) return;
            items.add(CLEAR);
            final ListPopupWindow p = new ListPopupWindow(c);
            p.setAnchorView(et);
            p.setAdapter(new ArrayAdapter<>(c, R.layout.spinner_dropdown_item, items));
            p.setInputMethodMode(ListPopupWindow.INPUT_METHOD_NEEDED);
            p.setModal(Ui.isTv(c)); // kumandayla listede gezilebilsin
            p.setOnItemClickListener((parent, view, pos, id) -> {
                p.dismiss();
                String s = items.get(pos);
                if (CLEAR.equals(s)) {
                    sp(c).edit().remove("q").apply();
                } else {
                    et.setText(s);
                    et.setSelection(et.length());
                }
            });
            popup[0] = p;
            p.show();
        };
        et.setOnClickListener(open);
        et.setOnFocusChangeListener((v, has) -> {
            if (has && v.isInTouchMode()) v.post(() -> open.onClick(v));
            else if (!has && popup[0] != null) popup[0].dismiss();
        });
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.length() > 0 && popup[0] != null) popup[0].dismiss();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        et.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (popup[0] != null) popup[0].dismiss();
            }
        });
    }
}
