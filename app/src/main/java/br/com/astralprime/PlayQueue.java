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
        public Entry(String type, String id, String ext, String title, String subtitle) {
            this.type = type; this.id = id; this.ext = ext; this.title = title; this.subtitle = subtitle;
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
