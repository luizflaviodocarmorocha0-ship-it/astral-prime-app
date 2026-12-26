package br.com.astralprime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Leva "onde parou" e Minha lista para o servidor e traz o que a pessoa viu na TV, no celular e no
 * computador. Tudo é chamado da tela (thread principal); a rede fica em uma única fila, na ordem.
 * Sem internet o aparelho continua com a própria lista e envia na próxima vez.
 */
final class LibrarySync {
    private static final ExecutorService NET = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String syncedUser, pushedKey;
    private static long syncedAt, pushedAt;
    private static int removals;
    private static boolean busy;

    private LibrarySync() { }

    /** Sincroniza se a última vez passou de maxAge; onChanged roda só quando algo visível mudou. */
    static void sync(Context context, long maxAge, Runnable onChanged) {
        final Context c = context.getApplicationContext();
        final String user = Api.user();
        if (user == null || busy) return;
        final long started = System.currentTimeMillis();
        if (user.equals(syncedUser) && Math.abs(started - syncedAt) < maxAge) return;
        final int before = removals;
        final JSONObject payload = Store.pending(c, started);
        busy = true;
        NET.execute(() -> {
            JSONObject answer = null;
            try { answer = Api.library(payload); } catch (Api.ApiException ignored) { }
            final JSONObject remote = answer;
            MAIN.post(() -> {
                busy = false;
                if (remote == null || before != removals || !user.equals(Api.user())) return;
                syncedUser = user;
                syncedAt = System.currentTimeMillis();
                if (Store.merge(c, remote, started) && onChanged != null) onChanged.run();
            });
        });
    }

    /** Ponto do filme/episódio: no máximo a cada 30 s, ou na hora ao pausar, trocar ou sair. */
    static void saveProgress(Context context, String key, boolean force) {
        long now = System.currentTimeMillis();
        if (!force && key.equals(pushedKey) && now - pushedAt < 30000) return;
        pushedKey = key;
        pushedAt = now;
        push("save", "history", Store.progressPayload(context, key), () -> Store.progressSynced(context, key, now));
    }

    static void saveFavorite(Context context, String key, JSONObject item, long now) {
        push("save", "favorite", item, () -> Store.favoriteSynced(context, key, now));
    }

    static void removeFavorite(JSONObject item) {
        removals++;
        push("remove", "favorite", item, null);
    }

    static void clearHistory() {
        removals++;
        push("clear", "history", null, null);
    }

    private static void push(String action, String kind, JSONObject item, Runnable done) {
        if (Api.user() == null || item == null && !"clear".equals(action)) return;
        final JSONObject payload = new JSONObject();
        try { payload.put("action", action).put("kind", kind).put("item", item); } catch (JSONException e) { return; }
        final String user = Api.user();
        NET.execute(() -> {
            if (!user.equals(Api.user())) return;
            try {
                Api.library(payload);
                if (done != null) MAIN.post(() -> { if (user.equals(Api.user())) done.run(); });
            } catch (Api.ApiException ignored) { /* Continua marcado como pendente e vai na próxima sincronização. */ }
        });
    }
}
