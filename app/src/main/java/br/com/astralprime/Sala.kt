package br.com.astralprime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * "Sala" de cada plataforma em Filmes e Séries (referências do usuário de 07/12/2026): selo
 * ("SÓ NA NETFLIX"), nome da sala, cor de destaque, brilho do fundo e a primeira prateleira.
 * `null` = aba Todos, no visual Astral Prime e sem citar plataforma.
 */
internal class Sala private constructor(
    @JvmField val badge: String,
    @JvmField val room: String,
    @JvmField val name: String?,
    @JvmField val accent: Int,
    @JvmField val glow: Int,
    @JvmField val base: Int,
    @JvmField val rowTitle: String,
    @JvmField val rowNote: String,
    @JvmField val ranked: Boolean,
    @JvmField val fresh: Boolean,
    @JvmField val curtain: Boolean,
) {
    /** Texto legível sobre a cor de destaque (escuro em dourado, branco ou prata). */
    @JvmField val onAccent: Int = if (luminance(accent) > 0.55f) 0xFF15110A.toInt() else Color.WHITE

    fun background(): Drawable = GlowDrawable(base, glow, curtain)

    companion object {
        /** Nome sem ano, qualidade ou etiquetas, para não repetir o mesmo título no Top 10. */
        @JvmStatic
        fun cleanTitle(name: String?): String {
            var n = name.orEmpty()
            n = Rx.all(n, "(?i)\\s*\\[[^\\]]*\\]", "")
            n = Rx.all(n, "\\s*\\((19|20)\\d{2}\\)\\s*$", "")
            n = Rx.all(n, "(?i)\\s*\\b(4k|uhd|fhd|hd)\\b\\s*$", "")
            return n.trim().uppercase(java.util.Locale.ROOT)
        }

        @JvmStatic
        fun of(platform: String?, series: Boolean): Sala {
            val kind = if (series) "séries" else "filmes"
            fun sala(badge: String, room: String, name: String, accent: Long, glow: Long, base: Long,
                     title: String, note: String = "$kind da plataforma", ranked: Boolean = false,
                     fresh: Boolean = false, curtain: Boolean = false) =
                Sala(badge, room, name, accent.toInt(), glow.toInt(), base.toInt(), title, note, ranked, fresh, curtain)
            return when (platform) {
                "Netflix" -> sala("SÓ NA NETFLIX", "SALA NETFLIX", "Netflix", 0xFFE50914, 0xFF6E0A12, 0xFF0A0607,
                    "Top 10 na Netflix", ranked = true)
                "HBO Max" -> sala("SÓ NA MAX", "SALA MAX", "Max", 0xFF4D62FF, 0xFF1B2A86, 0xFF060A1D,
                    "Destaques Max", "$kind em alta")
                "Globoplay" -> sala(if (series) "NOVELAS E SÉRIES" else "GLOBOPLAY", "SALA GLOBOPLAY", "Globoplay",
                    0xFFFF4A2B, 0xFF6A2410, 0xFF0E0807, "Em alta no Globoplay",
                    if (series) "novelas e séries" else "filmes da plataforma")
                "Prime Video" -> sala("PRIME ORIGINAL", "SALA PRIME VIDEO", "Prime Video", 0xFF1A98FF, 0xFF0B4A6B, 0xFF07121B,
                    "Originais Prime")
                "Disney+" -> sala("DISNEY+", "SALA DISNEY+", "Disney+", 0xFF3D7BFF, 0xFF16307A, 0xFF060A1C,
                    "Para toda a família", "animações, Marvel e Star Wars")
                "Apple TV+" -> sala("ORIGINAL", "SALA APPLE TV", "Apple TV", 0xFFF2F2F2, 0xFF3A3A42, 0xFF0C0C0E,
                    "Originais Apple TV", "só títulos da plataforma")
                "Paramount+" -> sala("PARAMOUNT+", "SALA PARAMOUNT+", "Paramount+", 0xFF2F7BFF, 0xFF0E3A8A, 0xFF050B1F,
                    "Em alta na Paramount+")
                "Looke" -> sala("CINEMA", "SALA LOOKE", "Looke", 0xFF2FA8FF, 0xFF0D4D6E, 0xFF071219,
                    "Coleção Looke")
                "Telecine" -> sala("ESTREIA", "SALA TELECINE", "Telecine", 0xFFE52A3A, 0xFF5E0E1B, 0xFF0D0608,
                    "Estreias Telecine", "$kind recém-chegados", ranked = true, fresh = true, curtain = true)
                "Universal+" -> sala("UNIVERSAL+", "SALA UNIVERSAL+", "Universal+", 0xFFD8DAE6, 0xFF3A3C4A, 0xFF0D0D12,
                    if (series) "Séries Universal+" else "Filmes Universal+")
                "Crunchyroll" -> sala("SIMULCAST", "SALA CRUNCHYROLL · SÓ ANIMES", "Crunchyroll", 0xFFFF7A1A, 0xFF6A2E08, 0xFF100A06,
                    "Animes em alta", "dublados e legendados")
                "Star+" -> sala("STAR+", "SALA STAR+", "Star+", 0xFFFF4F8B, 0xFF5E1634, 0xFF0D0712, "Destaques Star+")
                else -> Sala("EM ALTA", "TODAS AS PLATAFORMAS", null, Ui.GOLD, 0xFF4A3A1E.toInt(), 0xFF09081A.toInt(),
                    if (series) "Top 10 séries de hoje" else "Top 10 filmes de hoje", "um destaque de cada plataforma",
                    ranked = true, fresh = false, curtain = false)
            }
        }

        private fun luminance(color: Int): Float =
            (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f
    }
}

/** Fundo da sala: cor escura com brilho no alto (e cortina discreta no Telecine). */
internal class GlowDrawable(private val base: Int, private val glow: Int, private val curtain: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stripes = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)
        paint.shader = RadialGradient(w * 0.6f, -h * 0.12f, maxOf(w, h) * 0.78f,
            intArrayOf(glow, Ui.alpha(glow, 0.38f), 0x00000000), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        if (curtain) {
            val step = w / 46f
            stripes.shader = LinearGradient(0f, 0f, step, 0f, intArrayOf(0x16000000, 0x0AFFFFFF, 0x16000000),
                null, Shader.TileMode.REPEAT)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawColor(base)
        canvas.drawRect(b, paint)
        if (curtain) canvas.drawRect(b, stripes)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
