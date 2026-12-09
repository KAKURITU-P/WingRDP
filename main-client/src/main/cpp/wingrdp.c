/*
 * WingRDP native 層: FreeRDP 3.x を JNI 経由で薄くラップする。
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
#include <freerdp/client.h>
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
#include <freerdp/client/cliprdr.h>
#include <freerdp/pointer.h>
#include <freerdp/codec/color.h>
#include <winpr/crt.h>
#include <winpr/wlog.h>
#include <winpr/collections.h>
#include <winpr/synch.h>
#include <winpr/sysinfo.h>
#include <winpr/user.h>
#include <winpr/string.h>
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
    jmethodID onRemoteClipboard;
    int quality;
    int qualityCustom;
    BOOL audioPlayback;
    int audioQuality; /* 0=standard, 1=low bandwidth (rdpsnd quality:medium) */
    BOOL rdpUdp; /* RDP-UDP reliable multitransport; TCP fallback remains active. */
    volatile int running;
    volatile int alive;
    pthread_mutex_t qlock;
    InputMsg queue[QUEUE_CAP];
    volatile int qcount;
    int qhead;
    UINT16 lastX; /* 直近のカーソル位置（クリック時に位置情報として送る） */
    UINT16 lastY;
    /* Clipboard redirection (text only). */
    CliprdrClientContext* cliprdr;
    BOOL cliprdrReady;
    UINT32 requestedFormatId;
    CLIPRDR_FORMAT* serverFormats;
    UINT32 numServerFormats;
    pthread_mutex_t clipboardLock;
    WCHAR* localClipboard;
    size_t localClipboardLength;
    BOOL clipboardDirty;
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

/* UTF-16LE (JNI jchar compatible) を Java のクリップボードへ渡す。 */
static void notify_remote_clipboard(WingContext* c, const WCHAR* text, size_t length) {
    if (!text || length == 0) return;
    int attached = 0;
    JNIEnv* env = attach_env(c, &attached);
    if (!env || !c->callback || !c->onRemoteClipboard) return;
    jstring jtext = (*env)->NewString(env, (const jchar*)text, (jsize)length);
    if (jtext) {
        (*env)->CallVoidMethod(env, c->callback, c->onRemoteClipboard, jtext);
        (*env)->DeleteLocalRef(env, jtext);
    }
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
    /* WLog_CallbackAppender_Set copies this struct by value. */
    wLogCallbacks cb;
    ZeroMemory(&cb, sizeof(cb));
    cb.message = wing_wlog_msg;
    WLog_ConfigureAppender(appender, "callbacks", (void*)&cb);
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
static BOOL wing_pointer_set(rdpContext* context, rdpPointer* pointer)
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

/* ---- Clipboard redirection (text only) ---- */

static UINT wing_cliprdr_send_client_capabilities(CliprdrClientContext* cliprdr)
{
    if (!cliprdr || !cliprdr->ClientCapabilities)
        return ERROR_INVALID_PARAMETER;
    CLIPRDR_CAPABILITIES capabilities;
    CLIPRDR_GENERAL_CAPABILITY_SET generalCapabilitySet;
    ZeroMemory(&capabilities, sizeof(capabilities));
    ZeroMemory(&generalCapabilitySet, sizeof(generalCapabilitySet));
    capabilities.cCapabilitiesSets = 1;
    capabilities.capabilitySets = (CLIPRDR_CAPABILITY_SET*)&generalCapabilitySet;
    generalCapabilitySet.capabilitySetType = CB_CAPSTYPE_GENERAL;
    generalCapabilitySet.capabilitySetLength = CB_CAPSTYPE_GENERAL_LEN;
    generalCapabilitySet.version = CB_CAPS_VERSION_2;
    generalCapabilitySet.generalFlags = CB_USE_LONG_FORMAT_NAMES;
    return cliprdr->ClientCapabilities(cliprdr, &capabilities);
}

static UINT wing_cliprdr_send_client_format_list(CliprdrClientContext* cliprdr)
{
    if (!cliprdr || !cliprdr->ClientFormatList)
        return ERROR_INVALID_PARAMETER;
    CLIPRDR_FORMAT format;
    CLIPRDR_FORMAT_LIST formatList;
    ZeroMemory(&format, sizeof(format));
    ZeroMemory(&formatList, sizeof(formatList));
    format.formatId = CF_UNICODETEXT;
    format.formatName = NULL;
    formatList.common.msgType = CB_FORMAT_LIST;
    formatList.common.msgFlags = 0;
    formatList.numFormats = 1;
    formatList.formats = &format;
    return cliprdr->ClientFormatList(cliprdr, &formatList);
}

static UINT wing_cliprdr_send_client_format_data_request(CliprdrClientContext* cliprdr,
                                                         WingContext* c, UINT32 formatId)
{
    if (!cliprdr || !c || !cliprdr->ClientFormatDataRequest)
        return ERROR_INVALID_PARAMETER;
    CLIPRDR_FORMAT_DATA_REQUEST request;
    ZeroMemory(&request, sizeof(request));
    request.common.msgType = CB_FORMAT_DATA_REQUEST;
    request.common.msgFlags = 0;
    request.requestedFormatId = formatId;
    c->requestedFormatId = formatId;
    return cliprdr->ClientFormatDataRequest(cliprdr, &request);
}

static UINT wing_cliprdr_monitor_ready(CliprdrClientContext* cliprdr,
                                       const CLIPRDR_MONITOR_READY* monitorReady)
{
    (void)monitorReady;
    WingContext* c = cliprdr ? (WingContext*)cliprdr->custom : NULL;
    if (!c)
        return ERROR_INVALID_PARAMETER;
    UINT rc = wing_cliprdr_send_client_capabilities(cliprdr);
    if (rc != CHANNEL_RC_OK)
        return rc;
    c->cliprdrReady = TRUE;
    return wing_cliprdr_send_client_format_list(cliprdr);
}

static UINT wing_cliprdr_server_capabilities(CliprdrClientContext* cliprdr,
                                             const CLIPRDR_CAPABILITIES* capabilities)
{
    (void)cliprdr;
    (void)capabilities;
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_format_list(CliprdrClientContext* cliprdr,
                                            const CLIPRDR_FORMAT_LIST* formatList)
{
    WingContext* c = cliprdr ? (WingContext*)cliprdr->custom : NULL;
    if (!c)
        return ERROR_INVALID_PARAMETER;

    free(c->serverFormats);
    c->serverFormats = NULL;
    c->numServerFormats = 0;

    if (!formatList || formatList->numFormats == 0)
        return CHANNEL_RC_OK;

    c->serverFormats = (CLIPRDR_FORMAT*)calloc(formatList->numFormats,
                                               sizeof(CLIPRDR_FORMAT));
    if (!c->serverFormats)
        return CHANNEL_RC_NO_MEMORY;
    c->numServerFormats = formatList->numFormats;

    BOOL hasUnicode = FALSE;
    BOOL hasText = FALSE;
    for (UINT32 i = 0; i < formatList->numFormats; i++) {
        const UINT32 id = formatList->formats[i].formatId;
        c->serverFormats[i].formatId = id;
        c->serverFormats[i].formatName = NULL;
        if (id == CF_UNICODETEXT)
            hasUnicode = TRUE;
        else if (id == CF_TEXT)
            hasText = TRUE;
    }

    if (hasUnicode)
        return wing_cliprdr_send_client_format_data_request(cliprdr, c, CF_UNICODETEXT);
    if (hasText)
        return wing_cliprdr_send_client_format_data_request(cliprdr, c, CF_TEXT);
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_format_list_response(
    CliprdrClientContext* cliprdr, const CLIPRDR_FORMAT_LIST_RESPONSE* formatListResponse)
{
    (void)cliprdr;
    (void)formatListResponse;
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_lock_clipboard_data(
    CliprdrClientContext* cliprdr, const CLIPRDR_LOCK_CLIPBOARD_DATA* lockClipboardData)
{
    (void)cliprdr;
    (void)lockClipboardData;
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_unlock_clipboard_data(
    CliprdrClientContext* cliprdr, const CLIPRDR_UNLOCK_CLIPBOARD_DATA* unlockClipboardData)
{
    (void)cliprdr;
    (void)unlockClipboardData;
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_format_data_request(
    CliprdrClientContext* cliprdr, const CLIPRDR_FORMAT_DATA_REQUEST* formatDataRequest)
{
    WingContext* c = cliprdr ? (WingContext*)cliprdr->custom : NULL;
    if (!c || !formatDataRequest || !cliprdr->ClientFormatDataResponse)
        return ERROR_INVALID_PARAMETER;

    WCHAR* local = NULL;
    size_t localLength = 0;
    pthread_mutex_lock(&c->clipboardLock);
    if (c->localClipboard && c->localClipboardLength > 0) {
        localLength = c->localClipboardLength;
        local = (WCHAR*)malloc((localLength + 1) * sizeof(WCHAR));
        if (local) {
            memcpy(local, c->localClipboard, localLength * sizeof(WCHAR));
            local[localLength] = 0;
        }
    }
    pthread_mutex_unlock(&c->clipboardLock);

    CLIPRDR_FORMAT_DATA_RESPONSE response;
    ZeroMemory(&response, sizeof(response));
    response.common.msgType = CB_FORMAT_DATA_RESPONSE;
    response.common.msgFlags = CB_RESPONSE_FAIL;
    response.common.dataLen = 0;
    response.requestedFormatData = NULL;

    BYTE* data = NULL;
    if (local) {
        const UINT32 formatId = formatDataRequest->requestedFormatId;
        if (formatId == CF_UNICODETEXT) {
            data = (BYTE*)calloc(localLength + 1, sizeof(WCHAR));
            if (data) {
                memcpy(data, local, localLength * sizeof(WCHAR));
                response.common.msgFlags = CB_RESPONSE_OK;
                response.common.dataLen = (UINT32)((localLength + 1) * sizeof(WCHAR));
                response.requestedFormatData = data;
            }
        } else if (formatId == CF_TEXT) {
            size_t utf8Length = 0;
            data = (BYTE*)ConvertWCharNToUtf8Alloc(local, localLength, &utf8Length);
            if (data) {
                response.common.msgFlags = CB_RESPONSE_OK;
                response.common.dataLen = (UINT32)(utf8Length + 1);
                response.requestedFormatData = data;
            }
        }
        free(local);
    }

    UINT rc = cliprdr->ClientFormatDataResponse(cliprdr, &response);
    free(data);
    return rc;
}

static UINT wing_cliprdr_server_format_data_response(
    CliprdrClientContext* cliprdr, const CLIPRDR_FORMAT_DATA_RESPONSE* formatDataResponse)
{
    WingContext* c = cliprdr ? (WingContext*)cliprdr->custom : NULL;
    if (!c || !formatDataResponse)
        return ERROR_INVALID_PARAMETER;
    if (!(formatDataResponse->common.msgFlags & CB_RESPONSE_OK))
        return CHANNEL_RC_OK;
    const BYTE* data = formatDataResponse->requestedFormatData;
    const UINT32 dataLen = formatDataResponse->common.dataLen;
    if (!data || dataLen == 0)
        return CHANNEL_RC_OK;

    if (c->requestedFormatId == CF_UNICODETEXT) {
        size_t wideLength = dataLen / sizeof(WCHAR);
        const WCHAR* wide = (const WCHAR*)data;
        while (wideLength > 0 && wide[wideLength - 1] == 0)
            wideLength--;
        notify_remote_clipboard(c, wide, wideLength);
    } else if (c->requestedFormatId == CF_TEXT) {
        size_t length = dataLen;
        while (length > 0 && data[length - 1] == 0)
            length--;
        size_t wideLength = 0;
        WCHAR* wide = ConvertUtf8NToWCharAlloc((const char*)data, length, &wideLength);
        if (wide) {
            notify_remote_clipboard(c, wide, wideLength);
            free(wide);
        }
    }
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_file_contents_request(
    CliprdrClientContext* cliprdr, const CLIPRDR_FILE_CONTENTS_REQUEST* fileContentsRequest)
{
    (void)cliprdr;
    (void)fileContentsRequest;
    return CHANNEL_RC_OK;
}

static UINT wing_cliprdr_server_file_contents_response(
    CliprdrClientContext* cliprdr, const CLIPRDR_FILE_CONTENTS_RESPONSE* fileContentsResponse)
{
    (void)cliprdr;
    (void)fileContentsResponse;
    return CHANNEL_RC_OK;
}

static BOOL wing_cliprdr_init(WingContext* c, CliprdrClientContext* cliprdr)
{
    if (!c || !cliprdr)
        return FALSE;
    cliprdr->custom = c;
    cliprdr->MonitorReady = wing_cliprdr_monitor_ready;
    cliprdr->ServerCapabilities = wing_cliprdr_server_capabilities;
    cliprdr->ServerFormatList = wing_cliprdr_server_format_list;
    cliprdr->ServerFormatListResponse = wing_cliprdr_server_format_list_response;
    cliprdr->ServerLockClipboardData = wing_cliprdr_server_lock_clipboard_data;
    cliprdr->ServerUnlockClipboardData = wing_cliprdr_server_unlock_clipboard_data;
    cliprdr->ServerFormatDataRequest = wing_cliprdr_server_format_data_request;
    cliprdr->ServerFormatDataResponse = wing_cliprdr_server_format_data_response;
    cliprdr->ServerFileContentsRequest = wing_cliprdr_server_file_contents_request;
    cliprdr->ServerFileContentsResponse = wing_cliprdr_server_file_contents_response;
    c->cliprdr = cliprdr;
    c->cliprdrReady = FALSE;
    LOGI("cliprdr channel initialized");
    return TRUE;
}

static void wing_cliprdr_uninit(WingContext* c, CliprdrClientContext* cliprdr)
{
    if (!cliprdr)
        return;
    cliprdr->custom = NULL;
    if (c && c->cliprdr == cliprdr) {
        c->cliprdr = NULL;
        c->cliprdrReady = FALSE;
    }
    if (c) {
        free(c->serverFormats);
        c->serverFormats = NULL;
        c->numServerFormats = 0;
    }
    LOGI("cliprdr channel disconnected");
}

/* UI スレッドから更新されたローカルクリップボードをリモートへ通知する。
 * チャネル送信はセッションスレッド（この関数の呼び出し元）で行う。 */
static void wing_process_clipboard(WingContext* c)
{
    if (!c->cliprdr || !c->cliprdrReady)
        return;
    pthread_mutex_lock(&c->clipboardLock);
    const BOOL dirty = c->clipboardDirty;
    c->clipboardDirty = FALSE;
    pthread_mutex_unlock(&c->clipboardLock);
    if (dirty)
        wing_cliprdr_send_client_format_list(c->cliprdr);
}

static void wing_channel_connected(void* context, const ChannelConnectedEventArgs* e);
static void wing_channel_disconnected(void* context, const ChannelDisconnectedEventArgs* e);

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
    /* RDP-UDP (FreeRDP multitransport): reliable UDP + Soft-Sync, TCP fallback remains.
     * Matches FreeRDP3 /multitransport:udp when enabled; fully disabled otherwise. */
    const BOOL rdpUdp = c->rdpUdp ? TRUE : FALSE;
    freerdp_settings_set_bool(s, FreeRDP_SupportMultitransport, rdpUdp);
    freerdp_settings_set_bool(s, FreeRDP_SupportMultitransportUdp, rdpUdp);
    freerdp_settings_set_uint32(
        s, FreeRDP_MultitransportFlags,
        rdpUdp ? (TRANSPORT_TYPE_UDP_FECR | SOFTSYNC_TCP_TO_UDP) : 0);
    freerdp_settings_set_bool(s, FreeRDP_SupportGraphicsPipeline, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_GfxH264, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_GfxAVC444, FALSE);
    freerdp_settings_set_bool(s, FreeRDP_RemoteFxCodec, TRUE);
    freerdp_settings_set_bool(s, FreeRDP_NSCodec, FALSE);
    /* Clipboard redirection (text only) is handled by the cliprdr callbacks below. */
    freerdp_settings_set_bool(s, FreeRDP_RedirectClipboard, TRUE);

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

    /* FreeRDP3 ships an OpenSL ES backend. v1.3.8 uses this backend with
     * FreeRDP2; pin it explicitly instead of letting FreeRDP3 prefer AAudio.
     * Register rdpsnd ourselves so load_addins does not add another rdpsnd
     * registration. Low-bandwidth audio adds only a medium quality-mode hint;
     * no audio format fields are pinned, which would disable playback on hosts
     * that do not offer a matching format. */
    if (c->audioPlayback) {
        const char* const rdpsndArgs[] = { "rdpsnd", "sys:opensles", "quality:medium" };
        const size_t rdpsndArgc = (c->audioQuality == 1) ? 3 : 2;
        if (!freerdp_client_add_static_channel(s, rdpsndArgc, rdpsndArgs) ||
            !freerdp_client_add_dynamic_channel(s, rdpsndArgc, rdpsndArgs))
            LOGE("failed to register rdpsnd OpenSL ES options");
        else
            LOGI("rdpsnd OpenSL ES requested%s", (c->audioQuality == 1) ? " (quality:medium)" : "");
    }

    if (freerdp_client_load_addins(instance->context->channels, s) != TRUE) {
        LOGE("Failed to load FreeRDP client add-ins");
        return FALSE;
    }
    return TRUE;
}

static void wing_channel_connected(void* context, const ChannelConnectedEventArgs* e)
{
    WingContext* c = (WingContext*)context;
    if (!c || !e)
        return;
    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0) {
        if (!c->ctx.gdi) {
            LOGE("RDPGFX connected before GDI was available");
            return;
        }
        if (!gdi_graphics_pipeline_init(c->ctx.gdi, (RdpgfxClientContext*)e->pInterface))
            LOGE("Could not initialize RDPGFX graphics pipeline");
        else
            LOGI("RDPGFX graphics pipeline initialized");
    } else if (strcmp(e->name, CLIPRDR_SVC_CHANNEL_NAME) == 0) {
        if (!wing_cliprdr_init(c, (CliprdrClientContext*)e->pInterface))
            LOGE("Could not initialize clipboard redirection");
    }
}

static void wing_channel_disconnected(void* context, const ChannelDisconnectedEventArgs* e)
{
    WingContext* c = (WingContext*)context;
    if (!c || !e)
        return;
    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0) {
        if (c->ctx.gdi)
            gdi_graphics_pipeline_uninit(c->ctx.gdi, (RdpgfxClientContext*)e->pInterface);
    } else if (strcmp(e->name, CLIPRDR_SVC_CHANNEL_NAME) == 0) {
        wing_cliprdr_uninit(c, (CliprdrClientContext*)e->pInterface);
    }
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

    const UINT32 srcStride = g->stride ? g->stride : width * 4u;
    BYTE* dst = (BYTE*)buf.bits;
    const UINT32 dstStride = (UINT32)buf.stride * 4;
    for (UINT32 y = 0; y < height; y++) {
        memcpy(dst + (size_t)y * dstStride, src + (size_t)y * srcStride,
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

    instance->context->update->BeginPaint = wing_begin_paint;
    instance->context->update->EndPaint = wing_end_paint;

    /* Register after context_new has created graphics; keep FreeRDP's built-in
     * PointerCached handler so it resolves the requested cache index then calls Set. */
    if (!instance->context->graphics || !instance->context->update->pointer) {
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
    LOGI("post_connect pointer settings: color=1 large=%u cache=%u",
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
    rdpInput* input = instance->context->input;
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
    free(c->serverFormats);
    c->serverFormats = NULL;
    free(c->localClipboard);
    c->localClipboard = NULL;
    c->cliprdr = NULL;
    pthread_mutex_destroy(&c->clipboardLock);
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
            wing_process_clipboard(c);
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

/* FreeRDP3 expects the client to provide a DesktopResize callback; without it
 * gdi_ResetGraphics asserts when RDPGFX sends a Reset Graphics PDU. */
static BOOL wing_desktop_resize(rdpContext* context)
{
    if (!context || !context->settings || !context->gdi)
        return FALSE;
    const UINT32 width = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth);
    const UINT32 height = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight);
    if (!gdi_resize(context->gdi, width, height))
        return FALSE;
    LOGI("desktop resized: %ux%u", width, height);
    return TRUE;
}

/* ---- JNI ---- */

JNIEXPORT jint JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeConnect(JNIEnv* env, jobject thiz, jobject surface,
                                                   jstring host, jint port, jstring username,
                                                   jstring password, jstring domain,
                                                   jint width, jint height, jstring dataDir,
                                                   jint quality, jint qualityCustom,
                                                   jboolean audioPlayback, jint audioQuality,
                                                   jboolean rdpUdpEnabled)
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

    /* FreeRDP3 rebuilds the channel manager after PreConnect and invokes
     * instance->LoadChannels. freerdp_context_new (core) leaves it unset, so all
     * channels registered in PreConnect would be discarded. */
    instance->LoadChannels = freerdp_client_load_channels;
    instance->context->update->DesktopResize = wing_desktop_resize;

    /* Configure pointer capabilities after context_new. PointerCacheSize defaults are
     * read when pointer_cache_new runs during context_new, so leave it unchanged. */
    rdpSettings* pointerSettings = instance->context->settings;
    if (!pointerSettings ||
        !freerdp_settings_set_uint32(pointerSettings, FreeRDP_LargePointerFlag, 1)) {
        LOGE("nativeConnect: failed to configure pointer capabilities");
        freerdp_context_free(instance);
        freerdp_free(instance);
        return -1;
    }
    LOGI("pointer capabilities requested: color=1 large=1 cache=%u",
         freerdp_settings_get_uint32(pointerSettings, FreeRDP_PointerCacheSize));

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
    pthread_mutex_init(&c->clipboardLock, NULL);
    c->cliprdr = NULL;
    c->cliprdrReady = FALSE;
    c->requestedFormatId = 0;
    c->serverFormats = NULL;
    c->numServerFormats = 0;
    c->localClipboard = NULL;
    c->localClipboardLength = 0;
    c->clipboardDirty = FALSE;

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
    c->onRemoteClipboard = (*env)->GetMethodID(env, cls, "onRemoteClipboardChanged",
                                               "(Ljava/lang/String;)V");
    (*env)->DeleteLocalRef(env, cls);
    if (!c->onConnected || !c->onDisconnected || !c->onCursorBitmap ||
        !c->onCursorPos || !c->onCursorHide || !c->onCursorDefault ||
        !c->onRemoteClipboard) {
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
    c->audioQuality = (int)audioQuality;
    c->rdpUdp = rdpUdpEnabled ? TRUE : FALSE;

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

JNIEXPORT void JNICALL
Java_com_wingrdp_main_FreerdpSession_nativeSetLocalClipboard(JNIEnv* env, jobject thiz,
                                                             jstring text)
{
    if (!text)
        return;
    const jchar* chars = (*env)->GetStringChars(env, text, NULL);
    const jsize length = (*env)->GetStringLength(env, text);
    if (!chars)
        return;

    pthread_mutex_lock(&g_session_lock);
    WingContext* c = g_session;
    if (c) {
        pthread_mutex_lock(&c->clipboardLock);
        WCHAR* copy = (WCHAR*)malloc(((size_t)length + 1) * sizeof(WCHAR));
        if (copy) {
            memcpy(copy, chars, (size_t)length * sizeof(WCHAR));
            copy[length] = 0;
            free(c->localClipboard);
            c->localClipboard = copy;
            c->localClipboardLength = (size_t)length;
            c->clipboardDirty = TRUE;
        }
        pthread_mutex_unlock(&c->clipboardLock);
    }
    pthread_mutex_unlock(&g_session_lock);

    (*env)->ReleaseStringChars(env, text, chars);
}
