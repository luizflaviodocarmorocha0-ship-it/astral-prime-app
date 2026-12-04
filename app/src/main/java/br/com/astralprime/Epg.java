package br.com.astralprime;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Programação dos canais (EPG curto do Xtream via /api/info?tipo=live). Títulos e descrições vêm em
 * base64; horários usam os timestamps Unix quando presentes. Carregamento sob demanda, com cache de
 * 10 min e fila LIFO: as linhas visíveis agora carregam primeiro.
 */
public final class Epg {
    private Epg() { }

    public static final class Program {
        public final String title, description;
        public final long start, end; // ms
        Program(String title, String description, long start, long end) {
            this.title = title; this.description = description; this.start = start; this.end = end;
        }
        public boolean isNow(long t) { return start <= t && t < end; }
        public float progress(long t) {
            if (end <= start) return 0f;
            return Math.max(0f, Math.min(1f, (t - start) / (float) (end - start)));
        }
    }

    public interface Callback { void done(String channelId, List<Program> programs); }

    private static final long TTL = 10 * 60 * 1000L;
    private static final LruCache<String, Entry> cache = new LruCache<>(600);
    private static final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService pool;

    static {
        LinkedBlockingDeque<Runnable> q = new LinkedBlockingDeque<Runnable>() {
            @Override public boolean offer(Runnable r) { return super.offerFirst(r); }
        };
        pool = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS, q);
    }

    private static final class Entry {
        final List<Program> programs; final long at;
        Entry(List<Program> p, long at) { this.programs = p; this.at = at; }
    }

    /** Programação em cache (ou null se ainda não carregou / expirou). */
    public static List<Program> cached(String channelId) {
        Entry e = cache.get(channelId);
        if (e == null || System.currentTimeMillis() - e.at > TTL) return null;
        return e.programs;
    }

    /** Pede a programação; o callback roda na thread principal. */
    public static void load(String channelId, Callback cb) {
        List<Program> hit = cached(channelId);
        if (hit != null) { cb.done(channelId, hit); return; }
        if (inFlight.putIfAbsent(channelId, Boolean.TRUE) != null) {
            // Já em andamento: tenta de novo quando terminar (o cache atende).
            main.postDelayed(() -> { List<Program> p = cached(channelId); if (p != null) cb.done(channelId, p); }, 1500);
            return;
        }
        pool.execute(() -> {
            List<Program> list;
            try { list = parse(Api.info("live", channelId)); }
            catch (Exception e) { list = Collections.emptyList(); }
            cache.put(channelId, new Entry(list, System.currentTimeMillis()));
            inFlight.remove(channelId);
            final List<Program> out = list;
            main.post(() -> cb.done(channelId, out));
        });
    }

    static List<Program> parse(JSONObject j) {
        List<Program> out = new ArrayList<>();
        JSONArray arr = j == null ? null : j.optJSONArray("epg_listings");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long start = seconds(o.optString("start_timestamp", ""));
            long end = seconds(o.optString("stop_timestamp", o.optString("end_timestamp", "")));
            if (start <= 0) start = date(o.optString("start", ""));
            if (end <= 0) end = date(o.optString("end", o.optString("stop", "")));
            if (start <= 0 || end <= start) continue;
            String title = b64(o.optString("title", ""));
            if (title.isEmpty()) title = "Programação";
            out.add(new Program(title, b64(o.optString("description", "")), start, end));
        }
        Collections.sort(out, (a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    private static long seconds(String s) {
        try {
            long v = Long.parseLong(s.trim());
            return v > 100000000000L ? v : v * 1000L;
        } catch (Exception e) { return 0; }
    }

    private static long date(String s) {
        if (s == null || s.length() < 16) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
            Date d = f.parse(s.length() >= 19 ? s.substring(0, 19) : s + ":00");
            return d == null ? 0 : d.getTime();
        } catch (Exception e) { return 0; }
    }

    /** Decodifica base64 quando o texto realmente é base64; senão devolve como veio. */
    static String b64(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.isEmpty()) return "";
        if (t.matches("^[A-Za-z0-9+/=\\s]+$") && t.length() % 4 == 0) {
            try {
                String d = new String(Base64.decode(t, Base64.DEFAULT), StandardCharsets.UTF_8).trim();
                if (!d.isEmpty() && !d.contains("�") && !d.matches("(?s).*[\\x00-\\x08\\x0E-\\x1F].*")) return d;
            } catch (Exception ignore) { }
        }
        return t;
    }

    public static Program now(List<Program> list, long t) {
        if (list == null) return null;
        for (Program p : list) if (p.isNow(t)) return p;
        return null;
    }

    public static Program next(List<Program> list, long t) {
        if (list == null) return null;
        for (Program p : list) if (p.start >= t) return p;
        return null;
    }

    public static String hhmm(long ms) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(ms));
    }
}
