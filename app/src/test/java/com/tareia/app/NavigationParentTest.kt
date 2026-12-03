package com.tareia.app

import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.navigation.parentDestination
import org.junit.Assert.*
import org.junit.Test

class NavigationParentTest {
    @Test fun profileAndPermissionsReturnToSettings() {
        listOf(Destino.Perfil, Destino.Permisos, Destino.Calendario).forEach { assertEquals(Destino.Ajustes, parentDestination(it)) }
        assertEquals(Destino.Mas, parentDestination(Destino.Ajustes))
    }
    @Test fun availabilityReturnsToMoreTools() { assertEquals(Destino.Mas, parentDestination(Destino.Horario)) }
    @Test fun sharedImportPreservesItsOrigin() {
        assertEquals(Destino.Apuntes, parentDestination(Destino.Importar, Destino.Apuntes))
        assertEquals(Destino.Tareas, parentDestination(Destino.Importar, Destino.Tareas))
    }
    @Test fun hiddenLegacyRoutesDoNotReappearInMore() {
        listOf(Destino.IA, Destino.Calendario, Destino.Perfil, Destino.Permisos).forEach { assertFalse(it in Destino.herramientas) }
        listOf(Destino.Horario, Destino.SinClasificar, Destino.Reporte, Destino.Cursos, Destino.Integraciones, Destino.Papelera, Destino.Ajustes).forEach { assertTrue(it in Destino.herramientas) }
        assertEquals(Destino.Mas, parentDestination(Destino.IA))
    }
}
