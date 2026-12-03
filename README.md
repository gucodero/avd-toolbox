# AVD Toolbox

App de barra de menú para macOS (estilo JetBrains Toolbox) para gestionar los emuladores Android (AVD).

## Funciones
- Lista de AVDs con estado en vivo: detenido / iniciando / arrancando Android / en ejecución (serial adb).
- Iniciar, arranque en frío, iniciar sin ventana, reiniciar Android (`adb reboot`), reinicio en frío, detener, forzar detención.
- Crear dispositivos (perfiles Pixel/genéricos o resolución personalizada, imagen de sistema instalada, RAM, almacenamiento, núcleos, marco).
- Editar (nombre, RAM, almacenamiento, núcleos, marco), borrar datos (estado de fábrica), eliminar.
- Mostrar en Finder, ver el registro del emulador (`~/Library/Logs/AVDToolbox/<id>.log`).
- Recuerda en qué pantalla y posición estaba cada emulador y lo devuelve ahí al abrirlo (útil con varios
  monitores; requiere permiso de Accesibilidad).
- Abrir al iniciar sesión (Ajustes).

No requiere `avdmanager` ni Java: los AVDs se crean escribiendo `config.ini` directamente, como Android Studio.
Las imágenes de sistema se deben instalar aparte (Android Studio o `sdkmanager`).

## Compilar e instalar
```bash
./scripts/install.sh      # compila, copia a /Applications y la abre
./scripts/build-app.sh    # solo genera build/AVD Toolbox.app
```
Requisitos: macOS 14+, Xcode / Swift 5.9+.
