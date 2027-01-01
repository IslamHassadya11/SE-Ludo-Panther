package view;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The window of the helper panther: the player asks about the rules, the screens or the match, by pressing a ready
 * question or by typing one, and the panther answers in a talk of bubbles. The window only shows the talk; the
 * answers are found by whoever opened it, from the answers file of the game. The game waits while it is open.
 */
public final class HelperWindow {

    /** How many bubbles the talk keeps on the card: the newest ones. The card has no scrolling. */
    private static final int BUBBLES = 4;
    private static final int WIDTH = 620;
    /** The four colors of the ready questions. */
    private static final Color[] READY = {new Color(0x7DD3FC), new Color(0xF9A8D4), new Color(0xFDE68A),
            new Color(0x86EFAC)};
    /** The bright purple of the Close key. */
    private static final Color CLOSE = new Color(0xA855F7);

    private HelperWindow() {
    }

    /**
     * Shows the window over the dimmed screen until Close or Esc is pressed.
     *
     * @param parent   a component of the screen the window stands over
     * @param greeting what the panther says first
     * @param ready    the ready questions; the first four are shown as keys
     * @param answers  finds the answer to a question
     */
    public static void show(Component parent, String greeting, List<String> ready, Function<String, String> answers) {
        String title = Assets.Texts.get("helper.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        JPanel card = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                TestPanel.paintCard(g, getWidth(), getHeight());
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(30, 32, 28, 32));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;

        // The head: the picture of the helper, its name, what it is for, and Close.
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.add(new Picture(76), BorderLayout.LINE_START);
        // The name and the line under it stand right beside the picture: at its right in a language that is read
        // from the left, at its left in Hebrew and Arabic.
        JPanel names = new JPanel(new GridBagLayout());
        names.setOpaque(false);
        JLabel name = new JLabel(title.toUpperCase(java.util.Locale.ROOT), SwingConstants.LEADING);
        name.setFont(Theme.Fonts.comicFont(32f, name.getText()));
        name.setForeground(Keys.dark() ? new Color(0x7DD3FC) : new Color(0x2563EB));
        JLabel sub = new JLabel(Assets.Texts.get("helper.sub"), SwingConstants.LEADING);
        sub.setFont(Theme.Fonts.baseFont(14, false));
        sub.setForeground(TestPanel.muted());
        GridBagConstraints line = new GridBagConstraints();
        line.gridx = 0;
        line.gridy = 0;
        line.weightx = 1;
        line.fill = GridBagConstraints.HORIZONTAL;
        line.insets = new Insets(8, 0, 0, 0);
        names.add(name, line);
        line.gridy = 1;
        line.insets = new Insets(4, 0, 0, 0);
        names.add(sub, line);
        line.gridy = 2;
        line.weighty = 1;
        names.add(Box.createGlue(), line);
        head.add(names, BorderLayout.CENTER);
        Pill close = new Pill(Assets.Texts.get("common.close"), CLOSE, Color.WHITE, false);
        close.setName("helperClose");
        JPanel closeBox = new JPanel(new GridBagLayout());
        closeBox.setOpaque(false);
        closeBox.add(close);
        head.add(closeBox, BorderLayout.LINE_END);
        card.add(head, c);

        c.gridy++;
        c.insets = new Insets(18, 0, 6, 0);
        card.add(new Keys.Underline(WIDTH), c);

        // The talk: the newest bubbles, the panther's at the start of the line and the player's at its end.
        JPanel talk = new JPanel();
        talk.setOpaque(false);
        talk.setLayout(new BoxLayout(talk, BoxLayout.Y_AXIS));
        List<JComponent> rows = new ArrayList<>();
        Runnable[] fit = new Runnable[1];
        java.util.function.BiConsumer<Boolean, String> say = (panther, text) -> {
            if (text == null || text.isBlank()) {
                return;
            }
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
            if (panther) {
                JPanel face = new JPanel(new BorderLayout());
                face.setOpaque(false);
                face.add(new Picture(38), BorderLayout.NORTH);
                row.add(face, BorderLayout.LINE_START);
                JPanel hold = new JPanel(new BorderLayout());
                hold.setOpaque(false);
                hold.add(new Bubble(text, true), BorderLayout.LINE_START);
                row.add(hold, BorderLayout.CENTER);
            } else {
                row.add(new Bubble(text, false), BorderLayout.LINE_END);
            }
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            Assets.Texts.applyOrientation(row);
            // A bubble is as high as its words: a short talk leaves the room under it free.
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            rows.add(row);
            // The talk has a room of one height, so the window never changes its size: the oldest bubbles leave
            // when the newest ones need their room.
            while (rows.size() > BUBBLES || rows.size() > 1 && heightOf(rows) > TALK_HEIGHT) {
                rows.remove(0);
            }
            talk.removeAll();
            rows.forEach(talk::add);
            talk.add(Box.createVerticalGlue());
            fit[0].run();
        };
        talk.setPreferredSize(new Dimension(WIDTH, TALK_HEIGHT));
        talk.setMinimumSize(new Dimension(WIDTH, TALK_HEIGHT));
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(talk, c);

        // The ready questions, each key in a color of its own.
        c.gridy++;
        c.insets = new Insets(24, 0, 0, 0);
        JLabel readyTitle = new JLabel(Assets.Texts.get("helper.ready").toUpperCase(java.util.Locale.ROOT));
        readyTitle.setFont(Theme.Fonts.baseFont(12.5f, true));
        readyTitle.setForeground(TestPanel.muted());
        card.add(readyTitle, c);
        c.gridy++;
        c.insets = new Insets(10, 0, 0, 0);
        JPanel keys = new JPanel(new GridLayout(0, 2, 12, 12));
        keys.setOpaque(false);
        Widgets.TextField field = new Widgets.TextField(20, Assets.Texts.get("helper.type"));
        field.setName("helperQuestion");
        ChatParts.followTypedDirection(field);
        // The panther takes a moment before it answers, with three points in its bubble, as somebody who writes.
        boolean[] thinking = {false};
        javax.swing.Timer[] pause = new javax.swing.Timer[1];
        java.util.function.Consumer<String> ask = question -> {
            String asked = question == null ? "" : question.strip();
            if (asked.isEmpty() || thinking[0]) {
                return;
            }
            thinking[0] = true;
            say.accept(false, asked);
            field.setText("");
            say.accept(true, WRITING);
            JComponent waiting = rows.get(rows.size() - 1);
            String answer = answers.apply(asked);
            pause[0] = new javax.swing.Timer(ANSWER_DELAY_MILLIS, e -> {
                thinking[0] = false;
                rows.remove(waiting);
                say.accept(true, answer);
            });
            pause[0].setRepeats(false);
            pause[0].start();
        };
        for (int i = 0; i < Math.min(READY.length, ready.size()); i++) {
            String question = ready.get(i);
            Pill key = new Pill(question, READY[i], Theme.Brand.INK, true);
            key.setName("helperReady" + i);
            key.addActionListener(e -> ask.accept(question));
            keys.add(key);
        }
        card.add(keys, c);

        // The player's own question.
        c.gridy++;
        c.insets = new Insets(22, 0, 0, 0);
        JPanel own = new JPanel(new BorderLayout(12, 0));
        own.setOpaque(false);
        own.add(field, BorderLayout.CENTER);
        Pill send = new Pill(Assets.Texts.get("helper.ask"), new Color(0x2563EB), Color.WHITE, false);
        send.setName("helperAsk");
        own.add(send, BorderLayout.LINE_END);
        card.add(own, c);
        send.addActionListener(e -> ask.accept(field.getText()));
        field.addActionListener(e -> ask.accept(field.getText()));
        close.addActionListener(e -> dialog.dispose());
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                // An answer that was still on its way is not written into a closed window.
                if (pause[0] != null) {
                    pause[0].stop();
                }
            }
        });

        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        holder.add(card);
        card.setPreferredSize(new Dimension(WIDTH + 64, card.getPreferredSize().height));
        fit[0] = () -> {
            talk.revalidate();
            talk.repaint();
        };
        say.accept(true, greeting);
        Assets.Texts.applyOrientation(card);
        SaveWindows.show(dialog, parent, holder, send, () -> { }, title);
    }

    private static int heightOf(List<JComponent> rows) {
        int height = 0;
        for (JComponent row : rows) {
            height += row.getPreferredSize().height;
        }
        return height;
    }

    /** The height of the room of the talk on the card. */
    private static final int TALK_HEIGHT = 330;
    /** How long the panther takes before it answers, in milliseconds. */
    static final int ANSWER_DELAY_MILLIS = 2000;
    /** What the bubble of the panther shows while it has not answered yet. */
    private static final String WRITING = "\u2022 \u2022 \u2022";

    /** The picture of the helper. */
    private static final class Picture extends JComponent {

        Picture(int size) {
            setPreferredSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics g) {
            BufferedImage icon = Assets.Images.get("images/icons/helper.png");
            if (icon == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int side = Math.min(getWidth(), getHeight());
            ShopArt.paintPicture(g2, icon, getWidth() / 2.0, side / 2.0, side);
            g2.dispose();
        }
    }

    /**
     * A clean key: a round pill in one color, with the plain letters of the game. The words of a wide key wrap in
     * its middle, in the direction of their own language.
     */
    private static final class Pill extends JButton {

        /** The room the words of a wide key get: half of the card, without the room around the words. */
        private static final int WIDE_WORDS = (HelperWindow.WIDTH - 12) / 2 - 44;

        private final Color fill;
        private final ChatParts.Words words;

        Pill(String text, Color fill, Color letters, boolean wide) {
            super(wide ? "" : text);
            this.fill = fill;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(14.5f, true));
            setForeground(letters);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(wide ? 12 : 10, 22, wide ? 12 : 10, 22));
            words = wide ? new ChatParts.Words(text, getFont(), letters, WIDE_WORDS, true) : null;
            if (wide) {
                getAccessibleContext().setAccessibleName(text);
            }
        }

        @Override
        public Dimension getPreferredSize() {
            if (words == null) {
                return super.getPreferredSize();
            }
            Dimension inside = words.getPreferredSize();
            Insets in = getInsets();
            return new Dimension(inside.width + in.left + in.right, inside.height + in.top + in.bottom);
        }

        @Override
        public Dimension getMinimumSize() {
            // A key is never squeezed lower than its words.
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double h = getHeight() - 2;
            RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, getWidth() - 2, h, Math.min(h, 44),
                    Math.min(h, 44));
            g2.setColor(getModel().isRollover() ? Theme.mix(fill, Color.WHITE, 0.82) : fill);
            g2.fill(shape);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(shape);
            if (words != null) {
                Dimension inside = words.getPreferredSize();
                Insets in = getInsets();
                words.setSize(getWidth() - in.left - in.right, inside.height);
                g2.translate(in.left, (getHeight() - inside.height) / 2);
                words.paint(g2);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * One line of the talk. The panther's bubble has the face of the cards; the player's has the colors of the
     * ribbon along the top of the cards, pink to purple to blue.
     */
    private static final class Bubble extends JPanel {

        /** The most room the words of the panther and of the player get. */
        private static final int PANTHER_WORDS = 520;
        private static final int PLAYER_WORDS = 390;

        private final boolean panther;

        Bubble(String text, boolean panther) {
            super(new BorderLayout());
            this.panther = panther;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
            // The words are laid out in the direction of their own language, so a Hebrew or an Arabic answer starts
            // at the right with its point at the end of the sentence, in every language of the game.
            add(new ChatParts.Words(text, Theme.Fonts.baseFont(15, !panther), panther ? TestPanel.letters()
                    : Color.WHITE, panther ? PANTHER_WORDS : PLAYER_WORDS), BorderLayout.CENTER);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 22, 22);
            if (panther) {
                g2.setColor(TestPanel.face());
                g2.fill(shape);
                g2.setColor(TestPanel.fieldBorder());
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(shape);
            } else {
                g2.setPaint(new LinearGradientPaint(0, 0, Math.max(1, getWidth()), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, new Color(0x2E9BFF)}));
                g2.fill(shape);
            }
            g2.dispose();
        }
    }
}
