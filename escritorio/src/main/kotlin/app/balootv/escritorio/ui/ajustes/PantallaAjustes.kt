package app.balootv.escritorio.ui.ajustes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.balootv.cerebro.ajustes.CreditosBalooTV
import app.balootv.cerebro.ajustes.CuentaVinculada
import app.balootv.cerebro.ajustes.ResumenAjustes
import app.balootv.cerebro.ajustes.SeccionAjustes
import app.balootv.cerebro.catalogo.ConfigCatalogo
import app.balootv.cerebro.catalogo.OpcionesAvanzadas
import app.balootv.cerebro.catalogo.TipoFila
import app.balootv.cerebro.servicio.EstadoServicio
import app.balootv.cerebro.servicio.Servicio
import app.balootv.escritorio.Construccion
import app.balootv.escritorio.Plataforma
import app.balootv.escritorio.datos.Carpetas
import app.balootv.escritorio.trakt.EstadoVinculacion
import app.balootv.escritorio.ui.componentes.BotonCristal
import app.balootv.escritorio.ui.componentes.BotonIcono
import app.balootv.escritorio.ui.componentes.Icono
import app.balootv.escritorio.ui.componentes.Pildora
import app.balootv.escritorio.ui.componentes.Progreso
import app.balootv.escritorio.ui.componentes.pulsable
import app.balootv.escritorio.ui.componentes.resaltado
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.Medidas
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo
import kotlinx.coroutines.delay

private val TARJETA = RoundedCornerShape(20.dp)
private val FILA = RoundedCornerShape(12.dp)

/** El repositorio público del programa de Windows. */
private const val CODIGO = "https://github.com/balootvapp/balootv-escritorio"

/**
 * Ajustes en dos paneles: a la izquierda la lista, con lo que hay puesto en cada sección; a la derecha
 * la sección elegida, como mucho de 760 de ancho. Al abrir el programa, la primera (Cuenta).
 */
@Composable
fun PantallaAjustes(e: EstadoAjustes, barra: @Composable () -> Unit) {
    LaunchedEffect(Unit) { e.comprobarClave() }
    Column(Modifier.fillMaxSize()) {
        barra()
        Row(
            Modifier.fillMaxSize().padding(start = Medidas.MARGEN, end = Medidas.MARGEN, top = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 56.dp)) {
                Text("Ajustes", Modifier.padding(bottom = 18.dp), style = estilo(Escala.TITULO_2, FontWeight.Bold))
                ListaAjustes(e)
            }
            // Cada sección con su propio desplazamiento: al cambiar de sección se empieza arriba.
            key(e.seccion, e.creditos) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 58.dp, bottom = 56.dp)) {
                    Column(
                        Modifier.widthIn(max = 760.dp).fillMaxWidth().cristal(TARJETA).padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { Detalle(e) }
                }
            }
        }
    }
}

/** La lista de la izquierda: icono, nombre y lo que hay puesto; la elegida, marcada. */
@Composable
private fun ListaAjustes(e: EstadoAjustes) {
    val servicios by e.cuenta.servicios.collectAsState()
    val fuentes by e.cuenta.fuentes.collectAsState()
    val trakt by e.vinculacion.estado.collectAsState()
    val simkl by e.vinculacionSimkl.estado.collectAsState()
    val guardados by e.guardados.collectAsState()
    val cuenta = (trakt as? EstadoVinculacion.Vinculada)?.let { CuentaVinculada("Trakt", it.usuario) }
        ?: (simkl as? EstadoVinculacion.Vinculada)?.let { CuentaVinculada("SIMKL", it.usuario) }
        // Trakt caducado vuelve a Inactiva y no se distingue; SIMKL caducado llega como este error.
        ?: CuentaVinculada("SIMKL", "", caducada = true).takeIf {
            (simkl as? EstadoVinculacion.Error)?.mensaje == app.balootv.escritorio.simkl.VinculacionSimkl.CADUCADA
        }
    Column(Modifier.fillMaxWidth().cristal(TARJETA).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SeccionAjustes.DE_SOBREMESA.forEach { s ->
            val resumen = when (s) {
                SeccionAjustes.CUENTA -> ResumenAjustes.cuenta(cuenta)
                SeccionAjustes.SERVICIOS -> ResumenAjustes.servicios(servicios, e.estados)
                SeccionAjustes.FUENTES -> ResumenAjustes.fuentes(fuentes, servicios)
                SeccionAjustes.CATALOGO -> ResumenAjustes.catalogo(guardados.generosPeliculas, guardados.generosSeries)
                SeccionAjustes.ACERCA_DE -> ResumenAjustes.acercaDe(Construccion.VERSION)
                SeccionAjustes.DESCARGAS, SeccionAjustes.APARIENCIA -> ""
            }
            FilaSeccion(s.titulo, resumen, icono(s), elegida = e.seccion == s) { e.elegirSeccion(s) }
        }
    }
}

private fun icono(s: SeccionAjustes): String = when (s) {
    SeccionAjustes.CUENTA -> "account_circle"
    SeccionAjustes.SERVICIOS -> "cloud"
    SeccionAjustes.FUENTES -> "extension"
    SeccionAjustes.DESCARGAS -> "download"
    SeccionAjustes.CATALOGO -> "tune"
    SeccionAjustes.APARIENCIA -> "palette"
    SeccionAjustes.ACERCA_DE -> "info"
}

/** Una fila de la lista: blanca al pasar el ratón o con el foco, en cristal claro si es la elegida. */
@Composable
private fun FilaSeccion(titulo: String, resumen: String, icono: String, elegida: Boolean, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val fondo by animateColorAsState(
        when {
            luz -> Color.White
            elegida -> Colores.ELEGIDO
            else -> Color.Transparent
        },
        tween(120),
    )
    val tinta = if (luz) Color.Black else Color.White
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(fondo, FILA).pulsable(i, onClick)
            .semantics { role = Role.Tab; selected = elegida }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icono(icono, 22.dp, tinta)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = estilo(Escala.CUERPO, FontWeight.Bold), color = tinta, maxLines = 1)
            if (resumen.isNotEmpty()) {
                Text(resumen, style = estilo(Escala.PIE_1), color = tinta.copy(alpha = 0.65f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** La sección elegida, con su título y, en «Créditos y licencias», la flecha para volver a Acerca de. */
@Composable
private fun ColumnScope.Detalle(e: EstadoAjustes) {
    if (e.seccion == SeccionAjustes.ACERCA_DE && e.creditos) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BotonIcono("arrow_back", { e.creditos = false }, tamano = 36.dp, descripcion = "Volver a Acerca de")
            Text("Créditos y licencias", style = estilo(Escala.TITULAR, FontWeight.Bold))
        }
        Creditos()
        return
    }
    Text(e.seccion.titulo, style = estilo(Escala.TITULAR, FontWeight.Bold))
    when (e.seccion) {
        SeccionAjustes.CUENTA -> SeccionCuentas(e)
        SeccionAjustes.SERVICIOS -> SeccionServicios(e)
        SeccionAjustes.FUENTES -> {
            Ayuda("Las direcciones de tus addons: de ahí salen las opciones para ver cada título.")
            SeccionFuentes(e)
        }
        SeccionAjustes.CATALOGO -> SeccionCatalogo(e)
        SeccionAjustes.ACERCA_DE -> AcercaDe(e)
        SeccionAjustes.DESCARGAS, SeccionAjustes.APARIENCIA -> Unit
    }
}

@Composable
private fun Ayuda(texto: String) = Text(texto, style = estilo(Escala.PIE_1), color = Colores.TEXTO_3)

@Composable
private fun Subtitulo(texto: String, modifier: Modifier = Modifier) =
    Text(texto, modifier, style = estilo(Escala.CUERPO, FontWeight.Bold), color = Colores.TEXTO_2)

@Composable
private fun Estado(texto: String, bien: Boolean? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (bien) {
            true -> Icono("check_circle", 18.dp, Colores.TEXTO)
            false -> Icono("error", 18.dp, Colores.ERROR)
            null -> Unit
        }
        Text(texto, style = estilo(Escala.CUERPO, FontWeight.SemiBold), color = if (bien == false) Colores.ERROR else Colores.TEXTO)
    }
}

/**
 * Un botón que pide confirmación: la primera pulsación cambia su texto a [confirmar] durante tres segundos y solo la
 * segunda hace [onHacer] (quitar un servicio, desvincular).
 */
@Composable
private fun DosPulsaciones(texto: String, confirmar: String, icono: String, onHacer: () -> Unit) {
    var pidiendo by remember { mutableStateOf(false) }
    LaunchedEffect(pidiendo) {
        if (pidiendo) { delay(3000); pidiendo = false }
    }
    BotonCristal(if (pidiendo) confirmar else texto, { if (pidiendo) { pidiendo = false; onHacer() } else pidiendo = true },
        icono = icono, principal = pidiendo)
}

/** Un campo de texto de cristal. [secreto]: se escribe con puntos (la clave del servicio). */
@Composable
fun Campo(
    valor: String,
    onCambio: (String) -> Unit,
    sugerencia: String,
    modifier: Modifier = Modifier,
    secreto: Boolean = false,
    lineas: Int = 1,
) {
    Box(
        modifier.fillMaxWidth().heightIn(min = if (lineas > 1) (lineas * 22 + 24).dp else 0.dp)
            .background(Colores.TARJETA, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (valor.isEmpty()) Text(sugerencia, style = estilo(Escala.CUERPO), color = Colores.TEXTO_3)
        BasicTextField(
            valor, onCambio, Modifier.fillMaxWidth(),
            textStyle = estilo(Escala.CUERPO).copy(color = Colores.TEXTO),
            singleLine = lineas == 1,
            minLines = lineas,
            cursorBrush = SolidColor(Colores.TEXTO),
            visualTransformation = if (secreto) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}

/**
 * La bienvenida: un servicio y su clave (todos para elegir, el estado y, para cambiarla, el campo). Sin clave, o al
 * elegir otro servicio, el campo sale ya abierto. Los demás servicios y el orden, en Ajustes ([SeccionServicios]). Lo
 * escrito vive en [EstadoAjustes] (la bienvenida lo guarda al pulsar «Siguiente»).
 */
@Composable
fun SeccionServicio(e: EstadoAjustes) {
    val servicios by e.cuenta.servicios.collectAsState()
    val guardado = servicios.primero?.servicio ?: Servicio.TORBOX
    val elegido = e.servicioElegido
    val hay = servicios.vinculado
    val otro = elegido != guardado
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Servicio.entries.forEach { s ->
            BotonCristal(s.nombre, { e.elegir(s) }, principal = elegido == s, icono = if (elegido == s) "check" else null)
        }
    }
    if (otro && hay) {
        Estado("Pega tu clave de ${elegido.nombre}: irá detrás de ${guardado.nombre}. El orden se cambia en Ajustes.")
    } else {
        Estado(TextosFuentes.clave(hay, guardado, e.estadoServicio), bien = if (!hay) false else when (e.estadoServicio) {
            null, EstadoServicio.SinConexion -> null
            EstadoServicio.Funciona -> true
            else -> false
        })
    }
    if (!hay || e.cambiandoClave || otro) {
        CampoClave(e, elegido)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonCristal("Guardar la clave", { e.guardarClaveEscrita() }, principal = true, icono = "check")
            if (hay && (e.cambiandoClave || otro)) BotonCristal("Cancelar", { e.cancelarClave() })
        }
    } else {
        BotonCristal("Cambiar la clave", { e.cambiandoClave = true }, icono = "lock")
    }
}

/** El campo de la clave de [s] con su ayuda, y «Comprobando…» o por qué no se guardó. */
@Composable
private fun CampoClave(e: EstadoAjustes, s: Servicio) {
    Campo(e.nuevaClave, { e.escribirClave(it) }, "Clave de ${s.nombre}", secreto = true)
    Ayuda(TextosFuentes.ayudaClave(s))
    when {
        e.comprobando -> Text("Comprobando la clave con ${s.nombre}…", style = estilo(Escala.PIE_1), color = Colores.TEXTO_2)
        e.avisoClave != null -> Text(e.avisoClave!!, style = estilo(Escala.PIE_1), color = Colores.ERROR)
    }
}

/**
 * Ajustes › Servicios: una fila por servicio, primero los puestos en su orden, con su puesto y cómo está; los que no
 * tienen clave, en una línea. Al pulsar una se abren sus acciones: pegar o cambiar la clave, subir, bajar y quitar
 * (con dos pulsaciones). Una abierta a la vez.
 */
@Composable
private fun SeccionServicios(e: EstadoAjustes) {
    val servicios by e.cuenta.servicios.collectAsState()
    LaunchedEffect(servicios) { e.comprobarClave() }
    var abierta by remember { mutableStateOf<Servicio?>(null) }
    Ayuda(if (servicios.activos.size > 1) TextosFuentes.AYUDA_ORDEN else "Pon la clave de tu servicio para ver con él; si tienes varios, se prueban en orden.")
    val filas = servicios.orden + (Servicio.entries - servicios.orden.toSet())
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        filas.forEach { s ->
            val puesto = servicios.puesto(s)
            val estado = e.estados[s]
            val mal = puesto != null && (estado == EstadoServicio.ClaveMala || estado == EstadoServicio.Caducada)
            val titulo = if (puesto != null) "${puesto + 1}.º · ${s.nombre}" else "${s.nombre} · Sin clave"
            // La clave que se está pegando abre su fila aunque se haya pedido desde fuera (la prueba de pantallas).
            val desplegada = (e.abierto ?: abierta) == s
            FilaServicio(titulo, if (puesto != null) TextosFuentes.estado(true, estado) else null, mal, desplegada) {
                if (desplegada) { abierta = null; e.cancelarClave() } else {
                    abierta = s
                    if (puesto == null) e.abrir(s) else e.cancelarClave()
                }
            }
            if (desplegada) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccionesServicio(e, s, puesto, servicios.activos.size) { abierta = null }
                }
            }
        }
    }
}

@Composable
private fun FilaServicio(titulo: String, estado: String?, mal: Boolean, abierta: Boolean, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val tinta = if (luz) Color.Black else Color.White
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (luz) Color.White else if (abierta) Color.White.copy(alpha = 0.10f) else Color.Transparent, FILA)
            .pulsable(i, onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = estilo(Escala.CUERPO, FontWeight.SemiBold), color = if (estado == null && !luz) Colores.TEXTO_2 else tinta)
            estado?.let {
                Text(it, style = estilo(Escala.PIE_1), color = if (mal && !luz) Colores.ERROR else tinta.copy(alpha = 0.65f))
            }
        }
        Icono(if (abierta) "expand_less" else "expand_more", 20.dp, tinta.copy(alpha = 0.7f))
    }
}

@Composable
private fun AccionesServicio(e: EstadoAjustes, s: Servicio, puesto: Int?, activos: Int, onCerrar: () -> Unit) {
    if (e.abierto == s) {
        CampoClave(e, s)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonCristal("Guardar la clave", { e.guardarClaveEscrita { ok -> if (ok) onCerrar() } }, principal = true, icono = "check")
            BotonCristal("Cancelar", { e.cancelarClave(); if (puesto == null) onCerrar() })
        }
        return
    }
    if (puesto == null) return
    TextosFuentes.ayudaEstado(s, e.estados[s])?.let { Ayuda(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BotonCristal("Cambiar la clave", { e.abrir(s) }, icono = "lock")
        if (activos > 1 && puesto > 0) BotonCristal("Subir", { e.mover(s, -1) }, icono = "expand_less")
        if (activos > 1 && puesto < activos - 1) BotonCristal("Bajar", { e.mover(s, 1) }, icono = "expand_more")
        DosPulsaciones("Quitar ${s.nombre}", "Pulsa otra vez para quitarlo", "close") { e.quitar(s); onCerrar() }
    }
}

@Composable
fun SeccionFuentes(e: EstadoAjustes) {
    val fuentes by e.cuenta.fuentes.collectAsState()
    val servicio by e.cuenta.servicios.collectAsState()
    var cambiando by remember { mutableStateOf(false) }
    var texto by remember { mutableStateOf("") }
    Estado(TextosFuentes.resumen(fuentes, servicio), bien = TextosFuentes.enUso(fuentes, servicio) > 0)
    if (fuentes.isEmpty() || cambiando) {
        Campo(texto, { texto = it }, TextosFuentes.SUGERENCIA_FUENTES, lineas = 4)
        TextosFuentes.avisos(texto, servicio).forEach { Text(it, style = estilo(Escala.PIE_1), color = Colores.ERROR) }
        Ayuda(TextosFuentes.AYUDA_FUENTES)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonCristal("Guardar las fuentes", { e.guardarFuentes(texto); texto = ""; cambiando = false }, principal = true, icono = "check")
            if (cambiando) BotonCristal("Cancelar", { texto = ""; cambiando = false })
        }
    } else {
        // Las direcciones solo se enseñan al pedir cambiarlas: llevan datos de la cuenta.
        BotonCristal("Cambiar las fuentes", { texto = e.textoFuentes(); cambiando = true }, icono = "swap_horiz")
    }
}

/** Ajustes › Cuenta: Trakt y SIMKL, una a la vez; la vinculada, primero. */
@Composable
private fun SeccionCuentas(e: EstadoAjustes) {
    val simkl by e.vinculacionSimkl.estado.collectAsState()
    Ayuda("Con una cuenta, lo que ves, por dónde vas y Mi lista son los mismos en todos tus aparatos.")
    val simklPrimero = simkl is EstadoVinculacion.Vinculada
    val trakt: @Composable () -> Unit = {
        Subtitulo("Trakt", Modifier.padding(top = 8.dp))
        SeccionTrakt(e, conAyuda = false)
    }
    val otra: @Composable () -> Unit = {
        Subtitulo("SIMKL", Modifier.padding(top = 8.dp))
        SeccionSimkl(e, conAyuda = false)
    }
    if (simklPrimero) { otra(); trakt() } else { trakt(); otra() }
}

/** Trakt, en la bienvenida y en Ajustes › Cuenta; [conAyuda]: con su frase de qué es (en Ajustes la dice la sección). */
@Composable
fun SeccionTrakt(e: EstadoAjustes, conAyuda: Boolean = true) {
    val estado by e.vinculacion.estado.collectAsState()
    val otra by e.vinculacionSimkl.estado.collectAsState()
    SeccionCuenta(
        "Trakt", estado, otraVinculada = otra is EstadoVinculacion.Vinculada, otra = "SIMKL",
        "Con Trakt, BalooTV sabe qué estás viendo y por dónde vas, guarda Mi lista y te da ideas. Es gratis. Es la misma cuenta que en la tele y el móvil."
            .takeIf { conAyuda },
        e.vinculacion::empezar, e.vinculacion::cancelar, e.vinculacion::desvincular,
    )
}

@Composable
fun SeccionSimkl(e: EstadoAjustes, conAyuda: Boolean = true) {
    val estado by e.vinculacionSimkl.estado.collectAsState()
    val otra by e.vinculacion.estado.collectAsState()
    if (!e.vinculacionSimkl.disponible) return Ayuda(app.balootv.escritorio.simkl.VinculacionSimkl.NO_DISPONIBLE)
    SeccionCuenta(
        "SIMKL", estado, otraVinculada = otra is EstadoVinculacion.Vinculada, otra = "Trakt",
        "SIMKL es otra forma de llevar lo que ves, por dónde vas y Mi lista. Es gratis. Es la misma cuenta que en la tele y el móvil."
            .takeIf { conAyuda },
        { e.vinculacionSimkl.empezar() }, e.vinculacionSimkl::cancelar, e.vinculacionSimkl::desvincular,
    )
}

/** Vincular una cuenta con un código (Trakt o SIMKL). Una a la vez: si [otraVinculada], avisa de que se desvincula. */
@Composable
private fun SeccionCuenta(
    nombre: String,
    estado: EstadoVinculacion,
    otraVinculada: Boolean,
    otra: String,
    ayuda: String?,
    empezar: () -> Unit,
    cancelar: () -> Unit,
    desvincular: () -> Unit,
) {
    when (estado) {
        EstadoVinculacion.Inactiva -> {
            ayuda?.let { Ayuda(it) }
            if (otraVinculada) Ayuda("BalooTV lleva una cuenta a la vez. Al vincular $nombre se desvincula $otra en ${Plataforma.equipo}.")
            BotonCristal("Vincular $nombre", empezar, principal = !otraVinculada, icono = "sync")
        }
        is EstadoVinculacion.Esperando -> {
            Text("En el móvil o en otra pestaña, abre", style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
            Text(estado.url, style = estilo(Escala.TITULAR, FontWeight.Bold))
            Text("y escribe este código:", style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
            Text(estado.codigo, style = estilo(Escala.TITULO_1, FontWeight.Bold))
            Ayuda("BalooTV se da cuenta solo cuando lo hayas escrito.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonCristal("Abrir en el navegador", { abrirWeb(estado.abrir) }, principal = true, icono = "chevron_right")
                BotonCristal("Cancelar", cancelar)
            }
        }
        is EstadoVinculacion.Vinculada -> {
            Estado(if (estado.usuario.isBlank()) "Vinculado." else "Vinculado como ${estado.usuario}.", bien = true)
            DosPulsaciones("Desvincular ${Plataforma.equipo}", "Pulsa otra vez para desvincular", "close", desvincular)
            Ayuda("Solo en ${Plataforma.equipo}: tu cuenta de $nombre no cambia.")
        }
        is EstadoVinculacion.Error -> {
            Estado(estado.mensaje, bien = false)
            BotonCristal("Volver a intentarlo", empezar, principal = true, icono = "refresh")
        }
    }
}

/** Abre [url] en el navegador del sistema; solo direcciones web. */
private fun abrirWeb(url: String) {
    if (!url.startsWith("https://") && !url.startsWith("http://")) return
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

/** Ajustes › Catálogo: ocultar las películas sin estreno digital y qué géneros tienen fila. Se guarda al tocar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeccionCatalogo(e: EstadoAjustes) {
    val a by e.guardados.collectAsState()
    Subtitulo(OpcionesAvanzadas.ESTRENO, Modifier.padding(top = 4.dp))
    Ayuda(OpcionesAvanzadas.AYUDA_ESTRENO)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pildora("No", !a.soloEstrenoDigital) { e.soloEstrenoDigital(false) }
        Pildora("Sí", a.soloEstrenoDigital) { e.soloEstrenoDigital(true) }
    }
    listOf(
        Triple(TipoFila.PELICULA, OpcionesAvanzadas.GENEROS_PELICULAS, a.generosPeliculas),
        Triple(TipoFila.SERIE, OpcionesAvanzadas.GENEROS_SERIES, a.generosSeries),
    ).forEach { (tipo, titulo, guardados) ->
        val elegidos = ConfigCatalogo.generosElegidos(tipo, guardados)
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Subtitulo(titulo)
            if (tipo == TipoFila.PELICULA) Ayuda(OpcionesAvanzadas.AYUDA_GENEROS)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ConfigCatalogo.generos(tipo).forEach { g ->
                    Pildora(OpcionesAvanzadas.nombre(g, tipo), g.clave in elegidos) { e.alternarGenero(tipo, g.clave) }
                }
            }
        }
    }
}

@Composable
private fun SeccionActualizacion(e: EstadoAjustes) {
    when (val a = e.actualizacion) {
        EstadoActualizacion.Nada -> Unit
        EstadoActualizacion.Mirando -> Estado("Buscando…")
        EstadoActualizacion.AlDia -> Estado("Tienes la última versión (${Construccion.VERSION}).", bien = true)
        is EstadoActualizacion.Nueva -> {
            Estado("Hay una versión nueva: ${a.a.version}.")
            app.balootv.escritorio.actualizador.lineaDeNotas(a.a.notas)?.let { Ayuda(it) }
            BotonCristal("Actualizar ahora", { e.instalar(a.a) }, principal = true, icono = "sync",
                detalle = "Se baja y se abre el instalador; BalooTV se cierra")
        }
        is EstadoActualizacion.Bajando -> {
            Estado("Bajando la versión ${a.a.version}…")
            Progreso(a.fraccion, Modifier.widthIn(max = 420.dp).fillMaxWidth())
        }
        is EstadoActualizacion.Fallo -> Estado(a.causa, bien = false)
    }
    if (e.actualizacion !is EstadoActualizacion.Bajando && e.actualizacion !is EstadoActualizacion.Nueva) {
        BotonCristal("Buscar actualización", { e.buscarActualizacion() }, icono = "refresh")
    }
}

/** Ajustes › Acerca de: la versión, la actualización, el código, repetir los primeros pasos y los créditos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AcercaDe(e: EstadoAjustes) {
    Text("BalooTV ${Construccion.VERSION} para ${Plataforma.sistema}" + if (Carpetas.esDesarrollo()) " (desarrollo)" else "", style = estilo(Escala.CUERPO, FontWeight.SemiBold))
    Ayuda("Tus datos se quedan en ${Plataforma.equipo}, en ${Carpetas.datos().absolutePath}.")
    SeccionActualizacion(e)
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FilaEnlace("Ver el código", CODIGO.removePrefix("https://"), "chevron_right") { abrirWeb(CODIGO) }
        FilaEnlace("Repetir los primeros pasos", "Servicio, fuentes y cuenta, como el primer día", "lightbulb", e::repetirBienvenida)
        FilaEnlace("Créditos y licencias", null, "chevron_right") { e.creditos = true }
    }
}

@Composable
private fun FilaEnlace(titulo: String, detalle: String?, icono: String, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val tinta = if (luz) Color.Black else Color.White
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).background(if (luz) Color.White else Color.Transparent, FILA)
            .pulsable(i, onClick).semantics { role = Role.Button }.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = estilo(Escala.CUERPO, FontWeight.SemiBold), color = tinta)
            detalle?.let { Text(it, style = estilo(Escala.PIE_1), color = tinta.copy(alpha = 0.65f)) }
        }
        Icono(icono, 20.dp, tinta.copy(alpha = 0.7f))
    }
}

/** «Créditos y licencias»: la licencia y los avisos, los mismos que en el móvil, y lo propio de Windows. */
@Composable
private fun Creditos() {
    Text(CreditosBalooTV.LICENCIA, style = estilo(Escala.CUERPO, FontWeight.SemiBold))
    CreditosBalooTV.CREDITOS.forEach { Text(it, style = estilo(Escala.PIE_1), color = Colores.TEXTO_2) }
    Ayuda("Hecho con Compose Multiplatform y mpv (LGPL). Letra Inter (SIL OFL). Datos de TMDB, Trakt, SIMKL, AniList y Cinemeta.")
}
