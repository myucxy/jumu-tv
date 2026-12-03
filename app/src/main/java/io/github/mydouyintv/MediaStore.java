package io.github.mydouyintv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class MediaStore {
    static final String SOURCES = "sources";
    static final String FAVORITES = "favorites";
    static final String HISTORY = "history";
    private static final int MAX_ENTRIES = 100;

    private final SharedPreferences preferences;

    MediaStore(Context context) {
        preferences = context.getSharedPreferences("media_library", Context.MODE_PRIVATE);
    }

    List<MediaEntry> entries(String key) {
        List<MediaEntry> results = new ArrayList<>();
        try {
            JSONArray data = new JSONArray(preferences.getString(key, "[]"));
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item != null) results.add(MediaEntry.fromJson(item));
            }
        } catch (JSONException ignored) {
            // Keep entries decoded before the invalid item.
        }
        return results;
    }

    void save(String key, MediaEntry entry) {
        List<MediaEntry> results = entries(key);
        results.removeIf(item -> item.url().equals(entry.url()));
        results.add(0, entry);
        int firstExcluded = Math.min(MAX_ENTRIES, results.size());
        if (HISTORY.equals(key) && firstExcluded < results.size()) {
            SharedPreferences.Editor update = preferences.edit();
            for (MediaEntry expired : results.subList(firstExcluded, results.size())) {
                update.remove("position:" + expired.url());
            }
            update.apply();
        }
        write(key, results.subList(0, firstExcluded));
    }

    void remove(String key, MediaEntry entry) {
        List<MediaEntry> results = entries(key);
        results.removeIf(item -> item.url().equals(entry.url()));
        write(key, results);
        if (HISTORY.equals(key)) preferences.edit().remove("position:" + entry.url()).apply();
    }

    boolean isFavorite(MediaEntry entry) {
        return entries(FAVORITES).stream().anyMatch(item -> item.url().equals(entry.url()));
    }

    long position(MediaEntry entry) {
        return preferences.getLong("position:" + entry.url(), 0);
    }

    void savePosition(MediaEntry entry, long position) {
        preferences.edit().putLong("position:" + entry.url(), position).apply();
    }

    private void write(String key, List<MediaEntry> entries) {
        JSONArray data = new JSONArray();
        for (MediaEntry item : entries) {
            try {
                data.put(item.toJson());
            } catch (JSONException malformed) {
                throw new IllegalArgumentException("Invalid library entry", malformed);
            }
        }
        preferences.edit().putString(key, data.toString()).apply();
    }
}
