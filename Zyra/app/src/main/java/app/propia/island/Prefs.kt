package app.propia.island

import android.content.Context

object Prefs {
    const val ENABLED = "enabled"
    const val HIDE_ORIGINALS = "hide_originals"
    const val KEEP_MESSAGES = "keep_messages"
    const val HIDE_LANDSCAPE = "hide_landscape"

    private val DEFAULT_EXCLUDED = setOf("android", "com.android.systemui")

    private fun sp(c: Context) = c.getSharedPreferences("island", Context.MODE_PRIVATE)

    fun bool(c: Context, key: String, def: Boolean): Boolean = sp(c).getBoolean(key, def)
    fun setBool(c: Context, key: String, v: Boolean) = sp(c).edit().putBoolean(key, v).apply()

    fun enabled(c: Context) = bool(c, ENABLED, true)
    fun hideOriginals(c: Context) = bool(c, HIDE_ORIGINALS, true)
    fun keepMessages(c: Context) = bool(c, KEEP_MESSAGES, false)
    fun hideInLandscape(c: Context) = bool(c, HIDE_LANDSCAPE, false)

    fun excluded(c: Context): Set<String> =
        sp(c).getStringSet("excluded", null)?.toSet() ?: DEFAULT_EXCLUDED

    fun setExcluded(c: Context, s: Set<String>) =
        sp(c).edit().putStringSet("excluded", HashSet(s)).apply()
}
