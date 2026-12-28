package com.naldo.gamepad

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Logger.init(this)
        // grava no log (e mostra na tela inicial) qualquer erro que feche o app
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val trace = android.util.Log.getStackTraceString(e).lines().take(12).joinToString(" | ")
                Logger.log("ERRO FATAL em ${t.name}: $trace")
                getSharedPreferences("gp", MODE_PRIVATE).edit()
                    .putString("last_crash", "O app fechou por um erro: ${e.javaClass.simpleName}: ${e.message}")
                    .commit()
            } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }
}
