package io.github.mydouyintv;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class FeedParser {
    private static final Pattern GROUP = Pattern.compile("\\bgroup-title=\"([^\"]*)\"");

    private FeedParser() {}

    static String resolve(String base, String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            URI address = URI.create(value.trim().replace(" ", "%20"));
            if (!address.isAbsolute() && base != null) address = URI.create(base).resolve(address);
            String scheme = address.getScheme();
            String host = address.getHost();
            if (host != null && address.getUserInfo() == null
                    && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
                return address.toASCIIString();
            }
        } catch (IllegalArgumentException ignored) {
            // The caller skips or rejects malformed entries.
        }
        return null;
    }

    static boolean isHls(String text) {
        for (String line : text.split("\r?\n")) {
            if (line.startsWith("#EXT-X-")) return true;
        }
        return false;
    }

    static List<MediaEntry> playlist(String base, String text) {
        Map<String, MediaEntry> unique = new LinkedHashMap<>();
        String title = "";
        String group = "";
        for (String raw : text.split("\\R")) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.startsWith("#EXTINF:")) {
                int separator = metadataComma(line);
                title = separator >= 0 ? line.substring(separator + 1).trim() : "";
                Matcher match = GROUP.matcher(separator < 0 ? line : line.substring(0, separator));
                group = match.find() ? match.group(1) : "";
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring("#EXTGRP:".length()).trim();
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                String url = resolve(base, line);
                if (url != null) unique.putIfAbsent(url, new MediaEntry(title, url, group));
                title = "";
                group = "";
                if (unique.size() >= 3000) break;
            }
        }
        return new ArrayList<>(unique.values());
    }

    static List<MediaEntry> episodes(String base, String title, String group, String file) {
        Map<String, MediaEntry> unique = new LinkedHashMap<>();
        for (String line : file.split("\\$\\$\\$")) {
            for (String episode : line.split("#(?=[^#]*\\$https?://)")) {
                int delimiter = episode.indexOf('$');
                String url = resolve(base, delimiter >= 0 ? episode.substring(delimiter + 1) : episode);
                if (url != null) {
                    String name = delimiter < 0 ? title : title + " · " + episode.substring(0, delimiter);
                    unique.putIfAbsent(url, new MediaEntry(name, url, group));
                }
            }
        }
        return new ArrayList<>(unique.values());
    }

    private static int metadataComma(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char character = line.charAt(i);
            if (character == '"') quoted = !quoted;
            if (character == ',' && !quoted) return i;
        }
        return -1;
    }

    static boolean isMedia(String url) {
        String path = URI.create(url).getPath().toLowerCase(Locale.ROOT);
        return path.matches(".*\\.(mp4|m4v|mkv|ts|m3u8|mpd|mov|webm|mp3|aac|ogg|flac|wav)$");
    }

    static boolean mayBePlaylist(String url) {
        String path = URI.create(url).getPath().toLowerCase(Locale.ROOT);
        return path.endsWith(".m3u") || path.endsWith(".m3u8");
    }
}
