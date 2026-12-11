package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.app.WallpaperManager

/** Which wallpaper `set_wallpaper` replaces, with Android's `WallpaperManager` flags. */
enum class WallpaperTarget(
    val wireName: String,
    val flags: Int,
) {
    HOME("home", WallpaperManager.FLAG_SYSTEM),
    LOCK("lock", WallpaperManager.FLAG_LOCK),
    BOTH("both", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
    ;

    companion object {
        /** The target named [wireName], or null for any other name. */
        fun fromWireName(wireName: String): WallpaperTarget? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** The image a wallpaper was set from: its size in pixels and in bytes. */
data class WallpaperImage(
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)

/**
 * Sets the device wallpaper from an image file in a storage location or from an HTTP(S) URL. Both obey the
 * configured file size limit; a URL also obeys every download setting of `download_from_url`.
 */
interface WallpaperSetter {
    /** Sets the image at [path] of the storage location [locationId] as the wallpaper of [target]. */
    suspend fun setFromFile(
        locationId: String,
        path: String,
        target: WallpaperTarget,
    ): WallpaperImage

    /** Downloads the image at [url] and sets it as the wallpaper of [target]. */
    suspend fun setFromUrl(
        url: String,
        target: WallpaperTarget,
    ): WallpaperImage
}
