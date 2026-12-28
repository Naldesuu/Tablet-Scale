package com.naldo.gamepad

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Favorito exibido como capa na tela inicial do navegador. */
class Fav(
    val id: String, var title: String, var url: String,
    var color: Int, var cover: Boolean, var preset: String, // preset = id do preset do gamepad ("" = não mudar)
    var offline: Boolean = false // usa primeiro o que já está salvo no cache do navegador
)

object Favs {
    val palette = intArrayOf(
        0xFF1E88E5.toInt(), 0xFFE53935.toInt(), 0xFF43A047.toInt(), 0xFFFB8C00.toInt(),
        0xFF8E24AA.toInt(), 0xFF00ACC1.toInt(), 0xFFF4511E.toInt(), 0xFF546E7A.toInt())

    fun load(ctx: Context): MutableList<Fav> {
        val p = ctx.getSharedPreferences("gp", Context.MODE_PRIVATE)
        val s = p.getString("favs", null)
            ?: return mutableListOf()
        val out = mutableListOf<Fav>()
        try {
            val a = JSONArray(s)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Fav(o.getString("id"), o.getString("t"), o.getString("u"), o.getInt("c"),
                    o.optBoolean("cv", false), o.optString("p", ""), o.optBoolean("of", false)))
            }
        } catch (_: Exception) {}
        // remove os favoritos padrão antigos (se o endereço não foi alterado)
        val gone = out.filter {
            (it.id == "default1" && it.url.contains("hardwaretester.com")) ||
                (it.id == "default2" && it.url.contains("ported2browser.com"))
        }
        if (gone.isNotEmpty()) {
            out.removeAll(gone)
            gone.forEach { coverFile(ctx, it.id).delete(); srcFile(ctx, it.id).delete() }
            save(ctx, out)
        }
        return out
    }

    fun save(ctx: Context, list: List<Fav>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("t", it.title).put("u", it.url)
                .put("c", it.color).put("cv", it.cover).put("p", it.preset).put("of", it.offline))
        }
        ctx.getSharedPreferences("gp", Context.MODE_PRIVATE).edit().putString("favs", a.toString()).apply()
    }

    /** Imagem original (reduzida) guardada para poder reajustar o enquadramento depois. */
    fun srcFile(ctx: Context, id: String): File {
        val d = File(ctx.filesDir, "covers")
        d.mkdirs()
        return File(d, "${id}_src.jpg")
    }

    fun coverFile(ctx: Context, id: String): File {
        val d = File(ctx.filesDir, "covers")
        d.mkdirs()
        return File(d, "$id.jpg")
    }
}
