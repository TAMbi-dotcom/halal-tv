package dev.couchtv.ontv

/**
 * Which web pages may talk to this TV's server (Server.kt). A page on the internet that someone on the home Wi-Fi has open
 * must not reach the TV, not even by giving its own name the TV's address (DNS rebinding). Plain Kotlin, tested on a
 * computer. The rules are couch-tv's (#386).
 */
object RequestRules {
    /** The Host the request was sent to is this TV: an address, or a name that only a home network can give. */
    fun ownHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase() ?: return false
        val name = if (h.startsWith("[")) h.substringAfter('[').substringBefore(']') else if (h.count { it == ':' } == 1) h.substringBeforeLast(':') else h
        if (name.isEmpty()) return false
        if (name == "localhost" || name == "::1") return true
        if ('.' !in name && ':' !in name) return name.all { it.isLetterOrDigit() || it == '-' || it == '_' }   // "mibox": the router's own name for it
        if (HOME_NAMES.any { name.endsWith(it) }) return true
        val ip4 = Regex("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})").matchEntire(name)?.groupValues?.drop(1)?.all { it.toInt() <= 255 } == true
        val ip6 = h.startsWith("[") && name.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }
        return ip4 || ip6
    }

    /** Endings a router gives at home and nobody can own on the internet. */
    private val HOME_NAMES = listOf(".local", ".lan", ".home.arpa", ".home", ".localdomain", ".internal")

    /** No Origin (a plain page or picture), or the page that asks came from this same server. */
    fun sameOrigin(origin: String?, host: String?): Boolean {
        val o = origin?.trim()?.lowercase() ?: return true
        if (!o.startsWith("http://") && !o.startsWith("https://")) return false
        return o.substringAfter("://").substringBefore('/') == host?.trim()?.lowercase()
    }

    /** A POST with something in it must say it is JSON: a form on another site cannot, not without asking first. */
    fun isJson(contentType: String?): Boolean = contentType?.substringBefore(';')?.trim()?.lowercase() == "application/json"
}
