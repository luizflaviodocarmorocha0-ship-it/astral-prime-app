package br.com.astralprime

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager

internal object DevicePerformance {
    @Volatile private var economy: Boolean? = null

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
