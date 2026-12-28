package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Cliente da API pública do próprio site (mesmas rotas que o player web usa; o site não é alterado).
 * Guarda o cookie de sessão em memória e re-loga sozinho com as credenciais salvas quando a sessão
 * (6h no servidor) expira.
 */
public final class Api {

    public static final String BASE = BuildConfig.SITE;
    public static final String UA = "Mozilla/5.0 (Linux; Android 10; AFT) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 AstralPrimeApp/2.0";
    static final String PREFS = "astral_prime_auth";
    static final String K_USER = "usuario";
    static final String K_PASS = "senha";

    private static volatile String cookie;     // "vla_session=..."
    private static volatile String user, recovery;
    private static Context app;
    private static volatile boolean catalogCacheAllowed;
    static void setCatalogCacheAllowed(boolean allowed) { catalogCacheAllowed=allowed; }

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
            recovery = SessionVault.read(app);
        }
    }

    public static String cookie() { return cookie; }
    private static String accountCookies() {
        return recovery==null ? cookie : cookie+"; "+recovery;
    }
    public static String user() { return user; }
    public static boolean hasSavedLogin() { return recovery != null && !recovery.isEmpty(); }

    public static void logout() {
        trialEndsAt=0;
        severalScreens=false;
        catalogCacheAllowed=false;
        CatalogDisk.clear(app,user);
        Catalog.clear();
        Channels.invalidate();
        String revoked = recovery != null ? recovery + (cookie==null?"":"; "+cookie) : cookie;
        cookie = null; user = null; recovery = null; playCache.clear();
        Store.setAdultUnlocked(false);
        if(revoked!=null)new Thread(()->{
            HttpURLConnection connection=null;
            try{
                connection=(HttpURLConnection)new URL(BASE+"/api/logout").openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Origin",BASE);
                connection.setRequestProperty("Cookie",revoked);
                connection.getResponseCode();
            }catch(IOException ignored){}
            finally{if(connection!=null)connection.disconnect();}
        }).start();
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
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");
            c.setInstanceFollowRedirects(false);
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
                boolean switched = !Objects.equals(user, u);
                cookie = session;
                user = u;
                if (switched) {
                    itemsCache.clear();
                    catsCache.clear();
                    Catalog.clear();
                    Channels.invalidate();
                }
                Store.setAdultUnlocked(false);
                recovery = null;
                if(app!=null)SessionVault.clear(app);
                refreshRecovery(c.getHeaderFields());
                if (app != null) {
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putString(K_USER, u).remove(K_PASS).apply();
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

    public static synchronized void resume() throws ApiException {
        if (cookie != null) return;
        if (!hasSavedLogin()) throw new ApiException(401, "Entre novamente para continuar.");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(BASE + "/api/me").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Cookie", recovery);
            connection.setRequestProperty("User-Agent", UA);
            int code = connection.getResponseCode();
            if (code != 200) throw new ApiException(code, "Não foi possível recuperar a sessão. Confira seu acesso.");
            String session = extractSession(connection.getHeaderFields());
            if (session == null) throw new ApiException(401, "Entre novamente para continuar.");
            cookie = session;
            refreshRecovery(connection.getHeaderFields());
        } catch (ApiException error) { throw error; }
        catch (IOException error) { throw new ApiException(0, "Sem conexão para recuperar seu acesso."); }
        finally { if (connection != null) connection.disconnect(); }
    }

    private static void refreshRecovery(Map<String, List<String>> headers) {
        List<String> saved = new ArrayList<>();
        for (Map.Entry<String, List<String>> header : headers.entrySet()) {
            if (!"set-cookie".equalsIgnoreCase(header.getKey())) continue;
            for (String value : header.getValue()) {
                String first = value.split(";", 2)[0].trim();
                if (first.matches("ap_account=[a-f0-9]{48}|ap_account_recovery=[A-Za-z0-9_-]{40,3000}")) saved.add(first);
            }
        }
        if (!saved.isEmpty()) {
            recovery = TextUtils.join("; ", saved);
            if (app != null) SessionVault.save(app, recovery);
        }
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

    private static <T> T get(String path, BodyParser<T> parser) throws ApiException { return get(path, 12000, 30000, parser); }

    private static <T> T get(String path, int connectMs, int readMs, BodyParser<T> parser) throws ApiException {
        if (cookie == null) resume();
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(BASE + path).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(connectMs);
                c.setReadTimeout(readMs);
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("Accept-Encoding", "gzip");
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Referer", BASE + "/assistir");
                c.setRequestProperty("Cookie", accountCookies());
                int code = c.getResponseCode();
                if (code == 401 && attempt == 0) {
                    c.disconnect(); c = null;
                    cookie = null;
                    resume();
                    continue;
                }
                if (code != 200) {
                    String msg = null;
                    try { msg = new JSONObject(readAll(c.getErrorStream())).optString("erro", null); } catch (Exception ignore) { }
                    throw new ApiException(code, msg != null ? msg : "Não foi possível carregar. Tente novamente.");
                }
                if(path.startsWith("/api/me")) refreshRecovery(c.getHeaderFields());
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

    private static <T> T catalogGet(String type, boolean categories, BodyParser<T> parser) throws ApiException {
        final String path="/api/catalog?tipo="+type+(categories?"&sub=categorias":"");
        if (!type.matches("live|movie|series")) throw new ApiException(400,"Catálogo inválido.");
        if (!catalogCacheAllowed) return get(path,parser);
        return CatalogDisk.read(app,user,type+(categories?"_cats":"_items"),parser,
                parserOnResponse -> get(path,parserOnResponse));
    }

    // ---------- Catálogo ----------

    public static List<Category> categories(String type) throws ApiException {
        String account = user;
        String cacheKey = account + ":" + type;
        List<Category> hit = catsCache.get(cacheKey);
        if (hit != null) return hit;
        List<Category> list = catalogGet(type, true, in -> {
            List<Category> out = new ArrayList<>();
            JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            r.setLenient(true);
            if (r.peek() != JsonToken.BEGIN_ARRAY) return out;
            r.beginArray();
            while (r.hasNext()) {
                String id = null, name = null, source = null;
                boolean adult = false;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
                    if (k.equals("category_id")) id = nextString(r);
                    else if (k.equals("category_name") || (k.equals("name") && name == null)) name = nextString(r);
                    else if (k.equals("source_name")) source = nextString(r); // a equipe trocou o nome que aparece
                    else if (k.equals("adult")) { String mark = nextString(r); adult = "true".equals(mark) || "1".equals(mark); }
                    else r.skipValue();
                }
                r.endObject();
                if (id != null) out.add(new Category(id, name, source, adult));
            }
            r.endArray();
            return out;
        });
        if (Objects.equals(account, user)) catsCache.put(cacheKey, list);
        return list;
    }

    /** Contagem de itens já lidos do catálogo (tela de carregamento); vale só para a thread atual. */
    interface ParseProgress { void parsed(int count); }
    static final ThreadLocal<ParseProgress> parseProgress = new ThreadLocal<>();

    public static List<Item> items(String type) throws ApiException {
        String account = user;
        String cacheKey = account + ":" + type;
        List<Item> hit = itemsCache.get(cacheKey);
        if (hit != null) return hit;
        // Parser em streaming: o catálogo de filmes pode ter dezenas de milhares de itens; só os
        // campos usados são guardados, para caber na memória de um Fire Stick.
        final ParseProgress progress = parseProgress.get();
        List<Item> list = catalogGet(type, false, in -> {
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
                        case "genre": case "genres":
                            String genres = readGenreLabels(r);
                            if (!genres.isEmpty()) it.genre = it.genre == null ? genres : it.genre + ", " + genres;
                            break;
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
                    // Canal reconhecido usa o logo embutido: o ícone do fornecedor de vários
                    // canais (ex.: Globo) está fora do ar e virava cartão sem capa.
                    if ("live".equals(type)) { String local = Logos.channel(it.name); if (local != null) it.image = local; }
                    out.add(it);
                    if (progress != null && (out.size() & 511) == 0) progress.parsed(out.size());
                }
            }
            r.endArray();
            return out;
        });
        if (Objects.equals(account, user)) itemsCache.put(cacheKey, list);
        return list;
    }

    /** Números dos filmes ou séries em alta na semana, na ordem; o servidor já cruzou com este catálogo. */
    static List<String> top(String type) throws ApiException {
        return get("/api/catalog/top?tipo=" + type, 3000, 4000, in -> {
            List<String> ids = new ArrayList<>();
            try {
                JSONArray found = new JSONObject(readAll(in)).optJSONArray("ids");
                for (int i = 0; found != null && i < found.length(); i++) ids.add(found.optString(i));
            } catch (JSONException ignored) { /* resposta sem a lista: vale o ranking do catálogo */ }
            return ids;
        });
    }

    public static String devicePassword() throws ApiException {
        return get("/api/device-credentials",in -> {
            try { return new JSONObject(readAll(in)).optString("senha"); }
            catch (JSONException error) { return ""; }
        });
    }

    public static boolean trustedSite(String raw) {
        try {
            URL url=new URL(raw);
            return "https".equals(url.getProtocol()) && "astralprime.com.br".equalsIgnoreCase(url.getHost())
                    && url.getUserInfo()==null && (url.getPort()==-1 || url.getPort()==443);
        } catch (MalformedURLException error) { return false; }
    }

    static volatile long trialEndsAt;
    /** O plano deixa mais de um aparelho assistir ao mesmo tempo. */
    static volatile boolean severalScreens;

    static void updateProfile(JSONObject profile) {
        trialEndsAt=0;
        severalScreens=profile.optInt("telas",0)>1;
        if(!"teste".equals(profile.optString("tipo")))return;
        String iso=profile.optString("expira_em",profile.optString("validade_em"));
        try {
            SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.ROOT);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date expiry=fmt.parse(iso);
            if(expiry!=null)trialEndsAt=expiry.getTime();
        } catch(ParseException ignored) { }
    }

    public static String renewalQr(String plan) throws ApiException {
        try {
            if (plan == null || !plan.matches("quinzenal|mensal|trimestral|semestral|anual"))
                throw new ApiException(400, "Plano inválido.");
            JSONObject request = new JSONObject().put("plan", plan).put("direct", true);
            String url = tvPost("/api/tv/renewal/start", request, true, false).optString("url");
            String prefix = "https://assine.astralprime.com.br/?tv=1&plano=" + plan + "#renovar=";
            if (!url.startsWith(prefix) || !url.substring(prefix.length()).matches("[a-f0-9]{48}"))
                throw new ApiException(502, "QR de renovação indisponível.");
            return url;
        } catch (JSONException error) {
            throw new ApiException(400, "Plano inválido.");
        }
    }

    private static JSONObject tvPost(String route, JSONObject payload, boolean authenticated, boolean acceptsSession) throws ApiException {
        if (authenticated && cookie == null) resume();
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(BASE + route).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", UA);
            if (authenticated) connection.setRequestProperty("Cookie", accountCookies());
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                String message="";
                try { message=new JSONObject(readAll(connection.getErrorStream())).optString("erro"); }
                catch(Exception ignored){ }
                if(!message.isEmpty())throw new ApiException(status,message);
                throw new ApiException(status, status == 404 ? "Pareamento ainda indisponível no site." : "Não foi possível conectar ao serviço de TV agora.");
            }
            JSONObject data = new JSONObject(readAll(connection.getInputStream()));
            if (acceptsSession && data.optBoolean("ok")) {
                String username = data.optString("usuario");
                String session = extractSession(connection.getHeaderFields());
                if (session == null || !username.matches("[A-Za-z0-9._-]{3,80}"))
                    throw new ApiException(502, "O site não confirmou a sessão.");
                synchronized (Api.class) {
                    itemsCache.clear();
                    catsCache.clear();
                    recovery = null;
                    if (app != null) SessionVault.clear(app);
                    user = username;
                    Store.setAdultUnlocked(false);
                    cookie = session;
                    refreshRecovery(connection.getHeaderFields());
                    if (app != null) app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_USER, user).remove(K_PASS).apply();
                }
            }
            return data;
        } catch (ApiException error) {
            throw error;
        } catch (Exception error) {
            throw new ApiException(0, "Sem conexão com o serviço de TV.");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String nextString(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        r.skipValue();
        return null;
    }

    private static String readGenreLabels(JsonReader reader) throws IOException {
        if (reader.peek() == JsonToken.BEGIN_ARRAY) {
            StringBuilder labels = new StringBuilder();
            reader.beginArray();
            while (reader.hasNext()) {
                String label = readGenreLabels(reader);
                if (!label.isEmpty()) labels.append(label).append(", ");
            }
            reader.endArray();
            return labels.toString();
        }
        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
            String label = "";
            reader.beginObject();
            while (reader.hasNext()) {
                String field = reader.nextName();
                if (("name".equals(field) || "label".equals(field)) && reader.peek() == JsonToken.STRING)
                    label = reader.nextString();
                else reader.skipValue();
            }
            reader.endObject();
            return label;
        }
        if (reader.peek() == JsonToken.STRING) return reader.nextString();
        reader.skipValue();
        return "";
    }

    /** /api/info — detalhes de filme (vod_info), série (series_info) ou EPG curto do canal. */
    public static JSONObject info(String type, String id) throws ApiException {
        return get("/api/info?tipo=" + type + "&id=" + id, in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
    }

    public static class Play {
        public String url, fallback, format, direct;
    }

    /** /api/library — onde parou e Minha lista. Sessão vencida é refeita uma vez, como nas consultas. */
    static JSONObject library(JSONObject payload) throws ApiException {
        try { return tvPost("/api/library", payload, true, false); }
        catch (ApiException error) {
            if (error.code != 401) throw error;
            cookie = null;
            return tvPost("/api/library", payload, true, false);
        }
    }

    static void reportPlayback(String endpoint, JSONObject payload) {
        if (cookie == null) return;
        String path = "failure".equals(endpoint) ? "/api/playback/failure" : "/api/playback/activity";
        try { tvPost(path, payload, true, false); }
        catch (ApiException ignored) { /* A telemetria não interfere na reprodução. */ }
    }

    // Rota de canal ao vivo guardada por 30 min (por sessão): a troca começa a tocar sem esperar o
    // servidor. Os vizinhos são preparados com warm=1, que não conta como reprodução.
    private static final class PlayHit { final Play play; final String session; final long at;
        PlayHit(Play play, String session) { this.play = play; this.session = session; this.at = System.currentTimeMillis(); } }
    private static final Map<String, PlayHit> playCache = new ConcurrentHashMap<>();
    private static String playQuery(String type, String id, String ext) {
        return "/api/play?tipo=" + type + "&id=" + id + (ext != null && ext.matches("[a-z0-9]{2,5}") ? "&ext=" + ext : "") + "&direct=app";
    }
    public static Play cachedPlay(String type, String id, String ext) {
        if (!"live".equals(type)) return null;
        PlayHit h = playCache.get(playQuery(type, id, ext));
        if (h == null || cookie == null || !cookie.equals(h.session) || System.currentTimeMillis() - h.at > 30 * 60_000L) return null;
        return h.play;
    }
    public static void forgetPlay(String type, String id, String ext) { playCache.remove(playQuery(type, id, ext)); }
    private static void keepPlay(String type, String id, String ext, Play p, String session) {
        if (!"live".equals(type) || session == null) return;
        if (playCache.size() > 400) playCache.clear();
        playCache.put(playQuery(type, id, ext), new PlayHit(p, session));
    }
    public static void warmPlay(String type, String id, String ext) {
        if (!"live".equals(type) || cookie == null || cachedPlay(type, id, ext) != null) return;
        final String session = cookie;
        new Thread(() -> {
            try { Play p = fetchPlay(playQuery(type, id, ext) + "&warm=1"); keepPlay(type, id, ext, p, session); }
            catch (Exception ignored) { /* Só uma preparação: a troca pede a rota normalmente. */ }
        }, "warm-play").start();
    }

    /** /api/play — devolve a URL direta e a rota pelo proxy /media do próprio site (preferida). */
    public static Play play(String type, String id, String ext) throws ApiException {
        final String session = cookie;
        Play p = fetchPlay(playQuery(type, id, ext));
        keepPlay(type, id, ext, p, session);
        return p;
    }

    private static Play fetchPlay(String q) throws ApiException {
        JSONObject j = get(q, in -> {
            try { return new JSONObject(readAll(in)); } catch (Exception e) { return new JSONObject(); }
        });
        Play p = new Play();
        String direct = j.optString("url", null);
        p.url = direct != null && direct.startsWith("/") ? BASE + direct : direct;
        String fb = j.optString("fallback", null);
        p.fallback = fb != null && fb.startsWith("/") ? BASE + fb : fb;
        p.format = j.optString("format", "video");
        // Endereço da origem: o vídeo não passa pelo nosso servidor. As outras rotas assumem se ele falhar.
        String origin = j.optString("direct", "");
        p.direct = origin.startsWith("https://") ? origin : null;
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
