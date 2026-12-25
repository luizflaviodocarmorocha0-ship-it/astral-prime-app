package br.com.astralprime;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filme/série em pedaços de 8 MB (Range com fim). A hospedagem do site (LiteSpeed/CDN)
 * segura uma resposta inteira de 1–2 GB antes de repassar: com um único pedido aberto o
 * filme travava ou caía ("a fonte pode estar fora do ar"). Pedaço que termina cedo é
 * retomado do ponto exato, então uma queda curta da conexão não derruba a reprodução.
 * Ao vivo e HLS continuam com um pedido normal (enabled = false).
 */
@OptIn(markerClass = UnstableApi.class)
final class ChunkedDataSource implements DataSource {
    static final long CHUNK = 8L * 1024 * 1024;
    private static final Pattern TOTAL = Pattern.compile("bytes\\s+\\d+-\\d+/(\\d+)", Pattern.CASE_INSENSITIVE);

    static final class Factory implements DataSource.Factory {
        private final DataSource.Factory upstream;
        private final long chunk;
        volatile boolean enabled;

        Factory(DataSource.Factory upstream) { this(upstream, CHUNK); }

        Factory(DataSource.Factory upstream, long chunk) { this.upstream = upstream; this.chunk = chunk; }

        @NonNull @Override public DataSource createDataSource() {
            return new ChunkedDataSource(upstream.createDataSource(), enabled, chunk);
        }
    }

    private final DataSource upstream;
    private final boolean enabled;
    private final long chunk;
    private boolean passthrough;
    private DataSpec spec;
    private long pos, end;

    private ChunkedDataSource(DataSource upstream, boolean enabled, long chunk) {
        this.upstream = upstream;
        this.enabled = enabled;
        this.chunk = chunk;
    }

    @Override public void addTransferListener(@NonNull TransferListener listener) { upstream.addTransferListener(listener); }

    @Override public long open(@NonNull DataSpec dataSpec) throws IOException {
        passthrough = !enabled;
        if (passthrough) return upstream.open(dataSpec);
        spec = dataSpec;
        pos = dataSpec.position;
        end = dataSpec.length == C.LENGTH_UNSET ? C.LENGTH_UNSET : pos + dataSpec.length;
        openChunk();
        if (end == C.LENGTH_UNSET) {
            long total = total(upstream.getResponseHeaders());
            if (total > 0) end = total;
        }
        if (end == C.LENGTH_UNSET) {
            // Servidor não informou o tamanho: sem ele não dá para seguir em pedaços.
            upstream.close();
            passthrough = true;
            return upstream.open(dataSpec);
        }
        return Math.max(0, end - pos);
    }

    private void openChunk() throws IOException {
        long len = end == C.LENGTH_UNSET ? chunk : Math.min(chunk, end - pos);
        upstream.open(spec.subrange(pos - spec.position, len));
    }

    @Override public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
        if (passthrough) return upstream.read(buffer, offset, length);
        if (length == 0) return 0;
        if (pos >= end) return C.RESULT_END_OF_INPUT;
        int n = upstream.read(buffer, offset, length);
        if (n == C.RESULT_END_OF_INPUT) {
            // Fim do pedaço (ou queda antes do fim): abre o próximo a partir de onde parou.
            upstream.close();
            openChunk();
            n = upstream.read(buffer, offset, length);
            if (n == C.RESULT_END_OF_INPUT) return n;
        }
        pos += n;
        return n;
    }

    @Nullable @Override public Uri getUri() { return upstream.getUri(); }

    @NonNull @Override public Map<String, List<String>> getResponseHeaders() { return upstream.getResponseHeaders(); }

    @Override public void close() throws IOException { upstream.close(); }

    /** Tamanho total do arquivo pelo Content-Range do 206; sem ele, desconhecido. */
    static long total(Map<String, List<String>> headers) {
        if (headers == null) return C.LENGTH_UNSET;
        for (Map.Entry<String, List<String>> h : headers.entrySet()) {
            String k = h.getKey();
            List<String> v = h.getValue() == null ? Collections.<String>emptyList() : h.getValue();
            if (k == null || v.isEmpty() || v.get(0) == null) continue;
            if (!k.equalsIgnoreCase("Content-Range")) continue;
            Matcher m = TOTAL.matcher(v.get(0));
            if (m.find()) try { return Long.parseLong(m.group(1)); } catch (NumberFormatException ignored) { }
        }
        return C.LENGTH_UNSET;
    }
}
