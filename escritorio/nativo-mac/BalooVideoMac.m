// BalooTV para macOS: el vídeo de mpv dentro de la ventana del reproductor. mpv pinta con su API de render (OpenGL)
// en una CAOpenGLLayer que va en una vista encima del contenido de la ventana de AWT; los controles van en la capa
// transparente de Compose, que se une como ventana hija para que se mueva y pase a pantalla completa con ella.
// Adaptado de NuvioDesktop (composeApp/src/desktopMain/native/macos/player_bridge.mm, commit 9419c68, GPL-3.0).
#define GL_SILENCE_DEPRECATION 1

#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>
#import <OpenGL/OpenGL.h>
#import <OpenGL/gl3.h>
#include <jni.h>
#include <locale.h>
#include <stdatomic.h>
#include <mpv/client.h>
#include <mpv/render_gl.h>

// --- Hilo principal ---------------------------------------------------------------------------------------------
// Con los mismos modos que usa AWT (ThreadUtilities.m): si AWT está esperando en su propio bucle, la tarea entra igual.

static NSArray<NSString *> *modosAwt(void) {
    static NSArray<NSString *> *modos = nil;
    static dispatch_once_t una;
    dispatch_once(&una, ^{
        modos = @[NSDefaultRunLoopMode, NSModalPanelRunLoopMode, NSEventTrackingRunLoopMode, @"AWTRunLoopMode"];
    });
    return modos;
}

@interface BalooTarea : NSObject
@property (copy) dispatch_block_t bloque;
- (void)ejecutar;
@end

@implementation BalooTarea
- (void)ejecutar {
    self.bloque();
}
@end

static void enPrincipal(BOOL esperar, dispatch_block_t bloque) {
    if ([NSThread isMainThread]) {
        bloque();
        return;
    }
    BalooTarea *tarea = [BalooTarea new];
    tarea.bloque = bloque;
    [tarea performSelectorOnMainThread:@selector(ejecutar) withObject:nil waitUntilDone:esperar modes:modosAwt()];
}

static void lanzar(JNIEnv *env, NSString *mensaje) {
    jclass clase = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (clase) (*env)->ThrowNew(env, clase, mensaje.UTF8String);
}

// --- OpenGL -----------------------------------------------------------------------------------------------------

static CGLPixelFormatObj crearFormato(void) {
    CGLPixelFormatAttribute atributos[] = {
        kCGLPFAOpenGLProfile, (CGLPixelFormatAttribute)kCGLOGLPVersion_3_2_Core,
        kCGLPFAAccelerated,
        kCGLPFADoubleBuffer,
        kCGLPFAColorSize, (CGLPixelFormatAttribute)32,
        kCGLPFANoRecovery,
        kCGLPFAAllowOfflineRenderers,
        (CGLPixelFormatAttribute)0
    };
    CGLPixelFormatObj formato = NULL;
    GLint cuantos = 0;
    if (CGLChoosePixelFormat(atributos, &formato, &cuantos) != kCGLNoError) return NULL;
    return formato;
}

static CGLContextObj crearContexto(CGLPixelFormatObj formato) {
    CGLContextObj contexto = NULL;
    if (!formato || CGLCreateContext(formato, NULL, &contexto) != kCGLNoError) return NULL;
    GLint intervalo = 1;
    CGLSetParameter(contexto, kCGLCPSwapInterval, &intervalo);
    CGLEnable(contexto, kCGLCEMPEngine);
    return contexto;
}

static void *direccionGl(void *ctx, const char *nombre) {
    if (!nombre) return NULL;
    CFBundleRef gl = CFBundleGetBundleWithIdentifier(CFSTR("com.apple.opengl"));
    if (!gl) return NULL;
    CFStringRef simbolo = CFStringCreateWithCString(kCFAllocatorDefault, nombre, kCFStringEncodingASCII);
    if (!simbolo) return NULL;
    void *direccion = CFBundleGetFunctionPointerForName(gl, simbolo);
    CFRelease(simbolo);
    return direccion;
}

// Si el hilo principal quiere pintar (al cambiar el tamaño), pasa delante de la cola de mpv.
@interface BalooPrioridadPrincipal : NSObject
- (void)antesDeBloquear;
- (void)yaBloqueado;
@end

@implementation BalooPrioridadPrincipal {
    NSCondition *_condicion;
    BOOL _principalEspera;
}

- (instancetype)init {
    self = [super init];
    if (self) _condicion = [NSCondition new];
    return self;
}

- (void)antesDeBloquear {
    [_condicion lock];
    if ([NSThread isMainThread]) {
        _principalEspera = YES;
    } else {
        while (_principalEspera) [_condicion wait];
    }
    [_condicion unlock];
}

- (void)yaBloqueado {
    if (![NSThread isMainThread]) return;
    [_condicion lock];
    _principalEspera = NO;
    [_condicion broadcast];
    [_condicion unlock];
}
@end

// --- La capa donde pinta mpv ------------------------------------------------------------------------------------

@interface BalooCapaVideo : CAOpenGLLayer
- (BOOL)listo;
- (void)ponerRender:(mpv_render_context *)render;
- (void)quitarRender;
- (void)pedirPintado:(BOOL)forzar;
- (BOOL)bloquearYActivar;
- (void)desbloquear;
- (long long)fotogramas;
- (int)muestraYPideOtra;
@end

@implementation BalooCapaVideo {
    CGLPixelFormatObj _formato;
    CGLContextObj _contexto;
    dispatch_queue_t _cola;
    NSRecursiveLock *_cerrojoPintar;
    NSRecursiveLock *_cerrojoRender;
    BalooPrioridadPrincipal *_prioridad;
    mpv_render_context *_render;
    atomic_bool _hayFotograma;
    atomic_bool _forzar;
    atomic_bool _encolado;
    atomic_llong _fotogramas;
    atomic_bool _quiereMuestra;
    atomic_int _muestra;
}

- (instancetype)init {
    self = [super init];
    if (!self) return nil;
    _cola = dispatch_queue_create("app.balootv.mpvgl", DISPATCH_QUEUE_SERIAL);
    dispatch_set_target_queue(_cola, dispatch_get_global_queue(QOS_CLASS_USER_INTERACTIVE, 0));
    _cerrojoPintar = [NSRecursiveLock new];
    _cerrojoRender = [NSRecursiveLock new];
    _prioridad = [BalooPrioridadPrincipal new];
    atomic_init(&_hayFotograma, false);
    atomic_init(&_forzar, false);
    atomic_init(&_encolado, false);
    atomic_init(&_fotogramas, 0);
    atomic_init(&_quiereMuestra, false);
    atomic_init(&_muestra, -1);
    _formato = crearFormato();
    _contexto = crearContexto(_formato);
    self.backgroundColor = NSColor.blackColor.CGColor;
    self.opaque = YES;
    self.asynchronous = NO;
    self.needsDisplayOnBoundsChange = YES;
    return self;
}

- (void)dealloc {
    if (_contexto) CGLReleaseContext(_contexto);
    if (_formato) CGLReleasePixelFormat(_formato);
}

- (BOOL)listo {
    return _contexto != NULL;
}

- (CGLPixelFormatObj)copyCGLPixelFormatForDisplayMask:(uint32_t)mask {
    return _formato ? CGLRetainPixelFormat(_formato) : NULL;
}

- (CGLContextObj)copyCGLContextForPixelFormat:(CGLPixelFormatObj)pf {
    return _contexto ? CGLRetainContext(_contexto) : NULL;
}

- (BOOL)canDrawInCGLContext:(CGLContextObj)ctx
                pixelFormat:(CGLPixelFormatObj)pf
               forLayerTime:(CFTimeInterval)t
                displayTime:(const CVTimeStamp *)ts {
    return atomic_load(&_forzar) || atomic_load(&_hayFotograma);
}

- (void)drawInCGLContext:(CGLContextObj)ctx
             pixelFormat:(CGLPixelFormatObj)pf
            forLayerTime:(CFTimeInterval)t
             displayTime:(const CVTimeStamp *)ts {
    [_cerrojoRender lock];
    atomic_store(&_hayFotograma, false);
    atomic_store(&_forzar, false);
    mpv_render_context *render = _render;
    CGFloat escala = self.contentsScale > 0 ? self.contentsScale : 1;
    int ancho = (int)llround(self.bounds.size.width * escala);
    int alto = (int)llround(self.bounds.size.height * escala);
    if (!render || ancho <= 1 || alto <= 1) {
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glFlush();
        [_cerrojoRender unlock];
        return;
    }
    GLint fbo = 0;
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &fbo);
    glViewport(0, 0, ancho, alto);
    mpv_opengl_fbo destino = { (int)fbo, ancho, alto, 0 };
    int voltear = 1;
    int profundidad = 8;
    mpv_render_param parametros[] = {
        { MPV_RENDER_PARAM_OPENGL_FBO, &destino },
        { MPV_RENDER_PARAM_FLIP_Y, &voltear },
        { MPV_RENDER_PARAM_DEPTH, &profundidad },
        { MPV_RENDER_PARAM_INVALID, NULL }
    };
    mpv_render_context_render(render, parametros);
    if (atomic_exchange(&_quiereMuestra, false)) {
        unsigned char px[4] = { 0, 0, 0, 0 };
        glBindFramebuffer(GL_READ_FRAMEBUFFER, (GLuint)fbo);
        glReadPixels(ancho / 2, alto / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, px);
        atomic_store(&_muestra, (px[0] << 16) | (px[1] << 8) | px[2]);
    }
    mpv_render_context_report_swap(render);
    glFlush();
    atomic_fetch_add(&_fotogramas, 1);
    [_cerrojoRender unlock];
}

- (void)display {
    [_prioridad antesDeBloquear];
    [_cerrojoPintar lock];
    [_prioridad yaBloqueado];
    if ([NSThread isMainThread]) {
        [super display];
    } else {
        [CATransaction begin];
        [super display];
        [CATransaction commit];
    }
    [CATransaction flush];
    [_cerrojoPintar unlock];
}

- (void)pedirPintado:(BOOL)forzar {
    if (forzar) atomic_store(&_forzar, true);
    atomic_store(&_hayFotograma, true);
    bool esperado = false;
    if (!atomic_compare_exchange_strong(&_encolado, &esperado, true)) return;
    dispatch_async(_cola, ^{
        atomic_store(&self->_encolado, false);
        [self display];
    });
}

- (void)ponerRender:(mpv_render_context *)render {
    [_cerrojoRender lock];
    _render = render;
    [_cerrojoRender unlock];
    [self pedirPintado:YES];
}

- (void)quitarRender {
    [_cerrojoRender lock];
    _render = NULL;
    atomic_store(&_hayFotograma, false);
    [_cerrojoRender unlock];
}

- (BOOL)bloquearYActivar {
    if (!_contexto) return NO;
    CGLLockContext(_contexto);
    CGLSetCurrentContext(_contexto);
    return YES;
}

- (void)desbloquear {
    if (_contexto) CGLUnlockContext(_contexto);
}

- (long long)fotogramas {
    return atomic_load(&_fotogramas);
}

- (int)muestraYPideOtra {
    int ultima = atomic_load(&_muestra);
    atomic_store(&_quiereMuestra, true);
    [self pedirPintado:YES];
    return ultima;
}
@end

// --- La vista que lleva la capa, encima del contenido de la ventana de AWT --------------------------------------

static void alHaberFotograma(void *datos) {
    BalooCapaVideo *capa = (__bridge BalooCapaVideo *)datos;
    [capa pedirPintado:NO];
}

@interface BalooVistaVideo : NSView
- (BalooCapaVideo *)capa;
- (NSString *)crearRender:(mpv_handle *)mpv;
- (void)destruirRender;
@end

@implementation BalooVistaVideo {
    BalooCapaVideo *_capa;
    mpv_render_context *_render;
}

- (instancetype)initWithFrame:(NSRect)marco {
    self = [super initWithFrame:marco];
    if (!self) return nil;
    _capa = [BalooCapaVideo new];
    self.autoresizingMask = NSViewWidthSizable | NSViewHeightSizable;
    self.wantsLayer = YES;
    self.layer = _capa;
    [self colocarCapa];
    return self;
}

- (BalooCapaVideo *)capa {
    return _capa;
}

- (CALayer *)makeBackingLayer {
    return _capa ?: [BalooCapaVideo new];
}

- (BOOL)isOpaque {
    return YES;
}

// El ratón y el teclado no son del vídeo: los recibe la ventana de AWT o la capa de controles.
- (NSView *)hitTest:(NSPoint)punto {
    return nil;
}

- (BOOL)acceptsFirstResponder {
    return NO;
}

- (void)layout {
    [super layout];
    [self colocarCapa];
}

- (void)setFrameSize:(NSSize)tamano {
    [super setFrameSize:tamano];
    [self colocarCapa];
}

- (void)viewDidMoveToWindow {
    [super viewDidMoveToWindow];
    [self colocarCapa];
}

- (void)viewDidChangeBackingProperties {
    [super viewDidChangeBackingProperties];
    [self colocarCapa];
}

- (void)colocarCapa {
    NSSize tamano = self.bounds.size;
    if (!_capa || tamano.width <= 1 || tamano.height <= 1) return;
    CGFloat escala = self.window.backingScaleFactor > 0 ? self.window.backingScaleFactor : NSScreen.mainScreen.backingScaleFactor;
    [CATransaction begin];
    [CATransaction setDisableActions:YES];
    _capa.contentsScale = escala;
    _capa.frame = self.bounds;
    [CATransaction commit];
    [_capa pedirPintado:YES];
}

- (NSString *)crearRender:(mpv_handle *)mpv {
    if (_render) return nil;
    if (![_capa bloquearYActivar]) return @"No se pudo crear el contexto OpenGL.";
    mpv_opengl_init_params gl = { direccionGl, NULL };
    mpv_render_param parametros[] = {
        { MPV_RENDER_PARAM_API_TYPE, (void *)MPV_RENDER_API_TYPE_OPENGL },
        { MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, &gl },
        { MPV_RENDER_PARAM_INVALID, NULL }
    };
    int r = mpv_render_context_create(&_render, mpv, parametros);
    [_capa desbloquear];
    if (r < 0) {
        _render = NULL;
        return [NSString stringWithFormat:@"mpv_render_context_create: %s", mpv_error_string(r)];
    }
    [_capa ponerRender:_render];
    mpv_render_context_set_update_callback(_render, alHaberFotograma, (__bridge void *)_capa);
    return nil;
}

- (void)destruirRender {
    if (!_render) return;
    mpv_render_context *render = _render;
    _render = NULL;
    mpv_render_context_set_update_callback(render, NULL, NULL);
    [_capa quitarRender];
    [_capa bloquearYActivar];
    mpv_render_context_free(render);
    [_capa desbloquear];
}
@end

// --- Lo que llama Kotlin (app.balootv.escritorio.reproductor.mac.VideoMac) --------------------------------------

static NSView *vistaDe(jlong puntero) {
    return (__bridge NSView *)(void *)(intptr_t)puntero;
}

// mpv no se crea si los números del sistema no van como en C (en castellano llevan coma decimal): antes de mpv_create.
JNIEXPORT jboolean JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_ponerNumerosC(
    JNIEnv *env, jclass clase) {
    return setlocale(LC_NUMERIC, "C") != NULL ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_adjuntar(
    JNIEnv *env, jclass clase, jlong vistaAwt, jlong mpv) {
    NSView *anfitriona = vistaDe(vistaAwt);
    mpv_handle *manejador = (mpv_handle *)(intptr_t)mpv;
    if (!anfitriona || !manejador) {
        lanzar(env, @"Falta la vista de la ventana o mpv.");
        return 0;
    }
    __block BalooVistaVideo *vista = nil;
    __block NSString *error = nil;
    enPrincipal(YES, ^{
        vista = [[BalooVistaVideo alloc] initWithFrame:anfitriona.bounds];
        if (![vista.capa listo]) {
            error = @"Este Mac no ha dado un contexto OpenGL para el vídeo.";
            vista = nil;
            return;
        }
        [anfitriona addSubview:vista positioned:NSWindowAbove relativeTo:nil];
        error = [vista crearRender:manejador];
        if (error) {
            [vista removeFromSuperview];
            vista = nil;
        }
    });
    if (error) {
        lanzar(env, error);
        return 0;
    }
    return (jlong)(intptr_t)CFBridgingRetain(vista);
}

JNIEXPORT void JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_soltar(
    JNIEnv *env, jclass clase, jlong estado) {
    if (!estado) return;
    BalooVistaVideo *vista = CFBridgingRelease((void *)(intptr_t)estado);
    enPrincipal(YES, ^{
        [vista destruirRender];
        [vista removeFromSuperview];
    });
}

JNIEXPORT void JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_unirVentanas(
    JNIEnv *env, jclass clase, jlong vistaPadre, jlong vistaHija) {
    NSView *padre = vistaDe(vistaPadre);
    NSView *hija = vistaDe(vistaHija);
    if (!padre || !hija) return;
    enPrincipal(YES, ^{
        NSWindow *p = padre.window;
        NSWindow *h = hija.window;
        if (!p || !h || p == h) return;
        p.collectionBehavior |= NSWindowCollectionBehaviorFullScreenPrimary;
        h.collectionBehavior |= NSWindowCollectionBehaviorFullScreenAuxiliary;
        if (h.parentWindow != p) [p addChildWindow:h ordered:NSWindowAbove];
    });
}

JNIEXPORT void JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_separarVentanas(
    JNIEnv *env, jclass clase, jlong vistaPadre, jlong vistaHija) {
    NSView *padre = vistaDe(vistaPadre);
    NSView *hija = vistaDe(vistaHija);
    if (!padre || !hija) return;
    enPrincipal(YES, ^{
        NSWindow *p = padre.window;
        NSWindow *h = hija.window;
        if (p && h && h.parentWindow == p) [p removeChildWindow:h];
    });
}

JNIEXPORT void JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_ponerPantallaCompleta(
    JNIEnv *env, jclass clase, jlong vistaAwt, jboolean si) {
    NSView *vista = vistaDe(vistaAwt);
    if (!vista) return;
    BOOL quiere = si == JNI_TRUE;
    enPrincipal(NO, ^{
        NSWindow *ventana = vista.window;
        if (!ventana) return;
        ventana.collectionBehavior |= NSWindowCollectionBehaviorFullScreenPrimary;
        BOOL esta = (ventana.styleMask & NSWindowStyleMaskFullScreen) != 0;
        if (esta != quiere) [ventana toggleFullScreen:nil];
    });
}

JNIEXPORT jboolean JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_estaEnPantallaCompleta(
    JNIEnv *env, jclass clase, jlong vistaAwt) {
    NSView *vista = vistaDe(vistaAwt);
    if (!vista) return JNI_FALSE;
    __block BOOL esta = NO;
    enPrincipal(YES, ^{
        NSWindow *ventana = vista.window;
        esta = ventana && (ventana.styleMask & NSWindowStyleMaskFullScreen) != 0;
    });
    return esta ? JNI_TRUE : JNI_FALSE;
}

// Para diagnosticar (la prueba del vídeo): cuántas veces ha pintado mpv y el color del centro de la imagen.
JNIEXPORT jboolean JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_traerDelante(
    JNIEnv *env, jclass clase, jlong vistaAwt) {
    NSView *vista = vistaDe(vistaAwt);
    if (!vista) return JNI_FALSE;
    __block BOOL visible = NO;
    enPrincipal(YES, ^{
        NSWindow *ventana = vista.window;
        if (!ventana) return;
        [ventana orderFrontRegardless];
        visible = (ventana.occlusionState & NSWindowOcclusionStateVisible) != 0;
    });
    return visible ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_estaVisible(
    JNIEnv *env, jclass clase, jlong vistaAwt) {
    NSView *vista = vistaDe(vistaAwt);
    if (!vista) return JNI_FALSE;
    __block BOOL visible = NO;
    enPrincipal(YES, ^{
        NSWindow *ventana = vista.window;
        visible = ventana && (ventana.occlusionState & NSWindowOcclusionStateVisible) != 0;
    });
    return visible ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_fotogramas(
    JNIEnv *env, jclass clase, jlong estado) {
    if (!estado) return 0;
    BalooVistaVideo *vista = (__bridge BalooVistaVideo *)(void *)(intptr_t)estado;
    return (jlong)[vista.capa fotogramas];
}

JNIEXPORT jint JNICALL Java_app_balootv_escritorio_reproductor_mac_VideoMac_colorCentral(
    JNIEnv *env, jclass clase, jlong estado) {
    if (!estado) return -1;
    BalooVistaVideo *vista = (__bridge BalooVistaVideo *)(void *)(intptr_t)estado;
    return (jint)[vista.capa muestraYPideOtra];
}
