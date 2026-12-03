package io.github.mydouyintv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class SourceClient {
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    record Catalog(List<MediaEntry> media, List<MediaEntry> sites, int skipped) {}
    private record Response(String address, String text) {}

    Catalog load(MediaEntry source) throws IOException, JSONException {
        if (FeedParser.isMedia(source.url()) && !FeedParser.mayBePlaylist(source.url())) return one(source);
        Response response = fetch(source.url());
        if (response.text == null) return one(new MediaEntry(source.title(), response.address, source.group()));
        return parse(response.address, source.title(), response.text);
    }

    Catalog parse(String base, String name, String text) throws JSONException {
        text = text.replaceFirst("^\uFEFF", "").trim();
        if (text.startsWith("{")) return catalog(base, new JSONObject(text));
        if (FeedParser.isHls(text) && base != null) {
            return one(new MediaEntry(name, base, "", androidx.media3.common.MimeTypes.APPLICATION_M3U8));
        }
        return new Catalog(FeedParser.playlist(base, text), Collections.emptyList(), 0);
    }

    Catalog site(MediaEntry site, String query) throws IOException, JSONException {
        String address = appendQuery(site.url(), "ac=detail");
        if (!query.trim().isEmpty()) {
            address = appendQuery(address, "wd=" + URLEncoder.encode(query, StandardCharsets.UTF_8.name()));
        }
        Response response = fetch(address);
        if (response.text == null) throw new IOException("站点没有返回影视列表");
        return parse(response.address, site.title(), response.text);
    }

    private Catalog catalog(String base, JSONObject json) {
        List<MediaEntry> media = new ArrayList<>();
        List<MediaEntry> sites = new ArrayList<>();
        int skipped = 0;
        JSONArray list = json.optJSONArray("list");
        if (list != null) {
            for (int i = 0; i < Math.min(500, list.length()); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item == null) continue;
                List<MediaEntry> episodes = FeedParser.episodes(base, item.optString("vod_name"),
                        item.optString("type_name"), item.optString("vod_play_url"));
                if (episodes.isEmpty()) skipped++;
                else media.addAll(episodes);
                if (media.size() > 3000) break;
            }
        }
        JSONArray sourceSites = json.optJSONArray("sites");
        if (sourceSites != null) {
            for (int i = 0; i < Math.min(250, sourceSites.length()); i++) {
                JSONObject item = sourceSites.optJSONObject(i);
                if (item == null) continue;
                int type = item.optInt("type", -1);
                String address = FeedParser.resolve(base, item.optString("api"));
                if ((type == 0 || type == 1) && address != null) {
                    sites.add(new MediaEntry(item.optString("name"), address, "影视接口"));
                } else {
                    skipped++;
                }
            }
        }
        JSONArray live = json.optJSONArray("lives");
        if (live != null) {
            for (int i = 0; i < Math.min(250, live.length()); i++) {
                JSONObject item = live.optJSONObject(i);
                if (item == null) continue;
                String address = FeedParser.resolve(base, item.optString("url"));
                if (address != null) sites.add(new MediaEntry(item.optString("name"), address, "直播列表"));
            }
        }
        return new Catalog(media, sites, skipped);
    }

    private static Catalog one(MediaEntry entry) {
        return new Catalog(Collections.singletonList(entry), Collections.emptyList(), 0);
    }

    private static String appendQuery(String address, String query) {
        int fragment = address.indexOf('#');
        if (fragment >= 0) address = address.substring(0, fragment);
        return address + (address.contains("?") ? "&" : "?") + query;
    }

    private static Response fetch(String address) throws IOException {
        for (int i = 0; i < 5; i++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            try {
                int code = connection.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = connection.getHeaderField("Location");
                    address = location == null ? null : FeedParser.resolve(address, location);
                    if (address == null) throw new IOException("无效的重定向地址");
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                String contentType = connection.getContentType();
                String mime = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
                if (mime.startsWith("video/") || mime.startsWith("audio/") && !mime.contains("mpegurl")) {
                    return new Response(address, null);
                }
                try (InputStream body = connection.getInputStream()) {
                    return new Response(address, readText(body));
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("重定向次数过多");
    }

    static String readText(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) throw new IOException("播放列表超过 4 MB");
            output.write(buffer, 0, count);
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }
}
