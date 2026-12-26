package br.com.astralprime;

/** Item do catálogo (canal, filme ou série) — só os campos que o app usa. */
public class Item {
    // Calculados uma vez, na primeira consulta (Titles e Catalog).
    volatile String titleKey;
    volatile int knownYear = -1, metadataGenres = -1;
    volatile Catalog.Work work;   // a obra a que esta cópia pertence

    public String type;        // live | movie | series
    public String id;
    public String name;
    public String image;       // relativo (/api/img?...) ou absoluto
    public String categoryId;
    public String ext;         // container_extension (filmes)
    public String rating;
    public String num;         // número do canal na lista da origem
    public String plot;        // séries trazem sinopse já na lista
    public String genre;
    public String year;
    public String backdrop;

    // Campos de exibição (Continuar assistindo / Minha lista); não vêm do catálogo.
    public float progress = -1f;
    public String subtitle;
    public String seriesId;
    public long resumeMs;
    public boolean adult;
    public String channelKey;  // canal agrupado (Channels) a que esta versão pertence
    public String quality;     // selo de qualidade da versão escolhida
    public int rank;           // posição no Top 10 (1..10), 0 = sem número

    public String key() { return type + ":" + id; }

    /** Cópia rasa com a posição no Top 10, sem alterar o item do catálogo. */
    Item ranked(int position) {
        Item c = new Item();
        c.titleKey = titleKey; c.knownYear = knownYear; c.metadataGenres = metadataGenres; c.work = work;
        c.type = type; c.id = id; c.name = name; c.image = image; c.categoryId = categoryId; c.ext = ext;
        c.rating = rating; c.num = num; c.plot = plot; c.genre = genre; c.year = year; c.backdrop = backdrop;
        c.progress = progress; c.subtitle = subtitle; c.seriesId = seriesId; c.resumeMs = resumeMs;
        c.adult = adult; c.channelKey = channelKey; c.quality = quality; c.rank = position;
        return c;
    }
}
