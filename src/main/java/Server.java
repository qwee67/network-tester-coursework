import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
 
/** Принимает и анализирует тестовые UDP-датаграммы. */
public class Server {
    /** Сокет активного приёмника. */
    private volatile DatagramSocket socket;
    /** Признак продолжения приёма. */
    private volatile boolean running = true;

    /** Счётчики одного сеанса приёма. */
    private static final class Statistics {
        /** Число принятых корректных пакетов. */
        private long count;
        /** Суммарный размер корректных пакетов. */
        private long bytes;
        /** Монотонное время первого пакета. */
        private long firstTime;
        /** Монотонное время последнего пакета. */
        private long lastTime;
    }
 
    /** Принимает пакеты на заданном порту до остановки сервера.
     * @param port порт приёмника
     * @param log обработчик сообщений
     * @throws IOException при ошибке открытия сокета или приёма */
    public void receive(int port, Consumer<String> log) throws IOException {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
        if (log == null) throw new IllegalArgumentException("Не задан обработчик журнала.");
        Statistics stats = new Statistics();
        try (DatagramSocket serverSocket = new DatagramSocket(port)) {
            synchronized (this) {
                if (!running) {
                    return;
                }
                socket = serverSocket;
            }
            serverSocket.setSoTimeout(1000);
            log.accept("Сервер запущен на порту " + port + ". Ожидание пакетов...");
            receivePackets(serverSocket, stats, log);
        } finally {
            socket = null;
            running = false;
            double seconds = (stats.lastTime - stats.firstTime) / 1_000_000_000.0;
            double speed = seconds > 0 ? stats.bytes / seconds / 1024 : 0;
            log.accept(String.format("Сервер остановлен. Получено: %d пакетов, %d байт; скорость: %.2f КиБ/с", stats.count, stats.bytes, speed));
        }
    }

    /** Принимает датаграммы до остановки или ошибки сокета.
     * @param serverSocket открытый сокет
     * @param stats счётчики сеанса
     * @param log обработчик сообщений
     * @throws IOException при ошибке приёма */
    private void receivePackets(DatagramSocket serverSocket, Statistics stats, Consumer<String> log) throws IOException {
        byte[] buffer = new byte[65507];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                serverSocket.receive(packet);
            } catch (SocketTimeoutException e) {
                continue;
            } catch (SocketException e) {
                if (!running) break;
                throw e;
            }
            recordPacket(packet, stats, log);
        }
    }

    /** Проверяет и учитывает одну принятую датаграмму.
     * @param packet полученная датаграмма
     * @param stats счётчики сеанса
     * @param log обработчик сообщений */
    private static void recordPacket(DatagramPacket packet, Statistics stats, Consumer<String> log) {
        if (packet.getLength() < 12) {
            log.accept("Получен пакет короче 12 байт, пропущен.");
            return;
        }
        ByteBuffer header = ByteBuffer.wrap(packet.getData(), packet.getOffset(), packet.getLength());
        int sequence = header.getInt();
        long timestamp = header.getLong();
        long now = System.currentTimeMillis();
        if (stats.count == 0) stats.firstTime = System.nanoTime();
        stats.lastTime = System.nanoTime();
        stats.count++;
        stats.bytes += packet.getLength();
        if (stats.count <= 10 || stats.count % 100 == 0) {
            log.accept("Пакет №" + ((long) sequence + 1) + " от " + packet.getAddress().getHostAddress()
                    + ":" + packet.getPort() + ", " + packet.getLength() + " байт, разница часов: "
                    + (now - timestamp) + " мс");
        }
    }
 
    /** Останавливает приём и закрывает используемый сокет. */
    public synchronized void stop() {
        running = false;
        DatagramSocket current = socket;
        if (current != null) {
            current.close();
        }
    }
}
