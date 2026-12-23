package com.e03.launcher.core

import android.content.Context

/** 保养账本本地持久化：SharedPreferences `e03_service_ledger` 存单份 JSON。 */
object ServiceLedgerStore {
    private const val PREFS = "e03_service_ledger"
    private const val KEY = "ledger_json_v1"

    @Volatile
    private var ledger: ServiceLedger? = null

    fun get(context: Context): ServiceLedger {
        ledger?.let { return it }
        synchronized(this) {
            ledger?.let { return it }
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val loaded = ServiceLedger.fromJson(sp.getString(KEY, null))
            ledger = loaded
            return loaded
        }
    }

    fun save(context: Context) {
        val l = ledger ?: return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, l.toJson()).apply()
    }

    fun reset() {
        synchronized(this) { ledger = null }
    }
}
