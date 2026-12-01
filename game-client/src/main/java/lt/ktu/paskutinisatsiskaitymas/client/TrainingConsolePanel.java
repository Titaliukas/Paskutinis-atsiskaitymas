package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.border.TitledBorder;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleRequest;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleResult;

/** Displays Training command feedback and forwards input to the server. EDT only. */
final class TrainingConsolePanel extends JPanel {
    private static final int MAX_LOG_ENTRIES = 30;
    private final JTextArea output = new JTextArea(4, 0);
    private final JTextField command = new JTextField();
    private final Deque<String> log = new ArrayDeque<>();

    TrainingConsolePanel(Predicate<String> send, Runnable close) {
        super(new BorderLayout(0, 4));
        TitledBorder titled = BorderFactory.createTitledBorder(BorderFactory.createLineBorder(KtuTheme.FRAME, 3), "Training console");
        titled.setTitleFont(KtuTheme.heading(16f));
        titled.setTitleColor(KtuTheme.PERIWINKLE);
        setBorder(titled);
        Font font = KtuTheme.body(24f);
        output.setFont(font);
        output.setEditable(false);
        output.setBackground(KtuTheme.NAVY);
        output.setForeground(KtuTheme.TEXT);
        output.setFocusable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        add(new JScrollPane(output), BorderLayout.CENTER);
        command.setFont(font);
        command.getAccessibleContext().setAccessibleName("Training command");
        command.addActionListener(event -> submit(send));
        add(command, BorderLayout.SOUTH);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeConsole");
        getActionMap().put("closeConsole", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                close.run();
            }
        });
        clear();
        setVisible(false);
    }

    void focusCommand() {
        command.requestFocusInWindow();
    }

    void clear() {
        command.setText("");
        log.clear();
        append("Type help for game commands or clear to erase the console history. Enter submits. Esc closes.");
    }

    void showResult(ConsoleResult result) {
        append(result.success() ? result.message() : "Rejected — " + result.message());
    }

    private void submit(Predicate<String> send) {
        String line = command.getText().strip();
        if (line.isEmpty()) {
            return;
        }
        if (line.length() > ConsoleRequest.MAX_LINE_LENGTH) {
            append("Commands can be at most " + ConsoleRequest.MAX_LINE_LENGTH + " characters");
            return;
        }
        String commandName = line.startsWith("/") ? line.substring(1).stripLeading() : line;
        if (commandName.equalsIgnoreCase("clear")) {
            clear();
            return;
        }
        if (!send.test(line)) {
            append("Wait for the game to be ready, then try again");
            return;
        }
        command.setText("");
        append("> " + line);
    }

    private void append(String line) {
        if (log.size() == MAX_LOG_ENTRIES) {
            log.removeFirst();
        }
        log.addLast(line);
        output.setText(String.join("\n", log));
        output.setCaretPosition(output.getDocument().getLength());
    }
}
