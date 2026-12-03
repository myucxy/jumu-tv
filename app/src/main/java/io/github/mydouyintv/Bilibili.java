package io.github.mydouyintv;

import android.text.Html;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

final class Bilibili {
    static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36";
    static final String REFERER = "https://www.bilibili.com/";
    private static final String API = "https://api.bilibili.com";
    private static final String PREFIX = "bilibili:";
    private static final Pattern ID = Pattern.compile("\\bBV[A-Za-z0-9]{10}\\b");
    private static final int[] WBI_ORDER = {46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13};

    record Video(String id, String title, String creator, String cover, String duration) {}
    record Detail(String title, String description, String aid, String cover, String creator, List<MediaEntry> parts) {}

    List<Video> popular(int page) throws IOException, JSONException {
        return items(data("/x/web-interface/popular?pn=" + page + "&ps=20").optJSONArray("list"));
    }

    List<Video> search(String keyword, int page) throws IOException, JSONException {
        TreeMap<String, String> params = new TreeMap<>();
        params.put("keyword", keyword);
        params.put("search_type", "video");
        params.put("page", Integer.toString(page));
        return items(data("/x/web-interface/wbi/search/type?" + signed(params)).optJSONArray("result"));
    }

    Detail detail(String id) throws IOException, JSONException {
        JSONObject result = data("/x/web-interface/view?bvid=" + id);
        List<MediaEntry> parts = new ArrayList<>();
        String title = result.getString("title");
        JSONArray episodes = result.optJSONArray("pages");
        if (episodes != null) {
            for (int i = 0; i < episodes.length(); i++) {
                JSONObject episode = episodes.getJSONObject(i);
                String part = episodes.length() == 1 ? title : title + " · " + episode.optString("part", "P" + (i + 1));
                parts.add(new MediaEntry(part, PREFIX + id + ":" + episode.getLong("cid"), "哔哩哔哩"));
            }
        }
        JSONObject owner = result.optJSONObject("owner");
        return new Detail(title, result.optString("desc"), result.optString("aid"), result.optString("pic"),
                owner == null ? "" : owner.optString("name"), parts);
    }

    String stream(String reference) throws IOException, JSONException {
        String[] keys = reference.split(":", -1);
        if (keys.length != 3 || !ID.matcher(keys[1]).matches() || !keys[2].matches("[0-9]+")) {
            throw new IOException("无效的哔哩哔哩视频标识");
        }
        JSONObject result = data("/x/player/playurl?bvid=" + keys[1] + "&cid=" + keys[2]
                + "&qn=32&fnval=1&platform=html5");
        JSONArray segments = result.optJSONArray("durl");
        if (segments == null || segments.length() != 1) throw new IOException("平台未提供可直接播放的单文件视频");
        String url = FeedParser.resolve(null, segments.getJSONObject(0).getString("url"));
        if (url == null || !url.startsWith("https://")) throw new IOException("无效的播放地址");
        return url;
    }

    static boolean recognizes(String reference) { return reference.startsWith(PREFIX); }

    static String extractId(String value) {
        var match = ID.matcher(value);
        return match.find() ? match.group() : null;
    }

    private List<Video> items(JSONArray array) throws JSONException {
        List<Video> videos = new ArrayList<>();
        if (array == null) return videos;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("bvid");
            if (!ID.matcher(id).matches()) continue;
            String title = Html.fromHtml(item.getString("title"), Html.FROM_HTML_MODE_LEGACY).toString();
            JSONObject owner = item.optJSONObject("owner");
            String duration = item.optString("duration");
            String badge = duration.contains(":") ? duration : TvUi.duration(item.optLong("duration"));
            videos.add(new Video(id, title, owner == null ? item.optString("author") : owner.optString("name"),
                    item.optString("pic"), badge));
        }
        return videos;
    }

    private String signed(TreeMap<String, String> params) throws IOException, JSONException {
        JSONObject images = request("/x/web-interface/nav").getJSONObject("data").getJSONObject("wbi_img");
        String source = imageKey(images.getString("img_url")) + imageKey(images.getString("sub_url"));
        if (source.length() < 64) throw new IOException("平台暂未提供搜索配置");
        StringBuilder key = new StringBuilder(32);
        for (int index : WBI_ORDER) key.append(source.charAt(index));
        params.put("wts", Long.toString(System.currentTimeMillis() / 1000));
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> item : params.entrySet()) {
            if (query.length() > 0) query.append('&');
            query.append(item.getKey()).append('=').append(URLEncoder.encode(item.getValue().replaceAll("[!'()*]", ""), "UTF-8"));
        }
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest((query.toString() + key).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (byte value : digest) hex.append(String.format(Locale.ROOT, "%02x", value));
            return query + "&w_rid=" + hex;
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IOException("设备无法生成搜索请求", unavailable);
        }
    }

    private static String imageKey(String url) {
        int slash = url.lastIndexOf('/');
        int dot = url.lastIndexOf('.');
        return dot > slash ? url.substring(slash + 1, dot) : "";
    }

    private JSONObject data(String path) throws IOException, JSONException {
        JSONObject root = request(path);
        if (root.getInt("code") != 0) throw new IOException("哔哩哔哩 · " + root.optString("message", "请求失败"));
        return root.getJSONObject("data");
    }

    private static JSONObject request(String path) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(API + path).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Referer", REFERER);
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("哔哩哔哩 · HTTP " + code);
            try (InputStream body = connection.getInputStream()) {
                return new JSONObject(SourceClient.readText(body));
            }
        } finally {
            connection.disconnect();
        }
    }
}
