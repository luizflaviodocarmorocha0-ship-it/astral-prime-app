package br.com.astralprime;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

final class CatalogWarmup {
    interface Progress { void update(int completed); }

    static void prepare(Context context, Progress progress) {
        Context app=context.getApplicationContext();
        ExecutorService workers=Executors.newFixedThreadPool(3);
        CountDownLatch finished=new CountDownLatch(3);
        AtomicInteger completed=new AtomicInteger();
        for (String type : new String[]{"live","movie","series"}) {
            workers.execute(() -> {
                long started=SystemClock.elapsedRealtime();
                try {
                    if ("live".equals(type)) Channels.load(app);
                    else {
                        Catalog.Section section=Catalog.load(type);
                        Catalog.markPlatforms(section);
                        for (Item item:Catalog.top(section,10)) ImageLoader.prefetch(app,item.image,260);
                    }
                    Log.d("AstralCatalog",type+" "+(SystemClock.elapsedRealtime()-started)+"ms");
                } catch (Api.ApiException error) {
                    Log.d("AstralCatalog",type+" indisponível ("+error.code+")");
                } finally {
                    progress.update(completed.incrementAndGet());
                    finished.countDown();
                }
            });
        }
        workers.shutdown();
        try { finished.await(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
