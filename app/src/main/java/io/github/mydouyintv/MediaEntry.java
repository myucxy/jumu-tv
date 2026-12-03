package io.github.mydouyintv;

import org.json.JSONException;
import org.json.JSONObject;

record MediaEntry(String title, String url, String group, String mime) {
    MediaEntry(String title, String url, String group) {
        this(title, url, group, null);
    }

    MediaEntry {
        title = title == null || title.trim().isEmpty() ? url : title.trim();
        group = group == null ? "" : group.trim();
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("title", title).put("url", url).put("group", group).put("mime", mime);
    }

    static MediaEntry fromJson(JSONObject json) throws JSONException {
        return new MediaEntry(json.getString("title"), json.getString("url"), json.optString("group"), json.optString("mime", null));
    }
}
