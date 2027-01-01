package view;

import model.PlayerAccounts;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Player management, for the admin: every profile of the server. On the left the list, five on a page, with a
 * search by name and four choices (all, online, reported, banned); each player shows the level, the games, the
 * reports and where the player is now or until when the player is banned. Open puts a player on the card at the
 * right: six numbers, the reports and bans about the player, and the keys of the admin: ban or change the ban, lift
 * the ban, see the games, and a new password for a player who forgot theirs. A player has one ban at a time.
 */
public final class PlayersPanel extends Widgets.Background {

    /**
     * Receives what is pressed on the page.
     */
    public interface Listener {

        /** Back was pressed. */
        void playersClosed();

        /**
         * Open was pressed on a player: the card needs the reports and games of that player.
         *
         * @param name the name of the profile
         */
        void playerOpened(String name);

        /**
         * A ban was chosen for a player; it takes the place of a ban that runs.
         *
         * @param name the name of the profile
         * @param days how many days, 0 for a ban without an end
         */
        void playerBanned(String name, int days);

        /**
         * Lift the ban was pressed.
         *
         * @param name the name of the profile
         */
        void playerBanLifted(String name);
    }

    /**
     * A player of the list.
     *
     * @param name        the name of the profile
     * @param color       the color of its panther, as RGB
     * @param level       its level
     * @param games       how many games it played
     * @param wins        how many of them it won
     * @param coins       its coins
     * @param joined      the day it was made, as day/month/year
     * @param presence    where the player is now
     * @param reports     how many reports of players are about it
     * @param left        how many games it left before they were over
     * @param bannedUntil the end of its ban in milliseconds since 1970, 0 for a ban without an end, -1 for no ban
     */
    public record Row(String name, int color, int level, int games, int wins, int coins, String joined,
                      PlayerAccounts.Presence presence, int reports, int left, long bannedUntil) {

        /** @return {@code true} while a ban runs. */
        public boolean isBanned() {
            return bannedUntil >= 0;
        }
    }

    /**
     * A line of the reports and bans of a player.
     *
     * @param day   its day, as day/month
     * @param words what happened
     * @param ban   {@code true} for a ban, shown in red
     */
    public record Past(String day, String words, boolean ban) {
    }

    /**
     * A game of a player, for See the games.
     *
     * @param day   its day, as day/month/year
     * @param words the level, the place and the players in words
     */
    public record Played(String day, String words) {
    }

    /**
     * @param each a report or a case about a player
     * @return its line for the reports and bans of the player
     */
    public static Past past(model.Moderation.Case each) {
        String day = SHORT_DAY.format(Instant.ofEpochMilli(each.time()).atZone(ZoneId.systemDefault()));
        if (each.kind() == model.Moderation.Kind.PLAYER) {
            return new Past(day, Assets.Texts.get("players.pastReport", Assets.Texts.get("report.reason."
                    + each.reason().name()), each.from().isEmpty() ? Assets.Texts.get("inbox.guest") : each.from()),
                    false);
        }
        return new Past(day, Assets.Texts.get("players.pastChecker", AdminInboxPanel.what(each)), false);
    }

    /**
     * @param since when a ban started, in milliseconds since 1970
     * @param until when it ends, 0 for a ban without an end
     * @param by    who banned: admin, checker or leaving
     * @return the line of the ban for the reports and bans of the player
     */
    public static Past pastBan(long since, long until, String by) {
        String day = SHORT_DAY.format(Instant.ofEpochMilli(since).atZone(ZoneId.systemDefault()));
        String who = Assets.Texts.get("players.banBy." + ("checker".equals(by) || "leaving".equals(by) ? by
                : "admin"));
        return new Past(day, until == 0 ? Assets.Texts.get("players.pastBanForever", who)
                : Assets.Texts.get("players.pastBan", who, SHORT_DAY.format(Instant.ofEpochMilli(until)
                .atZone(ZoneId.systemDefault()))), true);
    }

    /**
     * @param day          the day of a game, as year-month-day
     * @param level        its level
     * @param place        the place of the player in it
     * @param players      how many players it had
     * @param withComputer {@code true} if computer opponents played
     * @return its line for See the games
     */
    public static Played played(String day, model.Game.Level level, int place, int players, boolean withComputer) {
        String shown = day;
        try {
            shown = DateTimeFormatter.ofPattern("dd/MM/yyyy").format(java.time.LocalDate.parse(day));
        } catch (RuntimeException ex) {
            // The day stays as the server wrote it.
        }
        return new Played(shown, Assets.Texts.get(withComputer ? "players.gameLineComputer" : "players.gameLine",
                Assets.Texts.level(level), place, players));
    }

    /** How many players one page of the list shows. */
    static final int ON_PAGE = 5;
    /** How many lines of reports and bans the card shows. */
    static final int PAST_SHOWN = 3;
    private static final Color LILAC = new Color(0xC4B5FD);
    private static final Color LILAC_SIDE = new Color(0x6D28D9);
    private static final Color RED = new Color(0xFF4D6D);
    private static final Color RED_SOFT = new Color(0xFF6B81);
    private static final Color GREEN = new Color(0x34D399);
    private static final Color SKY = new Color(0x38BDF8);
    private static final Color ORANGE = new Color(0xF97316);
    private static final Color GREY = new Color(0x94A3B8);
    private static final Color PINK_END = new Color(0xFF8FC8);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("dd/MM");

    /** The choices over the list. */
    private enum Choice {
        ALL, ONLINE, REPORTED, BANNED
    }

    /** The order of the list: by name, the highest level first, the most games first, the most reports first. */
    private enum Order {
        NAME, LEVEL, GAMES, REPORTS
    }

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.TextField search = new Widgets.TextField(16, Assets.Texts.get("players.search"));
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JPanel rows = PlayerParts.column();
    private final JPanel card = new JPanel(new BorderLayout());
    private final List<Keys.Chip> chips = new ArrayList<>();
    private Choice choice = Choice.ALL;
    private Order order = Order.NAME;
    /** The Filter key, the same key as in the Panther Shop: what to show (as the chips beside it) and the order. */
    private final FilterKey filter = new FilterKey(Assets.Texts.get("shop.filter"), "playersFilter", List.of(
            new FilterKey.Part(Assets.Texts.get("shop.filter.show"),
                    java.util.Arrays.stream(Choice.values()).map(each -> "playersShow " + each.name()).toList(),
                    java.util.Arrays.stream(Choice.values())
                            .map(each -> Assets.Texts.get("players.choice." + each.name())).toList(),
                    () -> shownChoice().ordinal(), place -> choose(Choice.values()[place]))));
    /** The Order key beside the Filter key: its own list, with the ways the players can be put in order. */
    private final FilterKey orderKey = new FilterKey(Assets.Texts.get("shop.filter.order"), "playersOrder", List.of(
            new FilterKey.Part(Assets.Texts.get("shop.filter.order"),
                    java.util.Arrays.stream(Order.values()).map(each -> "playersOrder " + each.name()).toList(),
                    java.util.Arrays.stream(Order.values())
                            .map(each -> Assets.Texts.get("players.order." + each.name())).toList(),
                    () -> shownOrder().ordinal(), place -> {
                        order = Order.values()[place];
                        pager.toFirst();
                        fill();
                    })), true);
    private List<Row> all = List.of();
    private String opened = "";
    private List<Past> past = List.of();
    private List<Played> played = List.of();
    private Listener listener;

    /**
     * Builds the page; {@link #show} fills it.
     */
    public PlayersPanel() {
        super(new GridBagLayout());
        JPanel both = new JPanel(new BorderLayout(16, 0));
        both.setOpaque(false);
        PlayerParts.BandBox list = new PlayerParts.BandBox(Assets.Texts.get("players.band"), Theme.Brand.PURPLE,
                Theme.Brand.BLUE);
        JPanel body = PlayerParts.column();
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        search.setName("playersSearch");
        // The search field and, right after it, the Filter key, as in the Panther Shop.
        JPanel find = new JPanel(new BorderLayout(8, 0));
        find.setOpaque(false);
        find.add(Keys.raised(search, LILAC), BorderLayout.CENTER);
        // The two keys have a color each and stand a little lower, on the line of the faces of the chips.
        filter.setFace(new Color(0x7DD3FC));
        orderKey.setFace(new Color(0xF9A8D4));
        JPanel twoKeys = PlayerParts.line(FlowLayout.CENTER, 6, filter, orderKey);
        twoKeys.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        find.add(twoKeys, BorderLayout.LINE_END);
        // The search field takes the room the chips leave, so the four chips are whole in every language.
        top.add(find, BorderLayout.CENTER);
        ButtonGroup one = new ButtonGroup();
        List<JComponent> keys = new ArrayList<>();
        for (Choice each : Choice.values()) {
            Keys.Chip chip = new Keys.Chip(Assets.Texts.get("players.choice." + each.name()), LILAC, LILAC_SIDE);
            chip.setName("players" + each.name());
            chip.setSelected(each == Choice.ALL);
            chip.addActionListener(e -> choose(each));
            one.add(chip);
            chips.add(chip);
            keys.add(chip);
        }
        top.add(PlayerParts.line(FlowLayout.TRAILING, 8, keys.toArray(new JComponent[0])), BorderLayout.LINE_END);
        // The Filter and Order keys are as high as the faces of the chips beside them and stand on their line.
        int face = chips.get(0).getPreferredSize().height - Keys.DEPTH;
        filter.setPreferredSize(new Dimension(filter.getPreferredSize().width, face));
        orderKey.setPreferredSize(new Dimension(orderKey.getPreferredSize().width, face));
        top.setAlignmentX(0f);
        top.setMaximumSize(new Dimension(Integer.MAX_VALUE, top.getPreferredSize().height));
        body.add(Box.createVerticalStrut(4));
        body.add(top);
        body.add(Box.createVerticalStrut(10));
        rows.setAlignmentX(0f);
        body.add(rows);
        body.add(Box.createVerticalGlue());
        body.add(PlayerParts.leading(PlayerParts.line(FlowLayout.CENTER, 0, pager)));
        list.add(body, BorderLayout.CENTER);
        both.add(list, BorderLayout.CENTER);
        card.setOpaque(false);
        card.setPreferredSize(new Dimension(400, 520));
        both.add(card, BorderLayout.LINE_END);
        both.setBorder(BorderFactory.createEmptyBorder(PlayerParts.UNDER_RIBBON, 0, 0, 0));
        both.setPreferredSize(new Dimension(1240, 530));
        // The ribbon of the group says Player management and the box under the heading says Players, so the heading
        // has a name of its own, between a blue and a pink panther.
        PlayerParts.tabbedPage(this, back, ScreenTabs.Tab.PLAYERS, ScreenTabs.middleHeading(
                ScreenTabs.picture("images/panthers/avatar_blue.png", 56, false), Assets.Texts.get("players.hub"),
                ScreenTabs.picture("images/panthers/avatar_pink.png", 56, true),
                Assets.Texts.get("players.hubLine")), both);
        pager.setOnTurn(this::fill);
        back.addActionListener(e -> tell(Listener::playersClosed));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                searched();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                searched();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                searched();
            }
        });
        showCard();
    }

    private void searched() {
        pager.toFirst();
        fill();
    }

    /**
     * Shows only the players of one choice; the chip of that choice is the pressed one, whichever of the two ways
     * (a chip, or the list of the Filter key) it was chosen by.
     */
    private void choose(Choice wanted) {
        choice = wanted;
        chips.get(wanted.ordinal()).setSelected(true);
        pager.toFirst();
        fill();
    }

    private Choice shownChoice() {
        return choice;
    }

    /**
     * @return the Order key of the page
     */
    FilterKey orderKey() {
        return orderKey;
    }

    /**
     * @return the Filter key of the page
     */
    FilterKey filterKey() {
        return filter;
    }

    private Order shownOrder() {
        return order;
    }

    /**
     * @param listener receives what is pressed here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the players. The player on the card stays there if the list still has that player.
     *
     * @param players every profile, by name
     */
    public void show(List<Row> players) {
        all = List.copyOf(players);
        if (find(opened).isEmpty()) {
            opened = "";
            past = List.of();
            played = List.of();
        }
        fill();
        showCard();
    }

    /**
     * Puts a player on the card with the reports and bans about them and their games.
     *
     * @param name   the name of the profile
     * @param lines  the reports and bans, the newest first
     * @param games  the last games, the newest first
     */
    public void showPlayer(String name, List<Past> lines, List<Played> games) {
        opened = name;
        past = List.copyOf(lines);
        played = List.copyOf(games);
        showCard();
    }

    /**
     * @return the name of the player on the card, or an empty text
     */
    public String opened() {
        return opened;
    }

    private Optional<Row> find(String name) {
        return all.stream().filter(each -> each.name().equalsIgnoreCase(name)).findFirst();
    }

    private List<Row> chosen() {
        String wanted = search.getText().strip().toLowerCase(Locale.ROOT);
        List<Row> out = new ArrayList<>();
        for (Row each : all) {
            boolean fits = switch (choice) {
                case ALL -> true;
                case ONLINE -> each.presence() != PlayerAccounts.Presence.OFFLINE;
                case REPORTED -> each.reports() > 0;
                case BANNED -> each.isBanned();
            };
            if (fits && each.name().toLowerCase(Locale.ROOT).contains(wanted)) {
                out.add(each);
            }
        }
        // The list comes by name; another order of the Filter key sorts it, with the name as the second rule.
        java.util.Comparator<Row> byName = java.util.Comparator.comparing(each -> each.name().toLowerCase(Locale.ROOT));
        switch (order) {
            case LEVEL -> out.sort(java.util.Comparator.comparingInt(Row::level).reversed().thenComparing(byName));
            case GAMES -> out.sort(java.util.Comparator.comparingInt(Row::games).reversed().thenComparing(byName));
            case REPORTS -> out.sort(java.util.Comparator.comparingInt(Row::reports).reversed().thenComparing(byName));
            default -> {
                // By name, as the list comes.
            }
        }
        return out;
    }

    private void fill() {
        List<Row> shown = chosen();
        pager.setPages(Math.max(1, (shown.size() + ON_PAGE - 1) / ON_PAGE));
        rows.removeAll();
        if (shown.isEmpty()) {
            rows.add(Box.createVerticalStrut(40));
            rows.add(PlayerParts.centered(PlayerParts.muted(Assets.Texts.get("players.none"))));
        }
        int first = pager.page() * ON_PAGE;
        for (int i = first; i < Math.min(shown.size(), first + ON_PAGE); i++) {
            rows.add(PlayerParts.leading(row(shown.get(i))));
            rows.add(Box.createVerticalStrut(8));
        }
        Assets.Texts.applyOrientation(rows);
        rows.revalidate();
        rows.repaint();
    }

    /**
     * @param each a player
     * @return the state of the player: banned until a day, or where the player is now
     */
    private static JComponent stateTag(Row each) {
        if (each.isBanned()) {
            return new StatePill(bannedWords(each), RED, true);
        }
        return switch (each.presence()) {
            case OFFLINE -> new StatePill(Assets.Texts.get("players.state.OFFLINE"), GREY, false);
            case MENU -> new StatePill(Assets.Texts.get("players.state.MENU"), GREEN, false);
            case ROOM -> new StatePill(Assets.Texts.get("players.state.ROOM"), SKY, false);
            case GAME -> new StatePill(Assets.Texts.get("players.state.GAME"), GREEN, false);
        };
    }

    /**
     * The state of a player as a quiet rounded pill: a dot in the color of the state and the state in plain words
     * (a green dot for a player who is online, a blue one in a room, a grey ring for a player who is away). A ban
     * has a red pill with a "no entry" sign in place of the dot. It is a sign, not a key.
     */
    private static final class StatePill extends JComponent {

        private final String words;
        private final Color color;
        private final boolean ban;

        StatePill(String words, Color color, boolean ban) {
            this.words = words;
            this.color = color;
            this.ban = ban;
            setOpaque(false);
            getAccessibleContext();
        }

        /**
         * Gives the drawn state a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }

                    @Override
                    public String getAccessibleName() {
                        return words;
                    }
                };
            }
            return accessibleContext;
        }

        private Font font() {
            return Theme.Fonts.baseFont(12.5f, true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(font()).stringWidth(words) + 42, 26);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean light = Theme.mode() == Theme.Mode.LIGHT;
            int w = getWidth();
            int h = getHeight();
            java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1, 1, w - 2, h - 2,
                    h - 2, h - 2);
            // A ban stands out with a red wash; the other states are a thin line around the words.
            g.setColor(Theme.alpha(color, ban ? (light ? 0.16 : 0.24) : (light ? 0.10 : 0.12)));
            g.fill(pill);
            Color line = light ? Theme.mix(color, Color.BLACK, 0.72) : color;
            g.setColor(Theme.alpha(line, ban ? 1.0 : 0.75));
            g.setStroke(new BasicStroke(ban ? 1.8f : 1.4f));
            g.draw(pill);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double cx = ltr ? 14 : w - 14;
            double cy = h / 2.0;
            if (ban) {
                // The "no entry" sign: a red disc with a white bar.
                g.setColor(light ? new Color(0xE11D48) : RED);
                g.fill(new java.awt.geom.Ellipse2D.Double(cx - 6, cy - 6, 12, 12));
                g.setColor(Color.WHITE);
                g.fill(new java.awt.geom.RoundRectangle2D.Double(cx - 3.6, cy - 1.3, 7.2, 2.6, 2, 2));
            } else if (color.equals(GREY)) {
                // Away: an empty ring.
                g.setColor(line);
                g.setStroke(new BasicStroke(2f));
                g.draw(new java.awt.geom.Ellipse2D.Double(cx - 4.5, cy - 4.5, 9, 9));
            } else {
                g.setColor(Theme.alpha(line, 0.3));
                g.fill(new java.awt.geom.Ellipse2D.Double(cx - 7, cy - 7, 14, 14));
                g.setColor(line);
                g.fill(new java.awt.geom.Ellipse2D.Double(cx - 4.5, cy - 4.5, 9, 9));
            }
            g.setFont(font());
            FontMetrics fm = g.getFontMetrics();
            g.setColor(ban ? (light ? new Color(0xBE123C) : new Color(0xFFB3C1)) : Theme.text());
            int text = fm.stringWidth(words);
            g.drawString(words, ltr ? 27 : w - 27 - text, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    private static String bannedWords(Row each) {
        return each.bannedUntil() == 0 ? Assets.Texts.get("players.bannedForever")
                : Assets.Texts.get("players.bannedUntil", SHORT_DAY.format(Instant.ofEpochMilli(each.bannedUntil())
                .atZone(ZoneId.systemDefault())));
    }

    private static String reportsWords(int reports) {
        return reports == 0 ? Assets.Texts.get("players.noReports") : Assets.Texts.get(reports == 1
                ? "players.reportOne" : "players.reports", reports);
    }

    /**
     * One player of the list: the panther, the name, a line of numbers, the tag and Open.
     */
    private JComponent row(Row each) {
        Color tone = new Color(each.color() & 0xFFFFFF);
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, Theme.alpha(tone, 190 / 255.0), false);
        box.setLayout(new BorderLayout(12, 0));
        box.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        JPanel panther = new JPanel(new GridBagLayout());
        panther.setOpaque(false);
        panther.add(new PlayerParts.Avatar(tone, 42, true));
        box.add(panther, BorderLayout.LINE_START);
        JPanel text = PlayerParts.column();
        text.add(PlayerParts.leading(PlayerParts.comic(each.name(), 18f, tone)));
        text.add(PlayerParts.leading(PlayerParts.label(Assets.Texts.get("players.line", each.level(), each.games(),
                reportsWords(each.reports())), 13.5f, false, Theme.text())));
        JPanel middle = new JPanel(new GridBagLayout());
        middle.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;
        middle.add(text, c);
        box.add(middle, BorderLayout.CENTER);
        // Open is in the color of the player: from the color to a deeper shade of it.
        Widgets.Button open = PlayerParts.key(Assets.Texts.get("inbox.open"), tone, Theme.mix(tone, Color.BLACK,
                0.72), 13.5f);
        open.setName("playerOpen" + each.name());
        open.addActionListener(e -> tell(l -> l.playerOpened(each.name())));
        // A press anywhere on the row chooses the player too, so the card beside the list follows the row.
        box.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        box.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                tell(l -> l.playerOpened(each.name()));
            }
        });
        JPanel end = new JPanel(new GridBagLayout());
        end.setOpaque(false);
        end.add(PlayerParts.line(FlowLayout.TRAILING, 12, stateTag(each), open));
        box.add(end, BorderLayout.LINE_END);
        return box;
    }

    private static JComponent tile(String name, String value, Color tint) {
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, tint, false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        box.add(PlayerParts.centered(PlayerParts.comic(value, 22f, tint)));
        box.add(PlayerParts.centered(PlayerParts.muted(name)));
        return box;
    }

    /**
     * Fills the card at the right with the opened player, or with a line that says to open one.
     */
    private void showCard() {
        card.removeAll();
        PlayerParts.BandBox one = new PlayerParts.BandBox(Assets.Texts.get("players.card"), Theme.Brand.PINK,
                PINK_END);
        Optional<Row> found = find(opened);
        JPanel body = PlayerParts.column();
        body.setBorder(BorderFactory.createEmptyBorder(2, 6, 0, 6));
        if (found.isEmpty()) {
            body.add(Box.createVerticalStrut(150));
            body.add(PlayerParts.centered(PlayerParts.label(Assets.Texts.get("players.pick"), 15f, true,
                    Theme.text())));
            body.add(Box.createVerticalStrut(6));
            body.add(PlayerParts.centered(PlayerParts.muted(Assets.Texts.get("players.pickHow"))));
            one.add(body, BorderLayout.CENTER);
            card.add(one, BorderLayout.CENTER);
            card.revalidate();
            card.repaint();
            return;
        }
        Row each = found.get();
        Color tone = new Color(each.color() & 0xFFFFFF);
        JPanel who = new JPanel(new BorderLayout(14, 0));
        who.setOpaque(false);
        JPanel panther = new JPanel(new GridBagLayout());
        panther.setOpaque(false);
        panther.add(new PlayerParts.Avatar(tone, 64, true));
        who.add(panther, BorderLayout.LINE_START);
        JPanel name = PlayerParts.column();
        name.add(PlayerParts.leading(PlayerParts.comic(each.name(), 30f, tone)));
        name.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get("players.joined", each.level(),
                each.joined()))));
        name.add(Box.createVerticalStrut(4));
        name.add(PlayerParts.leading(PlayerParts.row(0, stateTag(each))));
        who.add(name, BorderLayout.CENTER);
        who.setAlignmentX(0f);
        who.setMaximumSize(new Dimension(Integer.MAX_VALUE, who.getPreferredSize().height));
        body.add(who);
        body.add(Box.createVerticalStrut(20));
        JPanel tiles = new JPanel(new GridLayout(2, 3, 8, 8));
        tiles.setOpaque(false);
        tiles.add(tile(Assets.Texts.get("players.tile.games"), String.valueOf(each.games()), LILAC));
        tiles.add(tile(Assets.Texts.get("players.tile.wins"), String.valueOf(each.wins()), GREEN));
        tiles.add(tile(Assets.Texts.get("players.tile.losses"), String.valueOf(Math.max(0, each.games()
                - each.wins())), RED_SOFT));
        tiles.add(tile(Assets.Texts.get("players.tile.coins"), String.format(Locale.ROOT, "%,d", each.coins()),
                Theme.Brand.GOLD));
        tiles.add(tile(Assets.Texts.get("players.tile.reports"), String.valueOf(each.reports()), RED_SOFT));
        tiles.add(tile(Assets.Texts.get("players.tile.left"), String.valueOf(each.left()), ORANGE));
        tiles.setAlignmentX(0f);
        tiles.setMaximumSize(new Dimension(Integer.MAX_VALUE, tiles.getPreferredSize().height));
        body.add(tiles);
        body.add(Box.createVerticalStrut(22));
        body.add(PlayerParts.leading(PlayerParts.comic(Assets.Texts.get("players.past"), 17f, Theme.Brand.PINK)));
        body.add(Box.createVerticalStrut(10));
        if (past.isEmpty()) {
            body.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get("players.pastNone"))));
        }
        for (int i = 0; i < Math.min(PAST_SHOWN, past.size()); i++) {
            Past line = past.get(i);
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setOpaque(false);
            JPanel day = new JPanel(new GridBagLayout());
            day.setOpaque(false);
            day.add(PlayerParts.tag(line.day(), line.ban() ? RED : GREY));
            row.add(day, BorderLayout.LINE_START);
            JLabel words = PlayerParts.label(line.words(), 13.5f, line.ban(), line.ban() ? (Keys.dark()
                    ? new Color(0xFCA5A5) : PlayerParts.onPaper(RED)) : Theme.text());
            words.setToolTipText(line.words());
            words.setMinimumSize(new Dimension(10, words.getPreferredSize().height));
            row.add(words, BorderLayout.CENTER);
            row.setAlignmentX(0f);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            body.add(row);
            body.add(Box.createVerticalStrut(7));
        }
        one.add(body, BorderLayout.CENTER);

        JPanel keys = new JPanel(new GridBagLayout());
        keys.setOpaque(false);
        keys.setBorder(BorderFactory.createEmptyBorder(10, 6, 4, 6));
        Widgets.Button ban = PlayerParts.key(Assets.Texts.get(each.isBanned() ? "players.changeBan" : "players.ban"),
                Theme.Brand.RED, Theme.Brand.PINK, 13.5f);
        ban.setName("playerBan");
        ban.addActionListener(e -> AdminInboxPanel.askBanLength(this)
                .ifPresent(days -> tell(l -> l.playerBanned(each.name(), days))));
        Widgets.Button lift = PlayerParts.key(Assets.Texts.get("players.liftBan"), GREEN, Theme.Brand.CYAN, 13.5f);
        lift.setName("playerLift");
        lift.setEnabled(each.isBanned());
        lift.addActionListener(e -> tell(l -> l.playerBanLifted(each.name())));
        Widgets.Button games = PlayerParts.key(Assets.Texts.get("players.seeGames"), Theme.Brand.PURPLE,
                Theme.Brand.BLUE, 13.5f);
        games.setName("playerGames");
        games.addActionListener(e -> showGames(each));
        // The two keys of the ban share the first row; See the games lies across the second.
        GridBagConstraints k = new GridBagConstraints();
        k.fill = GridBagConstraints.HORIZONTAL;
        k.weightx = 1;
        k.gridy = 0;
        k.insets = new Insets(0, 0, 10, 5);
        keys.add(ban, k);
        k.insets = new Insets(0, 5, 10, 0);
        keys.add(lift, k);
        k.gridy = 1;
        k.gridwidth = 2;
        k.insets = new Insets(0, 0, 0, 0);
        keys.add(games, k);
        one.add(keys, BorderLayout.SOUTH);
        card.add(one, BorderLayout.CENTER);
        Assets.Texts.applyOrientation(card);
        card.revalidate();
        card.repaint();
    }

    /**
     * See the games: the last games of the player on a card over the page, eight on a page.
     */
    private void showGames(Row each) {
        JDialog dialog = Popups.dialog(this, Assets.Texts.get("players.seeGames"));
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("players.gamesOf", each.name()),
                Theme.Brand.PURPLE, Theme.Brand.BLUE);
        JPanel lines = PlayerParts.column();
        lines.setBorder(BorderFactory.createEmptyBorder(8, 12, 4, 12));
        PlayerParts.Pager pages = new PlayerParts.Pager();
        int onPage = 8;
        Runnable fill = () -> {
            lines.removeAll();
            if (played.isEmpty()) {
                // No games yet: the panther of the game says so, in the middle of the card.
                JPanel none = new JPanel(new GridBagLayout());
                none.setOpaque(false);
                GridBagConstraints n = new GridBagConstraints();
                n.gridx = 0;
                none.add(new JLabel(Theme.iconOf("quiz_master", 110)), n);
                String words = Assets.Texts.get("players.gamesNone").toUpperCase(java.util.Locale.ROOT) + "!";
                JLabel heading = new JLabel(words, SwingConstants.CENTER);
                heading.setFont(Theme.Fonts.comicFont(30, words));
                heading.setForeground(Theme.Brand.DEEP_PINK);
                n.insets = new Insets(8, 0, 2, 0);
                none.add(heading, n);
                none.add(PlayerParts.muted(Assets.Texts.get("players.gamesNoneLine", each.name())), n);
                none.setAlignmentX(0f);
                none.setBorder(BorderFactory.createEmptyBorder(26, 0, 0, 0));
                lines.add(none);
            }
            int first = pages.page() * onPage;
            for (int i = first; i < Math.min(played.size(), first + onPage); i++) {
                Played game = played.get(i);
                JPanel row = new JPanel(new BorderLayout(10, 0));
                row.setOpaque(false);
                JPanel day = new JPanel(new GridBagLayout());
                day.setOpaque(false);
                day.add(PlayerParts.tag(game.day(), LILAC));
                row.add(day, BorderLayout.LINE_START);
                row.add(PlayerParts.label(game.words(), 13.5f, false, Theme.text()), BorderLayout.CENTER);
                row.setAlignmentX(0f);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
                lines.add(row);
                lines.add(Box.createVerticalStrut(7));
            }
            lines.revalidate();
            lines.repaint();
        };
        pages.setPages(Math.max(1, (played.size() + onPage - 1) / onPage));
        pages.setOnTurn(fill);
        fill.run();
        box.add(lines, BorderLayout.CENTER);
        Widgets.Button close = PlayerParts.key(Assets.Texts.get("players.close"), GREY, new Color(0x64748B), 13.5f);
        close.addActionListener(e -> dialog.dispose());
        JPanel foot = new JPanel(new BorderLayout());
        foot.setOpaque(false);
        foot.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        foot.add(PlayerParts.line(FlowLayout.LEADING, 0, pages), BorderLayout.LINE_START);
        foot.add(PlayerParts.line(FlowLayout.TRAILING, 0, close), BorderLayout.LINE_END);
        box.add(foot, BorderLayout.SOUTH);
        box.setPreferredSize(new Dimension(520, 380));
        Popups.open(dialog, box, this);
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }
}
