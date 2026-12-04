package br.com.astralprime;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Carregador de imagens leve (sem bibliotecas): cache em memória, redução de resolução na
 * decodificação (RGB_565) e fila LIFO — o que está na tela agora carrega primeiro ao rolar rápido.
 */
public final class ImageLoader {

    private static final LruCache<String, Bitmap> cache;
    private static final ExecutorService pool;
    private static final Handler main = new Handler(Looper.getMainLooper());

    static {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024);
        cache = new LruCache<String, Bitmap>(maxKb / 6) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
        };
        LinkedBlockingDeque<Runnable> q = new LinkedBlockingDeque<Runnable>() {
            @Override public boolean offer(Runnable r) { return super.offerFirst(r); }
        };
        pool = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, q);
    }

    private ImageLoader() { }

    public static void load(ImageView view, String rawUrl, int targetW, int placeholder) {
        load(view, rawUrl, targetW, placeholder, false);
    }

    public static void load(ImageView view, String rawUrl, int targetW, int placeholder, boolean alpha) {
        final String url = rawUrl != null && rawUrl.startsWith(ASSET) ? rawUrl : Api.abs(rawUrl);
        final android.content.res.AssetManager assets = view.getContext().getAssets();
        view.setTag(R.id.img_url, url);
        if (url == null) { view.setImageResource(placeholder); return; }
        Bitmap hit = cache.get(url);
        if (hit != null) { view.setImageBitmap(hit); return; }
        view.setImageResource(placeholder);
        pool.execute(() -> {
            if (!url.equals(view.getTag(R.id.img_url))) return; // a célula já foi reciclada
            Bitmap b = url.startsWith(ASSET) ? asset(assets, url.substring(ASSET.length()), targetW) : fetch(url, targetW, alpha);
            if (b == null) return;
            cache.put(url, b);
            main.post(() -> { if (url.equals(view.getTag(R.id.img_url))) view.setImageBitmap(b); });
        });
    }

    /** Prefixo dos logos embutidos no APK (assets/), carregados sem rede. */
    public static final String ASSET = "asset://";

    private static Bitmap asset(android.content.res.AssetManager am, String path, int targetW) {
        try (InputStream in = am.open(path)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap fetch(String url, int targetW, boolean alpha) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Api.UA);
            if (url.startsWith(Api.BASE) && Api.cookie() != null) c.setRequestProperty("Cookie", Api.cookie());
            if (c.getResponseCode() != 200) return null;
            byte[] data;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 6 * 1024 * 1024) return null;
                }
                data = bo.toByteArray();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= targetW) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            // Logos de canal têm transparência (ARGB); pôsteres usam RGB_565 (metade da memória).
            o2.inPreferredConfig = alpha ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
