<p align="center">
  <img src=".github/img/balootv.svg" width="112" alt="Logo de BalooTV">
</p>

<h1 align="center">BalooTV para Windows y macOS</h1>

<p align="center">
  Un reproductor multimedia para Windows y Mac, gratuito y de código abierto.<br>
  Un fork de NuvioTV pensado para ver en castellano: sencillo, ligero y sin registro.
</p>

<p align="center">
  <a href="https://github.com/balootvapp/balootv-escritorio/releases/latest"><img src="https://img.shields.io/github/v/release/balootvapp/balootv-escritorio?label=versi%C3%B3n&color=1D4A45" alt="Última versión"></a>
  <img src="https://img.shields.io/badge/para-Windows%2010%20y%2011%20%C2%B7%20macOS%2014%2B%20Intel-1D4A45" alt="Windows 10 y 11; macOS 14 o posterior en Intel (probado)">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/balootvapp/balootv-escritorio?label=licencia&color=1D4A45" alt="Licencia GPL-3.0"></a>
</p>

<p align="center">
  <a href="https://github.com/balootvapp/balootv-escritorio/releases/latest/download/BalooTV-escritorio.msi"><img src="https://img.shields.io/badge/Descargar-BalooTV--escritorio.msi-C8762E?style=for-the-badge" height="40" alt="Descargar BalooTV-escritorio.msi"></a>
  <a href="https://github.com/balootvapp/balootv-escritorio/releases/latest/download/BalooTV-escritorio-macos-x64.dmg"><img src="https://img.shields.io/badge/Descargar-BalooTV%20para%20Mac%20Intel-C8762E?style=for-the-badge" height="40" alt="Descargar BalooTV para Mac Intel"></a>
</p>

<p align="center">
  Para Windows 10 u 11 de 64 bits. Se instala solo para tu usuario, sin permisos de administrador.<br>
  Para Mac Intel con macOS 14 (Sonoma) o posterior (probado en Intel). Apple Silicon aún no está verificado.<br>
  Gratis y de código abierto (GPL-3.0). BalooTV no aloja, guarda ni proporciona contenido.
</p>

<p align="center">
  También en: <a href="https://github.com/balootvapp/balootv">la tele (Android TV, Google TV y Fire TV)</a> · <a href="https://github.com/balootvapp/balootv-movil">móvil y tablet Android</a>
</p>

- **En castellano.** El programa, las fichas y las sinopsis. Si hay audio en castellano, va primero.
- **Todo ya montado.** Películas, series y anime por separado y un Inicio que ya viene hecho, con tu lista y lo que
  estabas viendo.
- **Hecho para el ordenador.** Con ratón y teclado, en una ventana que se adapta a tu pantalla o a pantalla completa
  (F11; en el Mac, ⌃⌘F).
- **Sin registro.** No creas ningún usuario ni das tu correo. Sin anuncios y sin analítica.

**En esta página:** [Qué necesitas](#qué-necesitas) · [Instalar](#instalar) · [Primer arranque](#primer-arranque) ·
[Actualizar](#actualizar) · [Preguntas frecuentes](#preguntas-frecuentes) · [Avisar de un fallo](#avisar-de-un-fallo) ·
[Lo que BalooTV no es](#lo-que-balootv-no-es) · [Colaborar](#colaborar) · [Créditos y licencia](#créditos-y-licencia)

## Qué necesitas

- Un ordenador con **Windows 10 u 11** de 64 bits, o un **Mac Intel** con **macOS 14 (Sonoma) o posterior**. La
  versión Intel está probada; Apple Silicon aún no está verificado.
- Opcional: una cuenta de **Trakt** o de **SIMKL** (una a la vez), para guardar tu lista y seguir donde lo dejaste, también en la tele y en el móvil.

## Instalar

### Windows

1. Baja
   [`BalooTV-escritorio.msi`](https://github.com/balootvapp/balootv-escritorio/releases/latest/download/BalooTV-escritorio.msi)
   de la [página de versiones](https://github.com/balootvapp/balootv-escritorio/releases/latest).
2. Ábrelo con doble clic. **El instalador no va firmado**, así que Windows te avisará antes de abrirlo («Windows
   protegió su PC» o «editor desconocido»): pulsa «Más información» y luego «Ejecutar de todas formas».
3. Se instala solo para tu usuario, sin pedir permisos de administrador, y deja «BalooTV» en el menú Inicio y en el
   escritorio.

### Mac

1. En un Mac **Intel** (compatibilidad probada), baja `BalooTV-escritorio-macos-x64.dmg` de la
   [página de versiones](https://github.com/balootvapp/balootv-escritorio/releases/latest). Hay también un instalador
   `-arm64.dmg` para Apple Silicon, pero todavía no está verificado; no lo presentamos como compatible.
2. Ábrelo y arrastra **BalooTV** a **Aplicaciones**.
3. La primera vez, macOS no lo abre con doble clic, porque **no va firmado con un certificado de Apple**:
   - En macOS 14: en Aplicaciones, haz clic derecho sobre BalooTV › «Abrir» y, en el aviso, «Abrir».
   - En macOS 15 o posterior: ábrelo una vez (saldrá el aviso), ve a Ajustes del Sistema › Privacidad y seguridad y
     pulsa «Abrir igualmente» junto a BalooTV.

   Después se abre como cualquier otra app.

## Primer arranque

La primera vez, el programa te guía paso a paso. Conectar Trakt o SIMKL es opcional y se puede hacer después desde Ajustes.

## Actualizar

BalooTV se actualiza solo. Cuando sale una versión nueva, avisa al abrirlo: con «Actualizar» baja el instalador nuevo y
lo abre. Windows volverá a mostrar el mismo aviso, porque tampoco va firmado. En el Mac se abre el `.dmg` nuevo:
arrastra BalooTV a Aplicaciones y elige «Reemplazar».

## Preguntas frecuentes

**¿Es gratis?**
Sí. El programa es gratuito y de código abierto, sin anuncios.

**Windows dice que «protegió su PC». ¿Es seguro?**
Es el aviso que da Windows con cualquier programa que no va firmado con un certificado de pago. Pulsa «Más
información» y luego «Ejecutar de todas formas». Si prefieres no fiarte, el código está aquí y puedes compilarlo tú
(mira [`CONTRIBUTING.md`](CONTRIBUTING.md)). Cada versión trae su `SHA256SUMS.txt` para comprobar que el fichero
bajado es el publicado.

**¿Cómo lo desinstalo?**
Configuración de Windows › Aplicaciones › BalooTV › Desinstalar. Lo que el programa guarda está en la carpeta
`%APPDATA%\BalooTV`; bórrala si no quieres dejar nada.

**El Mac dice que no puede abrir BalooTV. ¿Es seguro?**
Es el aviso de macOS con cualquier app que no va firmada con un certificado de pago de Apple. Ábrelo como se cuenta en
[Instalar › Mac](#mac). Si prefieres no fiarte, el código está aquí y puedes compilarlo tú (mira
[`CONTRIBUTING.md`](CONTRIBUTING.md)); cada `.dmg` trae su `.sha256` para comprobar que es el publicado.

**¿Cómo lo desinstalo en el Mac?**
Arrastra BalooTV de Aplicaciones a la Papelera. Lo que guarda está en `~/Library/Application Support/BalooTV` (bórrala
si no quieres dejar nada) y su llave, en el llavero: abre Acceso a Llaveros, busca «BalooTV» y bórrala.

**¿Hay versión para la tele o el móvil?**
Sí: [BalooTV para la tele](https://github.com/balootvapp/balootv) (Android TV, Google TV y Fire TV) y
[BalooTV para móvil y tablet](https://github.com/balootvapp/balootv-movil), para Android. Con Trakt o SIMKL (una a la
vez), sigues donde lo dejaste en cualquiera de ellas.

## Avisar de un fallo

Abre una [incidencia](https://github.com/balootvapp/balootv-escritorio/issues/new/choose) con la versión de Windows o de
macOS, la versión de BalooTV (Ajustes → Acerca de) y los pasos para que se repita. No pegues claves ni contraseñas de ningún
servicio: si salen en una captura, tápalas antes de enviarla.

## Lo que BalooTV no es

- **No es un servicio de vídeo ni un catálogo.** Es un reproductor que funciona en tu ordenador. Reproduce medios de
  lo que tú conectas y está pensado para contenido que es tuyo o que tienes derecho a ver. **No aloja, no guarda y no
  distribuye contenido.**
- **No tiene relación con nadie más.** Es un proyecto independiente: no está afiliado a Nuvio, Trakt, SIMKL ni TMDB, ni a
  ningún servidor, addon, catálogo, fuente o proveedor de contenido.
- **No recoge nada tuyo.** Sin anuncios, sin analítica y sin cuenta de BalooTV.

Este producto usa la API de TMDB, pero no está respaldado ni certificado por TMDB.

BalooTV usa Trakt para el historial y las listas, pero no está avalada ni certificada por Trakt.

*BalooTV uses Trakt but is not endorsed or certified by Trakt.*

BalooTV usa SIMKL para el historial y las listas, pero no está avalada ni certificada por SIMKL.

*BalooTV uses SIMKL but is not endorsed or certified by SIMKL.*

Aviso legal completo, privacidad, contacto y cómo pedir una retirada: [LEGAL.md](LEGAL.md).

## Colaborar

Qué se acepta y cómo compilar el programa: [`CONTRIBUTING.md`](CONTRIBUTING.md). Cómo está hecho por dentro, en
[`escritorio/ARQUITECTURA.md`](escritorio/ARQUITECTURA.md).

## Créditos y licencia

BalooTV para Windows y macOS es la versión de ordenador de [BalooTV](https://github.com/balootvapp/balootv), un fork de
[NuvioTV](https://github.com/NuvioMedia/NuvioTV), y se reparte con la misma licencia,
[GNU General Public License v3.0](LICENSE). El reproductor de macOS usa la libmpv y una adaptación del puente de vídeo
de [NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (GPL-3.0). Créditos y licencias de lo que lleva dentro,
en [`NOTICE.md`](NOTICE.md).
