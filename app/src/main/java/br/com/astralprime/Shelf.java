package br.com.astralprime;

import java.util.List;

/** Uma fileira de cartões: título, itens e o jeito de desenhar (canais, Top 10, logo da plataforma). */
final class Shelf {
    final String title;
    final List<Item> items;
    boolean wide;     // canais: cartão deitado com o logo
    boolean ranked;   // Top 10: número grande ao lado da capa
    boolean genre;    // fileira de gênero: pode ganhar títulos quando a ficha revela o gênero
    String logo;      // logo da plataforma antes do título
    String note;      // texto discreto ao lado do título ("séries da plataforma")

    Shelf(String title, List<Item> items) { this.title = title; this.items = items; }

    Shelf wide() { wide = true; return this; }
    Shelf ranked() { ranked = true; return this; }
    Shelf genre() { genre = true; return this; }
    Shelf logo(String asset) { logo = asset; return this; }
    Shelf note(String text) { note = text; return this; }
}
