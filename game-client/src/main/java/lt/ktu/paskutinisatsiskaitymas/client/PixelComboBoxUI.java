package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.plaf.basic.BasicComboBoxRenderer;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;

/** Dropdown with a square frame, a pixel-drawn arrow and no focus highlight. */
final class PixelComboBoxUI extends BasicComboBoxUI {
    @Override
    public void installUI(JComponent component) {
        super.installUI(component);
        comboBox.setBorder(BorderFactory.createLineBorder(KtuTheme.FRAME, 3));
        comboBox.setBackground(KtuTheme.PANEL);
        comboBox.setForeground(Color.WHITE);
        comboBox.setFont(KtuTheme.heading(16f));
        comboBox.setRenderer(new BasicComboBoxRenderer.UIResource() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
                setFont(KtuTheme.heading(16f));
                return this;
            }
        });
    }

    @Override
    protected JButton createArrowButton() {
        return new ArrowButton();
    }

    @Override
    protected ComboPopup createPopup() {
        return new BasicComboPopup(comboBox) {
            @Override
            protected void configurePopup() {
                super.configurePopup();
                setBorder(BorderFactory.createLineBorder(KtuTheme.FRAME, 3));
            }
        };
    }

    @Override
    public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
        g.setColor(comboBox.isEnabled() ? KtuTheme.PANEL : KtuTheme.NAVY);
        g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
    }

    /** Draws the selected value without the selection colours Swing normally uses for a focused combo. */
    @Override
    public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
        @SuppressWarnings("unchecked")
        ListCellRenderer<Object> renderer = comboBox.getRenderer();
        Component component = renderer.getListCellRendererComponent(listBox, comboBox.getSelectedItem(),
                -1, false, false);
        component.setFont(comboBox.getFont());
        component.setForeground(comboBox.isEnabled() ? Color.WHITE : KtuTheme.DIM);
        component.setBackground(comboBox.isEnabled() ? KtuTheme.PANEL : KtuTheme.NAVY);
        currentValuePane.paintComponent(g, component, comboBox, bounds.x, bounds.y, bounds.width,
                bounds.height, false);
    }

    /** Square button with a stepped triangle. */
    private static final class ArrowButton extends JButton {
        private static final int PIXEL = 3;

        private ArrowButton() {
            setBorderPainted(false);
            setContentAreaFilled(false);
            setFocusable(false);
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(34, 34);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(isEnabled() ? KtuTheme.ROYAL : KtuTheme.FRAME);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(isEnabled() ? Color.WHITE : KtuTheme.DIM);
            int[] widths = {7, 5, 3, 1};
            int top = (getHeight() - widths.length * PIXEL) / 2;
            for (int row = 0; row < widths.length; row++) {
                int width = widths[row] * PIXEL;
                g.fillRect((getWidth() - width) / 2, top + row * PIXEL, width, PIXEL);
            }
        }
    }
}
