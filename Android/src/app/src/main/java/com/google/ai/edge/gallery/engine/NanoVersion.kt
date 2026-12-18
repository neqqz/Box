package com.google.ai.edge.gallery.engine

import android.os.Build

/** Best-effort Gemini Nano generation label for the device (device table taken from APK 3.5.8). */
object NanoVersion {
  private val v4 = listOf("Galaxy Z Fold8 Ultra", "Galaxy Z Fold8", "Galaxy Z Flip8")
  private val v3 = listOf(
    "OnePlus 15R", "OnePlus 15", "Magic 8 Pro", "iQOO 15", "Legion Tab", "Idea Tab Pro",
    "Find X9 Pro", "Find X9", "Find X8 Pro", "Find X8", "Reno 14 Pro", "Reno 15 Pro Mini",
    "Reno 15 Pro Max", "Reno 15 Pro", "realme GT 7T", "Galaxy S26 Ultra", "Galaxy S26+",
    "Galaxy S26", "AQUOS R11", "Xperia 1 VIII", "vivo X300 Pro", "vivo X300", "vivo X200T",
    "vivo X200 Pro", "vivo X200",
  )
  private val v2 = listOf(
    "Xiaomi 14T Pro", "Xiaomi Pad Mini", "Magic V5", "Magic 7 Pro", "Magic 7", "iQOO 13",
    "Razr 60 Ultra", "Razr Ultra 2025", "OnePlus 13s", "OnePlus 13", "Find N5", "POCO F7 Ultra",
    "POCO F8 Ultra", "POCO F8 Pro", "POCO X7 Pro", "POCO X8 Pro", "realme GT 7 Pro",
    "Galaxy Z TriFold", "Galaxy Z Fold7", "vivo X200 FE", "vivo T4 Ultra", "Xiaomi 17 Ultra",
    "Xiaomi 17", "Xiaomi 15 Ultra", "Xiaomi 15T Pro", "Xiaomi 15T", "Xiaomi 15",
  )

  /** shortcut: matches Build.MODEL marketing names only, upgrade by also reading the device-name setting. */
  fun label(): String? {
    val model = Build.MODEL ?: return null
    Regex("Pixel (\\d+)").find(model)?.let {
      return when (val gen = it.groupValues[1].toInt()) {
        in 10..Int.MAX_VALUE -> "Nano v4 (Pixel)"
        9 -> "Nano v3 (Pixel)"
        else -> "Pixel $gen (legacy Nano)"
      }
    }
    fun hit(list: List<String>) = list.any { model.contains(it, ignoreCase = true) }
    return when {
      hit(v4) -> "Nano v4 (OEM)"
      hit(v3) -> "Nano v3 (OEM)"
      hit(v2) -> "Nano v2 (OEM)"
      else -> null
    }
  }
}
