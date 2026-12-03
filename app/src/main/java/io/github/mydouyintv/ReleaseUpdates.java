package io.github.mydouyintv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReleaseUpdates {
    private static final String REPOSITORY = "myucxy/jumu-tv";
    private static final String LATEST = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private static final String RELEASE_DOWNLOAD = "https://github.com/" + REPOSITORY + "/releases/download/";
    private static final Pattern VERSION = Pattern.compile("(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})");
    private static final long MAX_APK_BYTES = 128L * 1024 * 1024;

    record Release(String tag, String version, long bytes, String sha256, String address) {}

    // Compare the release components numerically. A stable tag also supersedes the same -dev version.
    static boolean isNewer(String tag, String installed) {
        if (!tag.startsWith("v")) return false;
        int release = versionNumber(tag.substring(1));
        int separator = installed.indexOf('-');
        int current = versionNumber(separator < 0 ? installed : installed.substring(0, separator));
        return release >= 0 && current >= 0 && (release > current || release == current && separator >= 0);
    }

    private static int versionNumber(String version) {
        Matcher match = VERSION.matcher(version);
        if (!match.matches()) return -1;
        return Integer.parseInt(match.group(1)) * 1_000_000 + Integer.parseInt(match.group(2)) * 1_000
                + Integer.parseInt(match.group(3));
    }

    static Release latest(String installed) throws IOException, JSONException {
        HttpURLConnection connection = connect(new URL(LATEST));
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            int status = connection.getResponseCode();
            if (status == 404) return null;
            if (status != 200) throw new IOException("GitHub 更新服务暂不可用（HTTP " + status + "）");
            try (InputStream input = connection.getInputStream()) {
                return parseRelease(new JSONObject(SourceClient.readText(input)), installed);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Release parseRelease(JSONObject json, String installed) throws IOException, JSONException {
        String tag = json.getString("tag_name");
        if (json.optBoolean("draft") || json.optBoolean("prerelease") || !isNewer(tag, installed)) return null;
        String name = "JumuTV-" + tag + ".apk";
        String address = RELEASE_DOWNLOAD + tag + "/" + name;
        JSONArray assets = json.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!name.equals(asset.optString("name"))) continue;
            long bytes = asset.optLong("size", -1);
            String digest = asset.optString("digest").toLowerCase(Locale.ROOT);
            if (bytes > 0 && bytes <= MAX_APK_BYTES && digest.matches("sha256:[0-9a-f]{64}")
                    && address.equals(asset.optString("browser_download_url"))) {
                return new Release(tag, tag.substring(1), bytes, digest.substring(7), address);
            }
            break;
        }
        throw new IOException("新版缺少有效的 APK 或 SHA-256 校验信息");
    }

    static void download(Release release, File destination) throws IOException {
        URL url = new URL(release.address());
        for (int redirects = 0; redirects <= 4; redirects++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                    || (url.getPort() != -1 && url.getPort() != 443) || !isDownloadHost(url.getHost())) {
                throw new IOException("更新下载地址无效");
            }
            HttpURLConnection connection = connect(url);
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("GitHub 未提供更新下载地址");
                    url = new URL(url, location);
                    continue;
                }
                if (status != 200) throw new IOException("下载更新失败（HTTP " + status + "）");
                try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(destination)) {
                    verifyAndWrite(input, output, release);
                }
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("更新下载重定向次数过多");
    }

    private static boolean isDownloadHost(String host) {
        return "github.com".equalsIgnoreCase(host) || "release-assets.githubusercontent.com".equalsIgnoreCase(host)
                || "objects.githubusercontent.com".equalsIgnoreCase(host);
    }

    static void verifyAndWrite(InputStream input, FileOutputStream output, Release release) throws IOException {
        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IOException("无法计算 APK 的 SHA-256", unavailable);
        }
        long total = 0L;
        byte[] buffer = new byte[65536];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            total += length;
            if (total > release.bytes()) throw new IOException("下载的 APK 大小与发布信息不一致");
            sha256.update(buffer, 0, length);
            output.write(buffer, 0, length);
        }
        byte[] digest = sha256.digest();
        if (total != release.bytes() || !MessageDigest.isEqual(digest, decodeDigest(release.sha256()))) {
            throw new IOException("APK 完整性校验失败");
        }
    }

    private static byte[] decodeDigest(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private static HttpURLConnection connect(URL url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "JumuTV-Android");
        connection.setRequestProperty("Accept-Encoding", "identity");
        return connection;
    }
}
