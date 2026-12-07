package app.tether.link

import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiTransportTest {
    @Test fun serverAcceptsLocalTcpPeersAndWrapsThemAsTransports() {
        val accepted = LinkedBlockingQueue<Transport>()
        val errors = LinkedBlockingQueue<String>()
        val server = WifiServer(port = 0, onTransport = { accepted.offer(it) }, onError = { errors.offer(it) })
        server.start()
        try {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (server.boundPort <= 0 && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue("server should bind an ephemeral port", server.boundPort > 0)

            Socket("127.0.0.1", server.boundPort).use { client ->
                val transport = accepted.poll(3, TimeUnit.SECONDS)
                assertNotNull("incoming socket should be accepted", transport)
                assertEquals("wifi-tcp", transport!!.label)
                assertEquals("127.0.0.1", transport.address)
                transport.close()
            }
            assertTrue("listener should remain active after a client disconnects", server.isRunning)
            assertTrue(errors.isEmpty())
        } finally {
            server.stop()
        }
    }
}
