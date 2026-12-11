import java.io.IOException;
import java.util.function.Consumer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Окно для запуска UDP-сервера и отправки тестовых датаграмм. */
public final class NetworkApplication extends Application {
    private static final Logger LOG = LogManager.getLogger(NetworkApplication.class);
    private final TextField serverPort = new TextField("5000");
    private final TextField host = new TextField("127.0.0.1");
    private final TextField clientPort = new TextField("5000");
    private final TextField size = new TextField("256");
    private final TextField count = new TextField("100");
    private final TextField frequency = new TextField("10");
    private final TextArea serverLog = area();
    private final TextArea clientLog = area();
    private final Button startServer = new Button("Запустить сервер");
    private final Button stopServer = new Button("Остановить сервер");
    private final Button startClient = new Button("Начать отправку");
    private final Button stopClient = new Button("Остановить отправку");
    private Server server;
    private Client client;
    private Stage stage;

    /** Создаёт окно с вкладками приёмника и отправителя. */
    @Override public void start(Stage primaryStage) {
        stage = primaryStage;
        TabPane tabs = new TabPane(tab("Сервер", serverPanel()), tab("Клиент", clientPanel()));
        stage.setTitle("Генератор и приёмник сетевого трафика");
        stage.setScene(new Scene(tabs, 800, 600));
        stage.setMinWidth(650);
        stage.setMinHeight(450);
        stage.show();
        LOG.info("Приложение запущено");
    }

    /** Создаёт область журнала, недоступную для редактирования. */
    private static TextArea area() {
        TextArea result = new TextArea();
        result.setEditable(false);
        result.setWrapText(true);
        VBox.setVgrow(result, Priority.ALWAYS);
        return result;
    }

    /** Формирует вкладку без кнопки закрытия. */
    private static Tab tab(String title, VBox panel) {
        Tab tab = new Tab(title, panel);
        tab.setClosable(false);
        return tab;
    }

    /** Готовит элементы настройки и управления сервером. */
    private VBox serverPanel() {
        GridPane fields = fields();
        addField(fields, 0, "Порт:", serverPort);
        stopServer.setDisable(true);
        startServer.setOnAction(event -> startServer());
        stopServer.setOnAction(event -> stopServer());
        return panel(fields, new HBox(8, startServer, stopServer), serverLog);
    }

    /** Готовит элементы настройки и управления клиентом. */
    private VBox clientPanel() {
        GridPane fields = fields();
        addField(fields, 0, "Адрес сервера:", host);
        addField(fields, 1, "Порт:", clientPort);
        addField(fields, 2, "Размер пакета, байт (12–65507):", size);
        addField(fields, 3, "Количество пакетов:", count);
        addField(fields, 4, "Частота, пакетов в секунду:", frequency);
        stopClient.setDisable(true);
        startClient.setOnAction(event -> startClient());
        stopClient.setOnAction(event -> stopClient());
        return panel(fields, new HBox(8, startClient, stopClient), clientLog);
    }

    /** Собирает поля, кнопки и журнал в общую панель. */
    private static VBox panel(GridPane fields, HBox buttons, TextArea log) {
        VBox panel = new VBox(10, fields, buttons, log);
        panel.setPadding(new Insets(12));
        return panel;
    }

    /** Создаёт сетку для полей ввода параметров. */
    private static GridPane fields() {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        return grid;
    }

    /** Добавляет строку с подписью и полем ввода. */
    private static void addField(GridPane grid, int row, String caption, TextField input) {
        grid.add(new Label(caption), 0, row);
        grid.add(input, 1, row);
        GridPane.setHgrow(input, Priority.ALWAYS);
    }

    /** Проверяет параметры сервера и запускает его в рабочем потоке. */
    private void startServer() {
        try {
            int port = number(serverPort, "Порт", 1, 65535);
            Server current = new Server();
            server = current;
            startServer.setDisable(true);
            stopServer.setDisable(false);
            serverPort.setDisable(true);
            Thread worker = new Thread(() -> runServer(current, port), "server");
            worker.setDaemon(true);
            worker.start();
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
        }
    }

    /** Получает пакеты и после остановки восстанавливает состояние кнопок. */
    private void runServer(Server current, int port) {
        try {
            current.receive(port, logger(serverLog));
        } catch (IOException | RuntimeException ex) {
            logError(serverLog, "Ошибка сервера", ex);
        } finally {
            Platform.runLater(() -> {
                startServer.setDisable(false);
                stopServer.setDisable(true);
                serverPort.setDisable(false);
                server = null;
            });
        }
    }

    /** Останавливает активный приёмник. */
    private void stopServer() {
        if (server != null) {
            server.stop();
            stopServer.setDisable(true);
        }
    }

    /** Проверяет параметры клиента и начинает отправку в отдельном потоке. */
    private void startClient() {
        try {
            String address = host.getText().trim();
            if (address.isEmpty()) throw new IllegalArgumentException("Введите адрес сервера.");
            int port = number(clientPort, "Порт", 1, 65535);
            int packetSize = number(size, "Размер пакета", 12, 65507);
            int packetCount = number(count, "Количество пакетов", 1, Integer.MAX_VALUE);
            int packetsPerSecond = number(frequency, "Частота", 1, 1_000_000);
            Client current = new Client();
            client = current;
            startClient.setDisable(true);
            stopClient.setDisable(false);
            Thread worker = new Thread(() -> runClient(current, address, port, packetSize,
                    packetCount, packetsPerSecond), "client");
            worker.setDaemon(true);
            worker.start();
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
        }
    }

    /** Выполняет передачу и возвращает элементы управления в исходное состояние. */
    private void runClient(Client current, String address, int port, int packetSize,
                           int packetCount, int packetsPerSecond) {
        try {
            current.send(address, port, packetSize, packetCount, packetsPerSecond, logger(clientLog));
        } catch (IOException | RuntimeException ex) {
            if (!current.isStopped()) logError(clientLog, "Ошибка клиента", ex);
        } finally {
            Platform.runLater(() -> {
                startClient.setDisable(false);
                stopClient.setDisable(true);
                client = null;
            });
        }
    }

    /** Останавливает активную отправку. */
    private void stopClient() {
        if (client != null) {
            client.stop();
            stopClient.setDisable(true);
        }
    }

    /** Разбирает целое значение и проверяет допустимый диапазон. */
    private static int number(TextField field, String name, int min, int max) {
        try {
            int value = Integer.parseInt(field.getText().trim());
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) {
            // Единое сообщение используется для всех неверных числовых значений.
        }
        throw new IllegalArgumentException(name + ": введите целое число от " + min + " до " + max + ".");
    }

    /** Создаёт обработчик сообщений для окна и журнала Log4j. */
    private Consumer<String> logger(TextArea area) {
        return message -> {
            LOG.info("{}", message);
            Platform.runLater(() -> area.appendText(message + "\n"));
        };
    }

    /** Записывает исключение и показывает краткую причину в журнале вкладки. */
    private void logError(TextArea area, String context, Exception ex) {
        LOG.error(context, ex);
        Platform.runLater(() -> area.appendText(context + ": " + ex.getMessage() + "\n"));
    }

    /** Показывает ошибку параметров и фиксирует её в журнале. */
    private void showError(String message) {
        LOG.warn("Ошибка ввода: {}", message);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle("Ошибка ввода");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    /** Останавливает активные операции при закрытии окна. */
    @Override public void stop() {
        if (server != null) server.stop();
        if (client != null) client.stop();
        LOG.info("Приложение завершено");
    }

    /** Запускает JavaFX-приложение. */
    public static void main(String[] args) {
        launch(args);
    }
}
