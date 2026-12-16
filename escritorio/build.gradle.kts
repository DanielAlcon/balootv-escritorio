// BalooTV para Windows: la app de la tele en una ventana, con ratón y teclado. Usa el motor :cerebro tal
// cual; Compose Multiplatform para escritorio, mpv (libmpv) como reproductor y DPAPI para guardar las claves.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.time.Duration
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.serialization)
}

/** La versión del programa (la del .msi: tres números). */
val versionEscritorio = "1.0.9"

// Claves de la app (no del usuario): se leen de local.properties (o de variables de entorno). Van dentro del
// programa, nunca en el código fuente.
val localProperties = Properties().apply {
    val fichero = rootProject.file("local.properties")
    if (fichero.exists()) fichero.inputStream().use(::load)
}

fun propiedad(clave: String, porDefecto: String = ""): String =
    System.getenv(clave) ?: localProperties.getProperty(clave, porDefecto)

// Dónde mira el actualizador: repo aparte del móvil, para no mezclar sus releases/latest. Para probarlo con un
// servidor local: -PbalootvEscritorioActualizacionesUrl=http://127.0.0.1:8765/latest.json
val urlActualizaciones: String = providers.gradleProperty("balootvEscritorioActualizacionesUrl").orNull?.trim()
    ?.takeIf { it.isNotEmpty() } ?: "https://api.github.com/repos/balootvapp/balootv-escritorio/releases/latest"

fun cadena(valor: String): String = "\"" + valor.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
    .replace("\r", "").replace("\n", "\\n") + "\""

/** Se compila en un Mac: el `.dmg` y lo que solo existe en macOS. */
val esMac = System.getProperty("os.name").startsWith("Mac")

/**
 * Lo que necesita el programa en macOS: la barra de título oscura, que ⌘Q cierre las ventanas como el botón de cerrar
 * (así se guarda cómo quedó la ventana) y que el reproductor llegue a la vista nativa de la ventana del vídeo
 * (reproductor/mac/VistaNativaMac.kt, por reflexión).
 */
val jvmArgsMac = listOf(
    "-Dapple.awt.application.appearance=NSAppearanceNameDarkAqua",
    "-Dapple.eawt.quitStrategy=CLOSE_ALL_WINDOWS",
    "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
    "--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED",
    "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED",
)

// Lista de orígenes configurable al compilar (origenes.local.txt, opcional), para Origenes de :cerebro.
val ficheroOrigenes = rootProject.file("origenes.local.txt")

val generadas = layout.buildDirectory.dir("generated/construccion")

/**
 * Como en el móvil: sin TMDB se puede compilar y probar, pero no se hace un instalador que no pueda cargar el catálogo.
 * `local.properties` no se sube a Git; cada persona pone su propia API Key o se la da el CI por entorno.
 */
val comprobarTmdbParaDistribucion by tasks.registering {
    doLast {
        if (propiedad("TMDB_API_KEY").isBlank()) {
            throw GradleException(
                "Falta TMDB_API_KEY. Copia local.example.properties a local.properties y pon tu propia API Key v3 de TMDB. " +
                    "No subas local.properties a Git."
            )
        }
    }
}

// Compilar, :run y :test siguen funcionando sin claves; cualquier instalador requiere una TMDB_API_KEY.
val tareasDeDistribucion = setOf(
    "createDistributable",
    "packageDistributionForCurrentOS",
    "packageReleaseDistributionForCurrentOS",
    "packageDmg",
    "packageMsi",
    "notarizeDmg",
    "notarizeReleaseDmg",
)
tasks.configureEach {
    if (name in tareasDeDistribucion) dependsOn(comprobarTmdbParaDistribucion)
}

/** Las constantes de la compilación (como el BuildConfig del móvil). */
val generarConstruccion by tasks.registering {
    val tmdb = propiedad("TMDB_API_KEY")
    val trakt = propiedad("TRAKT_CLIENT_ID")
    val simkl = propiedad("SIMKL_CLIENT_ID")
    val version = versionEscritorio
    val actualizaciones = urlActualizaciones
    inputs.property("tmdb", tmdb)
    inputs.property("trakt", trakt)
    inputs.property("simkl", simkl)
    inputs.property("version", version)
    inputs.property("actualizaciones", actualizaciones)
    val origenes = ficheroOrigenes.takeIf { it.exists() }?.readText(Charsets.UTF_8) ?: ""
    inputs.property("origenes", origenes)
    outputs.dir(generadas)
    doLast {
        val carpeta = generadas.get().asFile.resolve("app/balootv/escritorio")
        carpeta.mkdirs()
        carpeta.resolve("Construccion.kt").writeText(
            """
            |// Generado al compilar (escritorio/build.gradle.kts). No editar.
            |package app.balootv.escritorio
            |
            |object Construccion {
            |    const val VERSION = ${cadena(version)}
            |    const val TMDB_API_KEY = ${cadena(tmdb)}
            |    const val TRAKT_CLIENT_ID = ${cadena(trakt)}
            |    const val SIMKL_CLIENT_ID = ${cadena(simkl)}
            |    const val ACTUALIZACIONES_URL = ${cadena(actualizaciones)}
            |    const val ORIGENES = ${cadena(origenes)}
            |}
            |""".trimMargin(),
        )
    }
}

kotlin {
    jvmToolchain(21)
    sourceSets["main"].kotlin.srcDir(generarConstruccion)
}


dependencies {
    implementation(project(":cerebro"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation(libs.coroutines.core)
    // Dispatchers.Main en el escritorio (el hilo de Swing), con la versión de corrutinas que trae Compose.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.jna)
    implementation(libs.jna.platform)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
}

compose.desktop {
    application {
        mainClass = "app.balootv.escritorio.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Xmx1g")
        if (esMac) jvmArgs += jvmArgsMac
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "BalooTV"
            packageVersion = versionEscritorio
            description = "BalooTV"
            vendor = "BalooTV"
            copyright = "GPL-3.0"
            licenseFile.set(rootProject.file("LICENSE"))
            // mpv va junto al programa: en Windows, libmpv-2.dll (scripts/mpv.py lo baja a escritorio/recursos-app/windows/);
            // en macOS, libmpv y el puente del vídeo (scripts/mpv-macos.sh, a escritorio/recursos-app/macos-x64/ o macos-arm64/).
            appResourcesRootDir.set(project.layout.projectDirectory.dir("recursos-app"))
            modules("java.net.http", "jdk.crypto.ec", "java.naming", "jdk.unsupported", "java.management")
            windows {
                menu = true
                menuGroup = "BalooTV"
                shortcut = true
                perUserInstall = true
                dirChooser = false
                // Siempre el mismo: así una versión nueva sustituye a la vieja en lugar de instalarse al lado.
                upgradeUuid = "6f1d1d1e-3b0e-4a57-9d8a-5b0a7f3c2e11"
                iconFile.set(project.layout.projectDirectory.file("icono/balootv.ico"))
            }
            // macOS: el .dmg lo hace scripts/empaquetar-macos.sh (firma ad hoc: sin certificado de Apple).
            macOS {
                bundleID = "app.balootv.escritorio"
                // El mínimo: macOS 14 (Sonoma). Sin esto, el plugin pondría 10.13.
                minimumSystemVersion = "14.0"
                dockName = "BalooTV"
                appCategory = "public.app-category.entertainment"
                iconFile.set(project.layout.projectDirectory.file("icono/balootv.icns"))
            }
        }
    }
}

// La biblioteca de JNA (claves cifradas, barra oscura, mpv) va suelta en la carpeta del programa y se carga de ahí
// (Arranque.prepararJna), no de la carpeta temporal: si esa no existe o el antivirus no deja cargar de ella, el
// programa se quedaba sin guardar la clave ni reproducir.
val copiarJnidispatch by tasks.registering(Copy::class) {
    val jna = configurations.runtimeClasspath.map { c -> c.filter { it.name.startsWith("jna-") && !it.name.startsWith("jna-platform") } }
    from(jna.map { ficheros -> ficheros.map { zipTree(it) } }) {
        include("com/sun/jna/win32-x86-64/jnidispatch.dll")
        eachFile { path = name }
    }
    includeEmptyDirs = false
    into(layout.projectDirectory.dir("recursos-app/windows"))
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(copiarJnidispatch) }

// La compilación de desarrollo usa %APPDATA%\BalooTV-dev: nunca toca los datos del programa instalado.
afterEvaluate {
    tasks.withType<JavaExec>().configureEach {
        if (name == "run" || name == "runDistributable" || name.startsWith("runRelease")) systemProperty("balootv.dev", "true")
    }
}


tasks.test {
    // Las pruebas nunca tocan %APPDATA%: cada una usa su carpeta temporal.
    systemProperty("balootv.dev", "true")
    systemProperty("java.awt.headless", "false")
}

// La prueba del vídeo en macOS, sin el resto del programa (antes, bash scripts/mpv-macos.sh). Termina con «PRUEBA OK».
tasks.register<JavaExec>("probarVideoMac") {
    group = "verification"
    description = "Abre la ventana del vídeo con mpv y vídeos de prueba (solo macOS)."
    mainClass.set("app.balootv.escritorio.reproductor.mac.PruebaVideoMacKt")
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs(jvmArgsMac)
    systemProperty("balootv.dev", "true")
    timeout.set(Duration.ofMinutes(3))
}
