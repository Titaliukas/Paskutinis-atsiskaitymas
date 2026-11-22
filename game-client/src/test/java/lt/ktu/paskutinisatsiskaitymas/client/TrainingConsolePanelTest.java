package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleRequest;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleResult;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrainingConsolePanelTest {
    @Test
    void enterSubmitsGameCommandsOrClearsLocallyAndEscapeCloses() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> sent = new ArrayList<>();
            AtomicBoolean closed = new AtomicBoolean();
            var panel = new TrainingConsolePanel(sent::add, () -> closed.set(true));
            var layout = (BorderLayout) panel.getLayout();
            var field = (JTextField) layout.getLayoutComponent(BorderLayout.SOUTH);
            var scroll = (JScrollPane) layout.getLayoutComponent(BorderLayout.CENTER);
            var output = (JTextArea) scroll.getViewport().getView();
            assertFalse(panel.isVisible());
            String openingPrompt = output.getText();

            field.setText("  stat speed 175  ");
            field.postActionEvent();
            assertEquals(List.of("stat speed 175"), sent);
            assertEquals("", field.getText());
            panel.showResult(new ConsoleResult(true, "speed set to 175%"));
            assertTrue(output.getText().contains("speed set to 175%"));

            field.setText("x".repeat(ConsoleRequest.MAX_LINE_LENGTH + 1));
            field.postActionEvent();
            assertEquals(1, sent.size());
            assertTrue(output.getText().contains("at most " + ConsoleRequest.MAX_LINE_LENGTH));

            for (String clear : List.of("clear", "  / ClEaR  ")) {
                panel.showResult(new ConsoleResult(true, "Previous result"));
                field.setText(clear);
                field.postActionEvent();
                assertEquals(openingPrompt, output.getText());
                assertEquals("", field.getText());
            }
            assertEquals(List.of("stat speed 175"), sent);

            var escape = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
            Object close = panel.getInputMap(TrainingConsolePanel.WHEN_IN_FOCUSED_WINDOW).get(escape);
            panel.getActionMap().get(close).actionPerformed(new ActionEvent(panel, 0, "escape"));
            assertTrue(closed.get());
        });
    }
}
