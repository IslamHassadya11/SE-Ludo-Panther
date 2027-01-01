package view;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.util.List;
import java.util.Locale;

/**
 * The Game actions window: everything that happened in the match, round by round and the newest first, so a player can
 * look up who did what and in which round. Close and Esc close it.
 */
final class ActionsWindow extends JDialog {

    /**
     * One thing that happened in a match.
     *
     * @param round  the round it happened in
     * @param tag    the kind of event (a key of {@code log.*})
     * @param color  the color of its tag
     * @param text   what happened
     * @param player the color of the player it is about, or {@code null} when it is about no single player
     */
    record Action(int round, String tag, Color color, String text, Color player) {
    }

    /** The size of the window, and the room for the words of a line. */
    private static final int WIDE = 760;
    private static final int HIGH = 640;
    private static final int WORDS = 480;
    /** The room for the tag of a line, so the words of all lines start at the same place. */
    private static final int TAG_ROOM = 104;

    private ActionsWindow(Window owner, List<Action> actions) {
        super(owner, Assets.Texts.get("game.actionsDetailed"), ModalityType.APPLICATION_MODAL);
        // A pop-up card without the system title bar, as the Rules window.
        setUndecorated(true);
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Decor.face());
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.Comic.inkColor(), 4),
                BorderFactory.createEmptyBorder(12, 16, 6, 10)));

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        // The title in white letters on its ribbon, as the other titles of the screens.
        JPanel line = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        line.setOpaque(false);
        line.add(new Decor.RibbonTitle(Assets.Texts.get("game.actionsDetailed"), 30f, null));
        header.add(line);
        root.add(header, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(new Lines(actions));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        Decor.RibbonScrollBar.on(scroll);
        root.add(scroll, BorderLayout.CENTER);

        Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                Theme.Brand.PINK, new Color(0x6D28D9), 20f);
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 4));
        footer.setOpaque(false);
        footer.add(close);
        root.add(footer, BorderLayout.SOUTH);

        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        setContentPane(root);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(new Dimension(WIDE, HIGH));
        Assets.Texts.applyOrientation(this);
        Widgets.ScreenFit.placeOver(this, owner);
        getRootPane().setDefaultButton(close);
    }

    /**
     * Opens the window and waits until the player closes it.
     *
     * @param parent  any component of the window of the game
     * @param actions what happened, oldest first
     */
    static void show(Component parent, List<Action> actions) {
        new ActionsWindow(Widgets.ScreenFit.windowOf(parent), actions).setVisible(true);
    }

    /**
     * The lines of the window: a heading for every round and its actions under it, the newest first.
     */
    static final class Lines extends JPanel implements Scrollable {

        /**
         * @param actions what happened, oldest first
         */
        Lines(List<Action> actions) {
            super(new GridBagLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 6, 8, 6));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            if (actions.isEmpty()) {
                c.insets = new Insets(24, 0, 0, 0);
                add(new Widgets.Paragraph(Assets.Texts.get("game.actions.none"), Theme.Fonts.baseFont(17, false),
                        Theme.textMuted(), 600).setCentered(true), c);
                c.gridy++;
            }
            int round = -1;
            for (int i = actions.size() - 1; i >= 0; i--) {
                Action action = actions.get(i);
                if (action.round() != round) {
                    round = action.round();
                    JComponent heading = new RoundHead(Assets.Texts.get("game.round", round));
                    c.insets = new Insets(c.gridy == 0 ? 2 : 22, 0, 10, 0);
                    add(heading, c);
                    c.gridy++;
                }
                c.insets = new Insets(4, 0, 4, 0);
                add(row(action), c);
                c.gridy++;
                if (i > 0 && actions.get(i - 1).round() == round) {
                    // A thin neon line in the color of the action sets it apart from the next one.
                    JPanel line = new JPanel();
                    line.setBackground(Theme.alpha(action.color(), 0.55));
                    line.setPreferredSize(new Dimension(10, 2));
                    c.insets = new Insets(1, 42, 1, 6);
                    add(line, c);
                    c.gridy++;
                }
            }
            // The lines stand at the top when there are only a few.
            c.weighty = 1;
            c.insets = new Insets(0, 0, 0, 0);
            add(Box.createVerticalGlue(), c);
        }

        /**
         * The heading of a round: its name in comic letters on a pill, and a neon line from the pill to the other
         * side.
         */
        private static final class RoundHead extends JLabel {

            private final String text;

            RoundHead(String text) {
                super(text);
                this.text = text;
                setPreferredSize(new Dimension(200, 34));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean ltr = getComponentOrientation().isLeftToRight();
                g2.setFont(Theme.Fonts.comicFont(20f, text));
                FontMetrics fm = g2.getFontMetrics();
                double w = fm.stringWidth(text) + 34;
                double h = 28;
                double x = ltr ? 2 : getWidth() - w - 4;
                double y = 1;
                java.awt.geom.RoundRectangle2D under = new java.awt.geom.RoundRectangle2D.Double(x + 2, y + 3, w, h, h, h);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(under);
                java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, h, h);
                g2.setPaint(new GradientPaint((float) x, 0, Theme.Brand.PURPLE, (float) (x + w), 0, Theme.Brand.PINK));
                g2.fill(pill);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(pill);
                float tx = (float) (x + 17);
                float ty = (float) (y + (h + fm.getAscent() - fm.getDescent()) / 2);
                g2.setColor(Theme.Comic.inkColor());
                g2.drawString(text, tx + 1.5f, ty + 1.5f);
                g2.setColor(Color.WHITE);
                g2.drawString(text, tx, ty);
                // The line: from the pill to the other side, purple to cyan, fading out.
                double from = ltr ? x + w + 12 : 6;
                double to = ltr ? getWidth() - 6 : x - 12;
                if (to > from) {
                    Color start = ltr ? Theme.Brand.PINK : Theme.alpha(Theme.Brand.CYAN, 0.15);
                    Color end = ltr ? Theme.alpha(Theme.Brand.CYAN, 0.15) : Theme.Brand.PINK;
                    g2.setPaint(new GradientPaint((float) from, 0, start, (float) to, 0, end));
                    g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(new java.awt.geom.Line2D.Double(from, y + h / 2 + 1, to, y + h / 2 + 1));
                }
                g2.dispose();
            }
        }

        private static JPanel row(Action action) {
            JPanel row = new JPanel(new GridBagLayout());
            row.setOpaque(false);
            GridBagConstraints at = new GridBagConstraints();
            at.gridy = 0;
            at.anchor = GridBagConstraints.LINE_START;
            at.insets = new Insets(0, 0, 0, 10);
            row.add(action.player() == null ? Box.createRigidArea(new Dimension(32, 32))
                    : new PlayerParts.Avatar(action.player(), 32, true), at);
            JPanel tag = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            tag.setOpaque(false);
            tag.add(PlayerParts.tag(Assets.Texts.get("log." + action.tag()), action.color()));
            tag.setPreferredSize(new Dimension(Math.max(TAG_ROOM, tag.getPreferredSize().width),
                    tag.getPreferredSize().height));
            row.add(tag, at);
            at.weightx = 1;
            at.fill = GridBagConstraints.HORIZONTAL;
            at.insets = new Insets(0, 0, 0, 0);
            row.add(new Widgets.Paragraph(action.text(), Theme.Fonts.baseFont(16, false), Theme.text(), WORDS), at);
            return row;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 40;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(40, visible.height - 40);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
