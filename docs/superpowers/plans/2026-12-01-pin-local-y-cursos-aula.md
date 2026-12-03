# Acceso con PIN por perfil y cursos del Aula Virtual — Plan de implementación

**Objetivo:** recuperar el acceso local con PIN sin mezclar cuentas y relacionar las actividades del Aula Virtual con sus cursos, incluidas las ya importadas.

**Arquitectura:** dos bloques verificables por separado. Se amplía el almacenamiento por cuenta existente y se mantiene Firebase como fuente de identidad Google. La vinculación de cursos será una regla de dominio persistida por cuenta y suscripción; las pantallas reciben datos y callbacks.

**Tecnologías:** Kotlin, Android nativo, Jetpack Compose Material 3, almacenamiento cifrado Android Keystore, Firebase Authentication, parser ICS y WorkManager existentes.

**Especificación:** acuerdos de este chat: Google verifica la cuenta antes de habilitar su PIN; selección de perfil antes de desbloquear; acceso sin Internet; conservación del perfil local; propuestas de cursos con confirmación; corrección de actividades importadas sin duplicados ni pérdida de asignaciones manuales.

**Estado:** implementación terminada el 2026-12-02, versión 1.3. Este documento conserva el procedimiento propuesto; la evidencia de ejecución definitiva está en `docs/PIN_AULA_VALIDACION.json` y `docs/PIN_Y_CURSOS_AULA.html`. Las casillas originales no constituyen el registro de resultados.

**Resultado:** 93 pruebas unitarias debug y 93 release; 16 pruebas Android de cuentas/PIN, 4 de interfaz, 8 de regresión del aula, 1 de configuración PIN real persistida y 1 de metadatos del calendario real. Compilación y lint correctos en ambas variantes. El usuario confirmó acceso por PIN recuperando sus actividades y reconoció los códigos de curso ofrecidos para vincular a nombres locales.

**Adaptaciones de implementación:** las relaciones de cursos se guardan dentro del snapshot cifrado, junto con cursos y tareas, para aplicar todos los cambios en una misma operación de AppStore. Se reutilizan callbacks del shell para administrar el PIN y LocalProfileCatalog para el selector. La desactivación exige PIN actual y sesión Google coincidente, para no dejar perfiles exclusivamente locales sin acceso. La prueba con dos PIN distintos usa perfiles sintéticos; la comprobación manual real se hizo con el perfil elegido por el usuario. No se modificó la conectividad del teléfono para simular ausencia de Internet.

## Restricciones comunes

- Mantener la restauración de sesión corregida en 1.2: esperar AuthStateListener y no interpretar la inicialización como cierre de sesión.
- Conservar namespaces, claves de cifrado, perfiles, PIN existentes, suscripciones y firma del APK. No desinstalar ni borrar datos del Redmi.
- No almacenar PIN en texto ni registrar PIN, correos, tokens o enlaces privados en resultados de pruebas.
- Ningún PIN ni correo escrito en un formulario crea una sesión Firebase o concede acceso a Google Calendar.
- No sincronizar eventos externos ni modificar Google Calendar como efecto de crear un PIN o vincular un curso.
- Mantener comprobación de duplicados, papeleras, identificadores de eventos ICS y recordatorios existentes.
- UI con tokens de marca existentes, desplazamiento con teclado/letra grande y mensajes de error junto al campo.
- Alcance RF-01 (acceso), RF-06 (cursos) y extensión RF-27 (Aula Virtual); actualizar su documentación al implementar.

## Riesgos que deben tener una prueba

1. Elegir A y escribir el PIN de B nunca abre A ni cambia la cuenta activa tras un intento fallido.
2. Reiniciar sin Internet permite desbloquear un perfil configurado, sin afirmar autorización Google.
3. Calendarios con categorías ausentes, múltiples o ambiguas no crean cursos equivocados.
4. Cambiar de cuenta mientras se consulta o revisa el aula no escribe en el nuevo perfil.
5. Corregir cursos de actividades anteriores no sobrescribe asignaciones manuales ni altera fechas/avisos.

## Bloque 1 — PIN local y selección de perfil

### 1. Catálogo cifrado y desbloqueo del espacio correcto

**Archivos:** modificar `app/src/main/java/com/tareia/app/AccountStorage.kt`, `AppStore.kt`; crear `LocalProfileCatalog.kt`. Pruebas: ampliar `AccountStorageDeviceTest.kt` y crear `LocalPinDeviceTest.kt` en el mismo paquete de androidTest.

**Interfaces previstas:** `LocalProfileEntry(id, storageOwner, kind, displayName, email, pinEnabled)`; `LocalProfileCatalog.list(context): List<LocalProfileEntry>`; `LocalPinAccess.unlock(context, profileId, pin): Boolean`.

- [ ] Crear pruebas de catálogo por perfil, PIN de otra cuenta, cancelación y migración del perfil actual.
- [ ] Ejecutarlas y verificar que fallan por ausencia de las interfaces nuevas.
- [ ] Guardar el catálogo cifrado en los metadatos globales existentes. Exponer en el selector solo nombre/correo y disponibilidad del PIN; nunca cursos ni actividades antes de autenticar.
- [ ] Registrar cada cuenta Google únicamente desde la identidad Firebase verificada. Un correo introducido manualmente no crea una entrada Google.
- [ ] Conservar el perfil local anterior y su PIN. Los nuevos perfiles exclusivamente locales usan identidad local independiente; no fusionarlos automáticamente con Google por coincidir el correo. Mantener las rutas de almacenamiento anteriores mediante `storageOwner`, sin renombrar ni recifrar datos existentes.
- [ ] Desbloquear leyendo el perfil seleccionado, verificando su hash y cambiando el espacio activo solo después del éxito. Adaptar la validación de propietario en AppStore para distinguir identidad local y correo Google verificado.
- [ ] Mantener la sesión PIN durante el uso de la app; tras reiniciar un acceso solo local, volver a pedir PIN. Una sesión Firebase válida puede seguir restaurándose automáticamente.
- [ ] Verificar que una sesión PIN no abra recursos remotos de otra cuenta Google que pudiera seguir autenticada. Si la identidad no coincide, solicitar autorización de esa cuenta para la operación remota.
- [ ] Repetir las pruebas de separación de cuentas y comprobar que la migración se puede repetir sin sobrescribir datos.

### 2. Crear, cambiar y usar el PIN desde la interfaz

**Archivos:** `ui/screens/PerfilScreen.kt`, `ui/screens/AuthScreen.kt`, `ui/TareiaApp.kt`; crear `ui/components/LocalPinDialog.kt`. Ampliar LocalAuth en `AppStore.kt` sin sustituir datos académicos. Pruebas: `ui/LocalPinUiTest.kt`.

**Interfaces previstas:** `LocalAuth.withPin(profile, newPin): UserProfile`, que conserva todos los campos personales; ProfileScreen recibe callbacks de configurar/cambiar/desactivar PIN; AuthScreen recibe perfiles y callback de desbloqueo por identificador.

- [ ] Probar primero confirmación diferente, campos vacíos, PIN incorrecto y cancelación sin guardar.
- [ ] Añadir **Perfil → Acceso con PIN**: correo identificado de solo lectura, **Configurar PIN**, **Cambiar PIN** y **Desactivar PIN**.
- [ ] Mantener compatibilidad con los PIN anteriores: mínimo 6 caracteres, sin imponer solo números a las credenciales existentes. Pedir nuevo PIN y confirmación; cambio/desactivación requieren PIN actual o nueva verificación Google de la misma cuenta. No permitir restablecerlo desde la pantalla de acceso sin verificar identidad.
- [ ] Guardar exclusivamente salt/hash derivados con el mecanismo PBKDF2 existente dentro del perfil cifrado. Un PIN nuevo no modifica cursos, correo, actividades ni conexiones.
- [ ] Mostrar en el acceso **Continuar con Google**, **Acceder con PIN** y **Crear perfil local**. El selector del PIN ofrece solo perfiles que ya lo tengan habilitado.
- [ ] Al elegir un perfil sin PIN, explicar que debe entrar con Google y configurarlo desde Perfil; no ofrecer crear un PIN que desbloquee datos ya protegidos.
- [ ] Diferenciar **Cerrar sesión** de cerrar la aplicación. Cerrar sesión bloquea el espacio pero conserva sus datos; Atrás/cerrar la app no llama a Firebase.signOut.
- [ ] Probar teclado, ocultación del PIN, cancelación, selector con varios perfiles y letra grande.

**Aceptación del bloque:** A y B pueden tener PIN independientes; acceso local sin red; perfil exclusivamente local conservado; PIN fallido no cambia el espacio; Google sigue restaurando su sesión y mantiene separadas las autorizaciones remotas.

## Bloque 2 — Cursos de actividades del Aula Virtual

### 3. Capturar el curso remoto y resolver coincidencias seguras

**Archivos:** `AulaCalendarFeed.kt`, `AppModels.kt`, serialización de tareas en `AppStore.kt`; crear `AulaCourseResolver.kt`. Pruebas: ampliar `app/src/test/java/com/tareia/app/AulaCalendarTest.kt`; crear `AulaCourseResolverTest.kt`.

**Interfaces previstas:** `AulaCourseResolver.resolve(remoteCategories, courses, mappings): CourseResolution`, resultado `Matched(courseId)`, `NeedsReview(candidates)` o `Missing`. Agregar a TaskItem metadatos opcionales de curso remoto y origen de asignación, con valores por defecto compatibles.

- [ ] Probar ICS con CATEGORIES escapadas, líneas plegadas, varias categorías y ausencia del campo.
- [ ] Revisar una respuesta real del enlace ya conectado únicamente mediante el dispositivo/autorización existente; registrar solo conclusiones de estructura, sin guardar enlaces ni datos personales en el repo. Usar fixtures sintéticos para las pruebas repetibles.
- [ ] Conservar todas las categorías como candidatos, sin elegir siempre la primera. Solo extraer otro campo del ICS si ofrece información explícita comprobada; no deducir cursos desde títulos ambiguos ni añadir otra integración Moodle.
- [ ] Resolver primero relaciones confirmadas por el usuario; después coincidencia única por nombre o abreviatura normalizados (espacios, mayúsculas y tildes). Una colisión entre cursos normalizados requiere revisión.
- [ ] Conservar códigos, números, grupos y sufijos: no quitarlos para forzar coincidencias. Las similitudes aproximadas serán sugerencias, nunca asignaciones automáticas.
- [ ] Leer tareas antiguas sin metadatos nuevos y conservarlas; no reidentificar eventos ni recrear actividades.

### 4. Revisar cursos detectados y completar actividades existentes

**Archivos:** `AulaCalendarRepository.kt`, `AccountStorage.kt`, `ui/screens/IntegracionesScreen.kt`, `ui/TareiaApp.kt`; crear `AulaCourseMappingStore.kt` y `ui/components/AulaCourseReviewDialog.kt`. Pruebas: ampliar `AulaStorageDeviceTest.kt` y `ui/AulaCalendarUiTest.kt`.

**Interfaces previstas:** `AulaCourseMappingStore.load/save(context, feedId, mappings)`; `AulaCourseAssignment.apply(snapshot, assignments): AppSnapshot`. Cada relación usa identificador de curso local y pertenece a cuenta + suscripción.

- [ ] Probar primero reimportación, actualización de actividades sin curso y respeto de un curso asignado manualmente.
- [ ] Persistir relaciones cifradas en un archivo propio y añadirlo a la lista de archivos aislados por AccountStorage. Una relación A nunca aparece en B.
- [ ] En Integraciones → Aula Virtual, mostrar **Revisar cursos** y cantidad pendiente. Durante sincronización en segundo plano guardar pendientes; no abrir ventanas automáticamente ni crear cursos sin confirmación.
- [ ] Agrupar la revisión por curso remoto: nombre recibido, cantidad de actividades y opciones **Vincular a curso existente**, **Crear curso** o **Dejar sin asignar**.
- [ ] Al crear, reutilizar las validaciones de nombre/abreviatura y valores de prioridad/dificultad del formulario actual de cursos. Mostrar los valores antes de confirmar y evitar duplicados.
- [ ] Guardar curso, relación y actualización de tareas en una operación coherente: solo modificar tareas de esa cuenta/suscripción que estén sin curso o sigan una asignación automática explícita. Tratar las asignaciones antiguas no vacías como manuales por precaución.
- [ ] Mantener IDs, estados, fechas, sesiones, vínculos Google y recordatorios. Corregir solo el curso no genera avisos de cambio de fecha ni eventos nuevos.
- [ ] Conservar la elección manual de dejar sin curso para que futuras sincronizaciones no la reviertan. Permitir reabrir la revisión y cambiar esa elección.
- [ ] Si se renombra/elimina/restaura un curso local, mantener la relación por ID cuando proceda o marcarla pendiente; nunca crear otro curso silenciosamente ni restaurar uno eliminado por una sincronización.
- [ ] Actualizar actividades ya guardadas aunque hayan salido de la ventana temporal del calendario: usar metadatos conservados; las antiguas sin metadatos ni evento en el feed requieren asignación manual.
- [ ] Confirmar que cancelar no guarda cursos ni relaciones y que cambiar de cuenta durante el proceso no escribe en el nuevo espacio.

**Aceptación del bloque:** actividades nuevas y anteriores se vinculan al curso correcto; las faltas de información se explican y permiten revisión; repetir la sincronización no duplica cursos/actividades; decisiones manuales y avisos se conservan.

## 5. Verificación y entrega conjunta

- [ ] Ejecutar pruebas JVM completas, pruebas Android específicas de PIN/cuentas/aula e interfaz y lint. Registrar cantidades, fallos y omisiones reales; no reutilizar los resultados de 1.2 como evidencia de estos cambios.
- [ ] Compilar APK debug y APK release con las firmas existentes. Instalar solo debug con `adb install -r` sobre el Redmi actual; no instalar release sobre debug ni desinstalar.
- [ ] Probar en el Redmi: Google A → configurar PIN → cerrar sesión → seleccionar A → desbloquear sin red; repetir con B y confirmar aislamiento; volver a abrir con sesión Google guardada. Los PIN y elecciones de cuentas reales los introduce el usuario.
- [ ] Probar revisión de cursos primero con datos sintéticos y después con la suscripción autorizada. Mostrar resumen antes de aplicar relaciones a actividades reales.
- [ ] Comprobar regresión de notificaciones, cambios de fecha, papeleras y aislamiento de borradores. No hacer cambios en Moodle ni publicar eventos externos para probar estos dos requisitos.
- [ ] Actualizar la matriz de requisitos y los documentos de funcionalidades con comportamiento comprobado, límites del ICS y pasos de uso. No modificar carátulas ni informes Word como parte de este cambio de app.
- [ ] Entregar APK, fuentes sin claves privadas y resultados de pruebas. Señalar cualquier prueba real pendiente por bloqueo del dispositivo, ausencia de categorías o autorización no disponible.

**Criterio de cierre:** ambos bloques cumplen sus aceptaciones, compilación/lint correctos y pruebas trazables; datos anteriores preservados en el dispositivo. El usuario puede elegir su perfil con PIN y reconocer el curso de las actividades importadas sin necesidad de volver a crearlas.
