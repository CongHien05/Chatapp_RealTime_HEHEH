package org.example.danbainoso.client.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.stage.Popup;
import org.example.danbainoso.shared.models.MessageReaction;

import java.util.function.Consumer;

/**
 * Popup picker for emoji reactions
 */
public class ReactionPicker extends Popup {

    private static final String[] REACTIONS = {
            MessageReaction.LIKE,
            MessageReaction.LOVE,
            MessageReaction.LAUGH,
            MessageReaction.WOW,
            MessageReaction.SAD,
            MessageReaction.ANGRY,
            MessageReaction.FIRE,
            MessageReaction.PARTY
    };

    public ReactionPicker(Consumer<String> onReactionSelected) {
        HBox container = new HBox(5);
        container.setStyle(
                "-fx-background-color: white; " +
                        "-fx-background-radius: 25; " +
                        "-fx-padding: 8; " +
                        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.2), 8, 0, 0, 2);"
        );
        container.setAlignment(Pos.CENTER);

        // Create reaction buttons
        for (String emoji : REACTIONS) {
            Button button = new Button(emoji);
            button.setStyle(
                    "-fx-background-color: transparent; " +
                            "-fx-font-size: 24px; " +
                            "-fx-cursor: hand; " +
                            "-fx-padding: 5;"
            );

            // Hover effect
            button.setOnMouseEntered(e ->
                    button.setStyle(
                            "-fx-background-color: #f0f0f0; " +
                                    "-fx-background-radius: 20; " +
                                    "-fx-font-size: 28px; " +
                                    "-fx-cursor: hand; " +
                                    "-fx-padding: 5;"
                    )
            );

            button.setOnMouseExited(e ->
                    button.setStyle(
                            "-fx-background-color: transparent; " +
                                    "-fx-font-size: 24px; " +
                                    "-fx-cursor: hand; " +
                                    "-fx-padding: 5;"
                    )
            );

            button.setOnAction(e -> {
                onReactionSelected.accept(emoji);
                hide();
            });

            container.getChildren().add(button);
        }

        getContent().add(container);
        setAutoHide(true);
    }
}