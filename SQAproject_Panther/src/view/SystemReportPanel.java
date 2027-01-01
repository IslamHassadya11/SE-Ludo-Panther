package view;

import model.Game;
import model.LecturerReport;
import model.SystemReport;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The system report of the admin, opened from the admin's menu: how the game is used. Page 1 is the overview: six
 * numbers, the games of every week, the games by level and mode, right and wrong answers, and when people play. Page 2
 * has the details: the table of games by level and mode, and the boxes of the questions and of online and profiles.
 */
public final class SystemReportPanel extends Widgets.Background {

    /**
     * Receives what the admin does on the report.
     */
    public interface Listener {

        /**
         * Back was pressed.
         */
        void reportClosed();

        /**
         * Another period was chosen: the report is made again for it.
         *
         * @param period the period
         */
        void periodChosen(SystemReport.Period period);
    }

    private static final Color INK = ReportParts.INK;
    /** The colors of the six rows: Easy, Medium, Hard, 2 vs 2, Elimination and vs Computer. */
    private static final Color[] KIND_COLORS = {new Color(0x22C55E), new Color(0xF59E0B), new Color(0xEF4444),
            new Color(0xEC4899), new Color(0xFB923C), new Color(0x22D3EE)};

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Map<SystemReport.Period, ReportParts.Pill> periods = new EnumMap<>(SystemReport.Period.class);
    private final ReportParts.Pill pageOne = new ReportParts.Pill(Assets.Texts.get("system.page1"),
            new Color(0xFDE68A));
    private final ReportParts.Pill pageTwo = new ReportParts.Pill(Assets.Texts.get("system.page2"),
            new Color(0xFDE68A));
    private final JLabel note = new JLabel(" ");
    private final Canvas canvas = new Canvas();
    private SystemReport report;
    private int page = 1;
    private Listener listener;

    /**
     * Builds the screen; {@link #showReport} fills it.
     */
    public SystemReportPanel() {
        super(new BorderLayout(0, 0));
        setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 26, 20, 26));
        add(ScreenTabs.topLine(back, ScreenTabs.Tab.SYSTEM_REPORT), BorderLayout.NORTH);
        // One card, with the tabs standing on its edge: the title, the keys under the stripe line, and the report
        // itself under them.
        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        JPanel inner = new JPanel(new BorderLayout(0, 12));
        inner.setOpaque(false);
        inner.add(toolsRow(), BorderLayout.NORTH);
        inner.add(canvas, BorderLayout.CENTER);
        card.add(inner, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);
        back.addActionListener(e -> {
            if (listener != null) {
                listener.reportClosed();
            }
        });
        Assets.Texts.applyOrientation(this);
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 14, 8));
        row.add(new JLabel(Theme.iconOf("icon_stats", 60)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("system.title").toUpperCase(Locale.ROOT), 36f);
        title.setAlignmentX(start);
        JLabel line = new JLabel(Assets.Texts.get("system.line"));
        line.setFont(Theme.Fonts.baseFont(16, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(8, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        FlowLayout pillRow = new FlowLayout(FlowLayout.LEADING, 10, 0);
        JPanel pills = new JPanel(pillRow);
        pills.setOpaque(false);
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            /**
             * Keeps the pills and the export keys on one row: when the words of a language are too long for the
             * row, the pills get smaller letters and stand closer together until all of the keys are in sight.
             */
            @Override
            public void doLayout() {
                Component keys = ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.LINE_END);
                Insets in = getInsets();
                int room = getWidth() - in.left - in.right - 10 - (keys == null ? 0 : keys.getPreferredSize().width);
                for (float size = 14f; size >= 10f; size -= 0.5f) {
                    pillRow.setHgap(size < 14f ? 5 : 10);
                    for (Component pill : pills.getComponents()) {
                        if (pill instanceof ReportParts.Pill) {
                            pill.setFont(pill.getFont().deriveFont(size));
                        }
                    }
                    pills.invalidate();
                    if (pills.getPreferredSize().width <= room) {
                        break;
                    }
                }
                super.doLayout();
            }
        };
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(12, 8, 8, 8));
        for (SystemReport.Period period : SystemReport.Period.values()) {
            ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.get("system.period." + period.name()),
                    new Color(0xC4B5FD));
            pill.addActionListener(e -> {
                if (listener != null) {
                    listener.periodChosen(period);
                }
            });
            periods.put(period, pill);
            pills.add(pill);
        }
        pills.add(Box.createHorizontalStrut(8));
        pageOne.addActionListener(e -> showPage(1));
        pageTwo.addActionListener(e -> showPage(2));
        pills.add(pageOne);
        pills.add(pageTwo);
        row.add(pills, BorderLayout.LINE_START);
        JPanel exports = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        exports.setOpaque(false);
        note.setFont(Theme.Fonts.baseFont(12, true));
        note.setForeground(Theme.textMuted());
        exports.add(note);
        for (ReportParts.Export kind : ReportParts.Export.values()) {
            ReportParts.ExportKey key = new ReportParts.ExportKey(kind);
            key.addActionListener(e -> ReportParts.exportWithMessage(this,
                    report == null || report.total().games() == 0,
                    () -> ReportParts.export(this, kind, Assets.Texts.get("system.title"),
                            Assets.Texts.get("system.fileName"), this::rows, this::pictures), note::setText));
            exports.add(key);
        }
        row.add(exports, BorderLayout.LINE_END);
        return row;
    }

    /**
     * @param listener receives what the admin does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the two numbers of the Panther server in the box Online and profiles.
     *
     * @param profiles how many profiles are registered, or {@code null} if the server gave no answer
     * @param problems how many requests of the server ended in an unexpected error, or {@code null}
     */
    public void showServer(Integer profiles, Integer problems) {
        serverProfiles = profiles;
        serverProblems = problems;
        repaint();
    }

    /** The registered profiles and the server problems as the Panther server told them, or {@code null}. */
    private Integer serverProfiles;
    private Integer serverProblems;

    /**
     * @return what the box Online and profiles says about the server: the registered profiles and the server
     *         problems, each a number or the words for no answer
     */
    List<String> serverWords() {
        String none = Assets.Texts.get("system.o.noAnswer");
        return List.of(serverProfiles == null ? none : Integer.toString(serverProfiles),
                serverProblems == null ? none : Integer.toString(serverProblems));
    }

    /**
     * Shows a report.
     *
     * @param made the report
     */
    public void showReport(SystemReport made) {
        report = made;
        periods.forEach((period, pill) -> pill.setChosen(period == made.period()));
        note.setText(" ");
        showPage(page);
    }

    private void showPage(int wanted) {
        page = wanted;
        pageOne.setChosen(page == 1);
        pageTwo.setChosen(page == 2);
        canvas.repaint();
    }

    /**
     * @return the page on screen: 1 for the overview, 2 for the details
     */
    int page() {
        return page;
    }

    /**
     * @return the keys of the periods and of the two pages, in their order
     */
    List<AbstractButton> pills() {
        List<AbstractButton> all = new ArrayList<>(periods.values());
        all.add(pageOne);
        all.add(pageTwo);
        return all;
    }

    // ------------------------------------------------------------------ words and numbers

    /**
     * @param seconds a time
     * @return the time as minutes and seconds, such as 14:20
     */
    static String clock(long seconds) {
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String dayName(DayOfWeek day, TextStyle style) {
        return day.getDisplayName(style, Locale.forLanguageTag(Assets.Texts.language().code()));
    }

    private static String kindName(SystemReport.Kind kind) {
        return switch (kind) {
            case EASY -> Assets.Texts.level(Game.Level.EASY);
            case MEDIUM -> Assets.Texts.level(Game.Level.MEDIUM);
            case HARD -> Assets.Texts.level(Game.Level.HARD);
            case TEAMS -> Assets.Texts.get("setup.mode.teams");
            case ELIMINATION -> Assets.Texts.get("setup.mode.elimination");
            case COMPUTER -> Assets.Texts.get("setup.mode.computer");
        };
    }

    /**
     * @return the six numbers on top, each as its number and its label
     */
    List<String[]> numbers() {
        SystemReport.Row total = report.total();
        return List.of(
                new String[]{String.format(Locale.ROOT, "%,d", total.games()), Assets.Texts.get("system.stat.games")},
                new String[]{Integer.toString(report.players()), Assets.Texts.get("system.stat.players")},
                new String[]{Integer.toString(report.onlineGames()), Assets.Texts.get("system.stat.online")},
                new String[]{String.format(Locale.ROOT, "%,d", report.answers().answers()),
                        Assets.Texts.get("system.stat.questions")},
                new String[]{report.answers().percentRight() + "%", Assets.Texts.get("lecturer.stat.right")},
                new String[]{clock(total.averageSeconds()), Assets.Texts.get("system.stat.time")});
    }

    /**
     * @return the sentence under the donut: what is played most and what is left early most often
     */
    String kindLine() {
        String most = report.playedMost().map(kind -> Assets.Texts.get("system.playedMost", kindName(kind)))
                .orElse(Assets.Texts.get("system.noGames"));
        return most + report.leftEarlyMost().map(kind -> " " + Assets.Texts.get("system.leftMost", kindName(kind)))
                .orElse("");
    }

    /**
     * @return the numbers of the report as rows of a table, for the CSV file and the workbook
     */
    List<List<String>> rows() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of(Assets.Texts.get("system.title"), Assets.Texts.get("system.period." + report.period().name())));
        for (String[] number : numbers()) {
            rows.add(List.of(number[1], number[0]));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("system.col.kind"), Assets.Texts.get("system.col.games"),
                Assets.Texts.get("system.col.finished"), Assets.Texts.get("system.col.left"),
                Assets.Texts.get("system.col.time")));
        report.byKind().forEach((kind, row) -> rows.add(List.of(kindName(kind), Integer.toString(row.games()),
                Integer.toString(row.finished()), Integer.toString(row.leftEarly()), clock(row.averageSeconds()))));
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.week"), Assets.Texts.get("system.col.games")));
        List<Integer> weeks = report.gamesByWeek();
        for (int i = 0; i < weeks.size(); i++) {
            rows.add(List.of(Assets.Texts.get("lecturer.week", i + 1), Integer.toString(weeks.get(i))));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("system.col.day"), Assets.Texts.get("system.col.games")));
        report.gamesByDay().forEach((day, games) -> rows.add(List.of(dayName(day, TextStyle.FULL),
                Integer.toString(games))));
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.level"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.right"), Assets.Texts.get("lecturer.col.rightShare")));
        report.answersByLevel().forEach((level, count) -> rows.add(List.of(Assets.Texts.level(level),
                Integer.toString(count.answers()), Integer.toString(count.right()), count.percentRight() + "%")));
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("system.q.bank"), Integer.toString(report.questionsInBank())));
        rows.add(List.of(Assets.Texts.get("system.q.never"), Integer.toString(report.neverAsked())));
        rows.add(List.of(Assets.Texts.get("system.q.hardest"), report.hardestTopic().map(Assets.Texts::topic)
                .orElse(Assets.Texts.get("lecturer.none"))));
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
            String title = Assets.Texts.get("system.title") + ", " + Assets.Texts.get("system.period."
                    + report.period().name());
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
            setPreferredSize(new Dimension(1100, 470));
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (report == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintPage(g2, getWidth(), getHeight(), page);
            g2.dispose();
        }

        void paintPage(Graphics2D g2, double w, double h, int which) {
            boolean ltr = !Assets.Texts.language().isRightToLeft();
            List<String[]> numbers = numbers();
            Color[] colors = {new Color(0x7C3AED), new Color(0x2563EB), new Color(0x0891B2), new Color(0xDB2777),
                    new Color(0x16A34A), new Color(0xC2410C)};
            double gap = 10;
            double cardW = (w - gap * 5) / 6;
            double cardH = Math.max(56, Math.min(74, h * 0.14));
            for (int i = 0; i < 6; i++) {
                int at = ltr ? i : 5 - i;
                ReportParts.numberCard(g2, at * (cardW + gap), 0, cardW, cardH, numbers.get(i)[0], numbers.get(i)[1],
                        colors[i]);
            }
            double top = cardH + 12;
            if (which == 1) {
                paintOverview(g2, w, h - top - 6, top, ltr);
            } else {
                paintDetails(g2, w, h - top - 6, top, ltr);
            }
        }

        private void paintOverview(Graphics2D g2, double w, double height, double top, boolean ltr) {
            double gap = 14;
            double firstW = (w - 2 * gap) * 0.33;
            double secondW = (w - 2 * gap) * 0.35;
            double thirdW = w - 2 * gap - firstW - secondW;
            double firstX = ltr ? 0 : w - firstW;
            double secondX = ltr ? firstW + gap : w - firstW - gap - secondW;
            double thirdX = ltr ? firstW + secondW + 2 * gap : 0;

            // Games every week.
            double band = ReportParts.box(g2, firstX, top, firstW, height, Assets.Texts.get("system.weeks"),
                    new Color(0xA78BFA), new Color(0x7C3AED), new Color(0x7C3AED), ltr);
            List<Integer> weeks = report.gamesByWeek();
            int most = Math.max(1, weeks.stream().mapToInt(Integer::intValue).max().orElse(1));
            double bTop = top + band + 28;
            double bh = Math.max(50, height - band - 28 - 56);
            double slot = (firstW - 28) / weeks.size();
            int best = 0;
            for (int i = 0; i < weeks.size(); i++) {
                if (weeks.get(i) > weeks.get(best)) {
                    best = i;
                }
                int at = ltr ? i : weeks.size() - 1 - i;
                double barH = Math.max(4, bh * weeks.get(i) / most);
                RoundRectangle2D bar = new RoundRectangle2D.Double(firstX + 14 + at * slot + 4, bTop + bh - barH,
                        slot - 8, barH, 6, 6);
                g2.setColor(new Color(0xA78BFA));
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(bar);
                String number = Integer.toString(weeks.get(i));
                g2.setFont(Theme.Fonts.comicFont(14f, number).deriveFont(Font.ITALIC));
                g2.setColor(Popups.Question.letters());
                double mid = firstX + 14 + at * slot + slot / 2;
                g2.drawString(number, (float) (mid - g2.getFontMetrics().stringWidth(number) / 2.0),
                        (float) (bTop + bh - barH - 5));
                g2.setFont(Theme.Fonts.baseFont(10, true));
                String label = Assets.Texts.get("lecturer.week", i + 1);
                g2.drawString(label, (float) (mid - g2.getFontMetrics().stringWidth(label) / 2.0),
                        (float) (bTop + bh + 14));
            }
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, weeks.get(best) == 0 ? Assets.Texts.get("system.noGames")
                    : Assets.Texts.get("system.weekLine", best + 1), firstX + 14, top + height - 12, firstW - 28, ltr);

            // Games by level and mode: the ring and its list.
            band = ReportParts.box(g2, secondX, top, secondW, height, Assets.Texts.get("system.kinds"),
                    new Color(0xF9A8D4), new Color(0xDB2777), new Color(0xDB2777), ltr);
            Map<SystemReport.Kind, SystemReport.Row> kinds = report.byKind();
            int total = report.total().games();
            double ring = Math.min(secondW * 0.42, height - band - 70);
            double rx = ltr ? secondX + 16 : secondX + secondW - 16 - ring;
            double ry = top + band + 20;
            double angle = 90;
            int k = 0;
            for (SystemReport.Row row : kinds.values()) {
                double sweep = total == 0 ? 0 : -360.0 * row.games() / total;
                g2.setColor(KIND_COLORS[k++]);
                g2.fill(new Arc2D.Double(rx, ry, ring, ring, angle, sweep, Arc2D.PIE));
                angle += sweep;
            }
            if (total == 0) {
                g2.setColor(new Color(0xEDE9FE));
                g2.fill(new Ellipse2D.Double(rx, ry, ring, ring));
            }
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new Ellipse2D.Double(rx, ry, ring, ring));
            double hole = ring * 0.56;
            Ellipse2D inner = new Ellipse2D.Double(rx + (ring - hole) / 2, ry + (ring - hole) / 2, hole, hole);
            g2.setColor(Popups.Question.face());
            g2.fill(inner);
            g2.setColor(INK);
            g2.draw(inner);
            String count = Integer.toString(total);
            String word = Assets.Texts.get("system.gamesWord").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont((float) (hole * 0.3), count).deriveFont(Font.ITALIC));
            g2.setColor(Popups.Question.letters());
            g2.drawString(count, (float) (rx + ring / 2 - g2.getFontMetrics().stringWidth(count) / 2.0),
                    (float) (ry + ring / 2));
            g2.setFont(Theme.Fonts.comicFont((float) (hole * 0.2), word).deriveFont(Font.ITALIC));
            g2.drawString(word, (float) (rx + ring / 2 - g2.getFontMetrics().stringWidth(word) / 2.0),
                    (float) (ry + ring / 2 + hole * 0.24));
            double lx = ltr ? rx + ring + 18 : secondX + 14;
            double lw = secondW - ring - 48;
            double ly = ry + Math.max(0, (ring - 6 * 22) / 2) + 12;
            k = 0;
            for (Map.Entry<SystemReport.Kind, SystemReport.Row> row : kinds.entrySet()) {
                RoundRectangle2D dot = new RoundRectangle2D.Double(ltr ? lx : lx + lw - 13, ly - 11, 13, 13, 4, 4);
                g2.setColor(KIND_COLORS[k++]);
                g2.fill(dot);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(dot);
                g2.setFont(Theme.Fonts.baseFont(13, true));
                g2.setColor(Popups.Question.letters());
                ReportParts.text(g2, kindName(row.getKey()), ltr ? lx + 22 : lx + 44, ly, lw - 66, ltr);
                String share = (total == 0 ? 0 : Math.round(100.0 * row.getValue().games() / total)) + "%";
                g2.setFont(Theme.Fonts.comicFont(15f, share).deriveFont(Font.ITALIC));
                g2.drawString(share, (float) (ltr ? lx + lw - g2.getFontMetrics().stringWidth(share) : lx), (float) ly);
                ly += 22;
            }
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, kindLine(), secondX + 14, top + height - 12, secondW - 28, ltr);

            // Right and wrong answers, and when people play.
            double answersH = (height - gap) * 0.45;
            band = ReportParts.box(g2, thirdX, top, thirdW, answersH, Assets.Texts.get("system.answers"),
                    new Color(0x34D399), new Color(0x0F766E), new Color(0x16A34A), ltr);
            Map<Game.Level, LecturerReport.Count> levels = report.answersByLevel();
            double rowH = Math.max(18, (answersH - band - 16) / levels.size());
            int i = 0;
            for (Map.Entry<Game.Level, LecturerReport.Count> level : levels.entrySet()) {
                double cy = top + band + 10 + rowH * i + rowH / 2;
                LecturerReport.Count c = level.getValue();
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Popups.Question.letters());
                String name = Assets.Texts.level(level.getKey());
                g2.drawString(name, (float) (ltr ? thirdX + 14 : thirdX + thirdW - 14 - fm.stringWidth(name)),
                        (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
                String share = c.answers() == 0 ? Assets.Texts.get("lecturer.none") : c.percentRight() + "%";
                g2.setFont(Theme.Fonts.comicFont(16f, share).deriveFont(Font.ITALIC));
                FontMetrics pm = g2.getFontMetrics();
                g2.drawString(share, (float) (ltr ? thirdX + thirdW - 14 - pm.stringWidth(share) : thirdX + 14),
                        (float) (cy + (pm.getAscent() - pm.getDescent()) / 2.0));
                ReportParts.bar(g2, ltr ? thirdX + 86 : thirdX + 64, cy - 7, thirdW - 150, 14,
                        c.percentRight() / 100.0, ReportParts.GREEN,
                        c.answers() > 0 ? new Color(0xF87171) : new Color(0xEDE9FE), ltr);
                i++;
            }
            double daysTop = top + answersH + gap;
            double daysH = height - answersH - gap;
            band = ReportParts.box(g2, thirdX, daysTop, thirdW, daysH, Assets.Texts.get("system.days"),
                    new Color(0x38BDF8), new Color(0x2563EB), new Color(0x0E7490), ltr);
            Map<DayOfWeek, Integer> days = report.gamesByDay();
            // The week starts on Sunday, as the calendar of the course does.
            DayOfWeek[] order = {DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY};
            int busiest = Math.max(1, days.values().stream().mapToInt(Integer::intValue).max().orElse(1));
            double dTop = daysTop + band + 14;
            double dh = Math.max(24, daysH - band - 14 - 26);
            double dSlot = (thirdW - 28) / 7;
            for (int d = 0; d < 7; d++) {
                int at = ltr ? d : 6 - d;
                double barH = Math.max(4, dh * days.get(order[d]) / busiest);
                RoundRectangle2D bar = new RoundRectangle2D.Double(thirdX + 14 + at * dSlot + 5, dTop + dh - barH,
                        dSlot - 10, barH, 6, 6);
                g2.setColor(new Color(0x67E8F9));
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(bar);
                g2.setFont(Theme.Fonts.baseFont(10, true));
                g2.setColor(Popups.Question.letters());
                String label = dayName(order[d], TextStyle.SHORT);
                g2.drawString(label, (float) (thirdX + 14 + at * dSlot + dSlot / 2
                        - g2.getFontMetrics().stringWidth(label) / 2.0), (float) (dTop + dh + 14));
            }
        }

        private void paintDetails(Graphics2D g2, double w, double height, double top, boolean ltr) {
            double gap = 14;
            double tableW = (w - gap) * 0.58;
            double sideW = w - gap - tableW;
            double tableX = ltr ? 0 : w - tableW;
            double sideX = ltr ? tableW + gap : 0;
            double band = ReportParts.box(g2, tableX, top, tableW, height, Assets.Texts.get("system.kinds"),
                    new Color(0xA78BFA), new Color(0x7C3AED), new Color(0x7C3AED), ltr);
            String[] heads = {Assets.Texts.get("system.col.kind"), Assets.Texts.get("system.col.games"),
                    Assets.Texts.get("system.col.finished"), Assets.Texts.get("system.col.left"),
                    Assets.Texts.get("system.col.time")};
            double[] at = {0.02, 0.24, 0.41, 0.65, 0.82};
            double inner = tableW - 28;
            double hy = top + band + 22;
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Popups.Question.letters());
            for (int c = 0; c < heads.length; c++) {
                double room = inner * ((c + 1 < at.length ? at[c + 1] : 1) - at[c]) - 6;
                ReportParts.text(g2, heads[c], ltr ? tableX + 14 + inner * at[c]
                        : tableX + 14 + inner * (1 - at[c]) - room, hy, room, ltr);
            }
            g2.setColor(INK);
            g2.fill(new Rectangle2D.Double(tableX + 14, hy + 7, inner, 2));
            Map<SystemReport.Kind, SystemReport.Row> kinds = report.byKind();
            double rowH = Math.min(36, (height - band - 44) / kinds.size());
            double y = hy + 9;
            int k = 0;
            for (Map.Entry<SystemReport.Kind, SystemReport.Row> each : kinds.entrySet()) {
                SystemReport.Row row = each.getValue();
                Color color = KIND_COLORS[k++];
                double cy = y + rowH / 2;
                // The level or mode on a pill in its light color.
                String name = kindName(each.getKey());
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                double pillW = fm.stringWidth(name) + 26;
                double pillX = ltr ? tableX + 14 + inner * at[0] : tableX + 14 + inner * (1 - at[0]) - pillW;
                RoundRectangle2D pill = new RoundRectangle2D.Double(pillX, cy - 11, pillW, 22, 22, 22);
                g2.setColor(Theme.mix(color, Color.WHITE, 0.25));
                g2.fill(pill);
                g2.setColor(Theme.mix(color, Color.BLACK, 0.8));
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(pill);
                g2.setColor(INK);
                g2.drawString(name, (float) (pillX + 13), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
                // Games, the bar of finished games with its number, left early, average time.
                String games = Integer.toString(row.games());
                g2.setFont(Theme.Fonts.comicFont(17f, games).deriveFont(Font.ITALIC));
                FontMetrics gm = g2.getFontMetrics();
                g2.setColor(Popups.Question.letters());
                double base = cy + (gm.getAscent() - gm.getDescent()) / 2.0;
                g2.drawString(games, (float) (ltr ? tableX + 14 + inner * at[1]
                        : tableX + 14 + inner * (1 - at[1]) - gm.stringWidth(games)), (float) base);
                double barW = inner * 0.13;
                double barX = ltr ? tableX + 14 + inner * at[2] : tableX + 14 + inner * (1 - at[2]) - barW;
                ReportParts.bar(g2, barX, cy - 5, barW, 10, row.games() == 0 ? 0 : (double) row.finished()
                        / row.games(), Theme.mix(color, Color.BLACK, 0.85), new Color(0xEDE9FE), ltr);
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics nm = g2.getFontMetrics();
                double numberBase = cy + (nm.getAscent() - nm.getDescent()) / 2.0;
                String finished = Integer.toString(row.finished());
                g2.setColor(Popups.Question.letters());
                g2.drawString(finished, (float) (ltr ? barX + barW + 10 : barX - 10 - nm.stringWidth(finished)),
                        (float) numberBase);
                String left = Integer.toString(row.leftEarly());
                g2.setColor(row.leftEarly() > 3 ? ReportParts.RED.darker() : Popups.Question.letters());
                g2.drawString(left, (float) (ltr ? tableX + 14 + inner * at[3]
                        : tableX + 14 + inner * (1 - at[3]) - nm.stringWidth(left)), (float) numberBase);
                String time = clock(row.averageSeconds());
                g2.setColor(Popups.Question.letters());
                g2.drawString(time, (float) (ltr ? tableX + 14 + inner * at[4]
                        : tableX + 14 + inner * (1 - at[4]) - nm.stringWidth(time)), (float) numberBase);
                g2.setColor(Keys.dark() ? new Color(0x3A3A5E) : new Color(0xE5E7EB));
                g2.fill(new Rectangle2D.Double(tableX + 14, y + rowH - 1, inner, 1.5));
                y += rowH;
            }
            // The questions, then online and profiles.
            double boxH = (height - gap) / 2;
            facts(g2, sideX, top, sideW, boxH, Assets.Texts.get("system.questions"), new Color(0xF9A8D4),
                    new Color(0xDB2777), new Color(0xDB2777), ltr, new String[][]{
                            {Assets.Texts.get("system.q.bank"), Integer.toString(report.questionsInBank())},
                            {Assets.Texts.get("system.q.never"), Integer.toString(report.neverAsked())},
                            {Assets.Texts.get("system.q.hardest"), report.hardestTopic().map(Assets.Texts::topic)
                                    .orElse(Assets.Texts.get("lecturer.none"))}},
                    new Color[]{new Color(0xDB2777), new Color(0xD97706), new Color(0xDC2626)});
            facts(g2, sideX, top + boxH + gap, sideW, boxH, Assets.Texts.get("system.online"), new Color(0x38BDF8),
                    new Color(0x2563EB), new Color(0x0E7490), ltr, new String[][]{
                            {Assets.Texts.get("system.o.profiles"), serverWords().get(0)},
                            {Assets.Texts.get("system.o.busiest"), report.busiestDay()
                                    .map(day -> dayName(day, TextStyle.FULL)).orElse(Assets.Texts.get("lecturer.none"))},
                            {Assets.Texts.get("system.o.problems"), serverWords().get(1)}},
                    new Color[]{new Color(0x2563EB), new Color(0x0891B2), new Color(0x16A34A)});
        }

        private void facts(Graphics2D g2, double x, double y, double w, double h, String title, Color from, Color to,
                           Color shadow, boolean ltr, String[][] lines, Color[] colors) {
            double band = ReportParts.box(g2, x, y, w, h, title, from, to, shadow, ltr);
            double rowH = Math.min(36, (h - band - 14) / lines.length);
            for (int i = 0; i < lines.length; i++) {
                double cy = y + band + 8 + rowH * i + rowH / 2;
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Popups.Question.letters());
                // The words stand where reading starts: at the left, and in Hebrew and Arabic at the right edge.
                ReportParts.text(g2, lines[i][0], ltr ? x + 14 : x + w - 14 - w * 0.58,
                        cy + (fm.getAscent() - fm.getDescent()) / 2.0, w * 0.58, ltr);
                String value = lines[i][1].toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.comicFont(19f, value).deriveFont(Font.ITALIC));
                FontMetrics vm = g2.getFontMetrics();
                g2.setColor(Keys.dark() ? Theme.mix(colors[i], Color.WHITE, 0.6) : colors[i]);
                g2.drawString(value, (float) (ltr ? x + w - 14 - vm.stringWidth(value) : x + 14),
                        (float) (cy + (vm.getAscent() - vm.getDescent()) / 2.0));
                g2.setColor(Keys.dark() ? new Color(0x3A3A5E) : new Color(0xE5E7EB));
                g2.fill(new Rectangle2D.Double(x + 14, cy + rowH / 2 - 1, w - 28, 1.5));
            }
        }
    }
}
