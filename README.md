# LOQY Downloader para Android (v1.3)

App nativa (Kotlin + Jetpack Compose) para descargar **video (MP4)** y **audio (MP3/M4A)** desde enlaces, con interfaz oscura al estilo SnapTube y la paleta LOQY (negro `#000000`, blanco y teal `#019CAF`, tomados del logo).

## Novedades de la v1.3
- **YouTube Music**: acceso directo en Inicio; los enlaces de `music.youtube.com`, SoundCloud y Bandcamp abren el selector directamente en **Audio** (MP3 preseleccionado en listas y álbumes). Las "mezclas/radios" automáticas (`list=RD…`) ya no se ofrecen como lista.
- **Importar listas de Spotify** (sin API ni cuenta, funciona aunque no seas Premium):
  1. Consigue el archivo: **CSV** de Exportify / TuneMyMusic / Soundiiz, o el **JSON** de Spotify → *Ajustes › Privacidad › Descargar tus datos* (trae `Playlist1.json`; Spotify tarda unos días en enviarlo).
  2. En Inicio toca **Importar lista de Spotify** y elige el archivo.
  3. LOQY busca cada canción en YouTube (prefiere el audio "– Topic" y compara la duración) y te muestra la coincidencia **antes** de descargar. Las dudosas aparecen con ⚠ y desmarcadas.
  4. Descarga en MP3/M4A con título, artista y álbum de Spotify, carátula, nombre `Artista - Título` y numeración opcional.
  También acepta un `.txt` con una canción por línea (`Artista - Título`). Máximo 300 canciones por lista.

> Por qué no conectar la cuenta de Spotify: desde marzo de 2026 las apps de desarrollador exigen que su dueño tenga **Premium activo**; si vence, la app deja de funcionar.

## Novedades de la v1.2
- **Listas de reproducción completas**: elige cuáles bajar o todas, con numeración opcional (`01 - Título`). Máximo 200 videos por lista. Desde un video de YouTube que está en una lista aparece "Ver lista completa".
- **Descarga directa al compartir**: en Ajustes eliges *Preguntar / Video / Audio* y la calidad rápida. Compartir → LOQY empieza a bajar sin abrir la app.
- **Widget "Pegar enlace y descargar"**: lee el enlace copiado y lo descarga (o abre el selector, según la acción elegida).
- **MP3 con carátula**, título, artista y demás etiquetas. (La carátula sólo en MP3; M4A lleva etiquetas de texto.)
- **Pausar y reanudar**: conserva lo ya descargado. También se pueden reanudar las descargas interrumpidas.
- **Recortar fragmento**: de `1:20` a `2:45`, en video o audio. Usa cortes exactos, así que tarda un poco más y no muestra porcentaje.
- **Buscador con historial y sugerencias** (las sugerencias en línea se pueden desactivar en Ajustes).
- **Descargas**: buscar, ordenar (fecha / nombre / tamaño) y **selección múltiple** (mantén pulsado) para compartir o eliminar.
- **Animaciones**: transiciones entre pestañas, selector de formatos y navegador; barra de progreso con degradado teal; estados vacíos animados.

## Cambios de la v1.1

**Diseño (estilo SnapTube)**
- **Inicio**: buscador "pega un enlace o busca…", cuadrícula de sitios populares, aviso automático cuando copias un enlace y lista de descargas recientes.
- **Navegador integrado**: abres YouTube/TikTok/Instagram/etc., llegas al video y tocas el botón flotante de descarga.
- **Hoja de formatos**: miniatura, título, duración y lista de calidades **reales** del video (solo las que existen) con tamaño aproximado; pestañas Video / Audio.
- **Descargas**: filtros (Todo / En curso / Video / Audio), miniaturas, progreso, reproducir, compartir, reintentar y eliminar archivo.
- **Ajustes**: descargas simultáneas (1–3), detección de portapapeles y botón **Actualizar yt-dlp**.
- Compartir desde cualquier app → **LOQY** abre directamente el selector de formato.

**Descargas más fiables**
- Formatos elegidos con ordenación de yt-dlp (`res, h264, aac`): el MP4 resultante se reproduce en cualquier teléfono; si la calidad pedida no existe, cae a la mejor disponible en vez de fallar.
- **Actualización de yt-dlp** (automática cada 12 h y manual en Ajustes). Es la causa nº 1 de "ya no descarga" en YouTube/TikTok.
- Descarga de fragmentos en paralelo (`-N 4`), reintentos y timeouts.
- Hasta 3 descargas simultáneas, cola, cancelación real y reintento.
- Progreso corregido (video + audio se reparten el porcentaje) y estado "Procesando" mientras FFmpeg une/convierte.
- Notificación de progreso única + notificación al terminar.
- Archivos finales en **Películas/LOQY** (video) y **Música/LOQY** (audio): aparecen en Galería y reproductores de música.
- Errores traducidos a mensajes claros.
- APK ~⅓ del tamaño: solo `arm64-v8a`.

## Requisitos
- Android Studio con **JDK 17**, Android SDK 35.
- Teléfono con Android **10 o superior** (arm64).
- Internet para descargar dependencias y analizar enlaces.

## Compilar el APK
1. Extrae el ZIP en una carpeta normal y ábrela con **Android Studio > Open**.
2. Espera a que sincronice Gradle (si pide el wrapper: `gradlew.bat --version`).
3. **Build > Build APK(s)** → `app/build/outputs/apk/debug/app-debug.apk`.
4. Cópialo al teléfono e instálalo (o **Run > Run 'app'** por USB).

## Si algo falla
| Problema | Solución |
|---|---|
| "Could not resolve …youtubedl-android…" | Revisa que la versión de `app/build.gradle.kts` exista en Maven Central; prueba `0.18.0` o la última publicada. |
| Un sitio "dejó de funcionar" o error 403 / "confirma que no eres un bot" | **Ajustes → Actualizar yt-dlp**. |
| Crash al abrir en un emulador | Añade `"x86_64"` a `abiFilters` en `app/build.gradle.kts`. |
| Un enlace no se analiza | Puede ser privado, con login, con DRM o de región bloqueada. |

## Uso responsable
La app es de uso personal y funciona 100 % en tu teléfono: sin servidor propio, cuentas, anuncios ni analíticas. No elimina DRM ni evita sistemas de acceso. Respeta los derechos de autor y los términos de cada sitio.

## Estructura
```
app/src/main/java/com/loqy/downloader/
├─ MainActivity.kt        Activity + navegación inferior
├─ MainViewModel.kt       Estado: análisis, navegador, portapapeles, ajustes
├─ Engine.kt              yt-dlp/FFmpeg, análisis de enlaces, errores
├─ DownloadService.kt     Cola, pausa, descargas, notificaciones, guardado (MediaStore)
├─ ShareReceiverActivity.kt  Compartir → LOQY y widget (invisible)
├─ LoqyWidgetProvider.kt  Widget de pegar y descargar
├─ Importer.kt            Lector de CSV/JSON/texto y buscador de coincidencias
├─ DownloadData.kt        Historial, preferencias y validación de enlaces
├─ Files.kt               Abrir / compartir / borrar archivo
└─ ui/                    Theme, Components, Home, Downloads, Browser, FormatSheet, ImportSheet, Settings
```
Los colores están en `ui/Theme.kt` (objeto `Loqy`) y `res/values/colors.xml`.

## Tecnologías y licencias
- Jetpack Compose / AndroidX, Coil (Apache-2.0).
- [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0) · [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense) · [FFmpeg](https://ffmpeg.org/legal.html).
- Si redistribuyes el APK, respeta la licencia GPL-3.0 (ver `LICENSE-GPL-3.0.txt`).

## Estado de verificación
Código revisado manualmente contra la API de youtubedl-android, **pero no compilado ni probado en un dispositivo** (el entorno donde se generó no tiene Android SDK). Si Android Studio muestra algún error, copia el mensaje de la ventana **Build**.
