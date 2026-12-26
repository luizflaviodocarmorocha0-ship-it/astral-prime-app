package br.com.astralprime;

import java.util.regex.Pattern;

/** Categoria do painel, como o servidor manda. */
final class Category {
    private static final Pattern ADULT = Rx.ci("adult|xxx|porn|hentai|er[oó]ti|18\\+|\\+18|🔞");

    final String id, name;
    final String norm;    // nome em minúsculas e sem acento, como as regras do catálogo comparam
    final boolean adult;

    /** {@code source}: nome no painel quando a equipe trocou o que aparece; {@code marked}: adulta por decisão da equipe. */
    Category(String id, String name, String source, boolean marked) {
        this.id = id;
        this.name = name == null || name.trim().isEmpty() ? "Sem categoria" : name.trim();
        this.norm = Titles.norm(this.name);
        this.adult = marked || ADULT.matcher(source == null ? this.name : source).find();
    }
}
