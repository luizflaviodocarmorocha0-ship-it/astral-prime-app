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
    private static long lastTrim;
    private static final Handler main = new Handler(Looper.getMainLooper());

    static {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024);
        cache = new LruCache<String, Bitmap>(Math.min(24 * 1024, maxKb / 8)) {
            @Override protected int sizeOf(String k, Bitmap b) { return Math.max(1, b.getByteCount() / 1024); }
        };
        LinkedBlockingDeque<Runnable> q = new LinkedBlockingDeque<Runnable>(350) {
            @Override public boolean offer(Runnable r) { return super.offerFirst(r); }
        };
        pool = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS, q, new ThreadPoolExecutor.DiscardPolicy());
    }

    private ImageLoader() { }

    public static void load(ImageView view, String rawUrl, int targetW, int placeholder) {
        load(view, rawUrl, targetW, placeholder, false);
    }

    interface ArtworkLoaded { void accept(Bitmap bitmap); }

    public static void load(ImageView view,String rawUrl,int targetW,int placeholder,boolean alpha) {
        load(view,rawUrl,targetW,placeholder,alpha,null);
    }

    static void load(ImageView view, String rawUrl, int targetW, int placeholder, boolean alpha, ArtworkLoaded callback) {
        load(view, rawUrl, null, targetW, placeholder, alpha, callback);
    }

    private static final java.util.regex.Pattern TMDB = java.util.regex.Pattern.compile("^(https://image\\.tmdb\\.org/t/p/)(original|w(\\d+)(?:_and_h\\d+_[a-z0-9]+)?)/");

    /** Capa do TMDB no menor tamanho que ainda cobre a largura pedida: menos download e decodificação ao rolar. */
    static String tmdbSized(String url, int width) {
        if (url == null || width <= 0) return url;
        java.util.regex.Matcher m = TMDB.matcher(url);
        if (!m.find()) return url;
        String size = width <= 342 ? "w342" : width <= 500 ? "w500" : width <= 780 ? "w780" : null;
        if (size == null) return url;
        boolean larger = "original".equals(m.group(2)) || (m.group(3) != null && Integer.parseInt(m.group(3)) > Integer.parseInt(size.substring(1)));
        return larger ? m.group(1) + size + "/" + url.substring(m.end()) : url;
    }

    static void load(ImageView view, String rawUrl, String fallbackUrl, int targetW, int placeholder,
                     boolean alpha, ArtworkLoaded callback) {
        if (rawUrl == null) rawUrl = fallbackUrl;
        int decodeWidth = DevicePerformance.isEconomy(view.getContext()) ? Math.min(targetW, 480) : targetW;
        final String url = rawUrl != null && rawUrl.startsWith(ASSET) ? rawUrl : tmdbSized(Api.abs(rawUrl), decodeWidth);
        final android.content.res.AssetManager assets = view.getContext().getAssets();
        if (url != null && url.matches("asset://platforms/(crunchyroll|universal-plus)\\.png")) view.setColorFilter(0xFFF5F0FF);
        else view.clearColorFilter();
        view.setTag(R.id.img_url, url);
        if (url == null) { view.setImageResource(placeholder); return; }
        final String fallback = java.util.Objects.equals(rawUrl, fallbackUrl) ? null : fallbackUrl;
        final String key = cacheKey(url,decodeWidth,alpha);
        final android.content.Context context=view.getContext().getApplicationContext();
        Bitmap hit = cache.get(key);
        if (hit != null) { view.setImageBitmap(hit); if(callback!=null)callback.accept(hit); return; }
        view.setImageResource(placeholder);
        pool.execute(() -> {
            if (!url.equals(view.getTag(R.id.img_url))) return; // a célula já foi reciclada
            Bitmap b = url.startsWith(ASSET) ? asset(assets, url.substring(ASSET.length()), decodeWidth) : fetch(context,url, decodeWidth, alpha);
            if (b == null) {
                if (fallback != null) main.post(() -> {
                    if (url.equals(view.getTag(R.id.img_url))) load(view, fallback, targetW, placeholder, alpha, callback);
                });
                else main.post(() -> {
                    if (url.equals(view.getTag(R.id.img_url)) && view.getTag(R.id.img_failed) instanceof Runnable) ((Runnable) view.getTag(R.id.img_failed)).run();
                });
                return;
            }
            cache.put(key, b);
            main.post(() -> {
                if(url.equals(view.getTag(R.id.img_url))){
                    view.setImageBitmap(b);
                    if(callback!=null)callback.accept(b);
                }
            });
        });
    }

    /** Prefixo dos logos embutidos no APK (assets/), carregados sem rede. */
    public static final String ASSET = "asset://";

    private static Bitmap asset(android.content.res.AssetManager am, String path, int targetW) {
        try (InputStream in = am.open(path)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception t) {
            return null;
        }
    }

    private static String cacheKey(String url,int width,boolean alpha) {
        return (Api.trustedSite(url)?String.valueOf(Api.user()):"public")+"|"+width+"|"+alpha+"|"+url;
    }

    static void prefetch(android.content.Context context, String rawUrl, int targetWidth, boolean alpha, Runnable done) {
        String url = rawUrl != null && rawUrl.startsWith(ASSET) ? rawUrl : Api.abs(rawUrl);
        if (url == null) { if (done != null) done.run(); return; }
        int width = DevicePerformance.isEconomy(context) ? Math.min(targetWidth, 480) : targetWidth;
        String key = cacheKey(url, width, alpha);
        pool.execute(() -> {
            try {
                if (cache.get(key) != null || !key.equals(cacheKey(url, width, alpha))) return;
                Bitmap bitmap = url.startsWith(ASSET)
                        ? asset(context.getAssets(), url.substring(ASSET.length()), width)
                        : fetch(context, url, width, alpha);
                if (bitmap != null) cache.put(key, bitmap);
            } finally {
                if (done != null) done.run();
            }
        });
    }

    private static java.io.File cacheFile(android.content.Context context,String url,int width,boolean alpha) {
        try {
            java.io.File dir=new java.io.File(context.getCacheDir(),"tv-art-v1");
            if(!dir.isDirectory()&&!dir.mkdirs()) return null;
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(cacheKey(url,width,alpha).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder key=new StringBuilder();
            for(byte b:digest) key.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            return new java.io.File(dir,key.toString());
        } catch (Exception error) { return null; }
    }

    private static synchronized void cacheBitmap(java.io.File file,Bitmap bitmap,boolean alpha,long limit) {
        if(file==null || file.getParentFile().getUsableSpace()<limit*2) return;
        android.util.AtomicFile target=new android.util.AtomicFile(file);
        java.io.FileOutputStream out=null;
        try {
            out=target.startWrite();
            if(bitmap.compress(alpha?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,82,out)) target.finishWrite(out);
            else target.failWrite(out);
            long now = android.os.SystemClock.elapsedRealtime();
            if (lastTrim != 0 && now - lastTrim < 10000L) return;
            lastTrim = now;
            java.io.File[] cacheFiles=file.getParentFile().listFiles(f -> f.isFile() && f.getName().matches("[a-f0-9]{64}"));
            if(cacheFiles==null) return;
            java.util.Arrays.sort(cacheFiles,(a,b) -> Long.compare(a.lastModified(),b.lastModified()));
            long bytes=0;
            for(java.io.File item:cacheFiles) bytes+=item.length();
            for(java.io.File item:cacheFiles) {
                if(bytes<=limit) break;
                long length=item.length();
                if(item.delete()) bytes-=length;
            }
        } catch (Exception error) { if(out!=null) target.failWrite(out); }
    }

    private static Bitmap fetch(android.content.Context context,String url, int targetW, boolean alpha) {
        java.io.File cached=cacheFile(context,url,targetW,alpha);
        if(cached!=null && cached.isFile() && System.currentTimeMillis()-cached.lastModified()<7L*86400000L) {
            Bitmap hit=BitmapFactory.decodeFile(cached.getPath());
            if(hit!=null) return hit;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Api.UA);
            if (Api.trustedSite(url) && Api.cookie() != null) c.setRequestProperty("Cookie", Api.cookie());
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
            while (o.outWidth / (sample * 2) >= targetW || o.outHeight / (sample * 2) >= targetW*2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            // Logos de canal têm transparência (ARGB); pôsteres usam RGB_565 (metade da memória).
            o2.inPreferredConfig = alpha ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,o2);
            if(bitmap!=null) cacheBitmap(cached,bitmap,alpha,
                    (DevicePerformance.isEconomy(context) ? 16L : 40L)*1024*1024);
            return bitmap;
        } catch (Exception t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
