# Curation

Organizador de la galería de fotos para Android. *Tu galería, bien elegida.*

- **Fotos**: tu galería por día o por mes, con filtros, selección múltiple, visor con zoom y reproductor de video.
- **Álbumes**: cada uno es una carpeta del teléfono (`Pictures/<álbum>`): al asignar una foto, el archivo se mueve ahí, y al quitarla vuelve a su lugar. La portada muestra hasta tres fotos, elegidas por ti o las más recientes. Es la pantalla de inicio, y se ordenan por última modificación, nombre, fecha, cantidad o tamaño. Además, favoritas, capturas, videos y carpetas del teléfono.
- **Ordenar**: decide foto por foto. Derecha conserva, izquierda descarta, arriba marca favorita. También manda a la carpeta privada o a otra app de bóveda. Se puede deshacer, y nada se mueve hasta confirmar.
- **Limpiar**: encuentra repetidas, borrosas, capturas viejas y archivos pesados. Nunca preselecciona una favorita.
- **Buscar**: por mes, carpeta, álbum, etiqueta, ciudad o por el texto que aparece dentro de la foto (tickets, chats, notas).
- **Editor**: recorta, gira, filtros, luz y color. Guarda siempre una copia; la original no cambia.
- **Carpeta privada**: saca fotos de la galería y las abre con huella, rostro o PIN. Se organizan en carpetas propias, y un álbum completo se mueve de una vez. Viven dentro de la app: se pierden si se desinstala.
- **Papelera**: usa la del sistema; Android la vacía a los 30 días.

## Privacidad

Las fotos se analizan en el teléfono. La app no pide permiso de internet, así que no puede enviarlas a ningún lado. Leer texto y reconocer lugares también ocurre sin conexión, con modelos y un catálogo de ciudades incluidos en la app. Mover a otra carpeta o a la papelera, restaurar y borrar siempre pasa por la confirmación de Android. En Android 12 o posterior se puede activar «Mover sin preguntar» en Ajustes; entonces Android ya no confirma, y la app pregunta por su cuenta antes de borrar para siempre.

## Compilar

Necesita JDK 17 o posterior y el SDK de Android 36. Funciona en Android 11 (API 30) o posterior.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug
./gradlew testDebugUnitTest    # pruebas, sin teléfono ni emulador
```

Las pruebas de interfaz guardan capturas en `app/build/capturas`. Para usar fotos propias, indica una carpeta con archivos `dias_minutos_carpeta_nombre.jpg`:

```sh
CURATION_FOTOS=/ruta/fotos ./gradlew testDebugUnitTest --tests '*InterfazTest*'
```

## Estructura

| Carpeta | Contenido |
|---|---|
| `domain/` | Reglas sin interfaz: huella y nitidez, grupos de limpieza, búsqueda y textos |
| `data/` | MediaStore, base de datos Room, lector de texto, análisis de fondo y ajustes |
| `ui/` | ViewModel y pantallas en Jetpack Compose |
| `tools/` | Cómo se generaron el modelo de lectura reducido y el catálogo de ciudades |
| `brand/` | Icono maestro en SVG e imagen de 512 px para la tienda |

## Terceros

Kotlin, Jetpack Compose, Room, Coil y ONNX Runtime. Modelos PP-OCR de PaddleOCR (Apache 2.0, reducidos a caracteres latinos). Ciudades de GeoNames (CC BY 4.0). Tipografías Sora e Inter (SIL Open Font License). Los textos completos están en la app, en Acerca de → Licencias.

ONNX Runtime está fijo en 1.22.0 a propósito: las versiones recientes agregan telemetría y el permiso de internet.
