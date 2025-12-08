package org.example.danbainoso.database;

import org.example.danbainoso.utils.LoggerUtil;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Database Migration Utility
 * Handles schema updates for existing databases
 */
public class DatabaseMigration {

    /**
     * Run all necessary migrations
     */
    public static void runMigrations() {
        LoggerUtil.info("Starting database migrations...");
        
        migrateMessageTypeEnum();
        
        LoggerUtil.info("Database migrations completed");
    }

    /**
     * Migration: Add 'system' to message_type enum
     */
    private static void migrateMessageTypeEnum() {
        try (Connection conn = DatabaseConnection.getConnection()) {
            
            // Check if 'system' already exists in enum
            String checkSql = "SHOW COLUMNS FROM messages LIKE 'message_type'";
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(checkSql)) {
                
                if (rs.next()) {
                    String type = rs.getString("Type");
                    
                    if (type.contains("'system'")) {
                        LoggerUtil.info("✓ Migration skipped: 'system' already exists in message_type enum");
                        return;
                    }
                }
            }
            
            // Add 'system' to enum
            LoggerUtil.info("Running migration: Adding 'system' to message_type enum...");
            
            String alterSql = "ALTER TABLE messages " +
                    "MODIFY COLUMN message_type ENUM('text', 'image', 'file', 'video_call', 'system') DEFAULT 'text'";
            
            try (Statement stmt = conn.createStatement()) {
                stmt.executeUpdate(alterSql);
                LoggerUtil.info("✓ Migration completed: 'system' added to message_type enum");
            }
            
        } catch (Exception e) {
            LoggerUtil.error("Failed to migrate message_type enum", e);
            LoggerUtil.warn("Please run migration manually: ALTER TABLE messages MODIFY COLUMN message_type ENUM('text', 'image', 'file', 'video_call', 'system') DEFAULT 'text';");
        }
    }
    
    /**
     * Check database version and schema
     */
    public static void checkDatabaseSchema() {
        try (Connection conn = DatabaseConnection.getConnection()) {
            LoggerUtil.info("Checking database schema...");
            
            // Check messages table
            String sql = "SHOW COLUMNS FROM messages LIKE 'message_type'";
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                
                if (rs.next()) {
                    String type = rs.getString("Type");
                    LoggerUtil.info("message_type column: {}", type);
                }
            }
            
        } catch (Exception e) {
            LoggerUtil.error("Failed to check database schema", e);
        }
    }
}

