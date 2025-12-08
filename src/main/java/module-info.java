module org.example.danbainoso {
    // JavaFX modules
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.media;

    // RMI (built-in)
    requires java.rmi;

    // Database

    // Logging
    requires ch.qos.logback.classic;
    requires ch.qos.logback.core;

    // BCrypt
    requires jbcrypt;

    // Gson
    requires com.google.gson;
    requires com.zaxxer.hikari;
    requires java.sql;
    requires org.java_websocket;
    requires org.bytedeco.javacv;
    requires org.bytedeco.opencv;
    requires org.apache.commons.io;
    requires webcam.capture;
    requires org.json;
    requires java.net.http;
    requires javafx.swing;


    // Open packages for JavaFX FXML
    opens org.example.danbainoso.client.ui to javafx.fxml;
    opens org.example.danbainoso.shared.models to javafx.base;

    // Export packages
    exports org.example.danbainoso.client;
    exports org.example.danbainoso.client.ui;
    exports org.example.danbainoso.server;
    exports org.example.danbainoso.shared;
    exports org.example.danbainoso.shared.models;
    exports org.example.danbainoso.database;
    exports org.example.danbainoso.utils;
}