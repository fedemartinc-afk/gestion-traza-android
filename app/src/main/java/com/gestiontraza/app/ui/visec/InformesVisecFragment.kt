package com.gestiontraza.app.ui.visec

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.button.MaterialButton
import com.gestiontraza.app.R
import com.gestiontraza.app.data.ApiClient
import com.gestiontraza.app.data.SessionManager
import com.gestiontraza.app.databinding.FragmentInformesVisecBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * "Informes VISEC": las verificaciones que el usuario mandó desde la app, con el nombre del informe, el resultado
 * (caravanas habilitadas e inhabilitadas), el Excel para compartir y los PDF para abrir, descargar o compartir. Solo se llega acá si el usuario tiene el módulo VISEC.
 */
class InformesVisecFragment : Fragment() {

    private var _binding: FragmentInformesVisecBinding? = null
    private val binding get() = _binding!!
    private lateinit var session: SessionManager
    private var hayEnProceso = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentInformesVisecBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, saved: Bundle?) {
        super.onViewCreated(view, saved)
        session = SessionManager(requireContext())
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnActualizar.setOnClickListener { cargar() }
        // Mientras haya informes en proceso, la lista se actualiza sola cada 15 segundos.
        cargar()
        viewLifecycleOwner.lifecycleScope.launch {
            while (true) {
                delay(15_000)
                if (hayEnProceso) cargar()
            }
        }
    }

    private fun cargar() {
        val base = session.baseUrl()
        val token = session.token
        val ctx = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { ApiClient.informesVisec(base, token) }
            if (_binding == null) return@launch
            binding.progreso.visibility = View.GONE
            if (!r.ok) {
                binding.tvVacio.text = r.message.ifBlank { "No se pudo cargar la lista." }
                binding.tvVacio.visibility = View.VISIBLE
                return@launch
            }
            val arr = r.data?.optJSONArray("informes")
            binding.contenedor.removeAllViews()
            val terminados = mutableListOf<Long>()
            hayEnProceso = false
            for (i in 0 until (arr?.length() ?: 0)) {
                val x = arr!!.getJSONObject(i)
                if (x.optBoolean("terminado")) terminados += x.optLong("id") else hayEnProceso = true
                binding.contenedor.addView(tarjeta(x))
            }
            // Los que ya terminaron y se están viendo no necesitan aviso.
            VisecAviso.quitar(ctx, terminados)
            VisecAviso.marcarVistos(ctx, terminados)
            binding.tvVacio.text = "Todavía no enviaste verificaciones a VISEC desde la app."
            binding.tvVacio.visibility = if ((arr?.length() ?: 0) == 0) View.VISIBLE else View.GONE
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun texto(t: String, tam: Float, color: Int = Color.parseColor("#1e293b"), negrita: Boolean = false) =
        TextView(requireContext()).apply {
            text = t; textSize = tam; setTextColor(color)
            if (negrita) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    /** La leyenda del resultado con lo válido / habilitado en verde y lo inválido / inhabilitado en rojo (con su número). */
    private fun resaltarResultado(t: String): CharSequence {
        val sp = android.text.SpannableString(t)
        val verde = Color.parseColor("#2e7d32"); val rojo = Color.parseColor("#c62828")
        val patron = Regex("(\\d+\\s+)?(caravanas?(\\(s\\))?\\s+)?(in)?(v[aá]lid|habilitad)\\w*(\\(s\\))?", RegexOption.IGNORE_CASE)
        for (m in patron.findAll(t)) {
            val roja = m.value.contains("inv", true) || m.value.contains("inhab", true)
            sp.setSpan(android.text.style.ForegroundColorSpan(if (roja) rojo else verde), m.range.first, m.range.last + 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), m.range.first, m.range.last + 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sp
    }

    private fun tarjeta(x: JSONObject): View {
        val ctx = requireContext()
        val estado = x.optString("estado")
        val caja = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_cuenta_normal)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(12), dp(8), dp(12), 0) }
        }
        caja.addView(texto(x.optString("nombre"), 15f, negrita = true))
        val nro = x.optString("nro_informe")
        caja.addView(texto(if (nro.isNotBlank()) "Informe VISEC N° $nro" else "Informe VISEC: todavía sin número", 12f, Color.parseColor("#64748b")))
        val verde = Color.parseColor("#2e7d32"); val rojo = Color.parseColor("#c62828"); val gris = Color.parseColor("#64748b")
        when (estado) {
            "finalizado" -> {
                caja.addView(texto("Finalizado ${x.optString("finalizado")}", 12f, verde, true).apply { setPadding(0, dp(6), 0, 0) })
                caja.addView(texto("", 14f).apply { text = resaltarResultado(resumenResultadoVisec(x)); setPadding(0, dp(4), 0, 0) })
            }
            "error" -> {
                caja.addView(texto("Con error", 12f, rojo, true).apply { setPadding(0, dp(6), 0, 0) })
                caja.addView(texto(x.optString("error").ifBlank { "No se pudo completar." }, 12f, rojo))
            }
            "cancelada" -> caja.addView(texto("Cancelada", 12f, gris, true).apply { setPadding(0, dp(6), 0, 0) })
            else -> {
                val paso = x.optString("paso").ifBlank { "En cola" }
                caja.addView(texto("En proceso: $paso", 12f, Color.parseColor("#a85a00"), true).apply { setPadding(0, dp(6), 0, 0) })
            }
        }
        caja.addView(texto("${x.optInt("caravanas")} caravanas · enviado ${x.optString("creado")}", 11f, gris).apply { setPadding(0, dp(4), 0, 0) })
        if (x.optBoolean("tiene_excel")) {
            val id = x.optLong("id")
            caja.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "📤  Compartir Excel"
                isAllCaps = false
                setOnClickListener { compartirExcel(this, id, x.optString("nombre")) }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8); gravity = Gravity.START }
            })
        }
        botonPdfs(caja, x)
        return caja
    }

    /** Un solo botón "PDF (n)": al tocarlo se elige cuál abrir, descargar o compartir, o se hace con todos juntos. */
    private fun botonPdfs(caja: LinearLayout, x: JSONObject) {
        val pdfs = x.optJSONArray("pdfs") ?: return
        if (pdfs.length() == 0) return
        val dtes = (0 until pdfs.length()).map { pdfs.optJSONObject(it)?.optString("dte").orEmpty() }
        caja.addView(botonContorno("📄  PDF (${dtes.size})") { elegirPdf(x.optLong("id"), x.optString("nombre"), dtes) }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        })
    }

    private fun botonContorno(texto: String, alTocar: (MaterialButton) -> Unit) =
        MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = texto
            isAllCaps = false
            setOnClickListener { alTocar(this) }
        }

    private fun elegirPdf(id: Long, nombre: String, dtes: List<String>) {
        val ctx = requireContext()
        fun fila(vararg botones: MaterialButton) = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            botones.forEach {
                it.textSize = 12f
                it.setPadding(dp(4), it.paddingTop, dp(4), it.paddingBottom)
                addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
            }
        }
        val lista = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(4), dp(18), 0) }
        dtes.forEachIndexed { n, dte ->
            lista.addView(texto(if (dte.isNotBlank()) "DTe $dte" else "PDF ${n + 1}", 14f, negrita = true).apply { setPadding(0, dp(8), 0, 0) })
            lista.addView(fila(
                botonContorno("Abrir") { b -> conPdfs(b, id, listOf(n)) { abrirPdf(it.first()) } },
                botonContorno("Descargar") { b -> conPdfs(b, id, listOf(n)) { descargarPdfs(it) } },
                botonContorno("Compartir") { b -> conPdfs(b, id, listOf(n)) { compartirPdfs(it, nombre) } }
            ))
        }
        if (dtes.size > 1) {
            val todos = dtes.indices.toList()
            lista.addView(texto("Todos juntos (${dtes.size})", 14f, negrita = true).apply { setPadding(0, dp(14), 0, 0) })
            lista.addView(fila(
                botonContorno("Descargar todos") { b -> conPdfs(b, id, todos) { descargarPdfs(it) } },
                botonContorno("Compartir todos") { b -> conPdfs(b, id, todos) { compartirPdfs(it, nombre) } }
            ))
        }
        androidx.appcompat.app.AlertDialog.Builder(ctx).setTitle("PDF del informe")
            .setView(android.widget.ScrollView(ctx).apply { addView(lista) })
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private class Pdf(val nombre: String, val bytes: ByteArray)

    /** Baja de la web los PDF pedidos y recién cuando están todos los pasa a [usar]. */
    private fun conPdfs(boton: MaterialButton, id: Long, cuales: List<Int>, usar: (List<Pdf>) -> Unit) {
        val base = session.baseUrl()
        val token = session.token
        boton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val respuestas = withContext(Dispatchers.IO) { cuales.map { ApiClient.pdfVisec(base, token, id, it) } }
            if (_binding == null) return@launch
            boton.isEnabled = true
            val mal = respuestas.firstOrNull { !it.ok || it.bytes == null }
            if (mal != null) {
                Toast.makeText(requireContext(), mal.mensaje.ifBlank { "No se pudo bajar el PDF." }, Toast.LENGTH_LONG).show()
                return@launch
            }
            val pdfs = respuestas.mapIndexed { i, r ->
                Pdf(r.nombre.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").ifBlank { "informe_visec_${i + 1}.pdf" }, r.bytes!!)
            }
            try { usar(pdfs) }
            catch (e: Exception) { Toast.makeText(requireContext(), "No se pudo: ${e.message}", Toast.LENGTH_LONG).show() }
        }
    }

    /** Copias temporales para abrir o compartir. */
    private fun temporales(pdfs: List<Pdf>): ArrayList<android.net.Uri> {
        val ctx = requireContext()
        val dir = File(ctx.cacheDir, "compartir").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return ArrayList(pdfs.map { p ->
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", File(dir, p.nombre).also { it.writeBytes(p.bytes) })
        })
    }

    private fun abrirPdf(pdf: Pdf) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(temporales(listOf(pdf)).first(), "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivity(intent) }
        catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(requireContext(), "El teléfono no tiene una aplicación para abrir PDF. Usá Descargar o Compartir.", Toast.LENGTH_LONG).show()
        }
    }

    private fun compartirPdfs(pdfs: List<Pdf>, asunto: String) {
        val uris = temporales(pdfs)
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        intent.type = "application/pdf"
        intent.putExtra(Intent.EXTRA_SUBJECT, asunto)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, "Compartir PDF"))
    }

    /** Los deja en Descargas del teléfono. En Android 8 y 9 se elige dónde guardar (varios van juntos en un .zip). */
    private fun descargarPdfs(pdfs: List<Pdf>) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            if (pdfs.size == 1) {
                porGuardar = pdfs.first().bytes
                guardarPdf.launch(pdfs.first().nombre)
            } else {
                val salida = java.io.ByteArrayOutputStream()
                java.util.zip.ZipOutputStream(salida).use { zip ->
                    pdfs.forEachIndexed { i, p ->
                        zip.putNextEntry(java.util.zip.ZipEntry("${i + 1}_${p.nombre}"))
                        zip.write(p.bytes)
                        zip.closeEntry()
                    }
                }
                porGuardar = salida.toByteArray()
                guardarZip.launch("PDF_informe_VISEC.zip")
            }
            return
        }
        val resolver = requireContext().contentResolver
        for (p in pdfs) {
            val datos = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, p.nombre)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf")
            }
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, datos)
                ?: throw java.io.IOException("no se pudo crear el archivo")
            resolver.openOutputStream(uri)!!.use { it.write(p.bytes) }
        }
        val mensaje = if (pdfs.size == 1) "✓ Guardado en Descargas: ${pdfs.first().nombre}" else "✓ ${pdfs.size} PDF guardados en Descargas"
        Toast.makeText(requireContext(), mensaje, Toast.LENGTH_LONG).show()
    }

    private var porGuardar: ByteArray? = null

    private val guardarPdf = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { guardarEn(it) }
    private val guardarZip = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { guardarEn(it) }

    private fun guardarEn(uri: android.net.Uri?) {
        val bytes = porGuardar
        porGuardar = null
        val ctx = context ?: return
        if (uri == null || bytes == null) return
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }.isSuccess
        Toast.makeText(ctx, if (ok) "✓ Guardado" else "No se pudo guardar", Toast.LENGTH_LONG).show()
    }

    /** Baja el Excel de la web y abre el menú de compartir del teléfono (WhatsApp, correo, Drive...). */
    private fun compartirExcel(boton: MaterialButton, id: Long, nombre: String) {
        val base = session.baseUrl()
        val token = session.token
        boton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { ApiClient.excelVisec(base, token, id) }
            if (_binding == null) return@launch
            boton.isEnabled = true
            val ctx = requireContext()
            if (!r.ok || r.bytes == null) {
                Toast.makeText(ctx, r.mensaje.ifBlank { "No se pudo bajar el Excel." }, Toast.LENGTH_LONG).show()
                return@launch
            }
            try {
                val dir = File(ctx.cacheDir, "compartir").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val limpio = r.nombre.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").ifBlank { "informe_visec.xlsx" }
                val archivo = File(dir, limpio).also { it.writeBytes(r.bytes) }
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", archivo)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = if (limpio.endsWith(".xls", true)) "application/vnd.ms-excel"
                           else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, nombre)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Compartir Excel"))
            } catch (e: Exception) {
                Toast.makeText(ctx, "No se pudo compartir: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
