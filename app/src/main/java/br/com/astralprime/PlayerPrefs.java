package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.media3.common.C;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.exoplayer.ExoPlayer;

/** Áudio e legendas preferidos (Perfil › Preferências), aplicados ao abrir o player. */
public final class PlayerPrefs {
    private PlayerPrefs() { }

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("astral_prime_player", Context.MODE_PRIVATE); }

    /** "pt" = prefere dublado em português; "orig" = áudio original do título. */
    public static String audio(Context c) { return sp(c).getString("audio", "pt"); }
    public static void setAudio(Context c, String v) { sp(c).edit().putString("audio", v).apply(); }

    /** Legendas em português ligadas quando existirem. */
    public static boolean subtitles(Context c) { return sp(c).getBoolean("subs", false); }
    public static void setSubtitles(Context c, boolean on) { sp(c).edit().putBoolean("subs", on).apply(); }

    /** Padrão: estéreo. O 5.1 direto só serve a quem tem home theater com caixa central. */
    public static boolean surround(Context c) { return sp(c).getBoolean("surround", false); }
    public static void setSurround(Context c, boolean on) { sp(c).edit().putBoolean("surround", on).apply(); }

    public static boolean autoplay(Context c) { return sp(c).getBoolean("autoplay_next", true); }
    public static void setAutoplay(Context c, boolean on) { sp(c).edit().putBoolean("autoplay_next", on).apply(); }

    public static String summary(Context c) {
        return ("pt".equals(audio(c)) ? "Dublado" : "Áudio original") + " · " + (subtitles(c) ? "legendas ligadas" : "sem legendas") + (surround(c) ? " · 5.1" : "");
    }

    static void apply(Context c, ExoPlayer player) {
        try {
            TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon();
            if ("pt".equals(audio(c))) b.setPreferredAudioLanguages("pt", "por", "pt-BR");
            boolean subs = subtitles(c);
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subs);
            if (subs) b.setPreferredTextLanguages("pt", "por", "pt-BR");
            player.setTrackSelectionParameters(b.build());
        } catch (RuntimeException ignore) { /* preferência é só uma sugestão ao player */ }
    }
}
