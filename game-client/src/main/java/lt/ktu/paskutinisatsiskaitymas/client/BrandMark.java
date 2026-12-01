package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** The KTU mark with the game title, shown top-left while no room header is displayed. */
final class BrandMark extends JPanel {
    BrandMark() {
        super(new FlowLayout(FlowLayout.LEFT, 12, 0));
        setOpaque(false);
        add(new KtuLogo(2));
        JPanel title = new JPanel(new GridLayout(2, 1));
        title.setOpaque(false);
        for (String line : new String[] {"Paskutinis", "atsiskaitymas"}) {
            JLabel word = new JLabel(line);
            word.setFont(KtuTheme.heading(16f));
            word.setForeground(Color.WHITE);
            title.add(word);
        }
        add(title);
    }
}
