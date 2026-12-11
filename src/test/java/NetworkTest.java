import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.net.DatagramSocket;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Проверки сетевых операций и ограничений параметров. */
class NetworkTest {
    /** Проверяет отказ при недопустимых числовых параметрах. */
    @Test void rejectsInvalidArguments() {
        Client client = new Client();
        assertThrows(IllegalArgumentException.class, () -> client.send("127.0.0.1", 5000, 11, 1, 1, s -> {}));
        assertThrows(IllegalArgumentException.class, () -> client.send("127.0.0.1", 5000, 12, 1, 0, s -> {}));
        assertThrows(IllegalArgumentException.class, () -> new Server().receive(-1, s -> {}));
    }

    /** Передаёт три датаграммы на локальный сервер и завершает его работу. */
    @Test void receivesLoopbackPackets() throws Exception {
        int port;
        try (DatagramSocket probe = new DatagramSocket(0)) { port = probe.getLocalPort(); }
        Server server = new Server();
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch received = new CountDownLatch(3);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                server.receive(port, text -> {
                    if (text.startsWith("Сервер запущен")) ready.countDown();
                    if (text.startsWith("Пакет №")) received.countDown();
                });
            } catch (Throwable ex) { failure.set(ex); }
        });
        worker.start();
        try {
            assertTrue(ready.await(3, TimeUnit.SECONDS), "Сервер не запустился");
            new Client().send("127.0.0.1", port, 64, 3, 100, text -> {});
            assertTrue(received.await(3, TimeUnit.SECONDS), "Получены не все датаграммы");
        } finally {
            server.stop();
            worker.join(3000);
        }
        assertFalse(worker.isAlive());
        assertEquals(null, failure.get());
    }

    /** Короткая датаграмма пропускается, а сервер остаётся доступным для остановки. */
    @Test void skipsShortPacketAndStops() throws Exception {
        int port;
        try (DatagramSocket probe = new DatagramSocket(0)) { port = probe.getLocalPort(); }
        Server server = new Server();
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch rejected = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                server.receive(port, text -> {
                    if (text.startsWith("Сервер запущен")) ready.countDown();
                    if (text.startsWith("Получен пакет короче")) rejected.countDown();
                });
            } catch (Throwable ex) { failure.set(ex); }
        });
        worker.start();
        try {
            assertTrue(ready.await(3, TimeUnit.SECONDS));
            byte[] data = {1, 2, 3};
            try (DatagramSocket sender = new DatagramSocket()) {
                sender.send(new DatagramPacket(data, data.length, InetAddress.getLoopbackAddress(), port));
            }
            assertTrue(rejected.await(3, TimeUnit.SECONDS));
        } finally {
            server.stop();
            worker.join(3000);
        }
        assertFalse(worker.isAlive());
        assertEquals(null, failure.get());
    }
}
