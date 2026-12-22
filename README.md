# Free Games Claimer · Android

App Android **no oficial** que detecta y reclama juegos gratis de **Epic Games**, **Steam** (juegos que se regalan para quedártelos) y **GOG**, inspirada en [vogler/free-games-claimer](https://github.com/vogler/free-games-claimer).
Idiomas: Español · English · Português · Français · 日本語.

## Créditos
- **Idea original para PC:** [vogler](https://github.com/vogler), con [free-games-claimer](https://github.com/vogler/free-games-claimer).
- **Versión para Android:** [Roger Florez Camargo (RFC12)](https://github.com/RFC12), con [free-games-claimer-android](https://github.com/RFC12/free-games-claimer-android).

## Capturas (emulador Pixel 6)
| Inicio | Gratis ahora | Reclamo por cuentas¹ | Ajustes | 日本語 |
|---|---|---|---|---|
| ![](docs/screenshots/01_launcher_es.png) | ![](docs/screenshots/02_free_games_es.png) | ![](docs/screenshots/demo_claim.png) | ![](docs/screenshots/05_settings_es.png) | ![](docs/screenshots/01_launcher_ja.png) |

¹ Con cuentas y juegos inventados para la demostración; el resto son datos en vivo.

## Descargar
Última versión en [Releases](https://github.com/RFC12/free-games-claimer-android/releases/latest) (`FreeGamesClaimer-vX.Y.Z.apk`, firmado). La app avisa cuando hay una nueva.

## Funciones
- **Varias cuentas por tienda** (Epic, Steam, GOG), cada una con su sesión separada, su foto y su país.
- **Juegos según la región de cada cuenta**: el país se detecta en la tienda o se elige a mano.
- **Complementos (DLC)**: indica a qué juego pertenecen; si ese juego falta y es gratis, lo añade primero.
- **Reclamo automático en segundo plano** con WorkManager: cada 3/6/12/24 h y justo cuando empieza el siguiente regalo anunciado, solo con red y batería suficiente (opcional solo Wi-Fi).
- **Avance por cuentas en tiempo real**; lo que necesita tu ayuda pasa al final de la cola.
- Si la tienda pide **captcha o confirmación**, la app se detiene y te deja resolverlo: nunca lo evita ni lo resuelve. Un pedido con un total distinto de cero no se confirma.
- **Idioma con bandera**: cambia la app, las tiendas y las notificaciones.
- **Abrir en cualquier navegador** instalado, actualización desde la propia app, historial y borrado total.

## Privacidad
No guarda contraseñas: inicias sesión en la web oficial de cada tienda y solo quedan sus cookies de sesión en el dispositivo. Sin servidores propios, analíticas ni anuncios. La copia de seguridad de Android está desactivada.

## Limitaciones
- Las tiendas cambian sus páginas; los scripts de reclamo pueden necesitar ajustes.
- Epic suele pedir hCaptcha a navegadores automatizados: tendrás que resolverlo tú.
- GOG solo tiene sorteos ocasionales; su reclamo es experimental.
- Varias cuentas de la misma tienda requieren un Android System WebView reciente.
- Algunas marcas de teléfono frenan las apps cerradas: permite la batería sin límite y el inicio automático desde Ajustes.
- Usa la app con tus cuentas y respeta los términos de cada tienda.

## Compilar
`./gradlew testDebugUnitTest lintDebug assembleDebug` (JDK 17, Android SDK 35).

## Licencia
AGPL-3.0, como el proyecto original. No afiliado a Epic Games, Valve ni CD PROJEKT.
