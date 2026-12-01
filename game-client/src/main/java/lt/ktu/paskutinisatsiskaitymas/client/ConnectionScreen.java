package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** First screen: dithered backdrop with the server address and Connect. EDT only. */
final class ConnectionScreen extends PixelBackdrop {
    private final JTextField address;
    private final PixelButton connect = new PixelButton("Connect", PixelButton.Variant.ACCENT);

    ConnectionScreen(String initialAddress, Runnable onConnect) {
        super(new GridBagLayout(), KtuTheme.BACKDROP, 7);
        address = new JTextField(initialAddress, 40);
        address.getAccessibleContext().setAccessibleName("Server address");
        PixelPanel card = new PixelPanel(new BorderLayout(0, 10), Color.WHITE, KtuTheme.CRIMSON);
        JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        header.setOpaque(false);
        header.add(new KtuLogo(3));
        JPanel title = new JPanel(new GridLayout(2, 1));
        title.setOpaque(false);
        for (String line : new String[] {"Paskutinis", "atsiskaitymas"}) {
            JLabel word = new JLabel(line);
            word.setFont(KtuTheme.heading(24f));
            word.setForeground(Color.WHITE);
            title.add(word);
        }
        header.add(title);
        card.add(header, BorderLayout.NORTH);
        JPanel form = new JPanel(new BorderLayout(0, 4));
        form.setOpaque(false);
        JLabel label = new JLabel("Server address");
        label.setForeground(KtuTheme.PERIWINKLE);
        label.setLabelFor(address);
        form.add(label, BorderLayout.NORTH);
        form.add(address, BorderLayout.CENTER);
        JLabel hint = new JLabel("Connect to a server to browse available rooms.");
        hint.setFont(KtuTheme.body(18f));
        form.add(hint, BorderLayout.SOUTH);
        card.add(form, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        actions.add(connect);
        card.add(actions, BorderLayout.SOUTH);
        add(card, new GridBagConstraints(0, 0, 1, 1, 0, 0, GridBagConstraints.CENTER,
                GridBagConstraints.NONE, new Insets(0, 0, 0, 0), 0, 0));
        connect.addActionListener(event -> onConnect.run());
        address.addActionListener(event -> connect.doClick());
    }

    String address() {
        return address.getText();
    }

    /** The address can only change while no connection exists. */
    void setOffline(boolean offline) {
        address.setEnabled(offline);
        connect.setEnabled(offline);
    }
}
