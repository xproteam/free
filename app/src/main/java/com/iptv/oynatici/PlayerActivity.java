package com.iptv.oynatici;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.PlayerView;

@UnstableApi
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_URL = "extra_url";
    public static final String EXTRA_TITLE = "extra_title";

    private PlayerView playerView;
    private ExoPlayer player;
    private String streamUrl = "";
    private String streamTitle = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        streamUrl = getIntent().getStringExtra(EXTRA_URL);
        streamTitle = getIntent().getStringExtra(EXTRA_TITLE);
        if (streamUrl == null) streamUrl = "";
        if (streamTitle == null) streamTitle = "Yayın";

        playerView = findViewById(R.id.playerView);
        TextView tvTitle = findViewById(R.id.tvPlayingTitle);
        Button btnBack = findViewById(R.id.btnBack);
        Button btnExternal = findViewById(R.id.btnExternal);

        tvTitle.setText(streamTitle);
        btnBack.setOnClickListener(v -> finish());
        btnExternal.setOnClickListener(v -> openExternalPlayer());

        initPlayer();
    }

    private void initPlayer() {
        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "Geçersiz yayın adresi.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Donanım hızlandırmalı decode + fallback codec desteği
        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true);

        // 4K ve yüksek bitrate yayınlarda takılmayı azaltan buffer ayarları
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 60_000, 2_500, 5_000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();

        DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
        trackSelector.setParameters(
                trackSelector.buildUponParameters()
                        .setMaxVideoSizeSd()
                        .clearVideoSizeConstraints()
                        .setAllowVideoMixedMimeTypeAdaptiveness(true)
                        .setAllowAudioMixedMimeTypeAdaptiveness(true)
        );

        player = new ExoPlayer.Builder(this, renderersFactory)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .build();

        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT);
        playerView.setPlayer(player);

        MediaItem mediaItem = MediaItem.fromUri(Uri.parse(streamUrl));
        player.setMediaItem(mediaItem);
        player.prepare();
        player.setPlayWhenReady(true);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                Toast.makeText(
                        PlayerActivity.this,
                        "Oynatma hatası (" + error.getErrorCodeName() + "). Dış oynatıcı denenebilir.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void openExternalPlayer() {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.parse(streamUrl), "video/*");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Cihazda dış video oynatıcı bulunamadı.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
