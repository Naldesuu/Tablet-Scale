package com.naldo.gamepad

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.webkit.WebView
import rikka.shizuku.Shizuku

object Diag {
    fun batteryIgnored(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    } catch (_: Exception) { false }

    fun adbOn(ctx: Context): Boolean = try {
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
    } catch (_: Exception) { false }

    fun shizukuRunning(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }

    fun shizukuPerm(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    fun webViewVersion(): String = try { WebView.getCurrentWebViewPackage()?.versionName ?: "?" } catch (_: Throwable) { "?" }

    fun appVersion(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }

    fun report(ctx: Context): String {
        val p = ctx.getSharedPreferences("gp", Context.MODE_PRIVATE)
        fun yn(b: Boolean) = if (b) "sim" else "não"
        return buildString {
            appendLine("Gamelo ${appVersion(ctx)}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("WebView ${webViewVersion()}")
            appendLine("Sobreposição permitida: ${yn(Settings.canDrawOverlays(ctx))}")
            appendLine("Otimização de bateria desativada para o app: ${yn(batteryIgnored(ctx))}")
            appendLine("Depuração USB (ADB) ligada: ${yn(adbOn(ctx))}")
            appendLine("Shizuku rodando: ${yn(shizukuRunning())} · permissão: ${yn(shizukuPerm())}")
            appendLine(KeyInjector.status)
            appendLine("Serviço do gamepad ativo: ${yn(OverlayService.alive)}")
            appendLine("Último sinal de vida: ${Logger.time(p.getLong("hb", 0L))}")
            val u = p.getString("last_unexpected", "") ?: ""
            if (u.isNotEmpty()) appendLine(u)
            appendLine("--- últimas 60 linhas do log ---")
            appendLine(Logger.tail(60))
        }
    }
}
