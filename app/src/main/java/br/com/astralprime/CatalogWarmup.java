package br.com.astralprime;

import android.content.Context;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Prepara os catálogos da sessão autenticada e as primeiras imagens da Home. */
final class CatalogWarmup {
    private static final int[] PERCENT = {0, 30, 60, 100};
    interface Progress { void update(int percent); }

    static boolean prepare(Context context, Progress progress) throws Api.ApiException, InterruptedException {
        Context app = context.getApplicationContext();
        boolean economy = DevicePerformance.isEconomy(app);
        ExecutorService workers = Executors.newFixedThreadPool(economy ? 1 : 2);
        CompletionService<Api.ApiException> completions = new ExecutorCompletionService<>(workers);
        List<Future<Api.ApiException>> loads = new ArrayList<>();
        int coversPerType = economy ? 5 : 8;
        CountDownLatch leadingArtwork = new CountDownLatch(2 * coversPerType);
        boolean finishInBackground = false;
        try {
            for (String type : new String[]{"movie", "series", "live"}) {
                loads.add(completions.submit(() -> {
                    try {
                        if ("live".equals(type)) {
                            Channels.Lineup lineup = Channels.load(app);
                            List<Channels.Channel> open = lineup.bucket("abertos");
                            for (int i = Math.min(open.size(), economy ? 3 : 5) - 1; i >= 0; i--)
                                ImageLoader.prefetch(app, Channels.asItem(app, open.get(i)).image,
                                        Rows.compactArtworkWidth(app, true), true, null);
                        } else {
                            Catalog.Section section = Catalog.load(type);
                            Catalog.markPlatforms(section);
                            List<Item> top = Catalog.top(section, 10);
                            int max = Math.min(top.size(), coversPerType);
                            for (int i = max - 1; i >= 0; i--)
                                ImageLoader.prefetch(app, top.get(i).image, Rows.compactArtworkWidth(app, false),
                                        false, leadingArtwork::countDown);
                            for (int i = max; i < coversPerType; i++) leadingArtwork.countDown();
                            section.searchNames();
                        }
                        return null;
                    } catch (Api.ApiException error) { return error; }
                }));
            }
            int ready = 0;
            Api.ApiException failure = null;
            long deadline = SystemClock.elapsedRealtime() + 5000L;
            for (int i = 0; i < loads.size(); i++) {
                long remaining = Math.max(0, deadline - SystemClock.elapsedRealtime());
                Future<Api.ApiException> complete = completions.poll(remaining, TimeUnit.MILLISECONDS);
                if (complete == null) {
                    finishInBackground = true;
                    return false;
                }
                Api.ApiException result;
                try { result = complete.get(); }
                catch (java.util.concurrent.ExecutionException error) {
                    result = new Api.ApiException(0, "Um catálogo ficou indisponível. Tente novamente.");
                }
                if (result == null) progress.update(PERCENT[++ready]);
                else if (result.code == 401 || result.code == 403) throw result;
                else if (failure == null || isRetryable(failure.code)) failure = result;
            }
            if (failure != null) {
                if (isRetryable(failure.code)) return false;
                throw failure;
            }
            leadingArtwork.await(Math.max(0, Math.min(400L, deadline - SystemClock.elapsedRealtime())), TimeUnit.MILLISECONDS);
            return true;
        } finally {
            if (finishInBackground) workers.shutdown();
            else {
                for (Future<?> load : loads) if (!load.isDone()) load.cancel(true);
                workers.shutdownNow();
            }
        }
    }

    static boolean isRetryable(int code) {
        return code == 0 || code == 408 || code == 429 || (code >= 500 && code <= 599);
    }

    private CatalogWarmup() { }
}
