package view;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * The Filter key of the game: a white pill with a funnel and an arrow. Its list opens under it and holds one or
 * more parts, each a small caption over its choices as pills, one of which is chosen (what to show, the order).
 * The Panther Shop and the page of the players use the same key, so filtering looks and works the same everywhere.
 */
final class FilterKey extends JButton {

    private static final Color INK = PlayerParts.INK;

    /**
     * One part of the list.
     *
     * @param caption  the small caption over the choices
     * @param names    the name of the pill of each choice, for the tests and for reading aloud
     * @param labels   what each choice says
     * @param chosen   gives the place of the choice that is chosen now
     * @param onChoose told the place of a choice that was pressed
     */
    record Part(String caption, List<String> names, List<String> labels, IntSupplier chosen, IntConsumer onChoose) {
    }

    private final JPopupMenu list = new JPopupMenu();
    private final List<Part> parts;
    private final List<List<ReportParts.Pill>> pills = new ArrayList<>();

    /**
     * @param text  the word on the key
     * @param name  the name of the key
     * @param parts the parts of its list, from the top
     */
    FilterKey(String text, String name, List<Part> parts) {
        this(text, name, parts, false);
    }

    /** The color of the face of the key; white unless a screen gives it one of its own. */
    private Color faceColor = Color.WHITE;

    /**
     * @param color the color of the face of the key
     */
    void setFace(Color color) {
        faceColor = color;
        repaint();
    }

    /** {@code true} for a key that orders a list: it carries two small arrows in the place of the funnel. */
    private final boolean orders;

    /**
     * @param text   the word on the key
     * @param name   the name of the key, for the tests
     * @param parts  the parts of its list
     * @param orders {@code true} for a key that orders a list, {@code false} for one that filters it
     */
    FilterKey(String text, String name, List<Part> parts, boolean orders) {
        super(text);
        this.orders = orders;
        this.parts = List.copyOf(parts);
        setName(name);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setFont(Theme.Fonts.baseFont(13.5f, true));
        setForeground(INK);
        setBorder(BorderFactory.createEmptyBorder(6, 30, 6, 34));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        // One column: every caption and key in a row of its own, whole, starting where reading starts. The list
        // has the face of the cards of the look that is on, so its keys read well in the dark look too.
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(Keys.face());
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(INK, 2, true),
                BorderFactory.createEmptyBorder(10, 12, 12, 12)));
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.gridy = 0;
        row.anchor = GridBagConstraints.LINE_START;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.weightx = 1;
        for (int p = 0; p < this.parts.size(); p++) {
            Part part = this.parts.get(p);
            row.insets = new Insets(p == 0 ? 0 : 12, 0, 0, 0);
            panel.add(caption(part.caption()), row);
            List<ReportParts.Pill> own = new ArrayList<>();
            for (int i = 0; i < part.labels().size(); i++) {
                int place = i;
                ReportParts.Pill pill = new ReportParts.Pill(part.labels().get(i), new Color(0xC4B5FD));
                pill.setName(part.names().get(i));
                pill.setAlignmentX(Component.LEFT_ALIGNMENT);
                pill.addActionListener(e -> {
                    part.onChoose().accept(place);
                    mark();
                });
                own.add(pill);
                row.gridy++;
                row.insets = new Insets(6, 0, 0, 0);
                panel.add(pill, row);
            }
            pills.add(own);
            row.gridy++;
        }
        list.setBorder(BorderFactory.createEmptyBorder());
        // The list is exactly its panel: no strip of the pop-up's own grey shows beside it.
        list.setLayout(new BorderLayout());
        list.setBackground(Keys.face());
        list.add(panel, BorderLayout.CENTER);
        // The list closes when its page is left.
        addHierarchyListener(e -> {
            if (!isShowing() && list.isVisible()) {
                list.setVisible(false);
            }
        });
        addActionListener(e -> {
            mark();
            // The list follows the direction of the language and opens under the key, from the edge where
            // reading starts.
            list.applyComponentOrientation(getComponentOrientation());
            int width = list.getPreferredSize().width;
            // The list opens right under its key, its middle under the middle of the key.
            list.show(this, (getWidth() - width) / 2, getHeight() + 2);
        });
    }

    private static JLabel caption(String text) {
        JLabel label = PlayerParts.label(text.toUpperCase(Locale.ROOT), 10f, true, PlayerParts.PURPLE);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    /**
     * Picks a choice, as a press on its pill in the list does.
     *
     * @param part  the place of the part in the list
     * @param place the place of the choice in that part
     */
    void pick(int part, int place) {
        pills.get(part).get(place).doClick();
    }

    /**
     * @param part the place of a part in the list
     * @return the place of the choice that is marked as chosen in that part, or -1 if none is
     */
    int marked(int part) {
        for (int i = 0; i < pills.get(part).size(); i++) {
            if (pills.get(part).get(i).isChosen()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Marks in every part the choice that is chosen now.
     */
    void mark() {
        for (int p = 0; p < parts.size(); p++) {
            int chosen = parts.get(p).chosen().getAsInt();
            for (int i = 0; i < pills.get(p).size(); i++) {
                pills.get(p).get(i).setChosen(i == chosen);
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double h = getHeight() - 3;
        RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, h, h);
        g2.setColor(faceColor);
        g2.fill(face);
        g2.setColor(INK);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(face);
        boolean ltr = getComponentOrientation().isLeftToRight();
        // The funnel where reading starts, the arrow at the other end.
        double fx = ltr ? 13 : getWidth() - 25;
        double cy = getHeight() / 2.0;
        Path2D funnel = new Path2D.Double();
        funnel.moveTo(fx, cy - 5);
        funnel.lineTo(fx + 12, cy - 5);
        funnel.lineTo(fx + 7.5, cy);
        funnel.lineTo(fx + 7.5, cy + 5);
        funnel.lineTo(fx + 4.5, cy + 3.5);
        funnel.lineTo(fx + 4.5, cy);
        funnel.closePath();
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (orders) {
            // An arrow up and an arrow down, side by side: the sign of putting a list in order.
            Path2D sign = new Path2D.Double();
            sign.moveTo(fx + 3, cy + 5);
            sign.lineTo(fx + 3, cy - 5);
            sign.moveTo(fx, cy - 2);
            sign.lineTo(fx + 3, cy - 5);
            sign.lineTo(fx + 6, cy - 2);
            sign.moveTo(fx + 10, cy - 5);
            sign.lineTo(fx + 10, cy + 5);
            sign.moveTo(fx + 7, cy + 2);
            sign.lineTo(fx + 10, cy + 5);
            sign.lineTo(fx + 13, cy + 2);
            g2.draw(sign);
        } else {
            g2.draw(funnel);
        }
        double ax = ltr ? getWidth() - 22 : 12;
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(ax, cy - 2.5);
        arrow.lineTo(ax + 4.5, cy + 2.5);
        arrow.lineTo(ax + 9, cy - 2.5);
        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(arrow);
        g2.dispose();
        super.paintComponent(g);
    }
}
