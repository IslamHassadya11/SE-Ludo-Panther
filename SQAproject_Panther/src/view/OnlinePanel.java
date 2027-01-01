package view;

import model.Board;
import model.Game;
import model.Player;

import javax.swing.*;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.PlainDocument;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List; // java.util.List, not java.awt.List
import java.util.Locale;
import java.util.Map;

/**
 * The Play Online screen: friends on different computers meet in a room and play one match. It looks like the New
 * Game screen: the same striped card, comic title, raised keys and a panther in every player's color.
 * <ul>
 *     <li><b>Before a room</b>: the player types a name and chooses a panther color. Two tabs choose how to play:
 *         <i>With friends</i> creates a room or joins a friend's room with its code; <i>With anyone</i> asks for a
 *         match: the number of players and the level are chosen, and the room server brings together the players
 *         who chose the same.</li>
 *     <li><b>In a room</b>: the room code to tell the friends, the players who are in the room with the panther
 *         color and the corner each one gets, and the level. Every player can still change their own color. The
 *         player who created the room (the host) chooses the level and starts the match; the others wait for the
 *         start. A room of matched players has no code and no host: it shows how many players are still missing and
 *         starts by itself when it is full.</li>
 * </ul>
 * The screen only shows and reports; its controller talks to the room server.
 */
public final class OnlinePanel extends Widgets.Background {

    /**
     * Receives what the user does on the Play Online screen.
     */
    public interface Listener {

        /**
         * Create a Room was pressed.
         *
         * @param name the typed player name
         */
        void createRequested(String name);

        /**
         * Join Room was pressed.
         *
         * @param code the typed room code
         * @param name the typed player name
         */
        void joinRequested(String code, String name);

        /**
         * Find a Match was pressed.
         *
         * @param name    the typed player name
         * @param players how many players the match should have
         * @param level   the level of the match
         */
        void matchRequested(String name, int players, Game.Level level);

        /**
         * The player chose a panther color, before a room or in one.
         *
         * @param color the chosen color
         */
        void colorChosen(Player.Color color);

        /**
         * The host chose a level.
         *
         * @param level the chosen level
         */
        void levelChosen(Game.Level level);

        /**
         * The host pressed Start Game.
         */
        void startRequested();

        /**
         * Leave Room was pressed.
         */
        void leaveRequested();

        /**
         * Back was pressed.
         */
        void onlineClosed();

        /**
         * Create tournament was pressed.
         *
         * @param name  the typed player name
         * @param level the level of all games of the tournament
         */
        default void tournamentCreateRequested(String name, Game.Level level) {
        }

        /**
         * Join tournament was pressed.
         *
         * @param code the typed code of the tournament
         * @param name the typed player name
         */
        default void tournamentJoinRequested(String code, String name) {
        }

        /**
         * Phones was pressed on the page of the room.
         */
        default void roomPhonesChosen() {
        }

        /**
         * The host chose Lifelines On or Off on the page of the room.
         *
         * @param on {@code true} to start the match with lifelines
         */
        default void lifelinesChosen(boolean on) {
        }
    }

    /**
     * One player in the room, as the screen shows them.
     *
     * @param name  the name of the player
     * @param host  {@code true} for the player who created the room
     * @param you   {@code true} for the player at this computer
     * @param away  {@code true} while the connection of the player is lost
     * @param color the panther color the player has now
     */
    public record Member(String name, boolean host, boolean you, boolean away, Player.Color color) {
    }

    private static final int TEXT_WIDTH = 620;
    /** The longest room code. */
    private static final int CODE_LENGTH = 4;
    /** Width of the captions in front of the fields and keys, as on the New Game screen. */
    private static final int CAPTION_WIDTH = 110;

    /** Holds the page on show; the card is as big as that page needs. */
    private final JPanel content = new JPanel(new BorderLayout());
    private JPanel entry;
    private JPanel room;
    private final Widgets.Button back = Widgets.PageLayout.backButton();

    private final SetupPanel.PantherAvatar you = new SetupPanel.PantherAvatar(Theme.colorOf(Player.Color.PRESETS.get(0)),
            48);
    private final Widgets.TextField name = new Widgets.TextField(14, Assets.Texts.get("setup.namePlaceholder"));
    /** The color the player wishes for, with the color picker of the New Game screen. */
    private final SetupPanel.ColorPickerButton myColor = new SetupPanel.ColorPickerButton(Player.Color.PRESETS.get(0));
    /** The two ways to play online: in a room with friends, or matched with anyone. */
    private final Keys.Chip friendsTab = new Keys.Chip(Assets.Texts.get("online.tabFriends"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private final Keys.Chip anyoneTab = new Keys.Chip(Assets.Texts.get("online.tabAnyone"), new Color(0xFFC94D),
            new Color(0xB45309));
    /** The third way: an online tournament of up to eight players. */
    private final Keys.Chip tournamentTab = new Keys.Chip(Assets.Texts.get("online.tabTournament"),
            new Color(0xF9A8D4), new Color(0xDB2777));
    /** Holds the part of the chosen tab. */
    private final JPanel tabPart = new JPanel(new BorderLayout());
    private JPanel friendsPart;
    private JPanel anyonePart;
    private JPanel tournamentPart;
    /** The keys of the Tournament tab: the level, Create tournament, and the code with Join tournament. */
    private final Map<Game.Level, Keys.Chip> cupLevels = new EnumMap<>(Game.Level.class);
    private final Widgets.TextField cupCode = new Widgets.TextField(7, "");
    private final Keys.Push cupCreate = new Keys.Push(Assets.Texts.get("online.tournamentCreate"),
            new Color(0xEC4899), new Color(0xF9A8D4), new Color(0x9D174D), 22f);
    private final Keys.Push cupJoin = new Keys.Push(Assets.Texts.get("online.tournamentJoin"), Theme.Brand.BLUE,
            Theme.Brand.CYAN, new Color(0x1D4ED8), 20f);
    /** Told the color the player picked, on either page. */
    private java.util.function.Consumer<Player.Color> onColor = color -> { };
    private final Widgets.TextField code = new Widgets.TextField(7, "");
    private final Keys.Push create = new Keys.Push(Assets.Texts.get("online.create"), Theme.Brand.PURPLE,
            Theme.Brand.PINK, new Color(0x6D28D9), 24f);
    private final Keys.Push join = new Keys.Push(Assets.Texts.get("online.join"), Theme.Brand.BLUE,
            Theme.Brand.CYAN, new Color(0x1D4ED8), 20f);
    private final Keys.Push find = new Keys.Push(Assets.Texts.get("online.match"), new Color(0xFF9F1C),
            Theme.Brand.GOLD, new Color(0xB45309), 24f);
    /** The keys of a match with anyone: how many players, and the level. */
    private final Map<Integer, Keys.Chip> matchSizes = new java.util.LinkedHashMap<>();
    private final Map<Game.Level, Keys.Chip> matchLevels = new EnumMap<>(Game.Level.class);
    private final Widgets.Paragraph entryMessage = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.textMuted(),
            TEXT_WIDTH);

    private final Widgets.Title roomTitle = new Widgets.Title(Assets.Texts.get("online.roomTitle"), 34);
    private final JPanel codeRow = row();
    private final Widgets.Paragraph roomIntro = new Widgets.Paragraph(Assets.Texts.get("online.roomIntro"),
            Theme.Fonts.SMALL, Theme.neonCyan(), TEXT_WIDTH);

    private final CodeKeys roomCode = new CodeKeys();
    private final Keys.Push copy = new Keys.Push(Assets.Texts.get("online.copy"), Theme.Brand.BLUE,
            Theme.Brand.CYAN, new Color(0x1D4ED8), 16f);
    private final List<SeatRow> seats = new ArrayList<>();
    private final Map<Game.Level, Keys.Chip> levels = new EnumMap<>(Game.Level.class);
    /** Lifelines On or Off, on the page of the room: the choice of the host. */
    private final ReportParts.Pill roomPhones = new ReportParts.Pill(Assets.Texts.get("setup.phones"), Color.WHITE);
    private final Keys.Chip roomLifelinesOn = new Keys.Chip(Assets.Texts.get("settings.on"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private final Keys.Chip roomLifelinesOff = new Keys.Chip(Assets.Texts.get("settings.off"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private JPanel roomLifelinesRow;
    private final Widgets.Paragraph roomMessage = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.textMuted(),
            TEXT_WIDTH);
    /** START GAME: the same big raised key as on the New Game screen. */
    private final Keys.Push start = new Keys.Push(Assets.Texts.get("online.start"), Theme.Brand.PURPLE,
            Theme.Brand.PINK, new Color(0x6D28D9), 26f);
    private final Keys.Push leave = new Keys.Push(Assets.Texts.get("online.leave"), new Color(0xFF7AA8),
            Theme.Brand.RED, new Color(0xB91C1C), 18f);
    private boolean host;
    /** For a room of matched players: how many players it waits for. 0 for a room with a code. */
    private int matchSize;

    /**
     * Builds the screen, on its first page (before a room).
     */
    public OnlinePanel() {
        super(new GridBagLayout());
        content.setOpaque(false);
        arrange();
        limit(name, Player.NAME_MAX_LENGTH, false);
        limit(code, CODE_LENGTH, true);
        limit(cupCode, CODE_LENGTH, true);
        copy.addActionListener(e -> copyCode());
    }

    /** {@code true} once the tabs know what to show when they are pressed. */
    private boolean tabsWired;

    /**
     * Arranges the screen: one card in the middle with the back key in the corner.
     */
    private void arrange() {
        boolean onRoom = room != null && room.getParent() == content;
        removeAll();
        code.setFont(Theme.Fonts.baseFont(20, true));
        for (Widgets.Paragraph text : List.of(entryMessage, roomIntro, roomMessage)) {
            text.setFlexible(false);
        }
        myColor.revalidate();
        entry = entryPage();
        room = roomPage();
        seats.forEach(SeatRow::arrangeRow);
        content.removeAll();
        content.add(onRoom ? room : entry, BorderLayout.CENTER);
        setBorder(null);
        // The card of the game: the pink-purple-cyan stripe along its top and down both sides, in every language.
        JPanel card = new Keys.StripedCard(new BorderLayout(), true, true, true, new Insets(20, 30, 22, 30));
        card.add(content, BorderLayout.CENTER);
        Widgets.PageLayout.centerWithBack(this, back, card);
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    /**
     * @return the page before a room: the name and the color, the two tabs, and the part of the chosen tab
     */
    private JPanel entryPage() {
        JPanel page = new JPanel(new GridBagLayout());
        page.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);
        JPanel outer = page;
        page.add(new Widgets.Title(Assets.Texts.get("online.title"), 34), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        page.add(new Keys.Underline(150), c);

        // The player's name on a pink side and the color picker, like a player row of the New Game screen.
        JPanel nameRow = row();
        nameRow.add(you);
        nameRow.add(Keys.raised(name, Theme.Brand.PINK));
        nameRow.add(myColor);
        c.gridy++;
        c.insets = new Insets(6, 0, 4, 0);
        page.add(captioned(Assets.Texts.get("online.name"), nameRow), c);

        ButtonGroup tabs = new ButtonGroup();
        tabs.add(friendsTab);
        tabs.add(anyoneTab);
        tabs.add(tournamentTab);
        JPanel tabRow = row();
        tabRow.add(friendsTab);
        tabRow.add(anyoneTab);
        tabRow.add(tournamentTab);
        c.gridy++;
        c.insets = new Insets(8, 0, 4, 0);
        page.add(tabRow, c);
        c.gridy++;
        c.insets = new Insets(4, 0, 6, 0);
        page.add(new Keys.Rule(), c);

        friendsPart = friendsPart();
        anyonePart = anyonePart();
        tournamentPart = tournamentPart();
        tabPart.setOpaque(false);
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        page.add(tabPart, c);
        if (!tabsWired) {
            tabsWired = true;
            friendsTab.addActionListener(e -> showTab());
            anyoneTab.addActionListener(e -> showTab());
            tournamentTab.addActionListener(e -> showTab());
            friendsTab.setSelected(true);
        }
        tabPart.removeAll();
        showTab();

        c.gridy++;
        c.insets = new Insets(8, 6, 4, 0);
        page.add(entryMessage, c);
        return outer;
    }

    /**
     * @return the part of the With friends tab: Create a Room, and the code with Join Room
     */
    private JPanel friendsPart() {
        JPanel part = new JPanel(new GridBagLayout());
        part.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        JPanel createRow = row();
        createRow.add(create);
        c.insets = new Insets(8, 0, 8, 0);
        part.add(createRow, c);
        c.gridy++;
        c.insets = new Insets(4, 6, 2, 0);
        part.add(new Widgets.Paragraph(Assets.Texts.get("online.orJoin"), Theme.Fonts.SMALL, Theme.neonCyan(),
                TEXT_WIDTH), c);
        // The room code is typed in capital letters, in the middle of its field.
        JPanel joinRow = row();
        code.setFont(Theme.Fonts.baseFont(20, true));
        code.setHorizontalAlignment(SwingConstants.CENTER);
        joinRow.add(Keys.raised(code, Theme.Brand.CYAN));
        joinRow.add(join);
        c.gridy++;
        c.insets = new Insets(4, 0, 4, 0);
        part.add(captioned(Assets.Texts.get("online.codeHint"), joinRow), c);
        return part;
    }

    /**
     * @return the part of the With anyone tab: the keys of the New Game screen for the number of players and the
     *         level, and Find a Match
     */
    private JPanel anyonePart() {
        JPanel part = new JPanel(new GridBagLayout());
        part.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        ButtonGroup sizeGroup = new ButtonGroup();
        JPanel sizeKeys = row();
        boolean first = matchSizes.isEmpty();
        for (int n = Player.MIN_PLAYERS; n <= Player.MAX_PLAYERS; n++) {
            Keys.Chip chip = first ? new Keys.Chip(Assets.Texts.get("setup.playerCount", n), new Color(0xB98BFF),
                    new Color(0x7C3AED)) : matchSizes.get(n);
            if (first) {
                sizeGroup.add(chip);
                matchSizes.put(n, chip);
            }
            sizeKeys.add(chip);
        }
        if (first) {
            matchSizes.get(Player.MIN_PLAYERS).setSelected(true);
        }
        c.insets = new Insets(4, 0, 2, 0);
        part.add(captioned(Assets.Texts.get("setup.players"), sizeKeys), c);
        ButtonGroup levelGroup = new ButtonGroup();
        JPanel levelKeys = row();
        boolean firstLevels = matchLevels.isEmpty();
        for (Game.Level each : Game.Level.values()) {
            Keys.Chip chip = firstLevels ? new Keys.Chip(Assets.Texts.level(each), Theme.levelKey(each),
                    Theme.levelKeySide(each)) : matchLevels.get(each);
            if (firstLevels) {
                chip.setToolTipText(Assets.Texts.get("setup.levelHint." + each.name()));
                levelGroup.add(chip);
                matchLevels.put(each, chip);
            }
            levelKeys.add(chip);
        }
        if (firstLevels) {
            matchLevels.get(Game.Level.EASY).setSelected(true);
        }
        c.gridy++;
        c.insets = new Insets(2, 0, 4, 0);
        part.add(captioned(Assets.Texts.get("setup.level"), levelKeys), c);
        JPanel findRow = row();
        findRow.add(find);
        c.gridy++;
        c.insets = new Insets(8, 0, 4, 0);
        part.add(findRow, c);
        return part;
    }

    /**
     * @return the part of the Tournament tab: what a tournament is, the level with Create tournament, and the code
     *         with Join tournament
     */
    private JPanel tournamentPart() {
        JPanel part = new JPanel(new GridBagLayout());
        part.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 6, 2, 0);
        part.add(new Widgets.Paragraph(Assets.Texts.get("online.tournamentIntro"), Theme.Fonts.SMALL,
                Theme.neonCyan(), TEXT_WIDTH), c);
        ButtonGroup levelGroup = new ButtonGroup();
        JPanel levelKeys = row();
        boolean firstLevels = cupLevels.isEmpty();
        for (Game.Level each : Game.Level.values()) {
            Keys.Chip chip = firstLevels ? new Keys.Chip(Assets.Texts.level(each), Theme.levelKey(each),
                    Theme.levelKeySide(each)) : cupLevels.get(each);
            if (firstLevels) {
                chip.setToolTipText(Assets.Texts.get("setup.levelHint." + each.name()));
                levelGroup.add(chip);
                cupLevels.put(each, chip);
            }
            levelKeys.add(chip);
        }
        if (firstLevels) {
            cupLevels.get(Game.Level.MEDIUM).setSelected(true);
        }
        c.gridy++;
        c.insets = new Insets(2, 0, 2, 0);
        part.add(captioned(Assets.Texts.get("setup.level"), levelKeys), c);
        JPanel createRow = row();
        cupCreate.setName("tournamentCreate");
        createRow.add(cupCreate);
        c.gridy++;
        c.insets = new Insets(6, 0, 6, 0);
        part.add(createRow, c);
        JPanel joinRow = row();
        cupCode.setFont(Theme.Fonts.baseFont(20, true));
        cupCode.setHorizontalAlignment(SwingConstants.CENTER);
        cupCode.setName("tournamentCode");
        cupJoin.setName("tournamentJoin");
        joinRow.add(Keys.raised(cupCode, Theme.Brand.CYAN));
        joinRow.add(cupJoin);
        c.gridy++;
        c.insets = new Insets(4, 0, 4, 0);
        part.add(captioned(Assets.Texts.get("online.codeHint"), joinRow), c);
        return part;
    }

    /**
     * @return the level chosen on the Tournament tab
     */
    private Game.Level chosenCupLevel() {
        return cupLevels.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
                .findFirst().orElse(Game.Level.MEDIUM);
    }

    /**
     * Shows the part of the chosen tab; the card becomes as big as that part needs.
     */
    private void showTab() {
        JPanel part = tournamentTab.isSelected() ? tournamentPart : anyoneTab.isSelected() ? anyonePart
                : friendsPart;
        if (part.getParent() != tabPart) {
            tabPart.removeAll();
            tabPart.add(part, BorderLayout.CENTER);
            Assets.Texts.applyOrientation(part);
        }
        revalidate();
        repaint();
    }

    /**
     * @return the page in a room: the code, the players, the level, Start Game and Leave Room
     */
    /**
     * Puts the level keys of the room into a row; they are made the first time.
     *
     * @param row the row
     */
    private void addLevelKeys(JPanel row) {
        ButtonGroup group = new ButtonGroup();
        boolean firstLevels = levels.isEmpty();
        for (Game.Level each : Game.Level.values()) {
            Keys.Chip chip = firstLevels ? new Keys.Chip(Assets.Texts.level(each), Theme.levelKey(each),
                    Theme.levelKeySide(each)) : levels.get(each);
            if (firstLevels) {
                chip.setToolTipText(Assets.Texts.get("setup.levelHint." + each.name()));
                group.add(chip);
                levels.put(each, chip);
            }
            row.add(chip);
        }
    }

    private JPanel roomPage() {
        JPanel page = new JPanel(new GridBagLayout());
        page.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);
        JPanel outer = page;
        page.add(roomTitle, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        page.add(new Keys.Underline(150), c);

        ((FlowLayout) codeRow.getLayout()).setHgap(16);
        codeRow.add(roomCode);
        codeRow.add(copy);
        c.gridy++;
        c.insets = new Insets(4, 0, 4, 0);
        page.add(codeRow, c);
        c.gridy++;
        c.insets = new Insets(4, 6, 6, 0);
        page.add(roomIntro, c);

        c.insets = new Insets(2, 0, 2, 0);
        for (int i = 0; i < Player.MAX_PLAYERS; i++) {
            if (seats.size() <= i) {
                seats.add(new SeatRow(i, color -> onColor.accept(color)));
            }
            c.gridy++;
            page.add(seats.get(i).panel, c);
        }

        // The level keys of the New Game screen; only the host can press them.
        JPanel levelKeys = row();
        addLevelKeys(levelKeys);
        c.gridy++;
        c.insets = new Insets(8, 0, 4, 0);
        page.add(captioned(Assets.Texts.get("setup.level"), levelKeys), c);

        // Lifelines On or Off, as in the extra settings of the New Game screen; only the host sees the keys.
        JPanel lifelineKeys = row();
        if (roomLifelinesOn.getParent() == null && roomLifelinesOff.getParent() == null
                && !roomLifelinesOn.isSelected() && !roomLifelinesOff.isSelected()) {
            ButtonGroup group = new ButtonGroup();
            group.add(roomLifelinesOn);
            group.add(roomLifelinesOff);
            roomLifelinesOff.setSelected(true);
            roomLifelinesOn.setName("roomLifelinesOn");
            roomLifelinesOff.setName("roomLifelinesOff");
            roomLifelinesOn.setToolTipText(Assets.Texts.get("setup.lifelinesHint"));
        }
        lifelineKeys.add(roomLifelinesOn);
        lifelineKeys.add(roomLifelinesOff);
        roomLifelinesRow = captioned(Assets.Texts.get("setup.lifelines"), lifelineKeys);
        c.gridy++;
        c.insets = new Insets(2, 0, 4, 0);
        page.add(roomLifelinesRow, c);

        c.gridy++;
        c.insets = new Insets(8, 6, 6, 0);
        page.add(roomMessage, c);

        JPanel buttons = new JPanel(new BorderLayout(0, 0));
        buttons.setOpaque(false);
        leave.setPreferredSize(null);
        start.setPreferredSize(null);
        buttons.add(leave, BorderLayout.LINE_START);
        buttons.add(start, BorderLayout.LINE_END);
        // Phones, the same key as on the New Game screen.
        JPanel middle = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 4));
        middle.setOpaque(false);
        roomPhones.setName("roomPhonesKey");
        roomPhones.setToolTipText(Assets.Texts.get("setup.phonesTip"));
        roomPhones.setFont(Theme.Fonts.baseFont(13.5f, true));
        roomPhones.setBorder(BorderFactory.createEmptyBorder(8, 16, 9, 16));
        middle.add(roomPhones);
        buttons.add(middle, BorderLayout.CENTER);
        c.gridy++;
        c.insets = new Insets(4, 0, 0, 0);
        page.add(buttons, c);
        return outer;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        create.addActionListener(e -> listener.createRequested(name.getText().strip()));
        join.addActionListener(e -> listener.joinRequested(code.getText().strip(), name.getText().strip()));
        code.addActionListener(e -> join.doClick());
        find.addActionListener(e -> listener.matchRequested(name.getText().strip(), chosenSize(), chosenLevel()));
        cupCreate.addActionListener(e -> listener.tournamentCreateRequested(name.getText().strip(),
                chosenCupLevel()));
        cupJoin.addActionListener(e -> listener.tournamentJoinRequested(cupCode.getText().strip(),
                name.getText().strip()));
        cupCode.addActionListener(e -> cupJoin.doClick());
        levels.forEach((each, chip) -> chip.addActionListener(e -> listener.levelChosen(each)));
        roomPhones.addActionListener(e -> listener.roomPhonesChosen());
        roomLifelinesOn.addActionListener(e -> listener.lifelinesChosen(true));
        roomLifelinesOff.addActionListener(e -> listener.lifelinesChosen(false));
        start.addActionListener(e -> listener.startRequested());
        leave.addActionListener(e -> listener.leaveRequested());
        back.addActionListener(e -> listener.onlineClosed());
        onColor = listener::colorChosen;
        myColor.setOnPick(color -> {
            setMyColor(color);
            onColor.accept(color);
        });
    }

    /**
     * Shows the page before a room.
     *
     * @param playerName the name to start with (the one used last), or an empty text
     */
    public void showEntry(String playerName) {
        if (name.getText().isBlank()) {
            name.setText(playerName);
        }
        code.setText("");
        setBusy(false);
        showEntryMessage(" ", false);
        showPage(entry);
        name.requestFocusInWindow();
    }

    /**
     * Shows the color the player wishes for on the page before a room: in the picker, on the panther and around
     * the name.
     *
     * @param color the color
     */
    public void setMyColor(Player.Color color) {
        myColor.setColor(color);
        you.setColor(Theme.colorOf(color));
        name.setAccent(Theme.neonOf(color));
    }

    /**
     * @return how many players the match with anyone should have
     */
    private int chosenSize() {
        return matchSizes.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
                .findFirst().orElse(Player.MIN_PLAYERS);
    }

    /**
     * @return the level the match with anyone should have
     */
    private Game.Level chosenLevel() {
        return matchLevels.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
                .findFirst().orElse(Game.Level.EASY);
    }

    /**
     * @param busy {@code true} while the room server is asked to create, join or find a room: the fields and keys
     *             wait
     */
    public void setBusy(boolean busy) {
        name.setEnabled(!busy);
        code.setEnabled(!busy);
        create.setEnabled(!busy);
        join.setEnabled(!busy);
        find.setEnabled(!busy);
        myColor.setEnabled(!busy);
        friendsTab.setEnabled(!busy);
        anyoneTab.setEnabled(!busy);
        tournamentTab.setEnabled(!busy);
        cupCreate.setEnabled(!busy);
        cupJoin.setEnabled(!busy);
        cupCode.setEnabled(!busy);
        cupLevels.values().forEach(chip -> chip.setEnabled(!busy));
        matchSizes.values().forEach(chip -> chip.setEnabled(!busy));
        matchLevels.values().forEach(chip -> chip.setEnabled(!busy));
        if (busy) {
            showEntryMessage(Assets.Texts.get("online.connecting"), false);
        }
    }

    /**
     * Shows a line under the fields of the page before a room.
     *
     * @param text    the line
     * @param problem {@code true} to show it as a problem
     */
    public void showEntryMessage(String text, boolean problem) {
        entryMessage.setForeground(problem ? Theme.error() : Theme.textMuted());
        entryMessage.setText(text);
    }

    /**
     * Shows the page in a room.
     *
     * @param roomCodeText the code of the room
     * @param isHost       {@code true} if the player at this computer created the room
     * @param waitsFor     for a room of matched players: how many players it waits for; 0 for a room with a code
     */
    public void showRoom(String roomCodeText, boolean isHost, int waitsFor) {
        matchSize = waitsFor;
        boolean matched = waitsFor > 0;
        host = isHost && !matched;
        roomCode.setCode(roomCodeText);
        // A room of matched players has no code to tell and no host: it starts by itself when it is full.
        roomTitle.setText(Assets.Texts.get(matched ? "online.matchTitle" : "online.roomTitle"));
        codeRow.setVisible(!matched);
        roomCode.setVisible(!matched);
        copy.setVisible(!matched);
        roomIntro.setText(matched ? Assets.Texts.get("online.matchIntro", waitsFor)
                : Assets.Texts.get("online.roomIntro"));
        for (int i = 0; i < seats.size(); i++) {
            seats.get(i).panel.setVisible(!matched || i < waitsFor);
        }
        // Everyone sees the level; only the host's keys can be pressed.
        levels.values().forEach(chip -> chip.setEnabled(host));
        // A new room starts without lifelines; only the host chooses.
        roomLifelinesOff.setSelected(true);
        if (roomLifelinesRow != null) {
            roomLifelinesRow.setVisible(host);
        }
        start.setVisible(host);
        copy.setText(Assets.Texts.get("online.copy"));
        showRoomMessage(" ", false);
        showPage(room);
    }

    /**
     * Puts a page on the card.
     */
    private void showPage(JPanel page) {
        if (page.getParent() != content) {
            content.removeAll();
            content.add(page, BorderLayout.CENTER);
            Assets.Texts.applyOrientation(page);
        }
        revalidate();
        repaint();
    }

    /**
     * Shows who is in the room. Every player has the panther in the color they will play with and the corner they
     * will sit in; the seats nobody took yet wait for a player.
     *
     * @param members the players in the room, in the order of their seats
     */
    public void setMembers(List<Member> members) {
        // In a room of matched players the corners are those of the full match.
        List<Board.Seat> corners = Board.Seat.forPlayers(matchSize > 0 ? matchSize : Math.max(Player.MIN_PLAYERS,
                Math.min(Player.MAX_PLAYERS, members.size())));
        for (int i = 0; i < seats.size(); i++) {
            seats.get(i).show(i < members.size() ? members.get(i) : null, i < corners.size() ? corners.get(i) : null);
        }
        start.setEnabled(host && members.size() >= Player.MIN_PLAYERS);
        if (matchSize > 0) {
            showRoomMessage(members.size() >= matchSize ? Assets.Texts.get("online.matchStarting")
                    : Assets.Texts.get("online.matchWaiting", members.size(), matchSize), false);
        } else if (host) {
            showRoomMessage(Assets.Texts.get(members.size() >= Player.MIN_PLAYERS ? "online.readyToStart"
                    : "online.needPlayers"), false);
        } else {
            showRoomMessage(Assets.Texts.get("online.waitingForHost"), false);
        }
        revalidate();
        repaint();
    }

    /**
     * Shows the level of the match: its key is pressed down, for the host and for the others.
     *
     * @param chosen the level
     */
    public void setLevel(Game.Level chosen) {
        levels.get(chosen).setSelected(true);
        repaint();
    }

    /**
     * Shows a line above the buttons of the page in a room.
     *
     * @param text    the line
     * @param problem {@code true} to show it as a problem
     */
    public void showRoomMessage(String text, boolean problem) {
        roomMessage.setForeground(problem ? Theme.error() : Theme.neonCyan());
        roomMessage.setText(text);
    }

    /**
     * Copies the room code, so it can be pasted into a message to the friends.
     */
    private void copyCode() {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(roomCode.code), null);
            copy.setText(Assets.Texts.get("online.copied"));
        } catch (RuntimeException ex) {
            // Some systems do not let a program use the clipboard; the code is still on screen to read out.
        }
    }

    /**
     * Limits what can be typed in a field.
     *
     * @param field     the field
     * @param maxLength the most characters, as people see them
     * @param capitals  {@code true} to turn letters into capitals (a room code)
     */
    private static void limit(JTextField field, int maxLength, boolean capitals) {
        ((PlainDocument) field.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                    throws BadLocationException {
                String typed = text == null ? "" : text;
                if (capitals) {
                    typed = typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
                }
                String now = fb.getDocument().getText(0, fb.getDocument().getLength());
                String result = now.substring(0, offset) + typed + now.substring(offset + length);
                if (result.codePointCount(0, result.length()) <= maxLength) {
                    super.replace(fb, offset, length, typed, attrs);
                }
            }

            @Override
            public void insertString(FilterBypass fb, int offset, String text, AttributeSet attr)
                    throws BadLocationException {
                replace(fb, offset, 0, text, attr);
            }
        });
    }

    /**
     * @return an empty row, which keeps its parts together in its middle
     */
    private JPanel row() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
        row.setOpaque(false);
        return row;
    }

    /**
     * A row with its caption where reading starts and its parts in the middle of the card, as on the New Game
     * screen (a space as wide as the caption at the other end keeps them in the middle).
     */
    private JPanel captioned(String caption, JPanel parts) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        JLabel label = label(caption, Theme.Fonts.BOLD, Theme.text());
        Dimension size = new Dimension(CAPTION_WIDTH, 30);
        label.setPreferredSize(size);
        panel.add(label, BorderLayout.LINE_START);
        panel.add(parts, BorderLayout.CENTER);
        panel.add(Box.createRigidArea(size), BorderLayout.LINE_END);
        return panel;
    }

    /**
     * A label in the given font and color.
     */
    private static JLabel label(String value, Font font, Color color) {
        JLabel label = new JLabel(value);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    /**
     * One seat of the room, like a player row of the New Game screen: the panther in the player's color,
     * "Player n" with the corner under it, the name, and small tags (host, you, connection lost). The player at this
     * computer also has the color picker in their own row. A seat nobody took yet shows a pale panther and waits
     * for a player.
     */
    private static final class SeatRow {

        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 3));
        /** The color of a seat nobody took yet: the ready-made color of its place, pale. */
        private final Color emptyColor;
        private final SetupPanel.PantherAvatar avatar;
        private final SetupPanel.ColorPickerButton picker;
        private final JLabel corner = label(" ", Theme.Fonts.SMALL, Theme.textMuted());
        private final JLabel name = label(" ", Theme.Fonts.baseFont(19, true), Theme.text());
        private final Widgets.PillLabel hostTag = tag(Assets.Texts.get("online.host"), new Color(0xFF9F1C),
                Theme.Brand.PINK);
        private final Widgets.PillLabel youTag = tag(Assets.Texts.get("online.you"), new Color(0x14B8A6),
                Theme.Brand.BLUE);
        private final Widgets.PillLabel awayTag = tag(Assets.Texts.get("online.away"), Theme.Brand.RED,
                new Color(0xFF7AA8));

        /**
         * @param index   the seat, from 0
         * @param onColor told the color the player at this computer picks in their own row
         */
        SeatRow(int index, java.util.function.Consumer<Player.Color> onColor) {
            Player.Color preset = Player.Color.PRESETS.get(index);
            emptyColor = Theme.mix(Theme.colorOf(preset), Keys.face(), 0.78);
            avatar = new SetupPanel.PantherAvatar(emptyColor, 48);
            picker = new SetupPanel.ColorPickerButton(preset);
            picker.setOnPick(onColor);
            panel.setOpaque(false);
            // "Player n" and the corner under it both start next to the panther picture, also in Hebrew and Arabic.
            JPanel caption = new JPanel(new GridBagLayout());
            caption.setOpaque(false);
            GridBagConstraints cc = new GridBagConstraints();
            cc.gridx = 0;
            cc.gridy = 0;
            cc.weightx = 1;
            cc.anchor = GridBagConstraints.LINE_START;
            caption.add(label(Assets.Texts.get("setup.player", index + 1), Theme.Fonts.BOLD, Theme.text()), cc);
            cc.gridy++;
            caption.add(corner, cc);
            caption.setPreferredSize(new Dimension(160, 44));
            name.setPreferredSize(new Dimension(150, 30));
            panel.add(avatar);
            panel.add(caption);
            panel.add(name);
            panel.add(picker);
            panel.add(hostTag);
            panel.add(youTag);
            panel.add(awayTag);
            this.caption = caption;
        }

        /** "Player n" with the corner under it. */
        private final JPanel caption;

        /**
         * Arranges the row: the panther, the name with the corner under it, and the tags and the color key at the end.
         */
        void arrangeRow() {
            panel.removeAll();
            for (Widgets.PillLabel tag : List.of(hostTag, youTag, awayTag)) {
                tag.setFont(Theme.Fonts.comicFont(16f, tag.getText()).deriveFont(
                        Map.of(java.awt.font.TextAttribute.TRACKING, 0.04f)));
                tag.setBorder(BorderFactory.createEmptyBorder(7, 15, 7, 15));
            }
            picker.revalidate();
            corner.setPreferredSize(null);
            panel.setLayout(new FlowLayout(FlowLayout.LEADING, 8, 3));
            caption.setPreferredSize(new Dimension(160, 44));
            name.setPreferredSize(new Dimension(150, 30));
            panel.add(avatar);
            panel.add(caption);
            panel.add(name);
            panel.add(picker);
            panel.add(hostTag);
            panel.add(youTag);
            panel.add(awayTag);
            panel.revalidate();
        }

        /**
         * A tag like the Guest / Admin tag of the main menu: a glowing pill in two colors with white comic letters.
         *
         * @param text the words of the tag
         * @param from its color where reading starts
         * @param to   its color at the other end
         * @return the tag, a little smaller than on the main menu so it fits in a player row
         */
        private static Widgets.PillLabel tag(String text, Color from, Color to) {
            Widgets.PillLabel tag = new Widgets.PillLabel(text, from);
            tag.setGradient(from, to);
            tag.setFont(Theme.Fonts.comicFont(16f, text).deriveFont(
                    Map.of(java.awt.font.TextAttribute.TRACKING, 0.04f)));
            tag.setBorder(BorderFactory.createEmptyBorder(7, 15, 7, 15));
            return tag;
        }

        /**
         * Shows the player of this seat, or that the seat still waits for one.
         *
         * @param member the player, or {@code null}
         * @param seat   the corner the player will sit in, or {@code null}
         */
        void show(Member member, Board.Seat seat) {
            boolean taken = member != null;
            avatar.setColor(taken ? Theme.colorOf(member.color()) : emptyColor);
            picker.setVisible(taken && member.you());
            if (taken) {
                picker.setColor(member.color());
            }
            corner.setText(taken && seat != null ? Assets.Texts.get("setup.corner", Assets.Texts.seat(seat)) : " ");
            name.setText(taken ? member.name() : Assets.Texts.get("online.emptySeat"));
            name.setPreferredSize(new Dimension(taken ? 150 : 320, 30));
            name.setFont(taken ? Theme.Fonts.baseFont(19, true) : Theme.Fonts.BASE);

            name.setForeground(taken ? Theme.text() : Theme.textMuted());
            hostTag.setVisible(taken && member.host());
            youTag.setVisible(taken && member.you());
            awayTag.setVisible(taken && member.away());
        }
    }

    /**
     * The room code as four raised keys, one letter on each, on sides in the colors of the game. It always reads
     * left to right.
     */
    private static final class CodeKeys extends JComponent {

        private static final int KEY = 62;
        private static final int GAP = 10;
        private static final Color[] SIDES = {Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN,
                Theme.Brand.GOLD};

        private String code = "";

        /**
         * Creates the keys, still without a code.
         */
        CodeKeys() {
            setOpaque(false);
        }

        /**
         * @param newCode the code to show
         */
        void setCode(String newCode) {
            code = newCode == null ? "" : newCode;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            int keys = Math.max(CODE_LENGTH, code.length());
            return new Dimension(keys * KEY + (keys - 1) * GAP + 2, KEY + Keys.DEPTH + 3);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setStroke(new BasicStroke(2.4f));
            for (int i = 0; i < code.length(); i++) {
                double x = 1 + i * (KEY + GAP);
                Color side = SIDES[i % SIDES.length];
                RoundRectangle2D under = new RoundRectangle2D.Double(x, Keys.DEPTH + 1, KEY, KEY, 18, 18);
                g2.setColor(side);
                g2.fill(under);
                g2.setColor(Keys.outline(side));
                g2.draw(under);
                RoundRectangle2D face = new RoundRectangle2D.Double(x, 1, KEY, KEY, 18, 18);
                g2.setColor(Keys.face());
                g2.fill(face);
                g2.setColor(Keys.outline(side));
                g2.draw(face);
                String letter = code.substring(i, i + 1);
                g2.setFont(Theme.Fonts.comicFont(42f, letter));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Keys.text());
                g2.drawString(letter, (float) (x + (KEY - fm.stringWidth(letter)) / 2.0),
                        (float) (1 + (KEY - fm.getHeight()) / 2.0 + fm.getAscent()));
            }
            g2.dispose();
        }
    }
}
