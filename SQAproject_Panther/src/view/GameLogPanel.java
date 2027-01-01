package view;

import model.Game;
import model.GameRecord;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The game log: one game, move by move. On top the players with VS between them and the tags of the game (its
 * level, how long it took, its day and who won); under them the lines of the log, seven on a page: the moment in
 * the game, the panther of the player, what kind of line it is, and the line in words. It opens from the Game
 * history and, for the admin, from a report or a case of the checker.
 */
public final class GameLogPanel extends Widgets.Background {

    /**
     * Receives what is pressed on the page.
     */
    public interface Listener {

        /** Back was pressed. */
        void gameLogClosed();
    }

    /** How many lines one page shows. */
    static final int LINES_ON_PAGE = 7;
    private static final Color INK = new Color(0x1B1640);
    private static final Color LEVEL_TAG = new Color(0xFDE047);
    private static final Color TIME_TAG = new Color(0x67E8F9);
    private static final Color DAY_TAG = new Color(0xC4B5FD);
    private static final Color WON_TAG = new Color(0x86EFAC);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JPanel rows = PlayerParts.column();
    private GameRecord shown;
    private Listener listener;

    /**
     * Builds the page; {@link #show} fills it.
     */
    public GameLogPanel() {
        super(new GridBagLayout());
        pager.setOnTurn(this::showPage);
        back.addActionListener(e -> {
            if (listener != null) {
                listener.gameLogClosed();
            }
        });
    }

    /**
     * @param listener receives what is pressed here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the log of a game.
     *
     * @param record the log
     */
    public void show(GameRecord record) {
        shown = record;
        JPanel all = new JPanel(new BorderLayout(0, 12));
        all.setOpaque(false);
        all.add(head(record), BorderLayout.NORTH);
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("gamelog.band"), Theme.Brand.PURPLE,
                Theme.Brand.BLUE);
        JPanel body = PlayerParts.column();
        body.setBorder(BorderFactory.createEmptyBorder(4, 8, 0, 8));
        rows.setAlignmentX(0f);
        body.add(rows);
        body.add(Box.createVerticalGlue());
        body.add(Box.createVerticalStrut(8));
        body.add(PlayerParts.leading(PlayerParts.line(FlowLayout.CENTER, 0, pager)));
        box.add(body, BorderLayout.CENTER);
        all.add(box, BorderLayout.CENTER);
        // Room between the ribbon of the page and the card of the players.
        all.setBorder(BorderFactory.createEmptyBorder(PlayerParts.UNDER_RIBBON, 0, 0, 0));
        all.setPreferredSize(new Dimension(1040, 520));
        PlayerParts.page(this, back, Assets.Texts.get("gamelog.title"), all);
        pager.setPages(Math.max(1, (record.lines().size() + LINES_ON_PAGE - 1) / LINES_ON_PAGE));
        pager.toFirst();
        showPage();
        revalidate();
        repaint();
    }

    /**
     * The players with VS between them, and under them the tags of the game.
     */
    private static JComponent head(GameRecord record) {
        GameRecord.Head head = record.head();
        PlayerParts.SoftBox top = new PlayerParts.SoftBox(null, Theme.Brand.PURPLE, false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBorder(BorderFactory.createEmptyBorder(8, 14, 10, 14));
        List<JComponent> parts = new ArrayList<>();
        boolean two = head.names().size() == 2;
        for (int i = 0; i < head.names().size(); i++) {
            Color color = new Color(head.colors().get(i));
            JComponent panther = new PlayerParts.Avatar(color, two ? 46 : 36, i == record.winner().orElse(-1));
            JLabel name = PlayerParts.comic(head.names().get(i), two ? 30f : 22f, color);
            if (i > 0) {
                parts.add(new Decor.ComicTitle(Assets.Texts.get("localCup.vs"), two ? 34f : 22f));
            }
            // The panther stands at the outer side of its name.
            if (i == 0 || !two) {
                parts.add(panther);
                parts.add(name);
            } else {
                parts.add(name);
                parts.add(panther);
            }
        }
        top.add(PlayerParts.centered(PlayerParts.line(FlowLayout.CENTER, 14, parts.toArray(new JComponent[0]))));
        top.add(Box.createVerticalStrut(8));
        List<JComponent> tags = new ArrayList<>();
        tags.add(PlayerParts.tag(Assets.Texts.get("gamelog.levelGame", Assets.Texts.level(head.level()))
                .toUpperCase(Locale.ROOT), LEVEL_TAG));
        JLabel time = PlayerParts.tag(Assets.Texts.get("gamelog.minutes", Math.max(1, record.length().toMinutes()))
                .toUpperCase(Locale.ROOT), TIME_TAG);
        time.setIcon(new ClockIcon());
        time.setIconTextGap(3);
        tags.add(time);
        tags.add(PlayerParts.tag(DateTimeFormatter.ofPattern("dd/MM/yyyy").format(
                Instant.ofEpochMilli(head.started()).atZone(ZoneId.systemDefault())), DAY_TAG));
        record.winner().ifPresent(winner -> {
            JLabel won = PlayerParts.tag(Assets.Texts.get("gamelog.won", head.names().get(winner))
                    .toUpperCase(Locale.ROOT), WON_TAG);
            won.setIcon(Theme.iconOf("icon_ranking", 16));
            tags.add(won);
        });
        top.add(PlayerParts.centered(PlayerParts.line(FlowLayout.CENTER, 10, tags.toArray(new JComponent[0]))));
        return top;
    }

    private void showPage() {
        rows.removeAll();
        if (shown == null) {
            return;
        }
        List<GameRecord.Line> lines = shown.lines();
        if (lines.isEmpty()) {
            rows.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get("gamelog.none"))));
        }
        int first = pager.page() * LINES_ON_PAGE;
        for (int i = first; i < Math.min(lines.size(), first + LINES_ON_PAGE); i++) {
            rows.add(PlayerParts.leading(row(shown.head(), lines.get(i))));
            if (i < Math.min(lines.size(), first + LINES_ON_PAGE) - 1) {
                JPanel rule = new JPanel();
                rule.setBackground(Theme.alpha(Theme.text(), 0.11));
                rule.setPreferredSize(new Dimension(10, 1));
                rule.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
                rule.setAlignmentX(0f);
                rows.add(rule);
            }
        }
        Assets.Texts.applyOrientation(rows);
        rows.revalidate();
        rows.repaint();
    }

    /**
     * One line: the moment in grey fixed-width digits, the panther of the player, the kind as a tag, the words bold.
     */
    private static JComponent row(GameRecord.Head head, GameRecord.Line line) {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(7, 4, 7, 4));
        long seconds = line.millis() / 1000;
        JLabel time = new JLabel(String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
        time.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
        time.setForeground(Theme.textMuted());
        JLabel kind = PlayerParts.tag(Assets.Texts.get("gamelog.tag." + line.kind().name()).toUpperCase(Locale.ROOT),
                tagColor(line.kind()));
        kind.setHorizontalAlignment(SwingConstants.CENTER);
        kind.setPreferredSize(new Dimension(Math.max(96, kind.getPreferredSize().width), 22));
        JPanel start = PlayerParts.line(FlowLayout.LEADING, 12, time,
                new PlayerParts.Avatar(new Color(head.colors().get(line.player())), 28, false), kind);
        JPanel hold = new JPanel(new GridBagLayout());
        hold.setOpaque(false);
        hold.add(start);
        row.add(hold, BorderLayout.LINE_START);
        row.add(PlayerParts.label(words(head, line), 14.5f, true, Theme.text()), BorderLayout.CENTER);
        return row;
    }

    private static Color tagColor(GameRecord.Kind kind) {
        return switch (kind) {
            case OUT -> new Color(0x86EFAC);
            case QUESTION -> new Color(0xFDE047);
            case CHOMP -> new Color(0xFDA4AF);
            case SURPRISE -> new Color(0xF9A8D4);
            case ROLL -> new Color(0x93C5FD);
            case HOME -> new Color(0xFDBA74);
            case WIN -> new Color(0xFCD34D);
            case NO_MOVE, THREE_SIXES, LOST_TURN -> new Color(0xCBD5E1);
        };
    }

    /**
     * @param head the game
     * @param line a line of its log
     * @return the line in words, in the language of the game
     */
    static String words(GameRecord.Head head, GameRecord.Line line) {
        String name = head.names().get(line.player());
        return switch (line.kind()) {
            case ROLL -> line.second() > 1
                    ? Assets.Texts.get("gamelog.line.ROLL_BOOST", name, line.first(), line.second(),
                    line.first() * line.second())
                    : Assets.Texts.get("gamelog.line.ROLL", name, line.first(), line.first());
            case OUT -> Assets.Texts.get("gamelog.line.OUT", name, line.first());
            case CHOMP -> Assets.Texts.get("gamelog.line.CHOMP", name, line.first() >= 0
                    && line.first() < head.names().size() ? head.names().get(line.first()) : "?");
            case HOME -> Assets.Texts.get("gamelog.line.HOME", name, line.first());
            case NO_MOVE -> Assets.Texts.get("gamelog.line.NO_MOVE", name, line.first());
            case THREE_SIXES -> Assets.Texts.get("gamelog.line.THREE_SIXES", name);
            case LOST_TURN -> Assets.Texts.get("gamelog.line.LOST_TURN", name);
            case QUESTION -> Assets.Texts.get(line.first() == 1 ? "gamelog.line.QUESTION_RIGHT"
                    : "gamelog.line.QUESTION_WRONG", name, Assets.Texts.level(Game.Level.values()[Math.max(0,
                    Math.min(Game.Level.values().length - 1, line.second()))]));
            case SURPRISE -> Assets.Texts.get("gamelog.line.SURPRISE", name);
            case WIN -> Assets.Texts.get("gamelog.line.WIN", name);
        };
    }

    /**
     * @return the lines of the page that shows, in words
     */
    List<String> shownLines() {
        List<String> lines = new ArrayList<>();
        if (shown != null) {
            int first = pager.page() * LINES_ON_PAGE;
            for (int i = first; i < Math.min(shown.lines().size(), first + LINES_ON_PAGE); i++) {
                lines.add(words(shown.head(), shown.lines().get(i)));
            }
        }
        return lines;
    }

    /** A small clock, for the tag that says how long the game took. */
    private static final class ClockIcon implements Icon {

        @Override
        public int getIconWidth() {
            return 13;
        }

        @Override
        public int getIconHeight() {
            return 13;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Ellipse2D.Double(1.3, 1.3, 10.4, 10.4));
            g2.draw(new Line2D.Double(6.5, 6.5, 6.5, 3.4));
            g2.draw(new Line2D.Double(6.5, 6.5, 8.8, 7.8));
            g2.dispose();
        }
    }
}
