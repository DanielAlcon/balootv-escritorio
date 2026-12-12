## BalooTV para Windows 1.0.8

BalooTV para Windows: un fork de NuvioTV pensado para ver en castellano. Sencillo, ligero y sin registro.

### Novedades

- Si el programa no puede arrancar, ahora lo dice con un aviso en vez de cerrarse en silencio, y guarda la causa en un fichero (`arranque.log`, en la carpeta de datos del programa). Si te pasa, ese fichero dice qué ha fallado.
- El programa usa sus propias piezas desde la carpeta donde está instalado, sin depender de la carpeta temporal de Windows.
- Películas y Series tienen ahora las mismas filas y en el mismo orden: Estrenos, Lo más visto del mes, Cine español o Series españolas, Imprescindibles y los géneros al final.
- Estrenos de Series deja fuera el relleno: sin telenovelas y solo con series que ya ha visto bastante gente.
- Anime, rehecho en la misma línea y con las listas de AniList: De esta temporada (lo que se está emitiendo ahora), Lo más visto ahora, Imprescindibles y Películas de anime. Solo anime japonés, sin lo infantil en las series y sin cortos ni especiales. Los carteles salen en castellano y, si no lo hay, en inglés.
- Las filas ya no se limitan a lo que está en las plataformas: salen también las películas que solo están en cines. Si no las quieres, el modo avanzado de Ajustes las oculta, también en Estrenos y en Lo más visto.
- Un título que sale en una fila de arriba ya no se repite en las de debajo.
- Cada cartel lleva el logo de la plataforma donde está incluido, si está en alguna: en el Inicio, en Películas, Series y Anime, en Buscar y en Mi lista.
- Al elegir una plataforma, las filas enseñan solo lo que hay en ella. «Lo más visto del mes» no sale entonces, porque no se puede filtrar por plataforma.
- Sin cuenta de Trakt, «Lo que se está viendo esta semana» y «Lo más visto del mes» del Inicio salen ya de Trakt, como con cuenta.
- Las filas de carteles se pueden arrastrar con el ratón.
- Subtítulos a mano: si salen tarde o antes de tiempo, en Subtítulos puedes adelantarlos o retrasarlos de 0,25 en 0,25 segundos.
- Si una película o una serie antigua solo está por debajo de 1080p en castellano, ahora se elige la mejor que haya en vez de quedarse sin nada.
- Las temporadas de una serie con muchas se recorren enteras, con las flechas que salen al pasar el ratón.

### Qué fichero bajar

`BalooTV-escritorio.msi`, para Windows 10 u 11 de 64 bits. Se instala solo para tu usuario, sin permisos de administrador. `SHA256SUMS.txt` sirve para comprobar que lo bajado es lo publicado.

### Cómo instalar

Si ya tienes la 1.0.7, el programa avisa al abrirlo y se actualiza solo. Si no, ábrelo con doble clic. El instalador no va firmado, así que Windows avisa («Windows protegió su PC» o «editor desconocido»): pulsa «Más información» y luego «Ejecutar de todas formas». Los pasos, en el [README](https://github.com/balootvapp/balootv-escritorio#instalar).

BalooTV no aloja, guarda ni proporciona contenido.
