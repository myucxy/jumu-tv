package io.github.mydouyintv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class TvUpdater implements AutoCloseable {
    private static final String LAST_CHECK = "last_check";
    private static final long CHECK_INTERVAL = TimeUnit.HOURS.toMillis(24);
    private final Activity activity;
    private final int installRequest;
    private final SharedPreferences settings;
    private final PackageInfo installed;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ReleaseUpdates.Release available;
    private boolean checking;
    private AlertDialog checkDialog;
    private File pendingInstall;

    TvUpdater(Activity activity, int installRequest) {
        this.activity = activity;
        this.installRequest = installRequest;
        settings = activity.getSharedPreferences("release_updates", Context.MODE_PRIVATE);
        try {
            installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(), signatureFlags());
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    String menuTitle() { return available == null ? "检查更新" : "检查更新 · 有新版"; }

    void checkInBackground() {
        long elapsed = System.currentTimeMillis() - settings.getLong(LAST_CHECK, 0L);
        if (elapsed < 0 || elapsed >= CHECK_INTERVAL) startCheck();
    }

    void checkFromMenu() {
        checkDialog = new AlertDialog.Builder(activity).setTitle("检查更新")
                .setMessage("正在检查 GitHub Releases…").setNegativeButton("关闭", null).show();
        startCheck();
    }

    private void startCheck() {
        if (checking) return;
        checking = true;
        worker.execute(() -> {
            ReleaseUpdates.Release release = null;
            String error = null;
            try {
                release = ReleaseUpdates.latest(installed.versionName);
            } catch (IOException | JSONException failure) {
                error = "暂时无法检查更新，请确认电视能访问 GitHub 后重试。";
            }
            ReleaseUpdates.Release result = release;
            String message = error;
            activity.runOnUiThread(() -> finishCheck(result, message));
        });
    }

    private void finishCheck(ReleaseUpdates.Release result, String error) {
        checking = false;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (error == null) {
            available = result;
            settings.edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply();
        }
        if (checkDialog == null || !checkDialog.isShowing()) return;
        checkDialog.dismiss();
        checkDialog = null;
        if (error != null) showMessage("检查更新失败", error);
        else if (result == null) showMessage("暂无更新", "当前版本 " + installed.versionName + "，GitHub 上没有更新的正式版。");
        else showRelease(result);
    }

    private void showRelease(ReleaseUpdates.Release release) {
        String size = String.format(Locale.ROOT, "%.1f MB", release.bytes() / (1024f * 1024f));
        new AlertDialog.Builder(activity).setTitle("发现新版 " + release.tag())
                .setMessage("当前版本 " + installed.versionName + "\n下载大小 " + size)
                .setNegativeButton("稍后", null)
                .setPositiveButton("下载安装", (dialog, which) -> download(release)).show();
    }

    private void download(ReleaseUpdates.Release release) {
        AlertDialog progress = new AlertDialog.Builder(activity).setTitle("正在下载 " + release.tag())
                .setMessage("下载完成并通过校验后，将打开电视的安装确认界面。")
                .setNegativeButton("取消", null).show();
        Future<?> task = worker.submit(() -> {
            try {
                File apk = fetchVerified(release);
                activity.runOnUiThread(() -> {
                    if (!progress.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                    progress.dismiss();
                    install(apk);
                });
            } catch (IOException failure) {
                activity.runOnUiThread(() -> {
                    if (!progress.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                    progress.dismiss();
                    showMessage("更新未安装", failure.getMessage() != null && failure.getMessage().startsWith("APK")
                            ? failure.getMessage() : "无法下载更新，请检查电视网络或可用存储空间后重试。");
                });
            }
        });
        progress.setOnDismissListener(dialog -> task.cancel(true));
    }

    private File fetchVerified(ReleaseUpdates.Release release) throws IOException {
        File directory = new File(activity.getCacheDir(), "updates");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法创建更新目录");
        File partial = File.createTempFile("download-", ".apk", directory);
        File apk = new File(directory, "update.apk");
        try {
            ReleaseUpdates.download(release, partial);
            PackageInfo archive = activity.getPackageManager().getPackageArchiveInfo(partial.getAbsolutePath(), signatureFlags());
            if (archive == null || !installed.packageName.equals(archive.packageName)
                    || !release.version().equals(archive.versionName) || archive.versionCode <= installed.versionCode) {
                throw new IOException("APK 的应用标识或版本与本次更新不符。");
            }
            Signature[] current = signatures(installed);
            Signature[] proposed = signatures(archive);
            if (current.length == 0 || !new HashSet<>(Arrays.asList(current)).equals(new HashSet<>(Arrays.asList(proposed)))) {
                throw new IOException("APK 的签名与已安装版本不同。早期开发版需要先备份可导出的内容，再手动更换为 GitHub 正式版。");
            }
            if (!partial.renameTo(apk)) throw new IOException("无法保存已验证的更新");
            return apk;
        } finally {
            if (partial.exists()) partial.delete();
        }
    }

    private void install(File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity).setTitle("允许安装更新")
                    .setMessage("请在电视设置中允许聚幕 TV 安装应用，返回后即可继续。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("前往设置", (dialog, which) -> openInstallSettings(apk)).show();
            return;
        }
        openInstaller(apk);
    }

    private void openInstallSettings(File apk) {
        try {
            pendingInstall = apk;
            activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())), installRequest);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            pendingInstall = null;
            showMessage("无法打开安装权限", "请在电视系统设置中允许聚幕 TV 安装未知应用，然后重新下载安装。");
        }
    }

    void onInstallSettingsReturn() {
        File apk = pendingInstall;
        pendingInstall = null;
        if (apk == null) return;
        if (Build.VERSION.SDK_INT >= 26 && activity.getPackageManager().canRequestPackageInstalls()) openInstaller(apk);
        else Toast.makeText(activity, "聚幕 TV 尚未获准安装应用", Toast.LENGTH_SHORT).show();
    }

    private void openInstaller(File apk) {
        if (!apk.isFile()) {
            showMessage("安装包已清理", "请重新下载安装。");
            return;
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", apk);
        Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            showMessage("无法打开安装界面", "可从 GitHub Releases 下载 APK 后手动安装。");
        }
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("确定", null).show();
    }

    private static int signatureFlags() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    private static Signature[] signatures(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) return info.signingInfo.getApkContentsSigners();
        return info.signatures == null ? new Signature[0] : info.signatures;
    }

    @Override public void close() {
        worker.shutdownNow();
    }
}
