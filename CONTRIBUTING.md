# Cómo colaborar

Gracias por echar una mano. BalooTV de escritorio funciona en Windows y en macOS 14 (Sonoma) o posterior; macOS está
probado en Mac Intel. Apple Silicon aún no está verificado. Se diseña para el ordenador: ratón, teclado y una ventana
que cambia de tamaño.

## Qué se acepta

- Fallos, con pasos para reproducirlos.
- Mejoras pequeñas y acotadas.
- Para cambios grandes o de diseño, abre antes una propuesta y lo hablamos.

No se aceptan enlaces a contenido ni a servicios que lo proporcionen.

## Compilar

Kotlin y Compose Multiplatform para escritorio. Requisitos: Windows o macOS 14+ en Intel, y JDK 21.

1. En la raíz del repo, crea tu archivo privado a partir de la plantilla vacía:

   ```bash
   cp local.example.properties local.properties
   open -e local.properties
   ```

   Edita **`local.properties`**, no la plantilla. Está ignorado por Git: compruébalo con
   `git check-ignore -v local.properties` (debe indicar `.gitignore`). No lo subas, no lo adjuntes a incidencias ni lo
   compartas.

   Rellena tus propios identificadores de aplicación:
   - `TMDB_API_KEY`: API Key v3 de tu app en TMDB. Necesaria para crear un instalador `.msi` o `.dmg`. Se puede compilar,
     probar y ejecutar `:escritorio:run` sin ella, pero los datos del catálogo no cargarán. La tarea de distribución
     falla expresamente si falta.
   - `TRAKT_CLIENT_ID`: Client ID de tu app Trakt. Opcional; sin él, Trakt sale como no disponible. El flujo de
     vinculación usa device code; no hace falta Client Secret.
   - `SIMKL_CLIENT_ID`: Client ID de tu app SIMKL AUTH V2 «TV, devices & command line». Opcional; sin él, SIMKL sale
     como no disponible. No hace falta Client Secret.

   Estos son IDs de aplicación, no las cuentas, claves de fuentes ni credenciales de los usuarios. Cada persona vincula
   su propia cuenta de Trakt/SIMKL dentro de BalooTV. No pongas tokens ni contraseñas en este archivo.
2. Baja el reproductor y compila:

```bash
python -I scripts/mpv.py                 # baja libmpv (el reproductor) y comprueba su suma SHA-256
./gradlew.bat :escritorio:run            # abre el programa; guarda sus datos aparte, en %APPDATA%\BalooTV-dev
./gradlew.bat :escritorio:packageMsi     # deja el instalador en escritorio/build/compose/binaries/main/msi/
```

El módulo `:escritorio` es el programa; `:cerebro` es el motor que comparte con la app del móvil (Kotlin/JVM puro).
Cómo está hecho por dentro, en [`escritorio/ARQUITECTURA.md`](escritorio/ARQUITECTURA.md).

### En el Mac

macOS 14 (Sonoma) o posterior en un Mac Intel (probado); Apple Silicon aún no está verificado. Hace falta tener las
herramientas de Xcode (`xcode-select --install`) y el JDK 21 (Temurin). No hace falta Homebrew ni una cuenta de
Desarrollador de Apple.

```bash
bash scripts/mpv-macos.sh                # baja libmpv (comprobada con SHA-256) y compila el puente del vídeo
./gradlew :escritorio:probarVideoMac     # prueba del vídeo sola: tiene que terminar con «PRUEBA OK»
./gradlew :escritorio:run                # abre el programa; guarda sus datos aparte, en ~/Library/Application Support/BalooTV-dev
bash scripts/empaquetar-macos.sh         # deja build/macos/BalooTV-escritorio-macos-<x64|arm64>.dmg, firmado ad hoc
```

El `.dmg` se genera para la arquitectura del Mac donde se compila. La compilación Intel está probada; la de Apple
Silicon se ofrece como experimental y aún no está verificada.

## Estilo

- Código nuevo, comentarios y textos en castellano de España.
- Commits cortos y en castellano.
- Nada de claves, correos, IPs ni rutas personales en el repositorio.

## Licencia

Al enviar una contribución aceptas que se publique bajo la [GPL-3.0](LICENSE), como el resto del proyecto.
