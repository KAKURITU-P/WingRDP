package com.wingrdp.main

import android.util.Log
import android.view.Surface

/**
 * FreeRDP セッションの JNI ラッパー。
 *
 * connect() はワーカースレッドから呼ぶこと（nativeConnect はスレッドを立てて
 * 即座に返る）。接続状態の変化は Listener に通知される。
 * 入力系メソッドは native 側のキューに積むだけで返る。
 */
class FreerdpSession(
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val domain: String,
    val width: Int,
    val height: Int,
    val surface: Surface,
    val dataDir: String,
    val quality: Int,
    val qualityCustom: Int,
    val audioPlayback: Boolean,
    val audioQuality: Int,
    val rdpUdpEnabled: Boolean,
    /** Endpoint-scoped SHA-256 approved for this exact host and port, if any. */
    val trustedFingerprint: String? = null,
) {
    interface Listener {
        fun onConnected(certificateExceptionUsed: Boolean)
        fun onDisconnected(reason: String)

        /**
         * FreeRDP could not verify the server certificate. The connection is
         * already being torn down; nothing is trusted until the user reviews
         * this and a later connection succeeds.
         */
        fun onCertificateRejected(rejection: CertificateRejection) {}

        /** Text copied on the remote session, to be applied to the Android clipboard. */
        fun onRemoteClipboard(text: String) {}
    }

    /** マウスカーソル（pointer update）の転送先。rgba は R,G,B,A 順の正規化データ */
    interface CursorListener {
        fun onCursorBitmap(rgba: ByteArray, hotX: Int, hotY: Int, width: Int, height: Int)
        fun onCursorPos(x: Int, y: Int)
        fun onCursorHide()
        fun onCursorDefault()
    }

    var listener: Listener? = null
    var cursorListener: CursorListener? = null

    @Volatile
    var isConnected = false
        private set

    @Volatile
    var lastCertificateRejection: CertificateRejection? = null
        private set

    fun connect() {
        val rc = nativeConnect(
            surface, host, port, username, password, domain, width, height, dataDir,
            quality, qualityCustom, audioPlayback, audioQuality, rdpUdpEnabled,
            trustedFingerprint,
        )
        if (rc != 0) {
            Log.e("WingRDP", "nativeConnect failed rc=$rc")
            onDisconnected("connect failed (rc=$rc)")
        }
    }

    fun disconnect() {
        nativeDisconnect()
    }

    /** 修飾キーは接続管理側で scancode down/up を送るため、native には素の scancode のみ渡す */
    fun sendKey(scancode: Int, down: Boolean, ext: Boolean) {
        nativeKey(scancode, down, ext)
    }

    fun sendUnicode(codePoint: Int) = nativeUnicodeKey(codePoint)

    fun sendMouseMove(x: Int, y: Int) = nativeMouseMove(x, y)

    fun sendWheel(dx: Int, dy: Int) = nativeWheel(dx, dy)

    /** btn: 1 = 左, 2 = 右 */
    fun sendButton(btn: Int, down: Boolean) = nativeButton(btn, down)

    /** Pushes the current Android clipboard text to the remote session. */
    fun setLocalClipboard(text: String) = nativeSetLocalClipboard(text)

    // ---- native からスレッド安全に呼ばれるコールバック ----

    fun onConnected(certificateExceptionUsed: Boolean) {
        isConnected = true
        Log.i("WingRDP", "RDP 接続確立 (certificate exception=$certificateExceptionUsed)")
        listener?.onConnected(certificateExceptionUsed)
    }

    fun onDisconnected(reason: String) {
        isConnected = false
        Log.i("WingRDP", "RDP 切断: $reason")
        listener?.onDisconnected(reason)
    }

    fun onCertificateRejected(
        host: String,
        port: Int,
        fingerprint: String,
        subject: String,
        issuer: String,
        notBefore: String,
        notAfter: String,
        flags: Int,
        reasons: Int,
    ) {
        val rejection = CertificateRejection(
            host = host,
            port = port,
            fingerprint = fingerprint,
            subject = subject,
            issuer = issuer,
            notBefore = notBefore,
            notAfter = notAfter,
            flags = flags,
            reasons = reasons,
        )
        lastCertificateRejection = rejection
        Log.w(
            "WingRDP",
            "server certificate rejected for ${rejection.endpoint()} " +
                "(flags=$flags reasons=$reasons)",
        )
        listener?.onCertificateRejected(rejection)
    }

    // ---- native から呼ばれるカーソル転送 ----

    fun onCursorBitmap(rgba: ByteArray, hotX: Int, hotY: Int, width: Int, height: Int) {
        cursorListener?.onCursorBitmap(rgba, hotX, hotY, width, height)
    }

    fun onCursorPos(x: Int, y: Int) {
        cursorListener?.onCursorPos(x, y)
    }

    fun onCursorHide() {
        cursorListener?.onCursorHide()
    }

    fun onCursorDefault() {
        cursorListener?.onCursorDefault()
    }

    // ---- native から呼ばれるクリップボード転送 ----

    fun onRemoteClipboardChanged(text: String) {
        listener?.onRemoteClipboard(text)
    }

    // ---- native ----

    private external fun nativeConnect(
        surface: Surface,
        host: String,
        port: Int,
        username: String,
        password: String,
        domain: String,
        width: Int,
        height: Int,
        dataDir: String,
        quality: Int,
        qualityCustom: Int,
        audioPlayback: Boolean,
        audioQuality: Int,
        rdpUdpEnabled: Boolean,
        trustedFingerprint: String?,
    ): Int

    private external fun nativeDisconnect()

    private external fun nativeKey(scancode: Int, down: Boolean, ext: Boolean)

    private external fun nativeUnicodeKey(codePoint: Int)

    private external fun nativeMouseMove(x: Int, y: Int)

    private external fun nativeWheel(dx: Int, dy: Int)

    private external fun nativeButton(btn: Int, down: Boolean)

    private external fun nativeSetLocalClipboard(text: String)

    companion object {
        init {
            System.loadLibrary("wingrdp")
        }
    }
}
