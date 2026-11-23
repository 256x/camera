package fumi.day.literalcamera

import android.content.Context
import androidx.core.content.edit

/** 永続化する撮影設定。 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mono: Boolean
        get() = prefs.getBoolean("mono", false)
        set(v) = prefs.edit { putBoolean("mono", v) }

    var grid: Boolean
        get() = prefs.getBoolean("grid", false)
        set(v) = prefs.edit { putBoolean("grid", v) }

    var shutterSound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) = prefs.edit { putBoolean("sound", v) }

    /** ImageCapture.FLASH_MODE_* (AUTO=0, ON=1, OFF=2) */
    var flashMode: Int
        get() = prefs.getInt("flash", 2)
        set(v) = prefs.edit { putInt("flash", v) }

    /** 解像度プリセットのindex(0=最大) */
    var resolution: Int
        get() = prefs.getInt("resolution", 0)
        set(v) = prefs.edit { putInt("resolution", v) }

    /** 最後に撮った写真のURI(再起動後もサムネを出すため)。 */
    var lastPhoto: String?
        get() = prefs.getString("lastPhoto", null)
        set(v) = prefs.edit { putString("lastPhoto", v) }
}
