package view;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The picker of the worlds in Settings: two worlds on a page, an arrow on each side to turn the page, and a dot for
 * every page under them. There is nothing to drag.
 */
final class WorldPicker extends JPanel {

    /** How many worlds one page shows. */
    static final int ON_A_PAGE = 2;

    private static final Color INK = new Color(0x24203A);

    private final Map<Worlds.World, Keys.Chip> keys = new EnumMap<>(Worlds.World.class);
    private final JPanel shown = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
    private final Arrow back;
    private final Arrow ahead;
    private final Dots dots;
    private int page;
    private Consumer<Worlds.World> onChoice = world -> {
    };

    /**
     * @param face   the face of the chosen key
     * @param side   the side under a key
     * @param chosen the world that is chosen now; its page is the one that opens
     */
    WorldPicker(Color face, Color side, Worlds.World chosen) {
        setOpaque(false);
        setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS));
        ButtonGroup group = new ButtonGroup();
        for (Worlds.World world : Worlds.World.values()) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.get("world." + world.name()), face, side, false);
            key.setName("world" + world.name());
            key.getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.name.world") + ": " + key.getText());
            key.setSelected(world == chosen);
            key.addActionListener(e -> onChoice.accept(world));
            group.add(key);
            keys.put(world, key);
        }
        back = new Arrow(false, face);
        ahead = new Arrow(true, face);
        back.addActionListener(e -> turnTo(page - 1));
        ahead.addActionListener(e -> turnTo(page + 1));
        dots = new Dots(face);
        shown.setOpaque(false);
        shown.setLayout(new FlowLayout(FlowLayout.CENTER, 6, 2));
        // The arrows keep their places at the two ends, whatever the names of the worlds are.
        JPanel line = new JPanel(new java.awt.BorderLayout(4, 0));
        line.setOpaque(false);
        line.add(back, java.awt.BorderLayout.LINE_START);
        line.add(shown, java.awt.BorderLayout.CENTER);
        line.add(ahead, java.awt.BorderLayout.LINE_END);
        line.setAlignmentX(CENTER_ALIGNMENT);
        dots.setAlignmentX(CENTER_ALIGNMENT);
        add(line);
        add(javax.swing.Box.createVerticalStrut(2));
        add(dots);
        // Every page is as wide as the widest one, so the arrows keep their places; long names in a language get
        // smaller letters until the two keys of every page fit between the arrows.
        int widest = widestPage();
        while (widest > PAGE_WIDTH && keys.get(Worlds.World.CLASSIC).getFont().getSize2D() > 9f) {
            java.awt.Font smaller = keys.get(Worlds.World.CLASSIC).getFont()
                    .deriveFont(keys.get(Worlds.World.CLASSIC).getFont().getSize2D() - 0.5f);
            keys.values().forEach(key -> key.setFont(smaller));
            widest = widestPage();
        }
        shown.setPreferredSize(new Dimension(widest, keys.get(Worlds.World.CLASSIC).getPreferredSize().height + 4));
        // The same size in a narrow window, so the second world of a page never drops out of the row.
        shown.setMinimumSize(shown.getPreferredSize());
        turnTo(chosen.ordinal() / ON_A_PAGE);
    }

    /** The room for the two keys of a page between the arrows, in pixels. */
    static final int PAGE_WIDTH = 300;

    /**
     * Makes the letters of a row of keys smaller, half a point at a time, until the row is no wider than the room it
     * has.
     *
     * @param row   the keys of one row
     * @param gap   the gap between two keys
     * @param width the room of the row
     */
    static void fit(java.util.Collection<? extends javax.swing.AbstractButton> row, int gap, int width) {
        while (true) {
            int wide = gap * (row.size() + 1);
            float size = 0;
            for (javax.swing.AbstractButton key : row) {
                wide += key.getPreferredSize().width;
                size = key.getFont().getSize2D();
            }
            if (wide <= width || size <= 9f) {
                return;
            }
            float smaller = size - 0.5f;
            row.forEach(key -> key.setFont(key.getFont().deriveFont(smaller)));
        }
    }

    private int widestPage() {
        int widest = 0;
        for (int at = 0; at < pages(); at++) {
            int width = 6 * (ON_A_PAGE + 1);
            for (int i = at * ON_A_PAGE; i < Math.min((at + 1) * ON_A_PAGE, keys.size()); i++) {
                width += keys.get(Worlds.World.values()[i]).getPreferredSize().width;
            }
            widest = Math.max(widest, width);
        }
        return widest;
    }

    /**
     * @param handler called with a world when its key is pressed
     */
    void setOnChoice(Consumer<Worlds.World> handler) {
        onChoice = handler;
    }

    /**
     * @return how many pages the picker has
     */
    int pages() {
        return (Worlds.World.values().length + ON_A_PAGE - 1) / ON_A_PAGE;
    }

    /**
     * @return the page that is shown, from 0
     */
    int page() {
        return page;
    }

    /**
     * @param world a world
     * @return its key
     */
    Keys.Chip keyOf(Worlds.World world) {
        return keys.get(world);
    }

    /**
     * @return the arrow that turns one page on
     */
    JButton aheadKey() {
        return ahead;
    }

    /**
     * @return the arrow that turns one page back
     */
    JButton backKey() {
        return back;
    }

    /**
     * Shows one page; a page before the first or after the last is not turned to.
     *
     * @param to the page, from 0
     */
    void turnTo(int to) {
        page = Math.max(0, Math.min(pages() - 1, to));
        shown.removeAll();
        for (int i = page * ON_A_PAGE; i < Math.min((page + 1) * ON_A_PAGE, keys.size()); i++) {
            shown.add(keys.get(Worlds.World.values()[i]));
        }
        back.setEnabled(page > 0);
        ahead.setEnabled(page < pages() - 1);
        dots.repaint();
        shown.revalidate();
        shown.repaint();
    }

    /**
     * A world that is not open to the player (it must be bought in the Panther Shop first) cannot be pressed, and
     * says so when the mouse rests on it.
     */
    void showOpen() {
        keys.forEach((world, key) -> {
            boolean isOpen = Worlds.isOpen(world);
            key.setEnabled(isEnabled() && isOpen);
            key.setToolTipText(isOpen ? null : Assets.Texts.get("world.locked", model.Shop.find(
                    model.Shop.boardOf(world.name())).map(model.Shop.Item::price).orElse(0)));
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        // The picker shows which worlds are open whenever its screen comes up.
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                showOpen();
            }
        });
        showOpen();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        keys.forEach((world, key) -> key.setEnabled(enabled && Worlds.isOpen(world)));
        back.setEnabled(enabled && page > 0);
        ahead.setEnabled(enabled && page < pages() - 1);
    }

    /** A round key with an arrow; it turns the page. */
    private static final class Arrow extends JButton {

        private final boolean ahead;
        private final Color color;

        Arrow(boolean ahead, Color color) {
            this.ahead = ahead;
            this.color = color;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get(ahead ? "world.next" : "world.previous");
            setName(ahead ? "worldNext" : "worldPrevious");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(30, 32);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isEnabled();
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(3, 5, 24, 24));
            g2.setColor(on ? color : new Color(0xECEAF4));
            g2.fill(new Ellipse2D.Double(3, 3, 24, 24));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Double(3, 3, 24, 24));
            boolean right = ahead == getComponentOrientation().isLeftToRight();
            g2.setColor(on ? INK : new Color(0xA9A3C6));
            g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(15 + (right ? -2.2 : 2.2), 10);
            arrow.lineTo(15 + (right ? 2.8 : -2.8), 15);
            arrow.lineTo(15 + (right ? -2.2 : 2.2), 20);
            g2.draw(arrow);
            g2.dispose();
        }
    }

    /** A dot for every page; the dot of the shown page is filled. */
    private final class Dots extends JComponent {

        private final Color color;

        Dots(Color color) {
            this.color = color;
            setPreferredSize(new Dimension(14 * pages() + 8, 10));
            setMinimumSize(new Dimension(14 * pages() + 8, 10));
            setMaximumSize(new Dimension(14 * pages() + 8, 10));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            int count = pages();
            double middle = getWidth() / 2.0;
            for (int i = 0; i < count; i++) {
                boolean filled = i == (ltr ? page : count - 1 - page);
                double x = middle - 7.0 * count + 14 * i + 3;
                g2.setColor(filled ? color : Color.WHITE);
                g2.fill(new Ellipse2D.Double(x, 1, 8, 8));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.4f));
                g2.draw(new Ellipse2D.Double(x, 1, 8, 8));
            }
            g2.dispose();
        }
    }
}
