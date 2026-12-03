package com.tareia.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Tokens de marca que Material 3 no cubre. */
@Immutable
data class TareiaColores(
    val grafito: Color,
    val linea: Color,
    val resaltador: Color,
    /** Texto o ícono sobre el resaltador (contraste AA en claro y oscuro). */
    val sobreResaltador: Color,
    val estados: EstadoColores,
    val familias: List<Familia>,
) {
    /** Familia estable para un curso (mismo nombre → mismo color). */
    fun familiaDe(curso: String): Familia =
        familias[Math.floorMod(curso.trim().lowercase().hashCode(), familias.size)]
}

private val ColoresClaro = TareiaColores(GrafitoClaro, LineaClaro, Resaltador, SobreResaltador, EstadosClaro, FamiliasClaro)
private val ColoresOscuro = TareiaColores(GrafitoOscuro, LineaOscuro, Resaltador, SobreResaltador, EstadosOscuro, FamiliasOscuro)

private val EsquemaClaro = lightColorScheme(
    primary=Color(0xFF1F2A44), onPrimary=Color.White, primaryContainer=Color(0xFFD9E2FF), onPrimaryContainer=Color(0xFF1F2A44),
    secondary=Color(0xFF725C00), onSecondary=Color.White, secondaryContainer=Color(0xFFFFD84D), onSecondaryContainer=Color(0xFF231B00),
    tertiary=Color(0xFF382804), onTertiary=Color.White, tertiaryContainer=Color(0xFFFCDFAB), onTertiaryContainer=Color(0xFF261900),
    background=Color(0xFFF6F3EC), onBackground=Color(0xFF1B1B1D), surface=Color(0xFFF6F3EC), onSurface=Color(0xFF1B1B1D),
    surfaceVariant=Color(0xFFE2E2EA), onSurfaceVariant=Color(0xFF45464D), surfaceContainerLowest=Color.White,
    surfaceContainerLow=Color(0xFFF0ECE3), surfaceContainer=Color(0xFFEAE5DA), surfaceContainerHigh=Color(0xFFE2DDD1), surfaceContainerHighest=Color(0xFFDAD4C6),
    outline=Color(0xFF76777E), outlineVariant=Color(0xFFC6C6CE), error=Color(0xFFBA1A1A), onError=Color.White,
    errorContainer=Color(0xFFFFDAD6), onErrorContainer=Color(0xFF690005),
)
private val EsquemaOscuro = darkColorScheme(
    primary=Color(0xFFBBC6E7), onPrimary=Color(0xFF1F2A44), primaryContainer=Color(0xFF2B3757), onPrimaryContainer=Color(0xFFD9E2FF),
    secondary=Color(0xFFFFD84D), onSecondary=Color(0xFF231B00), secondaryContainer=Color(0xFF564500), onSecondaryContainer=Color(0xFFFFE07E),
    tertiary=Color(0xFFDFC391), onTertiary=Color(0xFF3E2E09), tertiaryContainer=Color(0xFF382804), onTertiaryContainer=Color(0xFFFCDFAB),
    background=Color(0xFF12151E), onBackground=Color(0xFFE6E4EC), surface=Color(0xFF12151E), onSurface=Color(0xFFE6E4EC),
    surfaceVariant=Color(0xFF363D51), onSurfaceVariant=Color(0xFFC6C6CE), surfaceContainerLowest=Color(0xFF0D1017),
    surfaceContainerLow=Color(0xFF191D28), surfaceContainer=Color(0xFF202533), surfaceContainerHigh=Color(0xFF2B3142), surfaceContainerHighest=Color(0xFF363D51),
    outline=Color(0xFF8F9098), outlineVariant=Color(0xFF45464D), error=Color(0xFFFFB4AB), onError=Color(0xFF690005),
    errorContainer=Color(0xFF93000A), onErrorContainer=Color(0xFFFFDAD6),
)

private val LocalTareiaColores = staticCompositionLocalOf { ColoresClaro }

/**
 * Tema de marca. `dynamicColor` se omite a propósito: el color de marca
 * no debe cambiar con el fondo de pantalla del usuario.
 */
@Composable
fun TareiaTheme(darkTheme: Boolean = preferredDarkTheme(), content: @Composable () -> Unit) {
    val view=androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        if(!view.isInEditMode) {
            var host: android.content.Context=view.context
            while(host is android.content.ContextWrapper && host !is android.app.Activity && host.baseContext!==host) host=host.baseContext
            (host as? android.app.Activity)?.let {activity ->
                androidx.core.view.WindowCompat.getInsetsController(activity.window,view).apply {
                    isAppearanceLightStatusBars=!darkTheme
                    isAppearanceLightNavigationBars=!darkTheme
                }
            }
        }
    }
    CompositionLocalProvider(LocalTareiaColores provides if (darkTheme) ColoresOscuro else ColoresClaro) {
        MaterialTheme(
            colorScheme = if (darkTheme) EsquemaOscuro else EsquemaClaro,
            typography = TareiaTypography,
            shapes = TareiaShapes,
            content = content,
        )
    }
}

/** Acceso a los tokens de marca: `TareiaTheme.colores.resaltador`. */
object TareiaTheme {
    val colores: TareiaColores
        @Composable @ReadOnlyComposable get() = LocalTareiaColores.current
}

@Composable
private fun preferredDarkTheme(): Boolean {
    val context=androidx.compose.ui.platform.LocalContext.current
    val prefs=androidx.compose.runtime.remember(context) { context.getSharedPreferences("tareia_appearance",0) }
    var mode by androidx.compose.runtime.remember(prefs) { androidx.compose.runtime.mutableStateOf(prefs.getString("mode","system")) }
    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> mode=prefs.getString("mode","system") }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return when(mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
}
internal fun changeAppearance(context: android.content.Context, dark: Boolean) {
    context.getSharedPreferences("tareia_appearance",0).edit().putString("mode",if(dark) "dark" else "light").apply()
    com.tareia.app.WidgetUpdater.request(context)
}
