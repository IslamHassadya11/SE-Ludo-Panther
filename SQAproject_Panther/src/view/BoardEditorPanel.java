package view;

import model.Board;
import model.BoardDesign;
import model.Game;
import model.Piece;
import model.Square;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The board editor of the admin, shown beside the board of a test game in the place of the test panel. It has two
 * parts: {@link Tools} where the test panel stands (what to put on the board), and {@link Side} at the other side of
 * the board (the name of the board, Save, Play it, the share code, export and import). Both are built like the test
 * panel: the big title, the same boxes and the same frame.
 */
public final class BoardEditorPanel {

    /**
     * Receives the admin's choices in the board editor.
     */
    public interface Listener {

        /**
         * A square of the board was clicked with a tool.
         *
         * @param square        the square
         * @param type          what to put there; {@link Square.Type#REGULAR} for the eraser
         * @param questionLevel the difficulty of a question square, or {@code null}
         */
        void squareChosen(Square square, Square.Type type, Game.Level questionLevel);

        /**
         * TEST PANEL was pressed: the test panel comes back.
         */
        void testPanelChosen();

        /**
         * A square of the board was clicked with the paint: it gets a color of its own, or loses it.
         *
         * @param square  the square
         * @param rgb     the color to paint it with as RGB, or {@code null} to clear its paint and its picture
         * @param picture {@code true} to put a panther picture on it
         */
        default void squarePainted(Square square, Integer rgb, boolean picture) {
        }

        /**
         * A color was chosen for a whole kind of squares, or for the frame of the board.
         *
         * @param kind the kind
         * @param rgb  the color as RGB, or {@code null} to give the kind its own color back
         */
        default void lookKindChosen(model.BoardLook.Kind kind, Integer rgb) {
        }

        /**
         * The whole look of the board is taken off: every kind and every square gets its own color back.
         */
        default void lookCleared() {
        }

        /**
         * SAVE was pressed.
         *
         * @param name the name typed for the board
         */
        void saveChosen(String name);

        /**
         * PLAY IT was pressed: a normal match on this board.
         *
         * @param name the name typed for the board
         */
        void playChosen(String name);

        /**
         * EXPORT TO A FILE was pressed.
         *
         * @param name the name typed for the board
         */
        void exportChosen(String name);

        /**
         * GET CODE was pressed: a share code of the Panther server for the board as it stands.
         *
         * @param name the name typed for the board
         */
        void codeChosen(String name);

        /**
         * IMPORT FROM A FILE was pressed.
         */
        void importFileChosen();

        /**
         * IMPORT A CODE was pressed.
         */
        void importCodeChosen();
    }

    /** What a tool puts on a square. */
    enum Tool {
        QUESTION(Square.Type.QUESTION, new Color(0x16A34A), "?"),
        SURPRISE(Square.Type.SURPRISE, new Color(0xDB2777), "+"),
        STAR(Square.Type.STAR, new Color(0xD97706), "★"),
        ERASER(Square.Type.REGULAR, new Color(0x4B5563), "×");

        private final Square.Type type;
        private final Color color;
        private final String sign;

        Tool(Square.Type type, Color color, String sign) {
            this.type = type;
            this.color = color;
            this.sign = sign;
        }
    }

    private static final Color INK = new Color(0x1B1838);
    /** The widths of the two panels. */
    private static final int TOOLS_WIDTH = 370;
    private static final int SIDE_WIDTH = 340;

    /**
     * @param text  a hint
     * @param width the width at which its lines wrap
     * @return the hint in small grey letters
     */
    private static JComponent hint(String text, int width) {
        return new Widgets.Paragraph(text, Theme.Fonts.baseFont(12, true), TestPanel.muted(), width);
    }

    /**
     * Only the two panels; no objects of this class are created.
     */
    private BoardEditorPanel() {
    }

    /**
     * @param game a match
     * @return the board of the match as a design, under a name that is only a placeholder
     */
    static BoardDesign designOf(Game.State game) {
        return BoardDesign.of("board", game.board());
    }

    // ------------------------------------------------------------------ the tools

    /**
     * The part where the test panel stands: the tools, the level of a question square, and how to use them.
     */
    public static final class Tools extends JPanel implements BoardPanel.TestEdits, Game.Listener {

        private final Game.State game;
        private final Listener listener;
        private final List<ToolRow> rows = new ArrayList<>();
        private final List<LevelPill> levels = new ArrayList<>();
        private Tool tool = Tool.QUESTION;
        private Game.Level questionLevel = Game.Level.EASY;
        /** The colors a single square can be painted with. */
        private static final Color[] PAINTS = {new Color(0xFF4FB8), new Color(0xFF9F1C), new Color(0xFFD23F),
            new Color(0x2EE66B), new Color(0x38BDF8), new Color(0x8B5CF6), new Color(0xE5484D),
            new Color(0xF4F4F5)};
        /** The paint that is chosen now: a click on a square paints it. {@code null} while a tool is chosen. */
        private Color brush;
        /** {@code true} while Clear a square is chosen: a click takes the paint and the picture off a square. */
        private boolean clearing;
        /** {@code true} if a painted square also gets a panther picture. */
        private boolean picture;
        private final List<Swatch> swatches = new ArrayList<>();
        private final List<KindDot> kindDots = new ArrayList<>();
        private LevelPill pictureKey;
        private LevelPill clearKey;

        /**
         * @param game     the test game whose board is edited
         * @param listener receives the admin's choices
         */
        public Tools(Game.State game, Listener listener) {
            super(new GridBagLayout());
            this.game = game;
            this.listener = listener;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(24, 18, 16, 18));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            c.insets = new Insets(0, 0, 6, 0);
            // The two tabs of the panel beside the board: the test panel and this editor.
            c.insets = new Insets(0, 0, 14, 0);
            add(new TestPanel.Tabs(true, listener::testPanelChosen), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 6, 0);
            add(new TestPanel.Title(Assets.Texts.get("editor.title").toUpperCase(Locale.ROOT)), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 10, 0);
            add(new Keys.Underline(130), c);
            c.insets = new Insets(0, 0, 14, 0);

            TestPanel.Box put = new TestPanel.Box(Assets.Texts.get("editor.put"));
            for (Tool each : Tool.values()) {
                // A level without questions and surprises has only stars to put and to erase.
                boolean special = each == Tool.QUESTION || each == Tool.SURPRISE;
                if (special && game.level().questionSquares() == 0) {
                    continue;
                }
                ToolRow row = new ToolRow(each);
                row.addActionListener(e -> choose(each));
                rows.add(row);
                put.line(row);
            }
            c.gridy++;
            add(put, c);

            if (game.level().questionSquares() > 0) {
                TestPanel.Box level = new TestPanel.Box(Assets.Texts.get("editor.questionLevel"));
                JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
                pills.setOpaque(false);
                for (Game.Level each : Game.Level.values()) {
                    LevelPill pill = new LevelPill(each);
                    pill.addActionListener(e -> {
                        questionLevel = each;
                        choose(Tool.QUESTION);
                    });
                    levels.add(pill);
                    pills.add(pill);
                }
                level.line(pills);
                c.gridy++;
                add(level, c);
            } else {
                tool = Tool.STAR;
            }

            // The look of the board: a color for a whole kind of squares, and paint for single squares.
            TestPanel.Box kinds = new TestPanel.Box(Assets.Texts.get("editor.look"));
            JPanel dots = new JPanel(new GridLayout(1, 0, 4, 0));
            dots.setOpaque(false);
            for (model.BoardLook.Kind each : model.BoardLook.Kind.values()) {
                boolean special = each == model.BoardLook.Kind.QUESTION || each == model.BoardLook.Kind.SURPRISE;
                if (special && game.level().questionSquares() == 0) {
                    continue;
                }
                KindDot dot = new KindDot(each);
                dot.addActionListener(e -> ColorPickerWindow.show(this, dot.shown())
                        .ifPresent(color -> listener.lookKindChosen(each, color.getRGB() & 0xFFFFFF)));
                kindDots.add(dot);
                dots.add(dot);
            }
            kinds.line(dots);
            LevelPill reset = new LevelPill(Assets.Texts.get("editor.look.reset"));
            reset.setName("editorLookReset");
            reset.addActionListener(e -> listener.lookCleared());
            JPanel resetRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            resetRow.setOpaque(false);
            resetRow.add(reset);
            kinds.line(resetRow);
            c.gridy++;
            add(kinds, c);

            TestPanel.Box paint = new TestPanel.Box(Assets.Texts.get("editor.paint"));
            JPanel colors = new JPanel(new GridLayout(1, PAINTS.length, 5, 0));
            colors.setOpaque(false);
            for (Color each : PAINTS) {
                Swatch swatch = new Swatch(each);
                swatch.addActionListener(e -> {
                    brush = each;
                    clearing = false;
                    refresh();
                });
                swatches.add(swatch);
                colors.add(swatch);
            }
            paint.line(colors);
            pictureKey = new LevelPill(Assets.Texts.get("editor.paint.picture"));
            pictureKey.setName("editorPaintPicture");
            pictureKey.addActionListener(e -> {
                picture = !picture;
                refresh();
            });
            clearKey = new LevelPill(Assets.Texts.get("editor.paint.clear"));
            clearKey.setName("editorPaintClear");
            clearKey.addActionListener(e -> {
                clearing = !clearing;
                if (clearing) {
                    brush = null;
                }
                refresh();
            });
            JPanel paintKeys = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
            paintKeys.setOpaque(false);
            paintKeys.add(pictureKey);
            paintKeys.add(clearKey);
            paint.line(paintKeys);
            c.gridy++;
            add(paint, c);

            c.gridy++;
            c.insets = new Insets(0, 4, 10, 4);
            add(hint(Assets.Texts.get("editor.hint") + " " + Assets.Texts.get("editor.paint.hint"), TOOLS_WIDTH - 60),
                    c);
            c.gridy++;
            c.fill = GridBagConstraints.NONE;
            c.anchor = GridBagConstraints.LINE_START;
            add(new Pill(Assets.Texts.get("editor.boardSize", Assets.Texts.level(game.level()),
                    game.board().sharedTrack().size())), c);
            // What is left of the height stays empty under the parts.
            c.gridy++;
            c.weighty = 1;
            add(Box.createVerticalGlue(), c);
            game.addListener(this);
            refresh();
        }

        private void choose(Tool chosen) {
            tool = chosen;
            // A tool was taken up: the paint is put down.
            brush = null;
            clearing = false;
            refresh();
        }

        /**
         * Shows the numbers of the board as it stands now, and which tool is chosen.
         */
        void refresh() {
            BoardDesign design = designOf(game);
            boolean painting = brush != null || clearing;
            for (Swatch swatch : swatches) {
                swatch.setChosen(swatch.color.equals(brush));
            }
            if (pictureKey != null) {
                pictureKey.setChosen(picture);
                clearKey.setChosen(clearing);
            }
            model.BoardLook look = game.board().look();
            for (KindDot dot : kindDots) {
                dot.show(look.kind(dot.kind).map(Color::new).orElse(null));
            }
            for (ToolRow row : rows) {
                row.setChosen(row.tool == tool && !painting);
                row.setCount(switch (row.tool) {
                    case QUESTION -> Assets.Texts.get("editor.count", design.questions(), game.level().questionSquares());
                    case SURPRISE -> Assets.Texts.get("editor.count", design.surprises(), game.level().surpriseSquares());
                    case STAR -> Assets.Texts.get("editor.count", design.stars(), game.level().protectionSquares());
                    case ERASER -> "";
                });
            }
            for (LevelPill pill : levels) {
                pill.setChosen(pill.level == questionLevel);
            }
            repaint();
        }

        /**
         * Takes the panel off the match, when the editor closes.
         */
        public void close() {
            game.removeListener(this);
        }

        /**
         * @return the tool that is chosen now
         */
        Tool tool() {
            return tool;
        }

        /**
         * @return the keys of the tools, in their order, then the keys of the question levels
         */
        List<AbstractButton> keys() {
            List<AbstractButton> all = new ArrayList<>(rows);
            all.addAll(levels);
            return all;
        }

        /**
         * @return the count each tool shows, in the order of the tools
         */
        List<String> counts() {
            return rows.stream().map(row -> row.count).toList();
        }

        @Override
        public void squareClicked(Square square) {
            if (clearing) {
                listener.squarePainted(square, null, false);
            } else if (brush != null) {
                listener.squarePainted(square, brush.getRGB() & 0xFFFFFF, picture);
            } else {
                listener.squareChosen(square, tool.type, tool == Tool.QUESTION ? questionLevel : null);
            }
        }

        /**
         * @return the keys of the look: the dots of the kinds, the paints, then Panther picture and Clear a square
         */
        List<AbstractButton> lookKeys() {
            List<AbstractButton> all = new ArrayList<>(kindDots);
            all.addAll(swatches);
            all.add(pictureKey);
            all.add(clearKey);
            return all;
        }

        @Override
        public void pantherDropped(Piece piece, Square square, boolean inCastle) {
            // The editor changes squares only; the panthers stay where they are.
        }

        @Override
        public void testChanged() {
            refresh();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(TOOLS_WIDTH, super.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            TestPanel.paintCard(g, getWidth(), getHeight());
        }
    }

    // ------------------------------------------------------------------ this board

    /**
     * The part at the other side of the board: the name of the board, whether it can be played, Save and Play it,
     * the share code with Copy, and export and import.
     */
    public static final class Side extends JPanel implements Game.Listener {

        private final Game.State game;
        private final Widgets.TextField name = new Widgets.TextField(14, Assets.Texts.get("editor.name"));
        private final StatusBox status = new StatusBox();
        private final CodeBox code = new CodeBox();
        private final Widgets.Button save = TestPanel.button(Assets.Texts.get("editor.save").toUpperCase(Locale.ROOT),
                new Color(0x34D399), new Color(0x16A34A));
        private final Widgets.Button play = TestPanel.button(Assets.Texts.get("editor.play").toUpperCase(Locale.ROOT),
                Theme.Brand.BLUE, new Color(0x1D6FD1));
        /** A line of the last thing that was done or refused, shown in place of the numbers until the board changes. */
        private String note;
        private boolean noteGood;

        /**
         * @param game     the test game whose board is edited
         * @param listener receives the admin's choices
         */
        public Side(Game.State game, Listener listener) {
            super(new GridBagLayout());
            this.game = game;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(24, 18, 16, 18));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            c.insets = new Insets(0, 0, 14, 0);

            TestPanel.Box board = new TestPanel.Box(Assets.Texts.get("editor.thisBoard"));
            name.setText(Assets.Texts.get("editor.newName"));
            name.setFont(Theme.Fonts.baseFont(14, true));
            name.putClientProperty("testPanel.stretch", true);
            board.row(TestPanel.label(Assets.Texts.get("editor.name")), name);
            board.line(status);
            JPanel keys = new JPanel(new GridLayout(1, 2, 10, 0));
            keys.setOpaque(false);
            keys.add(save);
            keys.add(play);
            board.line(keys);
            add(board, c);

            TestPanel.Box share = new TestPanel.Box(Assets.Texts.get("editor.share"));
            copy = TestPanel.button(Assets.Texts.get("editor.getCode").toUpperCase(Locale.ROOT),
                    Theme.Brand.BLUE, new Color(0x1D6FD1));
            code.putClientProperty("testPanel.stretch", true);
            share.row(code, copy);
            c.gridy++;
            add(share, c);

            TestPanel.Box files = new TestPanel.Box(Assets.Texts.get("editor.files"));
            WhiteKey export = new WhiteKey(Assets.Texts.get("editor.export"));
            WhiteKey importFile = new WhiteKey(Assets.Texts.get("editor.importFile"));
            WhiteKey importCode = new WhiteKey(Assets.Texts.get("editor.importCode"));
            files.line(export);
            files.line(importFile);
            files.line(importCode);
            files.line(hint(Assets.Texts.get("editor.filesHint"), SIDE_WIDTH - 84));
            c.gridy++;
            add(files, c);
            c.gridy++;
            c.weighty = 1;
            add(Box.createVerticalGlue(), c);

            save.addActionListener(e -> listener.saveChosen(name.getText()));
            play.addActionListener(e -> listener.playChosen(name.getText()));
            export.addActionListener(e -> listener.exportChosen(name.getText()));
            importFile.addActionListener(e -> listener.importFileChosen());
            importCode.addActionListener(e -> listener.importCodeChosen());
            copy.addActionListener(e -> {
                if (!hasCode()) {
                    // No code yet for the board as it stands: the Panther server is asked for one.
                    listener.codeChosen(name.getText());
                    return;
                }
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new java.awt.datatransfer.StringSelection(code.text), null);
                    showNote(Assets.Texts.get("editor.copied"), true);
                } catch (RuntimeException ex) {
                    // No clipboard on this computer: the code stays on screen to be typed off.
                    showNote(Assets.Texts.get("editor.noClipboard"), false);
                }
            });
            game.addListener(this);
            refresh();
        }

        /**
         * Shows the numbers of the board and its share code as the board stands now.
         */
        void refresh() {
            BoardDesign design = designOf(game);
            // The code of the Panther server stands in the box as long as the board is the one it was made for;
            // without one the box is empty and the key beside it asks the server.
            boardCode = design.shareCode();
            code.showCode(hasCode() ? shortCode : NO_CODE);
            copy.setText(Assets.Texts.get(hasCode() ? "editor.copy" : "editor.getCode").toUpperCase(Locale.ROOT));
            if (note != null) {
                status.show(note, noteGood);
            } else if (design.isPlayable()) {
                status.show(Assets.Texts.get("editor.ready", design.questions(), design.surprises(), design.stars()),
                        true);
            } else {
                status.show(Assets.Texts.get("editor.tooMany", Assets.Texts.level(game.level())), false);
            }
            play.setEnabled(design.isPlayable());
            save.setEnabled(design.isPlayable());
            revalidate();
            repaint();
        }

        /**
         * Shows what was done, or why something was refused, in the box under the name, until the board changes.
         *
         * @param text the line
         * @param good {@code true} for green, {@code false} for red
         */
        public void showNote(String text, boolean good) {
            note = text;
            noteGood = good;
            refresh();
        }

        /** What the box of the share code shows while the Panther server gave no code for the board. */
        static final String NO_CODE = "------";

        /** The short share code the Panther server gave, and the share code of the board it was made for. */
        private String shortCode;
        private String shortCodeFor;
        /** The board as it stands, written as a code: a short code belongs to exactly one such board. */
        private String boardCode;
        /** The key beside the box of the share code: GET CODE, and COPY once the server gave the code. */
        private Widgets.Button copy;

        /**
         * @return {@code true} while the box shows a share code of the Panther server for the board as it stands
         */
        boolean hasCode() {
            return shortCode != null && boardCode != null && boardCode.equals(shortCodeFor);
        }

        /**
         * Shows the short share code of the Panther server in the box, in place of the long one, until the board
         * changes.
         *
         * @param made      the short code
         * @param shareCode the share code of the board it was made for
         */
        public void showShortCode(String made, String shareCode) {
            shortCode = made;
            shortCodeFor = shareCode;
            refresh();
        }

        /**
         * @param text the name to show for the board, for example after a board was imported
         */
        public void setBoardName(String text) {
            name.setText(text);
        }

        /**
         * @return the name typed for the board
         */
        public String boardName() {
            return name.getText();
        }

        /**
         * Takes the panel off the match, when the editor closes.
         */
        public void close() {
            game.removeListener(this);
        }

        /**
         * @return the line in the box under the name
         */
        String statusText() {
            return status.text;
        }

        /**
         * @return the share code on screen, or {@link #NO_CODE} while there is none
         */
        String codeText() {
            return code.text;
        }

        @Override
        public void testChanged() {
            note = null;
            refresh();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(SIDE_WIDTH, super.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            TestPanel.paintCard(g, getWidth(), getHeight());
        }
    }

    // ------------------------------------------------------------------ the parts

    /**
     * A tool: a white key with an ink frame, the sign of the tool in its color, its name, and how many of it are on
     * the board. The chosen tool is light purple.
     */
    private static final class ToolRow extends JButton {

        private final Tool tool;
        private boolean chosen;
        private String count = "";

        ToolRow(Tool tool) {
            super(Assets.Texts.get("editor.tool." + tool.name()));
            this.tool = tool;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.Fonts.baseFont(14, true));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
        }

        void setCount(String count) {
            this.count = count;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 42);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(120, 42);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setColor(TestPanel.shadow());
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, 36, 12, 12));
            g2.setColor(chosen ? (Keys.dark() ? new Color(0x3B2F6B) : new Color(0xEDE9FE)) : TestPanel.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, 36, 12, 12));
            g2.setColor(chosen ? Theme.Brand.DEEP_PURPLE : TestPanel.frame());
            g2.setStroke(new BasicStroke(chosen ? 3f : 2.2f));
            g2.draw(new RoundRectangle2D.Double(1.5, 1.5, w - 3, 35, 12, 12));
            // The sign of the tool in a small square of its color.
            double sx = ltr ? 12 : w - 12 - 22;
            g2.setColor(Keys.dark() ? new Color(0x1E1B3A) : Color.WHITE);
            g2.fill(new RoundRectangle2D.Double(sx, 8, 22, 22, 6, 6));
            g2.setColor(tool.color);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Double(sx, 8, 22, 22, 6, 6));
            g2.setFont(Theme.Fonts.baseFont(14, true));
            FontMetrics sm = g2.getFontMetrics();
            g2.drawString(tool.sign, (float) (sx + 11 - sm.stringWidth(tool.sign) / 2.0),
                    19 + (sm.getAscent() - sm.getDescent()) / 2f);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(TestPanel.letters());
            float y = 19 + (fm.getAscent() - fm.getDescent()) / 2f;
            g2.drawString(getText(), ltr ? 44 : w - 44 - fm.stringWidth(getText()), y);
            g2.setFont(Theme.Fonts.baseFont(12, true));
            FontMetrics cm = g2.getFontMetrics();
            g2.setColor(TestPanel.muted());
            g2.drawString(count, ltr ? w - 14 - cm.stringWidth(count) : 14, y);
            g2.dispose();
        }
    }

    /**
     * A paint: a round color with an ink ring; the chosen one has a second, wider ring.
     */
    private static final class Swatch extends JButton {

        private final Color color;
        private boolean chosen;

        Swatch(Color color) {
            this.color = color;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setName(String.format(Locale.ROOT, "paint %06X", color.getRGB() & 0xFFFFFF));
            getAccessibleContext().setAccessibleName(Assets.Texts.get("editor.paint"));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(34, 36);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(24, 36);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double d = Math.min(getWidth() - 6, 28);
            double x = (getWidth() - d) / 2.0;
            double y = (getHeight() - d) / 2.0;
            if (chosen) {
                g2.setColor(Theme.Brand.DEEP_PURPLE);
                g2.setStroke(new BasicStroke(3f));
                g2.draw(new java.awt.geom.Ellipse2D.Double(x - 3.5, y - 3.5, d + 7, d + 7));
            }
            g2.setColor(color);
            g2.fill(new java.awt.geom.Ellipse2D.Double(x, y, d, d));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(x, y, d, d));
            g2.dispose();
        }
    }

    /**
     * The color of a whole kind of squares: a round color over the small name of the kind. A kind that keeps its
     * own color shows that color; a press opens the color window.
     */
    private static final class KindDot extends JButton {

        private final model.BoardLook.Kind kind;
        private Color given;

        KindDot(model.BoardLook.Kind kind) {
            super(Assets.Texts.get("editor.look." + kind.name()));
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.Fonts.baseFont(10.5f, true));
            setName("look " + kind.name());
        }

        /**
         * @param color the color the admin gave the kind, or {@code null} while it keeps its own
         */
        void show(Color color) {
            given = color;
            repaint();
        }

        /**
         * @return the color the dot shows now: the one the admin gave, or the kind's own color
         */
        Color shown() {
            if (given != null) {
                return given;
            }
            return switch (kind) {
                case QUESTION -> Theme.questionColor(Game.Level.MEDIUM);
                case SURPRISE, FRAME -> Theme.neonPurple();
                case STAR -> Theme.pantherGold();
                default -> Theme.surfaceHighlight();
            };
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(58, 54);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(40, 54);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double d = 28;
            double x = (getWidth() - d) / 2.0;
            g2.setColor(shown());
            g2.fill(new java.awt.geom.Ellipse2D.Double(x, 3, d, d));
            g2.setColor(given == null ? TestPanel.frame() : INK);
            g2.setStroke(new BasicStroke(given == null ? 2f : 2.6f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(x, 3, d, d));
            Font font = getFont();
            FontMetrics fm = g2.getFontMetrics(font);
            // A long name of a kind is written smaller, so it stays under its own dot.
            while (fm.stringWidth(getText()) > getWidth() - 2 && font.getSize2D() > 8f) {
                font = font.deriveFont(font.getSize2D() - 0.5f);
                fm = g2.getFontMetrics(font);
            }
            g2.setFont(font);
            g2.setColor(TestPanel.letters());
            g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2f, 48);
            g2.dispose();
        }
    }

    /**
     * A level of a question square: a white pill with an ink frame; the chosen one is green.
     */
    private static final class LevelPill extends JButton {

        private final Game.Level level;
        private boolean chosen;

        /**
         * A pill of the same look for a choice that is not a level: Panther picture, Clear a square, Reset.
         *
         * @param text what the pill says
         */
        LevelPill(String text) {
            super(text);
            this.level = null;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.Fonts.baseFont(12.5f, true));
            setBorder(BorderFactory.createEmptyBorder(0, 12, 3, 12));
        }

        LevelPill(Game.Level level) {
            super(Assets.Texts.level(level));
            this.level = level;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.Fonts.baseFont(13, true));
            setBorder(BorderFactory.createEmptyBorder(0, 14, 3, 14));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(super.getPreferredSize().width, 32);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 3, w - 2, 28, 28, 28));
            g2.setColor(chosen ? new Color(0x86EFAC) : TestPanel.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, 28, 28, 28));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, 28, 28, 28));
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(chosen ? INK : TestPanel.letters());
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f, 15 + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }

    /**
     * A small pill with words: the size of the board under the tools.
     */
    private static final class Pill extends JLabel {

        Pill(String text) {
            super(text);
            setFont(Theme.Fonts.baseFont(12, true));
            setForeground(TestPanel.letters());
            setBorder(BorderFactory.createEmptyBorder(5, 12, 7, 12));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight() - 2;
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 2, w - 2, h - 1, h, h));
            g2.setColor(Keys.dark() ? new Color(0x2A2550) : new Color(0xEDE9FE));
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 2, h, h));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, h - 2, h, h));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * The box under the name: green when the board can be played or something was done, red when not.
     */
    private static final class StatusBox extends JPanel {

        private String text = " ";
        private boolean good = true;
        private final Widgets.Paragraph words = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(12, true),
                new Color(0x166534), SIDE_WIDTH - 110);

        StatusBox() {
            setOpaque(false);
            setLayout(new BorderLayout());
            setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
            add(words, BorderLayout.CENTER);
        }

        void show(String text, boolean good) {
            this.text = text;
            this.good = good;
            words.setForeground(good ? new Color(0x166534) : new Color(0x9F1239));
            words.setText(text);
            getAccessibleContext().setAccessibleName(text);
            revalidate();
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
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * The share code in comic letters in a box with a dashed frame; a long code gets smaller letters and two lines.
     */
    private static final class CodeBox extends JLabel {

        private String text = "";

        void showCode(String text) {
            this.text = text;
            setToolTipText(text);
            getAccessibleContext().setAccessibleName(text);
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(150, 48);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(110, 48);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 10, 10);
            g2.setColor(Keys.dark() ? new Color(0x3A2F12) : new Color(0xFEF9C3));
            g2.fill(box);
            g2.setColor(new Color(0xB45309));
            g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f,
                    new float[]{5f, 4f}, 0f));
            g2.draw(box);
            // One line if the code fits, otherwise two lines broken at a dash near its middle.
            List<String> lines = new ArrayList<>();
            Font font = Theme.Fonts.comicFont(20f, text);
            if (g2.getFontMetrics(font).stringWidth(text) <= w - 16) {
                lines.add(text);
            } else {
                int cut = text.indexOf('-', text.length() / 2);
                if (cut < 0) {
                    cut = text.length() / 2;
                }
                lines.add(text.substring(0, cut + 1));
                lines.add(text.substring(cut + 1));
                font = Theme.Fonts.comicFont(15f, text);
                int widest = Math.max(g2.getFontMetrics(font).stringWidth(lines.get(0)),
                        g2.getFontMetrics(font).stringWidth(lines.get(1)));
                if (widest > w - 14) {
                    font = font.deriveFont(Math.max(9f, 15f * (w - 14) / widest));
                }
            }
            g2.setFont(font);
            g2.setColor(Keys.dark() ? new Color(0xFDE68A) : INK);
            FontMetrics fm = g2.getFontMetrics();
            float lineHeight = fm.getAscent() + 1;
            float top = (h - lineHeight * lines.size()) / 2f + fm.getAscent() - 1;
            for (int i = 0; i < lines.size(); i++) {
                g2.drawString(lines.get(i), (w - fm.stringWidth(lines.get(i))) / 2f, top + i * lineHeight);
            }
            g2.dispose();
        }
    }

    /**
     * A white key with round ends, an ink frame and leaning comic capitals: export and import.
     */
    static final class WhiteKey extends JButton {

        WhiteKey(String text) {
            super(text.toUpperCase(Locale.ROOT));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            Font font = Theme.Fonts.comicFont(15f, getText()).deriveFont(Font.ITALIC);
            return new Dimension(getFontMetrics(font).stringWidth(getText()) + 44, 34);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(90, 34);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int down = getModel().isPressed() ? 2 : 0;
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, 29, 29, 29));
            g2.setColor(TestPanel.face());
            g2.fill(new RoundRectangle2D.Double(1, 1 + down, w - 2, 29, 29, 29));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new RoundRectangle2D.Double(1, 1 + down, w - 2, 29, 29, 29));
            if (isFocusOwner()) {
                g2.setColor(Theme.Brand.PURPLE);
                g2.draw(new RoundRectangle2D.Double(1, 1 + down, w - 2, 29, 29, 29));
            }
            g2.setFont(Theme.Fonts.comicFont(15f, getText()).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(TestPanel.letters());
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f,
                    15.5f + down + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }
}
