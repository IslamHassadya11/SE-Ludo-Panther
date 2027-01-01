package view;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import java.util.Optional;

/**
 * The window that Export and Import of the game history open first: which games, as two cards to choose from. Classic
 * games are the course's history file, exactly as its template; Additional modes are the file of 2 vs 2, Elimination and
 * the games with the computer. Each card has its picture, a short title, one line, the modes as chips and the name of
 * its file; the chosen card has a pink frame and a pink check. CONTINUE then opens the usual file window.
 */
public final class HistoryFileDialog extends JDialog {

    private static final Color PINK = new Color(0xFF4FB8);
    private final Card classic;
    private final Card additional;
    /** {@code true} for the file of the additional game modes, or {@code null} while nothing was confirmed. */
    private Boolean chosen;

    /**
     * @param owner     the window of the game
     * @param importing {@code true} for Import, {@code false} for Export
     */
    private HistoryFileDialog(Window owner, boolean importing) {
        super(owner, Assets.Texts.get(importing ? "history.which.importTitle" : "history.which.exportTitle"),
                ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        classic = new Card(false, Assets.Texts.get("history.which.classic"), Assets.Texts.get("history.which.classicLine"),
                new String[]{"history.mode.CLASSIC"}, Assets.Texts.get("history.exportName"));
        additional = new Card(true, Assets.Texts.get("history.which.additional"),
                Assets.Texts.get("history.which.additionalLine"),
                new String[]{"history.mode.TEAMS", "history.mode.ELIMINATION", "history.mode.COMPUTER"},
                Assets.Texts.get("history.exportNameAdditional"));
        Keys.StripedCard content = new Keys.StripedCard(new BorderLayout(0, 14), true, false, new Insets(14, 30, 24, 30));
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        Decor.RibbonTitle title = new Decor.RibbonTitle(getTitle().toUpperCase(Locale.ROOT), 30f, null);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        top.add(title);
        top.add(Box.createVerticalStrut(8));
        JLabel question = new JLabel(Assets.Texts.get(importing ? "history.which.importQuestion"
                : "history.which.exportQuestion"), SwingConstants.CENTER);
        question.setFont(Theme.Fonts.baseFont(17, true));
        question.setForeground(Theme.text());
        question.setAlignmentX(Component.CENTER_ALIGNMENT);
        top.add(question);
        content.add(top, BorderLayout.NORTH);
        ButtonGroup group = new ButtonGroup();
        JPanel cards = new JPanel(new GridLayout(1, 2, 20, 0));
        cards.setOpaque(false);
        for (Card card : new Card[]{classic, additional}) {
            group.add(card);
            cards.add(card);
        }
        classic.setSelected(true);
        content.add(cards, BorderLayout.CENTER);
        Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel").toUpperCase(Locale.ROOT),
                Color.WHITE, Color.WHITE, new Color(0xD9D3F0), 24f);
        cancel.setLetterColor(Theme.Comic.inkColor());
        cancel.addActionListener(e -> dispose());
        Keys.Push go = new Keys.Push(Assets.Texts.get("common.continue").toUpperCase(Locale.ROOT),
                new Color(0x16A34A), new Color(0x34D399), new Color(0x0F7A35), 24f);
        go.addActionListener(e -> {
            chosen = additional.isSelected();
            dispose();
        });
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 16, 0));
        keys.setOpaque(false);
        keys.add(cancel);
        keys.add(go);
        content.add(keys, BorderLayout.SOUTH);
        content.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "cancel");
        content.getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        JPanel back = new JPanel(new BorderLayout());
        back.setBackground(Theme.surface());
        back.add(content);
        setContentPane(back);
        Assets.Texts.applyOrientation(this);
        pack();
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /**
     * Asks which games to export or import, over the history screen, which is dimmed meanwhile.
     *
     * @param parent    a component of the history screen
     * @param importing {@code true} for Import, {@code false} for Export
     * @return {@code true} for the file of the additional game modes, {@code false} for the course's file, or empty if
     *         cancelled
     */
    public static Optional<Boolean> choose(Component parent, boolean importing) {
        HistoryFileDialog dialog = new HistoryFileDialog(Widgets.ScreenFit.windowOf(parent), importing);
        ImportDialog.showDimmed(parent, dialog);
        return Optional.ofNullable(dialog.chosen);
    }

    /**
     * One kind of games as a card to choose: its picture, the title, a line, the modes as chips and the file.
     */
    private static final class Card extends JToggleButton {

        private final boolean modes;
        private final String line;
        private final String[] chips;
        private final String file;

        Card(boolean modes, String title, String line, String[] chips, String file) {
            super(title);
            this.modes = modes;
            this.line = line;
            this.chips = chips;
            this.file = file;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleDescription(line + " " + file);
            setPreferredSize(new Dimension(330, 290));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isSelected();
            boolean dark = Keys.dark();
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D card = new RoundRectangle2D.Double(2, 2, w - 9, h - 9, 22, 22);
            if (on) {
                g2.setColor(Theme.mix(PINK, Keys.face(), 0.35));
                g2.fill(new RoundRectangle2D.Double(7, 8, w - 9, h - 9, 22, 22));
            }
            g2.setColor(on ? Theme.mix(PINK, Keys.face(), dark ? 0.16 : 0.06) : Keys.face());
            g2.fill(card);
            g2.setColor(on ? PINK : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.4));
            g2.setStroke(new BasicStroke(on ? 3f : 2f));
            g2.draw(card);
            // The check in the corner: pink with a white tick when chosen, an empty ring otherwise.
            Ellipse2D tick = new Ellipse2D.Double(w - 44, 12, 26, 26);
            if (on) {
                g2.setColor(PINK);
                g2.fill(tick);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(tick);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(new int[]{w - 37, w - 32, w - 24}, new int[]{25, 31, 19}, 3);
            } else {
                g2.setColor(Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.5));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(tick);
            }
            double cx = w / 2.0;
            if (modes) {
                // Three panthers side by side.
                Color[] colors = {Theme.Brand.PINK, Theme.Brand.BLUE, new Color(0x22C55E)};
                for (int i = 0; i < colors.length; i++) {
                    Theme.Panther.paintAvatar(g2, cx + (i - 1) * 54, 66, 64, colors[i], 0.4);
                }
            } else {
                paintBoard(g2, cx - 44, 22, 88);
            }
            g2.setFont(Theme.Fonts.comicFont(28f, getText()));
            g2.setColor(Keys.text());
            centered(g2, getText().toUpperCase(Locale.ROOT), cx, 148);
            g2.setFont(Theme.Fonts.baseFont(14, false));
            g2.setColor(Theme.textMuted());
            centered(g2, line, cx, 172);
            // The modes as chips.
            g2.setFont(Theme.Fonts.baseFont(12, true));
            FontMetrics fm = g2.getFontMetrics();
            double total = -6;
            for (String chip : chips) {
                total += fm.stringWidth(Assets.Texts.get(chip)) + 20 + 6;
            }
            double x = cx - total / 2;
            for (String chip : chips) {
                String text = Assets.Texts.get(chip);
                double cw = fm.stringWidth(text) + 20;
                RoundRectangle2D pill = new RoundRectangle2D.Double(x, 190, cw, 24, 24, 24);
                g2.setColor(chipColor(chip));
                g2.fill(pill);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(pill);
                g2.setColor(new Color(0x1E1B3A));
                g2.drawString(text, (float) (x + 10), (float) (190 + (24 + fm.getAscent() - fm.getDescent()) / 2.0));
                x += cw + 6;
            }
            // The file.
            g2.setFont(Theme.Fonts.baseFont(12, true));
            fm = g2.getFontMetrics();
            double fw = fm.stringWidth(file) + 24;
            RoundRectangle2D fileTag = new RoundRectangle2D.Double(cx - fw / 2, 230, fw, 24, 10, 10);
            g2.setColor(Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), dark ? 0.25 : 0.12));
            g2.fill(fileTag);
            g2.setColor(Theme.textMuted());
            g2.drawString(file, (float) (cx - fw / 2 + 12), (float) (230 + (24 + fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }

        private static Color chipColor(String chip) {
            return switch (chip) {
                case "history.mode.TEAMS" -> new Color(0xFFB3E6);
                case "history.mode.ELIMINATION" -> new Color(0xFFC58F);
                case "history.mode.COMPUTER" -> new Color(0xA9ECFF);
                default -> Color.WHITE;
            };
        }

        private static void centered(Graphics2D g2, String text, double cx, double baseline) {
            g2.drawString(text, (float) (cx - g2.getFontMetrics().stringWidth(text) / 2.0), (float) baseline);
        }

        /**
         * A small board: the four corners in the colors of the game, the track between them, the home in the middle.
         */
        private static void paintBoard(Graphics2D g2, double x, double y, double size) {
            RoundRectangle2D outline = new RoundRectangle2D.Double(x, y, size, size, 12, 12);
            g2.setColor(new Color(0xF6F3FF));
            g2.fill(outline);
            double c = size * 0.4;
            Color[] corners = {new Color(0x2EE66B), new Color(0x3D9BFF), new Color(0xFF4D5E), new Color(0xFFD23F)};
            double[][] at = {{x, y}, {x + size - c, y}, {x + size - c, y + size - c}, {x, y + size - c}};
            for (int i = 0; i < 4; i++) {
                RoundRectangle2D corner = new RoundRectangle2D.Double(at[i][0] + 4, at[i][1] + 4, c - 8, c - 8, 8, 8);
                g2.setColor(Theme.mix(corners[i], Color.WHITE, 0.75));
                g2.fill(corner);
                g2.setColor(corners[i].darker());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(corner);
            }
            g2.setColor(new Color(0x8B5CF6));
            double m = size / 2;
            java.awt.geom.Path2D home = new java.awt.geom.Path2D.Double();
            home.moveTo(x + m, y + m - 10);
            home.lineTo(x + m + 10, y + m);
            home.lineTo(x + m, y + m + 10);
            home.lineTo(x + m - 10, y + m);
            home.closePath();
            g2.fill(home);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(outline);
        }
    }
}
