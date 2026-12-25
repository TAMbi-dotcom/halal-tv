package dev.couchtv.ontv

import android.content.Context
import android.content.res.Configuration
import org.json.JSONObject
import java.util.Locale

/** The app's own words (res/values-*) in the language chosen on the home, which can differ from the TV's. */
object Words {
    /** What the home page keeps in Home settings, Language ("ru", "sr-Latn-RS"); null: the TV's own language. */
    private fun chosen(c: Context): String? = runCatching {
        c.getSharedPreferences("page", Context.MODE_PRIVATE).getString("tvhome.settings", null)
            ?.let { JSONObject(it).optJSONObject("s")?.optString("lang") }?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun context(c: Context): Context {
        val tag = chosen(c) ?: return c
        val conf = Configuration(c.resources.configuration)
        val l = Locale.forLanguageTag(tag)
        conf.setLocale(l); conf.setLayoutDirection(l)
        return c.createConfigurationContext(conf)
    }

    fun get(c: Context, id: Int, vararg args: Any): String = context(c).getString(id, *args)
}
