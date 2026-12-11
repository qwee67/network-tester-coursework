import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
 
/** Принимает и анализирует тестовые UDP-датаграммы. */
public class Server {
    private volatile DatagramSocket socket;
    private volatile boolean running = true;
 
    /** Принимает пакеты на заданном порту до остановки сервера. */
    public void receive(int port, Consumer<String> log) throws IOException {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
        if (log == null) throw new IllegalArgumentException("Не задан обработчик журнала.");
        long count = 0;
        long bytes = 0;
        long firstTime = 0;
        long lastTime = 0;
        try (DatagramSocket serverSocket = new DatagramSocket(port)) {
            synchronized (this) {
                if (!running) {
                    return;
                }
                socket = serverSocket;
            }
            serverSocket.setSoTimeout(1000);
            log.accept("Сервер запущен на порту " + port + ". Ожидание пакетов...");
            byte[] buffer = new byte[65507];
            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    serverSocket.receive(packet);
                } catch (SocketTimeoutException e) {
                    continue;
                } catch (SocketException e) {
                    if (!running) {
                        break;
                    }
                    throw e;
                }
                if (packet.getLength() < 12) {
                    log.accept("Получен пакет короче 12 байт, пропущен.");
                    continue;
                }
                ByteBuffer header = ByteBuffer.wrap(packet.getData(), packet.getOffset(), packet.getLength());
                int sequence = header.getInt();
                long timestamp = header.getLong();
                long now = System.currentTimeMillis();
                if (count == 0) {
                    firstTime = System.nanoTime();
                }
                lastTime = System.nanoTime();
                count++;
                bytes += packet.getLength();
                if (count <= 10 || count % 100 == 0) {
                    log.accept("Пакет №" + ((long) sequence + 1) + " от " + packet.getAddress().getHostAddress()
                            + ":" + packet.getPort() + ", " + packet.getLength() + " байт, разница часов: "
                            + (now - timestamp) + " мс");
                }
            }
        } finally {
            socket = null;
            running = false;
            double seconds = (lastTime - firstTime) / 1_000_000_000.0;
            double speed = seconds > 0 ? bytes / seconds / 1024 : 0;
            log.accept(String.format("Сервер остановлен. Получено: %d пакетов, %d байт; скорость: %.2f КиБ/с", count, bytes, speed));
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
