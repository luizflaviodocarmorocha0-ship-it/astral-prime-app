package br.com.astralprime;

import android.content.Context;
import android.net.Uri;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@OptIn(markerClass = UnstableApi.class)
final class PreviewMedia {
    private PreviewMedia() { }

    static ExoPlayer create(Context context) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory().setUserAgent(Api.UA)
                .setAllowCrossProtocolRedirects(false).setConnectTimeoutMs(4500).setReadTimeoutMs(5500);
        ResolvingDataSource.Factory safe = new ResolvingDataSource.Factory(http, spec -> {
            String raw = spec.uri.toString();
            if (!secure(raw)) throw new IOException("A prévia exige HTTPS");
            String path = spec.uri.getPath();
            String cookie = Api.cookie();
            if (path != null && path.startsWith("/media/") && Api.trustedSite(raw) && cookie != null) {
                Map<String, String> headers = new HashMap<>(spec.httpRequestHeaders);
                headers.put("Cookie", cookie);
                return spec.withRequestHeaders(headers);
            }
            return spec;
        });
        ExoPlayer player = new ExoPlayer.Builder(context)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(safe))
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(3000, 6000, 900, 1400).build())
                .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setMaxVideoSize(640, 360).setMaxVideoBitrate(1200000)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        player.setVolume(0f);
        return player;
    }

    static MediaItem media(Api.Play source) {
        String url = secure(source.url) ? source.url : source.fallback;
        if (!secure(url)) return null;
        MediaItem.Builder media = new MediaItem.Builder().setUri(url);
        if ("hls".equals(source.format)) media.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if ("ts".equals(source.format)) media.setMimeType(MimeTypes.VIDEO_MP2T);
        return media.build();
    }

    private static boolean secure(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    }

}
