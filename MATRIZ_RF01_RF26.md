# Matriz funcional vigente de TARE·IA — RF-01 a RF-26

**Ampliación del 1 de diciembre de 2026:** se incorpora RF-27, «Suscribirse al calendario del aula mediante URL ICS», solicitado por el usuario. Este RF-27 nuevo no equivale al antiguo RF-27 de acceso al portal conservado en los documentos históricos. Se mantiene el nombre del archivo para preservar los enlaces existentes.

Fuente del alcance: lista RF-01 a RF-26 aportada por el usuario (noviembre de 2026). Los estados son la **auditoría estática histórica** `AUDITORIA_RF01_RF27.md`, ajustada para distinguir expresamente diferencias frente a los textos nuevos. **No son pruebas ejecutadas en esta entrega.**

**Ampliación Cursos y Plan (versión 1.1):** RF-28 incorpora lectura local de nombres de cursos desde foto/PDF/Word/texto con confirmación individual. Se amplían RF-07/10/24 con filtros, páginas de cinco actividades, módulo de audio superior y propuesta por días y tarjetas horarias. Evidencia actual en `docs/MEJORAS_CURSOS_PLAN.html` y `docs/CURSOS_PLAN_VALIDACION.json`; los estados de la tabla base siguen siendo históricos.

| RF | Requisito vigente | Evidencia en código según auditoría previa | Prueba / brecha para aceptación |
|---|---|---|---|
| RF-01 | Gestionar autenticación de usuario | Presente en código: perfil y PIN local | Definir si Google Sign-In sustituye o complementa al PIN; verificar reingreso y PIN inválido |
| RF-02 | Autorizar acceso a Google Calendar | Parcial: permisos Calendar Provider y selector de calendario editable | Verificar calendario/cuenta Google, autorización denegada/revocada y destino real |
| RF-03 | Procesar reconocimiento OCR multimodal | Parcial: ML Kit OCR de imagen/PDF; IA recibe texto | Probar documentos con imágenes, fechas y estructura visual; validar multimodal real |
| RF-04 | Extraer parámetros académicos | Parcial: extracción heurística/IA opcional | Probar tarea, entregable, examen y varias fechas en un documento |
| RF-05 | Formulario de validación | Presente en código; no probado en dispositivo | Editar fecha/curso y comprobar que nada se sincroniza sin confirmación |
| RF-06 | Creación manual de actividades | Presente en código | Crear tarea sin IA y comprobar persistencia tras reinicio |
| RF-07 | Generar y confirmar plan IA | Parcial: pantalla usa planificador local, no AiClient.plan | Validar propuesta con IA, conflictos, fecha límite y confirmación previa |
| RF-08 | Sincronizar Google Calendar | Parcial: Calendar Provider, depende del calendario elegido | Comprobar evento en Google remoto, actualización y ausencia de duplicados |
| RF-09 | Notificaciones y alertas | Parcial: avisos de antelación fija | Configurar/desactivar por actividad, reiniciar y verificar reprogramación |
| RF-10 | Seguimiento académico por curso | Parcial: próximos eventos y filtro por estado | Filtrar por curso y pendientes de validar, incluidas sin clasificar |
| RF-11 | Prevenir duplicados | Parcial: detecta y omite/rechaza | Mostrar Sobrescribir/Cancelar y mantener IDs/avisos/sesiones |
| RF-12 | Permisos del dispositivo | Parcial: calendario, micro, avisos; picker del sistema | Probar concedido, denegado, revocado y cancelación de picker/cámara |
| RF-13 | Personalizar perfil | Presente en código | Editar y reiniciar app; comprobar persistencia |
| RF-14 | Configurar cursos y abreviaturas | Presente en código | Comprobar abreviaturas únicas y clasificación por abreviatura |
| RF-15 | Compartir desde otras apps | Presente en código mediante intents | Compartir texto, imagen y PDF reales desde otras apps |
| RF-16 | Asignar apuntes en carpetas | Parcial: agrupación/editado de curso y carpeta | Clasificar automáticamente según curso; manejar curso indeterminado |
| RF-17 | Configurar horario | Parcial: bloques manuales de disponibilidad | Aclarar importación de horario; importar/revisar y evitar cruces |
| RF-18 | Personalizar priorización de estudio | Presente en código: prioridad/dificultad alimentan planificador | Comparar casos equivalentes y comprobar reparto de sesiones |
| RF-19 | Gestionar cambios de cronograma | Parcial: recalcular tras editar manualmente | Importar cambio externo y permitir confirmar/modificar/descartar |
| RF-20 | Contenido sin clasificar | Parcial: apuntes y tareas pendientes por validar | Mostrar todas las entradas sin curso y mover tras clasificación |
| RF-21 | Papelera | Presente en código: restaurar/eliminar | Eliminar y restaurar curso/apuntes y relaciones; purga irreversible |
| RF-22 | Importar PDF, imágenes y capturas | Presente en código | Probar PDF, captura, imagen y formatos inválidos |
| RF-23 | Gestionar anotaciones | Presente en código | Crear/editar/mover nota y comprobar persistencia |
| RF-24 | Planificación mediante audio IA | Parcial respecto al texto vigente: dictado+planificador local | Probar voz, transcripción, extracción y plan mediante IA si se exige |
| RF-25 | Generar reporte PDF | Presente en código | Exportar, abrir y cotejar tareas/fechas/estados filtrados |
| RF-26 | Integración Moodle | Presente en código, pendiente de servidor autorizado | Consultar cursos/tareas con token válido y repetir sin duplicar |
| RF-27 (nuevo) | Suscripción al calendario del aula por URL ICS | Implementación en `AulaCalendarFeed`, `AulaCalendarRepository`, `AulaCalendarNotifications`, `AulaCalendarCard` y WorkManager | Importar por UID sin repetir; actualizar fecha/hora, notificar cambios y vencimientos; cifrar URL; verificar consulta real y trabajo periódico. Evidencia y límites en `docs/RF27_CALENDARIO_AULA.html` |
| RF-28 | Importar cursos desde foto o documento y confirmar cada alta | `CourseDocumentReader`, `CourseExtractor`, `CourseImportStore`, `CoursesScreen` | OCR de imagen/PDF, texto Word/TXT/CSV, corrección individual, descartar/pausar/reanudar, nombres y abreviaturas únicos; sin altas antes de confirmar |

## Diferencias importantes a resolver

- **RF-27 histórico:** el acceso al portal permanece como función previa. El RF-27 nuevo de diciembre corresponde a la suscripción ICS y debe distinguirse expresamente al actualizar los informes formales.
- **RF-01, actualización 2026-12-02:** coexistencia de Google, PIN por perfil Google y perfiles exclusivamente locales separados; detalle en `docs/PIN_Y_CURSOS_AULA.html`. Consultar la validación de la entrega 1.3 para el alcance comprobado.
- **RF-02/08:** Calendar Provider local no acredita por sí mismo OAuth Google directo ni confirma sincronización remota.
- **RF-03/07/24:** OCR ML Kit, planificación local y dictado no equivalen necesariamente a OCR multimodal y planificación **mediante IA** descritos en los RF actuales.
- **RF-17:** bloques de disponibilidad manuales no demuestran importación de un horario desde archivo.
- **RF-26:** el Documento de Visión anterior excluía Moodle en la primera versión, mientras la lista actual lo incluye. La lista actual prevalece para este plan; actualizar el Documento de Visión si se necesita trazabilidad académica formal.
- **La app no tiene una certificación RF actual**: la auditoría previa reportó pruebas unitarias `NO-SOURCE`, avisos de Lint y ausencia de pruebas end-to-end y credenciales de integración.

## Cómo cerrar cada RF

Actualización 2026-12-02, versión 1.4: RF-03/05/19 comparten importación con destinos apunte/tareas/ambos; RF-24 se presenta en Tareas para introducir actividades por voz; RF-07 mantiene Plan para sesiones de actividades existentes. Materiales sustituye la pestaña Importar y conserva carpetas/apuntes anteriores. RF-27 se presenta como Aula Virtual UPT; Google Calendar queda separado y Moodle por token se retira de esa pantalla sin borrar credenciales. Ver `docs/TAREAS_MATERIALES.html` y `docs/TAREAS_MATERIALES_VALIDACION.json` para límites y pruebas efectivamente ejecutadas.

Para cada RF guardar: identificador, caso y datos de prueba, entorno (emulador/teléfono y API), resultado real, evidencia, defectos y persona revisora. `Presente en código` no equivale a `Aceptado`.

Actualización 2026-12-02, versión 1.5: Perfil y Permisos se agrupan en Ajustes. Google Calendar conserva una sola configuración visible en Permisos; se oculta el formulario técnico de IA sin alterar el análisis. Horario pasa a llamarse Disponibilidad de estudio y se abre desde Plan. Se conservan Reporte y el acceso rápido Sin clasificar. La vista semanal combinada con eventos Google es la próxima mejora elegida, aún no implementada. Evidencias y límites: `docs/MENU_AJUSTES.html` y `docs/MENU_AJUSTES_VALIDACION.json`.

## Referencias

- `AUDITORIA_RF01_RF27.md` (documento original inalterado).
- `PLAN_ADOPCION_SKILLS.md` (documento original inalterado).
- `PLAN_ADOPCION_ANDROID_COMPOSE.md` (adaptación móvil).
- `docs/referencias/FD02_DOCUMENTO_VISION.md` (visión histórica).


Corrección 1.5.1 (2026-12-02): Disponibilidad de estudio se abre desde Más herramientas, no desde Plan. Atrás vuelve a Más. Se conservan bloques y lógica de planificación; consultar docs/DISPONIBILIDAD_MAS_VALIDACION.json.

Extensión de interfaz 1.6 (2026-12-02): widgets Android de tareas pendientes, registro manual/audio/importación, próxima sesión y progreso de tareas. Accesos a RF-05/07/17/19/24 con perfil vinculado y títulos ocultos por defecto. Ver docs/WIDGETS.html y docs/WIDGETS_VALIDACION.json para alcance y verificación.

Ajuste 1.6.1 (2026-12-02): los cuatro widgets parten de 3 × 2 celdas, permiten reducirse a 160 × 120 dp y adaptan los detalles a la altura y fuente. Los botones de registro están alineados en una fila. Validación efectiva: docs/WIDGETS_VALIDACION.json.


Rediseño visual 2.0 (2026-12-02): cinco vistas de Stitch traducidas a Compose; sistema visual común en pantallas secundarias y widgets. Se conservan RF y modelos de dominio. Evidencias y adaptaciones: docs/REDISENIO_STITCH.html y docs/REDISENIO_STITCH_VALIDACION.json.

Ajuste 2.1 (2026-12-02): tareas compactas, panorama académico siempre desplegado, cursos en cuadros con detalles/edición y selector de importación, iconos coherentes y textos de Más abreviados. Se elimina la tarjeta informativa de archivos e imágenes. Ver docs/SIMPLIFICACION_UI_2_1.html y su validación.

Ajuste 2.2 (2026-12-02): carpeta opcional en el menú de tarea; título de 16 sp hasta tres líneas y controles verticales. Avisos por perfil configurables el día anterior a hora HH:mm y 30 minutos antes (alarmas inexactas; sin hora se usa 23:59). Widget de progreso 2 × 2 con libro expresivo, completar pendientes con títulos visibles y previews actualizadas en los tres mecanismos Android. Amplía los accesos y avisos existentes sin cambiar los motores de IA, autenticación o sincronización. Evidencias: docs/TAREAS_AVISOS_WIDGETS_2_2.html y docs/TAREAS_AVISOS_WIDGETS_2_2_VALIDACION.json.
