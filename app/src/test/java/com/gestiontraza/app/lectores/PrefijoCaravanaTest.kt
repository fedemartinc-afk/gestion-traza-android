package com.gestiontraza.app.lectores

import com.gestiontraza.app.data.PrefijoCaravana
import com.gestiontraza.app.ui.estado.parsearCaravanasNuevas
import org.junit.Assert.assertEquals
import org.junit.Test

class PrefijoCaravanaTest {
    private val entera = "032010045451307"

    @Test fun conDiezDigitosSeAntepone03201() {
        assertEquals(entera, PrefijoCaravana.completar("0045451307"))
        assertEquals(entera, PrefijoCaravana.completar(" 0045451307 ", automatico = true))
    }

    @Test fun unaCaravanaEnteraNoSeToca() {
        assertEquals(entera, PrefijoCaravana.completar(entera, automatico = true))
        assertEquals(entera, PrefijoCaravana.completar("03201$entera"))
        assertEquals("32010045451307", PrefijoCaravana.completar("32010045451307"))
        assertEquals("AS123A001", PrefijoCaravana.completar("AS123A001"))
    }

    @Test fun loQueTodaviaNoEstaCompletoQuedaIgual() {
        assertEquals("004545", PrefijoCaravana.completar("004545"))
        assertEquals("0320100454", PrefijoCaravana.completar("0320100454", automatico = true))   // lector a medio transmitir
        assertEquals("", PrefijoCaravana.completar("03201"))
    }

    /** Modo HID: el lector "teclea" la caravana de a un carácter en el campo, con 03201 ya puesto. */
    @Test fun elLectorEnModoHidNuncaDuplicaElPrefijoNiAgregaAMedias() {
        listOf("032010045451307", "032020045451307", "32010045451307").forEach { leida ->
            // campo con el prefijo aparte (lectura y declarar): mientras llega, no se arma ningún número
            for (n in 1 until leida.length) {
                val parcial = leida.take(n)
                val esperado = if (parcial == PrefijoCaravana.PREFIJO) "" else parcial      // vacío = no se agrega nada todavía
                assertEquals(esperado, PrefijoCaravana.completar(parcial, automatico = true))
            }
            assertEquals(leida, PrefijoCaravana.completar(leida, automatico = true))
            // campo con el prefijo escrito (cuadro de varias caravanas): queda la caravana leída, una sola vez
            assertEquals(leida, PrefijoCaravana.completar("03201$leida"))
        }
    }

    @Test fun lecturasHidSeguidasSinEnterNoSePierden() {
        val r = parsearCaravanasNuevas("03201032010045451307032010045451308", emptyList())
        assertEquals(listOf("032010045451307", "032010045451308"), r.nuevas)
        assertEquals(emptyList<String>(), r.invalidas)
    }

    @Test fun elDialogoDeVariasCaravanasAceptaLosDiezDigitosYLasEnteras() {
        val r = parsearCaravanasNuevas("032010045451307\n032010045451308\n03201\n0045451309\n03201032010045451310\n03201", emptyList())
        assertEquals(listOf("032010045451307", "032010045451308", "032010045451309", "032010045451310"), r.nuevas)
        assertEquals(emptyList<String>(), r.invalidas)
    }
}
