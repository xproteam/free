package com.iptv.oynatici;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.ArrayList;
import java.util.List;

/** Çoklu ekran (en fazla 4). Ses, seçili ekrandan gelir. Tek adresle kayıt oynatıcı olarak da kullanılır. */
public class GridActivity extends AppCompatActivity {

    /** Menüden eklenen kanalların adresleri. */
    static final ArrayList<String> PICKED = new ArrayList<>();

    private final List<ExoPlayer> players = new ArrayList<>();
    private final List<PlayerView> views = new ArrayList<>();
    private ArrayList<String> urls;
    private int audio = 0;

    static void open(Activity a, ArrayList<String> urls) {
        a.startActivity(new Intent(a, GridActivity.class).putStringArrayListExtra("urls", urls));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.hideSystemBars(getWindow());
        urls = getIntent().getStringArrayListExtra("urls");
        if (urls == null || urls.isEmpty()) {
            finish();
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int columns = urls.size() > 1 ? 2 : 1;
        LinearLayout row = null;
        for (int i = 0; i < urls.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                root.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
            FrameLayout cell = new FrameLayout(this);
            PlayerView view = new PlayerView(this);
            cell.addView(view);
            views.add(view);
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
            if (urls.size() > 1) {
                final int index = i;
                view.setUseController(false);
                view.setFocusable(false);
                cell.setFocusable(true);
                cell.setClickable(true);
                cell.setForeground(getResources().getDrawable(R.drawable.fg_focusable));
                cell.setOnClickListener(v -> listen(index));
                cell.setOnFocusChangeListener((View v, boolean has) -> {
                    if (has) listen(index);
                });
            }
        }
        setContentView(root);
    }

    private void listen(int index) {
        audio = index;
        for (int i = 0; i < players.size(); i++) players.get(i).setVolume(i == audio ? 1f : 0f);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (urls == null) return;
        for (int i = 0; i < views.size(); i++) {
            DefaultDataSource.Factory data = new DefaultDataSource.Factory(this,
                    new OkHttpDataSource.Factory(HttpClients.get()).setUserAgent(Http.userAgent));
            ExoPlayer p = new ExoPlayer.Builder(this)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(data)).build();
            views.get(i).setPlayer(p);
            p.setMediaItem(MediaItem.fromUri(urls.get(i)));
            p.prepare();
            p.play();
            players.add(p);
        }
        listen(audio);
    }

    @Override
    protected void onStop() {
        super.onStop();
        for (PlayerView v : views) v.setPlayer(null);
        for (ExoPlayer p : players) p.release();
        players.clear();
    }
}
