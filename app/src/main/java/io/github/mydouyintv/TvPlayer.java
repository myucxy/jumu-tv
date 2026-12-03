package io.github.mydouyintv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.text.TextUtils;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;

import java.util.List;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

@OptIn(markerClass = UnstableApi.class)
final class TvPlayer extends FrameLayout implements Player.Listener {
    private final ExoPlayer player;
    private final TvUi ui;
    private final MediaStore store;
    private final Bilibili bilibili;
    private final ProviderBridge bridge;
    private final ExecutorService network;
    private final List<MediaEntry> queue;
    private final TextView title;
    private final TextView status;
    private final TextView contextLabel;
    private final TextView timeLabel;
    private final ProgressBar progress;
    private final LinearLayout overlay;
    private final SurfaceView surface;
    private final Runnable update = this::updateStatus;
    private final Runnable hide = this::hideControls;
    private MediaEntry entry;
    private int index;
    private boolean ready;
    private boolean failed;
    private boolean active = true;
    private boolean released;
    private volatile int streamVersion;
    private Future<?> streamRequest;
    private PopupWindow playbackMenu;
    private boolean centerLongPress;

    TvPlayer(TvUi ui, MediaStore store, Bilibili bilibili, ProviderBridge bridge, ExecutorService network, List<MediaEntry> queue, int index) {
        super(ui.context);
        this.ui = ui;
        this.store = store;
        this.bilibili = bilibili;
        this.bridge = bridge;
        this.network = network;
        this.queue = new ArrayList<>(queue);
        this.index = index;
        setBackgroundColor(Color.BLACK);
        setFocusableInTouchMode(true);
        setKeepScreenOn(true);

        surface = new SurfaceView(getContext());
        addView(surface, new LayoutParams(-1, -1, Gravity.CENTER));
        overlay = new LinearLayout(getContext());
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(ui.dp(34), ui.dp(52), ui.dp(34), ui.dp(23));
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xDF0B0A10, 0xFC0B0A10}));
        contextLabel = ui.text("", 13, ui.accent);
        contextLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        overlay.addView(contextLabel);

        title = ui.text("", 25, TvUi.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleSize = new LinearLayout.LayoutParams(-1, -2);
        titleSize.topMargin = ui.dp(6);
        overlay.addView(title, titleSize);

        progress = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        LayerDrawable track = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                ui.shape(0x5EFFFFFF, Color.TRANSPARENT, 3),
                new ClipDrawable(ui.shape(ui.accent, Color.TRANSPARENT, 3), Gravity.START, ClipDrawable.HORIZONTAL)});
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        progress.setProgressDrawable(track);
        LinearLayout.LayoutParams trackSize = new LinearLayout.LayoutParams(-1, ui.dp(4));
        trackSize.topMargin = ui.dp(12);
        trackSize.bottomMargin = ui.dp(9);
        overlay.addView(progress, trackSize);

        LinearLayout timeline = new LinearLayout(getContext());
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.text("", 14, TvUi.TEXT);
        status.setMaxLines(2);
        timeline.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        timeLabel = ui.text("", 14, TvUi.MUTED);
        timeline.addView(timeLabel);
        overlay.addView(timeline);
        TextView shortcuts = ui.text("确定  播放 / 暂停     长按确定  播放选项     ← →  快进 / 快退     ↑ ↓  切换     返回  退出", 12, TvUi.MUTED);
        shortcuts.setPadding(0, ui.dp(12), 0, 0);
        overlay.addView(shortcuts);
        addView(overlay, new LayoutParams(-1, -2, Gravity.BOTTOM));

        player = new ExoPlayer.Builder(getContext()).build();
        player.setVideoSurfaceView(surface);
        player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true);
        player.addListener(this);
        open(index);
        requestFocus();
    }

    private void open(int next) {
        save();
        if (streamRequest != null) streamRequest.cancel(true);
        int version = ++streamVersion;
        player.stop();
        player.clearMediaItems();
        index = next;
        ready = false;
        failed = false;
        entry = queue.get(index);
        title.setText(entry.title());
        contextLabel.setText(entry.group().isEmpty() ? getContext().getString(R.string.app_name) : entry.group());
        showControls();
        String reference = entry.url();
        boolean bili = Bilibili.recognizes(reference);
        if (!bili && !reference.startsWith("provider:")) {
            Map<String, String> headers = "抖音".equals(entry.group()) || "直播".equals(entry.group()) && reference.contains("douyin")
                    ? Collections.singletonMap("Referer", "https://www.douyin.com/") : Collections.emptyMap();
            prepare(new ProviderBridge.Stream(reference, null, entry.mime(), headers));
            return;
        }
        streamRequest = network.submit(() -> {
            try {
                ProviderBridge.Stream stream = bili ? biliStream(reference) : bridge.stream(reference);
                post(() -> {
                    if (!released && streamVersion == version) prepare(stream);
                });
            } catch (Exception error) {
                post(() -> {
                    if (released || streamVersion != version) return;
                    failed = true;
                    showControls();
                    String message = error.getMessage();
                    if (message == null || message.length() > 90 || message.contains("://")) message = "无法读取播放地址";
                    status.setText(message + " · 按确定重试");
                });
            }
        });
    }

    private ProviderBridge.Stream biliStream(String reference) throws Exception {
        try {
            if (bridge.biliLoggedIn()) {
                String key = reference.substring("bilibili:".length()).replace(':', '/');
                return bridge.stream("provider:bilibili:" + key);
            }
        } catch (java.io.IOException | org.json.JSONException unavailable) {
            // The guest player remains available while an account cannot be loaded.
        }
        return new ProviderBridge.Stream(bilibili.stream(reference), Collections.singletonMap("Referer", Bilibili.REFERER));
    }

    private void prepare(ProviderBridge.Stream stream) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory();
        Map<String, String> headers = stream.headers();
        if (!headers.isEmpty()) {
            String agent = headers.get("User-Agent");
            if (agent == null) agent = "https://www.douyin.com/".equals(headers.get("Referer"))
                    ? ProviderBridge.USER_AGENT : Bilibili.USER_AGENT;
            http.setUserAgent(agent).setDefaultRequestProperties(headers);
        }
        DefaultDataSource.Factory dataSource = new DefaultDataSource.Factory(getContext(), http);
        DefaultMediaSourceFactory factory = new DefaultMediaSourceFactory(dataSource);
        MediaItem video = new MediaItem.Builder().setUri(stream.address()).setMimeType(stream.mime()).build();
        MediaSource source = factory.createMediaSource(video);
        if (stream.audio() != null) {
            MediaSource audio = factory.createMediaSource(MediaItem.fromUri(stream.audio()));
            source = new MergingMediaSource(true, source, audio);
        }
        long position = store.position(entry);
        player.setMediaSource(source, position > 0 ? position : C.TIME_UNSET);
        player.prepare();
        player.setPlayWhenReady(active);
    }

    @Override public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_READY && !ready) {
            ready = true;
            store.save(MediaStore.HISTORY, entry);
        }
        if (state == Player.STATE_ENDED) {
            store.savePosition(entry, 0);
            ready = false;
            if (index + 1 < queue.size() && !isLive()) {
                int version = streamVersion;
                int next = index + 1;
                post(() -> {
                    if (!released && streamVersion == version) open(next);
                });
                return;
            }
        }
        showControls();
    }

    @Override public void onPlayerError(PlaybackException error) {
        failed = true;
        progress.setProgress(0);
        timeLabel.setText("");
        showControls();
        status.setText("播放失败 · " + error.getErrorCodeName() + " · 按确定重试");
    }

    @Override public void onVideoSizeChanged(VideoSize size) {
        if (size.width == 0 || size.height == 0 || getWidth() == 0 || getHeight() == 0) return;
        float ratio = size.width * size.pixelWidthHeightRatio / size.height;
        int width = Math.min(getWidth(), Math.round(getHeight() * ratio));
        int height = Math.min(getHeight(), Math.round(getWidth() / ratio));
        surface.setLayoutParams(new LayoutParams(width, height, Gravity.CENTER));
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event.getRepeatCount() == 0) centerLongPress = false;
                else if (!centerLongPress) {
                    centerLongPress = true;
                }
                return true;
            }
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (event.getRepeatCount() == 0) togglePlayback();
            }
            case KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (player.isCurrentMediaItemSeekable()) player.seekBack();
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (player.isCurrentMediaItemSeekable()) player.seekForward();
            }
            case KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (event.getRepeatCount() == 0 && index > 0) open(index - 1);
            }
            case KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (event.getRepeatCount() == 0 && index + 1 < queue.size()) open(index + 1);
            }
            case KeyEvent.KEYCODE_MENU -> {
                if (event.getRepeatCount() == 0) showPlaybackMenu();
            }
            default -> { return super.onKeyDown(code, event); }
        }
        showControls();
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent event) {
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return super.onKeyUp(code, event);
        if (!event.isCanceled()) {
            if (centerLongPress) showPlaybackMenu();
            else togglePlayback();
            showControls();
        }
        return true;
    }

    private void togglePlayback() {
        if (failed) open(index);
        else if (player.getPlaybackState() == Player.STATE_ENDED) {
            player.seekToDefaultPosition();
            player.play();
        } else if (player.getPlayWhenReady()) player.pause();
        else player.play();
    }

    private void showPlaybackMenu() {
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        PopupWindow menu = new PopupWindow(panel, ui.dp(231), -2, true);
        menu.setBackgroundDrawable(ui.shape(0xF420202A, TvUi.OUTLINE, 15));
        menu.setElevation(ui.dp(14));
        menu.setOutsideTouchable(true);
        playbackMenu = menu;
        TextView label = ui.text("播放选项", 17, TvUi.TEXT);
        panel.addView(label, new LinearLayout.LayoutParams(-1, ui.dp(34)));
        boolean favorite = store.isFavorite(entry);
        TextView save = playerAction(panel, favorite ? "取消本机收藏" : "加入本机收藏", () -> {
            if (favorite) store.remove(MediaStore.FAVORITES, entry);
            else store.save(MediaStore.FAVORITES, entry);
            menu.dismiss();
            android.widget.Toast.makeText(getContext(), favorite ? "已取消收藏" : "已收藏", android.widget.Toast.LENGTH_SHORT).show();
        });
        if (!isLive()) {
            playerAction(panel, "倍速 · " + player.getPlaybackParameters().speed + "×", () -> {
                menu.dismiss();
                float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
                String[] labels = {"0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×"};
                int selected = 2;
                for (int i = 0; i < speeds.length; i++) if (player.getPlaybackParameters().speed == speeds[i]) selected = i;
                new android.app.AlertDialog.Builder(getContext()).setTitle("播放速度")
                        .setSingleChoiceItems(labels, selected, (dialog, i) -> {
                            player.setPlaybackSpeed(speeds[i]);
                            dialog.dismiss();
                            requestFocus();
                            showControls();
                        }).show();
            });
        }
        if (queue.size() > 1) playerAction(panel, "选集或视频", () -> {
            menu.dismiss();
            String[] labels = new String[queue.size()];
            for (int i = 0; i < queue.size(); i++) labels[i] = queue.get(i).title();
            new android.app.AlertDialog.Builder(getContext()).setTitle("播放队列")
                    .setSingleChoiceItems(labels, index, (dialog, i) -> {
                        dialog.dismiss();
                        if (index != i) open(i);
                        requestFocus();
                        showControls();
                    }).show();
        });
        menu.setOnDismissListener(() -> {
            playbackMenu = null;
            requestFocus();
        });
        menu.showAtLocation(this, Gravity.END | Gravity.CENTER_VERTICAL, ui.dp(30), 0);
        save.post(save::requestFocus);
    }

    private TextView playerAction(LinearLayout panel, String label, Runnable action) {
        TextView button = ui.action(label, action);
        button.setFocusableInTouchMode(true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, ui.dp(39));
        size.topMargin = ui.dp(7);
        panel.addView(button, size);
        return button;
    }

    private void showControls() {
        overlay.setVisibility(VISIBLE);
        removeCallbacks(update);
        removeCallbacks(hide);
        updateStatus();
        if (!failed) postDelayed(hide, 3600);
    }

    private void hideControls() {
        if (player.isPlaying()) {
            overlay.setVisibility(GONE);
            removeCallbacks(update);
        }
    }

    private void updateStatus() {
        if (failed || entry == null) return;
        String state = switch (player.getPlaybackState()) {
            case Player.STATE_BUFFERING -> "缓冲中";
            case Player.STATE_ENDED -> "播放结束";
            case Player.STATE_READY -> player.getPlayWhenReady() ? "播放中" : "已暂停";
            default -> "正在载入";
        };
        long duration = player.getDuration();
        long position = player.getCurrentPosition();
        boolean live = isLive();
        String time = live ? "直播" : clock(position);
        if (!live && duration > 0) time += " / " + clock(duration);
        progress.setVisibility(live ? INVISIBLE : VISIBLE);
        progress.setProgress(duration > 0 ? (int) Math.min(1000, 1000L * position / duration) : 0);
        timeLabel.setText(time);
        status.setText(queue.size() > 1 ? state + "   ·   " + (index + 1) + " / " + queue.size() : state);
        if (overlay.getVisibility() == VISIBLE) postDelayed(update, 700);
    }

    private static String clock(long millis) {
        long seconds = Math.max(0, millis / 1000);
        if (seconds < 3600) return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60);
    }

    private boolean isLive() {
        if (!player.getCurrentTimeline().isEmpty()) return player.isCurrentMediaItemLive();
        return entry != null && "直播".equals(entry.group());
    }

    void pause() {
        active = false;
        player.pause();
        save();
    }

    void resume() { active = true; }

    void release() {
        released = true;
        if (playbackMenu != null) playbackMenu.dismiss();
        if (streamRequest != null) streamRequest.cancel(true);
        removeCallbacks(update);
        removeCallbacks(hide);
        save();
        player.release();
    }

    private void save() {
        if (ready && player.isCurrentMediaItemSeekable() && !player.isCurrentMediaItemLive()) {
            long position = player.getCurrentPosition();
            if (player.getDuration() > 0 && player.getDuration() - position < 2000) position = 0;
            store.savePosition(entry, position);
        }
    }
}
