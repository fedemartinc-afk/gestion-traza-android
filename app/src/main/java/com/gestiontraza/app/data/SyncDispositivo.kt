package com.gestiontraza.app.data

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * "Sesiones en dispositivos" de la web: sube las sesiones guardadas en este teléfono. La web no puede entrar al teléfono, así que
 * es la app la que manda: al volver a Inicio y cada ~15 minutos (para atender el botón "Sincronizar" de la web). Solo si el
 * usuario tiene el módulo habilitado, y solo cuando algo cambió o la web lo pidió. Va a la cuenta activa.
 */
object SyncDispositivo {
    private const val PREFS = "sync_dispositivo"
    private const val TRABAJO = "sync_dispositivo"
    private val turno = Mutex()

    /** Identificador de esta instalación (para separar los teléfonos en la web). */
    private fun uid(ctx: Context): String {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString("uid", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("uid", it).apply() }
    }

    /** La foto de las sesiones guardadas. La clave (momento en que se creó) no cambia aunque la sesión se renombre. */
    private fun foto(ctx: Context): JSONArray {
        val store = SessionFileStore(ctx)
        val lista = JSONArray()
        for (s in store.listar().take(400)) {
            lista.put(
                JSONObject()
                    .put("clave", s.archivo.name.substringBefore("__"))
                    .put("nombre", s.nombre)
                    .put("origen", s.origen)
                    .put("fecha", s.fecha.time)
                    .put("lineas", JSONArray(store.leer(s.archivo).filter { it.isNotBlank() }))
            )
        }
        return lista
    }

    private fun huella(texto: String): String =
        MessageDigest.getInstance("SHA-1").digest(texto.toByteArray()).joinToString("") { "%02x".format(it) }

    suspend fun sincronizar(contexto: Context): Unit = withContext(Dispatchers.IO) {
        val ctx = contexto.applicationContext
        turno.withLock {
            val session = SessionManager(ctx)
            if (session.token.isBlank() || session.serverUrl.isBlank()) return@withLock
            val base = session.baseUrl()
            val token = session.token
            val id = uid(ctx)
            val estado = ApiClient.estadoSincronizacion(base, token, id)
            if (!estado.ok) return@withLock                       // sin conexión (o web sin el módulo): se prueba más tarde
            if (estado.data?.optBoolean("habilitado") != true) {
                WorkManager.getInstance(ctx).cancelUniqueWork(TRABAJO)
                return@withLock
            }
            programar(ctx)
            val sesiones = foto(ctx)
            val marca = huella(sesiones.toString())
            val clave = "huella_" + session.cuentaActivaId
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val pedido = estado.data.optBoolean("pedido") || !estado.data.optBoolean("conocido")
            if (!pedido && prefs.getString(clave, null) == marca) return@withLock
            // En un mismo teléfono pueden estar las dos apps, cada una con sus sesiones: se distinguen por el nombre
            val app = if (ctx.packageName.endsWith(".plus")) "Plus" else "Gestión Traza"
            val cuerpo = JSONObject()
                .put("uid", id)
                .put("modelo", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} ($app)")
                .put("cuenta", session.sesionNombre)
                .put("sesiones", sesiones)
            val r = ApiClient.enviarSesionesDispositivo(base, token, cuerpo)
            if (r.ok) prefs.edit().putString(clave, marca).apply()
        }
    }

    private fun programar(ctx: Context) {
        val pedido = PeriodicWorkRequestBuilder<SyncDispositivoWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, pedido)
    }
}

class SyncDispositivoWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { SyncDispositivo.sincronizar(applicationContext) }
        return Result.success()
    }
}
