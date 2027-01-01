package view;

import model.Game;
import model.PlayedGame;
import model.PlayerAccounts;
import model.PlayerReport;
import model.Question;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * My report of a logged-in player, opened with My report on the profile page. It has two pages for all levels or for
 * one level. Page 1, the topics: the games played and won, the questions answered and answered right, the right
 * answers by course topic, the strongest topic in light green, the one that needs practice in light red, and the
 * places of the last five games. Page 2, my progress: the right answers over the last ten games, right and wrong, the
 * modes, the places, each level and what the player did on the board. The report can be printed and saved as an Excel
 * workbook, a CSV file or a PDF file.
 */
public final class MyReportPanel extends Widgets.Background {

    /**
     * Receives what the player does on the report.
     */
    public interface Listener {

        /** Back was pressed. */
        void myReportClosed();

        /**
         * Practice my weak topics was pressed.
         *
         * @param topic the topic that needs practice most, or {@code null} if no topic stands out
         */
        void practiceWeakTopics(Question.Topic topic);
    }

    private static final Color INK = ReportParts.INK;
    private static final Color PURPLE = new Color(0xA78BFA);
    private static final Color[] MODE_COLORS = {new Color(0xA78BFA), new Color(0xEC4899), new Color(0xFB923C),
            new Color(0x22D3EE), new Color(0x34D399)};
    private static final Color[] PLACE_COLORS = {new Color(0xFACC15), new Color(0xD1D5DB), new Color(0xFDBA74),
            new Color(0xC4B5FD)};

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /** The keys of the levels; the key of all levels has no level. */
    private final Map<Optional<Game.Level>, ReportParts.Pill> levels = new LinkedHashMap<>();
    private final ReportParts.Pill pageOne = new ReportParts.Pill(Assets.Texts.get("myReport.page1"),
            new Color(0xFDE68A));
    private final ReportParts.Pill pageTwo = new ReportParts.Pill(Assets.Texts.get("myReport.page2"),
            new Color(0xFDE68A));
    private final Widgets.Button practice = PlayerParts.key(Assets.Texts.get("myReport.practice"),
            new Color(0x8B5CF6), new Color(0xB79CFF), 12f);
    private final JLabel note = new JLabel(" ");
    private final JLabel line = new JLabel(" ");
    private final PlayerParts.Avatar avatar = new PlayerParts.Avatar(PlayerParts.GREEN, 56, false);
    private final Canvas canvas = new Canvas();
    private List<PlayedGame> games = List.of();
    private String player = "";
    private PlayerReport report = new PlayerReport(List.of(), null);
    private Game.Level level;
    private int page = 1;
    private Listener listener;

    /**
     * Builds the screen; {@link #show} fills it.
     */
    public MyReportPanel() {
        super(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(26, 26, 20, 26));
        JPanel north = new JPanel(new BorderLayout(0, 10));
        north.setOpaque(false);
        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(Widgets.PageLayout.backRow(back), BorderLayout.LINE_START);
        north.add(topRow, BorderLayout.NORTH);
        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        card.add(toolsRow(), BorderLayout.CENTER);
        north.add(card, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);
        JPanel body = new Keys.StripedCard(new BorderLayout(), true, false, new Insets(12, 14, 12, 14));
        body.add(canvas, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        practice.setName("myReportPractice");
        practice.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        back.addActionListener(e -> {
            if (listener != null) {
                listener.myReportClosed();
            }
        });
        practice.addActionListener(e -> {
            if (listener != null) {
                listener.practiceWeakTopics(new PlayerReport(games, null).weakest().orElse(null));
            }
        });
        Assets.Texts.applyOrientation(this);
        showPage(1);
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 10, 8));
        row.add(avatar, BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("myReport.title").toUpperCase(Locale.ROOT), 34f);
        title.setAlignmentX(start);
        line.setFont(Theme.Fonts.baseFont(15, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(6, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 7, 0));
        pills.setOpaque(false);
        List<Optional<Game.Level>> choices = new ArrayList<>();
        choices.add(Optional.empty());
        for (Game.Level each : Game.Level.values()) {
            choices.add(Optional.of(each));
        }
        for (Optional<Game.Level> choice : choices) {
            ReportParts.Pill pill = new ReportParts.Pill(choice.map(Assets.Texts::level)
                    .orElse(Assets.Texts.get("myReport.allLevels")), new Color(0xC4B5FD));
            pill.addActionListener(e -> chooseLevel(choice.orElse(null)));
            levels.put(choice, pill);
            pills.add(pill);
        }
        pills.add(Box.createHorizontalStrut(4));
        pageOne.addActionListener(e -> showPage(1));
        pageTwo.addActionListener(e -> showPage(2));
        pills.add(pageOne);
        pills.add(pageTwo);
        row.add(pills, BorderLayout.LINE_START);
        JPanel exports = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        exports.setOpaque(false);
        note.setFont(Theme.Fonts.baseFont(12, true));
        note.setForeground(Theme.textMuted());
        exports.add(note);
        exports.add(practice);
        for (ReportParts.Export kind : ReportParts.Export.values()) {
            ReportParts.ExportKey key = new ReportParts.ExportKey(kind);
            key.addActionListener(e -> ReportParts.exportWithMessage(this, report.games().isEmpty(),
                    () -> ReportParts.export(this, kind, Assets.Texts.get("myReport.title"),
                            Assets.Texts.get("myReport.fileName", player), this::rows, this::pictures),
                    note::setText));
            exports.add(key);
        }
        row.add(exports, BorderLayout.LINE_END);
        return row;
    }

    /**
     * @param listener receives what the player does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the report of a player.
     *
     * @param profile the profile of the player
     * @param games   every game the player played with this profile, oldest first
     */
    public void show(PlayerAccounts.Profile profile, List<PlayedGame> games) {
        this.games = List.copyOf(games);
        player = profile.name();
        avatar.setColor(new Color(profile.color()));
        line.setText(Assets.Texts.get("myReport.line", profile.name()));
        note.setText(" ");
        chooseLevel(level);
    }

    /**
     * Shows the report of one level, or of all levels.
     *
     * @param chosen the level, or {@code null} for all levels
     */
    void chooseLevel(Game.Level chosen) {
        level = chosen;
        report = new PlayerReport(games, level);
        levels.forEach((each, pill) -> pill.setChosen(each.orElse(null) == level));
        canvas.repaint();
    }

    private void showPage(int wanted) {
        page = wanted;
        pageOne.setChosen(page == 1);
        pageTwo.setChosen(page == 2);
        // Practice my weak topics belongs to the page of the topics.
        practice.setVisible(page == 1);
        canvas.repaint();
    }

    /**
     * @return the page on screen: 1 for the topics, 2 for my progress
     */
    int page() {
        return page;
    }

    /**
     * @return the keys of the levels and of the two pages, in their order
     */
    List<AbstractButton> pills() {
        List<AbstractButton> all = new ArrayList<>(levels.values());
        all.add(pageOne);
        all.add(pageTwo);
        return all;
    }

    // ------------------------------------------------------------------ what leaves the screen

    /**
     * @return the four numbers on top of page 1, each as its number and its label
     */
    List<String[]> numbers() {
        return List.of(
                new String[]{Integer.toString(report.games().size()), Assets.Texts.get("myReport.stat.games")},
                new String[]{report.won().percent() + "%", Assets.Texts.get("myReport.stat.won")},
                new String[]{Integer.toString(report.right().whole()), Assets.Texts.get("myReport.stat.questions")},
                new String[]{report.right().percent() + "%", Assets.Texts.get("myReport.stat.right")});
    }

    private static String modeName(PlayedGame.Mode mode) {
        return Assets.Texts.get("profile.mode." + mode.name());
    }

    /**
     * @return the numbers of the report as rows of a table, for the CSV file and the workbook
     */
    List<List<String>> rows() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of(Assets.Texts.get("myReport.title"), player, level == null
                ? Assets.Texts.get("myReport.allLevels") : Assets.Texts.level(level)));
        for (String[] number : numbers()) {
            rows.add(List.of(number[1], number[0]));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.topic"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.right"), Assets.Texts.get("lecturer.col.rightShare")));
        for (Question.Topic topic : report.topicsBestFirst()) {
            PlayerReport.Share share = report.topic(topic);
            rows.add(List.of(Assets.Texts.topic(topic), Integer.toString(share.whole()),
                    Integer.toString(share.part()), share.percent() + "%"));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("myReport.places"), "1", "2", "3", "4"));
        List<String> places = new ArrayList<>(List.of(Assets.Texts.get("myReport.stat.games")));
        report.places().forEach(count -> places.add(Integer.toString(count)));
        rows.add(places);
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.level"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.right"), Assets.Texts.get("lecturer.col.rightShare")));
        for (Game.Level each : Game.Level.values()) {
            PlayerReport.Share share = new PlayerReport(report.games(), each).right();
            rows.add(List.of(Assets.Texts.level(each), Integer.toString(share.whole()),
                    Integer.toString(share.part()), share.percent() + "%"));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("myReport.modes"), Assets.Texts.get("myReport.stat.games"),
                Assets.Texts.get("profile.gamesWon")));
        for (PlayedGame.Mode mode : PlayedGame.Mode.values()) {
            PlayerReport.Share share = report.mode(mode);
            rows.add(List.of(modeName(mode), Integer.toString(share.whole()), Integer.toString(share.part())));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("myReport.board"), ""));
        rows.add(List.of(Assets.Texts.get("profile.chomps"), Integer.toString(report.chomps())));
        rows.add(List.of(Assets.Texts.get("myReport.eaten"), Integer.toString(report.eaten())));
        rows.add(List.of(Assets.Texts.get("profile.home"), Integer.toString(report.home())));
        rows.add(List.of(Assets.Texts.get("myReport.sixes"), Integer.toString(report.sixes())));
        return rows;
    }

    /**
     * @return the two pages of the report as pictures, for the PDF file and the printer
     */
    List<BufferedImage> pictures() {
        List<BufferedImage> pictures = new ArrayList<>();
        for (int each = 1; each <= 2; each++) {
            BufferedImage picture = new BufferedImage(1600, 1000, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = picture.createGraphics();
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, 1600, 1000);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            String title = Assets.Texts.get("myReport.title") + ", " + player + ", " + (level == null
                    ? Assets.Texts.get("myReport.allLevels") : Assets.Texts.level(level));
            g2.setFont(Theme.Fonts.comicFont(40f, title));
            g2.setColor(INK);
            g2.drawString(title, 40, 62);
            g2.translate(40, 90);
            canvas.paintPage(g2, 1520, 880, each);
            g2.dispose();
            pictures.add(picture);
        }
        return pictures;
    }

    // ------------------------------------------------------------------ the pages

    /**
     * Draws the page on screen.
     */
    private final class Canvas extends JLabel {

        Canvas() {
            setPreferredSize(new Dimension(1100, 440));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintPage(g2, getWidth(), getHeight(), page);
            g2.dispose();
        }

        void paintPage(Graphics2D g2, double w, double h, int which) {
            boolean ltr = !Assets.Texts.language().isRightToLeft();
            if (report.games().isEmpty()) {
                g2.setFont(Theme.Fonts.baseFont(18, true));
                g2.setColor(Theme.textMuted());
                String empty = Assets.Texts.get("myReport.empty");
                g2.drawString(empty, (float) ((w - g2.getFontMetrics().stringWidth(empty)) / 2), (float) (h * 0.4));
                return;
            }
            if (which == 1) {
                paintTopics(g2, w, h, ltr);
            } else {
                paintProgress(g2, w, h, ltr);
            }
        }

        /** @return x of a box that starts {@code x} from where reading starts and is {@code width} wide */
        private double at(double x, double width, double w, boolean ltr) {
            return ltr ? x : w - x - width;
        }

        private Color letters() {
            return Popups.Question.letters();
        }

        // -------------------------------------------------------------- page 1

        private void paintTopics(Graphics2D g2, double w, double h, boolean ltr) {
            double gap = 10;
            double leftW = w * 0.665;
            double rightW = w - leftW - gap;
            // The four numbers.
            List<String[]> numbers = numbers();
            Color[] colors = {new Color(0x7C3AED), new Color(0x16A34A), new Color(0x2563EB), new Color(0xDB2777)};
            double cardW = (leftW - gap * 3) / 4;
            double cardH = Math.max(56, Math.min(72, h * 0.17));
            for (int i = 0; i < 4; i++) {
                ReportParts.numberCard(g2, at(i * (cardW + gap), cardW, w, ltr), 0, cardW, cardH, numbers.get(i)[0],
                        numbers.get(i)[1], colors[i]);
            }
            // The right answers by topic.
            double top = cardH + gap;
            double boxX = at(0, leftW, w, ltr);
            ReportParts.box(g2, boxX, top, leftW, h - top - 6, null, null, null, null, ltr);
            String heading = Assets.Texts.get("myReport.byTopic").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(17f, heading).deriveFont(Font.ITALIC));
            g2.setColor(letters());
            ReportParts.text(g2, heading, boxX + 14, top + 26, leftW - 28, ltr);
            List<Question.Topic> topics = report.topicsBestFirst();
            double rowsTop = top + 38;
            double rowH = Math.min(46, (h - rowsTop - 14) / Math.max(1, Question.Topic.values().length));
            Font name = Theme.Fonts.baseFont((float) Math.max(10, Math.min(13, rowH * 0.46)), true);
            double nameW = leftW * 0.25;
            double percentW = 44;
            for (int i = 0; i < topics.size(); i++) {
                PlayerReport.Share share = report.topic(topics.get(i));
                double y = rowsTop + i * rowH;
                g2.setFont(name);
                g2.setColor(letters());
                FontMetrics fm = g2.getFontMetrics();
                double baseline = y + rowH / 2 + (fm.getAscent() - fm.getDescent()) / 2.0;
                // The name of the topic stands where reading starts: at the left, and in Hebrew and Arabic at the
                // right, on the other side of the bar.
                ReportParts.text(g2, Assets.Texts.topic(topics.get(i)), ltr ? boxX + 14
                        : boxX + leftW - 14 - (nameW - 8), baseline, nameW - 8, ltr);
                Color fill = share.percent() >= 66 ? ReportParts.GREEN : share.percent() >= 50 ? ReportParts.ORANGE
                        : ReportParts.RED;
                double barW = leftW - 28 - nameW - percentW;
                double barX = ltr ? boxX + 14 + nameW : boxX + 14 + percentW;
                double barH = Math.min(16, rowH * 0.44);
                ReportParts.bar(g2, barX, y + (rowH - barH) / 2, barW, barH, share.share(), fill,
                        Keys.dark() ? new Color(0x3A3760) : new Color(0xEDEAF7), ltr);
                String percent = share.percent() + "%";
                g2.setFont(Theme.Fonts.comicFont((float) Math.min(15, rowH * 0.5), percent).deriveFont(Font.ITALIC));
                g2.setColor(letters());
                FontMetrics pm = g2.getFontMetrics();
                g2.drawString(percent, (float) (ltr ? boxX + leftW - 14 - pm.stringWidth(percent) : boxX + 14),
                        (float) (y + rowH / 2 + (pm.getAscent() - pm.getDescent()) / 2.0));
            }
            // The strongest topic, the one that needs practice, and the last five games.
            double sideX = at(leftW + gap, rightW, w, ltr);
            double sideH = (h - 6 - 2 * gap) / 3;
            paintTopicBox(g2, sideX, 0, rightW, sideH, Assets.Texts.get("myReport.strongest"),
                    report.strongest().orElse(null), new Color(0x16A34A), ltr);
            paintTopicBox(g2, sideX, sideH + gap, rightW, sideH, Assets.Texts.get("myReport.needsPractice"),
                    report.weakest().orElse(null), new Color(0xDC2626), ltr);
            double lastY = 2 * (sideH + gap);
            ReportParts.box(g2, sideX, lastY, rightW, sideH, null, null, null, INK, ltr);
            String last = Assets.Texts.get("myReport.last5").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(15f, last).deriveFont(Font.ITALIC));
            g2.setColor(letters());
            ReportParts.text(g2, last, sideX + 14, lastY + 24, rightW - 28, ltr);
            List<PlayedGame> five = report.last(5);
            double d = Math.min(30, sideH * 0.3);
            for (int i = 0; i < five.size(); i++) {
                int place = five.get(i).place();
                double x = ltr ? sideX + 14 + i * (d + 8) : sideX + rightW - 14 - d - i * (d + 8);
                double y = lastY + 34;
                g2.setColor(PLACE_COLORS[place - 1]);
                g2.fill(new Ellipse2D.Double(x, y, d, d));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(new Ellipse2D.Double(x, y, d, d));
                String number = Integer.toString(place);
                g2.setFont(Theme.Fonts.comicFont((float) (d * 0.55), number).deriveFont(Font.ITALIC));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(number, (float) (x + (d - fm.stringWidth(number)) / 2),
                        (float) (y + d / 2 + (fm.getAscent() - fm.getDescent()) / 2.0));
            }
            g2.setFont(Theme.Fonts.baseFont(11f, true));
            g2.setColor(letters());
            ReportParts.text(g2, Assets.Texts.get("myReport.last5Line"), sideX + 14, lastY + 34 + d + 18,
                    rightW - 28, ltr);
        }

        private void paintTopicBox(Graphics2D g2, double x, double y, double w, double h, String caption,
                                   Question.Topic topic, Color color, boolean ltr) {
            RoundRectangle2D frame = new RoundRectangle2D.Double(x, y, w, h - 4, 12, 12);
            g2.setColor(Theme.mix(color, Color.BLACK, 0.85));
            g2.fill(new RoundRectangle2D.Double(x, y + 4, w, h - 4, 12, 12));
            g2.setColor(Theme.mix(color, Popups.Question.face(), Keys.dark() ? 0.3 : 0.16));
            g2.fill(frame);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(frame);
            String small = caption.toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(13f, small).deriveFont(Font.ITALIC));
            g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : color);
            ReportParts.text(g2, small, x + 14, y + 22, w - 28, ltr);
            String name = topic == null ? Assets.Texts.get("lecturer.none") : Assets.Texts.topic(topic);
            String big = name.toUpperCase(Locale.ROOT);
            Font font = Theme.Fonts.comicFont((float) Math.min(24, h * 0.3), big).deriveFont(Font.ITALIC);
            FontMetrics fm = g2.getFontMetrics(font);
            if (fm.stringWidth(big) > w - 28) {
                font = font.deriveFont((float) (font.getSize2D() * (w - 28) / fm.stringWidth(big)));
            }
            g2.setFont(font);
            g2.setColor(letters());
            ReportParts.text(g2, big, x + 14, y + 22 + Math.min(30, h * 0.36), w - 28, ltr);
            if (topic != null) {
                PlayerReport.Share share = report.topic(topic);
                g2.setFont(Theme.Fonts.baseFont(11.5f, true));
                ReportParts.text(g2, Assets.Texts.get("myReport.ofRight", share.part(), share.whole()), x + 14,
                        y + 22 + Math.min(30, h * 0.36) + 18, w - 28, ltr);
            }
        }

        // -------------------------------------------------------------- page 2

        private void paintProgress(Graphics2D g2, double w, double h, boolean ltr) {
            double gap = 10;
            double col1 = w * 0.49;
            double col2 = w * 0.25;
            double col3 = w - col1 - col2 - 2 * gap;
            double rowH = (h - 6 - gap) / 2;
            // Row 1: the right answers over the last ten games.
            paintLine(g2, at(0, col1, w, ltr), 0, col1, rowH - 4, ltr);
            // Right and wrong.
            double rwX = at(col1 + gap, col2, w, ltr);
            double band = ReportParts.box(g2, rwX, 0, col2, rowH - 4, Assets.Texts.get("myReport.rightWrong"),
                    new Color(0xF9A8D4), new Color(0xEC4899), new Color(0xBE185D), ltr);
            PlayerReport.Share right = report.right();
            double d = Math.min(col2 * 0.42, rowH - band - 30);
            double cy = band + (rowH - 4 - band) / 2;
            double cx = ltr ? rwX + 16 + d / 2 : rwX + col2 - 16 - d / 2;
            paintDonut(g2, cx, cy, d, new double[]{right.share(), 1 - right.share()},
                    new Color[]{ReportParts.GREEN, new Color(0xF87171)}, Integer.toString(right.whole()));
            double legendX = ltr ? cx + d / 2 + 12 : rwX + 12;
            double legendW = col2 - d - 44;
            paintLegend(g2, legendX, cy - 14, legendW, ReportParts.GREEN, Assets.Texts.get("myReport.right"),
                    right.percent() + "%", ltr);
            paintLegend(g2, legendX, cy + 6, legendW, new Color(0xF87171), Assets.Texts.get("myReport.wrong"),
                    (right.whole() == 0 ? 0 : 100 - right.percent()) + "%", ltr);
            // My modes, over both rows.
            paintModes(g2, at(col1 + col2 + 2 * gap, col3, w, ltr), 0, col3, h - 10, ltr);
            // Row 2: my places, each level, on the board.
            double y2 = rowH + gap;
            double third = (col1 + col2 - 2 * gap) / 3;
            paintPlaces(g2, at(0, third, w, ltr), y2, third, rowH - 4, ltr);
            paintLevels(g2, at(third + gap, third, w, ltr), y2, third, rowH - 4, ltr);
            paintBoard(g2, at(2 * (third + gap), third, w, ltr), y2, third, rowH - 4, ltr);
        }

        private void paintLine(Graphics2D g2, double x, double y, double w, double h, boolean ltr) {
            double band = ReportParts.box(g2, x, y, w, h, Assets.Texts.get("myReport.last10"), PURPLE,
                    new Color(0x7C3AED), new Color(0x6D28D9), ltr);
            List<PlayedGame> last = report.last(10);
            int first = report.numberOfFirstOfLast(10);
            double left = x + 44;
            double right = x + w - 20;
            double top = y + band + 16;
            double bottom = y + h - 30;
            g2.setFont(Theme.Fonts.baseFont(10f, true));
            FontMetrics fm = g2.getFontMetrics();
            for (int percent = 25; percent <= 100; percent += 25) {
                double gy = bottom - (bottom - top) * percent / 100;
                g2.setColor(Theme.alpha(INK, 0.13));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new java.awt.geom.Line2D.Double(left, gy, right, gy));
                g2.setColor(letters());
                String mark = Integer.toString(percent);
                g2.drawString(mark, (float) (left - 8 - fm.stringWidth(mark)), (float) (gy + fm.getAscent() / 2.0 - 1));
            }
            int n = last.size();
            double[] px = new double[n];
            double[] py = new double[n];
            for (int i = 0; i < n; i++) {
                PlayedGame game = last.get(i);
                int asked = game.rightAnswers() + game.wrongAnswers();
                double share = asked == 0 ? 0 : (double) game.rightAnswers() / asked;
                int slot = ltr ? i : n - 1 - i;
                px[i] = n == 1 ? (left + right) / 2 : left + (right - left) * slot / (n - 1);
                py[i] = bottom - (bottom - top) * share;
                String label = Assets.Texts.get("myReport.gameShort", first + i);
                g2.setColor(letters());
                g2.drawString(label, (float) (px[i] - fm.stringWidth(label) / 2.0), (float) (bottom + 16));
            }
            if (n > 1) {
                Path2D area = new Path2D.Double();
                Path2D path = new Path2D.Double();
                int from = ltr ? 0 : n - 1;
                int step = ltr ? 1 : -1;
                area.moveTo(px[from], bottom);
                for (int k = 0, i = from; k < n; k++, i += step) {
                    area.lineTo(px[i], py[i]);
                    if (k == 0) {
                        path.moveTo(px[i], py[i]);
                    } else {
                        path.lineTo(px[i], py[i]);
                    }
                }
                area.lineTo(px[from + step * (n - 1)], bottom);
                area.closePath();
                g2.setColor(Theme.alpha(PURPLE, 0.25));
                g2.fill(area);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(4.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(path);
                g2.setColor(PURPLE);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(path);
            }
            for (int i = 0; i < n; i++) {
                g2.setColor(Color.WHITE);
                g2.fill(new Ellipse2D.Double(px[i] - 4, py[i] - 4, 8, 8));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(new Ellipse2D.Double(px[i] - 4, py[i] - 4, 8, 8));
            }
        }

        private void paintDonut(Graphics2D g2, double cx, double cy, double d, double[] shares, Color[] colors,
                                String middle) {
            double start = 90;
            double total = 0;
            for (double share : shares) {
                total += share;
            }
            if (total <= 0) {
                g2.setColor(Keys.dark() ? new Color(0x3A3760) : new Color(0xEDEAF7));
                g2.fill(new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
            }
            for (int i = 0; i < shares.length && total > 0; i++) {
                double sweep = -360 * shares[i] / total;
                g2.setColor(colors[i % colors.length]);
                g2.fill(new Arc2D.Double(cx - d / 2, cy - d / 2, d, d, start, sweep, Arc2D.PIE));
                start += sweep;
            }
            double hole = d * 0.56;
            g2.setColor(Popups.Question.face());
            g2.fill(new Ellipse2D.Double(cx - hole / 2, cy - hole / 2, hole, hole));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
            g2.draw(new Ellipse2D.Double(cx - hole / 2, cy - hole / 2, hole, hole));
            g2.setFont(Theme.Fonts.comicFont((float) (hole * 0.38), middle).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(letters());
            g2.drawString(middle, (float) (cx - fm.stringWidth(middle) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        }

        private void paintLegend(Graphics2D g2, double x, double y, double w, Color color, String name, String value,
                                 boolean ltr) {
            double box = 10;
            double bx = ltr ? x : x + w - box;
            g2.setColor(color);
            g2.fill(new RoundRectangle2D.Double(bx, y, box, box, 3, 3));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(new RoundRectangle2D.Double(bx, y, box, box, 3, 3));
            g2.setFont(Theme.Fonts.baseFont(11.5f, true));
            g2.setColor(letters());
            FontMetrics fm = g2.getFontMetrics();
            ReportParts.text(g2, name, ltr ? x + box + 6 : x + 40, y + box - 0.5, w - box - 46, ltr);
            g2.setFont(Theme.Fonts.comicFont(13f, value).deriveFont(Font.ITALIC));
            FontMetrics vm = g2.getFontMetrics();
            g2.drawString(value, (float) (ltr ? x + w - vm.stringWidth(value) : x), (float) (y + box));
        }

        private void paintModes(Graphics2D g2, double x, double y, double w, double h, boolean ltr) {
            double band = ReportParts.box(g2, x, y, w, h, Assets.Texts.get("myReport.modes"), new Color(0x22D3EE),
                    new Color(0x3B82F6), new Color(0x0E7490), ltr);
            int games = report.games().size();
            PlayedGame.Mode[] modes = PlayedGame.Mode.values();
            double[] shares = new double[modes.length];
            for (int i = 0; i < modes.length; i++) {
                shares[i] = report.mode(modes[i]).whole();
            }
            double d = Math.min(w * 0.5, h * 0.3);
            double cy = y + band + 10 + d / 2;
            paintDonut(g2, x + w / 2, cy, d, shares, MODE_COLORS, Integer.toString(games));
            double ly = cy + d / 2 + 14;
            for (int i = 0; i < modes.length; i++) {
                if (shares[i] == 0) {
                    continue;
                }
                paintLegend(g2, x + 14, ly, w - 28, MODE_COLORS[i], modeName(modes[i]),
                        Math.round(100 * shares[i] / games) + "%", ltr);
                ly += 17;
            }
            double boxH = Math.min(40, (y + h - ly - 22) / 2);
            if (boxH < 28) {
                return;
            }
            String favorite = report.favorite().map(entry -> Assets.Texts.get("myReport.favoriteLine",
                    modeName(entry.getKey()), Assets.Texts.level(entry.getValue()))).orElse("");
            paintSmallBox(g2, x + 14, y + h - 14 - 2 * boxH - 6, w - 28, boxH,
                    Assets.Texts.get("myReport.favorite"), favorite, new Color(0x7C3AED), ltr);
            String best = report.bestAt().map(mode -> Assets.Texts.get("myReport.bestLine", modeName(mode),
                    report.mode(mode).part(), report.mode(mode).whole())).orElse(Assets.Texts.get("lecturer.none"));
            paintSmallBox(g2, x + 14, y + h - 14 - boxH, w - 28, boxH, Assets.Texts.get("myReport.bestAt"), best,
                    new Color(0x16A34A), ltr);
        }

        private void paintSmallBox(Graphics2D g2, double x, double y, double w, double h, String caption,
                                   String words, Color color, boolean ltr) {
            RoundRectangle2D frame = new RoundRectangle2D.Double(x, y, w, h, 9, 9);
            g2.setColor(Theme.mix(color, Popups.Question.face(), Keys.dark() ? 0.25 : 0.1));
            g2.fill(frame);
            g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.7) : Theme.mix(color, Color.WHITE, 0.55));
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(frame);
            g2.setFont(Theme.Fonts.baseFont(9.5f, true));
            g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : color);
            ReportParts.text(g2, caption.toUpperCase(Locale.ROOT), x + 9, y + h * 0.42, w - 18, ltr);
            g2.setFont(Theme.Fonts.baseFont(11.5f, true));
            g2.setColor(letters());
            ReportParts.text(g2, words, x + 9, y + h * 0.82, w - 18, ltr);
        }

        private void paintPlaces(Graphics2D g2, double x, double y, double w, double h, boolean ltr) {
            double band = ReportParts.box(g2, x, y, w, h, Assets.Texts.get("myReport.places"), new Color(0x22D3EE),
                    new Color(0x3B82F6), new Color(0x0E7490), ltr);
            List<Integer> places = report.places();
            int most = Math.max(1, places.stream().mapToInt(Integer::intValue).max().orElse(1));
            double bottom = y + h - 26;
            double top = y + band + 26;
            double slot = (w - 28) / 4;
            for (int i = 0; i < 4; i++) {
                int at = ltr ? i : 3 - i;
                double bx = x + 14 + at * slot + slot * 0.12;
                double bw = slot * 0.76;
                double bh = Math.max(3, (bottom - top) * places.get(i) / most);
                RoundRectangle2D bar = new RoundRectangle2D.Double(bx, bottom - bh, bw, bh, 6, 6);
                g2.setColor(PLACE_COLORS[i]);
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(bar);
                String count = Integer.toString(places.get(i));
                g2.setFont(Theme.Fonts.comicFont(14f, count).deriveFont(Font.ITALIC));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(letters());
                g2.drawString(count, (float) (bx + (bw - fm.stringWidth(count)) / 2), (float) (bottom - bh - 5));
                String name = Assets.Texts.get("myReport.place." + (i + 1));
                g2.setFont(Theme.Fonts.baseFont(10.5f, true));
                FontMetrics nm = g2.getFontMetrics();
                g2.drawString(name, (float) (bx + (bw - nm.stringWidth(name)) / 2), (float) (bottom + 15));
            }
        }

        private void paintLevels(Graphics2D g2, double x, double y, double w, double h, boolean ltr) {
            double band = ReportParts.box(g2, x, y, w, h, Assets.Texts.get("myReport.byLevel"), new Color(0x34D399),
                    new Color(0x0D9488), new Color(0x047857), ltr);
            Game.Level[] all = Game.Level.values();
            double rowH = Math.min(30, (h - band - 36) / all.length);
            double nameW = w * 0.3;
            double percentW = 42;
            for (int i = 0; i < all.length; i++) {
                PlayerReport.Share share = new PlayerReport(report.games(), all[i]).right();
                double ry = y + band + 12 + i * rowH;
                g2.setFont(Theme.Fonts.baseFont(12f, true));
                g2.setColor(letters());
                FontMetrics fm = g2.getFontMetrics();
                // The name of the level stands where reading starts, on its side of the bar.
                ReportParts.text(g2, Assets.Texts.level(all[i]), ltr ? x + 14 : x + w - 14 - (nameW - 6),
                        ry + rowH / 2 + (fm.getAscent() - fm.getDescent()) / 2.0, nameW - 6, ltr);
                double barX = ltr ? x + 14 + nameW : x + 14 + percentW;
                ReportParts.bar(g2, barX, ry + rowH * 0.24, w - 28 - nameW - percentW, rowH * 0.52, share.share(),
                        ReportParts.GREEN, share.whole() == 0 ? (Keys.dark() ? new Color(0x3A3760)
                                : new Color(0xEDEAF7)) : new Color(0xF87171), ltr);
                String percent = share.percent() + "%";
                g2.setFont(Theme.Fonts.comicFont(14f, percent).deriveFont(Font.ITALIC));
                FontMetrics pm = g2.getFontMetrics();
                g2.drawString(percent, (float) (ltr ? x + w - 14 - pm.stringWidth(percent) : x + 14),
                        (float) (ry + rowH / 2 + (pm.getAscent() - pm.getDescent()) / 2.0));
            }
            g2.setFont(Theme.Fonts.baseFont(10.5f, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, Assets.Texts.get("myReport.byLevelLine"), x + 14, y + band + 12 + all.length * rowH
                    + 14, w - 28, ltr);
        }

        private void paintBoard(Graphics2D g2, double x, double y, double w, double h, boolean ltr) {
            double band = ReportParts.box(g2, x, y, w, h, Assets.Texts.get("myReport.board"), PURPLE,
                    new Color(0x7C3AED), new Color(0x6D28D9), ltr);
            String[] names = {Assets.Texts.get("profile.chomps"), Assets.Texts.get("myReport.eaten"),
                    Assets.Texts.get("profile.home"), Assets.Texts.get("myReport.sixes")};
            int[] values = {report.chomps(), report.eaten(), report.home(), report.sixes()};
            Color[] colors = {new Color(0xDB2777), new Color(0xDC2626), new Color(0x2563EB), new Color(0xD97706)};
            double rowH = Math.min(30, (h - band - 16) / 4);
            for (int i = 0; i < 4; i++) {
                double ry = y + band + 8 + i * rowH;
                g2.setFont(Theme.Fonts.baseFont(12f, true));
                g2.setColor(letters());
                FontMetrics fm = g2.getFontMetrics();
                double baseline = ry + rowH / 2 + (fm.getAscent() - fm.getDescent()) / 2.0;
                // The words stand where reading starts: at the left, and in Hebrew and Arabic at the right edge.
                ReportParts.text(g2, names[i], ltr ? x + 14 : x + w - 14 - (w - 80), baseline, w - 80, ltr);
                String value = String.format(Locale.ROOT, "%,d", values[i]);
                g2.setFont(Theme.Fonts.comicFont(16f, value).deriveFont(Font.ITALIC));
                g2.setColor(Keys.dark() ? Theme.mix(colors[i], Color.WHITE, 0.6) : colors[i]);
                FontMetrics vm = g2.getFontMetrics();
                g2.drawString(value, (float) (ltr ? x + w - 14 - vm.stringWidth(value) : x + 14),
                        (float) (ry + rowH / 2 + (vm.getAscent() - vm.getDescent()) / 2.0));
                g2.setColor(Theme.alpha(INK, 0.12));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x + 14, ry + rowH - 1, w - 28, 1));
            }
        }
    }
}
