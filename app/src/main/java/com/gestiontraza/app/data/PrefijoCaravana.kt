package com.gestiontraza.app.data

/**
 * Al escribir una caravana a mano, "03201" ya viene puesto y el usuario completa los 10 dígitos que siguen.
 * Lo que llega entero (lector en modo HID, pegado, o un número escrito completo) vale tal como llega: el 03201 que ya estaba
 * escrito se descarta, así no queda repetido.
 */
object PrefijoCaravana {
    const val PREFIJO = "03201"
    private val DIEZ = Regex("^[0-9]{10}$")
    private val ENTERAS = Regex("^(0?32[0-9]{12})+$")       // una o varias caravanas enteras (15 dígitos, o 14 si el lector perdió el primer 0)

    /**
     * Número de caravana a partir de lo escrito en el campo. [automatico] = se está por agregar solo (sin que el usuario toque nada):
     * en ese caso 10 dígitos que empiezan con "032" o "32" no se completan: son un lector que todavía está transmitiendo.
     */
    fun completar(texto: String, automatico: Boolean = false): String {
        val t = texto.trim()
        if (t == PREFIJO) return ""
        if (t.startsWith(PREFIJO)) {                          // quedó el prefijo delante de una caravana entera
            val resto = t.substring(PREFIJO.length).trim()
            if (ENTERAS.matches(resto)) return resto
        }
        return if (DIEZ.matches(t) && !(automatico && (t.startsWith("032") || t.startsWith("32")))) PREFIJO + t else t
    }

    /** True si lo escrito son justo los 10 dígitos que faltaban (se espera un poco más antes de agregarlos solos). */
    fun faltaCompletar(texto: String): Boolean = DIEZ.matches(texto.trim())
}
