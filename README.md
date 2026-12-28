# Curation

Organizador de la galería de fotos para Android. *Tu galería, bien elegida.*

- **Fotos**: tu galería por día o por mes, con filtros, selección múltiple y visor con zoom.
- **Álbumes**: álbumes propios que no copian ni mueven los archivos, más favoritas, capturas, videos y carpetas del teléfono.
- **Ordenar**: decide foto por foto. Derecha conserva, izquierda descarta, arriba marca favorita. Se puede deshacer, y nada se mueve hasta confirmar.
- **Limpiar**: encuentra repetidas, borrosas, capturas viejas y archivos pesados. Nunca preselecciona una favorita.
- **Papelera**: usa la del sistema; Android la vacía a los 30 días.

## Privacidad

Las fotos se analizan en el teléfono. La app no pide permiso de internet, así que no puede enviarlas a ningún lado. Mover a la papelera, restaurar y borrar siempre pasa por la confirmación de Android.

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
| `data/` | MediaStore, base de datos Room (favoritas, álbumes, análisis) y ajustes |
| `ui/` | ViewModel y pantallas en Jetpack Compose |
| `brand/` | Icono maestro en SVG e imagen de 512 px para la tienda |

Kotlin, Jetpack Compose, Room y Coil. Tipografías Sora e Inter, con licencia SIL Open Font License.
