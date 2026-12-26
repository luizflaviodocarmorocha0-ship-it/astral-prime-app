package br.com.astralprime

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.os.Build
import android.view.Display

/** O que o aparelho aguenta: prévias, tamanho das reservas de memória e canais em 4K. */
internal object DevicePerformance {
    @Volatile private var economy: Boolean? = null
    @Volatile private var uhd: Boolean? = null

    /** 4K vale a pena quando a tela tem essa definição e o aparelho decodifica HEVC nesse tamanho. */
    @JvmStatic
    fun shows4k(context: Context): Boolean = uhd ?: (hasUhdScreen(context) && decodesUhd()).also { uhd = it }

    private fun hasUhdScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 23) return false
        val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY)
        return display?.supportedModes.orEmpty().any { maxOf(it.physicalWidth, it.physicalHeight) >= 3840 }
    }

    /** Há aparelho em que a própria lista de decodificadores falha: na dúvida, fica sem 4K. */
    private fun decodesUhd(): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
            // Os decodificadores "google" e "android" são por software: não dão conta de 4K.
            !codec.isEncoder && !codec.name.startsWith("OMX.google.") && !codec.name.startsWith("c2.android.") &&
                codec.supportedTypes.any { it.equals("video/hevc", true) } &&
                codec.getCapabilitiesForType("video/hevc").videoCapabilities?.areSizeAndRateSupported(3840, 2160, 30.0) == true
        }
    }.getOrDefault(false)

    /** Vídeo que toca sozinho: só com folga de memória e fora da internet do celular. */
    @JvmStatic
    fun allowsVideoPreview(context: Context): Boolean {
        if (isEconomy(context)) return false
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return !connectivity.isActiveNetworkMetered
    }

    @JvmStatic
    fun isEconomy(context: Context): Boolean {
        economy?.let { return it }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val memory = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(memory)
        val lowRam = manager.isLowRamDevice || manager.memoryClass <= 96 || memory.totalMem <= 1_600_000_000L
        return lowRam.also { economy = it }
    }
}
