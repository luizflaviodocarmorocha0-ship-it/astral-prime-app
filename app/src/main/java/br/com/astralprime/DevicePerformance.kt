package br.com.astralprime

import android.app.ActivityManager
import android.content.Context

internal object DevicePerformance {
    @Volatile private var economy: Boolean? = null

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
