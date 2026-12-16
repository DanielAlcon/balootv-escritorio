## BalooTV para Windows 1.0.9

Esta nota documenta el instalador Windows original de la versión 1.0.9. La rama de escritorio actual también incluye
macOS 14 (Sonoma) o posterior, probado en Mac Intel; Apple Silicon aún no está verificado.

BalooTV para Windows: un fork de NuvioTV pensado para ver en castellano. Sencillo, ligero y sin registro.

### Novedades

- «Imagen» en el panel de Audio y subtítulos, que ahora se llama «Audio, subtítulos e imagen». Tiene tres modos, Ajustar, Rellenar y Estirar, y la tecla I pasa de uno a otro sin abrir el panel. Se recuerda para lo siguiente que veas.
- Tus listas propias de Trakt salen en Mi lista, una fila por lista con su nombre, debajo de los carteles. Solo se leen.
- SIMKL, junto a Trakt. Se vincula en Ajustes con un código que escribes en simkl.com/pin (también en el último paso de la bienvenida). Con SIMKL vinculado, lo que ves se apunta en tu cuenta, «Seguir viendo» retoma por donde ibas (también lo empezado en la tele o el móvil), lo que acabas queda como visto y «Mi lista» es tu lista «Plan to watch». Tus listas propias de SIMKL salen como filas, solo para leer, y solo si tu cuenta es PRO o VIP. Una cuenta a la vez: vincular SIMKL desvincula Trakt en ese PC, y al revés, y el programa avisa antes. SIMKL tiene un límite diario de peticiones; si se alcanza, lo que hayas visto queda guardado en el PC y se sube después.
- Ajustes, más ordenados. Ahora tiene una lista a la izquierda con un resumen de lo que tienes puesto y cada sección a la derecha. El interruptor «Modo avanzado» desaparece y sus opciones están siempre en Catálogo.

### Qué fichero bajar

`BalooTV-escritorio.msi`, para Windows 10 u 11 de 64 bits. Se instala solo para tu usuario, sin permisos de administrador. `SHA256SUMS.txt` sirve para comprobar que lo bajado es lo publicado.

### Cómo instalar

Si ya tienes la 1.0.8, el programa avisa al abrirlo y se actualiza solo. Si no, ábrelo con doble clic. El instalador no va firmado, así que Windows avisa («Windows protegió su PC» o «editor desconocido»): pulsa «Más información» y luego «Ejecutar de todas formas». Los pasos, en el [README](https://github.com/balootvapp/balootv-escritorio#instalar).

BalooTV no aloja, guarda ni proporciona contenido.
