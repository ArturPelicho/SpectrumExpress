package pt.arturpelicho.spectrumexpress;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/** Procura a versão mais recente nas releases do GitHub, descarrega-a, confirma o SHA-256 e instala. */
final class Updater {
    static final String REPO = "ArturPelicho/SpectrumExpress";

    static final class Release { String version, notes, url, sha256; long size; }

    interface Progress { void at(int percent); }

    static Release latest() throws Exception {
        HttpURLConnection c = open("https://api.github.com/repos/" + REPO + "/releases/latest");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() == 404) throw new IOException("ainda não há versões publicadas");
            if (c.getResponseCode() != 200) throw new IOException("o GitHub respondeu " + c.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) { copy(in, b); }
            JSONObject o = new JSONObject(b.toString("UTF-8"));
            Release r = new Release();
            r.version = o.getString("tag_name");
            r.notes = o.optString("body", "");
            JSONArray a = o.getJSONArray("assets");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                if (!x.getString("name").endsWith(".apk")) continue;
                r.url = x.getString("browser_download_url");
                r.size = x.getLong("size");
                String d = x.optString("digest", "");
                r.sha256 = d.startsWith("sha256:") ? d.substring(7) : null;
            }
            if (r.url == null) throw new IOException("esta versão não traz APK");
            return r;
        } finally { c.disconnect(); }
    }

    static File download(Context ctx, Release r, Progress p) throws Exception {
        File f = new File(ctx.getCacheDir(), "update.apk");
        HttpURLConnection c = open(r.url);
        try {
            if (c.getResponseCode() != 200) throw new IOException("o download respondeu " + c.getResponseCode());
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] b = new byte[65536];
                long done = 0;
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    md.update(b, 0, n);
                    done += n;
                    if (r.size > 0) p.at((int) (done * 100 / r.size));
                }
            }
            StringBuilder h = new StringBuilder();
            for (byte x : md.digest()) h.append(String.format("%02x", x));
            if (r.sha256 != null && !r.sha256.equalsIgnoreCase(h.toString())) {
                f.delete();
                throw new IOException("o ficheiro chegou corrompido");
            }
            return f;
        } finally { c.disconnect(); }
    }

    static void install(Context ctx, File apk) throws IOException {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(ctx.getPackageName());
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("app", 0, apk.length())) {
                copy(in, out);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(ctx, id, new Intent(ctx, InstallReceiver.class), flags).getIntentSender());
        }
    }

    private static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "SpectrumExpress");
        return c;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }
}
