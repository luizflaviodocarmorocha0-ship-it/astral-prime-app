package br.com.astralprime;

import java.util.ArrayList;
import java.util.List;

/**
 * Fila de reprodução entregue ao player sem serializar listas grandes no Intent.
 * Canais: setas cima/baixo trocam de canal. Séries: ao fim do episódio toca o próximo.
 */
public final class PlayQueue {
    public static class Entry {
        public final String type, id, ext, title, subtitle;
        public String image;      // logo do canal / capa
        public String num;        // número do canal
        public String plot, season, seriesName;
        public int genreMask;
        public String seriesId;   // episódio: série a que pertence
        public long startPosMs;   // retomar de onde parou
        public boolean adult;
        public String channelKey; // canal agrupado: permite trocar de versão se esta falhar
        public String quality;
        public String platform, meta, backdrop, poster; // tela de carregamento: plataforma, ano/duração/nota, fundo e pôster
        public Entry(String type, String id, String ext, String title, String subtitle) {
            this.type = type; this.id = id; this.ext = ext; this.title = title; this.subtitle = subtitle;
        }
        public static Entry live(Item it) {
            Entry e = new Entry("live", it.id, null, it.name, null);
            e.image = it.image; e.num = it.num; e.channelKey = it.channelKey; e.adult = it.adult; e.quality = it.quality;
            return e;
        }
    }
    static List<Entry> entries = new ArrayList<>();
    static int index;

    public static void set(List<Entry> list, int start) {
        entries = list == null ? new ArrayList<>() : list;
        index = Math.max(0, Math.min(start, entries.size() - 1));
    }
    private PlayQueue() { }
}
