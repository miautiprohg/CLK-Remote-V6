package br.clk.remote

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("clk_remote", Context.MODE_PRIVATE)


    var mac: String
        get() = sp.getString("mac", "") ?: ""
        set(v) = sp.edit().putString("mac", v).apply()

    var ip: String
        get() = sp.getString("ip", "192.168.1.225") ?: "192.168.1.225"
        set(v) = sp.edit().putString("ip", v).apply()

    /** Chave de pareamento SSAP ("client-key"), gerada pela TV. */
    var clientKey: String
        get() = sp.getString("client_key", "") ?: ""
        set(v) = sp.edit().putString("client_key", v).apply()
}
