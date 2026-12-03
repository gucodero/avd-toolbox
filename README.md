<p align="center">
  <img src="Resources/AppIcon.png" width="160" alt="Icono de AVD Toolbox">
</p>

<h1 align="center">AVD Toolbox</h1>

<p align="center">
  Gestiona tus emuladores Android desde la barra de menú de macOS, sin abrir Android Studio.
</p>

---

AVD Toolbox es una app de barra de menú (al estilo de JetBrains Toolbox) que lista tus AVDs, muestra su
estado en vivo y te deja iniciarlos, detenerlos, crearlos y editarlos con un clic. El icono de la barra
indica cuántos emuladores están corriendo.

## Funciones

**Estado en vivo**
- Cada AVD aparece como detenido, iniciando, arrancando Android o en ejecución (con su serial de `adb`).
- Muestra versión de Android, nivel de API y perfil del dispositivo; si está detenido, cuánto ocupa en disco.

**Ciclo de vida**
- Iniciar, arranque en frío (sin cargar el snapshot) e iniciar sin ventana (headless).
- Reiniciar Android (`adb reboot`), reinicio en frío, detener y forzar detención.

**Crear y editar dispositivos**
- Perfiles Pixel y genéricos, o una resolución personalizada.
- Elegir entre las imágenes de sistema instaladas, RAM, almacenamiento, núcleos y marco del dispositivo.
- Editar nombre, RAM, almacenamiento, núcleos y marco; borrar datos (estado de fábrica) o eliminar el AVD.

**Ventanas en varios monitores**
- Recuerda en qué pantalla y posición dejaste cada emulador y lo devuelve ahí al abrirlo.

**Utilidades**
- Mostrar el AVD en Finder y ver el registro de cada emulador.
- Abrir al iniciar sesión.

No necesita `avdmanager` ni Java: los AVDs se crean escribiendo su `config.ini` directamente, igual que
Android Studio, así que los dispositivos que crees aquí también aparecen en Android Studio y viceversa.

## Requisitos

- macOS 14 (Sonoma) o posterior.
- Xcode o Command Line Tools con Swift 5.9+ (solo para compilar).
- Android SDK con los paquetes `emulator` y `platform-tools`.
- Al menos una imagen de sistema instalada. AVD Toolbox no descarga imágenes: instálalas desde el
  SDK Manager de Android Studio o con `sdkmanager`, por ejemplo:

  ```bash
  sdkmanager "system-images;android-35;google_apis;arm64-v8a"
  ```

## Instalación

```bash
git clone git@github.com:gucodero/avd-toolbox.git
cd avd-toolbox
./scripts/install.sh
```

`install.sh` compila en modo release, genera `build/AVD Toolbox.app`, la copia a `/Applications`
(cerrando la versión anterior si estaba abierta) y la abre. Si solo quieres el `.app` sin instalarlo:

```bash
./scripts/build-app.sh    # deja el resultado en build/AVD Toolbox.app
```

### Firma

`build-app.sh` firma la app con el primer certificado `Developer ID Application` o `Apple Development`
que encuentre en el llavero; si no hay ninguno, la firma ad-hoc. Con un certificado estable, macOS
conserva el permiso de Accesibilidad entre recompilaciones; con la firma ad-hoc tendrás que volver a
concederlo cada vez que reinstales.

## Configuración

Abre **Ajustes** desde el menú de la app.

### Android SDK

Al arrancar, la app busca el SDK en este orden y usa el primero que tenga `emulator/emulator`:

1. `$ANDROID_HOME`
2. `$ANDROID_SDK_ROOT`
3. `~/Library/Android/sdk` (la ruta de Android Studio)
4. `/opt/homebrew/share/android-commandlinetools`
5. `/usr/local/share/android-sdk`

Puedes cambiar la ruta a mano o pulsar **Detectar automáticamente**. La pantalla de ajustes indica si
encontró `emulator`, `adb` y cuántas imágenes de sistema hay.

Ten en cuenta que las apps abiertas desde el Finder o al iniciar sesión no heredan las variables de tu
shell (`.zshrc`), así que si tu SDK está en una ruta poco habitual lo más simple es fijarla en Ajustes.

La carpeta de AVDs sale de `$ANDROID_AVD_HOME`, luego de `$ANDROID_USER_HOME/avd` y, si no hay ninguna,
de `~/.android/avd`.

### Recordar posición de las ventanas

Activado por defecto. Para mover las ventanas de los emuladores la app necesita permiso de
**Accesibilidad** (Ajustes del Sistema → Privacidad y seguridad → Accesibilidad). En Ajustes de la app
aparece el estado del permiso y un botón **Conceder…** que abre el panel correcto.

## Dónde guarda las cosas

| Qué | Dónde |
| --- | --- |
| Registro de cada emulador | `~/Library/Logs/AVDToolbox/<id>.log` |
| Ruta del SDK, posiciones de ventanas y preferencias | `UserDefaults` de `local.avdtoolbox` |
| AVDs | La carpeta de AVDs del SDK (por defecto `~/.android/avd`) |

Si un emulador termina con error, la app muestra un aviso con la última línea de error del registro; el
registro completo se abre con **Ver registro del emulador** en el menú de ese dispositivo.

## Desarrollo

```bash
swift build               # compilación de depuración
swift run AVDToolbox      # ejecutar sin empaquetar (sin icono ni Info.plist)
swift build -c release    # el check que usa el workspace
```

| Archivo | Qué hace |
| --- | --- |
| `App.swift` | Punto de entrada, `MenuBarExtra` y navegación entre pantallas |
| `AVDStore.swift` | Estado observable y acciones: iniciar, detener, crear, editar, borrar |
| `Scanner.swift` | Lee los AVDs del disco, los emuladores en ejecución y las imágenes de sistema |
| `AVDFiles.swift` | Escribe y edita `config.ini` y los `.ini` de cada AVD |
| `SDK.swift` | Rutas del SDK, detección automática y ejecución de `emulator` / `adb` |
| `WindowPlacement.swift` | Guarda y restaura la pantalla y posición de las ventanas (Accesibilidad) |
| `DeviceListView.swift`, `FormViews.swift`, `Components.swift` | Interfaz en SwiftUI |
| `Models.swift` | Modelos: AVD, imagen de sistema, perfiles de dispositivo |

### Icono

El icono se dibuja por código en `scripts/make-icon.swift` (Core Graphics, sin SF Symbols, cuya
licencia no permite usarlos en iconos de apps). `build-app.sh` lo regenera solo cuando el script es
más nuevo que `Resources/AppIcon.icns`, y de paso actualiza `Resources/AppIcon.png`, la vista previa
de 1024 px que usa este README. Para regenerarlo a mano:

```bash
rm Resources/AppIcon.icns && ./scripts/build-app.sh
```
