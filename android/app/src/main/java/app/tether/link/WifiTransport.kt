package app.tether.link

import android.util.Log
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * TCP stream transport for a trusted peer on the local Wi-Fi network.
 *
 * The existing Tether handshake and sealed-record protocol run above this transport unchanged;
 * TCP itself is not treated as an authentication boundary.
 */
class WifiTransport(private val socket: Socket) : Transport {
    override val label: String = "wifi-tcp"
    override val address: String = socket.inetAddress?.hostAddress ?: "?"
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()
    private val closed = AtomicBoolean(false)

    init {
        socket.tcpNoDelay = true
        socket.keepAlive = true
    }

    override fun start(onBytes: (ByteArray, Int) -> Unit, onClosed: () -> Unit) {
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val buffer = ByteArray(8192)
            try {
                while (!closed.get()) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) onBytes(buffer, count)
                }
            } catch (e: IOException) {
                if (!closed.get()) Log.i(TAG, "Wi-Fi read ended: ${e.message}")
            } finally {
                close()
                onClosed()
            }
        }, "wifi-tcp-rx").start()
    }

    override fun write(bytes: ByteArray) {
        if (closed.get()) throw IOException("Wi-Fi transport is closed")
        synchronized(output) {
            output.write(bytes)
            output.flush()
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) runCatching { socket.close() }
    }

    companion object { private const val TAG = "Tether" }
}

/**
 * Host-side TCP acceptor. Discovery and pairing are deliberately separate: a discovered socket
 * is not trusted until the normal Tether cryptographic handshake succeeds.
 */
class WifiServer(
    private val port: Int = DEFAULT_PORT,
    private val onTransport: (Transport) -> Unit,
    private val onError: (String) -> Unit = {},
) {
    @Volatile private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)

    val isRunning: Boolean get() = running.get()
    val boundPort: Int get() = server?.localPort ?: -1

    @Synchronized fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            try {
                val listener = ServerSocket()
                listener.reuseAddress = true
                listener.bind(InetSocketAddress(port))
                server = listener
                Log.i(TAG, "Wi-Fi TCP listening on ${listener.localPort}")
                while (running.get()) {
                    val peer = listener.accept()
                    if (!running.get()) {
                        peer.close()
                        break
                    }
                    try {
                        peer.tcpNoDelay = true
                        peer.keepAlive = true
                        onTransport(WifiTransport(peer))
                    } catch (e: Exception) {
                        runCatching { peer.close() }
                        onError("Could not accept Wi-Fi peer: ${e.message}")
                    }
                }
            } catch (e: SocketException) {
                if (running.get()) onError("Wi-Fi listener failed: ${e.message}")
            } catch (e: IOException) {
                if (running.get()) onError("Wi-Fi listener failed: ${e.message}")
            } finally {
                running.set(false)
                runCatching { server?.close() }
                server = null
            }
        }, "wifi-tcp-accept").start()
    }

    @Synchronized fun stop() {
        running.set(false)
        runCatching { server?.close() }
        server = null
    }

    companion object {
        const val DEFAULT_PORT = 43821
        private const val TAG = "Tether"
    }
}
