<p align="center">
  <img src="design/icono-app/play_store_512.png" width="120" alt="Ícono de Gestionando">
</p>

<h1 align="center">Gestionando</h1>

<p align="center">
  <b>Un gestor de archivos para Android sin anuncios, sin cuentas y sin internet: nada sale de tu teléfono si tú no lo compartes.</b><br>
  <a href="README.md">Read in English</a>
</p>

<p align="center">
  <img src="docs/screenshots/files.png" width="200" alt="Archivos">
  <img src="docs/screenshots/folder.png" width="200" alt="Una carpeta">
  <img src="docs/screenshots/cleanup.png" width="200" alt="Limpieza">
</p>

Gestionando hace todo lo que necesito con los archivos de mi teléfono: explorar, mover, comprimir, compartir y liberar espacio. Empezó como el gestor de archivos de [LeemosTodos](https://github.com/degar098/LeemosTodos), mi lector de documentos, y se volvió una app aparte para que cada una se dedique a una sola cosa. Está hecho de forma nativa en Kotlin y Jetpack Compose, con un estilo pixel art propio.

## Funciones

**Archivos**
- Almacenamiento interno y tarjetas SD, con accesos rápidos a las carpetas de siempre y tus propios favoritos.
- Copiar, mover, cambiar nombre y borrar, con selección múltiple y un selector de carpeta para el destino.
- Si el nombre ya existe, eliges entre conservar ambos, reemplazar u omitir.
- Lista o cuadrícula, por nombre, fecha, tamaño o tipo, con orden natural ("Vol 2" antes que "Vol 10").
- Miniaturas de fotos, videos, PDF y APK.
- Archivos por categoría (imágenes, videos, audio, documentos, APK, comprimidos) y lista de recientes.
- Búsqueda por nombre en todo el teléfono o en una carpeta, sin distinguir acentos, mayúsculas ni orden de las palabras.

**Comprimidos**

| Formato | Ver contenido | Extraer | Crear |
|---|---|---|---|
| ZIP | Sí | Sí, también con contraseña | Sí, sin contraseña |
| RAR, 7z, TAR y TAR.GZ, entre otros ([libarchive](https://github.com/zhanghai/libarchive-android)) | Sí | Sí, sin contraseña | No |

**Limpieza**
- Análisis de almacenamiento: cuánto ocupa cada tipo de archivo y las carpetas y archivos más grandes.
- Buscador de duplicados que solo muestra archivos idénticos y siempre conserva al menos una copia.
- Papelera que guarda lo borrado durante 30 días y lo restaura en su carpeta original.

**Con otras apps**
- Abre y comparte archivos con cualquier app.
- Recibe archivos o texto desde el menú "Compartir" de Android y los guarda en la carpeta que elijas.

**Interfaz**
- 7 idiomas: español, inglés, alemán, francés, italiano, chino y japonés.
- Más de 50 íconos pixel art dibujados en cuadrículas de 16×16 y convertidos a vectores de Compose.
- Paletas propias clara ("papel") y oscura ("noche"), 6 fuentes para la interfaz y una pantalla de inicio animada.

## Por dentro

Algunas de las partes que más disfruté construir:

- **Copias que no pierden archivos.** Cada copia se completa con un nombre temporal y solo entonces ocupa su lugar: un error, un disco lleno o una cancelación no te cuestan el archivo que ibas a reemplazar ni dejan uno a medias.
- **Extracción en dos pasos.** Los comprimidos se extraen primero en una carpeta oculta y se mueven a su lugar al final, así que nunca se sobrescriben tus archivos. Se rechazan las entradas que intentan salirse de la carpeta de destino (zip slip).
- **Duplicados sin leerlo todo.** Los archivos se comparan por tamaño, luego por sus primeros 64 KB, y solo los que siguen siendo candidatos pasan por un SHA-256 completo. Al elegir qué copia conservar, tus carpetas van antes que las de WhatsApp.
- **Papelera instantánea.** Cada almacenamiento tiene la suya, así que borrar es cambiar de nombre sin importar el tamaño. La ruta original se anota antes de mover nada.
- **Operaciones largas que siguen al salir de la app.** Corren fuera de las pantallas, una a la vez y con opción de cancelar, con un servicio en primer plano que muestra el avance en una notificación.
- **Sin confiar en lo que llega de otras apps.** Los nombres recibidos se limpian y solo se aceptan direcciones `content://` que no apunten a la propia app.

## Tecnologías

- Kotlin 2.2, Jetpack Compose (Material 3), Navigation Compose
- Corrutinas y Flow, ViewModels, inyección de dependencias manual
- libarchive-android 1.1.6
- MediaStore, FileProvider, Core SplashScreen
- Android Gradle Plugin 9 con R8, `minSdk` 26, `targetSdk` 36

## Estructura del proyecto

```
app/src/main/java/dev/edgardeleonortega/gestionando/
├── data/
│   ├── files/     # Operaciones, comprimidos, papelera, búsqueda, duplicados y análisis
│   └── settings/  # Preferencias
├── i18n/          # Cambio de idioma dentro de la app
├── work/          # Servicio en primer plano para operaciones largas
└── ui/            # Pantallas en Compose
    ├── main/  files/  lists/  cleanup/  receive/  settings/
    └── common/  theme/  icons/
```

## Compilar

1. Clona el repositorio y ábrelo en una versión reciente de Android Studio (AGP 9 necesita JDK 17 o más nuevo).
2. Deja que Gradle sincronice y ejecuta la configuración `app` en un teléfono o emulador con Android 8.0 o más nuevo.

Las pruebas unitarias cubren las operaciones con archivos, la extracción, la papelera, la búsqueda y los duplicados. No necesitan teléfono: `./gradlew testDebugUnitTest`.

Las versiones release se firman con la clave indicada en un archivo `keystore.properties` en la raíz del proyecto (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), que nunca se sube. Sin él, usan la clave debug.

## Permisos

| Permiso | Para qué |
|---|---|
| Acceso a todos los archivos (permiso de almacenamiento en Android 8 a 10) | Explorar y gestionar tus archivos |
| Instalar apps | Abrir un APK que tocas; Android siempre te pide confirmar |
| Servicio en primer plano y notificaciones | Mostrar el avance de las operaciones largas cuando sales de la app |

Gestionando no pide acceso a internet y no tiene anuncios, analíticas ni cuentas.

## Descarga

Muy pronto en Google Play.

## Créditos

- [libarchive-android](https://github.com/zhanghai/libarchive-android): licencia Apache 2.0
- Fuentes Anta, Pixelify Sans, Silkscreen, VT323 y Jacquard 12: SIL Open Font License (ver `app/src/main/assets/licenses/`)

## Licencia

Copyright 2026 Edgar De León Ortega.
Publicado bajo la [licencia Apache 2.0](LICENSE).

## Autor

**Edgar De León Ortega**: [github.com/degar098](https://github.com/degar098)
