package com.e03.launcher.core

import android.content.Context

/** 行程账本本地持久化：SharedPreferences `e03_trip_ledger` 存单份 JSON，懒加载 + 显式保存。 */
object TripLedgerStore {
    private const val PREFS = "e03_trip_ledger"
    private const val KEY = "ledger_json_v1"

    @Volatile
    private var ledger: TripLedger? = null

    fun get(context: Context): TripLedger {
        ledger?.let { return it }
        synchronized(this) {
            ledger?.let { return it }
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val loaded = TripLedger.fromJson(sp.getString(KEY, null))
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
