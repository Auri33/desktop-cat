package dev.desktopcat;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

final class Updates {
    private static final String APK = "desktop-cat-android.apk";
    private static final long LIMIT = 25L*1024*1024;
    private static boolean busy;
    private final MainActivity activity;

    Updates(MainActivity activity) { this.activity = activity; }

    static boolean configured() {
        return ReleaseConfig.REPO.matches("[A-Za-z0-9-]+/[A-Za-z0-9_.-]+");
    }

    String versionSuffix() {
        try {
            String version = activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
            return version == null ? "" : " · v" + version;
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            return "";
        }
    }

    void check(boolean manual) {
        if (!configured() || busy) return;
        busy = true;
        new Thread(() -> {
            String tag = null;
            boolean failed = false;
            try {
                tag = fetch();
            } catch (Exception e) {
                failed = true;
            }
            final String version = tag;
            final boolean error = failed;
            activity.runOnUiThread(() -> {
                busy = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (version != null) {
                    new AlertDialog.Builder(activity).setTitle(activity.getString(R.string.version_available,version))
                        .setMessage(activity.getString(R.string.update_downloaded))
                        .setNegativeButton(activity.getString(R.string.later),null)
                        .setPositiveButton(activity.getString(R.string.install),(dialog,which) -> install()).show();
                } else if (manual) {
                    Toast.makeText(activity,error ? activity.getString(R.string.update_failed) : activity.getString(R.string.up_to_date),
                        Toast.LENGTH_SHORT).show();
                }
            });
        },"desktop-cat-update").start();
    }

    private String fetch() throws Exception {
        PackageInfo installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);
        String repo = ReleaseConfig.REPO;
        HttpsURLConnection api = connect("https://api.github.com/repos/"+repo+"/releases/latest");
        api.setRequestProperty("Accept","application/vnd.github+json");
        JSONObject release;
        try (InputStream input = api.getInputStream()) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int count;
            while ((count = input.read(chunk)) != -1) {
                if (buffer.size()+count > 1024*1024) throw new IOException("Release metadata too large");
                buffer.write(chunk,0,count);
            }
            release = new JSONObject(new String(buffer.toByteArray(),StandardCharsets.UTF_8));
        } finally {
            api.disconnect();
        }
        String tag = release.getString("tag_name");
        if (!tag.matches("v[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}")) return null;
        if (versionCode(tag.substring(1)) <= versionCode(installed.versionName)) return null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i=0;i<assets.length();i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!APK.equals(asset.optString("name"))) continue;
            String address = "https://github.com/"+repo+"/releases/download/"+tag+"/"+APK;
            String digest = asset.optString("digest");
            long size = asset.optLong("size");
            if (!address.equals(asset.optString("browser_download_url")) ||
                !digest.matches("sha256:[a-f0-9]{64}") || size <= 0 || size > LIMIT) {
                throw new IOException("Unexpected release asset");
            }
            File apk = new File(activity.getCacheDir(),APK);
            if (!matches(apk,size,digest)) download(address,apk,size,digest);
            PackageInfo incoming = activity.getPackageManager().getPackageArchiveInfo(apk.getPath(),0);
            if (incoming == null || !installed.packageName.equals(incoming.packageName)
                || !tag.substring(1).equals(incoming.versionName) || incoming.versionCode <= installed.versionCode) {
                throw new IOException("Unexpected APK package or version");
            }
            return tag;
        }
        throw new IOException("Release is missing the Android APK");
    }

    private static int versionCode(String version) {
        String[] parts = version.split("\\.");
        return Integer.parseInt(parts[0])*1000000+Integer.parseInt(parts[1])*1000+Integer.parseInt(parts[2]);
    }

    private static HttpsURLConnection connect(String address) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("User-Agent","DesktopCat-Android");
        return connection;
    }

    private static boolean matches(File file,long size,String digest) throws Exception {
        if (!file.isFile() || file.length() != size) return false;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] data = new byte[32768];
            int count;
            while ((count=in.read(data)) != -1) sha.update(data,0,count);
        }
        StringBuilder actual = new StringBuilder("sha256:");
        for (byte value : sha.digest()) actual.append(String.format(Locale.ROOT,"%02x",value & 255));
        return digest.contentEquals(actual);
    }

    private static void download(String address,File apk,long size,String digest) throws Exception {
        HttpsURLConnection connection = connect(address);
        File part = File.createTempFile("update-",".tmp",apk.getParentFile());
        try {
            try (InputStream in = connection.getInputStream();FileOutputStream out = new FileOutputStream(part)) {
                byte[] data = new byte[32768];
                long total=0;
                int count;
                while ((count=in.read(data)) != -1) {
                    total+=count;
                    if (total>size) throw new IOException("Unexpected APK size");
                    out.write(data,0,count);
                }
            }
            if (!matches(part,size,digest) || !part.renameTo(apk)) throw new IOException("APK verification failed");
        } finally {
            connection.disconnect();
            part.delete();
        }
    }

    private void install() {
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:"+activity.getPackageName())));
            Toast.makeText(activity,activity.getString(R.string.allow_install_hint),Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.parse("content://"+activity.getPackageName()+".update/"+APK),
            "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(activity,activity.getString(R.string.no_installer),Toast.LENGTH_SHORT).show();
        }
    }
}
