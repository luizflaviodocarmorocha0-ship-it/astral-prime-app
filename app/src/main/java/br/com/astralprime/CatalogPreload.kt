package br.com.astralprime

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pré-carregamento completo logo depois do login (como os players IPTV que abrem tudo na hora):
 * canais, filmes e séries baixam em paralelo e, já aqui, viram o que as telas mostram — lineup
 * de canais numerado, Top 10, coletâneas, plataformas, índice de busca e prateleiras do Kids.
 * A Home só abre com 100%; sem prazo de 5 s. Nas próximas aberturas os catálogos vêm do disco
 * (CatalogDisk) e tudo fica pronto em poucos segundos.
 */
internal object CatalogPreload {
    fun interface Progress { fun update(percent: Int, stage: String) }

    private class Stage(val weight: Int)

    // Pesos aproximados pelo custo real (download + montagem) de cada etapa. Somam 100.
    private val LIVE_CATS = Stage(4); private val LIVE_ITEMS = Stage(14); private val LIVE_LINEUP = Stage(10)
    private val MOVIE_CATS = Stage(4); private val MOVIE_ITEMS = Stage(20); private val MOVIE_READY = Stage(9)
    private val SERIES_CATS = Stage(4); private val SERIES_ITEMS = Stage(15); private val SERIES_READY = Stage(7)
    private val KIDS = Stage(5); private val COVERS = Stage(8)

    @JvmStatic
    @Throws(Api.ApiException::class, InterruptedException::class)
    fun run(context: Context, progress: Progress) {
        val app = context.applicationContext
        val started = SystemClock.elapsedRealtime()
        val done = AtomicInteger(0)
        val stageLabel = arrayOf("Preparando canais, filmes e séries")
        fun finish(stage: Stage, label: String) {
            val percent = done.addAndGet(stage.weight).coerceAtMost(100)
            synchronized(stageLabel) { stageLabel[0] = label }
            progress.update(percent, label)
        }

        // Três downloads em paralelo: rede e servidor são o gargalo, não a CPU.
        val pool = Executors.newFixedThreadPool(3)
        try {
            val tasks: List<Future<*>> = listOf(
                pool.submit<Unit> {
                    retrying("canais") { Api.categories("live") }; finish(LIVE_CATS, "Categorias de canais prontas")
                    retrying("canais") { Api.items("live") }; finish(LIVE_ITEMS, "Canais baixados")
                    retrying("canais") { Channels.load(app) }; finish(LIVE_LINEUP, "Canais organizados")
                },
                pool.submit<Unit> {
                    retrying("filmes") { Api.categories("movie") }; finish(MOVIE_CATS, "Categorias de filmes prontas")
                    retrying("filmes") { Api.items("movie") }; finish(MOVIE_ITEMS, "Filmes baixados")
                    retrying("filmes") { prepareVod("movie") }; finish(MOVIE_READY, "Filmes organizados")
                },
                pool.submit<Unit> {
                    retrying("séries") { Api.categories("series") }; finish(SERIES_CATS, "Categorias de séries prontas")
                    retrying("séries") { Api.items("series") }; finish(SERIES_ITEMS, "Séries baixadas")
                    retrying("séries") { prepareVod("series") }; finish(SERIES_READY, "Séries organizadas")
                },
            )
            for (task in tasks) {
                try { task.get() } catch (e: ExecutionException) { throw (e.cause as? Api.ApiException) ?: Api.ApiException(0, "Não foi possível preparar o catálogo. Tente de novo.") }
            }
            KidsScreen.prepare(app)
            finish(KIDS, "Astral Kids pronto")
            prefetchCovers(app)
            finish(COVERS, "Capas prontas")
            android.util.Log.i("AstralPreload", "catálogo pronto em ${SystemClock.elapsedRealtime() - started} ms")
        } finally {
            pool.shutdownNow()
        }
    }

    /** Tudo que Início, Filmes e Séries calculam ao abrir: feito aqui, uma vez. */
    private fun prepareVod(type: String) {
        val section = Catalog.load(type)
        Catalog.markPlatforms(section)
        Catalog.top(section, 10)
        Catalog.collections(section)
        for (platform in Catalog.platformsIn(section)) Catalog.itemsOf(section, platform)
        section.searchNames()
    }

    /** Até 3 tentativas para falha de rede ou servidor; sessão inválida volta na hora. */
    private fun <T> retrying(what: String, block: () -> T): T {
        var last: Api.ApiException? = null
        for (attempt in 0 until 3) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            try { return block() } catch (e: Api.ApiException) {
                if (!CatalogWarmup.isRetryable(e.code)) throw e
                last = e
                Thread.sleep(1500L * (attempt + 1))
            }
        }
        throw Api.ApiException(last?.code ?: 0, "Não foi possível carregar $what. Verifique a internet e tente de novo.")
    }

    /** Capas do Top 10, o destaque do Início e os primeiros canais abertos já em cache. */
    private fun prefetchCovers(app: Context) {
        val urls = ArrayList<Pair<String, Boolean>>()
        var heroBackdrop: String? = null
        for (type in arrayOf("movie", "series")) {
            val section = Catalog.peek(type) ?: continue
            val top = Catalog.top(section, 10)
            if (heroBackdrop == null) heroBackdrop = top.firstOrNull { !it.backdrop.isNullOrEmpty() }?.backdrop
            for (item in top) item.image?.let { urls.add(it to false) }
        }
        Channels.current()?.bucket("abertos")?.take(8)?.forEach { channel ->
            Channels.asItem(app, channel).image?.let { urls.add(it to true) }
        }
        val latch = CountDownLatch(urls.size + if (heroBackdrop != null) 1 else 0)
        val poster = Rows.compactArtworkWidth(app, false)
        val logo = Rows.compactArtworkWidth(app, true)
        heroBackdrop?.let { ImageLoader.prefetch(app, it, Ui.dp(app, 960f), false) { latch.countDown() } }
        for ((url, channel) in urls) ImageLoader.prefetch(app, url, if (channel) logo else poster, channel) { latch.countDown() }
        // Capa lenta não segura a entrada: no máximo 4 s; o resto termina em segundo plano.
        latch.await(4, TimeUnit.SECONDS)
    }
}
