package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Cliente da API pública do próprio site (mesmas rotas que o player web usa; o site não é alterado).
 * Guarda o cookie de sessão em memória e re-loga sozinho com as credenciais salvas quando a sessão
 * (6h no servidor) expira.
 */
public final class Api {

    public static final String BASE = "https://astralprime.com.br";
    public static final String UA = "Mozilla/5.0 (Linux; Android 10; AFT) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 AstralPrimeApp/2.0";
    static final String PREFS = "astral_prime_auth";
    static final String K_USER = "usuario";
    static final String K_PASS = "senha";

    private static volatile String cookie;     // "vla_session=..."
    private static String user, pass;
    private static Context app;

    // Cache em memória do catálogo (por tipo) para a navegação ficar instantânea.
    private static final Map<String, List<Item>> itemsCache = new ConcurrentHashMap<>();
    private static final Map<String, List<Category>> catsCache = new ConcurrentHashMap<>();

    private Api() { }

    public static class ApiException extends Exception {
        final int code;
        ApiException(int code, String msg) { super(msg); this.code = code; }
    }

    public static void init(Context c) {
        app = c.getApplicationContext();
        if (user == null) {
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            user = p.getString(K_USER, null);
            pass = p.getString(K_PASS, null);
        }
    }

    public static String cookie() { return cookie; }
    public static String user() { return user; }
    /** Senha salva neste aparelho (só para mostrar ao próprio cliente em Minha conta; nunca vai para log). */
    static String password() { return pass; }
    public static boolean hasSavedLogin() { return user != null && pass != null && !user.isEmpty() && !pass.isEmpty(); }

    public static void logout() {
        cookie = null; user = null; pass = null;
        itemsCache.clear(); catsCache.clear();
        if (app != null) app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    // ---------- Login ----------

    /** POST /api/login (com Origin do próprio domínio, exigência de CSRF do servidor). */
    public static synchronized void login(String u, String p) throws ApiException {
        HttpURLConnection c = null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("usuario", u);
            payload.put("senha", p);
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            c = (HttpURLConnection) new URL(BASE + "/api/login").openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Origin", BASE);
            c.setRequestProperty("Referer", BASE + "/assistir");
            c.setRequestProperty("User-Agent", UA);
            try (OutputStream os = c.getOutputStream()) { os.write(bytes); }
            int code = c.getResponseCode();
            String session = extractSession(c.getHeaderFields());
            String body = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
            boolean ok = false;
            String msg = null;
            try {
                JSONObject j = new JSONObject(body == null ? "{}" : body);
                ok = j.optBoolean("ok", false);
                msg = j.has("erro") ? j.optString("erro") : null;
            } catch (Exception ignore) { }
            if (code == 200 && ok && session != null) {
                cookie = session;
                user = u; pass = p;
                if (app != null) {
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putString(K_USER, u).putString(K_PASS, p).apply();
                }
                return;
            }
            throw new ApiException(code, msg != null ? msg
                    : "Acesso não autorizado. Confira os dados e a validade do acesso.");
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(0, "Sem conexão com o servidor. Verifique a internet e tente de novo.");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Re-login silencioso com as credenciais salvas. */
    private static void relogin() throws ApiException {
        if (!hasSavedLogin()) throw new ApiException(401, "Entre novamente para continuar.");
        login(user, pass);
    }

    private static String extractSession(Map<String, List<String>> headers) {
        if (headers == null) return null;
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() == null || !e.getKey().equalsIgnoreCase("Set-Cookie")) continue;
            for (String v : e.getValue()) {
                if (v == null) continue;
                String first = v.split(";", 2)[0].trim();
                if (first.startsWith("vla_session=") && first.length() > 12) return first;
            }
        }
        return null;
    }

    // ---------- GET genérico com re-login ----------

    interface BodyParser<T> { T parse(InputStream in) throws IOException; }

    private static <T> T get(String path, BodyParser<T> parser) throws ApiException {
        if (cookie == null) relogin();
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(BASE + path).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("Accept-Encoding", "gzip");
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Referer", BASE + "/assistir");
                c.setRequestProperty("Cookie", cookie);
                int code = c.getResponseCode();
                if (code == 401 && attempt == 0) {
                    c.disconnect(); c = null;
                    cookie = null;
                    relogin();
                    continue;
                }
                if (code != 200) {
                    String msg = null;
                    try { msg = new JSONObject(readAll(c.getErrorStream())).optString("erro", null); } catch (Exception ignore) { }
                    throw new ApiException(code, msg != null ? msg : "Não foi possível carregar. Tente novamente.");
                }
                InputStream in = new BufferedInputStream(c.getInputStream(), 65536);
                if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in, 65536);
                try (InputStream body = in) { return parser.parse(body); }
            } catch (ApiException e) {
                throw e;
            } catch (Exception e) {
                if (attempt == 1) throw new ApiException(0, "Falha de conexão. Verifique a internet e tente de novo.");
            } finally {
                if (c != null) c.disconnect();
            }
        }
        throw new ApiException(0, "Não foi possível carregar. Tente novamente.");
    }

    // ---------- Catálogo ----------

    public static List<Category> categories(String type) throws ApiException {
        List<Category> hit = catsCache.get(type);
        if (hit != null) return hit;
        List<Category> list = get("/api/catalog?tipo=" + type + "&sub=categorias", in -> {
            List<Category> out = new ArrayList<>();
            JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            r.setLenient(true);
            if (r.peek() != JsonToken.BEGIN_ARRAY) return out;
            r.beginArray();
            while (r.hasNext()) {
                String id = null, name = null;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
                    if (k.equals("category_id")) id = nextString(r);
                    else if (k.equals("category_name") || (k.equals("name") && name == null)) name = nextString(r);
                    else r.skipValue();
                }
                r.endObject();
                if (id != null) out.add(new Category(id, name == null ? "Sem categoria" : name.trim()));
            }
            r.endArray();
            return out;
        });
        catsCache.put(type, list);
        return list;
    }

    public static List<Item> items(String type) throws ApiException {
        List<Item> hit = itemsCache.get(type);
        if (hit != null) return hit;
        // Parser em streaming: o catálogo de filmes pode ter dezenas de milhares de itens; só os
        // campos usados são guardados, para caber na memória de um Fire Stick.
        List<Item> list = get("/api/catalog?tipo=" + type, in -> {
            List<Item> out = new ArrayList<>(4096);
            JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            r.setLenient(true);
            if (r.peek() != JsonToken.BEGIN_ARRAY) return out;
            r.beginArray();
            while (r.hasNext()) {
                Item it = new Item();
                it.type = type;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
                    switch (k) {
                        case "stream_id": case "series_id":
                            it.id = nextString(r); break;
                        case "id":
                            String v = nextString(r); if (it.id == null) it.id = v; break;
                        case "name": it.name = nextString(r); break;
                        case "title": String t = nextString(r); if (it.name == null) it.name = t; break;
                        case "stream_icon": case "cover":
                            String img = nextString(r); if (img != null && !img.isEmpty()) it.image = img; break;
                        case "category_id": it.categoryId = nextString(r); break;
                        case "container_extension": it.ext = nextString(r); break;
                        case "rating": it.rating = nextString(r); break;
                        case "num": it.num = nextString(r); break;
                        case "plot": it.plot = nextString(r); break;
                        case "genre": it.genre = nextString(r); break;
                        case "year": case "releaseDate": case "release_date":
                            String y = nextString(r); if (y != null && y.length() >= 4 && it.year == null) it.year = y.substring(0, 4); break;
                        case "backdrop_path":
                            if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray();
                                while (r.hasNext()) { String b = nextString(r); if (it.backdrop == null && b != null && !b.isEmpty()) it.backdrop = b; }
                                r.endArray();
                            } else { String b = nextString(r); if (b != null && !b.isEmpty()) it.backdrop = b; }
                            break;
                        default: r.skipValue();
                    }
                }
                r.endObject();
                if (it.id != null) {
                    if (it.name == null) it.name = "Sem título";
                    it.name = it.name.replaceFirst("^\\s*\\+\\s*", "").trim();
                    if (it.categoryId == null) it.categoryId = "";
                    out.add(it);
                }
            }
            r.endArray();
            return out;
        });
        itemsCache.put(type, list);
        return list;
    }

    private static String nextString(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        r.skipValue();
        return null;
    }

    /** /api/info — detalhes de filme (vod_info), série (series_info) ou EPG curto do canal. */
    public static JSONObject info(String type, String id) throws ApiException {
        return get("/api/info?tipo=" + type + "&id=" + id, in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
    }

    public static class Play {
        public String url, fallback, format;
    }

    /** /api/play — devolve a URL direta e a rota pelo proxy /media do próprio site (preferida). */
    public static Play play(String type, String id, String ext) throws ApiException {
        String q = "/api/play?tipo=" + type + "&id=" + id + (ext != null && ext.matches("[a-z0-9]{2,5}") ? "&ext=" + ext : "");
        JSONObject j = get(q, in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
        Play p = new Play();
        String direct = j.optString("url", null);
        p.url = direct != null && direct.startsWith("/") ? BASE + direct : direct;
        String fb = j.optString("fallback", null);
        p.fallback = fb != null && fb.startsWith("/") ? BASE + fb : fb;
        p.format = j.optString("format", "video");
        if (p.url == null && p.fallback == null) throw new ApiException(502, "O serviço não retornou um vídeo.");
        return p;
    }

    /** /api/me — plano, status e validade da conta (refresh=1 força consulta à origem). */
    public static JSONObject me(boolean refresh) throws ApiException {
        return get("/api/me" + (refresh ? "?refresh=1" : ""), in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
    }

    /** /api/account/renewal-options — planos que a origem consegue renovar para esta conta. */
    public static JSONObject renewalOptions() throws ApiException {
        return get("/api/account/renewal-options", in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
    }

    /** Imagens vêm reescritas como /api/img?... (relativas); devolve URL absoluta. */
    public static String abs(String u) {
        if (u == null || u.isEmpty()) return null;
        if (u.startsWith("/")) return BASE + u;
        return u;
    }

    static String readAll(InputStream in) {
        if (in == null) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
        } catch (Exception ignore) { return sb.length() > 0 ? sb.toString() : null; }
        return sb.toString();
    }
}
