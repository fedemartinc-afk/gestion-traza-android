package com.gestiontraza.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ActualizacionInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notas: String
)

/**
 * Consulta el último release publicado en GitHub y compara su versión contra la
 * instalada. El release debe traer, además del APK, un asset "version.json" con
 * {"versionCode": N, "versionName": "X.Y", "notas": "..."} — lo sube el mismo
 * proceso que publica el release (no alcanza con el nombre de la etiqueta/tag,
 * que no siempre cambia en cada publicación).
 *
 * Los dos archivos se piden por su enlace directo de descarga y no por la API de GitHub: la API permite
 * solo 60 consultas por hora por conexión y, al agotarse, el aviso dejaba de aparecer.
 */
object ActualizacionChecker {
    private const val BASE = "https://github.com/fedemartinc-afk/gestion-traza-android/releases/latest/download/"
    private const val ASSET_APK = "Gestion-traza.apk"
    private const val ASSET_VERSION = "version.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /** null si no hay una versión más nueva, o si no se pudo consultar — un error de
     *  red acá nunca debe interrumpir al usuario, es solo un aviso opcional. */
    suspend fun verificar(versionCodeActual: Int): ActualizacionInfo? = withContext(Dispatchers.IO) {
        try {
            val version = obtenerJson(BASE + ASSET_VERSION) ?: return@withContext null
            val remoto = version.optInt("versionCode", -1)
            if (remoto <= versionCodeActual) return@withContext null
            ActualizacionInfo(
                versionCode = remoto,
                versionName = version.optString("versionName", ""),
                apkUrl = BASE + ASSET_APK,
                notas = version.optString("notas", "")
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun obtenerJson(url: String): JSONObject? {
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            return runCatching { JSONObject(body) }.getOrNull()
        }
    }
}
