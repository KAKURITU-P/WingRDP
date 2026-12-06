/*
 * WingRDP native 層: FreeRDP 2.x を JNI 経由で薄くラップする。
 *
 * - nativeConnect: 別スレッドで freerdp_connect + イベントループを回す
 * - 入力はリングバッファのキューに積み、イベントループの各 tick で注入する
 * - 描画は SoftwareGdi (RGBX32) のフレームバッファを ANativeWindow に blit
 */
#include <jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <freerdp/freerdp.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/input.h>
#include <freerdp/settings.h>
#include <freerdp/channels/channels.h>
#include <freerdp/channels/rdpgfx.h>
#include <freerdp/client/cmdline.h>
#include <freerdp/client/rdpgfx.h>
#include <freerdp/gdi/gfx.h>
#include <freerdp/addin.h>
#include <freerdp/event.h>
#include <freerdp/client/channels.h>
#include <freerdp/pointer.h>
#include <freerdp/cache/cache.h>
#include <freerdp/codec/color.h>
#include <winpr/crt.h>
#include <winpr/wlog.h>
#include <winpr/collections.h>
#include <winpr/synch.h>
#include <winpr/sysinfo.h>
#include <unistd.h>
#include <errno.h>

#include <pthread.h>
#include <string.h>
#include <unistd.h>

#define TAG "WingRDP"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#define QUEUE_CAP 256
#define CURSOR_MAX_DIMENSION 512

/* Custom quality bit flags (must match AppSettings.kt). */
#define CUSTOM_COMPRESSION (1 << 0)
#define CUSTOM_H264 (1 << 1)
#define CUSTOM_REMOTEFX (1 << 2)
#define CUSTOM_DISABLE_EFFECTS (1 << 3)
#define CUSTOM_FONT_SMOOTHING (1 << 4)
#define CUSTOM_DESKTOP_COMPOSITION (1 << 5)
#define CUSTOM_CONNECTION_SHIFT 8
#define CUSTOM_CONNECTION_MASK (0xF << CUSTOM_CONNECTION_SHIFT)

enum { MSG_KEY = 0, MSG_MOVE = 1, MSG_WHEEL = 2, MSG_BTN = 3, MSG_UNICODE = 4 };

/* key flags: bit0 = down, bit1 = extended */
typedef struct {
    UINT8 type;
    UINT8 flags;
    UINT16 a; /* key: scancode / move: x / wheel: dx / btn: 1=left 2=right */
    UINT16 b; /* move: y / wheel: dy */
} InputMsg;

typedef struct {
    rdpContext ctx; /* must be first member */
    ANativeWindow* window;
    JavaVM* vm;
    jobject callback; /* GlobalRef of FreerdpSession */
    jmethodID onConnected;
    jmethodID onDisconnected;
    jmethodID onCursorBitmap;
    jmethodID onCursorPos;
    jmethodID onCursorHide;
    jmethodID onCursorDefault;
    int quality;
    int qualityCustom;
    BOOL audioPlayback;
    volatile int running;
    volatile int alive;
    pthread_mutex_t qlock;
    InputMsg queue[QUEUE_CAP];
    volatile int qcount;
    int qhead;
    UINT16 lastX; /* 直近のカーソル位置（クリック時に位置情報として送る） */
    UINT16 lastY;
} WingContext;

static WingContext* g_session = NULL;
static pthread_mutex_t g_session_lock = PTHREAD_MUTEX_INITIALIZER;

/* ---- Java コールバック（セッションスレッドから呼ぶ） ---- */

static JNIEnv* attach_env(WingContext* c, int* was_attached) {
    JNIEnv* env = NULL;
    *was_attached = 0;
    if ((*c->vm)->GetEnv(c->vm, (void**)&env, JNI_VERSION_1_6) == JNI_OK)
        return env;
    if ((*c->vm)->AttachCurrentThread(c->vm, &env, NULL) == JNI_OK) {
        *was_attached = 1;
        return env;
    }
    return NULL;
}

static void notify_connected(WingContext* c) {
    int attached = 0;
    JNIEnv* env = attach_env(c, &attached);
    if (!env || !c->callback || !c->onConnected) return;
    (*env)->CallVoidMethod(env, c->callback, c->onConnected);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (attached) (*c->vm)->DetachCurrentThread(c->vm);
}

static void notify_disconnected(WingContext* c, const char* reason) {
    int attached = 0;
    JNIEnv* env = attach_env(c, &attached);
    if (!env || !c->callback || !c->onDisconnected) return;
    jstring jreason = (*env)->NewStringUTF(env, reason ? reason : "unknown");
    (*env)->CallVoidMethod(env, c->callback, c->onDisconnected, jreason);
    (*env)->DeleteLocalRef(env, jreason);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (attached) (*c->vm)->DetachCurrentThread(c->vm);
}

/* ---- WLog を logcat に転送（FreeRDP 内部のエラーを見るため） ---- */

static BOOL wing_wlog_msg(const wLogMessage* msg)
{
    if (msg->TextString)
        __android_log_print(ANDROID_LOG_INFO, "FreeRDP", "%s", msg->TextString);
    return TRUE;
}

static void wing_init_wlog(void)
{
    wLog* root = WLog_GetRoot();
    WLog_SetLogAppenderType(root, WLOG_APPENDER_CALLBACK);
    wLogAppender* appender = WLog_GetLogAppender(root);
    if (!appender)
        return;
    wLogCallbacks* cb = (wLogCallbacks*)calloc(1, sizeof(wLogCallbacks));
    if (!cb)
        return;
    cb->message = wing_wlog_msg;
    WLog_ConfigureAppender(appender, "callbacks", (void*)cb);
    WLog_SetStringLogLevel(root, "DEBUG");
    WLog_WARN(TAG, "WLog callback appender initialized");
}

/* ---- マウスカーソル（pointer update）→ Java オーバーレイへ転送 ---- */

static BOOL wing_send_cursor_bitmap(JNIEnv* env, WingContext* c, jint hotX, jint hotY,
                                    jint width, jint height, const BYTE* rgbaData)
{
    if (!env || !c->callback || !c->onCursorBitmap || !rgbaData || width <= 0 || height <= 0)
        return FALSE;

    const jsize size = (jsize)((size_t)width * (size_t)height * 4u);
    jbyteArray arr = (*env)->NewByteArray(env, size);
    if (!arr) {
        LOGE("Pointer_Set: NewByteArray failed for %dx%d cursor", width, height);
        return FALSE;
    }

    (*env)->SetByteArrayRegion(env, arr, 0, size, (const jbyte*)rgbaData);
    if (!(*env)->ExceptionCheck(env)) {
        (*env)->CallVoidMethod(env, c->callback, c->onCursorBitmap,
                               arr, hotX, hotY, width, height);
    }
    const BOOL ok = !(*env)->ExceptionCheck(env);
    if (!ok) {
        LOGE("Pointer_Set: JNI onCursorBitmap failed for %dx%d cursor", width, height);
        (*env)->ExceptionClear(env);
    }
    (*env)->DeleteLocalRef(env, arr);
    return ok;
}

static BOOL wing_pointer_new(rdpContext* context, rdpPointer* pointer)
{
    if (!pointer)
        return TRUE;
    LOGI("Pointer_New: %ux%u bpp=%u hotspot=%u,%u",
         pointer->width, pointer->height, pointer->xorBpp, pointer->xPos, pointer->yPos);
    return TRUE;
}

static void wing_pointer_free(rdpContext* context, rdpPointer* pointer)
{
}

/* Called both after a new pointer is cached and when a cached pointer is activated. */
static BOOL wing_pointer_set(rdpContext* context, const rdpPointer* pointer)
{
    WingContext* c = (WingContext*)context;
    if (!c || !pointer)
        return TRUE;

    const UINT32 width = pointer->width;
    const UINT32 height = pointer->height;
    if (width == 0 || height == 0 || width > CURSOR_MAX_DIMENSION ||
        height > CURSOR_MAX_DIMENSION) {
        LOGE("Pointer_Set: invalid cursor size %ux%u", width, height);
        return TRUE;
    }

    const size_t dstSize = (size_t)width * (size_t)height * 4u;
    BYTE* rgba = (BYTE*)calloc(1, dstSize);
    if (!rgba) {
        LOGE("Pointer_Set: allocation failed for %ux%u cursor", width, height);
        return TRUE;
    }

    const BOOL converted = freerdp_image_copy_from_pointer_data(
        rgba, PIXEL_FORMAT_RGBA32, width * 4u, 0, 0, width, height,
        pointer->xorMaskData, pointer->lengthXorMask,
        pointer->andMaskData, pointer->lengthAndMask,
        pointer->xorBpp, c->ctx.gdi ? &c->ctx.gdi->palette : NULL);
    if (!converted) {
        LOGE("Pointer_Set: mask conversion failed size=%ux%u bpp=%u xor=%u and=%u",
             width, height, pointer->xorBpp, pointer->lengthXorMask,
             pointer->lengthAndMask);
        free(rgba);
        return TRUE;
    }

    int attached = 0;
    JNIEnv* env = attach_env(c, &attached);
    if (!env) {
        LOGE("Pointer_Set: could not attach to JVM");
        free(rgba);
        return TRUE;
    }

    LOGI("Pointer_Set: displaying %ux%u bpp=%u hotspot=%u,%u",
         width, height, pointer->xorBpp, pointer->xPos, pointer->yPos);
    wing_send_cursor_bitmap(env, c, (jint)pointer->xPos, (jint)pointer->yPos,
                            (jint)width, (jint)height, rgba);
    if (attached)
        (*c->vm)->DetachCurrentThread(c->vm);
    free(rgba);
    return TRUE;
}

static BOOL wing_pointer_set_position(rdpContext* context, UINT32 x, UINT32 y)
{
    WingContext* c = (WingContext*)context;
    JNIEnv* env = NULL;
    int attached = 0;
    if ((*c->vm)->GetEnv(c->vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*c->vm)->AttachCurrentThread(c->vm, &env, NULL) != JNI_OK)
            return TRUE;
        attached = 1;
    }
    if (c->callback && c->onCursorPos) {
        (*env)->CallVoidMethod(env, c->callback, c->onCursorPos, (jint)x, (jint)y);
        if ((*env)->ExceptionCheck(env))
            (*env)->ExceptionClear(env);
    }
    if (attached)
        (*c->vm)->DetachCurrentThread(c->vm);
    return TRUE;
}

static BOOL wing_pointer_set_null(rdpContext* context)
{
    WingContext* c = (WingContext*)context;
    LOGI("Pointer_SetNull: server requested a hidden cursor");
    JNIEnv* env = NULL;
    int attached = 0;
    if ((*c->vm)->GetEnv(c->vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*c->vm)->AttachCurrentThread(c->vm, &env, NULL) != JNI_OK)
            return TRUE;
        attached = 1;
    }
    if (c->callback && c->onCursorHide) {
        (*env)->CallVoidMethod(env, c->callback, c->onCursorHide);
        if ((*env)->ExceptionCheck(env))
            (*env)->ExceptionClear(env);
    }
    if (attached)
        (*c->vm)->DetachCurrentThread(c->vm);
    return TRUE;
}

static BOOL wing_pointer_set_default(rdpContext* context)
{
    WingContext* c = (WingContext*)context;
    LOGI("Pointer_SetDefault: server requested the default pointer; use fallback arrow");
    JNIEnv* env = NULL;
    int attached = 0;
    if ((*c->vm)->GetEnv(c->vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*c->vm)->AttachCurrentThread(c->vm, &env, NULL) != JNI_OK)
            return TRUE;
        attached = 1;
    }
    if (c->callback && c->onCursorDefault) {
        (*env)->CallVoidMethod(env, c->callback, c->onCursorDefault);
        if ((*env)->ExceptionCheck(env))
            (*env)->ExceptionClear(env);
    }
    if (attached)
        (*c->vm)->DetachCurrentThread(c->vm);
    return TRUE;
}

/* ---- FreeRDP コールバック ---- */

static void wing_channel_connected(void* context, ChannelConnectedEventArgs* e);
static void wing_channel_disconnected(void* context, ChannelDisconnectedEventArgs* e);

static BOOL wing_pre_connect(freerdp* instance)
{
    rdpSettings* s = instance->context->settings;
    if (PubSub_SubscribeChannelConnected(instance->context->pubSub,
                                         wing_channel_connected) != CHANNEL_RC_OK ||
        PubSub_SubscribeChannelDisconnected(instance->context->pubSub,
                                            wing_channel_disconnected) != CHANNEL_RC_OK) {
        LOGE("Could not subscribe to FreeRDP channel events");
        return FALSE;
    }
    /* Windows 標準 RDP に対して標準的なセキュリティ層を許可 */
    freerdp_settings_set_bool(s, FreeRDP_NlaSecurity, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_TlsSecurity, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_RdpSecurity, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_AutoLogonEnabled, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_IgnoreCertificate, TRUE);

    WingContext* c = (WingContext*)instance->context;
    /* Enable server audio playback and the RDP Graphics Pipeline. */
    freerdp_settings_set_bool(s, FreeRDP_AudioPlayback, c->audioPlayback ? TRUE : FALSE);
    freerdp_settings_set_bool(s, FreeRDP_SupportGraphicsPipeline, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_GfxH264, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_GfxAVC444, FALSE);
    freerdp_settings_set_bool(s, FreeRDP_RemoteFxCodec, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_NSCodec, FALSE);
    /* Clipboard redirection has no client handler in this app. */
    freerdp_settings_set_bool(s, FreeRDP_RedirectClipboard, FALSE);

    /* Quality presets: 0=auto, 1=balanced, 2=low bandwidth.
     * Keep 32bpp for GFX pipeline compatibility. */
    if (c->quality == 2) {
        freerdp_settings_set_uint32(s, FreeRDP_ConnectionType, CONNECTION_TYPE_BROADBAND_LOW);
        freerdp_settings_set_uint32(s, FreeRDP_ColorDepth, 32);
        freerdp_settings_set_bool(s, FreeRDP_GfxH264, FALSE);
        freerdp_settings_set_bool(s, FreeRDP_RemoteFxCodec, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_CompressionEnabled, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableWallpaper, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableFullWindowDrag, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableMenuAnims, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableThemes, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_AllowFontSmoothing, FALSE);
        freerdp_settings_set_bool(s, FreeRDP_AllowDesktopComposition, FALSE);
    } else if (c->quality == 1) {
        freerdp_settings_set_uint32(s, FreeRDP_ConnectionType, CONNECTION_TYPE_BROADBAND_HIGH);
        freerdp_settings_set_uint32(s, FreeRDP_ColorDepth, 32);
        freerdp_settings_set_bool(s, FreeRDP_CompressionEnabled, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableWallpaper, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableFullWindowDrag, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_DisableMenuAnims, TRUE);
        freerdp_settings_set_bool(s, FreeRDP_AllowFontSmoothing, FALSE);
        freerdp_settings_set_bool(s, FreeRDP_AllowDesktopComposition, FALSE);
    } else if (c->quality == 3) {
        /* Custom preset: individual codec/effect toggles from the settings UI. */
        const int f = c->qualityCustom;
        unsigned conn = (unsigned)((f & CUSTOM_CONNECTION_MASK) >> CUSTOM_CONNECTION_SHIFT);
        if (conn < CONNECTION_TYPE_MODEM || conn > CONNECTION_TYPE_AUTODETECT)
            conn = CONNECTION_TYPE_AUTODETECT;
        const BOOL noEffects = (f & CUSTOM_DISABLE_EFFECTS) ? TRUE : FALSE;
        freerdp_settings_set_uint32(s, FreeRDP_ConnectionType, conn);
        freerdp_settings_set_bool(s, FreeRDP_NetworkAutoDetect,
                                  conn == CONNECTION_TYPE_AUTODETECT ? TRUE : FALSE);
        freerdp_settings_set_uint32(s, FreeRDP_ColorDepth, 32);
        freerdp_settings_set_bool(s, FreeRDP_CompressionEnabled,
                                  (f & CUSTOM_COMPRESSION) ? TRUE : FALSE);
        freerdp_settings_set_bool(s, FreeRDP_GfxH264,
                                  (f & CUSTOM_H264) ? TRUE : FALSE);
        freerdp_settings_set_bool(s, FreeRDP_RemoteFxCodec,
                                  (f & CUSTOM_REMOTEFX) ? TRUE : FALSE);
        freerdp_settings_set_bool(s, FreeRDP_DisableWallpaper, noEffects);
        freerdp_settings_set_bool(s, FreeRDP_DisableFullWindowDrag, noEffects);
        freerdp_settings_set_bool(s, FreeRDP_DisableMenuAnims, noEffects);
        freerdp_settings_set_bool(s, FreeRDP_DisableThemes, noEffects);
        freerdp_settings_set_bool(s, FreeRDP_AllowFontSmoothing,
                                  (f & CUSTOM_FONT_SMOOTHING) ? TRUE : FALSE);
        freerdp_settings_set_bool(s, FreeRDP_AllowDesktopComposition,
                                  (f & CUSTOM_DESKTOP_COMPOSITION) ? TRUE : FALSE);
        LOGI("custom quality: conn=%u compression=%d h264=%d remotefx=%d effects_off=%d",
             conn, (f & CUSTOM_COMPRESSION) ? 1 : 0, (f & CUSTOM_H264) ? 1 : 0,
             (f & CUSTOM_REMOTEFX) ? 1 : 0, noEffects ? 1 : 0);
    } else {
        freerdp_settings_set_uint32(s, FreeRDP_ConnectionType, CONNECTION_TYPE_AUTODETECT);
        freerdp_settings_set_bool(s, FreeRDP_NetworkAutoDetect, TRUE);
        freerdp_settings_set_uint32(s, FreeRDP_ColorDepth, 32);
        freerdp_settings_set_bool(s, FreeRDP_CompressionEnabled, TRUE);
    }

    if (freerdp_client_load_addins(instance->context->channels, s) != TRUE) {
        LOGE("Failed to load FreeRDP client add-ins");
        return FALSE;
    }
    return TRUE;
}

static void wing_channel_connected(void* context, ChannelConnectedEventArgs* e)
{
    WingContext* c = (WingContext*)context;
    if (!c || !e || !c->ctx.gdi)
        return;
    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0) {
        if (!gdi_graphics_pipeline_init(c->ctx.gdi, (RdpgfxClientContext*)e->pInterface))
            LOGE("Could not initialize RDPGFX graphics pipeline");
        else
            LOGI("RDPGFX graphics pipeline initialized");
    }
}

static void wing_channel_disconnected(void* context, ChannelDisconnectedEventArgs* e)
{
    WingContext* c = (WingContext*)context;
    if (!c || !e || !c->ctx.gdi)
        return;
    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0)
        gdi_graphics_pipeline_uninit(c->ctx.gdi, (RdpgfxClientContext*)e->pInterface);
}

/* Windows 標準 RDP は自己署名証明書を使うため、このセッションでは無条件に受け入れる */
static DWORD wing_verify_cert(freerdp* instance, const char* host, UINT16 port,
                              const char* common_name, const char* subject,
                              const char* issuer, const char* fingerprint, DWORD flags)
{
    LOGI("cert: subject=%s issuer=%s fp=%s", subject ? subject : "",
         issuer ? issuer : "", fingerprint ? fingerprint : "");
    return 2;
}

static BOOL wing_authenticate(freerdp* instance, char** username, char** password, char** domain)
{
    rdpSettings* s = instance->context->settings;
    const char* u = freerdp_settings_get_string(s, FreeRDP_Username);
    const char* p = freerdp_settings_get_string(s, FreeRDP_Password);
    const char* d = freerdp_settings_get_string(s, FreeRDP_Domain);
    *username = strdup(u ? u : "");
    *password = strdup(p ? p : "");
    *domain = strdup(d ? d : "");
    return TRUE;
}

static BOOL wing_begin_paint(rdpContext* context)
{
    return TRUE;
}

static BOOL wing_end_paint(rdpContext* context)
{
    WingContext* c = (WingContext*)context;
    rdpGdi* g = context->gdi;
    if (!c->window || !g || !g->primary || !g->primary->hdc)
        return TRUE;

    const UINT32 width = g->width;
    const UINT32 height = g->height;
    const BYTE* src = g->primary_buffer;
    if (!src || width == 0 || height == 0)
        return TRUE;

    if (ANativeWindow_setBuffersGeometry(c->window, (int)width, (int)height,
                                         WINDOW_FORMAT_RGBX_8888) < 0)
        return TRUE;

    ANativeWindow_Buffer buf;
    if (ANativeWindow_lock(c->window, &buf, NULL) != 0)
        return TRUE;

    BYTE* dst = (BYTE*)buf.bits;
    const UINT32 dstStride = (UINT32)buf.stride * 4;
    for (UINT32 y = 0; y < height; y++) {
        memcpy(dst + (size_t)y * dstStride, src + (size_t)y * width * 4,
               (size_t)width * 4);
    }
    ANativeWindow_unlockAndPost(c->window);
    return TRUE;
}

static BOOL wing_post_connect(freerdp* instance)
{
    WingContext* c = (WingContext*)instance->context;
    if (!gdi_init(instance, PIXEL_FORMAT_RGBX32))
        return FALSE;

    instance->update->BeginPaint = wing_begin_paint;
    instance->update->EndPaint = wing_end_paint;

    /* Register after context_new has created graphics; keep FreeRDP's built-in
     * PointerCached handler so it resolves the requested cache index then calls Set. */
    if (!instance->context->graphics || !instance->update->pointer) {
        LOGE("post_connect: pointer graphics/update is unavailable");
        return FALSE;
    }
    {
        rdpPointer p = { 0 };
        p.size = sizeof(rdpPointer);
        p.New = wing_pointer_new;
        p.Free = wing_pointer_free;
        p.Set = wing_pointer_set;
        p.SetPosition = wing_pointer_set_position;
        p.SetNull = wing_pointer_set_null;
        p.SetDefault = wing_pointer_set_default;
        graphics_register_pointer(instance->context->graphics, &p);
        LOGI("post_connect: registered pointer callbacks; FreeRDP cache handler retained");
    }

    rdpSettings* s = instance->context->settings;
    LOGI("post_connect pointer settings: color=%d large=%u cache=%u",
         freerdp_settings_get_bool(s, FreeRDP_ColorPointerFlag),
         freerdp_settings_get_uint32(s, FreeRDP_LargePointerFlag),
         freerdp_settings_get_uint32(s, FreeRDP_PointerCacheSize));
    LOGI("post_connect: desktop %ux%u",
         freerdp_settings_get_uint32(instance->context->settings, FreeRDP_DesktopWidth),
         freerdp_settings_get_uint32(instance->context->settings, FreeRDP_DesktopHeight));
    return TRUE;
}

/* ---- 入力キュー ---- */

static void queue_push(WingContext* c, const InputMsg* m)
{
    pthread_mutex_lock(&c->qlock);
    if (c->qcount < QUEUE_CAP) {
        int tail = (c->qhead + c->qcount) % QUEUE_CAP;
        c->queue[tail] = *m;
        c->qcount++;
    } else {
        /* 満杯時は最古を捨てて最新を優先（マウス移動の追従性） */
        c->qhead = (c->qhead + 1) % QUEUE_CAP;
        int tail = (c->qhead + QUEUE_CAP - 1) % QUEUE_CAP;
        c->queue[tail] = *m;
    }
    pthread_mutex_unlock(&c->qlock);
}

static UINT16 wheel_event_flags(UINT16 axis_flag, int delta)
{
    /* MS-RDPBCGR carries the signed wheel delta in a 9-bit two's-complement field. */
    if (delta > 255) delta = 255;
    if (delta < -256) delta = -256;
    return (UINT16)(axis_flag | ((UINT16)delta & WheelRotationMask));
}

static void drain_queue(WingContext* c)
{
    freerdp* instance = c->ctx.instance;
    rdpInput* input = instance->input;
    for (;;) {
        pthread_mutex_lock(&c->qlock);
        if (c->qcount == 0) {
            pthread_mutex_unlock(&c->qlock);
            return;
        }
        InputMsg m = c->queue[c->qhead];
        c->qhead = (c->qhead + 1) % QUEUE_CAP;
        c->qcount--;
        pthread_mutex_unlock(&c->qlock);

        switch (m.type) {
        case MSG_KEY: {
            UINT16 flags = (m.flags & 1) ? KBD_FLAGS_DOWN : KBD_FLAGS_RELEASE;
            if (m.flags & 2)
                flags |= KBD_FLAGS_EXTENDED;
            freerdp_input_send_keyboard_event(input, flags, m.a);
            break;
        }
        case MSG_UNICODE: {
            UINT16 flags = (m.flags & 1) ? KBD_FLAGS_DOWN : KBD_FLAGS_RELEASE;
            freerdp_input_send_unicode_keyboard_event(input, flags, m.a);
            break;
        }
        case MSG_MOVE:
            c->lastX = (UINT16)m.a;
            c->lastY = (UINT16)m.b;
            freerdp_input_send_mouse_event(input, PTR_FLAGS_MOVE,
                                           (UINT16)m.a, (UINT16)m.b);
            break;
        case MSG_WHEEL: {
            int dx = (INT16)m.a;
            int dy = (INT16)m.b;
            if (dy != 0) {
                UINT16 flags = wheel_event_flags(PTR_FLAGS_WHEEL, dy);
                freerdp_input_send_mouse_event(input, flags, 0, 0);
            }
            if (dx != 0) {
                UINT16 flags = wheel_event_flags(PTR_FLAGS_HWHEEL, dx);
                freerdp_input_send_mouse_event(input, flags, 0, 0);
            }
            break;
        }
        case MSG_BTN: {
            UINT16 flags = (m.a == 1) ? PTR_FLAGS_BUTTON1 : PTR_FLAGS_BUTTON2;
            if (m.flags & 1)
                flags |= PTR_FLAGS_DOWN;
            /* ボタンイベントにも現在のカーソル位置を添える（環境依存の位置リセット回避） */
            freerdp_input_send_mouse_event(input, flags, c->lastX, c->lastY);
            break;
        }
        }
    }
}

/* ---- セッションスレッド ---- */

static void destroy_session(WingContext* c, JNIEnv* env)
{
    /* 先に g_session を NULL 化して UI スレッドからの入力経路を遮断。
     * free(c) はしない: context の解放は freerdp_context_free が行う。 */
    pthread_mutex_lock(&g_session_lock);
    if (g_session == c)
        g_session = NULL;
    pthread_mutex_unlock(&g_session_lock);

    if (c->window) {
        ANativeWindow_release(c->window);
        c->window = NULL;
    }
    if (c->callback && env) {
        (*env)->DeleteGlobalRef(env, c->callback);
        c->callback = NULL;
    }
    pthread_mutex_destroy(&c->qlock);
}

static void* session_thread(void* arg)
{
    WingContext* c = (WingContext*)arg;
    freerdp* instance = c->ctx.instance;
    JNIEnv* env = NULL;
    int attached = 0;
    char reason[128] = "disconnected";

    if ((*c->vm)->AttachCurrentThread(c->vm, &env, NULL) == JNI_OK)
        attached = 1;

    LOGI("connecting to session...");
    if (freerdp_connect(instance)) {
        c->running = 1;
        notify_connected(c);
        while (c->running) {
            if (!freerdp_check_event_handles(&c->ctx)) {
                snprintf(reason, sizeof(reason), "connection error");
                LOGE("freerdp_check_event_handles failed");
                break;
            }
            drain_queue(c);
        }
        freerdp_disconnect(instance);
    } else {
        UINT32 err = freerdp_get_last_error(&c->ctx);
        snprintf(reason, sizeof(reason), "connect failed (error=0x%08X)", err);
        LOGE("freerdp_connect failed: 0x%08X", err);
    }

    notify_disconnected(c, reason);

    destroy_session(c, env);
    freerdp_context_free(instance);
    freerdp_free(instance);
    c->alive = 0;
    if (attached)
        (*c->vm)->DetachCurrentThread(c->vm);
    return NULL;
}

/* ---- JNI ---- */

JNIEXPORT jint JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeConnect(JNIEnv* env, jobject thiz, jobject surface,
                                                   jstring host, jint port, jstring username,
                                                   jstring password, jstring domain,
                                                   jint width, jint height, jstring dataDir,
                                                   jint quality, jint qualityCustom,
                                                   jboolean audioPlayback)
{
    /* FreeRDP の settings_new は HOME / XDG_* 環境変数を要求する。
     * Android アプリプロセスにはこれらが無いため、アプリの filesDir を設定する。 */
    if (dataDir) {
        const char* dd = (*env)->GetStringUTFChars(env, dataDir, NULL);
        if (dd) {
            if (!getenv("HOME"))
                setenv("HOME", dd, 1);
            char buf[512];
            snprintf(buf, sizeof(buf), "%s/.config", dd);
            if (!getenv("XDG_CONFIG_HOME"))
                setenv("XDG_CONFIG_HOME", buf, 1);
            snprintf(buf, sizeof(buf), "%s/.local/share", dd);
            if (!getenv("XDG_DATA_HOME"))
                setenv("XDG_DATA_HOME", buf, 1);
            snprintf(buf, sizeof(buf), "%s/.cache", dd);
            if (!getenv("XDG_CACHE_HOME"))
                setenv("XDG_CACHE_HOME", buf, 1);
            (*env)->ReleaseStringUTFChars(env, dataDir, dd);
        }
    }

    wing_init_wlog(); /* FreeRDP 内部ログを logcat に転送 */

    pthread_mutex_lock(&g_session_lock);
    WingContext* old = g_session;
    if (old) {
        old->running = 0;
        pthread_mutex_unlock(&g_session_lock);
        /* 旧セッションの終了を待つ（最大 3 秒） */
        for (int i = 0; i < 60 && old->alive; i++)
            usleep(50000);
        pthread_mutex_lock(&g_session_lock);
        if (g_session == old) {
            /* スレッドが終わらなかった場合は諦めて上書き */
            g_session = NULL;
            old->alive = 0;
        }
        pthread_mutex_unlock(&g_session_lock);
    }
    pthread_mutex_unlock(&g_session_lock);

    freerdp* instance = freerdp_new();
    if (!instance) {
        LOGE("nativeConnect: freerdp_new failed");
        return -1;
    }
    instance->ContextSize = sizeof(WingContext);
    instance->PreConnect = wing_pre_connect;
    instance->PostConnect = wing_post_connect;
    instance->Authenticate = wing_authenticate;
    instance->VerifyCertificateEx = wing_verify_cert;

    if (!freerdp_context_new(instance)) {
        LOGE("nativeConnect: freerdp_context_new failed");
        freerdp_free(instance);
        return -1;
    }

    /* Configure pointer capabilities after context_new. PointerCacheSize defaults are
     * read when pointer_cache_new runs during context_new, so leave it unchanged. */
    rdpSettings* pointerSettings = instance->context->settings;
    if (!pointerSettings ||
        !freerdp_settings_set_bool(pointerSettings, FreeRDP_ColorPointerFlag, TRUE) ||
        !freerdp_settings_set_uint32(pointerSettings, FreeRDP_LargePointerFlag, 1)) {
        LOGE("nativeConnect: failed to configure pointer capabilities");
        freerdp_context_free(instance);
        freerdp_free(instance);
        return -1;
    }
    rdpPointerCache* pointerCache = instance->context->cache
        ? instance->context->cache->pointer : NULL;
    LOGI("pointer capabilities requested: color=1 large=1 cache=%u",
         pointerCache ? pointerCache->cacheSize : 0);

    if (freerdp_register_addin_provider(freerdp_channels_load_static_addin_entry, 0) !=
        CHANNEL_RC_OK) {
        LOGE("nativeConnect: could not register static channel provider");
        freerdp_context_free(instance);
        freerdp_free(instance);
        return -1;
    }

    /* freerdp_context_new が確保した context を WingContext として使う
     * （別途 calloc すると FreeRDP 内部の context と乖離して壊れる） */
    WingContext* c = (WingContext*)instance->context;
    pthread_mutex_init(&c->qlock, NULL);

    if ((*env)->GetJavaVM(env, &c->vm) != JNI_OK) {
        LOGE("nativeConnect: GetJavaVM failed");
        goto fail;
    }

    c->callback = (*env)->NewGlobalRef(env, thiz);
    if (!c->callback) {
        LOGE("nativeConnect: NewGlobalRef failed");
        goto fail;
    }

    jclass cls = (*env)->GetObjectClass(env, thiz);
    c->onConnected = (*env)->GetMethodID(env, cls, "onConnected", "()V");
    c->onDisconnected = (*env)->GetMethodID(env, cls, "onDisconnected",
                                            "(Ljava/lang/String;)V");
    c->onCursorBitmap = (*env)->GetMethodID(env, cls, "onCursorBitmap",
                                            "([BIIII)V");
    c->onCursorPos = (*env)->GetMethodID(env, cls, "onCursorPos", "(II)V");
    c->onCursorHide = (*env)->GetMethodID(env, cls, "onCursorHide", "()V");
    c->onCursorDefault = (*env)->GetMethodID(env, cls, "onCursorDefault", "()V");
    (*env)->DeleteLocalRef(env, cls);
    if (!c->onConnected || !c->onDisconnected || !c->onCursorBitmap ||
        !c->onCursorPos || !c->onCursorHide || !c->onCursorDefault) {
        LOGE("nativeConnect: GetMethodID failed for session/cursor callback");
        goto fail;
    }

    c->window = ANativeWindow_fromSurface(env, surface);
    if (!c->window) {
        LOGE("nativeConnect: ANativeWindow_fromSurface failed");
        goto fail;
    }

    c->quality = (int)quality;
    c->qualityCustom = (int)qualityCustom;
    c->audioPlayback = audioPlayback ? TRUE : FALSE;

    rdpSettings* s = instance->context->settings;
    {
        const char* jh = (*env)->GetStringUTFChars(env, host, NULL);
        const char* ju = (*env)->GetStringUTFChars(env, username, NULL);
        const char* jp = (*env)->GetStringUTFChars(env, password, NULL);
        const char* jd = domain ? (*env)->GetStringUTFChars(env, domain, NULL) : NULL;
        freerdp_settings_set_string(s, FreeRDP_ServerHostname, jh);
        freerdp_settings_set_uint32(s, FreeRDP_ServerPort, (UINT32)port);
        freerdp_settings_set_string(s, FreeRDP_Username, ju);
        freerdp_settings_set_string(s, FreeRDP_Password, jp);
        freerdp_settings_set_string(s, FreeRDP_Domain, jd ? jd : "");
        freerdp_settings_set_uint32(s, FreeRDP_DesktopWidth, (UINT32)width);
        freerdp_settings_set_uint32(s, FreeRDP_DesktopHeight, (UINT32)height);
        freerdp_settings_set_uint32(s, FreeRDP_ColorDepth, 32);
        freerdp_settings_set_bool(s, FreeRDP_SoftwareGdi, TRUE);
        (*env)->ReleaseStringUTFChars(env, host, jh);
        (*env)->ReleaseStringUTFChars(env, username, ju);
        (*env)->ReleaseStringUTFChars(env, password, jp);
        if (jd) (*env)->ReleaseStringUTFChars(env, domain, jd);
    }

    c->alive = 1;
    c->running = 0;

    pthread_mutex_lock(&g_session_lock);
    g_session = c;
    pthread_mutex_unlock(&g_session_lock);

    pthread_t tid;
    if (pthread_create(&tid, NULL, session_thread, c) != 0) {
        LOGE("pthread_create failed");
        destroy_session(c, env);
        freerdp_context_free(instance);
        freerdp_free(instance);
        return -2;
    }
    pthread_detach(tid);
    return 0;

fail:
    destroy_session(c, env);
    freerdp_context_free(instance);
    freerdp_free(instance);
    return -1;
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeDisconnect(JNIEnv* env, jclass clazz)
{
    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    pthread_mutex_unlock(&g_session_lock);
    if (c)
        c->running = 0;
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeKey(JNIEnv* env, jobject thiz, jint scancode,
                                               jboolean down, jboolean ext)
{
    /* lock 保持のまま push（セッション解放と競合した UAF を回避） */
    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c && c->running) {
        InputMsg m;
        m.type = MSG_KEY;
        m.flags = (UINT8)((down ? 1 : 0) | (ext ? 2 : 0));
        m.a = (UINT16)scancode;
        m.b = 0;
        queue_push(c, &m);
    }
    pthread_mutex_unlock(&g_session_lock);
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeUnicodeKey(JNIEnv* env, jobject thiz, jint codePoint)
{
    /* RDP Unicode keyboard events carry one UTF-16 code unit. Current virtual keys are BMP. */
    if (codePoint < 0 || codePoint > 0xFFFF)
        return;

    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c && c->running) {
        InputMsg m;
        m.type = MSG_UNICODE;
        m.flags = 1;
        m.a = (UINT16)codePoint;
        m.b = 0;
        queue_push(c, &m);
        m.flags = 0;
        queue_push(c, &m);
    }
    pthread_mutex_unlock(&g_session_lock);
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeMouseMove(JNIEnv* env, jobject thiz, jint x, jint y)
{
    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c && c->running) {
        InputMsg m;
        m.type = MSG_MOVE;
        m.flags = 0;
        m.a = (UINT16)(x & 0xFFFF);
        m.b = (UINT16)(y & 0xFFFF);
        queue_push(c, &m);
    }
    pthread_mutex_unlock(&g_session_lock);
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeWheel(JNIEnv* env, jobject thiz, jint dx, jint dy)
{
    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c && c->running) {
        InputMsg m;
        m.type = MSG_WHEEL;
        m.flags = 0;
        m.a = (UINT16)(dx & 0xFFFF);
        m.b = (UINT16)(dy & 0xFFFF);
        queue_push(c, &m);
    }
    pthread_mutex_unlock(&g_session_lock);
}

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeButton(JNIEnv* env, jobject thiz, jint btn,
                                                  jboolean down)
{
    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c && c->running) {
        InputMsg m;
        m.type = MSG_BTN;
        m.flags = (UINT8)(down ? 1 : 0);
        m.a = (UINT16)btn;
        m.b = 0;
        queue_push(c, &m);
    }
    pthread_mutex_unlock(&g_session_lock);
}
