package br.com.astralprime;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * Fila entregue ao player, sem passar listas grandes pela Intent. Nos canais, cima e baixo trocam de canal;
 * nas séries e coletâneas, ao fim de um vem o próximo.
 */
final class PlayQueue {
    private PlayQueue() { }

    static final class Entry {
        final String type, id, ext;
        /** Nome no catálogo (filme), título do episódio ou nome do canal. */
        final String title;
        String image, plot, categoryId;
        String art;                 // imagem horizontal para a tela "A seguir"; a do histórico é sempre a capa
        long startPosMs;            // retomar de onde parou
        boolean adult;

        // Episódio
        String seriesId, seriesName;
        String season, episode;     // "1" e "T1 · E2"

        // Canal
        String num, quality;
        String channelKey;          // canal agrupado: outra versão assume se esta falhar

        Entry(String type, String id, String ext, String title) { this.type = type; this.id = id; this.ext = ext; this.title = title; }

        static Entry live(Item it) {
            Entry e = new Entry("live", it.id, null, it.name);
            e.image = it.image; e.num = it.num; e.channelKey = it.channelKey; e.adult = it.adult; e.quality = it.quality;
            return e;
        }

        static Entry movie(Item it) {
            Entry e = new Entry("movie", it.id, it.ext == null ? "mp4" : it.ext, it.name);
            e.image = it.image; e.art = it.backdrop; e.plot = it.plot; e.categoryId = it.categoryId; e.adult = it.adult;
            return e;
        }

        /** Nome para a tela: o do filme sai sem as marcas da origem, como "(L)" e "4K". */
        String name() { return "movie".equals(type) ? Titles.display(title) : title; }

        /** "Round 6 · T1 · E2"; null fora das séries. */
        String place() { return seriesId == null ? null : Titles.display(seriesName) + " · " + episode; }

        /** Filmes da coletânea contam como uma temporada só. */
        boolean sameSeason(Entry other) { return season == null ? other.season == null : season.equals(other.season); }
    }

    /** Canal com a lista do assunto dele, para trocar com cima e baixo; devolve a posição do canal. */
    static int channels(Context c, Channels.Channel channel) {
        Channels.Lineup lineup = Channels.current();
        List<Entry> queue = new ArrayList<>();
        int start = -1;
        if (lineup != null) for (Channels.Channel each : lineup.bucket(channel.bucket)) {
            if (each == channel) start = queue.size();
            queue.add(Channels.entry(c, each));
        }
        if (start < 0) { queue.clear(); queue.add(Channels.entry(c, channel)); }
        set(queue, start);
        return index;
    }

    static List<Entry> entries = new ArrayList<>();
    static int index;

    static void set(List<Entry> queue, int start) {
        entries = queue;
        index = Math.max(0, Math.min(start, queue.size() - 1));
    }
}
