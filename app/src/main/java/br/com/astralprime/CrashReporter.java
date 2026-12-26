package br.com.astralprime;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Diagnóstico de falhas sem serviço de terceiros: grava cada crash (e, no Android 11+, ANR, falta de
 * memória e crash nativo) em arquivo e envia na próxima abertura para /api/app/crash.
 * Nunca envia usuário, senha, cookie ou URLs com parâmetros: só aparelho, versão, memória, tela e a
 * pilha de chamadas higienizada. A identificação é um código aleatório desta instalação.
 */
public final class CrashReporter {
    private CrashReporter() { }

    private static final String ENDPOINT = Api.BASE + "/api/app/crash";
    private static final String DIR = "crash-reports";
    private static final int MAX_FILES = 10;
    private static final int MAX_TRACE = 12000;

    private static volatile String screen = "inicio";
    private static volatile String activity = "";
    private static Context app;

    /** Chamado uma vez no Application.onCreate. */
    public static void install(Application application) {
        app = application.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try { save(base("crash").put("thread", thread.getName()).put("trace", trace(error))); }
            catch (Throwable ignored) { /* nunca atrapalhar o encerramento */ }
            if (previous != null) previous.uncaughtException(thread, error);
            else { Process.killProcess(Process.myPid()); System.exit(10); }
        });
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { activity = a.getClass().getSimpleName(); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
        // Envia o que ficou pendente sem disputar a rede com a abertura do app.
        new Handler(Looper.getMainLooper()).postDelayed(() -> new Thread(CrashReporter::flush, "crash-upload").start(), 8000);
    }

    /** Seção atual da Home (Início, Canais, Filmes...), para saber onde o app estava. */
    public static void screen(String name) { if (name != null) screen = name.length() > 40 ? name.substring(0, 40) : name; }

    // ------------------------------------------------------------------ montagem

    private static JSONObject base(String kind) throws Exception {
        JSONObject o = new JSONObject();
        o.put("kind", kind);
        o.put("at", System.currentTimeMillis());
        o.put("install", installId());
        try {
            PackageInfo p = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            o.put("version", p.versionName);
            o.put("versionCode", Build.VERSION.SDK_INT >= 28 ? (int) p.getLongVersionCode() : p.versionCode);
        } catch (Exception ignored) { }
        o.put("sdk", Build.VERSION.SDK_INT);
        o.put("device", clip((Build.MANUFACTURER + " " + Build.MODEL).trim(), 80));
        o.put("abi", Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
        ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            o.put("memClass", am.getMemoryClass());
            o.put("largeMemClass", am.getLargeMemoryClass());
            o.put("lowRam", am.isLowRamDevice());
            o.put("totalMemMb", mi.totalMem / (1024 * 1024));
            o.put("availMemMb", mi.availMem / (1024 * 1024));
        }
        Runtime rt = Runtime.getRuntime();
        o.put("heapUsedMb", (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024));
        o.put("heapMaxMb", rt.maxMemory() / (1024 * 1024));
        o.put("screen", screen);
        o.put("activity", activity);
        return o;
    }

    private static String trace(Throwable error) {
        StringWriter w = new StringWriter();
        error.printStackTrace(new PrintWriter(w));
        return clip(sanitize(w.toString()), MAX_TRACE);
    }

    /** Remove tudo que possa identificar a conta ou a origem do vídeo. */
    static String sanitize(String s) {
        if (s == null) return "";
        return s
                .replaceAll("(?i)(https?://[^/\\s\"']+)[^\\s\"']*", "$1/…")
                .replaceAll("(?i)(user(name)?|usuario|pass(word)?|senha|token|cookie|session|auth)[=:]\\s*[^\\s&,;\"']+", "$1=[removido]")
                .replaceAll("\\b[a-fA-F0-9]{24,}\\b", "[id]")
                .replaceAll("\\b[A-Za-z0-9+/_-]{40,}={0,2}", "[id]");
    }

    private static String clip(String s, int max) { return s == null ? "" : s.length() > max ? s.substring(0, max) : s; }

    private static String installId() {
        SharedPreferences sp = app.getSharedPreferences("astral_prime_diag", Context.MODE_PRIVATE);
        String id = sp.getString("install", null);
        if (id == null) { id = UUID.randomUUID().toString(); sp.edit().putString("install", id).apply(); }
        return id;
    }

    // ------------------------------------------------------------------ arquivos

    private static File dir() { File d = new File(app.getFilesDir(), DIR); if (!d.isDirectory()) d.mkdirs(); return d; }

    private static void save(JSONObject report) {
        try {
            File d = dir();
            File[] old = d.listFiles();
            if (old != null && old.length >= MAX_FILES) {
                Arrays.sort(old, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
                for (int i = 0; i <= old.length - MAX_FILES; i++) old[i].delete();
            }
            File f = new File(d, report.optString("kind") + "-" + System.currentTimeMillis() + ".json");
            try (FileOutputStream out = new FileOutputStream(f)) { out.write(report.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Exception ignored) { }
    }

    /** Saídas anormais registradas pelo sistema (Android 11+): ANR, falta de memória, crash nativo. */
    private static void collectExitReasons() {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            SharedPreferences sp = app.getSharedPreferences("astral_prime_diag", Context.MODE_PRIVATE);
            long seen = sp.getLong("exit_seen", 0), newest = seen;
            List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(app.getPackageName(), 0, 8);
            for (ApplicationExitInfo e : list) {
                if (e.getTimestamp() <= seen) continue;
                newest = Math.max(newest, e.getTimestamp());
                String kind;
                switch (e.getReason()) {
                    case ApplicationExitInfo.REASON_ANR: kind = "anr"; break;
                    case ApplicationExitInfo.REASON_LOW_MEMORY: kind = "low_memory"; break;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE: kind = "native_crash"; break;
                    case ApplicationExitInfo.REASON_SIGNALED: kind = "signaled"; break;
                    case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: kind = "excessive_resources"; break;
                    default: continue; // crash Java já é gravado pelo handler; saídas normais não interessam
                }
                JSONObject o = base(kind);
                o.put("at", e.getTimestamp());
                o.put("screen", "desconhecida");
                o.put("activity", "");
                o.put("exitPssMb", e.getPss() / 1024);
                o.put("exitRssMb", e.getRss() / 1024);
                o.put("description", clip(sanitize(String.valueOf(e.getDescription())), 300));
                if (e.getReason() == ApplicationExitInfo.REASON_ANR) {
                    try (InputStream in = e.getTraceInputStream()) {
                        if (in != null) o.put("trace", clip(sanitize(read(in, MAX_TRACE * 2)), MAX_TRACE));
                    } catch (Exception ignored) { }
                }
                save(o);
            }
            if (newest > seen) sp.edit().putLong("exit_seen", newest).apply();
        } catch (Exception ignored) { }
    }

    private static String read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0 && out.size() < max) out.write(b, 0, Math.min(n, max - out.size()));
        return out.toString("UTF-8");
    }

    // ------------------------------------------------------------------ envio

    private static void flush() {
        collectExitReasons();
        File[] files = dir().listFiles();
        if (files == null) return;
        Arrays.sort(files, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        for (File f : files) {
            try {
                String body;
                try (InputStream in = new FileInputStream(f)) { body = read(in, 64 * 1024); }
                int status = post(body);
                // 2xx: entregue. 4xx: relatório recusado (formato) — não adianta repetir.
                if (status >= 200 && status < 500 && status != 429 && status != 404) f.delete();
                else if (status == 0 || status >= 500 || status == 429 || status == 404) break; // tenta na próxima abertura
            } catch (Exception e) { f.delete(); }
        }
    }

    private static int post(String body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Origin", Api.BASE);
            c.setRequestProperty("User-Agent", Api.UA);
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
            return c.getResponseCode();
        } catch (Exception e) {
            return 0;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Quantidade de relatórios guardados aguardando envio (para a tela de diagnóstico). */
    public static int pending() { File[] f = app == null ? null : dir().listFiles(); return f == null ? 0 : f.length; }

}
