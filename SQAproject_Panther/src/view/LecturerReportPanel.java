package view;

import model.Game;
import model.LecturerReport;
import model.Question;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The lecturer report of the admin, on the frame of Question management: what the players get wrong most. Page 1
 * shows the topics with the hardest first and, for the chosen topic, its most missed questions, its right answers by
 * level and week by week. Page 2 shows the whole class: right answers week by week, the answers of every topic, how
 * the players did and the right answers at each level. The report names no player.
 */
public final class LecturerReportPanel extends Widgets.Background {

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
        void periodChosen(LecturerReport.Period period);

        /**
         * Statistics was pressed.
         */
        void statisticsRequested();

        /**
         * Log out was pressed.
         */
        void logoutRequested();
    }

    private static final Color INK = ReportParts.INK;

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Map<LecturerReport.Period, ReportParts.Pill> periods = new EnumMap<>(LecturerReport.Period.class);
    private final ReportParts.Pill pageOne = new ReportParts.Pill(Assets.Texts.get("lecturer.page1"),
            new Color(0xFDE68A));
    private final ReportParts.Pill pageTwo = new ReportParts.Pill(Assets.Texts.get("lecturer.page2"),
            new Color(0xFDE68A));
    private final JLabel note = new JLabel(" ");
    private final Canvas canvas = new Canvas();
    private LecturerReport report;
    private Question.Topic topic;
    private int page = 1;
    private Listener listener;

    /**
     * Builds the screen; {@link #showReport} fills it.
     */
    public LecturerReportPanel() {
        super(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(26, 26, 20, 26));
        JPanel north = new JPanel(new BorderLayout(0, 10));
        north.setOpaque(false);
        // Back where reading starts, Statistics at the other end, as on Question management.
        Widgets.Button statistics = new Widgets.Button(Assets.Texts.get("admin.statistics"), Theme.neonCyan(), true);
        statistics.setGradient(Theme.Brand.LIGHT_PURPLE, Theme.Brand.DEEP_PURPLE);
        statistics.setIconName("icon_stats");
        statistics.setFont(Theme.Fonts.baseFont(19, true));
        statistics.setBorder(BorderFactory.createEmptyBorder(12, 26, 12, 26));
        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(Widgets.PageLayout.backRow(back), BorderLayout.LINE_START);
        JPanel topEnd = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        topEnd.setOpaque(false);
        topEnd.add(statistics);
        topEnd.add(Box.createHorizontalStrut(Widgets.CORNER_ROOM - 20));
        topRow.add(topEnd, BorderLayout.LINE_END);
        north.add(topRow, BorderLayout.NORTH);

        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        card.add(toolsRow(), BorderLayout.CENTER);
        north.add(card, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        JPanel body = new Keys.StripedCard(new BorderLayout(), true, false, new Insets(12, 14, 12, 14));
        body.add(canvas, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        back.addActionListener(e -> {
            if (listener != null) {
                listener.reportClosed();
            }
        });
        statistics.addActionListener(e -> {
            if (listener != null) {
                listener.statisticsRequested();
            }
        });
        Assets.Texts.applyOrientation(this);
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 14, 8));
        row.add(new JLabel(Theme.iconOf("feature_quiz_master", 60)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("lecturer.title").toUpperCase(Locale.ROOT), 36f);
        title.setAlignmentX(start);
        JLabel line = new JLabel(Assets.Texts.get("lecturer.line"));
        line.setFont(Theme.Fonts.baseFont(16, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(8, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        Widgets.Button logout = new Widgets.Button(Assets.Texts.get("menu.logOut"), Theme.neonCyan(), true);
        logout.setGradient(Theme.Brand.LIGHT_PURPLE, Theme.Brand.DEEP_PURPLE);
        logout.setIconName("icon_players");
        logout.setFont(Theme.Fonts.baseFont(17, true));
        logout.setBorder(BorderFactory.createEmptyBorder(9, 20, 9, 20));
        logout.addActionListener(e -> {
            if (listener != null) {
                listener.logoutRequested();
            }
        });
        JPanel end = new JPanel(new GridBagLayout());
        end.setOpaque(false);
        end.add(logout);
        row.add(end, BorderLayout.LINE_END);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(12, 8, 8, 8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        pills.setOpaque(false);
        for (LecturerReport.Period period : LecturerReport.Period.values()) {
            ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.get("lecturer.period." + period.name()),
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
        // The export keys end where the Log out key of the row above ends.
        JPanel exports = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        exports.setOpaque(false);
        note.setFont(Theme.Fonts.baseFont(12, true));
        note.setForeground(Theme.textMuted());
        exports.add(note);
        for (ReportParts.Export kind : ReportParts.Export.values()) {
            ReportParts.ExportKey key = new ReportParts.ExportKey(kind);
            key.addActionListener(e -> ReportParts.exportWithMessage(this,
                    report == null || report.total().answers() == 0,
                    () -> ReportParts.export(this, kind, Assets.Texts.get("lecturer.title"),
                            Assets.Texts.get("lecturer.fileName"), this::rows, this::pictures), note::setText));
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
     * Shows a report. The topic that was chosen stays chosen; the first time it is the hardest topic.
     *
     * @param made the report
     */
    public void showReport(LecturerReport made) {
        report = made;
        if (topic == null) {
            topic = made.hardestFirst().get(0);
        }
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
     * @return the page on screen: 1 for the topics, 2 for the whole class
     */
    int page() {
        return page;
    }

    /**
     * @return the topic whose questions page 1 shows
     */
    Question.Topic topic() {
        return topic;
    }

    /**
     * Chooses the topic whose questions page 1 shows.
     */
    void chooseTopic(Question.Topic chosen) {
        topic = chosen;
        canvas.repaint();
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

    // ------------------------------------------------------------------ what leaves the screen

    private static String dayName(java.time.DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.forLanguageTag(Assets.Texts.language().code()));
    }

    /**
     * @return the six numbers on top, each as its number and its label
     */
    List<String[]> numbers() {
        LecturerReport.Count total = report.total();
        return List.of(
                new String[]{String.format(Locale.ROOT, "%,d", total.answers()), Assets.Texts.get("lecturer.stat.answers")},
                new String[]{total.percentRight() + "%", Assets.Texts.get("lecturer.stat.right")},
                new String[]{Integer.toString(report.players()), Assets.Texts.get("lecturer.stat.players")},
                new String[]{Integer.toString(report.neverAsked()), Assets.Texts.get("lecturer.stat.never")},
                new String[]{report.mostImproved().map(Assets.Texts::topic).orElse(Assets.Texts.get("lecturer.none")),
                        Assets.Texts.get("lecturer.stat.improved")},
                new String[]{report.busiestDay().map(LecturerReportPanel::dayName)
                        .orElse(Assets.Texts.get("lecturer.none")), Assets.Texts.get("lecturer.stat.busiest")});
    }

    /**
     * @return the numbers of the report as rows of a table, for the CSV file and the workbook
     */
    List<List<String>> rows() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of(Assets.Texts.get("lecturer.title"), Assets.Texts.get("lecturer.period." + report.period().name())));
        for (String[] number : numbers()) {
            rows.add(List.of(number[1], number[0]));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.topic"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.right"), Assets.Texts.get("lecturer.col.wrongShare")));
        Map<Question.Topic, LecturerReport.Count> topics = report.byTopic();
        for (Question.Topic each : report.hardestFirst()) {
            LecturerReport.Count count = topics.get(each);
            rows.add(List.of(Assets.Texts.topic(each), Integer.toString(count.answers()),
                    Integer.toString(count.right()), count.percentWrong() + "%"));
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.topic"), Assets.Texts.get("lecturer.col.question"),
                Assets.Texts.get("lecturer.col.answers"), Assets.Texts.get("lecturer.col.wrongShare"),
                Assets.Texts.get("lecturer.col.mistake"), Assets.Texts.get("lecturer.col.mistakeTimes")));
        for (Question.Topic each : report.hardestFirst()) {
            for (LecturerReport.Missed missed : report.mostMissed(each)) {
                Question shown = Assets.Texts.question(missed.question());
                rows.add(List.of(Assets.Texts.topic(each), shown.text(), Integer.toString(missed.count().answers()),
                        missed.count().percentWrong() + "%",
                        missed.mistake() < 0 ? "" : shown.answers().get(missed.mistake()),
                        Integer.toString(missed.mistakeTimes())));
            }
        }
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.level"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.right"), Assets.Texts.get("lecturer.col.rightShare")));
        report.byLevel(null).forEach((level, count) -> rows.add(List.of(Assets.Texts.level(level),
                Integer.toString(count.answers()), Integer.toString(count.right()), count.percentRight() + "%")));
        rows.add(List.of());
        rows.add(List.of(Assets.Texts.get("lecturer.col.week"), Assets.Texts.get("lecturer.col.answers"),
                Assets.Texts.get("lecturer.col.rightShare")));
        List<LecturerReport.Count> weeks = report.weekByWeek(null, LecturerReport.CLASS_WEEKS);
        for (int i = 0; i < weeks.size(); i++) {
            rows.add(List.of(Assets.Texts.get("lecturer.week", i + 1), Integer.toString(weeks.get(i).answers()),
                    weeks.get(i).percentRight() + "%"));
        }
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
            String title = Assets.Texts.get("lecturer.title") + ", " + Assets.Texts.get("lecturer.period."
                    + report.period().name());
            g2.setFont(Theme.Fonts.comicFont(40f, title));
            g2.setColor(INK);
            g2.drawString(title, 40, 62);
            g2.translate(40, 90);
            canvas.paintPage(g2, 1520, 880, each, false);
            g2.dispose();
            pictures.add(picture);
        }
        return pictures;
    }

    // ------------------------------------------------------------------ the pages

    /**
     * Draws the page on screen and hears the clicks on the topics of page 1.
     */
    private final class Canvas extends JLabel {

        /** Where each topic of the list of page 1 was drawn. */
        private final Map<Question.Topic, Rectangle2D> topicSpots = new EnumMap<>(Question.Topic.class);

        Canvas() {
            setPreferredSize(new Dimension(1100, 470));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (page != 1) {
                        return;
                    }
                    topicSpots.forEach((each, spot) -> {
                        if (spot.contains(e.getPoint())) {
                            chooseTopic(each);
                        }
                    });
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (report == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintPage(g2, getWidth(), getHeight(), page, getComponentOrientation().isLeftToRight());
            g2.dispose();
        }

        void paintPage(Graphics2D g2, double w, double h, int which, boolean screenLtr) {
            boolean ltr = !Assets.Texts.language().isRightToLeft();
            // The six numbers on top.
            List<String[]> numbers = numbers();
            Color[] colors = {new Color(0x2563EB), new Color(0x16A34A), new Color(0x7C3AED), new Color(0xB45309),
                    new Color(0x0F766E), new Color(0xDB2777)};
            double gap = 10;
            double cardW = (w - gap * 5) / 6;
            double cardH = Math.max(56, Math.min(74, h * 0.14));
            for (int i = 0; i < 6; i++) {
                int at = ltr ? i : 5 - i;
                ReportParts.numberCard(g2, at * (cardW + gap), 0, cardW, cardH, numbers.get(i)[0], numbers.get(i)[1],
                        colors[i]);
            }
            double top = cardH + 12;
            if (report.total().answers() == 0) {
                g2.setFont(Theme.Fonts.baseFont(18, true));
                g2.setColor(Theme.textMuted());
                String empty = Assets.Texts.get("lecturer.empty");
                g2.drawString(empty, (float) ((w - g2.getFontMetrics().stringWidth(empty)) / 2), (float) (top + 80));
                return;
            }
            if (which == 1) {
                paintTopics(g2, w, h, top, ltr);
            } else {
                paintClass(g2, w, h, top, ltr);
            }
        }

        // -------------------------------------------------------------- page 1

        private void paintTopics(Graphics2D g2, double w, double h, double top, boolean ltr) {
            double listW = Math.max(260, w * 0.27);
            double listX = ltr ? 0 : w - listW;
            double height = h - top - 6;
            ReportParts.box(g2, listX, top, listW, height, null, null, null, INK, ltr);
            // The font is chosen for the words of the heading, so their letters exist in it in every language.
            g2.setFont(Theme.Fonts.comicFont(18f, Assets.Texts.get("lecturer.topics")).deriveFont(Font.ITALIC));
            g2.setColor(Popups.Question.letters());
            ReportParts.text(g2, Assets.Texts.get("lecturer.topics").toUpperCase(Locale.ROOT), listX + 14, top + 26,
                    listW - 28, ltr);
            Map<Question.Topic, LecturerReport.Count> topics = report.byTopic();
            List<Question.Topic> order = report.hardestFirst();
            double rowH = Math.min(38, (height - 62) / order.size() - 5);
            double y = top + 36;
            topicSpots.clear();
            for (Question.Topic each : order) {
                LecturerReport.Count count = topics.get(each);
                boolean chosen = each == topic;
                RoundRectangle2D row = new RoundRectangle2D.Double(listX + 12, y, listW - 24, rowH, 9, 9);
                g2.setColor(chosen ? (Keys.dark() ? new Color(0x3A1F2E) : new Color(0xFFF1F2)) : Popups.Question.face());
                g2.fill(row);
                g2.setColor(chosen ? INK : (Keys.dark() ? new Color(0x4B4B6E) : new Color(0xD4D4E3)));
                g2.setStroke(new BasicStroke(chosen ? 2.4f : 1.6f));
                g2.draw(row);
                topicSpots.put(each, row.getBounds2D());
                g2.setFont(Theme.Fonts.baseFont(14, true));
                FontMetrics fm = g2.getFontMetrics();
                double base = y + rowH / 2 + (fm.getAscent() - fm.getDescent()) / 2.0;
                g2.setColor(Popups.Question.letters());
                double nameRoom = listW - 24 - 150;
                ReportParts.text(g2, Assets.Texts.topic(each), ltr ? listX + 24 : listX + listW - 24 - nameRoom, base,
                        nameRoom, ltr);
                String share = count.answers() == 0 ? Assets.Texts.get("lecturer.none") : count.percentWrong() + "%";
                g2.setFont(Theme.Fonts.comicFont(16f, share).deriveFont(Font.ITALIC));
                FontMetrics pm = g2.getFontMetrics();
                double shareX = ltr ? listX + listW - 24 - pm.stringWidth(share) : listX + 24;
                g2.drawString(share, (float) shareX, (float) (y + rowH / 2 + (pm.getAscent() - pm.getDescent()) / 2.0));
                double barW = 78;
                double barX = ltr ? listX + listW - 24 - 46 - barW : listX + 24 + 46;
                ReportParts.bar(g2, barX, y + rowH / 2 - 5, barW, 10, count.percentWrong() / 100.0,
                        ReportParts.colorOfWrong(count.percentWrong()), new Color(0xEDE9FE), ltr);
                y += rowH + 5;
            }
            g2.setFont(Theme.Fonts.baseFont(11, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, Assets.Texts.get("lecturer.topicsHint"), listX + 14, top + height - 10, listW - 28,
                    ltr);

            // The chosen topic: its band, its most missed questions, by level and week by week.
            double x = ltr ? listW + 14 : 0;
            double boxW = w - listW - 14;
            LecturerReport.Count of = topics.get(topic);
            double band = ReportParts.box(g2, x, top, boxW, height, Assets.Texts.topic(topic), new Color(0xF472B6),
                    new Color(0xDB2777), new Color(0xDB2777), ltr);
            String sub = Assets.Texts.get("lecturer.topicBand", of.answers(), of.percentWrong());
            g2.setFont(Theme.Fonts.baseFont(13, true));
            g2.setColor(Color.WHITE);
            String bandTitle = Assets.Texts.topic(topic).toUpperCase(Locale.ROOT);
            int titleW = g2.getFontMetrics(Theme.Fonts.comicFont(18f, bandTitle).deriveFont(Font.ITALIC))
                    .stringWidth(bandTitle);
            int subW = g2.getFontMetrics().stringWidth(sub);
            g2.drawString(sub, (float) (ltr ? x + 14 + titleW + 12 : x + boxW - 14 - titleW - 12 - subW),
                    (float) (top + band / 2 + 5));
            double sideW = Math.max(230, boxW * 0.36);
            double mainX = ltr ? x + 14 : x + sideW + 22;
            double mainW = boxW - sideW - 36;
            double sideX = ltr ? x + boxW - sideW - 12 : x + 12;
            double innerTop = top + band + 12;
            // The font is chosen for the words of the heading, so their letters exist in it in every language.
            g2.setFont(Theme.Fonts.comicFont(16f, Assets.Texts.get("lecturer.missed")).deriveFont(Font.ITALIC));
            g2.setColor(Popups.Question.letters());
            ReportParts.text(g2, Assets.Texts.get("lecturer.missed").toUpperCase(Locale.ROOT), mainX, innerTop + 14,
                    mainW, ltr);
            List<LecturerReport.Missed> missed = report.mostMissed(topic);
            double my = innerTop + 26;
            if (missed.isEmpty()) {
                g2.setFont(Theme.Fonts.baseFont(13, true));
                g2.setColor(Theme.textMuted());
                ReportParts.text(g2, Assets.Texts.get("lecturer.noMissed"), mainX, my + 18, mainW, ltr);
            }
            double each = Math.min(62, (top + height - 10 - my) / Math.max(1, LecturerReport.MOST_MISSED));
            for (LecturerReport.Missed item : missed) {
                Question shown = Assets.Texts.question(item.question());
                String share = item.count().percentWrong() + "%";
                g2.setFont(Theme.Fonts.comicFont(20f, share).deriveFont(Font.ITALIC));
                g2.setColor(ReportParts.colorOfWrong(item.count().percentWrong()).darker());
                FontMetrics pm = g2.getFontMetrics();
                g2.drawString(share, (float) (ltr ? mainX : mainX + mainW - pm.stringWidth(share)), (float) (my + 18));
                double textX = ltr ? mainX + 56 : mainX;
                double textW = mainW - 56;
                g2.setFont(Theme.Fonts.baseFont(13, true));
                g2.setColor(Popups.Question.letters());
                FontMetrics fm = g2.getFontMetrics();
                List<String> lines = ReportParts.wrap(fm, shown.text(), textW, each > 54 ? 2 : 1);
                double ly = my + 14;
                for (String line : lines) {
                    ReportParts.text(g2, line, textX, ly, textW, ltr);
                    ly += fm.getHeight();
                }
                if (item.mistake() >= 0) {
                    g2.setFont(Theme.Fonts.baseFont(11, true));
                    g2.setColor(Theme.textMuted());
                    ReportParts.text(g2, Assets.Texts.get("lecturer.mistake", shown.answers().get(item.mistake()),
                            item.mistakeTimes()), textX, ly - 2, textW, ltr);
                }
                g2.setColor(Keys.dark() ? new Color(0x3A3A5E) : new Color(0xE5E7EB));
                g2.fill(new Rectangle2D.Double(mainX, my + each - 5, mainW, 1.5));
                my += each;
            }
            // Right answers by level.
            double levelH = Math.min(132, (height - band - 36) * 0.5);
            ReportParts.box(g2, sideX, innerTop, sideW, levelH, null, null, null, null, ltr);
            g2.setColor(new Color(0x2563EB));
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new RoundRectangle2D.Double(sideX, innerTop, sideW, levelH, 12, 12));
            // The font is chosen for the words of the heading, so their letters exist in it in every language.
            g2.setFont(Theme.Fonts.comicFont(15f, Assets.Texts.get("lecturer.byLevel")).deriveFont(Font.ITALIC));
            g2.setColor(Keys.dark() ? new Color(0x93C5FD) : new Color(0x2563EB));
            ReportParts.text(g2, Assets.Texts.get("lecturer.byLevel").toUpperCase(Locale.ROOT), sideX + 12,
                    innerTop + 20, sideW - 24, ltr);
            paintLevels(g2, sideX + 12, innerTop + 28, sideW - 24, levelH - 36, report.byLevel(topic), ltr, false);
            // Week by week.
            double weekTop = innerTop + levelH + 12;
            double weekH = top + height - 12 - weekTop;
            ReportParts.box(g2, sideX, weekTop, sideW, weekH, null, null, null, null, ltr);
            g2.setColor(new Color(0x7C3AED));
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new RoundRectangle2D.Double(sideX, weekTop, sideW, weekH, 12, 12));
            // The font is chosen for the words of the heading, so their letters exist in it in every language.
            g2.setFont(Theme.Fonts.comicFont(15f, Assets.Texts.get("lecturer.weekByWeek"))
                    .deriveFont(Font.ITALIC));
            g2.setColor(Keys.dark() ? new Color(0xC4B5FD) : new Color(0x7C3AED));
            ReportParts.text(g2, Assets.Texts.get("lecturer.weekByWeek").toUpperCase(Locale.ROOT), sideX + 12,
                    weekTop + 20, sideW - 24, ltr);
            List<LecturerReport.Count> weeks = report.weekByWeek(topic, LecturerReport.TOPIC_WEEKS);
            double barsTop = weekTop + 30;
            double barsH = Math.max(20, weekH - 30 - 34);
            double slot = (sideW - 24) / weeks.size();
            for (int i = 0; i < weeks.size(); i++) {
                int at = ltr ? i : weeks.size() - 1 - i;
                double bh = Math.max(6, barsH * weeks.get(i).percentRight() / 100.0);
                RoundRectangle2D bar = new RoundRectangle2D.Double(sideX + 12 + at * slot + 4, barsTop + barsH - bh,
                        slot - 8, bh, 6, 6);
                g2.setColor(weeks.get(i).answers() == 0 ? new Color(0xEDE9FE) : new Color(0xA78BFA));
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(bar);
                g2.setFont(Theme.Fonts.baseFont(10, true));
                g2.setColor(Popups.Question.letters());
                String label = Assets.Texts.get("lecturer.week", i + 1);
                g2.drawString(label, (float) (sideX + 12 + at * slot + slot / 2 - g2.getFontMetrics().stringWidth(label)
                        / 2.0), (float) (barsTop + barsH + 12));
            }
            g2.setFont(Theme.Fonts.baseFont(11, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, weekLine(weeks, "lecturer.weekLine"), sideX + 12, weekTop + weekH - 8, sideW - 24, ltr);
        }

        /**
         * @return the sentence under the weeks: from the share of the first week with answers to that of the last
         */
        private String weekLine(List<LecturerReport.Count> weeks, String key) {
            List<LecturerReport.Count> answered = weeks.stream().filter(c -> c.answers() > 0).toList();
            if (answered.size() < 2) {
                return Assets.Texts.get("lecturer.weekTooFew");
            }
            return Assets.Texts.get(key, answered.get(0).percentRight(),
                    answered.get(answered.size() - 1).percentRight(), weeks.size());
        }

        private void paintLevels(Graphics2D g2, double x, double y, double w, double h,
                                 Map<Game.Level, LecturerReport.Count> levels, boolean ltr, boolean twoColors) {
            double row = h / levels.size();
            int i = 0;
            for (Map.Entry<Game.Level, LecturerReport.Count> level : levels.entrySet()) {
                double cy = y + row * i + row / 2;
                LecturerReport.Count count = level.getValue();
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Popups.Question.letters());
                String name = Assets.Texts.level(level.getKey());
                g2.drawString(name, (float) (ltr ? x : x + w - fm.stringWidth(name)),
                        (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
                String share = count.answers() == 0 ? Assets.Texts.get("lecturer.none") : count.percentRight() + "%";
                g2.setFont(Theme.Fonts.comicFont(16f, share).deriveFont(Font.ITALIC));
                FontMetrics pm = g2.getFontMetrics();
                g2.drawString(share, (float) (ltr ? x + w - pm.stringWidth(share) : x),
                        (float) (cy + (pm.getAscent() - pm.getDescent()) / 2.0));
                double barX = ltr ? x + 72 : x + 50;
                double barW = w - 72 - 50;
                Color fill = twoColors ? ReportParts.GREEN : ReportParts.colorOfWrong(count.percentWrong());
                Color rest = twoColors && count.answers() > 0 ? new Color(0xF87171) : new Color(0xEDE9FE);
                ReportParts.bar(g2, barX, cy - 7, barW, 14, count.percentRight() / 100.0, fill, rest, ltr);
                i++;
            }
        }

        // -------------------------------------------------------------- page 2

        private void paintClass(Graphics2D g2, double w, double h, double top, boolean ltr) {
            double height = h - top - 6;
            double gap = 14;
            double firstW = (w - 2 * gap) * 0.36;
            double secondW = (w - 2 * gap) * 0.36;
            double thirdW = w - 2 * gap - firstW - secondW;
            double firstX = ltr ? 0 : w - firstW;
            double secondX = ltr ? firstW + gap : w - firstW - gap - secondW;
            double thirdX = ltr ? firstW + secondW + 2 * gap : 0;

            // Right answers week by week: a line over a light field.
            double band = ReportParts.box(g2, firstX, top, firstW, height, Assets.Texts.get("lecturer.classWeeks"),
                    new Color(0xA78BFA), new Color(0x7C3AED), new Color(0x7C3AED), ltr);
            List<LecturerReport.Count> weeks = report.weekByWeek(null, LecturerReport.CLASS_WEEKS);
            double cx = firstX + 44;
            double cw = firstW - 64;
            double cTop = top + band + 18;
            double ch = Math.max(60, height - band - 18 - 62);
            g2.setFont(Theme.Fonts.baseFont(10, true));
            for (int mark = 25; mark <= 100; mark += 25) {
                double my = cTop + ch - ch * mark / 100.0;
                g2.setColor(Keys.dark() ? new Color(0x3A3A5E) : new Color(0xE5E7EB));
                g2.fill(new Rectangle2D.Double(cx, my, cw, 1.2));
                g2.setColor(Theme.textMuted());
                g2.drawString(Integer.toString(mark), (float) (cx - 26), (float) (my + 4));
            }
            Path2D line = new Path2D.Double();
            Path2D field = new Path2D.Double();
            double[] px = new double[weeks.size()];
            double[] py = new double[weeks.size()];
            for (int i = 0; i < weeks.size(); i++) {
                int at = ltr ? i : weeks.size() - 1 - i;
                px[i] = cx + cw * at / (weeks.size() - 1.0);
                py[i] = cTop + ch - ch * weeks.get(i).percentRight() / 100.0;
            }
            int[] order = new int[weeks.size()];
            for (int i = 0; i < order.length; i++) {
                order[i] = ltr ? i : order.length - 1 - i;
            }
            field.moveTo(px[order[0]], cTop + ch);
            for (int k = 0; k < order.length; k++) {
                int i = order[k];
                if (k == 0) {
                    line.moveTo(px[i], py[i]);
                } else {
                    line.lineTo(px[i], py[i]);
                }
                field.lineTo(px[i], py[i]);
            }
            field.lineTo(px[order[order.length - 1]], cTop + ch);
            field.closePath();
            g2.setColor(new Color(167, 139, 250, 70));
            g2.fill(field);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(line);
            g2.setColor(new Color(0x8B5CF6));
            g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(line);
            for (int i = 0; i < weeks.size(); i++) {
                Ellipse2D dot = new Ellipse2D.Double(px[i] - 5, py[i] - 5, 10, 10);
                g2.setColor(Color.WHITE);
                g2.fill(dot);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(dot);
                g2.setFont(Theme.Fonts.baseFont(10, true));
                g2.setColor(Popups.Question.letters());
                String label = Assets.Texts.get("lecturer.week", i + 1);
                g2.drawString(label, (float) (px[i] - g2.getFontMetrics().stringWidth(label) / 2.0),
                        (float) (cTop + ch + 16));
            }
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, weekLine(weeks, "lecturer.classLine"), firstX + 14, top + height - 12, firstW - 28,
                    ltr);

            // The answers of every topic, the most asked first.
            band = ReportParts.box(g2, secondX, top, secondW, height, Assets.Texts.get("lecturer.topicAnswers"),
                    new Color(0xF472B6), new Color(0xDB2777), new Color(0xDB2777), ltr);
            Map<Question.Topic, LecturerReport.Count> topics = report.byTopic();
            List<Question.Topic> asked = report.mostAskedFirst();
            int most = Math.max(1, topics.get(asked.get(0)).answers());
            double bTop = top + band + 26;
            double bh = Math.max(60, height - band - 26 - 62);
            double slot = (secondW - 28) / asked.size();
            for (int i = 0; i < asked.size(); i++) {
                int at = ltr ? i : asked.size() - 1 - i;
                int answers = topics.get(asked.get(i)).answers();
                double barH = Math.max(4, bh * answers / most);
                RoundRectangle2D bar = new RoundRectangle2D.Double(secondX + 14 + at * slot + 4, bTop + bh - barH,
                        slot - 8, barH, 6, 6);
                g2.setColor(new Color(0xF9A8D4));
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(bar);
                String number = Integer.toString(answers);
                g2.setFont(Theme.Fonts.comicFont(14f, number).deriveFont(Font.ITALIC));
                g2.setColor(Popups.Question.letters());
                double mid = secondX + 14 + at * slot + slot / 2;
                g2.drawString(number, (float) (mid - g2.getFontMetrics().stringWidth(number) / 2.0),
                        (float) (bTop + bh - barH - 5));
                g2.setFont(Theme.Fonts.baseFont(10, true));
                String name = Assets.Texts.get("topic.short." + asked.get(i).name());
                g2.drawString(name, (float) (mid - g2.getFontMetrics().stringWidth(name) / 2.0),
                        (float) (bTop + bh + 14));
            }
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, Assets.Texts.get("lecturer.topicAnswersLine"), secondX + 14, top + height - 12,
                    secondW - 28, ltr);

            // How the players did, and the right answers at each level.
            double playersH = (height - gap) * 0.5;
            band = ReportParts.box(g2, thirdX, top, thirdW, playersH, Assets.Texts.get("lecturer.players"),
                    new Color(0x38BDF8), new Color(0x2563EB), new Color(0x0E7490), ltr);
            int[] groups = report.playersByShare();
            Color[] fills = {new Color(0xF87171), new Color(0xFBBF24), new Color(0x86EFAC), new Color(0x22C55E)};
            int tallest = Math.max(1, Math.max(Math.max(groups[0], groups[1]), Math.max(groups[2], groups[3])));
            double gTop = top + band + 26;
            double gh = Math.max(30, playersH - band - 26 - 30);
            double gSlot = (thirdW - 28) / 4;
            for (int i = 0; i < 4; i++) {
                int at = ltr ? i : 3 - i;
                double barH = Math.max(4, gh * groups[i] / tallest);
                RoundRectangle2D bar = new RoundRectangle2D.Double(thirdX + 14 + at * gSlot + 6, gTop + gh - barH,
                        gSlot - 12, barH, 6, 6);
                g2.setColor(fills[i]);
                g2.fill(bar);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(bar);
                String number = Integer.toString(groups[i]);
                g2.setFont(Theme.Fonts.comicFont(14f, number).deriveFont(Font.ITALIC));
                g2.setColor(Popups.Question.letters());
                double mid = thirdX + 14 + at * gSlot + gSlot / 2;
                g2.drawString(number, (float) (mid - g2.getFontMetrics().stringWidth(number) / 2.0),
                        (float) (gTop + gh - barH - 5));
                g2.setFont(Theme.Fonts.baseFont(10, true));
                String label = Assets.Texts.get("lecturer.group", i * 25, (i + 1) * 25);
                g2.drawString(label, (float) (mid - g2.getFontMetrics().stringWidth(label) / 2.0),
                        (float) (gTop + gh + 14));
            }
            double levelTop = top + playersH + gap;
            double levelH = height - playersH - gap;
            band = ReportParts.box(g2, thirdX, levelTop, thirdW, levelH, Assets.Texts.get("lecturer.byLevelTitle"),
                    new Color(0x34D399), new Color(0x0F766E), new Color(0x16A34A), ltr);
            paintLevels(g2, thirdX + 14, levelTop + band + 8, thirdW - 28, Math.max(40, levelH - band - 36),
                    report.byLevel(null), ltr, true);
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            ReportParts.text(g2, Assets.Texts.get("lecturer.byLevelLine"), thirdX + 14, levelTop + levelH - 10,
                    thirdW - 28, ltr);
        }
    }
}
