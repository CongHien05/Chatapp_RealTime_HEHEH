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

    // ===== Custom Host Config (Bạn yêu cầu thêm) =====
    private static final String DEFAULT_HOST_CONFIG = "192.168.30.60";

    // ===== Default RMI Config =====
    private static final String DEFAULT_RMI_HOST = "localhost";
    private static final int DEFAULT_RMI_PORT = 1099;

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

    // ===== Custom Host Config (Getter) =====
    public static String getHostConfig() {
        return properties.getProperty("host.config", DEFAULT_HOST_CONFIG);
    }

    // ===== RMI =====
    public static String getRmiHost() {
        return properties.getProperty("rmi.host", DEFAULT_RMI_HOST);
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

    // ===== Application =====
    public static String getAppName() {
        return properties.getProperty("app.name", DEFAULT_APP_NAME);
    }

    public static String getAppVersion() {
        return properties.getProperty("app.version", DEFAULT_APP_VERSION);
    }
}
