package view;

import model.Moderation;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The admin inbox: what the players reported and what the checker of the server saw.
 * <ul>
 *     <li>The first view has three boxes side by side: the reports of players, the reports of bugs and the alerts
 *         of the checker, three on a page each. Open shows a report on a card with its keys; Review leads to the
 *         cases of the checker.</li>
 *     <li>The second view lists the cases of the checker, three on a page: the player, where the case stands, what
 *         was seen and the proof, how sure the checker is, and the keys See the game log, Ban or Make it longer,
 *         Lift the ban and Dismiss.</li>
 * </ul>
 */
public final class AdminInboxPanel extends Widgets.Background {

    /**
     * Receives what the admin does in the inbox.
     */
    public interface Listener {

        /** Back was pressed on the first view. */
        void inboxClosed();

        /**
         * The admin decided about a case.
         *
         * @param id   the number of the case
         * @param what {@code ban}, {@code lift} or {@code dismiss}
         * @param days for a ban: how many days, 0 for a ban without an end
         */
        void inboxDecided(int id, String what, int days);

        /**
         * See the game log was pressed.
         *
         * @param id the number of the case
         */
        void inboxLogWanted(int id);

        /**
         * See the picture was pressed on a bug report.
         *
         * @param id the number of the case
         */
        void inboxPictureWanted(int id);
    }

    /**
     * One report or case, as the server tells it.
     *
     * @param item        the case
     * @param bannedUntil when the ban of its player ends, in milliseconds; 0 for a ban without an end; -1 if the
     *                    player is not banned now
     * @param bannedBy    who banned: {@code admin}, {@code checker} or {@code leaving}; empty if not banned
     * @param color       the color of the panther of its player as RGB, or -1 for a player without a profile
     */
    public record Item(Moderation.Case item, long bannedUntil, String bannedBy, int color) {

        /** @return {@code true} if the player of the case is banned now. */
        boolean isBanned() {
            return bannedUntil >= 0;
        }

        /** @return {@code true} if the player of the case has a profile, so a ban is possible. */
        boolean hasProfile() {
            return color >= 0;
        }
    }

    /** How many rows a box of the first view and the list of the checker show on a page. */
    static final int ROWS = 3;
    private static final Color GREY = new Color(0x94A3B8);
    private static final Color GREY_END = new Color(0x64748B);
    private static final Color GREEN = new Color(0x34D399);
    private static final Color ORANGE = new Color(0xF97316);
    private static final Color SURE = new Color(0xFF4D6D);
    private static final Color LIKELY = new Color(0xFBBF24);
    /** The colors of the panthers of players without a profile, chosen by their names. */
    private static final Color[] SPARE = {new Color(0xFF5FC8), new Color(0x2CE5FF), new Color(0xB86BFF),
            new Color(0xFFD23F), new Color(0x2EE66B), new Color(0xFF8A2B)};
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final PlayerParts.Pager[] pagers = {new PlayerParts.Pager(), new PlayerParts.Pager(),
            new PlayerParts.Pager()};
    private final PlayerParts.Pager checkerPager = new PlayerParts.Pager();
    private final JPanel[] lists = {grid(), grid(), grid()};
    private final JPanel checkerList = grid();
    private List<Item> items = List.of();
    /** {@code true} while the list of the checker shows, {@code false} on the first view. */
    private boolean reviewing;
    private Listener listener;

    /**
     * Builds the inbox; {@link #show} fills it.
     */
    public AdminInboxPanel() {
        super(new GridBagLayout());
        for (PlayerParts.Pager pager : pagers) {
            pager.setOnTurn(this::fill);
        }
        checkerPager.setOnTurn(this::fill);
        back.addActionListener(e -> {
            if (reviewing) {
                reviewing = false;
                arrange();
            } else if (listener != null) {
                listener.inboxClosed();
            }
        });
        arrange();
    }

    private static JPanel grid() {
        JPanel grid = new JPanel(new GridLayout(ROWS, 1, 0, 10));
        grid.setOpaque(false);
        return grid;
    }

    /**
     * @param listener receives what the admin does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the inbox as the server tells it.
     *
     * @param all the reports and the cases, the newest first
     */
    public void show(List<Item> all) {
        items = List.copyOf(all);
        arrange();
    }

    /**
     * Opens the first view again, as when the inbox is entered.
     */
    public void toFirstView() {
        reviewing = false;
        arrange();
    }

    private List<Item> of(Moderation.Kind kind) {
        return items.stream().filter(each -> each.item().kind() == kind).toList();
    }

    private void arrange() {
        JComponent content;
        if (reviewing) {
            PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("inbox.checker"), Theme.Brand.RED,
                    Theme.Brand.PINK);
            JPanel body = new JPanel(new BorderLayout(0, 8));
            body.setOpaque(false);
            body.setBorder(BorderFactory.createEmptyBorder(6, 4, 0, 4));
            body.add(checkerList, BorderLayout.CENTER);
            body.add(PlayerParts.line(FlowLayout.CENTER, 0, checkerPager), BorderLayout.SOUTH);
            box.add(body, BorderLayout.CENTER);
            box.setPreferredSize(new Dimension(1180, 530));
            content = box;
        } else {
            JPanel three = new JPanel(new GridLayout(1, 3, 16, 0));
            three.setOpaque(false);
            String[] titles = {"inbox.col.players", "inbox.col.bugs", "inbox.col.checker"};
            Color[][] bands = {{Theme.Brand.PINK, new Color(0xFF8FC8)}, {Theme.Brand.BLUE, Theme.Brand.CYAN},
                    {ORANGE, Theme.Brand.GOLD}};
            String[] notes = {null, "inbox.bugNote", "inbox.checkerNote"};
            for (int i = 0; i < 3; i++) {
                PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get(titles[i]), bands[i][0],
                        bands[i][1]);
                JPanel body = new JPanel(new BorderLayout(0, 8));
                body.setOpaque(false);
                body.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
                body.add(lists[i], BorderLayout.CENTER);
                JPanel foot = PlayerParts.column();
                if (notes[i] != null) {
                    foot.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get(notes[i]))));
                    foot.add(Box.createVerticalStrut(4));
                }
                foot.add(PlayerParts.leading(PlayerParts.line(FlowLayout.CENTER, 0, pagers[i])));
                body.add(foot, BorderLayout.SOUTH);
                box.add(body, BorderLayout.CENTER);
                three.add(box);
            }
            three.setPreferredSize(new Dimension(1230, 400));
            content = three;
        }
        // The white panther of the admin stands at both sides of the name.
        PlayerParts.tabbedPage(this, back, ScreenTabs.Tab.INBOX, ScreenTabs.middleHeading(
                ScreenTabs.picture("images/panthers/admin_white.png", 58, false), Assets.Texts.get("inbox.title"),
                ScreenTabs.picture("images/panthers/admin_white.png", 58, true),
                Assets.Texts.get("inbox.hubLine")), content);
        Moderation.Kind[] kinds = {Moderation.Kind.PLAYER, Moderation.Kind.BUG, Moderation.Kind.CHECKER};
        for (int i = 0; i < 3; i++) {
            pagers[i].setPages(Math.max(1, (of(kinds[i]).size() + ROWS - 1) / ROWS));
        }
        checkerPager.setPages(Math.max(1, (of(Moderation.Kind.CHECKER).size() + ROWS - 1) / ROWS));
        fill();
        revalidate();
        repaint();
    }

    private void fill() {
        Moderation.Kind[] kinds = {Moderation.Kind.PLAYER, Moderation.Kind.BUG, Moderation.Kind.CHECKER};
        for (int i = 0; i < 3; i++) {
            List<Item> mine = of(kinds[i]);
            lists[i].removeAll();
            int first = pagers[i].page() * ROWS;
            for (int row = first; row < first + ROWS; row++) {
                lists[i].add(row < mine.size() ? smallRow(mine.get(row)) : empty(row == first && mine.isEmpty()));
            }
            Assets.Texts.applyOrientation(lists[i]);
            lists[i].revalidate();
            lists[i].repaint();
        }
        List<Item> cases = of(Moderation.Kind.CHECKER);
        checkerList.removeAll();
        int first = checkerPager.page() * ROWS;
        for (int row = first; row < first + ROWS; row++) {
            checkerList.add(row < cases.size() ? caseRow(cases.get(row)) : empty(row == first && cases.isEmpty()));
        }
        Assets.Texts.applyOrientation(checkerList);
        checkerList.revalidate();
        checkerList.repaint();
    }

    private static JComponent empty(boolean say) {
        JPanel empty = new JPanel(new GridBagLayout());
        empty.setOpaque(false);
        if (say) {
            empty.add(PlayerParts.muted(Assets.Texts.get("inbox.none")));
        }
        return empty;
    }

    private static Color colorOf(Item item) {
        if (item.item().kind() == Moderation.Kind.BUG) {
            // A bug report shows in the blue of its card, whoever sent it.
            return Theme.Brand.BLUE;
        }
        if (item.hasProfile()) {
            return new Color(item.color());
        }
        String name = item.item().kind() == Moderation.Kind.BUG ? item.item().from() : item.item().about();
        return SPARE[Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), SPARE.length)];
    }

    private static String when(Item item) {
        return WHEN.format(Instant.ofEpochMilli(item.item().time()).atZone(ZoneId.systemDefault()));
    }

    private static Color tone(Color color) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), 190);
    }

    private static JPanel middle(JComponent part) {
        JPanel hold = new JPanel(new GridBagLayout());
        hold.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        hold.add(part, c);
        return hold;
    }

    private static JPanel centered(JComponent part) {
        JPanel hold = new JPanel(new GridBagLayout());
        hold.setOpaque(false);
        hold.add(part);
        return hold;
    }

    // ------------------------------------------------------------------ the first view

    /**
     * One row of a box of the first view: the panther, three short lines, and Open or Review.
     */
    private JComponent smallRow(Item item) {
        Moderation.Case each = item.item();
        Color color = colorOf(item);
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, tone(color), false);
        box.setLayout(new BorderLayout(10, 0));
        box.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        box.add(centered(new PlayerParts.Avatar(color, 40, true)), BorderLayout.LINE_START);
        String title;
        String second;
        String third;
        switch (each.kind()) {
            case PLAYER -> {
                title = Assets.Texts.get("inbox.reported", each.from().isEmpty() ? Assets.Texts.get("inbox.guest")
                        : each.from(), each.about());
                second = Assets.Texts.get("report.reason." + each.reason().name());
                third = each.room().isEmpty() ? when(item) : Assets.Texts.get("inbox.when", when(item), each.room());
            }
            case BUG -> {
                // The words of the sender; what the game added by itself stands on the card that Open shows.
                int added = each.words().indexOf(" [");
                title = added > 0 ? each.words().substring(0, added) : each.words();
                second = Assets.Texts.get("inbox.from", each.from().isEmpty() ? Assets.Texts.get("inbox.guest")
                        : each.from());
                third = when(item);
            }
            default -> {
                title = each.about() + ": " + what(each);
                second = stateWords(item);
                third = when(item);
            }
        }
        JPanel text = PlayerParts.column();
        // A title that is longer than its room ends in three dots; its letters keep their size.
        JLabel head = PlayerParts.label(title, 14.5f, true, Theme.text());
        head.setToolTipText(title);
        head.setMinimumSize(new Dimension(10, head.getPreferredSize().height));
        head.setAlignmentX(0f);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        text.add(head);
        text.add(PlayerParts.leading(PlayerParts.label(second, 13f, false, Theme.text())));
        text.add(PlayerParts.leading(PlayerParts.muted(third)));
        box.add(middle(text), BorderLayout.CENTER);
        boolean checker = each.kind() == Moderation.Kind.CHECKER;
        Widgets.Button open = checker ? PlayerParts.key(Assets.Texts.get("inbox.review"), ORANGE, new Color(0xFF8A4C),
                13.5f) : each.kind() == Moderation.Kind.BUG ? PlayerParts.key(Assets.Texts.get("inbox.open"),
                Theme.Brand.BLUE, new Color(0x60A5FA), 13.5f) : PlayerParts.key(Assets.Texts.get("inbox.open"),
                Theme.Brand.PINK, Theme.Brand.PURPLE, 13.5f);
        open.setName("inboxOpen" + each.id());
        open.addActionListener(e -> {
            if (checker) {
                reviewing = true;
                List<Item> cases = of(Moderation.Kind.CHECKER);
                checkerPager.setPages(Math.max(1, (cases.size() + ROWS - 1) / ROWS));
                checkerPager.toPage(cases.indexOf(item) / ROWS);
                arrange();
            } else {
                openReport(item);
            }
        });
        box.add(centered(open), BorderLayout.LINE_END);
        return box;
    }

    /**
     * Shows a report of a player or of a bug on a card over the inbox, with its keys.
     */
    private void openReport(Item item) {
        Moderation.Case each = item.item();
        boolean bug = each.kind() == Moderation.Kind.BUG;
        PlayerParts.BandBox card = bug ? new PlayerParts.BandBox(Assets.Texts.get("bug.title"), Theme.Brand.BLUE,
                Theme.Brand.CYAN) : new PlayerParts.BandBox(Assets.Texts.get("report.player.title"),
                Theme.Brand.PINK, Theme.Brand.PURPLE);
        JPanel body = PlayerParts.column();
        body.setBorder(BorderFactory.createEmptyBorder(12, 14, 0, 14));
        Color color = colorOf(item);
        String sender = each.from().isEmpty() ? Assets.Texts.get("inbox.guest") : each.from();
        JLabel name = PlayerParts.comic(bug ? sender : each.about(), 26f, color);
        body.add(PlayerParts.leading(PlayerParts.line(FlowLayout.LEADING, 12, new PlayerParts.Avatar(color, 48, true),
                name, PlayerParts.tag(stateWords(item).toUpperCase(Locale.ROOT), stateColor(item)))));
        body.add(Box.createVerticalStrut(12));
        if (!bug) {
            body.add(new PlayerParts.BandHeading(Assets.Texts.get("report.what")));
            body.add(Box.createVerticalStrut(6));
            body.add(PlayerParts.leading(PlayerParts.label(Assets.Texts.get("inbox.reportedBy", sender,
                    Assets.Texts.get("report.reason." + each.reason().name())), 14.5f, true, Theme.text())));
            body.add(Box.createVerticalStrut(12));
        }
        body.add(new PlayerParts.BandHeading(Assets.Texts.get(bug ? "bug.what" : "report.more")));
        body.add(Box.createVerticalStrut(6));
        Widgets.Paragraph words = new Widgets.Paragraph(each.words().isEmpty() ? "-" : each.words(),
                Theme.Fonts.baseFont(14f, true), Theme.text(), 520);
        words.setAlignmentX(0f);
        body.add(words);
        body.add(Box.createVerticalStrut(10));
        body.add(PlayerParts.leading(PlayerParts.muted(each.room().isEmpty() ? when(item)
                : Assets.Texts.get("inbox.when", when(item), each.room()))));
        card.add(body, BorderLayout.CENTER);

        JDialog dialog = Popups.dialog(this, Assets.Texts.get("inbox.title"));
        List<JComponent> keys = new ArrayList<>();
        Widgets.Button close = PlayerParts.key(Assets.Texts.get("inbox.close"), GREY, GREY_END, 14f);
        close.addActionListener(e -> dialog.dispose());
        keys.add(close);
        if (each.hasLog()) {
            keys.add(action(dialog, "inbox.seeLog", Theme.Brand.PURPLE, Theme.Brand.BLUE,
                    () -> tell(l -> l.inboxLogWanted(each.id()))));
        }
        if (each.picture()) {
            keys.add(action(dialog, "inbox.seePicture", Theme.Brand.BLUE, Theme.Brand.CYAN,
                    () -> tell(l -> l.inboxPictureWanted(each.id()))));
        }
        if (!bug && item.isBanned()) {
            keys.add(action(dialog, "inbox.lift", GREEN, Theme.Brand.CYAN,
                    () -> tell(l -> l.inboxDecided(each.id(), "lift", 0))));
        } else if (!bug && item.hasProfile()) {
            keys.add(action(dialog, "inbox.ban", Theme.Brand.RED, Theme.Brand.PINK, () -> askBan(each.id())));
        }
        if (each.state() == Moderation.State.OPEN) {
            keys.add(action(dialog, "inbox.dismiss", GREY, GREY_END,
                    () -> tell(l -> l.inboxDecided(each.id(), "dismiss", 0))));
        }
        JPanel row = PlayerParts.line(FlowLayout.TRAILING, 10, keys.toArray(new JComponent[0]));
        row.setBorder(BorderFactory.createEmptyBorder(14, 0, 6, 6));
        card.add(row, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(Math.max(620, card.getPreferredSize().width), card.getPreferredSize().height));
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 4));
        content.add(card, BorderLayout.CENTER);
        Popups.open(dialog, content, this);
    }

    private static Widgets.Button action(JDialog dialog, String key, Color from, Color to, Runnable then) {
        Widgets.Button button = PlayerParts.key(Assets.Texts.get(key), from, to, 14f);
        button.addActionListener(e -> {
            dialog.dispose();
            then.run();
        });
        return button;
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    /**
     * Asks how long the ban is and tells the listener; nothing happens after Cancel.
     */
    private void askBan(int id) {
        askBanLength(this).ifPresent(days -> tell(l -> l.inboxDecided(id, "ban", days)));
    }

    /**
     * Opens the card How long is the ban over a screen: the seven lengths as keys, Cancel and Ban.
     *
     * @param parent the screen
     * @return the chosen length in days, 0 for a ban without an end; empty after Cancel
     */
    static Optional<Integer> askBanLength(Component parent) {
        PlayerParts.BandBox card = new PlayerParts.BandBox(Assets.Texts.get("ban.title"), Theme.Brand.RED,
                Theme.Brand.PINK);
        JPanel grid = new JPanel(new GridLayout(0, 4, 10, 10));
        grid.setOpaque(false);
        grid.setBorder(BorderFactory.createEmptyBorder(12, 14, 4, 14));
        ButtonGroup one = new ButtonGroup();
        List<Keys.Chip> chips = new ArrayList<>();
        for (int days : Moderation.BAN_DAYS) {
            Keys.Chip chip = new Keys.Chip(Assets.Texts.get("ban.days." + days), new Color(0xFDA4AF),
                    new Color(0xBE123C));
            chip.setName("banDays" + days);
            one.add(chip);
            chips.add(chip);
            grid.add(chip);
        }
        chips.get(0).setSelected(true);
        card.add(grid, BorderLayout.CENTER);
        JDialog dialog = Popups.dialog(parent, Assets.Texts.get("ban.title"));
        boolean[] banned = {false};
        Widgets.Button cancel = PlayerParts.key(Assets.Texts.get("common.cancel"), GREY, GREY_END, 14f);
        Widgets.Button ban = PlayerParts.key(Assets.Texts.get("inbox.ban"), Theme.Brand.RED, Theme.Brand.PINK, 14f);
        cancel.addActionListener(e -> dialog.dispose());
        ban.addActionListener(e -> {
            banned[0] = true;
            dialog.dispose();
        });
        JPanel keys = PlayerParts.line(FlowLayout.TRAILING, 10, cancel, ban);
        keys.setBorder(BorderFactory.createEmptyBorder(12, 0, 6, 6));
        card.add(keys, BorderLayout.SOUTH);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 4));
        content.add(card, BorderLayout.CENTER);
        Popups.open(dialog, content, parent);
        if (!banned[0]) {
            return Optional.empty();
        }
        for (int i = 0; i < chips.size(); i++) {
            if (chips.get(i).isSelected()) {
                return Optional.of(Moderation.BAN_DAYS.get(i));
            }
        }
        return Optional.empty();
    }

    /**
     * Shows the picture of a bug report over the inbox.
     *
     * @param picture the picture
     */
    public void showPicture(BufferedImage picture) {
        PlayerParts.BandBox card = new PlayerParts.BandBox(Assets.Texts.get("bug.title"), Theme.Brand.BLUE,
                Theme.Brand.CYAN);
        double scale = Math.min(1, Math.min(900.0 / picture.getWidth(), 520.0 / picture.getHeight()));
        JLabel shown = new JLabel(new ImageIcon(picture.getScaledInstance((int) (picture.getWidth() * scale),
                (int) (picture.getHeight() * scale), Image.SCALE_SMOOTH)));
        shown.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));
        card.add(shown, BorderLayout.CENTER);
        JDialog dialog = Popups.dialog(this, Assets.Texts.get("bug.title"));
        Widgets.Button close = PlayerParts.key(Assets.Texts.get("inbox.close"), GREY, GREY_END, 14f);
        close.addActionListener(e -> dialog.dispose());
        JPanel keys = PlayerParts.line(FlowLayout.TRAILING, 10, close);
        keys.setBorder(BorderFactory.createEmptyBorder(8, 0, 6, 6));
        card.add(keys, BorderLayout.SOUTH);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 4));
        content.add(card, BorderLayout.CENTER);
        Popups.open(dialog, content, this);
    }

    // ------------------------------------------------------------------ the cases of the checker

    /**
     * @param each a case of the checker
     * @return what the checker saw, in words
     */
    static String what(Moderation.Case each) {
        String[] proof = each.words().split("\\|", -1);
        return switch (each.reason()) {
            case COINS -> Assets.Texts.get("checker.what.COINS", part(proof, 0), part(proof, 1));
            case LUCK -> Assets.Texts.get("checker.what.LUCK", part(proof, 0), part(proof, 1));
            case BAD_WORDS -> Assets.Texts.get("checker.what.BAD_WORDS", part(proof, 0), part(proof, 1));
            case NOT_ALLOWED, OUT_OF_TURN -> Assets.Texts.get("checker.what." + each.reason().name(), part(proof, 0));
            default -> Assets.Texts.get("checker.what.IMPOSSIBLE_STATE");
        };
    }

    private static String part(String[] parts, int index) {
        return index < parts.length ? parts[index] : "";
    }

    private static String proof(Item item) {
        Moderation.Case each = item.item();
        String[] proof = each.words().split("\\|", -1);
        return switch (each.reason()) {
            case COINS -> Assets.Texts.get("checker.proof.COINS", when(item));
            case LUCK -> Assets.Texts.get("checker.proof.LUCK", part(proof, 2));
            case BAD_WORDS -> Assets.Texts.get("checker.proof.BAD_WORDS", part(proof, 2));
            default -> Assets.Texts.get("checker.proof.certain", each.room(), when(item));
        };
    }

    /**
     * @param item a report or a case
     * @return where it stands, in a few words for its tag
     */
    static String stateWords(Item item) {
        Moderation.Case each = item.item();
        boolean checker = each.kind() == Moderation.Kind.CHECKER;
        if (item.isBanned()) {
            if (checker && "checker".equals(item.bannedBy())) {
                return Assets.Texts.get("inbox.state.BANNED_CHECKER");
            }
            return item.bannedUntil() == 0 ? Assets.Texts.get("inbox.bannedForever")
                    : Assets.Texts.get("inbox.bannedUntil", WHEN.format(Instant.ofEpochMilli(item.bannedUntil())
                    .atZone(ZoneId.systemDefault())));
        }
        if (each.state() == Moderation.State.OPEN && checker) {
            return Assets.Texts.get(item.hasProfile() ? "inbox.state.OPEN_CHECKER" : "inbox.state.GUEST");
        }
        // A ban that ran out, or one the admin lifted, no longer says Banned.
        return Assets.Texts.get("inbox.state." + (each.state() == Moderation.State.BANNED ? "LIFTED"
                : each.state().name()));
    }

    private static Color stateColor(Item item) {
        if (item.isBanned()) {
            return new Color(0xFF6B81);
        }
        return switch (item.item().state()) {
            case OPEN -> new Color(0xFB923C);
            case DISMISSED -> new Color(0xCBD5E1);
            default -> new Color(0x86EFAC);
        };
    }

    /**
     * @param sure how sure the checker is, from 0 to 1
     * @return that as a percentage: 100% only for what is certain; below it one decimal, at most 99.9%
     */
    static String percent(double sure) {
        if (sure >= 1) {
            return "100%";
        }
        return String.format(Locale.ROOT, "%.1f%%", Math.min(99.9, Math.round(sure * 1000) / 10.0));
    }

    /**
     * One case of the checker: the player and where the case stands, what was seen and the proof with room between
     * the two lines, how sure the checker is, and the keys.
     */
    private JComponent caseRow(Item item) {
        Moderation.Case each = item.item();
        Color color = colorOf(item);
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, tone(color), false);
        box.setLayout(new BorderLayout(16, 0));
        box.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
        box.add(centered(new PlayerParts.Avatar(color, 54, true)), BorderLayout.LINE_START);
        JPanel text = PlayerParts.column();
        text.add(PlayerParts.leading(PlayerParts.line(FlowLayout.LEADING, 12, PlayerParts.comic(each.about(), 22f,
                color), PlayerParts.tag(stateWords(item).toUpperCase(Locale.ROOT), stateColor(item)))));
        text.add(Box.createVerticalStrut(6));
        PlayerParts.FitLabel what = new PlayerParts.FitLabel();
        what.setText(what(each));
        what.setFont(Theme.Fonts.baseFont(14.5f, true));
        what.setForeground(Theme.text());
        text.add(PlayerParts.leading(what));
        // The proof stands clear of the line above it.
        text.add(Box.createVerticalStrut(9));
        PlayerParts.FitLabel why = new PlayerParts.FitLabel();
        why.setText(proof(item));
        why.setFont(Theme.Fonts.baseFont(12.5f, true));
        why.setForeground(Theme.textMuted());
        text.add(PlayerParts.leading(why));
        box.add(middle(text), BorderLayout.CENTER);

        JPanel right = new JPanel(new BorderLayout(18, 0));
        right.setOpaque(false);
        JPanel meter = PlayerParts.column();
        Color tint = each.sure() >= 1 ? SURE : LIKELY;
        meter.add(PlayerParts.centered(PlayerParts.muted(Assets.Texts.get("inbox.howSure").toUpperCase(Locale.ROOT))));
        meter.add(PlayerParts.centered(PlayerParts.comic(percent(each.sure()), 30f, tint)));
        meter.add(Box.createVerticalStrut(3));
        PlayerParts.Bar bar = new PlayerParts.Bar(tint, tint, 9);
        bar.setShare(each.sure());
        JPanel barRoom = new JPanel(new BorderLayout());
        barRoom.setOpaque(false);
        barRoom.add(bar);
        Dimension wide = new Dimension(130, 9);
        barRoom.setPreferredSize(wide);
        barRoom.setMaximumSize(wide);
        barRoom.setMinimumSize(wide);
        barRoom.setAlignmentX(0f);
        meter.add(barRoom);
        JPanel meterRoom = centered(meter);
        meterRoom.setPreferredSize(new Dimension(160, 78));
        right.add(meterRoom, BorderLayout.LINE_START);

        List<Widgets.Button> keys = new ArrayList<>();
        if (each.hasLog()) {
            Widgets.Button log = PlayerParts.key(Assets.Texts.get("inbox.seeLog"), Theme.Brand.PURPLE,
                    Theme.Brand.BLUE, 14f);
            log.setName("inboxLog" + each.id());
            log.addActionListener(e -> tell(l -> l.inboxLogWanted(each.id())));
            keys.add(log);
        }
        if (item.isBanned()) {
            Widgets.Button longer = PlayerParts.key(Assets.Texts.get("inbox.longer"), Theme.Brand.RED,
                    Theme.Brand.PINK, 14f);
            longer.addActionListener(e -> askBan(each.id()));
            keys.add(longer);
            Widgets.Button lift = PlayerParts.key(Assets.Texts.get("inbox.lift"), GREEN, Theme.Brand.CYAN, 14f);
            lift.setName("inboxLift" + each.id());
            lift.addActionListener(e -> tell(l -> l.inboxDecided(each.id(), "lift", 0)));
            keys.add(lift);
        } else {
            if (item.hasProfile()) {
                Widgets.Button ban = PlayerParts.key(Assets.Texts.get("inbox.ban"), Theme.Brand.RED,
                        Theme.Brand.PINK, 14f);
                ban.setName("inboxBan" + each.id());
                ban.addActionListener(e -> askBan(each.id()));
                keys.add(ban);
            }
            if (each.state() == Moderation.State.OPEN) {
                Widgets.Button dismiss = PlayerParts.key(Assets.Texts.get("inbox.dismiss"), GREY, GREY_END, 14f);
                dismiss.addActionListener(e -> tell(l -> l.inboxDecided(each.id(), "dismiss", 0)));
                keys.add(dismiss);
            }
        }
        JPanel column = new JPanel(new GridLayout(Math.max(1, keys.size()), 1, 0, 6));
        column.setOpaque(false);
        keys.forEach(column::add);
        right.add(centered(column), BorderLayout.LINE_END);
        box.add(right, BorderLayout.LINE_END);
        return box;
    }

    /**
     * @return the first lines of the cases of the checker that show now: what was seen
     */
    List<String> shownCases() {
        List<Item> cases = of(Moderation.Kind.CHECKER);
        List<String> lines = new ArrayList<>();
        int first = checkerPager.page() * ROWS;
        for (int row = first; row < Math.min(cases.size(), first + ROWS); row++) {
            lines.add(what(cases.get(row).item()));
        }
        return lines;
    }
}
