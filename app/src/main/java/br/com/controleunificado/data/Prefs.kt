package br.com.controleunificado.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("controle_unificado", Context.MODE_PRIVATE)

    private fun str(key: String) = sp.getString(key, "") ?: ""
    private fun put(key: String, value: String) = sp.edit().putString(key, value).apply()

    var fireIp: String
        get() = str("fire_ip")
        set(v) = put("fire_ip", v)

    var samsungIp: String
        get() = str("samsung_ip")
        set(v) = put("samsung_ip", v)

    var samsungToken: String
        get() = str("samsung_token")
        set(v) = put("samsung_token", v)

    var samsungMac: String
        get() = str("samsung_mac")
        set(v) = put("samsung_mac", v)

    var navTarget: String
        get() = str("nav_target")
        set(v) = put("nav_target", v)
}
