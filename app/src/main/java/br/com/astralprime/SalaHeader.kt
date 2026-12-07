package br.com.astralprime

import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.util.Locale

/**
 * Destaque das salas de Filmes e Séries: selo e nome da sala, título grande, ficha (ano, temporada,
 * nota, duração, gênero), sinopse, botões Assistir · Detalhes · + e, à direita, a capa com o
 * trailer silencioso e o logo da plataforma. Detalhes vêm de /api/info com atraso curto.
 */
internal class SalaHeader(private val home: android.content.Context, private val series: Boolean) : FrameLayout(home) {

    /** Para onde o foco vai ao sair dos botões. */
    interface Exits {
        fun down()
        fun up(): Boolean
    }

    private val ui = Handler(Looper.getMainLooper())
    private val badge = Ui.text(home, "", 11f, Ui.INK, Ui.BOLD)
    private val room = Ui.text(home, "", 12f, 0xD9FFFFFF.toInt(), Ui.BOLD)
    private val title = Ui.text(home, "", 40f, Ui.TEXT, Ui.DISPLAY)
    private val meta = Ui.row(home)
    private val plot = Ui.text(home, "", 14f, 0xFFE4E1F0.toInt(), Ui.MEDIUM)
    private val play: TextView
    private val details: TextView
    private val favorite: TextView
    private val card = FrameLayout(home)
    private val cover = ImageView(home)
    private val preview = TitlePreview(home)
    private val cardLogo = ImageView(home)
    private val caption = Ui.text(home, "", 13f, Ui.TEXT, Ui.BOLD)
    private var sala = Sala.of(null, series)
    private var current: Item? = null
    private var pending: Runnable? = null
    var exits: Exits? = null

    init {
        clipChildren = false
        val line = Ui.row(home)
        line.clipChildren = false
        line.setPadding(0, 0, Ui.dp(home, 36f), 0)
        addView(line, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP))

        val text = Ui.column(home)
        text.gravity = Gravity.CENTER_VERTICAL
        text.clipChildren = false
        text.setPadding(Ui.dp(home, 4f), 0, Ui.dp(home, 28f), 0)
        line.addView(text, Ui.lp(0, Ui.MATCH, 0.63f))

        val kicker = Ui.row(home)
        kicker.gravity = Gravity.CENTER_VERTICAL
        badge.letterSpacing = 0.12f
        badge.setPadding(Ui.dp(home, 9f), Ui.dp(home, 4f), Ui.dp(home, 9f), Ui.dp(home, 4f))
        kicker.addView(badge, Ui.lp(Ui.WRAP, Ui.WRAP))
        room.letterSpacing = 0.24f
        room.setSingleLine(true)
        room.ellipsize = TextUtils.TruncateAt.END
        kicker.addView(room, Ui.lp(Ui.WRAP, Ui.WRAP))
        Ui.margins(room, Ui.dp(home, 12f), 0, 0, 0)
        text.addView(kicker, Ui.lp(Ui.MATCH, Ui.WRAP))

        title.maxLines = 1
        title.ellipsize = TextUtils.TruncateAt.END
        title.includeFontPadding = false
        if (android.os.Build.VERSION.SDK_INT >= 26)
            title.setAutoSizeTextTypeUniformWithConfiguration(22, 40, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        text.addView(title, Ui.lp(Ui.MATCH, Ui.dp(home, 50f)))
        Ui.margins(title, 0, Ui.dp(home, 10f), 0, 0)

        meta.gravity = Gravity.CENTER_VERTICAL
        text.addView(meta, Ui.lp(Ui.MATCH, Ui.dp(home, 24f)))
        Ui.margins(meta, 0, Ui.dp(home, 6f), 0, 0)

        plot.maxLines = 2
        plot.ellipsize = TextUtils.TruncateAt.END
        plot.setLineSpacing(Ui.dp(home, 3f).toFloat(), 1f)
        text.addView(plot, Ui.lp(Ui.MATCH, Ui.WRAP))
        Ui.margins(plot, 0, Ui.dp(home, 8f), 0, 0)

        val actions = Ui.row(home)
        actions.clipChildren = false
        text.addView(actions, Ui.lp(Ui.MATCH, Ui.WRAP))
        Ui.margins(actions, 0, Ui.dp(home, 14f), 0, 0)
        play = button(actions, "▶  Assistir", Ui.WRAP) {
            current?.let { preview.stop(); (home as? android.app.Activity)?.let { a -> Nav.playTitle(a, it) } }
        }
        details = button(actions, "Detalhes", Ui.WRAP) {
            current?.let { preview.stop(); (home as? android.app.Activity)?.let { a -> Nav.detail(a, it) } }
        }
        favorite = button(actions, "+", Ui.dp(home, 40f)) {
            current?.let { Store.toggleFavorite(home, it); updateFavorite() }
        }

        // Capa à direita: arte, trailer silencioso por cima, logo da plataforma e legenda.
        val side = FrameLayout(home)
        line.addView(side, Ui.lp(0, Ui.MATCH, 0.37f))
        card.clipToOutline = true
        card.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, Ui.dp(home, 14f).toFloat())
            }
        }
        val cardParams = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER)
        cardParams.setMargins(0, Ui.dp(home, 10f), 0, Ui.dp(home, 12f))
        side.addView(card, cardParams)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        card.addView(cover, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER))
        card.addView(preview, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER))
        val shade = View(home)
        shade.background = Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, 0x14000000, 0xD9000000.toInt())
        card.addView(shade, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.BOTTOM))
        cardLogo.scaleType = ImageView.ScaleType.FIT_CENTER
        cardLogo.adjustViewBounds = true
        cardLogo.background = Ui.round(0xD90A0A14.toInt(), Ui.dp(home, 7f).toFloat())
        cardLogo.setPadding(Ui.dp(home, 7f), Ui.dp(home, 5f), Ui.dp(home, 7f), Ui.dp(home, 5f))
        val logoParams = Ui.flp(Ui.WRAP, Ui.dp(home, 30f), Gravity.TOP or Gravity.START)
        logoParams.setMargins(Ui.dp(home, 12f), Ui.dp(home, 12f), 0, 0)
        card.addView(cardLogo, logoParams)
        caption.setShadowLayer(6f, 0f, 1f, 0xCC000000.toInt())
        val captionParams = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START)
        captionParams.setMargins(Ui.dp(home, 14f), 0, 0, Ui.dp(home, 12f))
        card.addView(caption, captionParams)
        setSala(sala)
    }

    private fun button(parent: LinearLayout, label: String, width: Int, action: () -> Unit): TextView {
        val b = Ui.text(home, label, 15f, Ui.TEXT, Ui.BOLD)
        b.gravity = Gravity.CENTER
        b.isFocusable = true
        b.isClickable = true
        if (width == Ui.WRAP) b.setPadding(Ui.dp(home, 20f), 0, Ui.dp(home, 20f), 0)
        parent.addView(b, Ui.lp(width, Ui.dp(home, 40f)))
        Ui.margins(b, 0, 0, Ui.dp(home, 10f), 0)
        b.setOnClickListener { action() }
        b.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.06f else 1f).scaleY(if (has) 1.06f else 1f).setDuration(110).start()
        }
        b.setOnKeyListener { _, key, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (key) {
                KeyEvent.KEYCODE_DPAD_DOWN -> { exits?.down(); true }
                KeyEvent.KEYCODE_DPAD_UP -> exits?.up() ?: false
                else -> false
            }
        }
        return b
    }

    /** Troca o visual para a sala escolhida (null = Todos). */
    fun setSala(s: Sala) {
        sala = s
        val r = Ui.dp(home, 9f).toFloat()
        badge.text = s.badge
        badge.setTextColor(s.onAccent)
        badge.background = Ui.round(s.accent, Ui.dp(home, 5f).toFloat())
        room.text = s.room
        play.setTextColor(s.onAccent)
        play.background = Ui.states(Ui.round(s.accent, r, Ui.TEXT, Ui.dp(home, 2f)), null, Ui.round(s.accent, r))
        val neutral = Ui.round(0x2EFFFFFF, r, 0x1FFFFFFF, Ui.dp(home, 1f))
        val ring = Ui.round(0x47FFFFFF, r, Ui.TEXT, Ui.dp(home, 2f))
        details.background = Ui.states(ring, null, neutral)
        favorite.background = Ui.states(Ui.round(0x47FFFFFF, r, Ui.TEXT, Ui.dp(home, 2f)), null,
            Ui.round(0x2EFFFFFF, r, 0x1FFFFFFF, Ui.dp(home, 1f)))
        card.background = Ui.fade(GradientDrawable.Orientation.TL_BR, Ui.alpha(s.accent, 0.55f), s.glow, s.base)
        val logo = Logos.platform(platformLabel(s))
        cardLogo.visibility = if (logo == null) GONE else VISIBLE
        if (logo != null) ImageLoader.load(cardLogo, logo, Ui.dp(home, 110f), android.R.color.transparent, true)
        val trailer = DevicePerformance.allowsVideoPreview(home)
        caption.text = when {
            s.name == null -> if (trailer) "Trailer em destaque" else "Capa em destaque"
            else -> (if (trailer) "Trailer · " else "Capa · ") + s.name
        }
    }

    private fun platformLabel(s: Sala): String? = when (s.name) {
        null -> null
        "Max" -> "HBO Max"
        "Apple TV" -> "Apple TV+"
        else -> s.name
    }

    fun focusPlay(): Boolean = visibility == VISIBLE && current != null && play.requestFocus()

    fun hasItem(): Boolean = current != null

    fun show(item: Item?) {
        if (item == null || ("movie" != item.type && "series" != item.type)) return
        if (current != null && current!!.key() == item.key() && current!!.progress == item.progress) return
        current = item
        title.text = cleanTitle(item.name)
        plot.text = item.plot ?: ""
        play.text = if (item.progress > 0f) "▶  Continuar" else "▶  Assistir"
        val episode = item.seriesId != null
        details.visibility = if (episode) GONE else VISIBLE
        favorite.visibility = if (episode) GONE else VISIBLE
        if (!episode) updateFavorite()
        fillMeta(item.year ?: yearOf(item.name), null, Hero.rating(item.rating), null, item.genre, item.name)
        showCover(item.backdrop, item.image)
        preview.show(item)
        pending?.let { ui.removeCallbacks(it) }
        val target = item
        pending = Runnable { fetch(target) }.also { ui.postDelayed(it, 350) }
    }

    private fun updateFavorite() {
        val it = current ?: return
        favorite.text = if (Store.isFavorite(home, it.type, it.id)) "✓" else "+"
    }

    private fun fetch(item: Item) {
        val key = Api.user() + ":" + item.key()
        infoCache.get(key)?.let { apply(item, it); return }
        Thread {
            try {
                val j = Api.info(item.type, item.id)
                infoCache.put(key, j)
                ui.post { apply(item, j) }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun apply(item: Item, j: JSONObject) {
        if (item !== current) return
        preview.details(item, j)
        val info = j.optJSONObject("info") ?: return
        val date = Hero.s(info, "releasedate", "releaseDate", "year")
        val year = if (date.length >= 4) date.substring(0, 4) else item.year ?: yearOf(item.name)
        val seasons = j.optJSONArray("seasons")?.length()?.takeIf { series && it > 0 }
            ?: j.optJSONObject("episodes")?.length()?.takeIf { series && it > 0 }
        val rating = Hero.rating(Hero.s(info, "rating")) ?: Hero.rating(item.rating)
        val duration = if (series) null else Hero.duration(info)
        fillMeta(year, seasons?.let { "T$it" }, rating, duration, Hero.s(info, "genre").ifEmpty { item.genre }, item.name)
        val p = Hero.s(info, "plot", "description")
        if (p.isNotEmpty()) plot.text = p
        Hero.backdropOf(info)?.let { showCover(it, item.image) }
    }

    /** Ficha no estilo das referências: "2025  T2  ★ 8.1  2h46min  [Drama]  [4K]". */
    private fun fillMeta(year: String?, season: String?, rating: String?, duration: String?, genre: String?, name: String?) {
        meta.removeAllViews()
        fun plain(t: String, color: Int = Ui.TEXT) {
            val v = Ui.text(home, t, 15f, color, Ui.BOLD)
            meta.addView(v, Ui.lp(Ui.WRAP, Ui.WRAP))
            Ui.margins(v, 0, 0, Ui.dp(home, 12f), 0)
        }
        fun tag(t: String) {
            val v = Ui.text(home, t, 11f, Ui.TEXT, Ui.BOLD)
            v.setPadding(Ui.dp(home, 7f), Ui.dp(home, 2f), Ui.dp(home, 7f), Ui.dp(home, 2f))
            v.background = Ui.round(0x00000000, Ui.dp(home, 5f).toFloat(), 0xB3FFFFFF.toInt(), Ui.dp(home, 1f))
            meta.addView(v, Ui.lp(Ui.WRAP, Ui.WRAP))
            Ui.margins(v, 0, 0, Ui.dp(home, 8f), 0)
        }
        year?.takeIf { it.isNotBlank() }?.let { plain(it) }
        season?.let { plain(it) }
        rating?.let { plain("★ $it", if (sala.name == null || sala.accent == 0xFFF2F2F2.toInt()) Ui.GOLD else sala.accent) }
        duration?.let { plain(it) }
        genre?.split(',', '/', '|')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 18 }?.let { tag(it) }
        val n = name.orEmpty()
        if (Rx.m(n, "(?i).*\\b(4k|uhd)\\b.*")) tag("4K")
        if (Rx.m(n, "(?i).*(\\[l\\]|legendad).*")) tag("LEG")
    }

    private fun showCover(landscape: String?, poster: String?) {
        val art = landscape?.takeIf { it.isNotEmpty() && !it.startsWith(ImageLoader.ASSET) } ?: poster
        if (art == null || art.startsWith(ImageLoader.ASSET)) { cover.setImageDrawable(null); return }
        ImageLoader.load(cover, art, Ui.dp(home, 420f), 0, false)
    }

    fun stopPreview() = preview.stop()

    fun release() {
        pending?.let { ui.removeCallbacks(it) }
        preview.dispose()
    }

    companion object {
        private val infoCache = LruCache<String, JSONObject>(120)

        /** "Duna: Parte Dois (2024) [L]" → "DUNA: PARTE DOIS". */
        @JvmStatic
        fun cleanTitle(name: String?): String {
            var n = name.orEmpty()
            n = Rx.all(n, "(?i)\\s*\\[[^\\]]*\\]", "")
            n = Rx.all(n, "\\s*\\((19|20)\\d{2}\\)\\s*$", "")
            n = Rx.all(n, "(?i)\\s*\\b(4k|uhd|fhd|hd)\\b\\s*$", "")
            return n.trim().uppercase(Locale.ROOT)
        }

        private fun yearOf(name: String?): String? =
            Regex("\\((19|20)\\d{2}\\)").find(name.orEmpty())?.value?.trim('(', ')')
    }
}
