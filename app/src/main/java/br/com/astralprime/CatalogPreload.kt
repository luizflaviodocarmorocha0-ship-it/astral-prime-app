package br.com.astralprime

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Pré-carregamento completo logo depois do login (como os players IPTV que abrem tudo na hora):
 * canais, filmes e séries baixam em paralelo e, já aqui, viram o que as telas mostram — lineup
 * de canais numerado, Top 10, coletâneas, plataformas, índice de busca e prateleiras do Kids.
 * A Home só abre com 100%; sem prazo de 5 s. Nas próximas aberturas os catálogos vêm do disco
 * (CatalogDisk) e tudo fica pronto em poucos segundos.
 */
internal object CatalogPreload {
    /**
     * Andamento real por parte, cada uma de 0 a 1, na ordem da tela de carregamento:
     * [canais, filmes, séries, Kids, finalização]. A tela mostra as fases em sequência.
     */
    fun interface Progress { fun update(parts: FloatArray) }

    const val LIVE = 0; const val MOVIE = 1; const val SERIES = 2; const val KIDS = 3; const val FINAL = 4

    @JvmStatic
    @Throws(Api.ApiException::class, InterruptedException::class)
    fun run(context: Context, progress: Progress) {
        val app = context.applicationContext
        val started = SystemClock.elapsedRealtime()
        val parts = FloatArray(5)
        fun mark(part: Int, value: Float) {
            val copy = synchronized(parts) { parts[part] = maxOf(parts[part], value); parts.copyOf() }
            progress.update(copy)
        }

        // Três downloads em paralelo: rede e servidor são o gargalo, não a CPU.
        val pool = Executors.newFixedThreadPool(3)
        try {
            val tasks: List<Future<*>> = listOf(
                pool.submit<Unit> {
                    retrying("canais") { Api.categories("live") }; mark(LIVE, 0.15f)
                    retrying("canais") { counted(app, "live", 0.15f, 0.6f) { f -> mark(LIVE, f) } }; mark(LIVE, 0.6f)
                    retrying("canais") { Channels.load(app) }; mark(LIVE, 1f)
                },
                pool.submit<Unit> {
                    retrying("filmes") { Api.categories("movie") }; mark(MOVIE, 0.15f)
                    retrying("filmes") { counted(app, "movie", 0.15f, 0.65f) { f -> mark(MOVIE, f) } }; mark(MOVIE, 0.65f)
                    retrying("filmes") { prepareVod("movie") }; mark(MOVIE, 1f)
                },
                pool.submit<Unit> {
                    retrying("séries") { Api.categories("series") }; mark(SERIES, 0.15f)
                    retrying("séries") { counted(app, "series", 0.15f, 0.65f) { f -> mark(SERIES, f) } }; mark(SERIES, 0.65f)
                    retrying("séries") { prepareVod("series") }; mark(SERIES, 1f)
                },
            )
            for (task in tasks) {
                try { task.get() } catch (e: ExecutionException) { throw (e.cause as? Api.ApiException) ?: Api.ApiException(0, "Não foi possível preparar o catálogo. Tente de novo.") }
            }
            DevicePerformance.shows4k(app) // a consulta demora um pouco: a resposta já fica pronta para as listas
            KidsScreen.shelves(Catalog.load("movie"), Catalog.load("series"))
            mark(KIDS, 1f)
            prefetchCovers(app)
            mark(FINAL, 1f)
            android.util.Log.i("AstralPreload", "catálogo pronto em ${SystemClock.elapsedRealtime() - started} ms")
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Baixa e lê o catálogo informando o andamento pela quantidade de itens já lidos, comparada
     * com o tamanho da última vez (ou uma estimativa na primeira) — a barra anda junto com o download.
     */
    private fun counted(app: Context, type: String, from: Float, to: Float, report: (Float) -> Unit): List<Item> {
        val prefs = app.getSharedPreferences("catalog_sizes", Context.MODE_PRIVATE)
        val expected = prefs.getInt(type, when (type) { "live" -> 4000; "series" -> 6000; else -> 20000 }).coerceAtLeast(500)
        Api.parseProgress.set(Api.ParseProgress { n -> report(from + (to - from) * minOf(0.97f, n.toFloat() / expected)) })
        try {
            val list = Api.items(type)
            prefs.edit().putInt(type, list.size).apply()
            return list
        } finally {
            Api.parseProgress.remove()
        }
    }

    /** Tudo que Início, Filmes e Séries calculam ao abrir: feito aqui, uma vez. */
    private fun prepareVod(type: String) {
        val section = Catalog.load(type)
        Catalog.today(section)
        if (!section.series()) Franchises.collections(section)
        for (platform in Catalog.platformsIn(section)) Catalog.top(section, platform, 10)
        section.searchNames()
    }

    /** Até 3 tentativas para falha de rede ou servidor; sessão inválida volta na hora. */
    private fun <T> retrying(what: String, block: () -> T): T {
        var last: Api.ApiException? = null
        for (attempt in 0 until 3) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            try { return block() } catch (e: Api.ApiException) {
                if (e.code != 0 && e.code != 408 && e.code != 429 && e.code !in 500..599) throw e
                last = e
                Thread.sleep(1500L * (attempt + 1))
            }
        }
        throw Api.ApiException(last?.code ?: 0, "Não foi possível carregar $what. Verifique a internet e tente de novo.")
    }

    /** Capas do Top 10 e o fundo do destaque do Início já em cache. */
    private fun prefetchCovers(app: Context) {
        val top = arrayOf("movie", "series").flatMap { type -> Catalog.peek(type)?.let { Catalog.today(it) } ?: emptyList() }
        val posters = top.mapNotNull { it.image }
        val backdrop = top.firstOrNull()?.backdrop?.takeIf { it.isNotEmpty() }
        val latch = CountDownLatch(posters.size + if (backdrop != null) 1 else 0)
        backdrop?.let { ImageLoader.prefetch(app, it, Hero.artworkWidth(app), false) { latch.countDown() } }
        for (poster in posters) ImageLoader.prefetch(app, poster, Rows.artworkWidth(app, false), false) { latch.countDown() }
        // Capa lenta não segura a entrada: no máximo 4 s; o resto termina em segundo plano.
        latch.await(4, TimeUnit.SECONDS)
    }
}
