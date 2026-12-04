package br.com.astralprime;

/** Item do catálogo (canal, filme ou série) — só os campos que o app usa. */
public class Item {
    public String type;        // live | movie | series
    public String id;
    public String name;
    public String image;       // relativo (/api/img?...) ou absoluto
    public String categoryId;
    public String ext;         // container_extension (filmes)
    public String rating;
}
