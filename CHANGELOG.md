# Changelog

## v0.9.0 — 2026-12-22
- **Todo se actualiza solo**: juegos, región, sesiones y versión, sin tocar el botón de recargar.
- **Región automática** según tu conexión, preguntada a la propia Steam. Puedes fijarla a mano en Ajustes.
- **Inicio de sesión sin botón «Listo»**: la app detecta que entraste, carga tus juegos y empieza a reclamar.
- **Sesiones que no se caen**: cuando el pase temporal de Steam o Epic caduca, la app lo renueva en vez de darte por desconectado.
- **Reclamo automático inmediato** en cuanto aparece algo pendiente, con una tarjeta en vivo que muestra el juego, la cuenta y el paso.
- **Actualizaciones inteligentes**: la versión nueva se descarga sola, avisa dentro de la app y se instala cuando no la estás usando.
- **Ventana de configuración** al abrir si falta activar algo, con «Ver después» y «No mostrar más».
- **Precio del juego que falta**: si un complemento es de un juego de pago, se ve ese juego con su precio en la moneda de cada cuenta y su descuento, con enlace a la tienda. En Steam y en Epic.
- Efectos nuevos: luces en movimiento, brillos, entradas animadas, halo en la cuenta activa y confeti al terminar.

## v0.8.1 — 2026-12-22
- Créditos actualizados.

## v0.8.0 — 2026-12-22
- **App nueva para Windows y Linux**: varias cuentas por tienda, región y complementos como en Android, icono junto al reloj, inicio con la sesión y reclamo en segundo plano.
- **Actualización remota en los tres sistemas** desde GitHub, con verificación antes de instalar.
- Créditos en Ajustes: idea original para PC de vogler y versión Android y escritorio de RFC12.
- Página web con demostración en vivo y página de GitHub nueva con video, capturas y botones de descarga.

## v0.7.0 — 2026-12-22
- **Reclamo por cuentas rediseñado**: cada cuenta tiene su foto con un anillo de avance, el juego en curso entra y sale con animación y la lista queda agrupada por cuenta. Lo que necesita tu ayuda pasa al final y no frena a las demás cuentas.
- **Inicio nuevo**: resumen con lo que falta por reclamar, cuentas en tarjetas, filtros por tienda y complementos.
- **Región por cuenta**: la app detecta el país de cada cuenta (o lo eliges tú) y solo muestra y reclama lo que se regala en ese país.
- **Complementos**: se muestra a qué juego pertenecen. Si falta ese juego y es gratis, se añade primero; si es de pago, la app lo avisa.
- **Segundo plano**: revisa justo cuando empieza el siguiente regalo anunciado, admite cada 3 horas, reparte las colas largas y no repite avisos. Botones para quitar el límite de batería y abrir el inicio automático del teléfono.
- **Idioma con bandera** en la pantalla de inicio: cambia la app, las tiendas y las notificaciones.
- Steam: la biblioteca de cada cuenta se comprueba en una sola consulta.
- Créditos en Ajustes: idea original para PC de vogler y versión para Android de RFC12.
- Seguridad: un pedido de Epic que muestre un total distinto de cero no se confirma nunca.

## v0.6.1 — 2026-12-13
- Steam mucho más rápido: la app hace la misma petición de licencia gratuita que el botón de Steam, sin salir de la página, y confirma en tu biblioteca en pocos segundos. Antes, al pulsar el botón, Steam te llevaba a la página de tu cuenta y el reclamo se quedaba ahí.
- Steam se abre en el idioma de la app aunque tu cuenta tenga otro idioma configurado.
- Barra de progreso por pasos reales de cada tienda (Abrir › Licencia › Biblioteca en Steam; Abrir › Obtener › Pedido › Biblioteca en Epic), con contador de segundos.
- Comprobación más frecuente del estado de la página.

## v0.6.0 — 2026-12-13
- Steam: la tienda se abre en el idioma de la app (antes podía salir en chino), reconoce más mensajes de confirmación y, si no aparece ninguno, recarga la página para comprobar que el juego ya está en tu biblioteca.
- Pantalla de reclamo rediseñada: portada del juego, cuenta con su foto de perfil, barra de progreso y cola con miniaturas.
- Las cuentas muestran la foto de perfil de la tienda cuando existe (las ya conectadas la obtienen en la próxima verificación de bibliotecas).

## v0.5.4 — 2026-12-13
- Steam: reconoce las promociones gratis cuyo botón «Agregar a la cuenta» pasa por el formulario de licencia gratuita (por ejemplo, el paquete de World of Warships); antes se quedaban en «cargando página».
- Steam: la sesión se detecta también en el diseño móvil de la tienda.

## v0.5.3 — 2026-12-13
- Epic: si su comprobación anti-bots rechaza el pedido automático («Se ha producido un error al intentar procesar tu solicitud»), la app deja de insistir, te muestra la página para que toques «Agregar a la biblioteca» y continúa sola en cuanto Epic confirma.
- Epic: ya no se abre la página /purchase suelta (en la tienda nueva siempre fallaba); si el pago no aparece, se recarga la página del juego una vez.
- Epic: la app usa el agente de usuario real de tu WebView en vez de hacerse pasar por Chrome de Windows.

## v0.5.2 — 2026-12-13
- Epic (tienda nueva): la ventana «Esto es gratis. Agrégalo a tu biblioteca» ahora se pulsa sola.
- Epic: el pago se abre en un marco de otro dominio que antes la app no podía leer (se quedaba en «Obtener» con un cuadro negro). Ahora la app inyecta su script también en ese marco: acepta los términos, pulsa «Agregar a la biblioteca» y avisa cuando termina.

## v0.5.1 — 2026-12-13
- Epic: si guardaste tu fecha de nacimiento (18+), la app aplica en cada cuenta el mismo ajuste que Epic guarda tras su verificación de edad, así la ventana de fecha ya no bloquea el reclamo.
- Si falta la fecha de nacimiento, la pantalla lo indica en vez de quedarse en «cargando página».
- Los errores del script ahora se muestran en pantalla y en el diagnóstico en lugar de quedar ocultos.

## v0.5.0 — 2026-12-13
- **Verificar bibliotecas**: la app revisa con cada cuenta, en segundo plano y sin pulsar nada, si la tienda ya muestra el juego «En la biblioteca», y marca Reclamado o pendiente. Se ejecuta al abrir la app, al terminar un reclamo y con el botón «Verificar bibliotecas». Si una sesión venció, la cuenta se marca para volver a conectarla.
- Un reclamo interrumpido ya no se queda en «Reclamando».

## v0.4.2 — 2026-12-13
- Epic: flujo completo confirmado con la secuencia real (Obtener → Agregar a la biblioteca → «Tu pago está en proceso» → «Es todo tuyo · Gracias por tu pedido»). La app espera mientras el pago se procesa sin volver a pulsar, y reconoce «Es todo tuyo» como reclamado.

## v0.4.1 — 2026-12-13
- Epic: pulsa el nuevo botón final «Añadir a la biblioteca» (antes «Realizar pedido»).
- Corregido otro falso «captcha»: el reto oculto de hCaptcha que Epic precarga ya no detiene el reclamo; solo cuenta un reto grande, en pantalla y visible, y solo después de pulsar el botón.

## v0.4.0 — 2026-12-13
- **Epic reclama solo de verdad**: el script se rehízo comprobándolo en la página real. Encuentra «Obtener» por su texto (Epic quitó el identificador que se usaba), detecta la sesión con el indicador oficial de Epic y maneja contrato de licencia, «Sí, comprar ahora», avisos de dispositivo y «Realizar pedido».
- **Verificación de edad automática**: guarda una vez tu fecha de nacimiento en Ajustes y la app responde sola las verificaciones de edad de Epic (como el autocompletar del navegador). Se guarda solo en el teléfono.
- PIN parental y región no disponible se detectan y se informan.

## v0.3.2 — 2026-12-13
- Epic: cierra el aviso de cookies (solo esenciales), continúa avisos de contenido +16/+18 si confirmas en Ajustes que eres mayor de edad, y reintenta por la página de pago si la ventana de pago queda vacía.
- Botón «Copiar diagnóstico» en la pantalla de reclamo para reportar atascos.

## v0.3.1 — 2026-12-13
- **Epic**: el reclamo ya no se queda en «cargando página»: se abre la página del juego, se pulsa Obtener y luego Realizar pedido dentro de su ventana de pago (vista de escritorio).
- **Reclamo más cómodo**: lista de progreso por cuenta y juego; la página solo se muestra si necesitas actuar (o con «Ver página»). Varias cuentas se procesan seguidas, cada una en su biblioteca.

## v0.3.0 — 2026-12-13
- **Actualización dentro de la app**: «Instalar y reiniciar» descarga la nueva versión, verifica paquete, versión y firma, y la instala con el instalador de Android. Solo la primera vez Android pide permiso para instalar y confirmación; después (Android 12+) se actualiza sin pasos extra.

## v0.2.0 — 2026-12-13
- **Multicuentas**: varias cuentas por tienda, cada una con su propio perfil aislado del navegador integrado (requiere Android System WebView 123+). La cuenta de la v0.1.0 se conserva.
- **Reclamo manual y automático por cuenta**: botón Reclamar (por juego o todo) e interruptor «Auto» en cada cuenta para el segundo plano.
- **Captcha**: se corrigió un falso positivo; el captcha invisible de Epic ya no detiene el reclamo. Si aparece un reto visible, la app espera a que lo resuelvas y continúa sola. La app no resuelve ni evita captchas.

## v0.1.0 — 2026-12-13
Primera versión: launcher con cuentas Epic/Steam/GOG, detección de juegos gratis (actuales y próximos), reclamo asistido en navegador integrado, abrir en cualquier navegador, revisión en segundo plano de bajo consumo, reclamo automático experimental, notificaciones, historial, aviso de actualizaciones y 5 idiomas.
