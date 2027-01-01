package view;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Optional;

/**
 * The print window of the game: it stands in place of the print window of the computer, in the look of the game.
 * It shows the first page of what is printed as a small picture, the printers of the computer in a list, and how
 * many copies are printed between a minus and a plus key. The window only returns the choice; the report screen
 * sends the pages to the printer.
 */
final class PrintWindow {

    /** The most copies one print sends. */
    static final int MOST_COPIES = 20;
    private static final Color BLUE = new Color(0x3B82F6);
    private static final Color SKY = new Color(0x7DD3FC);

    private PrintWindow() {
    }

    /**
     * What was chosen in the window.
     *
     * @param printer the place of the chosen printer in the list that was shown
     * @param copies  how many copies are printed
     */
    record Choice(int printer, int copies) {
    }

    /**
     * Shows the window and waits until it is closed.
     *
     * @param parent   a component of the screen the window stands over
     * @param title    the title of what is printed
     * @param first    the first page as a picture, or {@code null} if there is none to show
     * @param pages    how many pages are printed
     * @param printers the names of the printers of the computer, never empty
     * @param usual    the place of the printer the computer uses when none is chosen
     * @return the choice after Print, or empty after Cancel
     */
    static Optional<Choice> ask(Component parent, String title, BufferedImage first, int pages, List<String> printers,
                                int usual) {
        String heading = Assets.Texts.get("print.title");
        JDialog dialog = SaveWindows.dialog(parent, heading);
        float s = SaveWindows.scale(parent);
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(Math.round(18 * s),
                Math.round(30 * s), Math.round(22 * s), Math.round(30 * s)));
        int[] copies = {1};
        boolean[] print = {false};
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        card.add(SaveWindows.ribbon(heading, BLUE, SKY, s), c);
        c.gridy++;
        c.insets = new Insets(12, 0, 12, 0);
        JLabel what = new JLabel(Assets.Texts.get("print.what", title, pages), SwingConstants.CENTER);
        what.setFont(Theme.Fonts.BASE);
        what.setForeground(Keys.text());
        card.add(what, c);

        // The first page, small, on the side where reading starts.
        c.gridy++;
        c.gridwidth = 1;
        c.insets = new Insets(0, 0, 0, Math.round(22 * s));
        c.anchor = GridBagConstraints.PAGE_START;
        card.add(new Sheet(first, s), c);

        JPanel choices = new JPanel(new GridBagLayout());
        choices.setOpaque(false);
        GridBagConstraints k = new GridBagConstraints();
        k.gridx = 0;
        k.gridy = 0;
        k.anchor = GridBagConstraints.LINE_START;
        k.fill = GridBagConstraints.HORIZONTAL;
        k.weightx = 1;
        choices.add(caption("print.printer"), k);
        JComboBox<String> list = new JComboBox<>(printers.toArray(String[]::new));
        list.setName("printers");
        list.setFont(Theme.Fonts.baseFont(13f * s, true));
        list.setSelectedIndex(Math.max(0, Math.min(printers.size() - 1, usual)));
        HistoryPanel.stylePill(list);
        list.setOpaque(false);
        list.setPreferredSize(new Dimension(Math.round(300 * s), list.getPreferredSize().height));
        k.gridy++;
        k.insets = new Insets(4, 0, 16, 0);
        choices.add(list, k);
        k.gridy++;
        k.insets = new Insets(0, 0, 0, 0);
        choices.add(caption("print.copies"), k);

        JLabel number = PlayerParts.comic("1", 30f, BLUE);
        number.setHorizontalAlignment(SwingConstants.CENTER);
        Widgets.Button minus = PlayerParts.key("\u2212", new Color(0xE83E8C), new Color(0xFF8FC8), 22f);
        Widgets.Button plus = PlayerParts.key("+", new Color(0x16A34A), new Color(0x34D399), 22f);
        minus.setName("printLess");
        plus.setName("printMore");
        minus.getAccessibleContext().setAccessibleName(Assets.Texts.get("print.less"));
        plus.getAccessibleContext().setAccessibleName(Assets.Texts.get("print.more"));
        Runnable show = () -> {
            number.setText(String.valueOf(copies[0]));
            minus.setEnabled(copies[0] > 1);
            plus.setEnabled(copies[0] < MOST_COPIES);
        };
        minus.addActionListener(e -> {
            copies[0] = Math.max(1, copies[0] - 1);
            show.run();
        });
        plus.addActionListener(e -> {
            copies[0] = Math.min(MOST_COPIES, copies[0] + 1);
            show.run();
        });
        // The row keeps its order in every language: less on the left, more on the right, as a number line.
        JPanel row = new JPanel(new GridBagLayout()) {
            @Override
            public void setComponentOrientation(java.awt.ComponentOrientation direction) {
                super.setComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
            }

            @Override
            public void applyComponentOrientation(java.awt.ComponentOrientation direction) {
                super.applyComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
            }
        };
        row.setOpaque(false);
        GridBagConstraints r = new GridBagConstraints();
        r.gridy = 0;
        r.gridx = 0;
        row.add(minus, r);
        r.gridx = 1;
        r.insets = new Insets(0, 18, 0, 18);
        number.setPreferredSize(new Dimension(Math.round(56 * s), number.getPreferredSize().height));
        row.add(number, r);
        r.gridx = 2;
        r.insets = new Insets(0, 0, 0, 0);
        row.add(plus, r);
        k.gridy++;
        k.fill = GridBagConstraints.NONE;
        k.insets = new Insets(6, 0, 0, 0);
        choices.add(row, k);
        k.gridy++;
        k.weighty = 1;
        choices.add(new JLabel(), k);
        c.gridx = 1;
        c.insets = new Insets(0, 0, 0, 0);
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        card.add(choices, c);

        Widgets.Button cancel = PlayerParts.key(Assets.Texts.get("common.cancel"), new Color(0x64748B),
                new Color(0x94A3B8), 15f);
        Widgets.Button go = PlayerParts.key(Assets.Texts.get("print.go"), BLUE, SKY, 15f);
        cancel.setName("printCancel");
        go.setName("printGo");
        cancel.addActionListener(e -> dialog.dispose());
        go.addActionListener(e -> {
            print[0] = true;
            dialog.dispose();
        });
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        keys.setOpaque(false);
        keys.add(cancel);
        keys.add(go);
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(18, 0, 0, 0);
        card.add(keys, c);
        card.setBorder(BorderFactory.createEmptyBorder());
        show.run();
        // The window opens with Print in reach of the Enter key, not with the list of printers marked.
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                go.requestFocusInWindow();
            }
        });
        SaveWindows.show(dialog, parent, card, go, () -> { }, heading);
        return print[0] ? Optional.of(new Choice(Math.max(0, list.getSelectedIndex()), copies[0])) : Optional.empty();
    }

    private static JLabel caption(String key) {
        JLabel label = new JLabel(Assets.Texts.get(key));
        label.setFont(Theme.Fonts.SMALL);
        label.setForeground(Theme.textMuted());
        return label;
    }

    /** The first page as a small sheet of paper with a soft shadow. */
    private static final class Sheet extends JComponent {

        private final BufferedImage page;
        private final int wide;
        private final int high;

        Sheet(BufferedImage page, float scale) {
            this.page = page;
            int most = Math.round(190 * scale);
            double shape = page == null ? 1.414 : (double) page.getHeight() / page.getWidth();
            wide = shape > 1 ? (int) Math.round(most / shape) : most;
            high = shape > 1 ? most : (int) Math.round(most * shape);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(wide + 6, high + 6);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setColor(new Color(0, 0, 0, 70));
            g2.fill(new RoundRectangle2D.Double(5, 5, wide, high, 8, 8));
            RoundRectangle2D sheet = new RoundRectangle2D.Double(1, 1, wide, high, 8, 8);
            g2.setColor(Color.WHITE);
            g2.fill(sheet);
            if (page != null) {
                g2.setClip(sheet);
                g2.drawImage(ShopArt.smaller(page, Math.max(wide, high) * 2), 1, 1, wide, high, null);
                g2.setClip(null);
            }
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new java.awt.BasicStroke(2f));
            g2.draw(sheet);
            g2.dispose();
        }
    }
}
