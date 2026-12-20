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

    private static final Color DIM = new Color(10, 8, 30, 105);
    private static final Color RING = new Color(0xFFD23F);
    private final JRootPane root;
    private final Card card;
    private final Listener listener;
    private Rectangle spot = new Rectangle();
    private TutorialCard(JRootPane root, Listener listener) {
        this.root = root;
        this.listener = listener;
        this.card = new Card(listener);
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
        JRootPane root = SwingUtilities.getRootPane(over);
        TutorialCard tutorial = new TutorialCard(root, listener);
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
        spot = SwingUtilities.convertRectangle(spotOn, inSpotOn, layers);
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
        Ellipse2D light = new Ellipse2D.Double(spot.x - spot.width * 0.12, spot.y - spot.height * 0.12,
                spot.width * 1.24, spot.height * 1.24);
        dimmed.subtract(new java.awt.geom.Area(light));
        g2.setColor(DIM);
        g2.fill(dimmed);
        g2.setColor(RING);
        g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{12f, 8f}, 0f));
        g2.draw(light);
        g2.dispose();
    }

    /**
     * The step card.
     */
    private static final class Card extends Keys.StripedCard {
        private final JLabel title = new JLabel();
        private final Widgets.Paragraph text = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(17, true),
                Theme.text(), 400);
        private final Dots dots = new Dots();
        private final Keys.Push back;
        private final Keys.Push next;
        private int step;
        private int count;
        private final StepRibbon stepRibbon = new StepRibbon();

        Card(Listener listener) {
            super(new GridBagLayout(), true, false, new Insets(4, 22, 20, 22));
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
            panther.setPreferredSize(new Dimension(92, 92));
            c.gridy = 1;
            c.gridwidth = 1;
            c.gridheight = 2;
            c.anchor = GridBagConstraints.FIRST_LINE_START;
            c.insets = new Insets(4, 0, 0, 18);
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
            Keys.Push skip = new Keys.Push(Assets.Texts.get("tutorial.skip"), Color.WHITE, Color.WHITE,
                    new Color(0xD9D3F0), 15f);
            skip.setLetterColor(Theme.Comic.inkColor());
            skip.addActionListener(e -> listener.skipChosen());
            back = new Keys.Push(Assets.Texts.get("tutorial.back").toUpperCase(Locale.ROOT), Color.WHITE, Color.WHITE,
                    new Color(0xD9D3F0), 17f);
            back.setLetterColor(Theme.Comic.inkColor());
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
            title.setFont(Theme.Fonts.comicFont(30f, title.getText()));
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
        Keys.Push notNow = new Keys.Push(Assets.Texts.get("tutorial.notNow"), Color.WHITE, Color.WHITE,
                new Color(0xD9D3F0), 22f);
        notNow.setLetterColor(Theme.Comic.inkColor());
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
