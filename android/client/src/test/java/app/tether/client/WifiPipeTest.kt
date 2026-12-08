package app.tether.client

import app.tether.client.link.WifiPipe
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiPipeTest {
    @Test fun transfersBytesInBothDirectionsAndClosesOnce() {
        ServerSocket(0).use { server ->
            Socket("127.0.0.1", server.localPort).use { client ->
                server.accept().use { peer ->
                    peer.soTimeout = 3_000
                    val received = LinkedBlockingQueue<ByteArray>()
                    val closed = java.util.concurrent.CountDownLatch(1)
                    val closeCalls = AtomicInteger()
                    val pipe = WifiPipe(client,
                        onBytes = { bytes, count -> received.offer(bytes.copyOfRange(0, count)) },
                        onClosed = { closeCalls.incrementAndGet(); closed.countDown() })

                    pipe.start()
                    pipe.start() // a second start must not create another reader or writer
                    val outgoing = byteArrayOf(1, 2, 3, 4)
                    pipe.write(outgoing)
                    assertArrayEquals(outgoing, ByteArray(outgoing.size).also { target ->
                        var offset = 0
                        while (offset < target.size) {
                            val n = peer.getInputStream().read(target, offset, target.size - offset)
                            if (n < 0) break
                            offset += n
                        }
                    })

                    val incoming = byteArrayOf(9, 8, 7, 6)
                    peer.getOutputStream().write(incoming)
                    peer.getOutputStream().flush()
                    val collected = ArrayList<Byte>()
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
                    while (collected.size < incoming.size && System.nanoTime() < deadline) {
                        val part = received.poll(100, TimeUnit.MILLISECONDS) ?: continue
                        part.forEach { collected += it }
                    }
                    assertArrayEquals(incoming, collected.toByteArray())

                    peer.shutdownOutput()
                    assertTrue("remote close should notify the pipe", closed.await(3, TimeUnit.SECONDS))
                    pipe.close()
                    assertEquals(1, closeCalls.get())
                }
            }
        }
    }

    @Test fun closeBeforeStartIsSafeAndRejectsWrites() {
        ServerSocket(0).use { server ->
            Socket("127.0.0.1", server.localPort).use { client ->
                server.accept().use {
                    val pipe = WifiPipe(client, { _, _ -> }, {})
                    pipe.close()
                    pipe.start()
                    assertThrows(java.io.IOException::class.java) { pipe.write(byteArrayOf(1)) }
                }
            }
        }
    }
}
