package br.com.astralprime;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carregador de imagens leve (sem bibliotecas): memória, disco e rede, nessa ordem, com a imagem já reduzida ao
 * tamanho da tela. O pedido mais novo passa à frente: ao rolar rápido, aparece primeiro o que está na tela.
 */
final class ImageLoader {
    private ImageLoader() { }

    /** Prefixo dos logos embutidos no app (assets/), que não usam a rede. */
    static final String ASSET = "asset://";

    interface ArtworkLoaded { void accept(Bitmap bitmap); }

    private static final int MAX_DOWNLOAD = 6 * 1024 * 1024;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>((int) Math.min(24 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 8)) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return Math.max(1, bitmap.getByteCount() / 1024); }
    };
    /** Logos embutidos e imagens já guardadas não esperam as que ainda vêm da internet. */
    private static final ExecutorService files = newestFirst(2), network = newestFirst(4);

    private static ExecutorService newestFirst(int threads) {
        return new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>(350) {
            @Override public boolean offer(Runnable task) { return super.offerFirst(task); }
        }, new ThreadPoolExecutor.DiscardPolicy());
    }

    static void load(ImageView view, String url, int width, int placeholder) { load(view, url, width, placeholder, false); }

    static void load(ImageView view, String url, int width, int placeholder, boolean alpha) { load(view, url, width, placeholder, alpha, null); }

    static void load(ImageView view, String url, int width, int placeholder, boolean alpha, ArtworkLoaded callback) {
        load(view, url, null, width, placeholder, alpha, callback);
    }

    /** `fallback` entra se a primeira falhar; se nada abrir, roda a ação guardada em R.id.img_failed. */
    static void load(ImageView view, String url, String fallback, int width, int placeholder, boolean alpha, ArtworkLoaded callback) {
        String first = url == null ? fallback : url, second = Objects.equals(first, fallback) ? null : fallback;
        Art art = new Art(view.getContext(), first, width, alpha);
        view.setTag(R.id.img_url, art.url);
        Bitmap known = art.url == null ? null : memory.get(art.key);
        if (known != null) { show(view, known, callback); return; }
        view.setImageResource(placeholder);
        if (art.url != null) read(art, view, bitmap -> main.post(() -> {
            if (!art.wantedBy(view)) return;
            if (bitmap != null) show(view, bitmap, callback);
            else if (second != null) load(view, second, null, width, placeholder, alpha, callback);
            else if (view.getTag(R.id.img_failed) instanceof Runnable) ((Runnable) view.getTag(R.id.img_failed)).run();
        }));
    }

    /** Aparelho primeiro, internet depois. Se a célula foi reciclada no meio do caminho, o pedido é largado. */
    private static void read(Art art, ImageView view, ArtworkLoaded done) {
        files.execute(() -> {
            if (!art.wantedBy(view)) return;
            Bitmap saved = art.saved();
            if (saved != null || art.embedded()) done.accept(saved);
            else network.execute(() -> { if (art.wantedBy(view)) done.accept(art.download()); });
        });
    }

    private static void show(ImageView view, Bitmap bitmap, ArtworkLoaded callback) {
        view.setImageBitmap(bitmap);
        if (callback != null) callback.accept(bitmap);
    }

    /** Adianta uma imagem que a próxima tela vai mostrar; `done` roda mesmo se ela falhar. */
    static void prefetch(Context context, String url, int width, boolean alpha, Runnable done) {
        Art art = new Art(context, url, width, alpha);
        if (art.url == null) done.run();
        else read(art, null, bitmap -> done.run());
    }

    /** Uma imagem no tamanho em que a tela a usa: o mesmo ao mostrar e ao adiantar. */
    private static final class Art {
        final Context context;
        final String url, key;
        final int width;
        final boolean alpha;

        Art(Context context, String rawUrl, int wanted, boolean alpha) {
            this.context = context.getApplicationContext();
            this.alpha = alpha;
            width = DevicePerformance.isEconomy(context) ? Math.min(wanted, 480) : wanted;
            url = rawUrl != null && rawUrl.startsWith(ASSET) ? rawUrl : tmdbSized(Api.abs(rawUrl), width);
            key = (Api.trustedSite(url) ? Api.user() : "public") + "|" + width + "|" + alpha + "|" + url;
        }

        boolean embedded() { return url.startsWith(ASSET); }

        /** Sem tela (imagem adiantada), o pedido vale até o fim. */
        boolean wantedBy(ImageView view) { return view == null || url.equals(view.getTag(R.id.img_url)); }

        /** Do app ou do aparelho, ou null. */
        Bitmap saved() {
            Bitmap bitmap = memory.get(key);
            if (bitmap != null) return bitmap;
            if (!embedded()) return keep(ImageFiles.read(ImageFiles.file(context, key)));
            try (InputStream in = context.getAssets().open(url.substring(ASSET.length()))) { return keep(BitmapFactory.decodeStream(in)); }
            catch (IOException missing) { return null; }
        }

        Bitmap download() {
            Bitmap bitmap = memory.get(key); // outra célula pode ter acabado de baixar a mesma imagem
            if (bitmap != null) return bitmap;
            bitmap = keep(decode(ImageLoader.download(url)));
            if (bitmap != null) ImageFiles.write(ImageFiles.file(context, key), bitmap, alpha, (DevicePerformance.isEconomy(context) ? 16L : 40L) * 1024 * 1024);
            return bitmap;
        }

        private Bitmap keep(Bitmap bitmap) {
            if (bitmap != null) memory.put(key, bitmap);
            return bitmap;
        }

        private Bitmap decode(byte[] data) {
            if (data == null) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            int sample = 1;
            while (options.outWidth / (sample * 2) >= width || options.outHeight / (sample * 2) >= width * 2) sample *= 2;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            // Logos têm transparência; as capas ocupam metade da memória sem ela.
            options.inPreferredConfig = alpha ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        }
    }

    private static final Pattern TMDB = Pattern.compile("^(https://image\\.tmdb\\.org/t/p/)(original|w(\\d+)(?:_and_h\\d+_[a-z0-9]+)?)/");

    /** Capa do TMDB no menor tamanho que ainda cobre a largura pedida: menos download e decodificação ao rolar. */
    static String tmdbSized(String url, int width) {
        if (url == null || width <= 0) return url;
        Matcher m = TMDB.matcher(url);
        if (!m.find()) return url;
        String size = width <= 342 ? "w342" : width <= 500 ? "w500" : width <= 780 ? "w780" : null;
        if (size == null) return url;
        boolean larger = "original".equals(m.group(2)) || (m.group(3) != null && Integer.parseInt(m.group(3)) > Integer.parseInt(size.substring(1)));
        return larger ? m.group(1) + size + "/" + url.substring(m.end()) : url;
    }

    private static byte[] download(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Api.UA);
            if (Api.trustedSite(url) && Api.cookie() != null) c.setRequestProperty("Cookie", Api.cookie());
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] part = new byte[16384];
                for (int n; (n = in.read(part)) > 0; ) {
                    out.write(part, 0, n);
                    if (out.size() > MAX_DOWNLOAD) return null;
                }
                return out.toByteArray();
            }
        } catch (IOException | RuntimeException error) { // endereço inválido na origem também cai aqui
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
