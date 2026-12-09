package com.gestiontraza.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.location.LocationManagerCompat
import androidx.fragment.app.Fragment

private const val DURACION_BUSQUEDA_MS = 15_000L

/**
 * Busca lectores de bajo consumo (BLE) cercanos, estén o no vinculados al teléfono. Hay lectores (ej. "A02-SPP") que mandan las
 * caravanas por BLE sin necesidad de vincularlos, y que algunos teléfonos no dejan vincular desde los Ajustes.
 * Requiere los permisos de Bluetooth ya concedidos (y en Android 11 o anterior, la ubicación encendida).
 */
@SuppressLint("MissingPermission")
fun Fragment.mostrarBusquedaDeLectores(alElegir: (BluetoothDevice) -> Unit) {
    val ctx = requireContext()
    val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
    val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
    if (scanner == null) {
        Toast.makeText(ctx, "Encendé el Bluetooth y volvé a intentar.", Toast.LENGTH_LONG).show()
        return
    }
    // En Android 11 o anterior la búsqueda no devuelve nada (y no avisa) si la ubicación del teléfono está apagada.
    val ubicacion = ctx.getSystemService(LocationManager::class.java)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && ubicacion != null && !LocationManagerCompat.isLocationEnabled(ubicacion)) {
        AlertDialog.Builder(ctx).setTitle("Activá la ubicación")
            .setMessage("Para buscar lectores, este teléfono necesita la ubicación encendida. Activala y volvé a tocar \"Buscar sin vincular\".")
            .setPositiveButton("Abrir ajustes") { _, _ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            .setNegativeButton("Cancelar", null)
            .show()
        return
    }
    val encontrados = mutableListOf<BluetoothDevice>()
    val lista = ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1)
    val manejador = Handler(Looper.getMainLooper())
    var buscando = false

    val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val nombre = result.scanRecord?.deviceName ?: result.device.name ?: return      // sin nombre no es un lector
            if (encontrados.any { it.address == result.device.address }) return
            Log.i("BtManager", "búsqueda: $nombre ${result.device.address.takeLast(5)} señal ${result.rssi}")
            encontrados.add(result.device)
            lista.add("$nombre   (…${result.device.address.takeLast(5)})")
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e("BtManager", "búsqueda BLE falló: $errorCode")
        }
    }

    fun detener() {
        if (!buscando) return
        buscando = false
        manejador.removeCallbacksAndMessages(null)
        runCatching { scanner.stopScan(callback) }
    }

    val dialogo = AlertDialog.Builder(ctx)
        .setTitle("Buscando lectores…")
        .setAdapter(lista) { _, i -> detener(); alElegir(encontrados[i]) }
        .setNegativeButton("Cancelar", null)
        .create()
    dialogo.setOnDismissListener { detener() }
    dialogo.show()

    buscando = true
    try {
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
    } catch (e: SecurityException) {
        Log.e("BtManager", "búsqueda BLE sin permiso", e)
        dialogo.dismiss()
        Toast.makeText(ctx, "Falta el permiso \"Dispositivos cercanos\" o la ubicación.", Toast.LENGTH_LONG).show()
        return
    }
    manejador.postDelayed({
        detener()
        if (dialogo.isShowing) {
            dialogo.setTitle(if (encontrados.isEmpty()) "No se encontró ningún lector" else "Elegí el lector")
            if (encontrados.isEmpty())
                Toast.makeText(ctx, "Encendé el lector, acercalo y revisá que la ubicación del teléfono esté activada.", Toast.LENGTH_LONG).show()
        }
    }, DURACION_BUSQUEDA_MS)
}
