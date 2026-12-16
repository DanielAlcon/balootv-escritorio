# Aviso legal y privacidad

Última actualización: 16 de diciembre de 2026.

## Qué es BalooTV

BalooTV es un proyecto gratuito y de código abierto. Este repositorio contiene el programa de escritorio para Windows
y macOS 14 (Sonoma) o posterior, probado en Mac Intel. Apple Silicon aún no está verificado. Hay también una app para
Android TV, Google TV y Fire TV ([BalooTV para la tele](https://github.com/balootvapp/balootv)) y otra para móviles y
tablets Android ([BalooTV para móvil](https://github.com/balootvapp/balootv-movil)). Es un reproductor y un organizador:
enseña fichas de películas y series, recuerda por dónde ibas y reproduce lo que conecta cada usuario.

## Qué no es

- No aloja, no guarda y no distribuye películas, series ni ningún otro contenido.
- No trae contenido ni enlaces, y ni el programa ni el repositorio recomiendan de dónde sacarlo. Recién instalado, el
  programa está vacío.
- No tiene servidores propios. Todo ocurre en el ordenador del usuario.

## Responsabilidad del usuario

El programa está pensado para contenido que es tuyo o que tienes derecho a ver. Lo que conectes es de terceros;
tú decides qué conectas y respondes del uso que hagas de ello, según la ley de tu país.

## Sin relación con terceros

BalooTV es un proyecto independiente y sin ánimo de lucro. No está afiliada a Nuvio, Trakt, SIMKL ni TMDB, ni tiene relación
con ningún servidor, addon, catálogo, fuente o proveedor de contenido, y ninguno de ellos la avala.

- Este producto usa la API de TMDB, pero no está respaldado ni certificado por TMDB.
- BalooTV usa Trakt para el historial y las listas, pero no está avalada ni certificada por Trakt. *BalooTV uses Trakt
  but is not endorsed or certified by Trakt.*
- BalooTV usa SIMKL para el historial y las listas, pero no está avalada ni certificada por SIMKL. *BalooTV uses SIMKL
  but is not endorsed or certified by SIMKL.*
- Las filas de Anime salen de AniList (anilist.co), que no respalda ni certifica BalooTV.

Los títulos, las carátulas y las marcas que aparecen en el programa pertenecen a sus dueños.

## Licencia

BalooTV está basada en [NuvioTV](https://github.com/NuvioMedia/NuvioTV) y se publica, como ella, con licencia
[GPL-3.0](LICENSE). Se ofrece tal cual, sin garantía de ningún tipo.

## Privacidad

En corto: BalooTV no recoge datos tuyos. No hay cuenta de BalooTV, ni anuncios, ni analítica, ni servidores del
proyecto a los que llegue nada.

**Qué se queda en tu ordenador.** Tus ajustes, por dónde ibas, tu lista y los datos de acceso de lo que conectes y la
sesión de Trakt o de SIMKL si la usas. En Windows se cifran para tu usuario y se guardan en `%APPDATA%\BalooTV`; en
macOS se cifran con una llave del Llavero y se guardan en `~/Library/Application Support/BalooTV`. Todo se queda en tu
ordenador y se borra al borrar esa carpeta (y, en macOS, la entrada «BalooTV» del Llavero).

**Con quién habla el programa.** Se conecta directamente, desde tu ordenador, con estos servicios. Como en cualquier conexión,
cada uno ve tu dirección IP y lo que le pides, y lo trata según su propia política:

- TMDB: carátulas y datos de las fichas.
- Cinemeta: la lista de episodios de las series.
- Trakt (opcional): solo si entras con tu cuenta. El programa lee y actualiza tu historial, tu progreso («Seguir viendo»)
  y tus listas. Puedes salir cuando quieras desde los ajustes del programa y retirar el permiso desde tu cuenta de Trakt.
- SIMKL (opcional): solo si entras con tu cuenta, en lugar de Trakt. El programa lee y actualiza tu historial, tu progreso
  («Seguir viendo») y tus listas. Puedes salir cuando quieras desde los ajustes del programa y retirar el permiso desde
  tu cuenta de SIMKL.
- AniList: las listas de la pestaña Anime.
- Lo que tú conectes: con tus propios datos de acceso; recibe la consulta de lo que quieres reproducir.
- GitHub: para comprobar si hay una versión nueva y descargarla.

Ninguno de esos datos pasa por el proyecto. Si esta política cambia, se actualiza este fichero y su fecha.

## Cómo pedir una retirada

BalooTV no aloja contenido, así que no puede retirar películas ni series: no las tiene. Lo que sí está en nuestra mano
es lo que publicamos: este repositorio y el propio programa (textos, imágenes, marcas).

Si crees que algo de eso vulnera tus derechos, abre una
[incidencia](https://github.com/balootvapp/balootv-escritorio/issues) con quién eres (y en nombre de quién actúas, si es el
caso), qué quieres que se retire y dónde está, y qué derecho tienes sobre ello. Lo revisamos y respondemos lo antes
posible. También puedes usar el [procedimiento de GitHub](https://docs.github.com/es/site-policy/content-removal-policies).

Si lo que quieres retirar lo ofrece un servicio de terceros, hay que pedírselo a quien lo aloja: BalooTV no tiene
control sobre ellos.

## Contacto

Fallos, propuestas y avisos: las [incidencias del repositorio](https://github.com/balootvapp/balootv-escritorio/issues).
