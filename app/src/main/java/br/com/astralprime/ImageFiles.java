package br.com.astralprime;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Imagens já reduzidas, guardadas no aparelho por uma semana: abrem na hora e poupam internet. */
final class ImageFiles {
    private ImageFiles() { }

    private static final long LIFETIME = 7 * 86400000L, TRIM_EVERY = 10000;
    private static final String HEX = "0123456789abcdef";
    private static long lastTrim;

    /** Arquivo da imagem, existente ou não; null se o aparelho não deixa gravar. */
    static File file(Context context, String key) {
        File folder = new File(context.getCacheDir(), "tv-art-v1");
        if (!folder.isDirectory() && !folder.mkdirs()) return null;
        try {
            StringBuilder name = new StringBuilder(64);
            for (byte b : MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)))
                name.append(HEX.charAt(b >> 4 & 15)).append(HEX.charAt(b & 15));
            return new File(folder, name.toString());
        } catch (NoSuchAlgorithmException missing) { return null; }
    }

    static Bitmap read(File file) {
        boolean fresh = file != null && file.isFile() && System.currentTimeMillis() - file.lastModified() < LIFETIME;
        return fresh ? BitmapFactory.decodeFile(file.getPath()) : null;
    }

    static synchronized void write(File file, Bitmap bitmap, boolean alpha, long limit) {
        if (file == null || file.getParentFile().getUsableSpace() < limit * 2) return;
        AtomicFile target = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = target.startWrite();
            if (bitmap.compress(alpha ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 82, out)) target.finishWrite(out);
            else target.failWrite(out);
        } catch (IOException error) {
            if (out != null) target.failWrite(out);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastTrim != 0 && now - lastTrim < TRIM_EVERY) return;
        lastTrim = now;
        trim(file.getParentFile(), limit);
    }

    /** Passou do limite, saem as mais antigas. */
    private static void trim(File folder, long limit) {
        File[] files = folder.listFiles(f -> f.isFile() && f.getName().matches("[a-f0-9]{64}"));
        if (files == null) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        long bytes = 0;
        for (File each : files) bytes += each.length();
        for (File each : files) {
            if (bytes <= limit) return;
            long length = each.length();
            if (each.delete()) bytes -= length;
        }
    }
}
