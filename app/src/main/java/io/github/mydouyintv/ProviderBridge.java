package io.github.mydouyintv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

final class ProviderBridge implements AutoCloseable {
    private static final Pattern VIDEO_ID = Pattern.compile("(?<![0-9])[0-9]{15,21}(?![0-9])");
    private static final String ACTIVE_PROXY = "overseas_proxy";
    private static final String LAST_PROXY = "last_overseas_proxy";
    static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0.0.0 Safari/537.36";
    private final Context context;
    private final SharedPreferences settings;
    private volatile Process process;
    private BufferedReader reader;
    private BufferedWriter writer;
    private volatile boolean closed;
    private volatile String overseasProxy;

    record Video(String id, String title, String author, String playUrl, String cover, boolean live, long durationSeconds) {
        MediaEntry entry() {
            return new MediaEntry(title, playUrl, live ? "直播" : "抖音");
        }
    }

    record Comment(String author, String content, int likes) {}
    record LoginCode(String address, String key) {}
    record LoginStatus(int status, String message) {}
    record YouTubeCode(String address, String deviceCode, String userCode, int interval, int expiresIn) {}
    record Stream(String address, String audio, String mime, Map<String, String> headers) {
        Stream(String address, Map<String, String> headers) { this(address, null, null, headers); }
    }

    ProviderBridge(Context context) {
        this.context = context.getApplicationContext();
        settings = this.context.getSharedPreferences("platform_settings", Context.MODE_PRIVATE);
        overseasProxy = settings.getString(ACTIVE_PROXY, "");
    }

    boolean hasOverseasProxy() { return !overseasProxy.isEmpty(); }

    String lastOverseasProxy() { return settings.getString(LAST_PROXY, overseasProxy); }

    void setOverseasProxy(String address) {
        String input = address.trim();
        String url = proxyUrl(input);
        settings.edit().putString(ACTIVE_PROXY, url).putString(LAST_PROXY, input).apply();
        overseasProxy = url;
    }

    void disableOverseasProxy() {
        settings.edit().putString(ACTIVE_PROXY, "").putString(LAST_PROXY, lastOverseasProxy()).apply();
        overseasProxy = "";
    }

    static String proxyUrl(String input) {
        String address = input.trim();
        if (!address.contains("://")) address = "http://" + address;
        URI value = URI.create(address);
        String scheme = value.getScheme();
        String path = value.getRawPath();
        if (address.length() > 512 || scheme == null || !scheme.toLowerCase(Locale.ROOT).matches("https?|socks5h?")
                || value.getHost() == null || value.getPort() < 1
                || value.getPort() > 65535 || value.getRawUserInfo() != null || value.getRawQuery() != null
                || value.getRawFragment() != null || path != null && !path.isEmpty() && !"/".equals(path)) {
            throw new IllegalArgumentException("无效的代理地址");
        }
        return scheme.toLowerCase(Locale.ROOT) + "://" + value.getRawAuthority();
    }

    List<Video> videos(String method, String value, int page) throws IOException, JSONException {
        return videos("douyin", method, value, page);
    }

    List<Video> videos(String mode, String method, String value, int page) throws IOException, JSONException {
        JSONArray data = reply(mode, method, value, page).optJSONArray("data");
        List<Video> result = new ArrayList<>();
        if (data == null) return result;
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);
            if (row != null) result.add(video(row));
        }
        return result;
    }

    Video detail(String id) throws IOException, JSONException {
        return video(reply("douyin", "detail", id, 0).getJSONObject("data"));
    }

    Stream stream(String reference) throws IOException, JSONException {
        String[] fields = reference.split(":", 3);
        if (fields.length != 3) throw new IOException("无效的视频编号");
        JSONObject row = reply(fields[1], "play", fields[2], 0).getJSONObject("data");
        String address = video(row).playUrl();
        boolean local = row.optBoolean("Local") && address != null
                && address.matches("http://127\\.0\\.0\\.1:[0-9]+/s/[0-9a-f]{32}/[^\\s?#]+");
        if (address == null || !local && !address.startsWith("https://")) throw new IOException("平台没有返回可直接播放的地址");
        Map<String, String> headers = new HashMap<>();
        JSONObject json = row.optJSONObject("Headers");
        if (json != null) {
            Iterator<String> names = json.keys();
            while (names.hasNext()) {
                String name = names.next();
                String value = json.optString(name);
                if (name.matches("[a-zA-Z0-9-]+") && !value.contains("\r") && !value.contains("\n")) headers.put(name, value);
            }
        }
        String audio = FeedParser.resolve(null, row.optString("AudioURL"));
        if (audio != null && !audio.startsWith("https://")) throw new IOException("无效的音轨地址");
        return new Stream(address, audio, row.optString("Mime", null), headers);
    }

    LoginCode biliLoginCode() throws IOException, JSONException {
        JSONObject data = reply("bilibili", "qr", "", 0).getJSONObject("data");
        String address = data.getString("URL");
        String safeAddress = FeedParser.resolve(null, address);
        if (safeAddress == null || !(safeAddress.startsWith("https://passport.bilibili.com/")
                || safeAddress.startsWith("https://account.bilibili.com/"))) {
            throw new IOException("平台没有返回有效的登录地址");
        }
        return new LoginCode(address, data.getString("Key"));
    }

    LoginStatus biliLoginStatus(String key) throws IOException, JSONException {
        JSONObject data = reply("bilibili", "qrstatus", key, 0).getJSONObject("data");
        return new LoginStatus(data.getInt("Status"), data.getString("Message"));
    }

    boolean biliLoggedIn() throws IOException, JSONException {
        return reply("bilibili", "auth", "", 0).optBoolean("data");
    }

    boolean biliSignOut() throws IOException, JSONException {
        return reply("bilibili", "signout", "", 0).optBoolean("data");
    }

    boolean youtubeLoggedIn() throws IOException, JSONException {
        return reply("youtube", "auth", "", 0).optBoolean("data");
    }

    YouTubeCode youtubeLoginCode() throws IOException, JSONException {
        JSONObject data = reply("youtube", "qr", "", 0).getJSONObject("data");
        String address = FeedParser.resolve(null, data.getString("ActivateURL"));
        if (address == null || !address.startsWith("https://www.youtube.com/activate")) {
            throw new IOException("平台没有返回有效的授权地址");
        }
        return new YouTubeCode(address, data.getString("DeviceCode"), data.getString("UserCode"),
                data.optInt("Interval", 5), data.optInt("ExpiresIn", 1800));
    }

    LoginStatus youtubeLoginStatus(String key) throws IOException, JSONException {
        JSONObject data = reply("youtube", "qrstatus", key, 0).getJSONObject("data");
        return new LoginStatus(data.getInt("Status"), data.optString("Message"));
    }

    boolean youtubeSignOut() throws IOException, JSONException {
        return reply("youtube", "signout", "", 0).optBoolean("data");
    }

    List<Comment> comments(String mode, String id, int page) throws IOException, JSONException {
        JSONArray data = reply(mode, "comments", id, page).optJSONArray("data");
        List<Comment> result = new ArrayList<>();
        if (data == null) return result;
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);
            if (row != null) result.add(new Comment(row.optString("Author"), row.optString("Text", row.optString("Content")), row.optInt("Likes")));
        }
        return result;
    }

    static String extractId(String value) {
        var match = VIDEO_ID.matcher(value);
        return match.find() ? match.group() : null;
    }

    private Video video(JSONObject json) {
        JSONObject live = json.optJSONObject("Live");
        boolean isLive = live != null && !live.optBoolean("Ended");
        String address = isLive ? live.optString("H264HLS") : json.optString("PlayURL");
        if (address.isEmpty() && isLive) address = live.optString("HLS");
        String url = FeedParser.resolve(null, address);
        String title = json.optString("Desc");
        if (title.trim().isEmpty()) title = isLive ? "直播" : "抖音视频";
        String cover = json.optString("WideCover");
        if (cover.isEmpty()) cover = json.optString("Cover");
        if (cover.isEmpty()) cover = json.optString("Poster");
        return new Video(json.optString("ID"), title, json.optString("Author"), url, cover, isLive,
                json.optLong("Duration") / 1_000_000_000L);
    }

    private synchronized JSONObject reply(String mode, String method, String value, int page) throws IOException, JSONException {
        start();
        try {
            String proxy = "tiktok".equals(mode) || "youtube".equals(mode) ? overseasProxy : "";
            writer.write(new JSONObject().put("mode", mode).put("method", method).put("value", value)
                    .put("page", page).put("proxy", proxy).toString());
            writer.newLine();
            writer.flush();
            String line = reader.readLine();
            if (line == null) throw new IOException("平台服务进程已退出");
            JSONObject response = new JSONObject(line);
            if (response.has("error")) throw new ServiceException(response.getString("error"));
            return response;
        } catch (ServiceException response) {
            throw response;
        } catch (IOException | JSONException error) {
            process.destroy();
            throw error;
        }
    }

    private void start() throws IOException {
        if (closed) throw new IOException("应用已关闭");
        if (process != null) {
            try {
                process.exitValue();
            } catch (IllegalThreadStateException running) {
                return;
            }
        }
        File executable = new File(context.getApplicationInfo().nativeLibraryDir, "libtvbridge.so");
        if (!executable.isFile()) throw new IOException("该安装包缺少此设备的平台服务");
        File directory = new File(context.getFilesDir(), "bridge");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法打开应用的会话目录");
        ProcessBuilder builder = new ProcessBuilder(executable.getAbsolutePath()).directory(directory);
        builder.environment().put("HOME", directory.getAbsolutePath());
        builder.environment().put("XDG_CONFIG_HOME", directory.getAbsolutePath());
        process = builder.start();
        if (closed) {
            process.destroy();
            throw new IOException("应用已关闭");
        }
        reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    }

    @Override public void close() {
        closed = true;
        Process active = process;
        if (active != null) active.destroy();
    }

    private static final class ServiceException extends IOException {
        ServiceException(String text) { super(text); }
    }
}
