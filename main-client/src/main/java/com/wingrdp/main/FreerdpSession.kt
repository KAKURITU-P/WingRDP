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
) {
    interface Listener {
        fun onConnected()
        fun onDisconnected(reason: String)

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

    fun connect() {
        val rc = nativeConnect(surface, host, port, username, password, domain, width, height, dataDir, quality, qualityCustom, audioPlayback, audioQuality, rdpUdpEnabled)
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

    fun onConnected() {
        isConnected = true
        Log.i("WingRDP", "RDP 接続確立")
        listener?.onConnected()
    }

    fun onDisconnected(reason: String) {
        isConnected = false
        Log.i("WingRDP", "RDP 切断: $reason")
        listener?.onDisconnected(reason)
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
