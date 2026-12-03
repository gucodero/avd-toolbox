<p align="center">
  <img src="Resources/AppIcon.png" width="160" alt="Icono de AVD Toolbox">
</p>

<h1 align="center">AVD Toolbox</h1>

<p align="center">
  Gestiona tus emuladores Android desde la barra de menú o la bandeja del sistema, sin abrir Android Studio.
  <br>macOS · Windows · Linux
</p>

---

AVD Toolbox es una app de bandeja (al estilo de JetBrains Toolbox) que lista tus AVDs, muestra su estado
en vivo y te deja iniciarlos, detenerlos, crearlos y editarlos con un clic. El ícono de la bandeja indica
cuántos emuladores están corriendo. Está hecha con Kotlin y Compose Multiplatform (escritorio).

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
- Mostrar el AVD en el gestor de archivos y ver el registro de cada emulador.
- Abrir al iniciar sesión.

No necesita `avdmanager`: los AVDs se crean escribiendo su `config.ini` directamente, igual que Android
Studio, así que los dispositivos que crees aquí también aparecen en Android Studio y viceversa.

### Diferencias entre sistemas

| | macOS | Windows | Linux |
| --- | --- | --- | --- |
| Bandeja | Barra de menú | Área de notificación | StatusNotifierItem (en GNOME hace falta la extensión AppIndicator) |
| Recordar posición de ventanas | Sí (permiso de Accesibilidad) | Sí | Solo X11 con `xdotool`; Wayland no lo permite |
| Abrir al iniciar sesión | LaunchAgent en `~/Library/LaunchAgents` | Clave `Run` de `HKCU` | `~/.config/autostart` |
| Mostrar en el gestor de archivos | Finder | Explorador | Gestor de archivos (`FileManager1` o `xdg-open`) |

## Requisitos

- Android SDK con los paquetes `emulator` y `platform-tools`.
- Al menos una imagen de sistema instalada. AVD Toolbox no descarga imágenes: instálalas desde el
  SDK Manager de Android Studio o con `sdkmanager`, por ejemplo:

  ```bash
  sdkmanager "system-images;android-35;google_apis;arm64-v8a"
  ```

- Para compilar: un JDK 17 o posterior. Sirve el JBR de Android Studio; `build-app.sh` lo busca solo si
  no hay `JAVA_HOME` ni `java` en el `PATH`. La app instalada lleva su propio runtime.

## Instalación

### macOS

```bash
git clone git@github.com:gucodero/avd-toolbox.git
cd avd-toolbox
./scripts/install.sh
```

`install.sh` genera `build/AVD Toolbox.app` (release, con ProGuard), la copia a `/Applications`
(cerrando la versión anterior si estaba abierta) y la abre. Si solo quieres el `.app` o el `.dmg`:

```bash
./scripts/build-app.sh          # build/AVD Toolbox.app
./scripts/build-app.sh --dmg    # además, el .dmg en app/build/compose/binaries/main-release/dmg/
```

`build-app.sh` firma la app con el primer certificado `Developer ID Application` o `Apple Development`
que encuentre en el llavero; si no hay ninguno, la firma ad-hoc. Con un certificado estable, macOS
conserva el permiso de Accesibilidad entre recompilaciones; con la firma ad-hoc tendrás que volver a
concederlo cada vez que reinstales.

### Windows

```bat
gradlew.bat :app:packageReleaseMsi
```

Deja el instalador en `app\build\compose\binaries\main-release\msi\`. Se instala para el usuario actual
(sin permisos de administrador). El plugin de Compose descarga solo el WiX Toolset que necesita.

### Linux

```bash
./scripts/build-app.sh          # .deb (Debian, Ubuntu…)
./scripts/build-app.sh --rpm    # .rpm (Fedora…)
```

Para generar el `.deb` hace falta `dpkg-deb` y `fakeroot`; para el `.rpm`, `rpmbuild`.

jpackage solo genera paquetes para el sistema en el que corre: cada instalador se compila en su sistema
(las releases los generan todos en GitHub Actions, ver [Releases](#releases)). La versión de los builds
locales es `appVersion` de `gradle.properties`.

## Configuración

Abre **Ajustes** desde el engranaje del panel.

### Android SDK

Al arrancar, la app busca el SDK en este orden y usa el primero que tenga `emulator`:

1. `$ANDROID_HOME`
2. `$ANDROID_SDK_ROOT`
3. La ruta de Android Studio en cada sistema:
   - macOS: `~/Library/Android/sdk`, luego `/opt/homebrew/share/android-commandlinetools` y `/usr/local/share/android-sdk`
   - Windows: `%LOCALAPPDATA%\Android\Sdk`, luego `C:\Android\Sdk`
   - Linux: `~/Android/Sdk`, luego `/opt/android-sdk` y `/usr/lib/android-sdk`

Puedes cambiar la ruta a mano o pulsar **Detectar automáticamente**. La pantalla de ajustes indica si
encontró `emulator`, `adb` y cuántas imágenes de sistema hay.

Las apps que se abren desde el escritorio o al iniciar sesión no heredan las variables de tu shell
(`.zshrc`, `.bashrc`), así que si tu SDK está en una ruta poco habitual lo más simple es fijarla en Ajustes.

La carpeta de AVDs sale de `$ANDROID_AVD_HOME`, luego de `$ANDROID_USER_HOME/avd` y, si no hay ninguna,
de `~/.android/avd`.

### Recordar posición de las ventanas

Activado por defecto. En macOS la app necesita permiso de **Accesibilidad** (Ajustes del Sistema →
Privacidad y seguridad → Accesibilidad); en Ajustes de la app aparece el estado del permiso y un botón
**Conceder…** que abre el panel correcto. En Linux funciona en sesiones X11 con `xdotool` instalado.

## Cómo detecta los emuladores

1. Los archivos `pid_<PID>.ini` que el emulador publica por cada instancia (los mismos que lee Android
   Studio): dan el AVD y el puerto. Están en `~/Library/Caches/TemporaryItems/avd/running` (macOS),
   `%LOCALAPPDATA%\Temp\avd\running` (Windows) o `$XDG_RUNTIME_DIR/avd/running` (Linux).
2. Los procesos `qemu-system-*` con `-avd <id>` (en macOS y Linux; en Windows Java no ve sus argumentos).
3. Los emuladores iniciados desde la app, mientras todavía no publican su archivo.
4. Si falta el serial, `adb devices` + `adb emu avd name`; y `getprop sys.boot_completed` para saber si
   Android terminó de arrancar.

## Dónde guarda las cosas

| Qué | macOS | Windows | Linux |
| --- | --- | --- | --- |
| Registro de cada emulador | `~/Library/Logs/AVDToolbox/<id>.log` | `%LOCALAPPDATA%\AVDToolbox\Logs\<id>.log` | `~/.local/state/avd-toolbox/logs/<id>.log` |
| Ruta del SDK, posiciones y preferencias | `java.util.prefs` (`~/Library/Preferences/com.apple.java.util.prefs.plist`) | `java.util.prefs` (registro, `HKCU\Software\JavaSoft\Prefs`) | `java.util.prefs` (`~/.java/.userPrefs`) |
| AVDs | La carpeta de AVDs del SDK (por defecto `~/.android/avd`) | | |

Si un emulador termina con error, la app muestra un aviso con la última línea de error del registro; el
registro completo se abre con **Ver registro del emulador** en el menú de ese dispositivo.

## Desarrollo

```bash
./gradlew :app:run                    # ejecutar sin empaquetar
AVDTOOLBOX_OPEN=1 ./gradlew :app:run  # …con el panel abierto al iniciar
./gradlew :core:test                  # pruebas de la lógica (el check del workspace)
./gradlew :app:test -Prender          # dibuja cada pantalla con tus datos en app/build/render/*.png
./gradlew :app:test -Pemulator=<id>   # inicia ese AVD sin ventana, espera a que arranque y lo detiene
```

| Módulo | Qué hay |
| --- | --- |
| `core` | Kotlin puro, sin interfaz: `SdkPaths` (rutas por sistema), `Scanner` (AVDs, imágenes y emuladores en ejecución), `AvdFiles` (crear, editar, borrar `config.ini`), `IniFile`, `Shell`, `Models` |
| `platform` | Lo que cambia según el sistema, detrás de `DesktopPlatform`: abrir al iniciar sesión, gestor de archivos y control de ventanas (`MacPlatform` con CoreGraphics + Accesibilidad vía JNA, `WindowsPlatform` con Win32, `LinuxPlatform` con `xdotool`) |
| `app` | Compose Desktop: `Main.kt` (bandeja con ComposeNativeTray, panel, una sola instancia), `AvdStore` (estado y acciones), `WindowPlacement`, `AppPrefs` y las pantallas en `ui/` |

Las versiones están en `gradle/libs.versions.toml`. Compose Multiplatform está en 1.10.3 porque es la
versión con la que se publicó ComposeNativeTray 1.3.3: con 1.12 el ícono de la bandeja falla al
renderizarse (cambió la API binaria de Skia).

### Ramas

- `develop`: integración. Los cambios llegan por pull request desde ramas de trabajo.
- `main`: lo publicado. Se actualiza con un pull request desde `develop` cuando toca sacar versión.

CI (`.github/workflows/ci.yml`) compila y ejecuta las pruebas en macOS, Windows y Linux en cada push a
`develop` o `main` y en cada pull request.

### Releases

```bash
git checkout main && git pull
./scripts/release.sh 1.2.0          # o 1.3.0-beta.1 para una pre-release
```

`release.sh` comprueba que estás en `main` sin cambios y al día con el remoto, crea el tag `v1.2.0` y lo
sube. El tag dispara `.github/workflows/release.yml`, que genera los instaladores y los publica en la
release de GitHub, con notas generadas a partir de los pull requests y un `SHA256SUMS.txt`:

| Archivo | Sistema |
| --- | --- |
| `AVD-Toolbox-<versión>-macos-arm64.dmg` | macOS con Apple Silicon |
| `AVD-Toolbox-<versión>-macos-x64.dmg` | macOS con Intel |
| `AVD-Toolbox-<versión>-windows-x64.msi` | Windows |
| `AVD-Toolbox-<versión>-linux-x64.deb` / `.rpm` | Linux x86_64 |
| `AVD-Toolbox-<versión>-linux-arm64.deb` / `.rpm` | Linux ARM64 |

Desde la pestaña Actions, **Run workflow** en "Release" genera los instaladores como artefactos sin
publicar nada (útil para probar el empaquetado).

#### Firma y notarización de macOS

Sin configuración, los `.dmg` salen con firma ad-hoc: al abrirlos por primera vez macOS los bloquea y hay
que permitirlos en Ajustes del Sistema → Privacidad y seguridad. Para firmarlos y notarizarlos, agrega
estos secretos al repositorio (Settings → Secrets and variables → Actions):

| Secreto | Qué es |
| --- | --- |
| `MACOS_CERTIFICATE` | El certificado *Developer ID Application* exportado como `.p12`, en base64 (`base64 -i cert.p12 \| pbcopy`) |
| `MACOS_CERTIFICATE_PASSWORD` | La contraseña con la que exportaste el `.p12` |
| `MACOS_SIGNING_IDENTITY` | El nombre del certificado sin el prefijo: `Nombre Apellido (TEAMID)` |
| `APPLE_ID` | El Apple ID de la cuenta de desarrollador |
| `APPLE_TEAM_ID` | El Team ID |
| `APPLE_APP_PASSWORD` | Una contraseña de app de [appleid.apple.com](https://appleid.apple.com) |

Con los tres primeros se firma; con los seis, además se notariza.

### Icono

El ícono se dibuja por código en `scripts/make-icon.swift` (Core Graphics, sin SF Symbols, cuya
licencia no permite usarlos en íconos de apps). En macOS, `build-app.sh` lo regenera solo cuando el
script es más nuevo que `Resources/AppIcon.icns`, y de paso actualiza `Resources/AppIcon.png` (la vista
previa de 1024 px que usa este README y el ícono de Linux) y `Resources/AppIcon.ico` (Windows, con
ImageMagick). Para regenerarlo a mano:

```bash
rm Resources/AppIcon.icns && ./scripts/build-app.sh
```
