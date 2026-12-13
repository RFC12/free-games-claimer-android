# Free Games Claimer · Android

App Android **no oficial** que detecta y reclama juegos gratis de **Epic Games**, **Steam** (juegos que se regalan para quedártelos) y **GOG**, inspirada en [vogler/free-games-claimer](https://github.com/vogler/free-games-claimer).
Idiomas: Español · English · Português · Français · 日本語.

## Capturas reales (emulador Pixel 6, datos en vivo)
| Launcher | Gratis ahora | Steam | Ajustes | 日本語 |
|---|---|---|---|---|
| ![](docs/screenshots/01_launcher_en.png) | ![](docs/screenshots/02_free_games_es.png) | ![](docs/screenshots/03_more_es.png) | ![](docs/screenshots/05_settings_es.png) | ![](docs/screenshots/01_launcher_ja.png) |

## Descargar
Última versión en [Releases](https://github.com/RFC12/free-games-claimer-android/releases/latest) (`FreeGamesClaimer-vX.Y.Z.apk`, firmado). La app avisa cuando hay una nueva.

## Funciones
- **Launcher** con tus cuentas conectadas (Epic, Steam, GOG), estado de sesión y nombre de usuario.
- **Detección sin iniciar sesión** con fuentes públicas de cada tienda; muestra juegos gratis actuales y próximos (Epic), con imagen y tiempo restante.
- **Reclamo con un toque** dentro del navegador integrado usando tu sesión. Si la tienda pide **captcha, verificación de edad o términos**, la app se detiene y te deja resolverlo: nunca los evita ni los resuelve automáticamente.
- **Abrir en cualquier navegador** instalado (Chrome, Firefox, Brave, Edge, Opera, Samsung Internet, DuckDuckGo, Vivaldi…), con navegador predeterminado configurable.
- **Segundo plano de bajo consumo**: WorkManager cada 6/12/24 h, solo con red y batería suficiente (opcional solo Wi-Fi). Notifica juegos nuevos; el reclamo automático en segundo plano es opcional y experimental.
- **Aviso de nuevas versiones** con ventana emergente, historial de reclamos y borrado total.

## Privacidad
No guarda contraseñas: inicias sesión en la web oficial de cada tienda y solo quedan sus cookies de sesión en el dispositivo. Sin servidores propios, analíticas ni anuncios. La copia de seguridad de Android está desactivada.

## Limitaciones
- Las tiendas cambian sus páginas; los scripts de reclamo pueden necesitar ajustes.
- Epic suele pedir hCaptcha a navegadores automatizados: tendrás que resolverlo tú.
- GOG solo tiene sorteos ocasionales; su reclamo es experimental.
- Una cuenta por tienda.
- Usa la app con tus cuentas y respeta los términos de cada tienda.

## Compilar
`./gradlew testDebugUnitTest lintDebug assembleDebug` (JDK 17, Android SDK 35).

## Licencia
AGPL-3.0, como el proyecto original. No afiliado a Epic Games, Valve ni CD PROJEKT.
