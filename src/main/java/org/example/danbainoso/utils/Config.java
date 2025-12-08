package org.example.danbainoso.utils;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class Config {
    private static final Properties properties = new Properties();

    // ===== Default Database Config =====
    private static final String DEFAULT_DB_HOST = "localhost";
    private static final String DEFAULT_DB_PORT = "3306";
    private static final String DEFAULT_DB_NAME = "chatapp_db";
    private static final String DEFAULT_DB_USER = "root";
    private static final String DEFAULT_DB_PASSWORD = "";

    // ===== Custom Host Config (DEPRECATED - sử dụng DEFAULT_CLIENT_SERVER_HOST) =====
    @Deprecated
    private static final String DEFAULT_HOST_CONFIG = "192.168.30.60";

    // ===== Default RMI Config =====
    private static final String DEFAULT_RMI_HOST = "localhost";
    private static final int DEFAULT_RMI_PORT = 1099;

    // ===== Default WebSocket Config =====
    private static final String DEFAULT_WEBSOCKET_HOST = "0.0.0.0";
    private static final int DEFAULT_WEBSOCKET_PORT = 8887;

    // ===== Default Server Config =====
    private static final String DEFAULT_SERVER_HOST = "0.0.0.0";

    // ===== Default Client Config =====
    private static final String DEFAULT_CLIENT_SERVER_HOST = "localhost";

    // ===== Default Application Info =====
    private static final String DEFAULT_APP_NAME = "DanBaiNoSo Chat";
    private static final String DEFAULT_APP_VERSION = "1.0.0";

    static {
        loadProperties();
    }

    /**
     * Load config.properties file from resources
     */
    private static void loadProperties() {
        try (InputStream input = Config.class.getClassLoader()
                .getResourceAsStream("config.properties")) {

            if (input != null) {
                properties.load(input);
                LoggerUtil.info("Loaded config.properties successfully");
            } else {
                LoggerUtil.warn("config.properties NOT FOUND → Using default settings");
            }

        } catch (IOException e) {
            LoggerUtil.error("Error while loading config.properties", e);
        }
    }

    // ===== Database =====
    public static String getDbHost() {
        return properties.getProperty("db.host", DEFAULT_DB_HOST);
    }

    public static String getDbPort() {
        return properties.getProperty("db.port", DEFAULT_DB_PORT);
    }

    public static String getDbName() {
        return properties.getProperty("db.name", DEFAULT_DB_NAME);
    }

    public static String getDbUser() {
        return properties.getProperty("db.user", DEFAULT_DB_USER);
    }

    public static String getDbPassword() {
        return properties.getProperty("db.password", DEFAULT_DB_PASSWORD);
    }

    public static String getDbUrl() {
        return String.format(
                "jdbc:mysql://%s:%s/%s?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true",
                getDbHost(), getDbPort(), getDbName()
        );
    }

    // ===== Server Configuration =====
    /**
     * Get server host IP (IP mà server sẽ bind/listen)
     * Mặc định: 0.0.0.0 (listen trên tất cả interfaces)
     */
    public static String getServerHost() {
        return properties.getProperty("server.host", DEFAULT_SERVER_HOST);
    }

    // ===== Client Configuration =====
    /**
     * Get server IP mà client sẽ kết nối đến
     * Ưu tiên: client.server.host > rmi.host > websocket.host > default
     */
    public static String getClientServerHost() {
        String clientHost = properties.getProperty("client.server.host");
        if (clientHost != null && !clientHost.isEmpty()) {
            return clientHost;
        }
        String rmiHost = properties.getProperty("rmi.host");
        if (rmiHost != null && !rmiHost.isEmpty()) {
            return rmiHost;
        }
        String wsHost = properties.getProperty("websocket.host");
        if (wsHost != null && !wsHost.isEmpty() && !wsHost.equals("0.0.0.0")) {
            return wsHost;
        }
        return properties.getProperty("host.config", DEFAULT_CLIENT_SERVER_HOST);
    }

    // ===== Custom Host Config (Getter) - DEPRECATED, sử dụng getClientServerHost() thay thế =====
    // Ưu tiên: websocket.host > rmi.host > host.config > default
    @Deprecated
    public static String getHostConfig() {
        return getClientServerHost();
    }

    // ===== RMI =====
    /**
     * Get RMI host IP (IP mà server sẽ advertise cho RMI clients)
     * Đây là IP mà client sẽ kết nối đến
     */
    public static String getRmiHost() {
        return properties.getProperty("rmi.host", DEFAULT_RMI_HOST);
    }

    /**
     * Get RMI host IP cho server (IP để set java.rmi.server.hostname)
     * Nếu không có rmi.host, sử dụng client.server.host
     */
    public static String getRmiServerHost() {
        String rmiHost = properties.getProperty("rmi.host");
        if (rmiHost != null && !rmiHost.isEmpty()) {
            return rmiHost;
        }
        return getClientServerHost();
    }

    public static int getRmiPort() {
        String portStr = properties.getProperty("rmi.port");
        if (portStr != null) {
            try {
                return Integer.parseInt(portStr);
            } catch (NumberFormatException e) {
                LoggerUtil.warn("Invalid rmi.port in config.properties → Using default " + DEFAULT_RMI_PORT);
            }
        }
        return DEFAULT_RMI_PORT;
    }

    // ===== WebSocket =====
    /**
     * Get WebSocket host IP cho server (IP mà server sẽ bind)
     * Mặc định: 0.0.0.0 (listen trên tất cả interfaces)
     */
    public static String getWebSocketHost() {
        return properties.getProperty("websocket.host", DEFAULT_WEBSOCKET_HOST);
    }

    /**
     * Get WebSocket host IP cho client (IP mà client sẽ kết nối đến)
     */
    public static String getWebSocketClientHost() {
        String wsHost = properties.getProperty("websocket.host");
        // Nếu websocket.host là 0.0.0.0, client không thể kết nối, cần dùng client.server.host hoặc rmi.host
        if (wsHost != null && !wsHost.isEmpty() && !wsHost.equals("0.0.0.0")) {
            return wsHost;
        }
        return getClientServerHost();
    }

    public static int getWebSocketPort() {
        String portStr = properties.getProperty("websocket.port");
        if (portStr != null) {
            try {
                return Integer.parseInt(portStr);
            } catch (NumberFormatException e) {
                LoggerUtil.warn("Invalid websocket.port in config.properties → Using default " + DEFAULT_WEBSOCKET_PORT);
            }
        }
        return DEFAULT_WEBSOCKET_PORT;
    }

    // ===== Application =====
    public static String getAppName() {
        return properties.getProperty("app.name", DEFAULT_APP_NAME);
    }

    public static String getAppVersion() {
        return properties.getProperty("app.version", DEFAULT_APP_VERSION);
    }
}
