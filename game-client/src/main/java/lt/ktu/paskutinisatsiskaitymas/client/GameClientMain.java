package lt.ktu.paskutinisatsiskaitymas.client;

import javax.swing.SwingUtilities;

/** Independent desktop process. Optional positional arguments prefill address and nickname. */
public final class GameClientMain {
    private GameClientMain() { }

    public static void main(String[] args) {
        if (args.length > 2) {
            throw new IllegalArgumentException("Usage: java -jar game-client.jar [server-address] [nickname]");
        }
        String address = args.length > 0 ? args[0] : "ws://localhost:8080/game";
        String nickname = args.length > 1 ? args[1] : "Player";
        // Pixel fonts must not be smoothed; set before the first Swing component exists.
        System.setProperty("awt.useSystemAAFontSettings", "off");
        System.setProperty("swing.aatext", "false");
        AssetManager.getInstance();
        SwingUtilities.invokeLater(() -> {
            KtuTheme.install();
            new ConnectionWindow(address, nickname).setVisible(true);
        });
    }
}
