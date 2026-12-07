package app.tether.client.link

import java.io.IOException
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Client-side TCP pipe. Writes are queued so CentralSession never blocks its caller on socket I/O.
 * The Tether handshake and authenticated record layer remain above this byte pipe.
 */
class WifiPipe(
    private val socket: Socket,
    private val onBytes: (ByteArray, Int) -> Unit,
    private val onClosed: (String) -> Unit,
) : Pipe {
    override val label: String = "wifi-tcp"
    private val closed = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    @Volatile private var writerThread: Thread? = null
    private val queuedBytes = AtomicInteger(0)
    private val writes = ArrayBlockingQueue<ByteArray>(MAX_QUEUED_WRITES)
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override val backlog: Int get() = queuedBytes.get()

    init {
        socket.tcpNoDelay = true
        socket.keepAlive = true
    }

    /** Starts independent reader and writer loops. Call once after constructing the pipe. */
    fun start() {
        if (!started.compareAndSet(false, true) || closed.get()) return
        Thread({
            val buffer = ByteArray(8192)
            try {
                while (!closed.get()) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) onBytes(buffer, count)
                }
                finish("Wi-Fi peer closed the connection")
            } catch (e: IOException) {
                finish(if (closed.get()) "closed" else "Wi-Fi read failed: ${e.message}")
            } catch (e: Exception) {
                finish("Wi-Fi receive callback failed: ${e.message}")
            }
        }, "wifi-tcp-rx").apply { isDaemon = true }.start()

        writerThread = Thread({
            try {
                while (!closed.get()) {
                    val bytes = writes.take()
                    try {
                        if (!closed.get()) {
                            output.write(bytes)
                            output.flush()
                        }
                    } finally {
                        queuedBytes.addAndGet(-bytes.size)
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e: IOException) {
                finish("Wi-Fi write failed: ${e.message}")
            }
        }, "wifi-tcp-tx").apply { isDaemon = true; start() }
    }

    override fun write(bytes: ByteArray) {
        if (closed.get()) throw IOException("Wi-Fi pipe is closed")
        if (bytes.isEmpty()) return
        queuedBytes.addAndGet(bytes.size)
        if (!writes.offer(bytes.copyOf())) {
            queuedBytes.addAndGet(-bytes.size)
            throw IOException("Wi-Fi send queue is full")
        }
    }

    override fun close() = finish("closed")

    private fun finish(reason: String) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        writerThread?.interrupt()
        writes.clear()
        queuedBytes.set(0)
        onClosed(reason)
    }

    companion object {
        private const val MAX_QUEUED_WRITES = 128
    }
}
