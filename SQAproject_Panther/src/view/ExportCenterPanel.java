package view;

import model.PlayerTable;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Export and Import center of the admin, opened from the Manage part of the menu: a way to every place where
 * the game sends something out or brings something in. Six cards stand in two rows (questions, boards, game
 * history, player reports, lecturer report, system report). A card shows its picture, the kinds of file that go
 * out under an EXPORT tag and the kinds that come in under an IMPORT tag, and one OPEN key across its foot. The
 * tags and the pictures of the files only show what there is; OPEN is the only key, and it takes the admin to the
 * screen of that thing. A line under the cards says what was written when a file is saved from here.
 */
public final class ExportCenterPanel extends Widgets.Background {

    /** The kinds of file on the cards. */
    public enum Kind {
        CSV(0x0D9488), EXCEL(0x16A34A), PDF(0xEF4444), FILE(0x8B5CF6), CODE(0x0891B2);

        private final Color color;

        Kind(int rgb) {
            this.color = new Color(rgb);
        }
    }

    /** What a card leads to. */
    public enum Thing {
        /** The question bank. */
        QUESTIONS("feature_quiz_master", 0xA78BFA, 0x7C3AED, List.of(Kind.CSV, Kind.EXCEL), true),
        /** The boards of the board editor. */
        BOARDS("icon_boards", 0x60A5FA, 0x2563EB, List.of(Kind.FILE, Kind.CODE), true),
        /** Every finished game. */
        HISTORY("icon_history", 0x5EEAD4, 0x0D9488, List.of(Kind.CSV, Kind.EXCEL), true),
        /** The report of each player. */
        PLAYERS("icon_players", 0xF9A8D4, 0xEC4899, List.of(Kind.PDF, Kind.EXCEL, Kind.CSV), false),
        /** The lecturer report. */
        LECTURER("icon_stats", 0xFDBA74, 0xF97316, List.of(Kind.PDF, Kind.EXCEL, Kind.CSV), false),
        /** The system report. */
        SYSTEM("icon_game_number", 0x86EFAC, 0x16A34A, List.of(Kind.PDF, Kind.EXCEL, Kind.CSV), false);

        private final String picture;
        private final Color from;
        private final Color to;
        private final List<Kind> kinds;
        private final boolean comesIn;

        Thing(String picture, int from, int to, List<Kind> kinds, boolean comesIn) {
            this.picture = picture;
            this.from = new Color(from);
            this.to = new Color(to);
            this.kinds = kinds;
            this.comesIn = comesIn;
        }

        /**
         * @return the kinds of file this thing is written as
         */
        public List<Kind> kinds() {
            return kinds;
        }

        /**
         * @return {@code true} if this thing can also be brought in from a file; a report only goes out
         */
        public boolean comesIn() {
            return comesIn;
        }
    }

    /**
     * Receives what the admin does in the Export and Import center.
     */
    public interface Listener {

        /** Back was pressed. */
        void exportCenterClosed();

        /**
         * OPEN was pressed on a card.
         *
         * @param thing where to go
         */
        void exportCenterChosen(Thing thing);
    }

    /** How many players one page of the player reports holds in the PDF file. */
    static final int PLAYERS_A_PAGE = 24;

    private static final Color INK = PlayerParts.INK;
    /** How big the pictures, tags, files and keys of the cards are drawn, as a multiple of their first size. */
    private static final double SIZE = 1.3;
    private static final Color OUT_FROM = new Color(0x60A5FA);
    private static final Color OUT_TO = new Color(0x2563EB);
    private static final Color IN_FROM = new Color(0x4ADE80);
    private static final Color IN_TO = new Color(0x16A34A);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Map<Thing, Card> cards = new EnumMap<>(Thing.class);
    private final JLabel note = PlayerParts.label(" ", 13.5f, true, Theme.textMuted());
    private Listener listener;

    /**
     * Builds the Export and Import center.
     */
    public ExportCenterPanel() {
        super(new GridBagLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);
        JLabel line = PlayerParts.label(Assets.Texts.get("exportCenter.line"), 16f, true, Theme.text());
        line.setHorizontalAlignment(SwingConstants.CENTER);
        content.add(line, BorderLayout.NORTH);
        JPanel grid = new JPanel(new GridLayout(2, 3, 16, 14));
        grid.setOpaque(false);
        for (Thing thing : Thing.values()) {
            Card card = new Card(thing);
            cards.put(thing, card);
            grid.add(card);
        }
        content.add(grid, BorderLayout.CENTER);
        note.setHorizontalAlignment(SwingConstants.CENTER);
        content.add(note, BorderLayout.SOUTH);
        PlayerParts.page(this, back, Assets.Texts.get("exportCenter.title"), content);
        back.addActionListener(e -> {
            if (listener != null) {
                listener.exportCenterClosed();
            }
        });
    }

    /**
     * @param listener receives what the admin does
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows under the cards what was written, or why it was not.
     *
     * @param text the line
     * @param good {@code true} for green, {@code false} for red
     */
    public void showNote(String text, boolean good) {
        note.setText(text == null || text.isEmpty() ? " " : text);
        note.setForeground(good ? new Color(0x15803D) : Theme.error());
    }

    /**
     * Writes the player reports to the file the file window asks for, as a PDF file, an Excel workbook or a CSV
     * file: the kind is chosen in the file window. The player reports have no screen of their own, so their card
     * saves them from here.
     *
     * @param players the rows of the players, best first
     */
    public void export(List<PlayerTable.Row> players) {
        ReportParts.exportWithMessage(this, players.isEmpty(),
                () -> ReportParts.exportAny(this, Assets.Texts.get("exportCenter.PLAYERS"),
                        Assets.Texts.get("exportCenter.playersFile"), () -> rows(players), () -> pictures(players)),
                line -> showNote(line, !line.equals(Assets.Texts.get("report.saveFailed"))));
    }

    // ------------------------------------------------------------------ the player reports

    /**
     * @return the headings of the columns of the player reports
     */
    static List<String> columns() {
        List<String> columns = new ArrayList<>();
        for (String key : List.of("player", "games", "wins", "winShare", "second", "third", "fourth", "last")) {
            columns.add(Assets.Texts.get("exportCenter.col." + key));
        }
        return columns;
    }

    /**
     * @param players the players
     * @return the player reports as rows of a table, for the CSV file and the workbook: the headings, then a row
     *         for each player
     */
    static List<List<String>> rows(List<PlayerTable.Row> players) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(columns());
        for (PlayerTable.Row player : players) {
            rows.add(cells(player));
        }
        return rows;
    }

    private static List<String> cells(PlayerTable.Row player) {
        return List.of(player.name(), Integer.toString(player.games()), Integer.toString(player.wins()),
                player.percentWon() + "%", Integer.toString(player.places().get(1)),
                Integer.toString(player.places().get(2)), Integer.toString(player.places().get(3)),
                player.lastPlayed().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
    }

    /**
     * @param players the players
     * @return the player reports as pages for the PDF file: the title, the headings on a purple band and the
     *         players in rows, {@link #PLAYERS_A_PAGE} on a page
     */
    static List<BufferedImage> pictures(List<PlayerTable.Row> players) {
        List<BufferedImage> pictures = new ArrayList<>();
        int pages = Math.max(1, (players.size() + PLAYERS_A_PAGE - 1) / PLAYERS_A_PAGE);
        boolean ltr = !Assets.Texts.language().isRightToLeft();
        double[] widths = {0.28, 0.09, 0.09, 0.12, 0.10, 0.10, 0.10, 0.12};
        for (int page = 0; page < pages; page++) {
            BufferedImage picture = new BufferedImage(1600, 1000, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = picture.createGraphics();
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, 1600, 1000);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            String title = Assets.Texts.get("exportCenter.PLAYERS");
            g2.setFont(Theme.Fonts.comicFont(40f, title));
            g2.setColor(INK);
            ReportParts.text(g2, title, 40, 62, 1100, ltr);
            String place = Assets.Texts.get("exportCenter.page", page + 1, pages);
            g2.setFont(Theme.Fonts.baseFont(18f, true));
            ReportParts.text(g2, place, ltr ? 1240 : 40, 58, 320, !ltr);
            // The headings on a purple band, then the players, every second row on a light band.
            double top = 90;
            double rowHeight = 34;
            g2.setColor(new Color(0x7C3AED));
            g2.fill(new RoundRectangle2D.Double(40, top, 1520, rowHeight + 4, 10, 10));
            List<List<String>> lines = new ArrayList<>();
            lines.add(columns());
            for (int i = page * PLAYERS_A_PAGE; i < Math.min(players.size(), (page + 1) * PLAYERS_A_PAGE); i++) {
                lines.add(cells(players.get(i)));
            }
            for (int r = 0; r < lines.size(); r++) {
                double y = top + (r == 0 ? 0 : 6 + r * rowHeight);
                if (r > 0 && r % 2 == 0) {
                    g2.setColor(new Color(0xF3EFFF));
                    g2.fill(new RoundRectangle2D.Double(40, y, 1520, rowHeight, 8, 8));
                }
                g2.setFont(Theme.Fonts.baseFont(r == 0 ? 17f : 18f, r == 0));
                g2.setColor(r == 0 ? Color.WHITE : INK);
                double x = 56;
                for (int col = 0; col < widths.length; col++) {
                    double room = widths[col] * 1488;
                    double at = ltr ? x : 1600 - x - room;
                    ReportParts.text(g2, lines.get(r).get(col), at, y + rowHeight * 0.68 + (r == 0 ? 2 : 0),
                            room - 12, ltr);
                    x += room;
                }
            }
            if (players.isEmpty()) {
                g2.setFont(Theme.Fonts.baseFont(20f, true));
                g2.setColor(INK);
                ReportParts.text(g2, Assets.Texts.get("exportCenter.nothing"), 56, top + rowHeight * 2, 1400, ltr);
            }
            g2.dispose();
            pictures.add(picture);
        }
        return pictures;
    }

    // ------------------------------------------------------------------ for the tests

    /**
     * @param thing a card
     * @return the words on the card: its title, then the kinds of file under EXPORT, then the kinds under IMPORT
     */
    List<String> textsOf(Thing thing) {
        Card card = cards.get(thing);
        List<String> texts = new ArrayList<>(List.of(card.title));
        card.files.forEach(file -> texts.add(file.word));
        return texts;
    }

    /**
     * @param thing a card
     * @return its OPEN key
     */
    AbstractButton keyOf(Thing thing) {
        return cards.get(thing).open;
    }

    /**
     * @param thing a card
     * @return how many tags the card has: one for a report, which only goes out, and two for the others
     */
    int tagsOf(Thing thing) {
        return cards.get(thing).tags;
    }

    /**
     * @return the line under the cards
     */
    String noteText() {
        return note.getText();
    }

    // ------------------------------------------------------------------ the parts

    /**
     * One card: a box with its name on a band in its two colors. Inside stand its picture and, beside it, the two
     * sides: an EXPORT tag over the files that go out and an IMPORT tag over the files that come in. A report has
     * only the EXPORT side. The OPEN key lies across the foot of the card.
     */
    private final class Card extends PlayerParts.BandBox {

        private final String title;
        private final List<Paper> files = new ArrayList<>();
        private final OpenKey open;
        private int tags;

        Card(Thing thing) {
            super(Assets.Texts.get("exportCenter." + thing.name()), thing.from, thing.to);
            useBigBand();
            title = Assets.Texts.get("exportCenter." + thing.name());
            JPanel body = new JPanel(new BorderLayout(0, 10));
            body.setOpaque(false);
            JPanel line = new JPanel(new GridBagLayout());
            line.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = 0;
            c.insets = new Insets(0, 0, 0, 20);
            line.add(new JLabel(Theme.iconOf(thing.picture, (int) Math.round(86 * SIZE))), c);
            JPanel sides = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            sides.setOpaque(false);
            sides.add(side(thing, true));
            if (thing.comesIn()) {
                sides.add(Box.createHorizontalStrut(18));
                sides.add(side(thing, false));
            }
            c.insets = new Insets(0, 0, 0, 0);
            line.add(sides, c);
            body.add(line, BorderLayout.CENTER);
            open = new OpenKey(thing.from, thing.to);
            open.addActionListener(e -> {
                if (listener != null) {
                    listener.exportCenterChosen(thing);
                }
            });
            JPanel foot = new JPanel(new BorderLayout());
            foot.setOpaque(false);
            foot.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
            foot.add(open, BorderLayout.CENTER);
            body.add(foot, BorderLayout.SOUTH);
            add(body, BorderLayout.CENTER);
        }

        /**
         * @param thing what the card leads to
         * @param out   {@code true} for the files that go out, {@code false} for the files that come in
         * @return one side: its tag, as wide as its files, over the pictures of its files
         */
        private JComponent side(Thing thing, boolean out) {
            JPanel row = new JPanel(new GridLayout(1, thing.kinds().size(), 4, 0));
            row.setOpaque(false);
            for (Kind kind : thing.kinds()) {
                Paper paper = new Paper(kind);
                files.add(paper);
                row.add(paper);
            }
            Tag tag = new Tag(out, row.getPreferredSize().width + 4);
            tags++;
            row.setMaximumSize(row.getPreferredSize());
            tag.setAlignmentX(Component.CENTER_ALIGNMENT);
            row.setAlignmentX(Component.CENTER_ALIGNMENT);
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
            column.add(tag);
            column.add(Box.createVerticalStrut(8));
            column.add(row);
            return column;
        }
    }

    /**
     * The name of a side, EXPORT or IMPORT: white comic letters with an ink edge on the color of the side, blue for
     * what goes out and green for what comes in, with an arrow that points up for out and down for in. It is a
     * tag, not a key.
     */
    private static final class Tag extends JComponent {

        private final boolean out;
        private final String word;
        private final int least;

        Tag(boolean out, int least) {
            this.out = out;
            this.least = least;
            word = Assets.Texts.get(out ? "exportCenter.export" : "exportCenter.import").toUpperCase(Locale.ROOT);
        }

        @Override
        public Dimension getPreferredSize() {
            Font font = Theme.Fonts.comicFont(16f, word);
            return new Dimension(Math.max(least, (int) Math.ceil((getFontMetrics(font).stringWidth(word) + 40) * SIZE)),
                    (int) Math.ceil(29 * SIZE));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.scale(SIZE, SIZE);
            int w = (int) (getWidth() / SIZE) - 4;
            g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.25));
            g2.fill(new RoundRectangle2D.Double(3, 4, w, 24, 10, 10));
            RoundRectangle2D face = new RoundRectangle2D.Double(1, 1, w, 24, 10, 10);
            boolean ltr = getComponentOrientation().isLeftToRight();
            Color from = out ? OUT_FROM : IN_FROM;
            Color to = out ? OUT_TO : IN_TO;
            g2.setPaint(new GradientPaint(1, 0, ltr ? from : to, w, 0, ltr ? to : from));
            g2.fill(face);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            Font font = Theme.Fonts.comicFont(16f, word);
            FontMetrics fm = g2.getFontMetrics(font);
            int text = fm.stringWidth(word);
            double start = 1 + (w - (text + 18)) / 2.0;
            // The arrow stands before the word: up and out for Export, down and in for Import.
            double cx = ltr ? start + 6 : start + text + 12;
            double cy = 13;
            int d = out ? -1 : 1;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(cx, cy + d * 7);
            arrow.lineTo(cx - 6.5, cy + d * 0.5);
            arrow.lineTo(cx - 2.6, cy + d * 0.5);
            arrow.lineTo(cx - 2.6, cy - d * 6.5);
            arrow.lineTo(cx + 2.6, cy - d * 6.5);
            arrow.lineTo(cx + 2.6, cy + d * 0.5);
            arrow.lineTo(cx + 6.5, cy + d * 0.5);
            arrow.closePath();
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(arrow);
            g2.setColor(Color.WHITE);
            g2.fill(arrow);
            Theme.Comic.outlinedText(g2, word, font, (ltr ? start + 18 : start) + text / 2.0,
                    1 + (24 + fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE, 2.4f);
            g2.dispose();
        }
    }

    /**
     * The picture of a file of one kind: a white sheet with a folded corner and two lines of writing, and the kind
     * in white comic letters on a band of its color. It is a picture, not a key.
     */
    private static final class Paper extends JComponent {

        private final Kind kind;
        private final String word;

        Paper(Kind kind) {
            this.kind = kind;
            word = Assets.Texts.get("exportCenter.kind." + kind.name()).toUpperCase(Locale.ROOT);
            setToolTipText(Assets.Texts.get("exportCenter.kindTip." + kind.name()));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension((int) Math.ceil(46 * SIZE), (int) Math.ceil(48 * SIZE));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            // The sheet stands in the middle of the picture, whatever room the row gives it.
            g2.translate((getWidth() - 46 * SIZE) / 2.0, 0);
            g2.scale(SIZE, SIZE);
            Path2D sheet = new Path2D.Double();
            sheet.moveTo(8, 2);
            sheet.lineTo(28, 2);
            sheet.lineTo(38, 12);
            sheet.lineTo(38, 44);
            sheet.lineTo(8, 44);
            sheet.closePath();
            g2.translate(2, 2);
            g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.22));
            g2.fill(sheet);
            g2.translate(-2, -2);
            g2.setColor(Color.WHITE);
            g2.fill(sheet);
            g2.setColor(new Color(0xD5D0EA));
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(14, 9, 23, 9);
            g2.drawLine(14, 15, 31, 15);
            Path2D fold = new Path2D.Double();
            fold.moveTo(28, 2);
            fold.lineTo(38, 12);
            fold.lineTo(28, 12);
            fold.closePath();
            g2.setColor(Theme.mix(kind.color, Color.WHITE, 0.55));
            g2.fill(fold);
            g2.setColor(Theme.Comic.inkColor());
            g2.draw(sheet);
            g2.draw(fold);
            RoundRectangle2D band = new RoundRectangle2D.Double(1, 21, 44, 17, 7, 7);
            g2.setPaint(new GradientPaint(0, 21, Theme.mix(kind.color, Color.WHITE, 0.82), 0, 38, kind.color));
            g2.fill(band);
            g2.setColor(Theme.Comic.inkColor());
            g2.draw(band);
            Font font = Theme.Fonts.comicFont(12.5f, word);
            while (font.getSize2D() > 8f && g2.getFontMetrics(font).stringWidth(word) > 38) {
                font = font.deriveFont(font.getSize2D() - 0.5f);
            }
            FontMetrics fm = g2.getFontMetrics(font);
            Theme.Comic.outlinedText(g2, word, font, 23, 21 + (17 + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 2f);
            g2.dispose();
        }
    }

    /**
     * The OPEN key of a card: as wide as the card, in the two colors of the card, with its word in the white comic
     * letters of the band above. It sinks when it is pressed and shows a ring when the keyboard is on it.
     */
    private static final class OpenKey extends JButton {

        private final Color from;
        private final Color to;

        OpenKey(Color from, Color to) {
            super(Assets.Texts.get("exportCenter.go").toUpperCase(Locale.ROOT));
            this.from = from;
            this.to = to;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("exportCenter.goTip"));
        }

        @Override
        public Dimension getPreferredSize() {
            Font font = Theme.Fonts.comicFont(20f, getText());
            return new Dimension((int) Math.ceil((getFontMetrics(font).stringWidth(getText()) + 60) * SIZE),
                    (int) Math.ceil(38 * SIZE));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.scale(SIZE, SIZE);
            int w = (int) (getWidth() / SIZE);
            int down = getModel().isPressed() ? 3 : 0;
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(new RoundRectangle2D.Double(1, 5, w - 2, 32, 14, 14));
            RoundRectangle2D face = new RoundRectangle2D.Double(1, 1 + down, w - 2, 32, 14, 14);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double lift = getModel().isRollover() && down == 0 ? 0.14 : 0;
            g2.setPaint(new GradientPaint(1, 0, Theme.mix(ltr ? from : to, Color.WHITE, 1 - lift), w - 1, 0,
                    Theme.mix(ltr ? to : from, Color.WHITE, 1 - lift)));
            g2.fill(face);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(face);
            if (isFocusOwner()) {
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(new RoundRectangle2D.Double(5, 5 + down, w - 10, 24, 9, 9));
            }
            Font font = Theme.Fonts.comicFont(20f, getText());
            FontMetrics fm = g2.getFontMetrics(font);
            Theme.Comic.outlinedText(g2, getText(), font, w / 2.0,
                    1 + down + (32 + fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE, 2.6f);
            g2.dispose();
        }
    }
}
