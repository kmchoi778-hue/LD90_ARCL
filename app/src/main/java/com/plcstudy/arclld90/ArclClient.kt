package com.plcstudy.arclld90

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 옴론 LD 시리즈 ARCL(텔넷) 클라이언트.
 * - TCP 접속 → "Enter password:" 프롬프트에 비밀번호 전송
 * - "End of commands" 수신 시 로그인 완료로 판단
 * - 수신 줄은 백그라운드 스레드에서 Listener 로 전달 (화면 갱신은 호출 쪽에서 메인 스레드로 넘길 것)
 */
class ArclClient(private val listener: Listener) {

    enum class State { DISCONNECTED, CONNECTING, LOGIN, CONNECTED }

    interface Listener {
        fun onLine(line: String)
        fun onState(state: State)
        fun onError(message: String)
    }

    @Volatile private var socket: Socket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var running = false
    @Volatile var state: State = State.DISCONNECTED
        private set

    private val sendExec: ExecutorService = Executors.newSingleThreadExecutor()

    val isActive: Boolean get() = running

    fun connect(host: String, port: Int, password: String) {
        if (running) return
        running = true
        val t = Thread({ runLoop(host, port, password) }, "arcl-rx")
        t.isDaemon = true
        t.start()
    }

    private fun setState(s: State) {
        state = s
        listener.onState(s)
    }

    private fun runLoop(host: String, port: Int, password: String) {
        setState(State.CONNECTING)
        val s = Socket()
        try {
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = 500
            s.tcpNoDelay = true
        } catch (e: Exception) {
            try { s.close() } catch (ignored: Exception) { }
            running = false
            listener.onError("접속 실패: ${e.message ?: e.javaClass.simpleName}")
            setState(State.DISCONNECTED)
            return
        }
        socket = s
        out = s.getOutputStream()
        setState(State.LOGIN)

        val input = s.getInputStream()
        val tmp = ByteArray(4096)
        val line = ByteArrayOutputStream()
        var iacSkip = 0
        var loggedIn = false

        try {
            while (running) {
                val n = try {
                    input.read(tmp)
                } catch (e: SocketTimeoutException) {
                    0
                }
                if (n < 0) break
                for (i in 0 until n) {
                    val b = tmp[i].toInt() and 0xFF
                    if (iacSkip > 0) { iacSkip--; continue }
                    if (b == 0xFF) { iacSkip = 2; continue }   // 텔넷 협상 바이트 무시
                    if (b == '\n'.code) {
                        val text = String(line.toByteArray(), Charsets.UTF_8).trim('\r', ' ')
                        line.reset()
                        if (text.isNotEmpty()) handleLine(text)
                    } else {
                        line.write(b)
                    }
                }
                // 비밀번호 프롬프트는 줄바꿈 없이 올 수 있으므로 미완성 줄도 확인
                if (!loggedIn) {
                    val partial = String(line.toByteArray(), Charsets.UTF_8)
                    if (partial.contains("password", ignoreCase = true)) {
                        listener.onLine(partial.trim())
                        line.reset()
                        sendRaw(password)
                        loggedIn = true
                    }
                }
                if (!loggedIn && lastLinePrompt) {
                    lastLinePrompt = false
                    sendRaw(password)
                    loggedIn = true
                }
            }
        } catch (e: Exception) {
            if (running) listener.onError("수신 오류: ${e.message ?: e.javaClass.simpleName}")
        }
        running = false
        try { s.close() } catch (ignored: Exception) { }
        socket = null
        out = null
        setState(State.DISCONNECTED)
    }

    @Volatile private var lastLinePrompt = false

    private fun handleLine(text: String) {
        listener.onLine(text)
        if (state == State.LOGIN && text.contains("Enter password", ignoreCase = true)) {
            lastLinePrompt = true
        }
        if (text.startsWith("End of commands") && state != State.CONNECTED) {
            setState(State.CONNECTED)
        }
        if (text.contains("Wrong password", ignoreCase = true) ||
            text.contains("Bad password", ignoreCase = true)) {
            listener.onError("비밀번호가 틀렸습니다.")
        }
    }

    private fun sendRaw(cmd: String) {
        try {
            out?.write((cmd + "\r\n").toByteArray(Charsets.UTF_8))
            out?.flush()
        } catch (e: Exception) {
            listener.onError("송신 오류: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** 명령 전송 (어느 스레드에서 불러도 됨) */
    fun send(cmd: String): Boolean {
        if (out == null || !running) return false
        sendExec.execute { sendRaw(cmd) }
        return true
    }

    fun disconnect() {
        if (!running) return
        sendExec.execute {
            sendRaw("quit")
            running = false
            try { socket?.close() } catch (ignored: Exception) { }
        }
    }

    fun shutdown() {
        running = false
        try { socket?.close() } catch (ignored: Exception) { }
        sendExec.shutdown()
    }
}
