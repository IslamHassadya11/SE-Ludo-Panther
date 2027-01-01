package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

/**
 * The tutorial over the game screen (round 2, F20): the screen is dimmed except a spotlight with a dashed yellow ring
 * around what the step is about, and the step card beside it: STEP n OF 12 on a ribbon, our panther, the title, a few
 * lines, dots that show how far you are, Skip tutorial, Back and NEXT. The game under the card can be played as usual;
 * only the card takes the clicks on itself. What is pressed is passed to the listener.
 */
public final class TutorialCard extends JComponent {

    /**
     * Receives the keys of the card.
     */
    public interface Listener {

        /** Back: the step before. */
        void backChosen();

        /** Next: the next step. */
        void nextChosen();

        /** Skip tutorial: the tutorial ends. */
        void skipChosen();
    }

    /** The width at which the words of a step wrap on the card of the game's tutorial. */
    private static final int TEXT_WIDTH = 400;
    private static final Color DIM = new Color(10, 8, 30, 105);
    private static final Color RING_START = new Color(0xFF8FD8);
    private static final Color RING_END = new Color(0x7DD3FC);
    private static final Color RING_GLOW_START = new Color(240, 83, 188, 46);
    private static final Color RING_GLOW_END = new Color(56, 189, 248, 46);
    private final JRootPane root;
    private final Card card;
    private final Listener listener;
    private Rectangle spot = new Rectangle();

    private TutorialCard(JRootPane root, Listener listener, int textWidth) {
        this.root = root;
        this.listener = listener;
        this.card = new Card(listener, textWidth);
        setLayout(null);
        setOpaque(false);
        add(card);
    }

    /**
     * Puts the tutorial over a window.
     *
     * @param over     a component of the game screen
     * @param listener receives Back, Next and Skip
     * @return the tutorial, not showing yet
     */
    public static TutorialCard over(Component over, Listener listener) {
        return over(over, listener, TEXT_WIDTH);
    }

    /**
     * Puts a tutorial with a narrower card over the window, for a screen whose middle is one big thing: the narrow
     * card finds room beside it.
     *
     * @param over      a component of the screen
     * @param listener  receives Back, Next and Skip
     * @param textWidth the width at which the words of a step wrap, in pixels
     * @return the tutorial, not showing yet
     */
    public static TutorialCard over(Component over, Listener listener, int textWidth) {
        JRootPane root = SwingUtilities.getRootPane(over);
        TutorialCard tutorial = new TutorialCard(root, listener, textWidth);
        if (root != null) {
            root.getLayeredPane().add(tutorial, JLayeredPane.PALETTE_LAYER);
        }
        return tutorial;
    }

    /**
     * Shows a step.
     *
     * @param step     the number of the step, from 1
     * @param count    how many steps there are
     * @param title    the title of the step
     * @param text     what the step says
     * @param spotOn   the component the spotlight is placed on
     * @param inSpotOn the area of the spotlight, in that component's coordinates
     */
    public void show(int step, int count, String title, String text, Component spotOn, Rectangle inSpotOn) {
        if (root == null) {
            return;
        }
        JLayeredPane layers = root.getLayeredPane();
        setBounds(0, 0, layers.getWidth(), layers.getHeight());
        if (spotOn.isShowing() && layers.isShowing()) {
            // A screen that is drawn larger or smaller to fit the window has its parts at other places on the
            // monitor than its own numbers say: the spotlight goes where the part really is.
            Point from = FitPane.onMonitor(spotOn, inSpotOn.x, inSpotOn.y);
            Point to = FitPane.onMonitor(spotOn, inSpotOn.x + inSpotOn.width, inSpotOn.y + inSpotOn.height);
            Point corner = layers.getLocationOnScreen();
            spot = new Rectangle(from.x - corner.x, from.y - corner.y, to.x - from.x, to.y - from.y);
        } else {
            spot = SwingUtilities.convertRectangle(spotOn, inSpotOn, layers);
        }
        spot.grow(14, 14);
        card.show(step, count, title, text);
        card.applyComponentOrientation(Assets.Texts.orientation());
        Dimension size = card.getPreferredSize();
        // Beside the spotlight where there is room: on its left, else on its right, else under or over it.
        int x;
        int y = Math.max(16, Math.min(getHeight() - size.height - 16, spot.y + spot.height / 2 - size.height / 2));
        if (spot.x - size.width - 30 >= 16) {
            x = spot.x - size.width - 30;
        } else if (spot.x + spot.width + 30 + size.width <= getWidth() - 16) {
            x = spot.x + spot.width + 30;
        } else {
            x = Math.max(16, Math.min(getWidth() - size.width - 16, spot.x + spot.width / 2 - size.width / 2));
            y = spot.y + spot.height + 24 + size.height <= getHeight() - 16 ? spot.y + spot.height + 24
                    : Math.max(16, spot.y - size.height - 24);
        }
        if (spot.intersects(new Rectangle(x, y, size.width, size.height))) {
            // What is shown is too big to stand beside: the card goes to the bottom corner, off its middle.
            x = Assets.Texts.orientation().isLeftToRight() ? 14 : getWidth() - size.width - 14;
            y = getHeight() - size.height - 12;
        }
        card.setBounds(x, y, size.width, size.height);
        setVisible(true);
        revalidate();
        repaint();
        Speech.announce(() -> title + ". " + text);
    }

    /**
     * Takes the tutorial away from the window.
     */
    public void close() {
        setVisible(false);
        Container parent = getParent();
        if (parent != null) {
            parent.remove(this);
            parent.repaint();
        }
    }

    /**
     * Only the card takes clicks; everything else goes to the game under it.
     */

    @Override
    public boolean contains(int x, int y) {
        return card.isVisible() && card.getBounds().contains(x, y);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        java.awt.geom.Area dimmed = new java.awt.geom.Area(new Rectangle(0, 0, getWidth(), getHeight()));
        // The light has the shape of what it shows: round around a square thing, long around a key, so all of it is inside.
        double arc = Math.min(Math.min(spot.width, spot.height) + 8, 96);
        double left = Math.max(8, spot.x - 4);
        double right = Math.min(getWidth() - 8, spot.x + spot.width + 4);
        RoundRectangle2D light = new RoundRectangle2D.Double(left, spot.y - 4, right - left, spot.height + 8, arc, arc);
        dimmed.subtract(new java.awt.geom.Area(light));
        g2.setColor(DIM);
        g2.fill(dimmed);
        // One clean line from pink to blue, with a soft glow around it.
        for (int wide = 13; wide >= 5; wide -= 4) {
            g2.setStroke(new BasicStroke(wide, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setPaint(new GradientPaint(spot.x, 0, RING_GLOW_START, spot.x + spot.width, 0, RING_GLOW_END));
            g2.draw(light);
        }
        g2.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setPaint(new GradientPaint(spot.x, 0, RING_START, spot.x + spot.width, 0, RING_END));
        g2.draw(light);
        g2.dispose();
    }

    /**
     * The step card.
     */
    private static final class Card extends Keys.StripedCard {
        private final JLabel title = new JLabel();
        private final Widgets.Paragraph text;
        private final Dots dots = new Dots();
        private final Keys.Push back;
        private final Keys.Push next;
        private int step;
        private int count;
        private final StepRibbon stepRibbon = new StepRibbon();
        /** {@code true} for the narrower card: smaller panther and letters, so it stands beside a big thing. */
        private final boolean narrow;

        Card(Listener listener, int textWidth) {
            super(new GridBagLayout(), true, false, new Insets(4, 22, 20, 22));
            narrow = textWidth < TEXT_WIDTH;
            text = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(narrow ? 15 : 17, true), Theme.text(), textWidth);
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = 2;
            c.insets = new Insets(0, 0, 8, 0);
            add(stepRibbon, c);
            JComponent panther = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    double d = Math.min(getWidth(), getHeight()) - 4;
                    g2.setColor(Theme.Comic.inkColor());
                    g2.fill(new Ellipse2D.Double(1, 1, d + 2, d + 2));
                    Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, d, Theme.Brand.PINK, 0);
                    g2.setColor(Theme.Brand.LIGHT_PURPLE);
                    g2.setStroke(new BasicStroke(3f));
                    g2.draw(new Ellipse2D.Double(2, 2, d, d));
                    g2.dispose();
                }
            };
            panther.setPreferredSize(narrow ? new Dimension(64, 64) : new Dimension(92, 92));
            c.gridy = 1;
            c.gridwidth = 1;
            c.gridheight = 2;
            c.anchor = GridBagConstraints.FIRST_LINE_START;
            c.insets = new Insets(4, 0, 0, narrow ? 12 : 18);
            add(panther, c);
            title.setForeground(Theme.text());
            c.gridx = 1;
            c.gridheight = 1;
            c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(0, 0, 4, 0);
            add(title, c);
            c.gridy = 2;
            c.insets = new Insets(0, 0, 0, 0);
            add(text, c);
            c.gridx = 0;
            c.gridy = 3;
            c.gridwidth = 2;
            c.anchor = GridBagConstraints.CENTER;
            c.insets = new Insets(14, 0, 14, 0);
            add(dots, c);
            Keys.Push skip = new Keys.Push(Assets.Texts.get("tutorial.skip"), new Color(0xA5B4FC), new Color(0x6366F1),
                    new Color(0x3730A3), 15f);
            skip.addActionListener(e -> listener.skipChosen());
            back = new Keys.Push(Assets.Texts.get("tutorial.back").toUpperCase(Locale.ROOT), new Color(0x7DD3FC),
                    new Color(0x3B82F6), new Color(0x1D4ED8), 17f);
            back.showBackArrow();
            back.addActionListener(e -> listener.backChosen());
            next = new Keys.Push(Assets.Texts.get("tutorial.next").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                    Theme.Brand.PINK, Theme.Brand.DEEP_PURPLE, 20f);
            next.addActionListener(e -> listener.nextChosen());
            JPanel keys = new JPanel(new BorderLayout(10, 0));
            keys.setOpaque(false);
            keys.add(skip, BorderLayout.LINE_START);
            JPanel move = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
            move.setOpaque(false);
            move.add(back);
            move.add(next);
            keys.add(move, BorderLayout.LINE_END);
            c.gridy = 4;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(0, 0, 0, 0);
            add(keys, c);
            getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "skip");
            getActionMap().put("skip", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    listener.skipChosen();
                }
            });
        }

        void show(int shownStep, int steps, String heading, String words) {
            step = shownStep;
            count = steps;
            stepRibbon.setText(Assets.Texts.get("tutorial.step", shownStep, steps).toUpperCase(Locale.ROOT));
            title.setText(heading.toUpperCase(Locale.ROOT));
            title.setFont(Theme.Fonts.comicFont(narrow ? 24f : 30f, title.getText()));
            text.setText(words);
            dots.set(shownStep, steps);
            back.setEnabled(shownStep > 1);
            next.setText((shownStep == steps ? Assets.Texts.get("tutorial.finish")
                    : Assets.Texts.get("tutorial.next")).toUpperCase(Locale.ROOT));
            next.showNextArrow();
            revalidate();
        }
    }

    /**
     * STEP n OF 12 on a pink-purple ribbon with cut ends.
     */

    private static final class StepRibbon extends JComponent {

        private String text = "";

        void setText(String shown) {
            text = shown;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(22f, text));
            return new Dimension(fm.stringWidth(text) + 70, 40);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            double cut = 10;
            Path2D band = new Path2D.Double();
            band.moveTo(0, 2);
            band.lineTo(w, 2);
            band.lineTo(w - cut, h / 2.0);
            band.lineTo(w, h - 2);
            band.lineTo(0, h - 2);
            band.lineTo(cut, h / 2.0);
            band.closePath();
            g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PINK, w, 0, Theme.Brand.PURPLE));
            g2.fill(band);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(2f));
            g2.drawLine(0, 2, w, 2);
            g2.drawLine(0, h - 2, w, h - 2);
            Font font = Theme.Fonts.comicFont(22f, text);
            FontMetrics fm = g2.getFontMetrics(font);
            Theme.Comic.outlinedText(g2, text, font, w / 2.0, (h + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 2.4f);
            g2.dispose();
        }
    }

    /**
     * The dots under the text: one per step; the step you are on is a longer pink pill.
     */
    private static final class Dots extends JComponent {

        private int step;
        private int count;

        void set(int shownStep, int steps) {
            step = shownStep;
            count = steps;
            getAccessibleContext();
            repaint();
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public String getAccessibleName() {
                        return Assets.Texts.get("tutorial.step", step, count);
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Math.max(1, count) * 16 + 20, 12);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double x = 0;
            for (int i = 1; i <= count; i++) {
                double width = i == step ? 26 : 9;
                double drawX = ltr ? x : getWidth() - x - width;
                g2.setColor(i == step ? Theme.Brand.PINK : i < step ? Theme.Brand.LIGHT_PURPLE
                        : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.3));
                g2.fill(new RoundRectangle2D.Double(drawX, 1.5, width, 9, 9, 9));
                x += width + 7;
            }
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ FIRST TIME HERE?

    /**
     * Offers the tutorial the first time the game opens: FIRST TIME HERE? Take the 3-minute tutorial: a short guided
     * game against the computer. Not now, or START THE TUTORIAL.
     *
     * @param parent a component of the main menu
     * @return {@code true} to start the tutorial
     */
    public static boolean askFirstTime(Component parent) {
        Window owner = parent == null ? null : parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, Assets.Texts.get("tutorial.firstTitle"), Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        boolean[] chosen = {false};
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(22, 70, 34, 70));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        SaveWindows.Title title = new SaveWindows.Title(Assets.Texts.get("tutorial.firstTitle").toUpperCase(Locale.ROOT),
                58f);
        card.add(title, c);
        Widgets.Paragraph line = new Widgets.Paragraph(Assets.Texts.get("tutorial.firstLine"),
                Theme.Fonts.baseFont(22, false), Theme.text(), 560).setCentered(true);
        c.gridy = 1;
        c.insets = new Insets(6, 0, 26, 0);
        card.add(line, c);
        Keys.Push notNow = new Keys.Push(Assets.Texts.get("tutorial.notNow"), new Color(0x7DD3FC), new Color(0x3B82F6),
                new Color(0x1D4ED8), 22f);
        notNow.addActionListener(e -> dialog.dispose());
        Keys.Push start = new Keys.Push(Assets.Texts.get("tutorial.start").toUpperCase(Locale.ROOT),
                Theme.Brand.PURPLE, Theme.Brand.PINK, Theme.Brand.DEEP_PURPLE, 27f);
        start.addActionListener(e -> {
            chosen[0] = true;
            dialog.dispose();
        });
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        keys.setOpaque(false);
        keys.add(notNow);
        keys.add(start);
        c.gridy = 2;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(keys, c);
        // Over the dimmed menu, like the windows of a saved game.
        SaveWindows.show(dialog, parent, card, start, () -> { },
                Assets.Texts.get("tutorial.firstTitle") + " " + Assets.Texts.get("tutorial.firstLine"));
        return chosen[0];
    }
}
