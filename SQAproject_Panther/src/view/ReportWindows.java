package view;

import model.Moderation;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The two cards a player reports with. Report a player: which player of the room, what is wrong, and a line for the
 * admin. Report a bug: what went wrong, and whether the picture of the game window goes with it. The heading of
 * each part of a card stands in the letters of the band on top of the card.
 */
public final class ReportWindows {

    /**
     * A player who can be reported.
     *
     * @param name the name
     * @param rgb  the color of the panther
     */
    public record Candidate(String name, int rgb) {
    }

    /**
     * A report of a player, as the card was filled in.
     *
     * @param about  the name of the reported player
     * @param reason what is wrong
     * @param words  what the sender wrote for the admin; may be empty
     */
    public record PlayerReport(String about, Moderation.Reason reason, String words) {
    }

    /**
     * A report of a bug, as the card was filled in.
     *
     * @param words       what went wrong
     * @param withPicture {@code true} if the picture of the game window goes with it
     */
    public record BugReport(String words, boolean withPicture) {
    }

    private static final Color CANCEL = new Color(0x94A3B8);
    private static final Color CANCEL_END = new Color(0x64748B);
    private static final Color PINK_FACE = new Color(0xF9A8D4);
    private static final Color PINK_SIDE = new Color(0xBE185D);
    private static final Color BLUE_FACE = new Color(0x7DD3FC);
    private static final Color BLUE_SIDE = new Color(0x0284C7);
    /** The reasons a player can choose, in the order of the card. */
    private static final List<Moderation.Reason> REASONS = List.of(Moderation.Reason.CHEATING,
            Moderation.Reason.STALLING, Moderation.Reason.BAD_NAME, Moderation.Reason.OTHER);

    private ReportWindows() {
    }

    /**
     * Opens Report a player over a screen and waits until it is closed.
     *
     * @param parent  the screen
     * @param players the other players of the room; at least one
     * @param room    the code of the room
     * @return the report, or empty after Cancel
     */
    public static Optional<PlayerReport> askPlayer(Component parent, List<Candidate> players, String room) {
        PlayerCard card = new PlayerCard(players, room);
        return showCard(parent, Assets.Texts.get("report.player.title"), card, card.cancel, card.send)
                ? Optional.of(card.report()) : Optional.empty();
    }

    /**
     * Opens Report a bug over a screen and waits until it is closed.
     *
     * @param parent the screen
     * @param shot   the picture of the game window, taken when Report a bug was pressed; or {@code null}
     * @return the report, or empty after Cancel
     */
    public static Optional<BugReport> askBug(Component parent, BufferedImage shot) {
        return askBug(parent, shot, false);
    }

    /**
     * Asks for a bug report.
     *
     * @param parent   a component of the window of the game
     * @param shot     the picture of the screen, or {@code null}
     * @param fromGame {@code true} when it is opened on the game screen: the window stands over the side panel, so
     *                 the board stays in sight, and its words speak of the game
     * @return the report, or empty if it was cancelled
     */
    public static Optional<BugReport> askBug(Component parent, BufferedImage shot, boolean fromGame) {
        BugCard card = new BugCard(shot, fromGame);
        atSide = fromGame;
        try {
            return showCard(parent, Assets.Texts.get("bug.title"), card, card.cancel, card.send)
                    ? Optional.of(card.report()) : Optional.empty();
        } finally {
            atSide = false;
        }
    }

    /** {@code true} while the next window is to stand over the side panel of the game screen. */
    private static boolean atSide;

    /**
     * Shows a card as a pop-up; its second key closes it with yes, its first key and Esc with no.
     */
    private static boolean showCard(Component parent, String title, JComponent card, AbstractButton cancel,
                                    AbstractButton send) {
        JDialog dialog = Popups.dialog(parent, title);
        boolean[] sent = {false};
        cancel.addActionListener(e -> dialog.dispose());
        send.addActionListener(e -> {
            sent[0] = true;
            dialog.dispose();
        });
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 4));
        content.add(card, BorderLayout.CENTER);
        if (atSide) {
            // Opened from the game, the window stands over the side panel, so the board stays in sight.
            dialog.setContentPane(Widgets.ScreenFit.wrapInScroll(content, Theme.surface()));
            Assets.Texts.applyOrientation(dialog);
            Widgets.ScreenFit.packAndPlace(dialog, parent);
            dialog.validate();
            Widgets.ScreenFit.packAndPlace(dialog, parent);
            java.awt.Window owner = Widgets.ScreenFit.windowOf(parent);
            // The side panel stands where reading ends: at the right, or at the left in Hebrew and Arabic.
            boolean atRight = owner.getComponentOrientation().isLeftToRight();
            dialog.setLocation(atRight ? owner.getX() + owner.getWidth() - dialog.getWidth() - 10 : owner.getX() + 10,
                    owner.getY() + Math.max(0, (owner.getHeight() - dialog.getHeight()) / 2));
            dialog.setVisible(true);
            return sent[0];
        }
        Popups.open(dialog, content, parent);
        return sent[0];
    }

    /** One part of a card: its heading in the letters of the band, then what it holds, in a room of a set height. */
    private static JPanel section(int height, String heading, JComponent... parts) {
        JPanel section = PlayerParts.column();
        section.add(new PlayerParts.BandHeading(heading));
        section.add(Box.createVerticalStrut(8));
        for (JComponent part : parts) {
            section.add(part);
        }
        Dimension size = new Dimension(10, height);
        section.setPreferredSize(size);
        section.setMinimumSize(size);
        section.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        section.setAlignmentX(0f);
        return section;
    }

    private static JComponent words(String text) {
        Widgets.Paragraph words = new Widgets.Paragraph(text, Theme.Fonts.baseFont(12.5f, true), Theme.textMuted(),
                470);
        words.setAlignmentX(0f);
        return words;
    }

    private static JPanel keys(AbstractButton cancel, AbstractButton send) {
        JPanel keys = PlayerParts.line(FlowLayout.TRAILING, 10, cancel, send);
        keys.setBorder(BorderFactory.createEmptyBorder(10, 0, 6, 6));
        return keys;
    }

    /**
     * Report a player.
     */
    static final class PlayerCard extends PlayerParts.BandBox {

        private final List<Candidate> players;
        private final JComboBox<String> who = new JComboBox<>();
        private final PlayerParts.Avatar panther;
        private final List<Keys.Chip> reasons = new ArrayList<>();
        private final Widgets.TextField more = new Widgets.TextField(34, Assets.Texts.get("report.placeholder"));
        final Widgets.Button cancel = PlayerParts.key(Assets.Texts.get("common.cancel"), CANCEL, CANCEL_END, 14f);
        final Widgets.Button send = PlayerParts.key(Assets.Texts.get("report.send"), Theme.Brand.PINK,
                Theme.Brand.PURPLE, 14f);

        PlayerCard(List<Candidate> players, String room) {
            super(Assets.Texts.get("report.player.title"), Theme.Brand.PINK, Theme.Brand.PURPLE);
            this.players = List.copyOf(players);
            JPanel body = PlayerParts.column();
            body.setBorder(BorderFactory.createEmptyBorder(12, 14, 0, 14));
            for (Candidate each : players) {
                who.addItem(each.name());
            }
            Keys.pill(who, PINK_SIDE, PINK_FACE);
            who.setPreferredSize(new Dimension(190, 36));
            who.setName("reportWho");
            panther = new PlayerParts.Avatar(new Color(players.get(0).rgb()), 40, true);
            who.addActionListener(e -> {
                panther.setColor(new Color(this.players.get(Math.max(0, who.getSelectedIndex())).rgb()));
                panther.repaint();
            });
            who.setMaximumSize(who.getPreferredSize());
            body.add(section(94, Assets.Texts.get("report.which"), PlayerParts.leading(PlayerParts.row(10, panther,
                    who, PlayerParts.muted(room == null || room.isBlank() ? " "
                            : Assets.Texts.get("report.playersOf", room))))));
            ButtonGroup one = new ButtonGroup();
            for (Moderation.Reason reason : REASONS) {
                Keys.Chip chip = new Keys.Chip(Assets.Texts.get("report.reason." + reason.name()), PINK_FACE,
                        PINK_SIDE);
                chip.setName("reportReason" + reason.name());
                one.add(chip);
                reasons.add(chip);
            }
            reasons.get(0).setSelected(true);
            body.add(section(152, Assets.Texts.get("report.what"),
                    PlayerParts.leading(PlayerParts.row(8, reasons.get(0), reasons.get(1))),
                    (JComponent) Box.createVerticalStrut(8),
                    PlayerParts.leading(PlayerParts.row(8, reasons.get(2), reasons.get(3)))));
            JComponent field = Keys.raised(more, PINK_FACE);
            field.setMaximumSize(field.getPreferredSize());
            body.add(section(128, Assets.Texts.get("report.more"), PlayerParts.leading(PlayerParts.row(0, field)),
                    (JComponent) Box.createVerticalStrut(10), words(Assets.Texts.get("report.movesGo"))));
            add(body, BorderLayout.CENTER);
            add(keys(cancel, send), BorderLayout.SOUTH);
            setPreferredSize(new Dimension(Math.max(560, getPreferredSize().width), 484));
        }

        PlayerReport report() {
            Moderation.Reason chosen = REASONS.get(0);
            for (int i = 0; i < reasons.size(); i++) {
                if (reasons.get(i).isSelected()) {
                    chosen = REASONS.get(i);
                }
            }
            return new PlayerReport(players.get(Math.max(0, who.getSelectedIndex())).name(), chosen,
                    more.getText().strip());
        }
    }

    /**
     * Report a bug.
     */
    static final class BugCard extends PlayerParts.BandBox {

        private final WriteBox what = new WriteBox(Assets.Texts.get("report.placeholder"));
        private final Keys.Chip on = new Keys.Chip(Assets.Texts.get("bug.on"), BLUE_FACE, BLUE_SIDE);
        private final Keys.Chip off = new Keys.Chip(Assets.Texts.get("bug.off"), BLUE_FACE, BLUE_SIDE);
        final Widgets.Button cancel = PlayerParts.key(Assets.Texts.get("common.cancel"), CANCEL, CANCEL_END, 14f);
        final Widgets.Button send = PlayerParts.key(Assets.Texts.get("bug.send"), Theme.Brand.BLUE,
                Theme.Brand.CYAN, 14f);

        BugCard(BufferedImage shot, boolean fromGame) {
            super(Assets.Texts.get("bug.title"), Theme.Brand.BLUE, Theme.Brand.CYAN);
            JPanel body = PlayerParts.column();
            body.setBorder(BorderFactory.createEmptyBorder(12, 14, 0, 14));
            what.setName("bugWhat");
            // What went wrong is a box for several lines: it grows with what is written, and the card with it.
            JComponent field = Keys.raised(what, BLUE_FACE);
            field.setAlignmentX(0f);
            JPanel wrong = PlayerParts.column();
            wrong.add(new PlayerParts.BandHeading(Assets.Texts.get("bug.what")));
            wrong.add(Box.createVerticalStrut(8));
            wrong.add(field);
            wrong.add(Box.createVerticalStrut(14));
            wrong.setAlignmentX(0f);
            body.add(wrong);
            what.onGrow(() -> {
                setPreferredSize(null);
                setPreferredSize(new Dimension(Math.max(560, getPreferredSize().width), getPreferredSize().height));
                Window window = SwingUtilities.getWindowAncestor(this);
                if (window != null) {
                    window.pack();
                }
            });
            ButtonGroup one = new ButtonGroup();
            one.add(on);
            one.add(off);
            on.setSelected(shot != null);
            off.setSelected(shot == null);
            on.setEnabled(shot != null);
            JLabel small = new JLabel();
            if (shot != null) {
                small.setIcon(new ImageIcon(shot.getScaledInstance(160, 90, Image.SCALE_SMOOTH)));
            }
            small.setPreferredSize(new Dimension(164, 94));
            small.setBorder(BorderFactory.createLineBorder(BLUE_FACE, 2));
            JPanel choice = PlayerParts.column();
            choice.add(PlayerParts.leading(PlayerParts.row(8, on, off)));
            choice.add(Box.createVerticalStrut(10));
            Widgets.Paragraph line = new Widgets.Paragraph(Assets.Texts.get(fromGame ? "bug.pictureLineGame"
                    : "bug.pictureLine"),
                    Theme.Fonts.baseFont(12.5f, true), Theme.textMuted(), 290);
            line.setAlignmentX(0f);
            choice.add(line);
            JPanel picture = new JPanel(new BorderLayout(14, 0));
            picture.setOpaque(false);
            picture.add(small, BorderLayout.LINE_START);
            picture.add(choice, BorderLayout.CENTER);
            body.add(section(146, Assets.Texts.get("bug.picture"), PlayerParts.leading(picture)));
            body.add(section(88, Assets.Texts.get("bug.adds"), words(Assets.Texts.get("bug.addsLine"))));
            add(body, BorderLayout.CENTER);
            add(keys(cancel, send), BorderLayout.SOUTH);
            setPreferredSize(new Dimension(Math.max(560, getPreferredSize().width), getPreferredSize().height));
        }

        BugReport report() {
            return new BugReport(what.getText().strip(), on.isSelected());
        }
    }

    /**
     * A box to write several lines in, in the look of the text fields of the game, with its lines one and a half
     * lines apart. It starts two lines high and grows with what is written, up to six lines; then it tells who
     * asked, so the card around it can grow too.
     */
    static final class WriteBox extends JTextPane {

        private static final int FEWEST = 2;
        private static final int MOST = 6;
        /** How far apart the lines stand: one and a half times the height of a line. */
        private static final float LINE_SPACING = 1.5f;
        private static final int COLUMNS = 34;
        private final String placeholder;
        private Runnable grown = () -> { };
        private int shownRows = FEWEST;

        /**
         * @param placeholder the hint shown while the box is empty
         */
        WriteBox(String placeholder) {
            this.placeholder = placeholder;
            setOpaque(false);
            setFont(Theme.Fonts.BASE);
            setForeground(Theme.text());
            setCaretColor(Theme.text());
            setSelectionColor(Theme.mix(Theme.neonPurple(), Theme.surface(), 0.5));
            setSelectedTextColor(Theme.text());
            setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
            javax.swing.text.SimpleAttributeSet apart = new javax.swing.text.SimpleAttributeSet();
            javax.swing.text.StyleConstants.setLineSpacing(apart, LINE_SPACING - 1f);
            javax.swing.text.StyleConstants.setFontFamily(apart, getFont().getFamily());
            javax.swing.text.StyleConstants.setFontSize(apart, getFont().getSize());
            javax.swing.text.StyleConstants.setForeground(apart, Theme.text());
            setParagraphAttributes(apart, true);
            setCharacterAttributes(apart, true);
            getAccessibleContext().setAccessibleName(placeholder);
            getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    SwingUtilities.invokeLater(WriteBox.this::fit);
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    SwingUtilities.invokeLater(WriteBox.this::fit);
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    // Only the look of the letters changed.
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    repaint();
                }
            });
        }

        /**
         * @param then run after the box became higher or lower
         */
        void onGrow(Runnable then) {
            grown = then;
        }

        /**
         * @return the height of one line with the room under it
         */
        private int lineHeight() {
            return Math.round(getFontMetrics(getFont()).getHeight() * LINE_SPACING);
        }

        /**
         * Makes the box as high as its lines need, between two and six lines.
         */
        private void fit() {
            int lines = FEWEST;
            try {
                // The lines as they are wrapped on screen: the height the text needs at this width.
                javax.swing.text.View root = getUI().getRootView(this);
                Insets in = getInsets();
                root.setSize(Math.max(1, getWidth() - in.left - in.right), Integer.MAX_VALUE);
                lines = Math.round(root.getPreferredSpan(javax.swing.text.View.Y_AXIS) / lineHeight());
            } catch (RuntimeException ex) {
                lines = getText().split("\n", -1).length;
            }
            int rows = Math.max(FEWEST, Math.min(MOST, lines));
            if (rows != shownRows) {
                shownRows = rows;
                revalidate();
                grown.run();
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Insets in = getInsets();
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.charWidth('m') * COLUMNS + in.left + in.right,
                    lineHeight() * shownRows + in.top + in.bottom);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            java.awt.geom.RoundRectangle2D box = new java.awt.geom.RoundRectangle2D.Double(2, 2, getWidth() - 4,
                    getHeight() - 4, 16, 16);
            g2.setColor(Theme.Comic.paperColor());
            g2.fill(box);
            g2.setColor(hasFocus() ? Theme.Comic.candyColor(Theme.neonPurple()) : Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(box);
            if (getDocument().getLength() == 0 && !hasFocus()) {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(getFont());
                g2.setColor(Theme.textMuted());
                FontMetrics fm = g2.getFontMetrics();
                int x = getComponentOrientation().isLeftToRight() ? getInsets().left
                        : getWidth() - getInsets().right - fm.stringWidth(placeholder);
                g2.drawString(placeholder, x, getInsets().top + fm.getAscent());
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
