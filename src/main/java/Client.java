import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.Random;
import java.util.function.Consumer;
import java.util.concurrent.locks.LockSupport;
 
/** Отправляет UDP-датаграммы заданного размера с указанной частотой. */
public class Client {
    /** Признак выполнения операции. */
    private volatile boolean running = true;
    /** Признак остановки пользователем. */
    private volatile boolean stopped;
    /** Сокет активной операции. */
    private volatile DatagramSocket socket;
    /** Рабочий поток передачи. */
    private volatile Thread thread;
 
    /** Отправляет пакеты и передаёт сведения о выполнении обработчику журнала.
     * @param host адрес сервера
     * @param port порт назначения
     * @param size размер пакета в байтах
     * @param count количество пакетов
     * @param frequency частота отправки
     * @param log обработчик сообщений
     * @throws IOException при ошибке сети */
    public void send(String host, int port, int size, int count, int frequency,
                     Consumer<String> log) throws IOException {
        if (host == null || host.isBlank()) throw new IllegalArgumentException("Укажите адрес сервера.");
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
        if (size < 12 || size > 65507) throw new IllegalArgumentException("Размер пакета должен быть от 12 до 65507 байт.");
        if (count < 1 || frequency < 1 || frequency > 1_000_000) throw new IllegalArgumentException("Количество и частота должны быть положительными.");
        if (log == null) throw new IllegalArgumentException("Не задан обработчик журнала.");
        thread = Thread.currentThread();
        InetAddress address = InetAddress.getByName(host);
        int sent = 0;
        long start = System.nanoTime();
        long interval = 1_000_000_000L / frequency;
        Random random = new Random();
 
        try (DatagramSocket clientSocket = new DatagramSocket()) {
            synchronized (this) {
                if (!running) {
                    return;
                }
                socket = clientSocket;
            }
            log.accept("Отправка на " + host + ":" + port);
            for (int i = 0; i < count && running; i++) {
                byte[] data = new byte[size];
                random.nextBytes(data);
                ByteBuffer.wrap(data).putInt(i).putLong(System.currentTimeMillis());
                clientSocket.send(new DatagramPacket(data, data.length, address, port));
                sent++;
 
                if (sent == count || sent % Math.max(1, count / 10) == 0) {
                    log.accept("Отправлено: " + sent + " из " + count);
                }
                if (sent < count && running) {
                    LockSupport.parkNanos(interval);
                }
            }
        } finally {
            socket = null;
            running = false;
            thread = null;
            double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
            double speed = seconds > 0 ? (double) sent * size / seconds / 1024 : 0;
            log.accept(String.format("Итог отправки. Пакетов: %d; время: %.2f с; скорость: %.2f КиБ/с", sent, seconds, speed));
        }
    }
 
    /** Возвращает признак остановки отправки пользователем.
     * @return true, если пользователь остановил отправку */
    public boolean isStopped() {
        return stopped;
    }
 
    /** Останавливает отправку и закрывает используемый сокет. */
    public synchronized void stop() {
        stopped = true;
        running = false;
        DatagramSocket current = socket;
        if (current != null) {
            current.close();
        }
        Thread currentThread = thread;
        if (currentThread != null) {
            currentThread.interrupt();
        }
    }
}
 
