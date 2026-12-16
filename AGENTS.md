# Guía para agentes

BalooTV de escritorio: Kotlin y Compose Multiplatform sobre JDK 21. `:escritorio` es el programa; `:cerebro`, el motor
que comparte con la app del móvil (Kotlin/JVM puro, no depende del sistema). Cómo está hecho:
[`escritorio/ARQUITECTURA.md`](escritorio/ARQUITECTURA.md). Cómo se compila: [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Trabajo en curso: Linux

En la rama `linux` se añade el soporte de Linux (CachyOS con KDE Plasma en Wayland y GPU AMD). Antes de tocar nada, lee
[`docs/plan-linux.md`](docs/plan-linux.md): las decisiones, lo que falla hoy, las trampas de Linux y las fases. Al
cerrar un paso, marca su casilla y apunta en su bitácora qué se probó y qué salió.

## Normas

- Código nuevo, comentarios y textos en castellano de España. Commits cortos en castellano, con el sistema delante
  cuando toca (`Linux: …`, como la serie `macOS: …`).
- Lo que cambia de un sistema a otro se pregunta a `Plataforma`. No rompas Windows ni macOS: las pruebas pasan el
  sistema como parámetro o se saltan con `assumeTrue`.
- Antes de cada commit con código: `bash scripts/comprobar.sh` (tiene que acabar en `VERDE`).
- Gradle 8.13 necesita Java 21: no arranca con Java 25.
- `local.properties` lleva las claves de la app: no lo leas, no lo enseñes y no lo subas (para saber si existe, basta
  `test -f local.properties`). Nada de claves, tokens, correos, IPs ni rutas personales en el repositorio ni en los
  commits.
- Trabaja en la rama `linux`. No hagas push ni lo fusiones con `main` sin que te lo pidan.
