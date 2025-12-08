package org.example.danbainoso.server;

import org.example.danbainoso.database.DatabaseConnection;
import org.example.danbainoso.database.DatabaseMigration;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public class ServerMain {
    public static void main(String[] args) {
        try {
            LoggerUtil.info("===========================================");
            LoggerUtil.info("Starting {} Server v{}", Config.getAppName(), Config.getAppVersion());
            LoggerUtil.info("===========================================");

            // Set RMI hostname (IP mà client sẽ kết nối đến)
            String rmiHostname = Config.getRmiServerHost();
            System.setProperty("java.rmi.server.hostname", rmiHostname);
            LoggerUtil.info("RMI hostname set to: {}", rmiHostname);

            // Test database
            LoggerUtil.info("Testing database connection...");
            if (!DatabaseConnection.testConnection()) {
                LoggerUtil.error("Database connection failed! Server cannot start.");
                System.exit(1);
            }
            LoggerUtil.info("✓ Database connection successful");
            
            // Run database migrations
            LoggerUtil.info("Running database migrations...");
            DatabaseMigration.runMigrations();
            LoggerUtil.info("✓ Database migrations completed");

            // Create RMI registry
            int rmiPort = Config.getRmiPort();
            LoggerUtil.info("Creating RMI registry on port {}...", rmiPort);
            Registry registry = LocateRegistry.createRegistry(rmiPort);

            // ✨ Start WebSocket FIRST
            LoggerUtil.info("Starting WebSocket Server...");
            int wsPort = Config.getWebSocketPort();
            WebSocketServer wsServer = new WebSocketServer();
            wsServer.start();
            Thread.sleep(1000); // Wait for WebSocket to start
            LoggerUtil.info("✓ WebSocket Server started on port {}", wsPort);

            // ChatService
            LoggerUtil.info("Initializing Chat Service...");
            ChatServiceImpl chatService = new ChatServiceImpl();
            registry.rebind("ChatService", chatService);
            chatService.setWebSocketServer(wsServer);
            LoggerUtil.info("✓ ChatService bound to registry");

            // VideoService
            LoggerUtil.info("Initializing Video Service...");
            VideoServiceImpl videoService = new VideoServiceImpl();
            registry.rebind("VideoService", videoService);
            videoService.setWebSocketServer(wsServer); // ✨ QUAN TRỌNG
            LoggerUtil.info("✓ VideoService bound to registry");
            LoggerUtil.info("✓ WebSocket integration enabled for VideoService");

            // GroupService
            LoggerUtil.info("Initializing Group Service...");
            GroupServiceImpl groupService = new GroupServiceImpl();
            registry.rebind("GroupService", groupService);
            LoggerUtil.info("✓ GroupService bound to registry");

            // FileService
            LoggerUtil.info("Initializing File Service...");
            FileServiceImpl fileService = new FileServiceImpl();
            registry.rebind("FileService", fileService);
            LoggerUtil.info("✓ FileService bound to registry");

            // UserService
            LoggerUtil.info("Initializing User Service...");
            UserServiceImpl userService = new UserServiceImpl();
            registry.rebind("UserService", userService);
            LoggerUtil.info("✓ UserService bound to registry");

            // FriendService
            LoggerUtil.info("Initializing Friend Service...");
            FriendServiceImpl friendService = new FriendServiceImpl();
            friendService.setWebSocketServer(wsServer);
            registry.rebind("FriendService", friendService);
            LoggerUtil.info("✓ FriendService bound to registry");

            // Server info
            LoggerUtil.info("===========================================");
            LoggerUtil.info("✓✓✓ SERVER IS RUNNING! ✓✓✓");
            LoggerUtil.info("===========================================");
            LoggerUtil.info("RMI Host: {}", Config.getRmiHost());
            LoggerUtil.info("RMI Port: {}", rmiPort);
            LoggerUtil.info("WebSocket Host: {}", Config.getWebSocketHost());
            LoggerUtil.info("WebSocket Port: {}", wsPort);
            LoggerUtil.info("Database: {}", Config.getDbUrl());
            LoggerUtil.info("===========================================");
            LoggerUtil.info("Press Ctrl+C to stop the server");

            Thread.currentThread().join();

        } catch (Exception e) {
            LoggerUtil.error("❌ Unexpected error", e);
            System.err.println("Failed to start server: " + e.getMessage());
            System.exit(1);
        } finally {
            DatabaseConnection.closeConnection();
            LoggerUtil.info("Server stopped");
        }
    }
}