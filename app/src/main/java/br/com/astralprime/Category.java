package br.com.astralprime;

import java.util.Locale;
import java.util.regex.Pattern;

public class Category {
    public static final String ALL = "__all__";
    private static final Pattern ADULT = Pattern.compile("(adult|xxx|porn|hentai|er[oó]ti|18\\+|\\+18|🔞)");

    public final String id;
    public final String name;
    public final boolean adult;

    public Category(String id, String name) {
        this.id = id;
        this.name = name;
        this.adult = name != null && ADULT.matcher(name.toLowerCase(Locale.ROOT)).find();
    }
}
