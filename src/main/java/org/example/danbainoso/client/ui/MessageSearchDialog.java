package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.client.MessageSearchService;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.utils.LoggerUtil;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Dialog for searching messages
 */
public class MessageSearchDialog extends Stage {

    private TextField searchField;
    private ListView<Message> resultListView;
    private Label resultCountLabel;
    private Label statsLabel;

    private MessageSearchService searchService;
    private ClientRMI clientRMI;

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("MMM dd, HH:mm");

    public MessageSearchDialog() {
        this.searchService = new MessageSearchService();
        this.clientRMI = ClientRMI.getInstance();

        initUI();
        loadStats();
    }

    private void initUI() {
        setTitle("Search Messages");
        initModality(Modality.NONE);

        VBox root = new VBox(15);
        root.setPadding(new Insets(20));
        root.setPrefSize(600, 500);

        // Header
        Label titleLabel = new Label("🔍 Search Messages");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        // Search box
        HBox searchBox = new HBox(10);
        searchBox.setAlignment(Pos.CENTER_LEFT);

        searchField = new TextField();
        searchField.setPromptText("Search for messages...");
        searchField.setPrefWidth(450);
        searchField.setStyle("-fx-font-size: 14px; -fx-padding: 10;");

        Button searchButton = new Button("Search");
        searchButton.setStyle(
                "-fx-background-color: #2196F3; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-size: 14px; " +
                        "-fx-padding: 10 20;"
        );
        searchButton.setOnAction(e -> performSearch());

        // Enter key to search
        searchField.setOnAction(e -> performSearch());

        searchBox.getChildren().addAll(searchField, searchButton);

        // Result count
        resultCountLabel = new Label("0 results");
        resultCountLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 12px;");

        // Results list
        resultListView = new ListView<>();
        resultListView.setPrefHeight(300);
        resultListView.setCellFactory(param -> new MessageCell());
        VBox.setVgrow(resultListView, Priority.ALWAYS);

        // Stats
        statsLabel = new Label();
        statsLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 12px;");

        // Buttons
        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(Pos.CENTER_RIGHT);

        Button clearButton = new Button("Clear");
        clearButton.setOnAction(e -> clearResults());

        Button closeButton = new Button("Close");
        closeButton.setOnAction(e -> close());

        buttonBox.getChildren().addAll(clearButton, closeButton);

        root.getChildren().addAll(
                titleLabel,
                searchBox,
                resultCountLabel,
                resultListView,
                statsLabel,
                buttonBox
        );

        Scene scene = new Scene(root);
        setScene(scene);
    }

    private void performSearch() {
        String keyword = searchField.getText().trim();

        if (keyword.isEmpty()) {
            return;
        }

        resultCountLabel.setText("Searching...");

        new Thread(() -> {
            try {
                int userId = clientRMI.getCurrentUser().getUserId();
                List<Message> results = searchService.searchMessages(keyword, userId, 1000);

                Platform.runLater(() -> {
                    resultListView.getItems().clear();
                    resultListView.getItems().addAll(results);

                    resultCountLabel.setText(results.size() + " results found");

                    if (results.isEmpty()) {
                        resultCountLabel.setStyle("-fx-text-fill: #f44336; -fx-font-size: 12px;");
                    } else {
                        resultCountLabel.setStyle("-fx-text-fill: #4CAF50; -fx-font-size: 12px; -fx-font-weight: bold;");
                    }
                });

            } catch (Exception e) {
                LoggerUtil.error("Error searching messages", e);
                Platform.runLater(() -> {
                    resultCountLabel.setText("Search failed");
                    resultCountLabel.setStyle("-fx-text-fill: red;");
                });
            }
        }).start();
    }

    private void clearResults() {
        searchField.clear();
        resultListView.getItems().clear();
        resultCountLabel.setText("0 results");
        resultCountLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 12px;");
    }

    private void loadStats() {
        new Thread(() -> {
            try {
                int userId = clientRMI.getCurrentUser().getUserId();
                MessageSearchService.MessageStats stats = searchService.getMessageStats(userId);

                Platform.runLater(() -> {
                    statsLabel.setText(String.format(
                            "Total: %d messages | Sent: %d | Received: %d",
                            stats.totalMessages,
                            stats.sentMessages,
                            stats.receivedMessages
                    ));
                });

            } catch (Exception e) {
                LoggerUtil.error("Error loading stats", e);
            }
        }).start();
    }

    /**
     * Custom cell for message display
     */
    private class MessageCell extends ListCell<Message> {
        @Override
        protected void updateItem(Message msg, boolean empty) {
            super.updateItem(msg, empty);

            if (empty || msg == null) {
                setText(null);
                setGraphic(null);
            } else {
                VBox container = new VBox(5);
                container.setPadding(new Insets(8));

                // Header: sender + date
                HBox header = new HBox(10);
                header.setAlignment(Pos.CENTER_LEFT);

                Label senderLabel = new Label(
                        msg.getSenderName() != null ? msg.getSenderName() : "Unknown"
                );
                senderLabel.setFont(Font.font("System", FontWeight.BOLD, 13));

                Label dateLabel = new Label(
                        msg.getCreatedAt() != null ?
                                msg.getCreatedAt().toLocalDateTime().format(DATE_FORMATTER) : ""
                );
                dateLabel.setStyle("-fx-text-fill: #999; -fx-font-size: 11px;");

                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);

                header.getChildren().addAll(senderLabel, spacer, dateLabel);

                // Content
                Label contentLabel = new Label(msg.getContent());
                contentLabel.setWrapText(true);
                contentLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #333;");

                container.getChildren().addAll(header, contentLabel);

                // Highlight search term
                String searchTerm = searchField.getText().toLowerCase();
                if (!searchTerm.isEmpty() && msg.getContent().toLowerCase().contains(searchTerm)) {
                    container.setStyle("-fx-background-color: #FFF9C4; -fx-background-radius: 5;");
                }

                setGraphic(container);
            }
        }
    }
}