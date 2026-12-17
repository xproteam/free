package com.iptv.oynatici;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvStatus;
    private ProgressBar progressBar;
    private RecyclerView recyclerView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tvStatus);
        progressBar = findViewById(R.id.progressBar);
        recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        // Kendi Xtream VOD API adresini buraya girerek test edebilirsin:
        // String vodApiUrl = "http://SUNUCU:PORT/player_api.php?username=KULLANICI&password=SIFRE&action=get_vod_streams";
        // loadMoviesSafely(vodApiUrl);
    }

    public void loadMoviesSafely(String vodApiUrl) {
        progressBar.setVisibility(View.VISIBLE);
        tvStatus.setText("Filmler yükleniyor...");

        ioExecutor.execute(() -> {
            try {
                List<VodMovie> movies = XtreamVodLoader.fetchVodStreams(vodApiUrl);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progressBar.setVisibility(View.GONE);
                    onMoviesLoaded(movies);
                });
            } catch (Throwable t) {
                Log.e(TAG, "Film listesi yüklenirken hata oluştu", t);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progressBar.setVisibility(View.GONE);
                    onMoviesLoadFailed(t.getMessage());
                });
            }
        });
    }

    private void onMoviesLoaded(List<VodMovie> movies) {
        tvStatus.setText(movies.size() + " film başarıyla yüklendi.");
        // TODO: Kendi RecyclerView Adapter'ını burada bağla
    }

    private void onMoviesLoadFailed(String errorMessage) {
        tvStatus.setText("Hata: " + (errorMessage != null ? errorMessage : "Bilinmeyen hata"));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }
}
