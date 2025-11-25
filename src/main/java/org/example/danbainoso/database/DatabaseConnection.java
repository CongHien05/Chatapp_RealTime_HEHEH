package org.example.danbainoso.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.Connection;
import java.sql.SQLException;

public class DatabaseConnection {

    private static final HikariDataSource dataSource;

    /**
     * Khởi tạo Connection Pool (HikariCP)
     * Khối 'static' này sẽ chạy MỘT LẦN khi server khởi động.
     */
    static {
        try {
            HikariConfig config = new HikariConfig();

            // Lấy thông tin từ file Config của bạn
            config.setJdbcUrl(Config.getDbUrl());
            config.setUsername(Config.getDbUser());
            config.setPassword(Config.getDbPassword());

            // Thêm các cài đặt quan trọng cho MySQL
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            config.addDataSourceProperty("useServerPrepStmts", "true");
            config.addDataSourceProperty("useLocalSessionState", "true");
            config.addDataSourceProperty("rewriteBatchedStatements", "true");
            config.addDataSourceProperty("cacheResultSetMetadata", "true");
            config.addDataSourceProperty("cacheServerConfiguration", "true");
            config.addDataSourceProperty("elideSetAutoCommits", "true");
            config.addDataSourceProperty("maintainTimeStats", "false");

            // Cấu hình kích thước pool
            config.setMaximumPoolSize(10); // Tối đa 10 kết nối
            config.setMinimumIdle(5);      // Luôn giữ 5 kết nối nhàn rỗi
            config.setConnectionTimeout(30000); // 30 giây timeout để lấy kết nối
            config.setIdleTimeout(600000);      // 10 phút timeout cho kết nối nhàn rỗi
            config.setMaxLifetime(1800000);     // 30 phút tuổi thọ tối đa của kết nối

            // Khởi tạo 'hồ bơi'
            dataSource = new HikariDataSource(config);

            LoggerUtil.info("Database connection pool initialized successfully.");

        } catch (Exception e) {
            LoggerUtil.error("Failed to initialize database connection pool", e);
            // Ném lỗi nghiêm trọng để dừng server nếu không kết nối được DB
            throw new RuntimeException("Could not initialize database pool", e);
        }
    }

    /**
     * Get database connection
     * Phương thức này giờ sẽ 'mượn' một kết nối từ pool.
     */
    public static Connection getConnection() throws SQLException {
        // Không cần log "Connecting..." ở đây nữa
        return dataSource.getConnection();
    }

    /**
     * Close database connection pool
     * Chỉ gọi hàm này KHI TẮT SERVER (ví dụ trong ServerMain.java)
     */
    public static void closeConnection() {
        if (dataSource != null) {
            dataSource.close();
            LoggerUtil.info("Database connection pool closed");
        }
    }

    /**
     * Test database connection
     * Sửa lại để test bằng cách mượn và trả 1 kết nối
     */
    public static boolean testConnection() {
        // Dùng try-with-resources, nó sẽ tự động trả kết nối về pool
        try (Connection conn = getConnection()) {
            boolean isValid = conn.isValid(2); // 2 giây timeout
            if (isValid) {
                LoggerUtil.info("Database connection test: SUCCESS");
            } else {
                LoggerUtil.warn("Database connection test: FAILED");
            }
            return isValid;
        } catch (SQLException e) {
            LoggerUtil.error("Database connection test: ERROR", e);
            return false;
        }
    }

    /**
     * Main method for testing connection (giữ nguyên)
     */
    public static void main(String[] args) {
        System.out.println("Testing database connection...");
        System.out.println("Database URL: " + Config.getDbUrl());
        System.out.println("Database User: " + Config.getDbUser());

        if (testConnection()) {
            System.out.println("✓ Connection successful!");
        } else {
            System.out.println("✗ Connection failed!");
        }

        closeConnection(); // Đóng pool sau khi test xong
    }
}