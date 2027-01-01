package view;

import model.BoardDesign;
import model.Game;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The windows of the board editor for boards that come in and go out: Import a board, Export boards, and the small
 * window where a share code is typed. Import and Export show the picture of the board on the left.
 */
public final class BoardFileWindows {

    /** How a board that comes in is kept. */
    public enum ImportChoice {
        /** The name is free: the board is added to the saved boards. */
        ADD,
        /** A saved board has this name: the new one is added under the next free number. */
        KEEP_BOTH,
        /** A saved board has this name: the new one takes its place. */
        REPLACE
    }

    /** What is exported. */
    public enum What {
        /** The board on screen. */
        THIS_BOARD,
        /** Every saved board. */
        ALL_BOARDS
    }

    /** How it is exported. */
    public enum How {
        /** A board file. */
        FILE,
        /** A share code, for the board on screen. */
        CODE
    }

    /**
     * What was chosen in the Export window.
     *
     * @param what what to export
     * @param how  as a file or as a share code
     */
    public record ExportChoice(What what, How how) {
    }

    private static final Color INK = new Color(0x1B1838);
    private static final Color BLUE = new Color(0x2563EB);

    /**
     * Only static windows; no objects of this class are created.
     */
    private BoardFileWindows() {
    }

    /**
     * Shows a board that comes in and asks how to keep it.
     *
     * @param parent    a component of the game screen
     * @param design    the board
     * @param preview   a match on that board, for its picture
     * @param source    where it comes from: the name of the file, or that it is a share code
     * @param taken     {@code true} if a saved board already has the name of this one
     * @param nextName  the name the board gets if both are kept
     * @return how to keep it, or empty if the window was cancelled
     */
    public static Optional<ImportChoice> askImport(Component parent, BoardDesign design, Game.State preview,
                                                   String source, boolean taken, String nextName) {
        ImportChoice[] chosen = {null};
        String title = Assets.Texts.get("boards.import.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        float s = SaveWindows.scale(parent);
        Keys.StripedCard card = card(s);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(SaveWindows.ribbon(title, BLUE, Theme.Brand.CYAN, s), c);

        c.gridy++;
        c.gridwidth = 1;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(px(6, s), 0, 0, px(20, s));
        card.add(new SaveWindows.BoardPicture(preview, px(190, s)), c);

        JPanel facts = column();
        facts.add(start(words(design.name(), 20 * s, true, Theme.text())));
        facts.add(Box.createVerticalStrut(px(4, s)));
        facts.add(start(words(Assets.Texts.get("boards.import.from", source, Assets.Texts.level(design.level()),
                design.squares().length()), 13 * s, true, Theme.textMuted())));
        facts.add(Box.createVerticalStrut(px(10, s)));
        JPanel counts = new JPanel(new GridLayout(1, 3, px(8, s), 0));
        counts.setOpaque(false);
        counts.add(new CountCard(design.questions(), Assets.Texts.get("boards.questions"), new Color(0x16A34A), s));
        counts.add(new CountCard(design.surprises(), Assets.Texts.get("boards.surprises"), new Color(0xDB2777), s));
        counts.add(new CountCard(design.stars(), Assets.Texts.get("boards.stars"), new Color(0xB45309), s));
        facts.add(start(counts));
        facts.add(Box.createVerticalStrut(px(10, s)));
        facts.add(start(new Line(Assets.Texts.get(design.isPlayable() ? "boards.playable" : "boards.notPlayable",
                Assets.Texts.level(design.level())), design.isPlayable(), s)));
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(px(6, s), 0, 0, 0);
        card.add(facts, c);

        List<Option> options = new ArrayList<>();
        if (taken) {
            c.gridx = 0;
            c.gridy++;
            c.gridwidth = 2;
            c.insets = new Insets(px(14, s), 0, px(6, s), 0);
            card.add(start(heading(Assets.Texts.get("boards.import.how"), s)), c);
            options.add(new Option(Assets.Texts.get("boards.import.keepBoth"),
                    Assets.Texts.get("boards.import.keepBothLine", nextName), s));
            options.add(new Option(Assets.Texts.get("boards.import.replace"),
                    Assets.Texts.get("boards.import.replaceLine", design.name()), s));
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            card.add(row(options, s), c);
            choose(options, 0);
        }
        Keys.Push add = green(Assets.Texts.get("boards.import.add"), s);
        add.setEnabled(design.isPlayable());
        add.addActionListener(e -> {
            chosen[0] = !taken ? ImportChoice.ADD : options.get(0).chosen ? ImportChoice.KEEP_BOTH
                    : ImportChoice.REPLACE;
            dialog.dispose();
        });
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        c.insets = new Insets(px(16, s), 0, 0, 0);
        card.add(lastRow(dialog, add, s), c);
        SaveWindows.show(dialog, parent, card, add, () -> chosen[0] = null, title + ". " + design.name());
        return Optional.ofNullable(chosen[0]);
    }

    /**
     * Asks what to export and how.
     *
     * @param parent  a component of the game screen
     * @param design  the board on screen, under its name
     * @param preview the match on that board, for its picture
     * @param saved   how many boards are saved
     * @return what was chosen, or empty if the window was cancelled
     */
    public static Optional<ExportChoice> askExport(Component parent, BoardDesign design, Game.State preview,
                                                   int saved) {
        ExportChoice[] chosen = {null};
        String title = Assets.Texts.get("boards.export.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        float s = SaveWindows.scale(parent);
        Keys.StripedCard card = card(s);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(SaveWindows.ribbon(title, BLUE, Theme.Brand.CYAN, s), c);

        JPanel picture = column();
        picture.add(new SaveWindows.BoardPicture(preview, px(190, s)));
        picture.add(Box.createVerticalStrut(px(4, s)));
        JComponent under = words(design.name(), 15 * s, true, Theme.text());
        under.setAlignmentX(Component.CENTER_ALIGNMENT);
        picture.add(under);
        c.gridy++;
        c.gridwidth = 1;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(px(6, s), 0, 0, px(20, s));
        card.add(picture, c);

        List<Option> whats = List.of(
                new Option(Assets.Texts.get("boards.export.this"), design.name(), s),
                new Option(Assets.Texts.get("boards.export.all"), Assets.Texts.get(saved == 1
                        ? "boards.export.allLineOne" : "boards.export.allLine", saved), s));
        List<Option> hows = List.of(
                new Option(Assets.Texts.get("boards.export.file"), Assets.Texts.get("boards.export.fileLine"), s),
                new Option(Assets.Texts.get("boards.export.code"), Assets.Texts.get("boards.export.codeLine"), s));
        Line ready = new Line(" ", true, s);
        Keys.Push export = green(Assets.Texts.get("boards.export.go"), s);
        Runnable refresh = () -> {
            // A share code holds one board, so it goes with This board only.
            boolean one = whats.get(0).chosen;
            hows.get(1).setEnabled(one);
            if (!one && hows.get(1).chosen) {
                choose(hows, 0);
            }
            int boards = one ? 1 : saved;
            ready.show(boards == 0 ? Assets.Texts.get("boards.export.none")
                    : one ? Assets.Texts.get("boards.export.readyOne", design.specials())
                    : Assets.Texts.get(boards == 1 ? "boards.export.readyAllOne" : "boards.export.readyAll", boards),
                    boards > 0);
            export.setEnabled(boards > 0);
        };
        for (List<Option> group : List.of(whats, hows)) {
            for (Option option : group) {
                option.addActionListener(e -> {
                    if (option.isEnabled()) {
                        choose(group, group.indexOf(option));
                        refresh.run();
                    }
                });
            }
        }
        JPanel choices = column();
        choices.add(start(heading(Assets.Texts.get("boards.export.what"), s)));
        choices.add(Box.createVerticalStrut(px(6, s)));
        choices.add(start(row(whats, s)));
        choices.add(Box.createVerticalStrut(px(12, s)));
        choices.add(start(heading(Assets.Texts.get("boards.export.how"), s)));
        choices.add(Box.createVerticalStrut(px(6, s)));
        choices.add(start(row(hows, s)));
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(px(6, s), 0, 0, 0);
        card.add(choices, c);

        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        c.insets = new Insets(px(14, s), 0, 0, 0);
        card.add(ready, c);
        export.addActionListener(e -> {
            What what = whats.get(0).chosen ? What.THIS_BOARD : What.ALL_BOARDS;
            chosen[0] = new ExportChoice(what, hows.get(0).chosen ? How.FILE : How.CODE);
            dialog.dispose();
        });
        c.gridy++;
        c.insets = new Insets(px(16, s), 0, 0, 0);
        card.add(lastRow(dialog, export, s), c);
        choose(whats, 0);
        choose(hows, 0);
        refresh.run();
        SaveWindows.show(dialog, parent, card, export, () -> chosen[0] = null, title);
        return Optional.ofNullable(chosen[0]);
    }

    /**
     * Asks for a share code.
     *
     * @param parent a component of the game screen
     * @return the code as it was typed, or empty if the window was cancelled or nothing was typed
     */
    public static Optional<String> askCode(Component parent) {
        String[] typed = {null};
        String title = Assets.Texts.get("boards.code.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        float s = SaveWindows.scale(parent);
        Keys.StripedCard card = card(s);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(SaveWindows.ribbon(title, BLUE, Theme.Brand.CYAN, s), c);
        c.gridy++;
        c.insets = new Insets(px(4, s), 0, px(10, s), 0);
        card.add(words(Assets.Texts.get("boards.code.line"), 15 * s, true, Theme.text()), c);
        Widgets.TextField field = new Widgets.TextField(30, BoardDesign.CODE_START + "…");
        field.setFont(Theme.Fonts.baseFont(Math.round(16 * s), true));
        c.gridy++;
        card.add(field, c);
        Keys.Push open = green(Assets.Texts.get("boards.code.open"), s);
        open.addActionListener(e -> {
            typed[0] = field.getText();
            dialog.dispose();
        });
        c.gridy++;
        c.insets = new Insets(px(16, s), 0, 0, 0);
        card.add(lastRow(dialog, open, s), c);
        SaveWindows.show(dialog, parent, card, open, () -> typed[0] = null, title);
        return Optional.ofNullable(typed[0]).map(String::strip).filter(text -> !text.isEmpty());
    }

    // ------------------------------------------------------------------ the parts

    private static int px(double value, float s) {
        return (int) Math.round(value * s);
    }

    private static Keys.StripedCard card(float s) {
        return new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(px(20, s), px(30, s), px(24, s),
                px(30, s)));
    }

    private static JPanel column() {
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        return column;
    }

    private static <T extends JComponent> T start(T part) {
        part.setAlignmentX(Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT
                : Component.LEFT_ALIGNMENT);
        return part;
    }

    private static JLabel words(String text, float size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.Fonts.baseFont(Math.round(size), bold));
        label.setForeground(color);
        return label;
    }

    private static JLabel heading(String text, float s) {
        JLabel label = new JLabel(text.toUpperCase(Locale.ROOT));
        label.setFont(Theme.Fonts.comicFont(18 * s, label.getText()).deriveFont(Font.ITALIC));
        label.setForeground(Keys.dark() ? new Color(0x93C5FD) : BLUE);
        // The letters lean; the extra room keeps the last one whole.
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
        return label;
    }

    private static JPanel row(List<Option> options, float s) {
        JPanel row = new JPanel(new GridLayout(1, options.size(), px(8, s), 0));
        row.setOpaque(false);
        options.forEach(row::add);
        return row;
    }

    private static void choose(List<Option> options, int index) {
        for (int i = 0; i < options.size(); i++) {
            options.get(i).setChosen(i == index);
        }
    }

    private static Keys.Push green(String text, float s) {
        return new Keys.Push(text.toUpperCase(Locale.ROOT), new Color(0x16A34A), new Color(0x34D399),
                new Color(0x0F7A35), 20 * s);
    }

    private static JPanel lastRow(JDialog dialog, JButton go, float s) {
        BoardEditorPanel.WhiteKey cancel = new BoardEditorPanel.WhiteKey(Assets.Texts.get("common.cancel"));
        cancel.addActionListener(e -> dialog.dispose());
        JPanel row = new JPanel(new FlowLayout(FlowLayout.TRAILING, px(12, s), 0));
        row.setOpaque(false);
        row.add(cancel);
        row.add(go);
        return row;
    }

    /**
     * A choice of a window: a white card with a bold name and a line under it; the chosen one has a blue frame, a
     * light blue face and a blue check mark.
     */
    static final class Option extends JButton {

        private final String name;
        private final String line;
        private final float s;
        private boolean chosen;

        Option(String name, String line, float s) {
            super(name);
            this.name = name;
            this.line = line;
            this.s = s;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
            repaint();
        }

        boolean isChosen() {
            return chosen;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics bold = getFontMetrics(Theme.Fonts.baseFont(px(14, s), true));
            FontMetrics small = getFontMetrics(Theme.Fonts.baseFont(px(12, s), false));
            int width = Math.max(bold.stringWidth(name) + px(40, s), small.stringWidth(line) + px(24, s));
            return new Dimension(Math.max(px(150, s), width), px(58, s));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 10, 10);
            g2.setColor(chosen ? (Keys.dark() ? new Color(0x1E2A4A) : new Color(0xEFF6FF))
                    : Popups.Question.face());
            g2.fill(box);
            g2.setColor(chosen ? BLUE : (Keys.dark() ? new Color(0x4B4B6E) : new Color(0xD4D4E3)));
            g2.setStroke(new BasicStroke(chosen ? 2.6f : 1.6f));
            g2.draw(box);
            float alpha = isEnabled() ? 1f : 0.45f;
            g2.setComposite(AlphaComposite.SrcOver.derive(alpha));
            g2.setFont(Theme.Fonts.baseFont(px(14, s), true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Popups.Question.letters());
            int pad = px(12, s);
            g2.drawString(name, ltr ? pad : w - pad - fm.stringWidth(name), h * 0.42f);
            g2.setFont(Theme.Fonts.baseFont(px(12, s), false));
            FontMetrics lm = g2.getFontMetrics();
            g2.drawString(line, ltr ? pad : w - pad - lm.stringWidth(line), h * 0.42f + lm.getHeight() + 1);
            if (chosen) {
                double size = px(16, s);
                double cx = ltr ? w - pad - size / 2 : pad + size / 2;
                double cy = h * 0.34;
                g2.setColor(BLUE);
                g2.fill(new java.awt.geom.Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.geom.Path2D check = new java.awt.geom.Path2D.Double();
                check.moveTo(cx - size * 0.24, cy);
                check.lineTo(cx - size * 0.05, cy + size * 0.2);
                check.lineTo(cx + size * 0.26, cy - size * 0.18);
                g2.draw(check);
            }
            g2.dispose();
        }
    }

    /**
     * A number on a card: how many question squares, surprise squares or stars the board has, in its color.
     */
    private static final class CountCard extends JLabel {

        private final String number;
        private final String label;
        private final Color color;
        private final float s;

        CountCard(int number, String label, Color color, float s) {
            this.number = Integer.toString(number);
            this.label = label;
            this.color = color;
            this.s = s;
            getAccessibleContext().setAccessibleName(number + " " + label);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(px(112, s), px(74, s));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth() - 4;
            int h = getHeight() - 5;
            g2.setColor(color);
            g2.fill(new RoundRectangle2D.Double(3, 4, w, h, 10, 10));
            g2.setColor(Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w, h, 10, 10));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w, h, 10, 10));
            g2.setFont(Theme.Fonts.comicFont(30 * s, number).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : color);
            g2.drawString(number, 1 + (w - fm.stringWidth(number)) / 2f, h * 0.52f);
            g2.setFont(Theme.Fonts.baseFont(px(12, s), true));
            FontMetrics lm = g2.getFontMetrics();
            g2.setColor(Popups.Question.letters());
            g2.drawString(label, 1 + (w - lm.stringWidth(label)) / 2f, h * 0.86f);
            g2.dispose();
        }
    }

    /**
     * A line in a box: green for good news, red for a problem.
     */
    private static final class Line extends JLabel {

        private boolean good;

        Line(String text, boolean good, float s) {
            super(text);
            this.good = good;
            setFont(Theme.Fonts.baseFont(px(13, s), true));
            setBorder(BorderFactory.createEmptyBorder(px(9, s), px(12, s), px(9, s), px(12, s)));
            setForeground(good ? new Color(0x166534) : new Color(0x9F1239));
        }

        void show(String text, boolean good) {
            this.good = good;
            setText(text);
            setForeground(good ? new Color(0x166534) : new Color(0x9F1239));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 10, 10);
            g2.setColor(good ? new Color(0xDCFCE7) : new Color(0xFFE4E6));
            g2.fill(box);
            g2.setColor(good ? new Color(0x4ADE80) : new Color(0xFB7185));
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(box);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
