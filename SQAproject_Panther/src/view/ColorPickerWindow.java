package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * PICK ANY COLOR in the look of the game, for a custom player color: the ribbon, a field of every shade of the
 * chosen color, the rainbow bar with the neon knob, the panther in the chosen color with its color code, and OK and
 * CANCEL as comic keys. The ways of choosing are four cards, turned with the arrows of the card: Rainbow (the field
 * and the bar), RGB, HSL and CMYK (a slider for each part, with its number).
 */
final class ColorPickerWindow extends JDialog {

    private float hue;
    private float saturation;
    private float brightness;
    private Color chosen;
    private final ShadeField field = new ShadeField();
    private final RainbowBar bar = new RainbowBar();
    private final Preview preview = new Preview();
    /** The sliders of the RGB, HSL and CMYK cards; they follow the chosen color. */
    private final java.util.List<ValueSlider> sliders = new java.util.ArrayList<>();
    /** The names of the four cards, in their order. */
    private static final String[] CARDS = {"color.card.rainbow", "RGB", "HSL", "CMYK"};
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardStack = new JPanel(cardLayout);
    private final JLabel cardName = new JLabel("", SwingConstants.CENTER);
    private final Dots dots = new Dots();
    private int card;

    private ColorPickerWindow(Window owner, Color start) {
        super(owner, Assets.Texts.get("color.pickAny"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        float[] hsb = Color.RGBtoHSB(start.getRed(), start.getGreen(), start.getBlue(), null);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
        JPanel card = new JPanel(new BorderLayout(0, 14)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D box = new RoundRectangle2D.Double(2, 2, getWidth() - 9, getHeight() - 9, 26, 26);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(7, 7, getWidth() - 9, getHeight() - 9, 26, 26));
                g2.setColor(Keys.dark() ? new Color(0x1E1A3A) : Color.WHITE);
                g2.fill(box);
                g2.setStroke(new BasicStroke(3f));
                g2.setColor(Theme.Comic.inkColor());
                g2.draw(box);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(18, 22, 24, 26));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        top.setOpaque(false);
        top.add(new Decor.Ribbon(Assets.Texts.get("color.pickAny").toUpperCase(java.util.Locale.ROOT), 26f));
        card.add(top, BorderLayout.NORTH);
        JPanel middle = new JPanel(new BorderLayout(16, 12));
        middle.setOpaque(false);
        middle.add(cards(), BorderLayout.CENTER);
        middle.add(preview, BorderLayout.LINE_END);
        card.add(middle, BorderLayout.CENTER);
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
        keys.setOpaque(false);
        Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel").toUpperCase(java.util.Locale.ROOT),
                Theme.Brand.CYAN, Theme.Brand.BLUE, new Color(0x1C6FC7), 22f);
        cancel.addActionListener(e -> dispose());
        Keys.Push ok = new Keys.Push(Assets.Texts.get("common.ok").toUpperCase(java.util.Locale.ROOT),
                Theme.Brand.PURPLE, Theme.Brand.PINK, new Color(0xB0307A), 22f);
        ok.addActionListener(e -> {
            chosen = Color.getHSBColor(hue, saturation, brightness);
            dispose();
        });
        keys.add(cancel);
        keys.add(ok);
        card.add(keys, BorderLayout.SOUTH);
        setContentPane(card);
        setBackground(new Color(0, 0, 0, 0));
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(ok);
        Assets.Texts.applyOrientation(this);
        pack();
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /** The purple of the page name and of the purple slider letters on the dark card. */
    private static final Color LIGHT_PURPLE = new Color(0xC4B5FD);

    /**
     * Opens PICK ANY COLOR and waits until it is closed.
     *
     * @param parent a component of the screen it opens over
     * @param start  the color it starts with
     * @return the chosen color, or empty if it was cancelled
     */
    static Optional<Color> show(Component parent, Color start) {
        return show(parent, start, null);
    }

    /**
     * Shows the window and tells, while a color is being picked, every color the picker stands on, so what is
     * behind the window can follow it at once.
     *
     * @param parent   a part of the window it opens over
     * @param start    the color it starts with
     * @param whilePicking told each color while it is picked, or {@code null}
     * @return the chosen color, or empty if it was cancelled
     */
    static Optional<Color> show(Component parent, Color start, Consumer<Color> whilePicking) {
        ColorPickerWindow window = new ColorPickerWindow(Widgets.ScreenFit.windowOf(parent), start);
        window.whilePicking = whilePicking;
        window.setVisible(true);
        return Optional.ofNullable(window.chosen);
    }

    /** Told each color while it is picked, or {@code null}. */
    private Consumer<Color> whilePicking;

    private void changed() {
        if (whilePicking != null) {
            whilePicking.accept(Color.getHSBColor(hue, saturation, brightness));
        }
        field.repaint();
        bar.repaint();
        preview.repaint();
        sliders.forEach(Component::repaint);
    }

    /**
     * @return the four cards in a frame of their own, with the arrows and the name on top and a dot for each card
     *         under them
     */
    private JComponent cards() {
        JPanel rainbow = new JPanel(new BorderLayout(0, 12));
        rainbow.setOpaque(false);
        rainbow.add(field, BorderLayout.CENTER);
        rainbow.add(bar, BorderLayout.SOUTH);
        cardStack.setOpaque(false);
        cardStack.add(rainbow, CARDS[0]);
        cardStack.add(sliderCard(
                slider("R", new Color(0xFF4D5E), 255, i -> rgb()[i], (i, v) -> setRgb(i, v), 0),
                slider("G", new Color(0x2EE66B), 255, i -> rgb()[i], (i, v) -> setRgb(i, v), 1),
                slider("B", new Color(0x3D9BFF), 255, i -> rgb()[i], (i, v) -> setRgb(i, v), 2)), CARDS[1]);
        cardStack.add(sliderCard(
                slider("H", Theme.Brand.PURPLE, 360, i -> hsl()[i], (i, v) -> setHsl(i, v), 0),
                slider("S", Theme.Brand.PURPLE, 100, i -> hsl()[i], (i, v) -> setHsl(i, v), 1),
                slider("L", Theme.Brand.PURPLE, 100, i -> hsl()[i], (i, v) -> setHsl(i, v), 2)), CARDS[2]);
        cardStack.add(sliderCard(
                slider("C", new Color(0x2CE5FF), 100, i -> cmyk()[i], (i, v) -> setCmyk(i, v), 0),
                slider("M", new Color(0xFF4FD8), 100, i -> cmyk()[i], (i, v) -> setCmyk(i, v), 1),
                slider("Y", new Color(0xFFD23F), 100, i -> cmyk()[i], (i, v) -> setCmyk(i, v), 2),
                slider("K", Theme.Brand.INK, 100, i -> cmyk()[i], (i, v) -> setCmyk(i, v), 3)), CARDS[3]);
        cardStack.setPreferredSize(new Dimension(320, 250));
        JButton back = arrow(false);
        JButton next = arrow(true);
        back.setName("colorBack");
        next.setName("colorNext");
        back.addActionListener(e -> turn(-1));
        next.addActionListener(e -> turn(1));
        cardName.setFont(Theme.Fonts.comicFont(22f));
        // On the dark card the name of the page and the purple letters of the sliders are a lighter purple, so they
        // stand out as clearly as on the light card.
        cardName.setForeground(Keys.dark() ? LIGHT_PURPLE : Theme.Brand.PURPLE);
        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        head.add(back, BorderLayout.LINE_START);
        head.add(cardName, BorderLayout.CENTER);
        head.add(next, BorderLayout.LINE_END);
        JPanel frame = new JPanel(new BorderLayout(0, 10)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 6, getHeight() - 6, 18, 18);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(4.5, 5.5, getWidth() - 6, getHeight() - 6, 18, 18));
                g2.setColor(Keys.dark() ? new Color(0x2A2648) : new Color(0xF7F5FF));
                g2.fill(box);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.6f));
                g2.draw(box);
                g2.dispose();
            }
        };
        frame.setOpaque(false);
        frame.setBorder(BorderFactory.createEmptyBorder(10, 12, 14, 16));
        frame.add(head, BorderLayout.NORTH);
        frame.add(cardStack, BorderLayout.CENTER);
        JPanel around = new JPanel(new BorderLayout(0, 8));
        around.setOpaque(false);
        around.add(frame, BorderLayout.CENTER);
        around.add(dots, BorderLayout.SOUTH);
        showCard(0);
        return around;
    }

    /**
     * Turns to the card before or after the one shown, round from the last to the first.
     *
     * @param step -1 for the card before, 1 for the card after
     */
    private void turn(int step) {
        showCard((card + step + CARDS.length) % CARDS.length);
    }

    /**
     * @param index the card to show
     */
    private void showCard(int index) {
        card = index;
        cardLayout.show(cardStack, CARDS[index]);
        cardName.setText(CARDS[index].startsWith("color.") ? Assets.Texts.get(CARDS[index]).toUpperCase(
                java.util.Locale.ROOT) : CARDS[index]);
        // The name is written in the comic letters that have the letters of its language.
        cardName.setFont(Theme.Fonts.comicFont(22f, cardName.getText()));
        dots.repaint();
        changed();
    }

    /**
     * @return a round arrow key of the card: back, or next
     */
    private static JButton arrow(boolean next) {
        JButton key = Keys.arrowButton(32, 32, (g2, button) -> {
            double d = 28;
            double cx = button.getWidth() / 2.0;
            double cy = button.getHeight() / 2.0;
            Ellipse2D circle = new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d);
            g2.setColor(button.getModel().isRollover() ? new Color(0xEDE7FF) : Color.WHITE);
            g2.fill(circle);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(circle);
            boolean right = next == button.getComponentOrientation().isLeftToRight();
            java.awt.geom.Path2D tip = new java.awt.geom.Path2D.Double();
            double w = right ? 4 : -4;
            tip.moveTo(cx - w, cy - 7);
            tip.lineTo(cx + w, cy);
            tip.lineTo(cx - w, cy + 7);
            g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(tip);
        });
        key.setFocusable(true);
        key.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        key.getAccessibleContext().setAccessibleName(Assets.Texts.get(next ? "color.next" : "color.back"));
        key.setToolTipText(Assets.Texts.get(next ? "color.next" : "color.back"));
        return key;
    }

    /**
     * @return a card with the given sliders, one under the other, in the middle of the card
     */
    private static JPanel sliderCard(ValueSlider... parts) {
        JPanel rows = new JPanel(new GridLayout(parts.length, 1, 0, parts.length > 3 ? 7 : 10));
        rows.setOpaque(false);
        for (ValueSlider part : parts) {
            // Each slider on a strip of its own in the soft color of its part: the strips set the sliders apart.
            Color shade = part.color.equals(Theme.Brand.INK) ? new Color(0x9CA3AF)
                    : part.color.equals(Theme.Brand.PURPLE) && Keys.dark() ? LIGHT_PURPLE : part.color;
            JPanel strip = new JPanel(new BorderLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 16, 16);
                    g2.setColor(Theme.alpha(shade, Keys.dark() ? 0.16 : 0.13));
                    g2.fill(box);
                    g2.setColor(Theme.alpha(shade, 0.75));
                    g2.setStroke(new BasicStroke(1.6f));
                    g2.draw(box);
                    g2.dispose();
                }
            };
            strip.setOpaque(false);
            strip.setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 7));
            strip.add(part);
            strip.setPreferredSize(new Dimension(300, parts.length > 3 ? 50 : 58));
            rows.add(strip);
        }
        JPanel card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        card.add(rows, c);
        return card;
    }

    /**
     * @return a slider of one part of the color, kept with the others so it follows the chosen color
     */
    private ValueSlider slider(String letter, Color color, int max, java.util.function.IntUnaryOperator get,
                               java.util.function.BiConsumer<Integer, Integer> set, int index) {
        ValueSlider slider = new ValueSlider(letter, color, max, () -> get.applyAsInt(index), v -> set.accept(index, v),
                index);
        sliders.add(slider);
        return slider;
    }

    // ------------------------------------------------------------------ the color in other ways

    /** @return the chosen color */
    private Color color() {
        return Color.getHSBColor(hue, saturation, brightness);
    }

    /** Chooses a color given as red, green and blue. */
    private void choose(Color color) {
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        // Grey has no hue of its own: the hue stays as it was.
        if (hsb[1] > 0) {
            hue = hsb[0];
        }
        saturation = hsb[1];
        brightness = hsb[2];
        changed();
    }

    /** @return red, green and blue, 0 to 255 */
    private int[] rgb() {
        Color c = color();
        return new int[]{c.getRed(), c.getGreen(), c.getBlue()};
    }

    private void setRgb(int index, int value) {
        int[] rgb = rgb();
        rgb[index] = value;
        choose(new Color(rgb[0], rgb[1], rgb[2]));
    }

    /** @return hue 0 to 360, saturation and lightness 0 to 100 */
    private int[] hsl() {
        return hslOf(color(), hue);
    }

    /**
     * @param color a color
     * @param hue   the hue to keep for a grey
     * @return its hue (0 to 360), saturation and lightness (0 to 100)
     */
    static int[] hslOf(Color color, float hue) {
        double r = color.getRed() / 255.0;
        double g = color.getGreen() / 255.0;
        double b = color.getBlue() / 255.0;
        double max = Math.max(r, Math.max(g, b));
        double min = Math.min(r, Math.min(g, b));
        double l = (max + min) / 2;
        double s = max == min ? 0 : (max - min) / (1 - Math.abs(2 * l - 1));
        return new int[]{Math.round(hue * 360) % 360, (int) Math.round(s * 100), (int) Math.round(l * 100)};
    }

    /**
     * @return the color of a hue (0 to 360), saturation and lightness (0 to 100)
     */
    static Color fromHsl(int h, int s, int l) {
        double sat = s / 100.0;
        double light = l / 100.0;
        double c = (1 - Math.abs(2 * light - 1)) * sat;
        double x = c * (1 - Math.abs((h / 60.0) % 2 - 1));
        double m = light - c / 2;
        double[] rgb = h < 60 ? new double[]{c, x, 0} : h < 120 ? new double[]{x, c, 0} : h < 180
                ? new double[]{0, c, x} : h < 240 ? new double[]{0, x, c} : h < 300 ? new double[]{x, 0, c}
                : new double[]{c, 0, x};
        return new Color((int) Math.round((rgb[0] + m) * 255), (int) Math.round((rgb[1] + m) * 255),
                (int) Math.round((rgb[2] + m) * 255));
    }

    private void setHsl(int index, int value) {
        int[] hsl = hsl();
        hsl[index] = value;
        if (index == 0) {
            hue = (value % 360) / 360f;
        }
        Color color = fromHsl(hsl[0] % 360, hsl[1], hsl[2]);
        float keep = hue;
        choose(color);
        if (hsl[1] == 0 || hsl[2] == 0 || hsl[2] == 100) {
            hue = keep;
        }
    }

    /** @return cyan, magenta, yellow and black, 0 to 100 */
    private int[] cmyk() {
        return cmykOf(color());
    }

    /**
     * @param color a color
     * @return its cyan, magenta, yellow and black, 0 to 100
     */
    static int[] cmykOf(Color color) {
        double r = color.getRed() / 255.0;
        double g = color.getGreen() / 255.0;
        double b = color.getBlue() / 255.0;
        double k = 1 - Math.max(r, Math.max(g, b));
        if (k >= 1) {
            return new int[]{0, 0, 0, 100};
        }
        return new int[]{(int) Math.round((1 - r - k) / (1 - k) * 100), (int) Math.round((1 - g - k) / (1 - k) * 100),
                (int) Math.round((1 - b - k) / (1 - k) * 100), (int) Math.round(k * 100)};
    }

    /**
     * @return the color of cyan, magenta, yellow and black (0 to 100)
     */
    static Color fromCmyk(int c, int m, int y, int k) {
        double black = 1 - k / 100.0;
        return new Color((int) Math.round(255 * (1 - c / 100.0) * black),
                (int) Math.round(255 * (1 - m / 100.0) * black), (int) Math.round(255 * (1 - y / 100.0) * black));
    }

    private void setCmyk(int index, int value) {
        int[] cmyk = cmyk();
        cmyk[index] = value;
        choose(fromCmyk(cmyk[0], cmyk[1], cmyk[2], cmyk[3]));
    }

    /**
     * One part of the color as a slider: its letter in its color, the track with a round knob, and its number.
     */
    private final class ValueSlider extends JPanel {

        private final String letter;
        private final Color color;
        private final int max;
        private final java.util.function.IntSupplier value;
        private final java.util.function.IntConsumer set;
        private final int index;

        ValueSlider(String letter, Color color, int max, java.util.function.IntSupplier value,
                    java.util.function.IntConsumer set, int index) {
            this.letter = letter;
            this.color = color;
            this.max = max;
            this.value = value;
            this.set = set;
            this.index = index;
            setOpaque(false);
            setPreferredSize(new Dimension(300, 40));
            getAccessibleContext().setAccessibleName(letter);
            follow(this, p -> {
                double left = 40;
                double right = getWidth() - 66;
                set.accept((int) Math.round(Math.max(0, Math.min(1, (p.x - left) / (right - left))) * max));
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double cy = getHeight() / 2.0;
            // The letter on a round badge in the color of its part.
            Color badge = color.equals(Theme.Brand.INK) ? new Color(0x4B5563) : color;
            g2.setColor(badge);
            g2.fill(new Ellipse2D.Double(1, cy - 14, 28, 28));
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Double(1, cy - 14, 28, 28));
            g2.setFont(Theme.Fonts.comicFont(19f));
            FontMetrics lm = g2.getFontMetrics();
            double light = (badge.getRed() * 299 + badge.getGreen() * 587 + badge.getBlue() * 114) / 1000.0;
            g2.setColor(light > 150 ? Theme.Brand.INK : Color.WHITE);
            g2.drawString(letter, (float) (15 - lm.stringWidth(letter) / 2.0),
                    (float) (cy + (lm.getAscent() - lm.getDescent()) / 2.0));
            double left = 40;
            double right = getWidth() - 66;
            RoundRectangle2D track = new RoundRectangle2D.Double(left, cy - 7, right - left, 14, 14, 14);
            g2.setPaint(trackPaint(left, right));
            g2.fill(track);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(track);
            int v = value.getAsInt();
            double x = left + (right - left) * v / max;
            g2.setColor(Color.WHITE);
            g2.fill(new Ellipse2D.Double(x - 10, cy - 10, 20, 20));
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new Ellipse2D.Double(x - 10, cy - 10, 20, 20));
            String number = max == 360 ? v + "\u00B0" : max == 100 ? v + "%" : String.valueOf(v);
            RoundRectangle2D box = new RoundRectangle2D.Double(getWidth() - 56, cy - 13, 54, 26, 10, 10);
            g2.setColor(Keys.dark() ? new Color(0x1E1A3A) : Color.WHITE);
            g2.fill(box);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(box);
            g2.setFont(Theme.Fonts.baseFont(14, true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Theme.text());
            g2.drawString(number, (float) (getWidth() - 29 - fm.stringWidth(number) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }

        /**
         * @return the colors along the track: the chosen color with this part from its lowest to its highest
         */
        private Paint trackPaint(double left, double right) {
            Color[] colors = new Color[7];
            float[] stops = new float[7];
            for (int i = 0; i < 7; i++) {
                stops[i] = i / 6f;
                int v = Math.round(max * i / 6f);
                colors[i] = switch (letter) {
                    case "R", "G", "B" -> {
                        int[] rgb = rgb();
                        rgb[index] = v;
                        yield new Color(rgb[0], rgb[1], rgb[2]);
                    }
                    case "H", "S", "L" -> {
                        int[] hsl = hsl();
                        hsl[index] = v;
                        yield fromHsl(hsl[0] % 360, hsl[1], hsl[2]);
                    }
                    default -> {
                        int[] cmyk = cmyk();
                        cmyk[index] = v;
                        yield fromCmyk(cmyk[0], cmyk[1], cmyk[2], cmyk[3]);
                    }
                };
            }
            return new LinearGradientPaint((float) left, 0, (float) right, 0, stops, colors);
        }
    }

    /**
     * A dot for each card, the shown one long and purple.
     */
    private final class Dots extends JComponent {

        Dots() {
            setPreferredSize(new Dimension(300, 14));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double total = (CARDS.length - 1) * 18 + 28;
            double x = (getWidth() - total) / 2;
            for (int i = 0; i < CARDS.length; i++) {
                double w = i == card ? 28 : 10;
                RoundRectangle2D dot = new RoundRectangle2D.Double(x, 2, w, 10, 10, 10);
                g2.setColor(i == card ? Theme.Brand.PURPLE : Keys.dark() ? new Color(0x2A2648) : Color.WHITE);
                g2.fill(dot);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(dot);
                x += w + 8;
            }
            g2.dispose();
        }
    }

    /** Lets a drag on a part of the window choose a value. */
    private static void follow(JComponent part, Consumer<Point> at) {
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                at.accept(e.getPoint());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                at.accept(e.getPoint());
            }
        };
        part.addMouseListener(mouse);
        part.addMouseMotionListener(mouse);
        part.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** Every shade of the chosen color: paler to the left, darker downward, with a ring where the choice is. */
    private final class ShadeField extends JComponent {
        ShadeField() {
            setPreferredSize(new Dimension(300, 180));
            follow(this, p -> {
                saturation = Math.max(0, Math.min(1, (p.x - 4f) / (getWidth() - 8f)));
                brightness = 1 - Math.max(0, Math.min(1, (p.y - 4f) / (getHeight() - 8f)));
                changed();
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(2, 2, getWidth() - 4, getHeight() - 4, 18, 18);
            Shape clip = g2.getClip();
            g2.clip(box);
            g2.setPaint(new GradientPaint(0, 0, Color.WHITE, getWidth(), 0, Color.getHSBColor(hue, 1, 1)));
            g2.fill(box);
            g2.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 0), 0, getHeight(), Color.BLACK));
            g2.fill(box);
            g2.setClip(clip);
            g2.setStroke(new BasicStroke(2.6f));
            g2.setColor(Theme.Comic.inkColor());
            g2.draw(box);
            double x = 4 + saturation * (getWidth() - 8);
            double y = 4 + (1 - brightness) * (getHeight() - 8);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(new Ellipse2D.Double(x - 9, y - 9, 18, 18));
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new Ellipse2D.Double(x - 11, y - 11, 22, 22));
            g2.dispose();
        }
    }

    /** The rainbow bar of every color, with the round neon knob on the chosen one. */
    private final class RainbowBar extends JComponent {
        RainbowBar() {
            setPreferredSize(new Dimension(300, 34));
            follow(this, p -> {
                hue = Math.max(0, Math.min(0.999f, (p.x - 12f) / (getWidth() - 24f)));
                changed();
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float[] stops = new float[7];
            Color[] colors = new Color[7];
            for (int i = 0; i < 7; i++) {
                stops[i] = i / 6f;
                colors[i] = Color.getHSBColor(i / 6f, 0.85f, 1f);
            }
            RoundRectangle2D track = new RoundRectangle2D.Double(12, getHeight() / 2.0 - 8, getWidth() - 24, 16, 16, 16);
            g2.setPaint(new LinearGradientPaint(12, 0, getWidth() - 12, 0, stops, colors));
            g2.fill(track);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(track);
            double x = 12 + hue * (getWidth() - 24);
            double cy = getHeight() / 2.0;
            Color knob = Color.getHSBColor(hue, 0.85f, 1f);
            for (int ring = 3; ring >= 1; ring--) {
                g2.setColor(Theme.alpha(knob, 0.18 * (4 - ring) / 3));
                g2.fill(new Ellipse2D.Double(x - 11 - ring * 3, cy - 11 - ring * 3, 22 + ring * 6, 22 + ring * 6));
            }
            g2.setColor(Color.WHITE);
            g2.fill(new Ellipse2D.Double(x - 11, cy - 11, 22, 22));
            g2.setColor(knob);
            g2.fill(new Ellipse2D.Double(x - 6, cy - 6, 12, 12));
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new Ellipse2D.Double(x - 11, cy - 11, 22, 22));
            g2.dispose();
        }
    }

    /** The panther in the chosen color, standing on a round plate with the color code under it. */
    private final class Preview extends JComponent {
        Preview() {
            setPreferredSize(new Dimension(150, 200));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color color = Color.getHSBColor(hue, saturation, brightness);
            double cx = getWidth() / 2.0;
            double size = Math.min(getWidth() - 20, getHeight() - 60);
            Theme.Panther.paintAvatar(g2, cx, 10 + size / 2, size, color, 0);
            String code = String.format("#%06X", color.getRGB() & 0xFFFFFF);
            g2.setFont(Theme.Fonts.baseFont(16, true));
            FontMetrics fm = g2.getFontMetrics();
            double w = fm.stringWidth(code) + 26;
            RoundRectangle2D pill = new RoundRectangle2D.Double(cx - w / 2, size + 22, w, fm.getHeight() + 10, 24, 24);
            g2.setColor(color);
            g2.fill(pill);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(pill);
            g2.setColor(brightness > 0.6 && saturation < 0.6 || brightness > 0.85 ? Theme.Brand.INK : Color.WHITE);
            g2.drawString(code, (float) (cx - fm.stringWidth(code) / 2.0), (float) (size + 27 + fm.getAscent()));
            g2.dispose();
        }
    }
}
