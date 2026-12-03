package com.tareia.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/*
 * Formas: las celdas del tablero son casi cuadradas (radio corto);
 * las tarjetas de contenido, más suaves.
 */
internal val TareiaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),   // celdas del tablero, chips
    medium = RoundedCornerShape(20.dp),  // tarjetas
    large = RoundedCornerShape(24.dp),   // diálogos, hojas
    extraLarge = RoundedCornerShape(28.dp),
)

/** Forma de celda de elemento (logo, cursos, contadores). */
val FormaCelda = RoundedCornerShape(12.dp)
