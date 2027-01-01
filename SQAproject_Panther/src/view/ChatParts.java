package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The parts the two chats of the game share: the bubble of a line, the gold count of new lines, the row of the talk
 * that keeps its newest line in sight, and the veil that lays a chat window over the screen under it.
 */
final class ChatParts {

    private ChatParts() {
    }

    static JPanel clear(LayoutManager layout) {
        JPanel panel = layout == null ? new JPanel() : new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    /**
     * One line of a talk: a round bubble. The line of the player of this computer is in the colors of the game; a
     * line of somebody else is plain.
     *
     * @param text  the words; long words wrap inside the bubble
     * @param mine  {@code true} for a line of the player of this computer
     * @param width the most room the words get, in pixels
     * @return the bubble
     */
    static JComponent bubble(String text, boolean mine, int width) {
        Words words = new Words(text, Theme.Fonts.baseFont(14.5f, true), mine ? Color.WHITE : PlayerParts.words(),
                width);
        JPanel shape = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D round = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 3, 20, 20);
                if (mine) {
                    g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PURPLE, getWidth(), 0, Theme.Brand.PINK));
                } else {
                    g2.setColor(Keys.dark() ? new Color(0x2E2A55) : new Color(0xEEF0FA));
                }
                g2.fill(round);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(round);
                g2.dispose();
            }
        };
        shape.setOpaque(false);
        shape.setBorder(BorderFactory.createEmptyBorder(8, 14, 9, 14));
        shape.add(words);
        return shape;
    }

    /**
     * @param text a text
     * @return {@code true} if the text reads from right to left: its first letter is a Hebrew or an Arabic one
     */
    static boolean readsRightToLeft(String text) {
        for (int i = 0; i < text.length(); ) {
            int sign = text.codePointAt(i);
            i += Character.charCount(sign);
            byte direction = Character.getDirectionality(sign);
            if (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) {
                return true;
            }
            if (direction == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
                return false;
            }
        }
        return false;
    }

    /**
     * Makes a field follow what is typed in it: a text that starts with a Hebrew or an Arabic letter is written from
     * the right end of the field, any other text from the left end, in every language of the game. An empty field
     * has the direction of the language of the game.
     *
     * @param field the field
     */
    static void followTypedDirection(JTextField field) {
        Runnable follow = () -> {
            String text = field.getText();
            ComponentOrientation wanted = text.isBlank() ? Assets.Texts.orientation()
                    : readsRightToLeft(text) ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT;
            if (field.getComponentOrientation() != wanted) {
                field.setComponentOrientation(wanted);
                field.repaint();
            }
        };
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                follow.run();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                follow.run();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                follow.run();
            }
        });
    }

    /**
     * The words of a line, exactly as they were written: nothing in them is read as a sign of the game. Long lines
     * wrap at a width and a word that is longer than the width is broken. Letters of any language are drawn in a
     * font that has them. A text in Hebrew or Arabic is laid out from right to left, with its points and question
     * marks at the end of the sentence and every line starting at the right; any other text from left to right.
     */
    static final class Words extends JComponent {

        private final String text;
        private final int width;
        private final boolean centered;
        private final boolean rightToLeft;
        private java.util.List<java.awt.font.TextLayout> lines;

        Words(String text, Font font, Color color, int width) {
            this(text, font, color, width, false);
        }

        /**
         * @param text     the words
         * @param font     their font
         * @param color    their color
         * @param width    the most room a line gets, in pixels
         * @param centered {@code true} to put every line in the middle, as on a key
         */
        Words(String text, Font font, Color color, int width, boolean centered) {
            this.text = text == null ? "" : text;
            this.width = width;
            this.centered = centered;
            this.rightToLeft = readsRightToLeft(this.text);
            setFont(font);
            setForeground(color);
            setOpaque(false);
        }

        /**
         * @return the words as they were written
         */
        String text() {
            return text;
        }

        /**
         * @return {@code true} if the words are laid out from right to left
         */
        boolean isRightToLeft() {
            return rightToLeft;
        }

        private java.util.List<java.awt.font.TextLayout> lines() {
            if (lines == null) {
                java.util.List<java.awt.font.TextLayout> made = new java.util.ArrayList<>();
                String shown = text.isEmpty() ? " " : text;
                Font font = getFont();
                java.text.AttributedString styled = new java.text.AttributedString(shown);
                styled.addAttribute(java.awt.font.TextAttribute.FONT, font);
                // Letters the font of the game lacks are drawn in a font that has them.
                for (int from = 0; from < shown.length(); ) {
                    int to = from;
                    boolean able = font.canDisplay(shown.codePointAt(from));
                    while (to < shown.length() && font.canDisplay(shown.codePointAt(to)) == able) {
                        to += Character.charCount(shown.codePointAt(to));
                    }
                    if (!able) {
                        styled.addAttribute(java.awt.font.TextAttribute.FONT, fontFor(font, shown.substring(from, to)),
                                from, to);
                    }
                    from = to;
                }
                styled.addAttribute(java.awt.font.TextAttribute.RUN_DIRECTION, rightToLeft
                        ? java.awt.font.TextAttribute.RUN_DIRECTION_RTL : java.awt.font.TextAttribute.RUN_DIRECTION_LTR);
                java.awt.font.LineBreakMeasurer measurer = new java.awt.font.LineBreakMeasurer(styled.getIterator(),
                        new java.awt.font.FontRenderContext(null, true, true));
                while (measurer.getPosition() < shown.length()) {
                    made.add(measurer.nextLayout(width));
                }
                lines = made;
            }
            return lines;
        }

        /** The font of this computer that was found for letters the fonts of the game lack, by their first letter. */
        private static final java.util.Map<Integer, String> FOUND = new java.util.HashMap<>();

        /**
         * @return a font that has the letters of a piece of the words: the font Java takes from the computer for
         *         them, or, where that one lacks them too, the first font of the computer that has them
         */
        private static Font fontFor(Font font, String piece) {
            Font tried = Theme.Fonts.able(font, piece);
            if (tried.canDisplayUpTo(piece) < 0) {
                return tried;
            }
            String family = FOUND.computeIfAbsent(piece.codePointAt(0), sign -> {
                for (Font each : GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()) {
                    if (each.canDisplay(sign)) {
                        return each.getFamily();
                    }
                }
                return "";
            });
            return family.isEmpty() ? tried : new Font(family, font.getStyle(), font.getSize())
                    .deriveFont(font.getSize2D());
        }

        /**
         * @return how many lines the words take
         */
        int lineCount() {
            return lines().size();
        }

        @Override
        public Dimension getPreferredSize() {
            float widest = 0;
            float height = 0;
            for (java.awt.font.TextLayout line : lines()) {
                widest = Math.max(widest, line.getVisibleAdvance());
                height += line.getAscent() + line.getDescent() + line.getLeading();
            }
            return new Dimension((int) Math.ceil(widest) + 2, (int) Math.ceil(height) + 1);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g2.setColor(getForeground());
            float y = 0;
            for (java.awt.font.TextLayout line : lines()) {
                y += line.getAscent();
                float free = getWidth() - line.getVisibleAdvance();
                // A line that reads from the right starts at the right end; its spaces at the end of the line
                // hang over the left end, where nothing is drawn.
                float x = centered ? free / 2f : rightToLeft ? getWidth() - line.getAdvance() - 1 : 1;
                if (centered && rightToLeft) {
                    x -= line.getAdvance() - line.getVisibleAdvance();
                }
                line.draw(g2, x, y);
                y += line.getDescent() + line.getLeading();
            }
            g2.dispose();
        }
    }

    /**
     * The count of new lines: a small gold coin with a dark line around it and the number in comic letters. It is
     * not shown while there is nothing new.
     */
    static final class CountBadge extends JComponent {

        private int number;

        CountBadge() {
            setPreferredSize(new Dimension(24, 26));
            setVisible(false);
        }

        /**
         * @param number how many lines are new; 0 hides the count
         */
        void show(int number) {
            this.number = Math.max(0, number);
            setVisible(this.number > 0);
            repaint();
        }

        /**
         * @return the number that is shown; 0 while the count is hidden
         */
        int number() {
            return number;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = new Color(0x1B1140);
            g2.setColor(ink);
            g2.fill(new Ellipse2D.Double(1, 3, 22, 22));
            g2.setPaint(new GradientPaint(0, 1, new Color(0xFDE68A), 0, 23, new Color(0xF59E0B)));
            g2.fill(new Ellipse2D.Double(1, 1, 22, 22));
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Ellipse2D.Double(1, 1, 22, 22));
            String text = number > 9 ? "9+" : String.valueOf(number);
            g2.setFont(Theme.Fonts.comicFont(number > 9 ? 12.5f : 15f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, 12 - fm.stringWidth(text) / 2f, 12 + (fm.getAscent() - fm.getDescent()) / 2f - 0.5f);
            g2.dispose();
        }
    }

    /**
     * The lines of a talk, one under the other, in a pane that keeps the newest line in sight.
     */
    static final class Talk extends JPanel {

        private final JPanel rows = ChatParts.clear(null);
        private final JScrollPane scroll;
        private final JLabel empty = new JLabel(" ", SwingConstants.CENTER);

        /**
         * @param emptyWords what the pane says while the talk has no line
         */
        Talk(String emptyWords) {
            super(new BorderLayout());
            setOpaque(false);
            rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
            rows.setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));
            JPanel top = ChatParts.clear(new BorderLayout());
            // The lines start at the top of the pane, under the head of the window, the newest last; when they fill
            // the pane it moves so the newest line stays in sight.
            top.add(rows, BorderLayout.NORTH);
            scroll = new JScrollPane(top, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            Decor.RibbonScrollBar.on(scroll);
            empty.setText(emptyWords);
            empty.setFont(Theme.Fonts.baseFont(14, true));
            empty.setForeground(Theme.textMuted());
            add(empty, BorderLayout.CENTER);
        }

        /**
         * Takes every line out of the talk.
         */
        void empty() {
            rows.removeAll();
            remove(scroll);
            add(empty, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        /**
         * Adds a line under the others and brings it in sight.
         *
         * @param row the line
         */
        void addRow(JComponent row) {
            if (rows.getComponentCount() == 0) {
                remove(empty);
                add(scroll, BorderLayout.CENTER);
            } else {
                rows.add(Box.createVerticalStrut(8));
            }
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            rows.add(row);
            revalidate();
            repaint();
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = scroll.getVerticalScrollBar();
                bar.setValue(bar.getMaximum());
            });
        }

        /**
         * @return how many lines the talk shows
         */
        int lineCount() {
            return (rows.getComponentCount() + 1) / 2;
        }
    }

    /**
     * Lays a window over the screen under it: the screen goes dim, the window stands in its middle, and a click
     * beside the window or Escape closes it. The screen under the veil keeps running; it only gets no clicks.
     */
    static final class Veil extends JComponent {

        private final JComponent window;
        private final Runnable onClose;
        private JLayeredPane layers;
        private final ComponentAdapter follow = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fill();
            }
        };

        /**
         * @param window  the window to show
         * @param onClose run when the window was closed
         */
        Veil(JComponent window, Runnable onClose) {
            this.window = window;
            this.onClose = onClose;
            setLayout(new GridBagLayout());
            add(window);
            // The veil takes every click, so nothing under it is pressed; a click beside the window closes it.
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    close();
                }
            });
            window.addMouseListener(new MouseAdapter() {
            });
            getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "closeChat");
            getActionMap().put("closeChat", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    close();
                }
            });
        }

        /**
         * Shows the window over the window of the game.
         *
         * @param over any part of the window of the game
         * @return {@code true} if the window is shown now
         */
        boolean open(Component over) {
            JRootPane root = over instanceof RootPaneContainer holder ? holder.getRootPane()
                    : SwingUtilities.getRootPane(over);
            if (root == null || layers != null) {
                return false;
            }
            layers = root.getLayeredPane();
            layers.add(this, JLayeredPane.MODAL_LAYER, 0);
            layers.addComponentListener(follow);
            fill();
            return true;
        }

        private void fill() {
            if (layers != null) {
                setBounds(0, 0, layers.getWidth(), layers.getHeight());
                revalidate();
                repaint();
            }
        }

        /**
         * @return {@code true} while the window is shown
         */
        boolean isOpen() {
            return layers != null;
        }

        /**
         * Takes the window away and tells who opened it.
         */
        void close() {
            if (layers == null) {
                return;
            }
            JLayeredPane from = layers;
            layers = null;
            from.removeComponentListener(follow);
            from.remove(this);
            from.repaint();
            onClose.run();
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(new Color(10, 8, 28, 150));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    /**
     * The head of a chat window: the helper panther, the name of the chat and one line where reading starts, the
     * close key at the other end, and the stripe line under them.
     *
     * @param title what the chat is called
     * @param words the line under the name
     * @param close closes the window
     * @return the head
     */
    static JPanel head(String title, String words, Runnable close) {
        JPanel top = clear(new BorderLayout());
        top.add(ScreenTabs.heading(new JLabel(Theme.iconOf("helper", 48)), title, words), BorderLayout.CENTER);
        AwardsPage.CloseButton x = new AwardsPage.CloseButton();
        x.setName("chatClose");
        x.addActionListener(e -> close.run());
        JPanel end = clear(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.add(x);
        top.add(end, BorderLayout.LINE_END);
        JPanel head = clear(new BorderLayout(0, 10));
        head.add(top, BorderLayout.NORTH);
        head.add(ScreenTabs.neonLine(), BorderLayout.SOUTH);
        return head;
    }

    /**
     * The row a message is written in: the field and SEND. Enter sends too.
     *
     * @param field the field
     * @param send  the SEND key
     * @return the row
     */
    static JPanel writeRow(Widgets.TextField field, Keys.Push send) {
        JPanel write = clear(new BorderLayout(10, 0));
        write.add(Keys.raised(field, Theme.Brand.PURPLE), BorderLayout.CENTER);
        write.add(send, BorderLayout.LINE_END);
        field.addActionListener(e -> send.doClick());
        followTypedDirection(field);
        return write;
    }

    /**
     * @return the SEND key of a chat
     */
    static Keys.Push sendKey() {
        Keys.Push send = new Keys.Push(Assets.Texts.get("chat.send").toUpperCase(java.util.Locale.ROOT),
                new Color(0x67E8F9), new Color(0x0891B2), new Color(0x164E63), 18f);
        send.setName("chatSend");
        return send;
    }
}
