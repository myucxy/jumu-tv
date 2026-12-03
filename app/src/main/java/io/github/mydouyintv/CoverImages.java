package io.github.mydouyintv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class CoverImages implements AutoCloseable {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final String RENREN_IMAGE_HOST = "img.bwcgee.cn";
    private static final String RENREN_REFERER = "https://mh.yichengwlkj.com/";
    private static final String RENREN_IMAGE_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(3, 3, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(48), new ThreadPoolExecutor.DiscardOldestPolicy());
    private final LruCache<String, Bitmap> images = new LruCache<>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };

    void bind(ImageView view, String rawUrl) {
        if (view.getTag() instanceof FutureTask<?> previous) {
            previous.cancel(true);
            workers.remove(previous);
        }
        view.setTag(null);
        view.setImageDrawable(null);
        view.setVisibility(ImageView.INVISIBLE);
        String url = coverUrl(rawUrl);
        if (url == null) return;

        Bitmap cached = images.get(url);
        if (cached != null) {
            show(view, cached);
            return;
        }
        FutureTask<Bitmap> request = new FutureTask<>(() -> download(url)) {
            @Override protected void done() {
                if (isCancelled()) return;
                try {
                    Bitmap bitmap = get();
                    if (bitmap == null) return;
                    images.put(url, bitmap);
                    view.post(() -> {
                        if (view.getTag() == this) show(view, bitmap);
                    });
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // Leave the card's artwork placeholder in view.
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        view.setTag(request);
        workers.execute(request);
    }

    private static void show(ImageView view, Bitmap bitmap) {
        view.setImageBitmap(bitmap);
        view.setVisibility(ImageView.VISIBLE);
    }

    private static String coverUrl(String value) {
        if (value == null) return null;
        if (value.startsWith("//")) value = "https:" + value;
        else if (value.startsWith("http://")) value = "https://" + value.substring(7);
        String url = FeedParser.resolve(null, value);
        return url != null && url.startsWith("https://") ? url : null;
    }

    private static Bitmap download(String address) throws IOException {
        for (int redirect = 0; redirect < 4; redirect++) {
            URL url = new URL(address);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4500);
            connection.setReadTimeout(4500);
            boolean renren = RENREN_IMAGE_HOST.equalsIgnoreCase(url.getHost());
            connection.setRequestProperty("User-Agent", renren ? RENREN_IMAGE_AGENT : Bilibili.USER_AGENT);
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/*,*/*;q=0.5");
            if (renren) {
                connection.setRequestProperty("Referer", RENREN_REFERER);
            } else if (url.getHost().endsWith(".hdslb.com") || url.getHost().endsWith(".biliimg.com")) {
                connection.setRequestProperty("Referer", Bilibili.REFERER);
            }
            try {
                int code = connection.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = connection.getHeaderField("Location");
                    address = next == null ? null : coverUrl(FeedParser.resolve(address, next));
                    if (address == null) return null;
                    continue;
                }
                if (code != 200 || connection.getContentLength() > MAX_BYTES) return null;
                try (InputStream stream = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] chunk = new byte[8192];
                    int count;
                    while ((count = stream.read(chunk)) >= 0) {
                        if (Thread.currentThread().isInterrupted() || output.size() + count > MAX_BYTES) return null;
                        output.write(chunk, 0, count);
                    }
                    return decode(output.toByteArray());
                }
            } finally {
                connection.disconnect();
            }
        }
        return null;
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 12000 || options.outHeight > 12000) return null;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 760) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    @Override public void close() {
        workers.shutdownNow();
        images.evictAll();
    }
}
