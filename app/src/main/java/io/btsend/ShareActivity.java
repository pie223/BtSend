package io.btsend;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Receives any file from the share menu, copies it into the app's cache,
 * and hands it straight to the system Bluetooth app with an explicit intent.
 * An explicit intent skips the file-type list that normally hides
 * Bluetooth from the share menu. The file keeps its real name.
 */
public class ShareActivity extends Activity {

    private static final long MAX_AGE_MS = 24L * 60 * 60 * 1000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final ArrayList<Uri> sources = collectUris(getIntent());
        if (sources.isEmpty()) {
            toast(R.string.no_file);
            finish();
            return;
        }

        final ComponentName bluetooth = findBluetoothActivity();
        if (bluetooth == null) {
            toast(R.string.no_bt);
            finish();
            return;
        }

        // The "renamed" share entry adds .xml/.txt/.zip for phones that check names.
        ComponentName self = getIntent().getComponent();
        final boolean renamed = self != null && self.getClassName().endsWith("Renamed");

        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                final ArrayList<File> copies = copyToCache(sources, renamed);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (copies.isEmpty()) {
                            toast(R.string.failed);
                        } else {
                            sendToBluetooth(bluetooth, copies);
                        }
                        finish();
                    }
                });
            }
        }).start();
    }

    @SuppressWarnings("deprecation")
    private static ArrayList<Uri> collectUris(Intent intent) {
        ArrayList<Uri> result = new ArrayList<>();
        if (intent == null) return result;
        String action = intent.getAction();
        try {
            if (Intent.ACTION_SEND.equals(action)) {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri != null) result.add(uri);
            } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (list != null) {
                    for (Uri u : list) if (u != null) result.add(u);
                }
            }
        } catch (RuntimeException ignored) {
            // Malformed extras: treat as nothing to send.
        }
        if (result.isEmpty() && intent.getClipData() != null) {
            ClipData clip = intent.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) result.add(u);
            }
        }
        return result;
    }

    /** Finds the system Bluetooth share screen (name differs on some phones). */
    private ComponentName findBluetoothActivity() {
        PackageManager pm = getPackageManager();
        Intent probe = new Intent(Intent.ACTION_SEND);
        probe.setType("image/*");
        List<ResolveInfo> handlers = pm.queryIntentActivities(probe, 0);
        for (ResolveInfo info : handlers) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            if (pkg.toLowerCase(Locale.ROOT).contains("bluetooth")) {
                return new ComponentName(pkg, info.activityInfo.name);
            }
        }
        // Fallback: the standard Android Bluetooth app.
        ComponentName std = new ComponentName("com.android.bluetooth",
                "com.android.bluetooth.opp.BluetoothOppLauncherActivity");
        Intent test = new Intent(Intent.ACTION_SEND).setComponent(std);
        if (pm.resolveActivity(test, 0) != null) return std;
        return null;
    }

    private ArrayList<File> copyToCache(List<Uri> sources, boolean renamed) {
        File base = new File(getCacheDir(), FilesProvider.DIR);
        deleteOld(base);
        File batch = new File(base, String.valueOf(System.currentTimeMillis()));

        ArrayList<File> out = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            Uri src = sources.get(i);
            String name = sanitize(displayName(src), i);
            if (renamed) name = name + FilesProvider.safeSuffixFor(name);
            File dir = new File(batch, String.valueOf(i));
            if (!dir.mkdirs() && !dir.isDirectory()) continue;
            File target = new File(dir, name);
            InputStream in = null;
            OutputStream os = null;
            try {
                in = getContentResolver().openInputStream(src);
                if (in == null) continue;
                os = new FileOutputStream(target);
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
                os.flush();
                FilesProvider.uriFor(this, target); // validates the path
                out.add(target);
            } catch (Exception e) {
                target.delete();
            } finally {
                closeQuietly(in);
                closeQuietly(os);
            }
        }
        return out;
    }

    private void sendToBluetooth(ComponentName bluetooth, ArrayList<File> copies) {
        ArrayList<Uri> files = new ArrayList<>();
        String type = null;
        for (File f : copies) {
            try {
                files.add(FilesProvider.uriFor(this, f));
            } catch (Exception e) {
                continue;
            }
            String t = FilesProvider.sendTypeForName(f.getName());
            if (type == null) type = t;
            else if (!type.equals(t)) type = "application/zip";
        }
        if (files.isEmpty()) {
            toast(R.string.failed);
            return;
        }
        Intent send;
        if (files.size() == 1) {
            send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_STREAM, files.get(0));
        } else {
            send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
        }
        send.setType(type);
        ClipData clip = ClipData.newRawUri("", files.get(0));
        for (int i = 1; i < files.size(); i++) clip.addItem(new ClipData.Item(files.get(i)));
        send.setClipData(clip);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setComponent(bluetooth);
        try {
            startActivity(send);
        } catch (Exception e) {
            toast(R.string.no_bt);
        }
    }

    private String displayName(Uri uri) {
        if ("content".equals(uri.getScheme())) {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri,
                        new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) {
                        String name = c.getString(idx);
                        if (name != null && !name.isEmpty()) return name;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }
        return uri.getLastPathSegment();
    }

    private static String sanitize(String name, int index) {
        if (name != null) {
            int slash = name.lastIndexOf('/');
            if (slash >= 0) name = name.substring(slash + 1);
            name = name.replaceAll("[\\\\:*?\"<>|\\x00-\\x1f]", "_").trim();
        }
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "file" + (index + 1);
        }
        return name;
    }

    private static void deleteOld(File base) {
        File[] batches = base.listFiles();
        if (batches == null) return;
        long now = System.currentTimeMillis();
        for (File b : batches) {
            if (now - b.lastModified() > MAX_AGE_MS) deleteRecursive(b);
        }
    }

    private static void deleteRecursive(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursive(c);
        f.delete();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Exception ignored) { }
    }

    private void toast(int res) {
        Toast.makeText(getApplicationContext(), res, Toast.LENGTH_LONG).show();
    }
}
