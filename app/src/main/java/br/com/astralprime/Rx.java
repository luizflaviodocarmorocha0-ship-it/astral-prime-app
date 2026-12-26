package br.com.astralprime;

import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Expressões regulares compiladas uma única vez. String.matches/replaceAll recompilam o padrão a
 * cada chamada; no catálogo (milhares de canais e dezenas de milhares de filmes) isso custava
 * segundos de CPU em TV Box e Fire Stick.
 */
final class Rx {
    private Rx() { }

    private static final ConcurrentHashMap<String, Pattern> cache = new ConcurrentHashMap<>();

    static Pattern p(String regex) {
        Pattern hit = cache.get(regex);
        if (hit != null) return hit;
        Pattern compiled = Pattern.compile(regex);
        Pattern raced = cache.putIfAbsent(regex, compiled);
        return raced != null ? raced : compiled;
    }

    /** Sem diferenciar maiúsculas, inclusive as acentuadas. */
    static Pattern ci(String regex) { return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE); }

    /** Igual a s.matches(regex). */
    static boolean m(String s, String regex) { return p(regex).matcher(s).matches(); }

    /** Igual a s.replaceAll(regex, replacement). */
    static String all(String s, String regex, String replacement) { return p(regex).matcher(s).replaceAll(replacement); }

    /** Igual a s.replaceFirst(regex, replacement). */
    static String first(String s, String regex, String replacement) { return p(regex).matcher(s).replaceFirst(replacement); }
}
