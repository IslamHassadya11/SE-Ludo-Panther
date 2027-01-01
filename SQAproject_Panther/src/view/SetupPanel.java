package view;

import model.*;
import model.Player;

import javax.swing.*;
import javax.swing.JComponent;
import javax.swing.event.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List; // java.util.List, not java.awt.List
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The "New Game" setup screen (FR-09–12). The players choose how many they are and the level, then each player types
 * a name and picks any color (TD-08). Picking a color another player already has swaps the two. Corners are assigned
 * automatically and shown under each player; two players always sit in opposite corners (TD-04).
 * <p>The Additional content switch next to Start Game opens the row of extra modes inside the card. With "vs Computer"
 * chosen, some players are computer opponents ("CPU Panthers"), so one person can play alone: the row under it says
 * how many, and every player row gets a small Person / CPU switch in its name box. A CPU Panther has a name of its
 * own that cannot be changed and one of three skills, chosen under its name. The number keys and the switches follow
 * each other. Every player may be a CPU Panther: the people then only watch the game.
 *
 * <h2>When errors are shown</h2>
 * The rules themselves are checked by the model ({@link Player#setupMessages}); this screen only decides <i>when</i> to show
 * them, so players are not greeted by a wall of red text:
 * <ul>
 *     <li>a name error appears once the player has left that name field, or straight away when an edit makes the
 *         name wrong (too long, a symbol, or deleted to empty);</li>
 *     <li>it disappears as soon as the name is correct again;</li>
 *     <li>color problems appear at once, because they are caused by a deliberate pick;</li>
 *     <li>pressing Enter in a name field while the setup is incomplete shows every problem.</li>
 * </ul>
 * Start Game stays disabled until there is no problem at all (FR-12).
 */
public final class SetupPanel extends Widgets.Background {

    /**
     * Receives what happens on the setup screen. The screen asks the listener to check the input, so the rules stay in the model.
     */
    public interface Listener {

        /**
         * Start Game was pressed.
         *
         * @param level  the chosen level
         * @param setups the names and colors, in seat order
         */
        void startChosen(Game.Level level, List<Player.Setup> setups);

        /**
         * Start Game was pressed for a match that is played in the chosen way.
         *
         * @param level  the chosen level
         * @param mode   the classic game, two teams, or elimination
         * @param setups the names and colors, in seat order
         */
        default void startChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
            startChosen(level, setups);
        }

        /**
         * Told just before the match is started: whether it is played with lifelines.
         *
         * @param on {@code true} if Lifelines is switched on in the extra settings
         */
        default void lifelinesChosen(boolean on) {
        }

        /**
         * Told just before the match is started: whether a player who has to go can let the computer play on.
         *
         * @param on {@code true} if Stand-in is switched on in the extra settings
         */
        default void standInChosen(boolean on) {
        }

        /**
         * Phones was pressed, with players the match can start with: the Connect your phones screen
         * opens before the match.
         *
         * @param level  the chosen level
         * @param mode   how the match is played
         * @param setups the players
         */
        default void phonesChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
        }

        /**
         * The Tournament key of More modes was pressed: the screen Tournament at this computer opens.
         */
        default void tournamentChosen() {
        }

        /**
         * Told just before the match is started: whether it is a Chaos match.
         *
         * @param on {@code true} if the Chaos key of More modes is pressed
         */
        default void chaosChosen(boolean on) {
        }

        /**
         * The small Log in key of a row was pressed: the player of that row wants to log in to a profile.
         *
         * @param row the row, from 0
         */
        default void rowLoginChosen(int row, String typed) {
            rowLoginChosen(row);
        }

        /**
         * The Log in key of a row was pressed.
         *
         * @param row the row, from 0
         */
        default void rowLoginChosen(int row) {
        }

        /**
         * The Logged in key of a row was pressed: the player of that row wants to play without the profile.
         *
         * @param row the row, from 0
         */
        default void rowLogoutChosen(int row) {
        }

        /**
         * Back was pressed.
         */
        void setupClosed();

        /**
         * @param setups the names and colors typed so far
         * @return everything that prevents the game from starting
         */
        List<Player.SetupProblem> setupProblems(List<Player.Setup> setups);

        /**
         * @param mode   how the match will be played
         * @param setups the names and colors typed so far
         * @return everything that prevents a match of that kind from starting
         */
        default List<Player.SetupProblem> setupProblems(Game.Mode mode, List<Player.Setup> setups) {
            return setupProblems(setups);
        }

        /**
         * @param name a typed name
         * @return {@code true} if the name is acceptable
         */
        boolean isValidName(String name);
    }

    /** {@code true} while the rows show the small Log in key in their name boxes. */
    private boolean accountsOffered = true;
    /** Receives the choices of the screen; kept for the account keys of the rows. */
    private Listener listener;

    /**
     * Shows the player of a row as logged in to a profile (the name becomes the profile's and cannot be typed over),
     * or as a guest again.
     *
     * @param row         the row, from 0
     * @param profileName the name of the profile, or {@code null} for a guest
     */
    public void setRowAccount(int row, String profileName) {
        if (row >= 0 && row < rows.size()) {
            rows.get(row).setAccount(profileName);
            refreshProblems();
        }
    }

    /**
     * Gives a row the color of a logged-in player's panther.
     *
     * @param row   the row, from 0
     * @param color the color
     */
    public void setRowColor(int row, Player.Color color) {
        if (row >= 0 && row < rows.size()) {
            rows.get(row).setColor(color);
            refreshProblems();
        }
    }

    /**
     * @param row a row, from 0
     * @return {@code true} if the player of that row is shown as logged in
     */
    public boolean isRowLoggedIn(int row) {
        return row >= 0 && row < rows.size() && rows.get(row).loggedIn;
    }

    /** The setup rules of the model, handed in by the controller (see {@link #setSetupChecks}). */
    private java.util.function.Function<List<Player.Setup>, List<Player.SetupProblem>> setupChecker = s -> List.of();
    private java.util.function.Predicate<String> nameRule = n -> true;

    /** Default color per row: Green, Blue, Yellow, Red. */
    private static final int[] DEFAULT_PRESETS = {0, 2, 1, 3};
    /**
     * Default colors in the color-blind mode: Blue, Orange, White, Black. They differ in lightness and between blue and
     * orange, which every common kind of color blindness can tell apart.
     */
    private static final int[] COLOR_HELP_PRESETS = {2, 6, 10, 11};

    private final Map<Integer, Keys.Chip> countChips = new LinkedHashMap<>();
    private final Map<Game.Level, Keys.Chip> levelChips = new EnumMap<>(Game.Level.class);
    private final List<PlayerSetupRow> rows = new ArrayList<>();
    private final Widgets.Paragraph seatingHint = new Widgets.Paragraph(" ", Theme.Fonts.SMALL, Theme.neonCyan(), 620);
    private final Widgets.Paragraph messages = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.textMuted(), 620);
    /** Explains why only Easy can be chosen when the question bank cannot be read (NFR-27). */
    private final Widgets.Paragraph levelNote = new Widgets.Paragraph(" ", Theme.Fonts.SMALL, Theme.warning(), 620);
    /** Says that the admin is setting up a test game, which is not saved to the history (NFR-30). */
    /** The bar of a test game, blue to pink, with white letters. */
    private final JLabel testNote = new JLabel(Assets.Texts.get("test.setupNote"), SwingConstants.CENTER) {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setPaint(new GradientPaint(0, 0, new Color(0x2E9BFF), getWidth(), 0, new Color(0xFF4FB8)));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    };
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /**
     * START GAME: a big raised key in white comic letters on the colors of the game's stripe, pink to purple to cyan.
     * When every player is a CPU Panther it reads SPECTATE GAME.
     */
    private final Keys.Push start = new Keys.Push(Assets.Texts.get("setup.start"), Theme.Brand.PINK,
            Theme.Brand.CYAN, new Color(0x6D28D9), 26f);
    /** The title of the screen, in the letters of the PANTHER LUDO title of the main screen. */
    private final Decor.ComicTitle title = new Decor.ComicTitle(Assets.Texts.get("setup.title"), 46);
    private BiConsumer<Game.Level, List<Player.Setup>> onStart = (l, s) -> { };
    private BiConsumer<Game.Level, List<Player.Setup>> onPhones = (l, s) -> { };
    /** Phones: a white key at the start of the bottom row. */
    private final ReportParts.Pill phones = new ReportParts.Pill(Assets.Texts.get("setup.phones"), Color.WHITE);
    /** The extra mode of two teams of two (2 vs 2); it needs four players. */
    private final Keys.Chip teamsMode = new Keys.Chip(Assets.Texts.get("setup.mode.teams"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    /** The extra mode in which the slowest player goes out every few minutes. */
    private final Keys.Chip eliminationMode = new Keys.Chip(Assets.Texts.get("setup.mode.elimination"),
            new Color(0xB98BFF), new Color(0x7C3AED));
    /** Opens the row of extra modes inside the card; off, the game is a plain game of people. */
    private final Keys.Toggle additional = new Keys.Toggle(Assets.Texts.get("setup.additional"));
    /** The extra mode of playing against computer opponents. */
    private final Keys.Chip versusComputer = new Keys.Chip(Assets.Texts.get("setup.mode.computer"),
            new Color(0xB98BFF), new Color(0x7C3AED));
    /** The extra mode in which a chaos event rules a round every few rounds; it goes together with the other modes. */
    private final Keys.Chip chaosMode = new Keys.Chip(Assets.Texts.get("setup.mode.chaos"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    /** Opens the tournament at this computer; it is a way to another screen, so it never stays pressed. */
    private final Keys.Chip tournamentMode = new Keys.Chip(Assets.Texts.get("setup.mode.tournament"),
            new Color(0xFFD23F), new Color(0xD97706));
    /** How many CPU Panthers play, one key per number; shown while "vs Computer" is chosen. */
    private final Map<Integer, Keys.Chip> computerChips = new LinkedHashMap<>();
    private final ButtonGroup computerGroup = new ButtonGroup();
    /** The keys of the number of CPU Panthers, and the row that shows them under their caption. */
    private final JPanel computerKeys = computerKeys();
    private JPanel computerRow = new JPanel();
    /** The keys of the extra modes. */
    private final JPanel modeKeys = keys();
    /** The extra settings of a match with additional content: lifelines on or off, in the row under the extra modes. */
    private final Keys.Chip lifelinesOn = new Keys.Chip(Assets.Texts.get("settings.on"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private final Keys.Chip lifelinesOff = new Keys.Chip(Assets.Texts.get("settings.off"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    /** Stand-in on or off, in the same row: the computer keeps playing for a player who left. */
    private final Keys.Chip standInOn = new Keys.Chip(Assets.Texts.get("settings.on"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private final Keys.Chip standInOff = new Keys.Chip(Assets.Texts.get("settings.off"), new Color(0xB98BFF),
            new Color(0x7C3AED));
    private final JPanel extraKeys = keys();
    /** The keys of the player count and of the level. */
    private final JPanel countKeys = playerCountKeys();
    private final JPanel levelKeys = levelKeys();
    /** The box of extra modes, shown while Additional content is on. */
    private final JPanel modes = modesBox();
    /** {@code true} after Enter was pressed on an incomplete setup: from then on every problem is shown. */
    private boolean showAllProblems;

    /**
     * Builds the screen with its default values (see {@link #reset()}).
     */
    public SetupPanel() {
        super(new GridBagLayout());
        start.setMiddle(Theme.Brand.PURPLE);
        testNote.setOpaque(false);
        testNote.setForeground(Color.WHITE);
        testNote.setFont(Theme.Fonts.BOLD);
        testNote.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        testNote.setVisible(false);
        levelNote.setFont(Theme.Fonts.SMALL);
        levelNote.setForeground(Theme.warning());
        levelNote.setVisible(false);
        seatingHint.setFont(Theme.Fonts.SMALL);
        seatingHint.setForeground(Theme.neonCyan());
        messages.setFont(Theme.Fonts.BASE);
        additional.setToolTipText(Assets.Texts.get("setup.additionalTip"));
        additional.addActionListener(e -> smoothly(this::additionalChanged));
        versusComputer.addActionListener(e -> smoothly(this::modeChanged));
        for (int i = 0; i < Player.MAX_PLAYERS; i++) {
            rows.add(new PlayerSetupRow(i));
        }
        start.addActionListener(e -> {
            if (start.isEnabled()) {
                onStart.accept(selectedLevel(), collectSetups());
            }
        });
        phones.setName("phonesKey");
        phones.setToolTipText(Assets.Texts.get("setup.phonesTip"));
        phones.setFont(Theme.Fonts.baseFont(13.5f, true));
        phones.setBorder(BorderFactory.createEmptyBorder(8, 16, 9, 16));
        phones.addActionListener(e -> {
            // The same players the Start Game key would start with.
            if (start.isEnabled()) {
                onPhones.accept(selectedLevel(), collectSetups());
            }
        });
        build();
        reset();
    }

    /**
     * Arranges the screen: one card in the middle with the back key in the corner.
     */
    private void build() {
        removeAll();
        title.setTitleSize(46f);
        title.setMinimumSize(null);
        seatingHint.setForeground(Theme.neonCyan());
        seatingHint.setFont(Theme.Fonts.SMALL);
        additional.setMinimumSize(null);
        countChips.forEach((n, chip) -> chip.setText(Assets.Texts.get("setup.playerCount", n)));
        for (Widgets.Paragraph text : List.of(seatingHint, messages, levelNote)) {
            text.setFlexible(false);
        }
        countKeys.setLayout(keysLayout());
        levelKeys.setLayout(keysLayout());
        modeKeys.setLayout(keysLayout());
        computerKeys.setLayout(keysLayout());
        arrangeModes(modes);
        for (PlayerSetupRow row : rows) {
            row.arrange();
        }
        buildForComputer();
        revalidate();
        repaint();
    }

    /**
     * The screen on a computer: one card in the middle of the window.
     */
    private void buildForComputer() {
        // A card with the pink-purple-cyan stripe along its top and down both sides, in every language.
        JPanel card = new Keys.StripedCard(new GridBagLayout(), true, true, true, new Insets(20, 30, 22, 30));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);

        c.anchor = GridBagConstraints.CENTER;
        card.add(title, c);
        // A short line in the stripe colors under the title.
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        card.add(new Keys.Underline(150), c);
        c.insets = new Insets(4, 0, 4, 0);
        c.anchor = GridBagConstraints.WEST;
        c.gridy++;
        card.add(testNote, c);

        c.gridy++;
        card.add(keysRow(label(Assets.Texts.get("setup.players")), countKeys), c);
        c.gridy++;
        card.add(keysRow(label(Assets.Texts.get("setup.level")), levelKeys), c);
        c.gridy++;
        card.add(levelNote, c);
        c.gridy++;
        c.insets = new Insets(8, 0, 2, 0);
        card.add(modes, c);
        c.insets = new Insets(4, 0, 4, 0);

        c.gridy++;
        c.insets = new Insets(10, 6, 2, 0);
        card.add(seatingHint, c);
        c.insets = new Insets(2, 0, 2, 0);

        for (PlayerSetupRow row : rows) {
            c.gridy++;
            card.add(row.panel, c);
        }

        c.gridy++;
        c.insets = new Insets(10, 6, 6, 0);
        card.add(messages, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 14, 0));
        buttons.setOpaque(false);
        start.setPreferredSize(null);
        buttons.add(additional);
        buttons.add(start);
        // Phones where the row starts; Additional content and Start Game where it ends.
        JPanel lastRow = new JPanel(new BorderLayout(10, 0));
        lastRow.setOpaque(false);
        JPanel phonesHolder = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        phonesHolder.setOpaque(false);
        phonesHolder.add(phones);
        tournamentMode.setVisible(false);
        phonesHolder.add(tournamentMode);
        lastRow.add(phonesHolder, BorderLayout.LINE_START);
        lastRow.add(buttons, BorderLayout.CENTER);
        c.gridy++;
        c.insets = new Insets(4, 0, 0, 0);
        card.add(lastRow, c);

        Widgets.PageLayout.centerWithBack(this, back, card);
    }

    /**
     * @return the layout of a row of keys: together in the middle
     */
    private static LayoutManager keysLayout() {
        return new FlowLayout(FlowLayout.CENTER, 10, 4);
    }

    /**
     * @return the keys of the player count: 2, 3 or 4 (FR-09)
     */
    private JPanel playerCountKeys() {
        ButtonGroup countGroup = new ButtonGroup();
        JPanel countKeys = keys();
        for (int n = Player.MIN_PLAYERS; n <= Player.MAX_PLAYERS; n++) {
            Keys.Chip chip = new Keys.Chip(Assets.Texts.get("setup.playerCount", n), new Color(0xB98BFF),
                    new Color(0x7C3AED));
            countGroup.add(chip);
            countChips.put(n, chip);
            countKeys.add(chip);
            chip.addActionListener(e -> smoothly(this::playerCountChanged));
        }
        return countKeys;
    }

    /**
     * @return the keys of the level (FR-09); Medium and Hard need the question bank (NFR-27)
     */
    private JPanel levelKeys() {
        ButtonGroup levelGroup = new ButtonGroup();
        JPanel levelKeys = keys();
        for (Game.Level level : Game.Level.values()) {
            Keys.Chip chip = new Keys.Chip(Assets.Texts.level(level), Theme.levelKey(level),
                    Theme.levelKeySide(level));
            chip.setToolTipText(Assets.Texts.get("setup.levelHint." + level.name()));
            levelGroup.add(chip);
            levelChips.put(level, chip);
            levelKeys.add(chip);
        }
        return levelKeys;
    }

    /**
     * @return the keys of the number of CPU Panthers: 1 up to all the players of the largest game
     */
    private JPanel computerKeys() {
        JPanel keys = keys();
        for (int n = 1; n <= Player.MAX_PLAYERS; n++) {
            int wanted = n;
            Keys.Chip chip = new Keys.Chip(String.valueOf(n), new Color(0xB98BFF), new Color(0x7C3AED));
            chip.getAccessibleContext().setAccessibleName(Assets.Texts.get("setup.cpuPanthers") + " " + n);
            computerGroup.add(chip);
            computerChips.put(n, chip);
            keys.add(chip);
            chip.addActionListener(e -> {
                setComputers(wanted);
                refreshComputers();
            });
        }
        return keys;
    }

    /**
     * @return the box of extra modes: a lightly tinted panel with the modes and, under them, the number of CPU Panthers
     */
    private JPanel modesBox() {
        JPanel box = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // A light wash from purple to cyan, the colors of the game's stripe.
                Color from = new Color(0x8B, 0x5C, 0xF6, Keys.dark() ? 60 : 32);
                Color to = new Color(0x2C, 0xE5, 0xFF, Keys.dark() ? 60 : 32);
                g2.setPaint(new GradientPaint(0, 0, from, getWidth(), 0, to));
                g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 22, 22));
                g2.dispose();
            }
        };
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        teamsMode.setToolTipText(Assets.Texts.get("setup.teamsHint"));
        eliminationMode.setToolTipText(Assets.Texts.get("setup.eliminationHint"));
        teamsMode.addActionListener(e -> smoothly(() -> gameModeChanged(teamsMode)));
        eliminationMode.addActionListener(e -> smoothly(() -> gameModeChanged(eliminationMode)));
        modeKeys.add(teamsMode);
        modeKeys.add(eliminationMode);
        modeKeys.add(versusComputer);
        chaosMode.setToolTipText(Assets.Texts.get("setup.chaosHint", Game.CHAOS_GAP_MIN, Game.CHAOS_GAP_MAX));
        modeKeys.add(chaosMode);
        tournamentMode.setName("setupTournament");
        tournamentMode.setToolTipText(Assets.Texts.get("setup.mode.tournamentTip"));
        tournamentMode.addActionListener(e -> {
            tournamentMode.setSelected(false);
            if (listener != null) {
                listener.tournamentChosen();
            }
        });
        // The Tournament key opens another screen and is not a way to play this game, so it does not stand among
        // the modes: it stands beside Phones, in the last row.
        // Lifelines: the name of the setting, then On and Off; Off until the players choose otherwise.
        ButtonGroup lifelines = new ButtonGroup();
        lifelines.add(lifelinesOn);
        lifelines.add(lifelinesOff);
        lifelinesOff.setSelected(true);
        String lifelinesName = Assets.Texts.get("setup.lifelines");
        JLabel lifelinesLabel = new JLabel(lifelinesName);
        lifelinesLabel.setFont(Theme.Fonts.baseFont(14, true));
        lifelinesLabel.setForeground(Theme.text());
        lifelinesOn.setToolTipText(Assets.Texts.get("setup.lifelinesHint"));
        lifelinesOn.getAccessibleContext().setAccessibleName(lifelinesName + ": " + lifelinesOn.getText());
        lifelinesOff.getAccessibleContext().setAccessibleName(lifelinesName + ": " + lifelinesOff.getText());
        extraKeys.add(lifelinesLabel);
        extraKeys.add(lifelinesOn);
        extraKeys.add(lifelinesOff);
        // Stand-in: the same way, after a little room; Off until the players choose otherwise.
        ButtonGroup standIn = new ButtonGroup();
        standIn.add(standInOn);
        standIn.add(standInOff);
        standInOff.setSelected(true);
        String standInName = Assets.Texts.get("setup.standIn");
        JLabel standInLabel = new JLabel(standInName);
        standInLabel.setFont(Theme.Fonts.baseFont(14, true));
        standInLabel.setForeground(Theme.text());
        standInLabel.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 0));
        standInOn.setName("standInOn");
        standInOff.setName("standInOff");
        standInOn.setToolTipText(Assets.Texts.get("setup.standInHint"));
        // What the stand-in is shows over its name and over both of its keys.
        standInOff.setToolTipText(Assets.Texts.get("setup.standInHint"));
        standInLabel.setToolTipText(Assets.Texts.get("setup.standInHint"));
        standInOn.getAccessibleContext().setAccessibleName(standInName + ": " + standInOn.getText());
        standInOff.getAccessibleContext().setAccessibleName(standInName + ": " + standInOff.getText());
        extraKeys.add(standInLabel);
        extraKeys.add(standInOn);
        extraKeys.add(standInOff);
        arrangeModes(box);
        box.setVisible(false);
        return box;
    }

    /**
     * Puts the two rows into the box of extra modes, each caption before its keys.
     *
     * @param box      the box of extra modes
     */
    private void arrangeModes(JPanel box) {
        boolean shown = computerRow.isVisible() && computerRow.getParent() != null;
        box.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        String modesCaption = Assets.Texts.get("setup.moreModes");
        String computersCaption = Assets.Texts.get("setup.cpuPanthers");
        box.add(modeRow(modesCaption, modeKeys), c);
        c.gridy++;
        box.add(modeRow(Assets.Texts.get("setup.extraSettings"), extraKeys), c);
        c.gridy++;
        computerRow = modeRow(computersCaption, computerKeys);
        computerRow.setVisible(shown);
        box.add(computerRow, c);
        box.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
    }

    /**
     * A row of the box of extra modes: a small purple caption where reading starts and its keys in the middle, in
     * line with the keys of the player count and the level.
     */
    private static JPanel modeRow(String caption, JPanel keys) {
        JLabel label = new JLabel(caption);
        label.setFont(Theme.Fonts.SMALL);
        label.setForeground(Keys.dark() ? Theme.neonPurple() : Theme.Brand.DEEP_PURPLE);
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        Dimension size = new Dimension(Math.max(120, label.getPreferredSize().width + 8), 30);
        label.setPreferredSize(size);
        panel.add(label, BorderLayout.LINE_START);
        panel.add(keys, BorderLayout.CENTER);
        panel.add(javax.swing.Box.createRigidArea(size), BorderLayout.LINE_END);
        return panel;
    }

    /**
     * Additional content was switched on or off. Off, the extra modes close and the game is a plain game of people.
     */
    private void additionalChanged() {
        modes.setVisible(additional.isSelected());
        tournamentMode.setVisible(additional.isSelected());
        if (!additional.isSelected()) {
            versusComputer.setSelected(false);
            teamsMode.setSelected(false);
            eliminationMode.setSelected(false);
            chaosMode.setSelected(false);
            lifelinesOff.setSelected(true);
            gameModeChanged(null);
        }
        modeChanged();
    }

    /**
     * @return how the match will be played: two teams or elimination if that key is pressed, otherwise the classic game
     */
    private Game.Mode gameMode() {
        return teamsMode.isSelected() ? Game.Mode.TEAMS : eliminationMode.isSelected() ? Game.Mode.ELIMINATION
                : Game.Mode.CLASSIC;
    }

    /**
     * @return {@code true} if the match will be played with lifelines: Lifelines is On in the extra settings
     */
    private boolean lifelines() {
        return additional.isSelected() && lifelinesOn.isSelected();
    }

    /**
     * @return {@code true} if Stand-in is On in the extra settings: a player who has to go can let the computer play
     *         on for them
     */
    private boolean standIn() {
        return additional.isSelected() && standInOn.isSelected();
    }

    /**
     * @return {@code true} if the match will be a Chaos match: the Chaos key of More modes is pressed
     */
    private boolean chaos() {
        return additional.isSelected() && chaosMode.isSelected();
    }

    /**
     * "2 vs 2" or "Elimination" was pressed. Only one of the two can be chosen. Two teams need four players, so the
     * player count goes to four and stays there, and both partners of a team get the color of their team.
     *
     * @param pressed the key that was pressed, or {@code null} when both were dropped
     */
    private void gameModeChanged(Keys.Chip pressed) {
        if (pressed != null && pressed.isSelected()) {
            (pressed == teamsMode ? eliminationMode : teamsMode).setSelected(false);
        }
        boolean teams = teamsMode.isSelected();
        countChips.forEach((count, chip) -> chip.setEnabled(!teams || count == Game.TEAM_PLAYERS));
        if (teams) {
            countChips.get(Game.TEAM_PLAYERS).setSelected(true);
            for (int i = 0; i < Game.TEAM_PLAYERS; i++) {
                rows.get(i).setColor(Game.defaultTeamColor(i % 2));
            }
        }
        playerCountChanged();
    }

    /**
     * "vs Computer" was chosen or dropped: chosen, the last player becomes a CPU Panther; dropped, everybody is a
     * person again.
     */
    private void modeChanged() {
        if (versusComputer.isSelected()) {
            setComputers(Math.max(1, computerCount()));
        } else {
            rows.forEach(row -> row.setComputer(false));
        }
        refreshComputers();
    }

    /**
     * @return how many of the players in use are CPU Panthers
     */
    private int computerCount() {
        int count = 0;
        for (int i = 0; i < playerCount(); i++) {
            count += rows.get(i).computer ? 1 : 0;
        }
        return count;
    }

    /**
     * Makes the wanted number of players CPU Panthers: more are added from the last player upward, fewer by turning
     * the first CPU Panthers back into people.
     *
     * @param wanted how many CPU Panthers should play
     */
    private void setComputers(int wanted) {
        int count = playerCount();
        int target = Math.min(wanted, count);
        for (int i = count - 1; i >= 0 && computerCount() < target; i--) {
            rows.get(i).setComputer(true);
        }
        for (int i = 0; i < count && computerCount() > target; i++) {
            rows.get(i).setComputer(false);
        }
    }

    /**
     * Shows the state of "vs Computer" everywhere: the row with the number of CPU Panthers and its chosen key, the
     * Person / CPU switch of every player, and the hint above the players.
     */
    private void refreshComputers() {
        boolean on = versusComputer.isSelected();
        int count = playerCount();
        int computers = computerCount();
        computerRow.setVisible(on);
        computerGroup.clearSelection();
        for (Map.Entry<Integer, Keys.Chip> entry : computerChips.entrySet()) {
            entry.getValue().setEnabled(entry.getKey() <= count);
            if (entry.getKey() == computers) {
                entry.getValue().setSelected(true);
            }
        }
        for (PlayerSetupRow row : rows) {
            row.showKind(on);
        }
        String seating = Assets.Texts.get(count == 2 ? "setup.seatingTwo" : "setup.seatingMore");
        // The corner line of every player also names the team in a match of two teams.
        List<Board.Seat> seats = Board.Seat.forPlayers(count);
        for (int i = 0; i < count; i++) {
            String corner = Assets.Texts.get("setup.corner", Assets.Texts.seat(seats.get(i)));
            // With a team the line is kept short: the team, then the corner by its name alone.
            rows.get(i).showSeat(teamsMode.isSelected()
                    ? Assets.Texts.team(rows.get(i % 2).color, i % 2) + ", "
                            + Assets.Texts.seat(seats.get(i)).replace("\u200f", "")
                    : corner);
        }
        String modeHint = teamsMode.isSelected() ? Assets.Texts.get("setup.teamsHint",
                Assets.Texts.team(rows.get(0).color, 0), Assets.Texts.team(rows.get(1).color, 1))
                : eliminationMode.isSelected() ? Assets.Texts.get("setup.eliminationHint") : null;
        if (on) {
            int people = count - computers;
            String who = people == 0 ? Assets.Texts.get("setup.cpuHint.all", computers) : people == 1
                    ? computers == 1 ? Assets.Texts.get("setup.cpuHint.youOne")
                            : Assets.Texts.get("setup.cpuHint.youMany", computers)
                    : computers == 1 ? Assets.Texts.get("setup.cpuHint.playersOne", people)
                            : Assets.Texts.get("setup.cpuHint.playersMany", people, computers);
            seatingHint.setText((modeHint == null ? "" : modeHint + " ") + who + " "
                    + Assets.Texts.get("setup.pickColor"));
        } else {
            seatingHint.setText(modeHint == null ? seating : modeHint);
        }
        revalidate();
        repaint();
        refreshProblems();
    }

    /**
     * The Person / CPU switch of a player was used. Without any CPU Panther left, "vs Computer" is dropped.
     *
     * @param row the player's row
     */
    private void kindSwitched(PlayerSetupRow row) {
        row.setComputer(row.kind.secondChosen());
        if (computerCount() == 0) {
            versusComputer.setSelected(false);
        }
        refreshComputers();
    }

    /**
     * Makes a change that moves the parts of the screen (more players, the additional content, a mode, a computer
     * player). The screen shows the new arrangement at once.
     *
     * @param change makes the change
     */
    private void smoothly(Runnable change) {
        change.run();
    }

    /**
     * Takes over everything that was chosen on another New Game screen: the number of players, the level, the extra
     * modes and settings, and the name, the color, the login and the computer of every player. The screens are built
     * anew when the language or the look changes, and what the players had set must not be lost with the old screen.
     *
     * @param before the screen that is replaced, or {@code null}
     */
    public void takeChoicesOf(SetupPanel before) {
        if (before == null) {
            return;
        }
        before.countChips.forEach((count, chip) -> {
            if (chip.isSelected()) {
                countChips.get(count).setSelected(true);
            }
        });
        before.levelChips.forEach((level, chip) -> {
            if (chip.isSelected() && levelChips.get(level).isEnabled()) {
                levelChips.get(level).setSelected(true);
            }
        });
        additional.setSelected(before.additional.isSelected());
        modes.setVisible(additional.isSelected());
        tournamentMode.setVisible(additional.isSelected());
        versusComputer.setSelected(before.versusComputer.isSelected());
        teamsMode.setSelected(before.teamsMode.isSelected());
        eliminationMode.setSelected(before.eliminationMode.isSelected());
        chaosMode.setSelected(before.chaosMode.isSelected());
        (before.lifelinesOn.isSelected() ? lifelinesOn : lifelinesOff).setSelected(true);
        (before.standInOn.isSelected() ? standInOn : standInOff).setSelected(true);
        gameModeChanged(null);
        for (int i = 0; i < rows.size() && i < before.rows.size(); i++) {
            PlayerSetupRow from = before.rows.get(i);
            PlayerSetupRow to = rows.get(i);
            to.setAccount(null);
            to.setComputer(false);
            from.skillChips.forEach((skill, chip) -> {
                if (chip.isSelected()) {
                    to.skillChips.get(skill).setSelected(true);
                }
            });
            // The name a person typed; under a computer it waits until the row is a person's again.
            String typed = from.computer ? from.personName : from.name.getText();
            to.settingText = true;
            to.name.setText(from.loggedIn ? "" : typed);
            to.settingText = false;
            to.touched = from.touched;
            to.setColor(from.color);
            if (from.loggedIn && !from.computer) {
                to.setAccount(from.name.getText());
            }
            to.setComputer(from.computer);
        }
        showAllProblems = before.showAllProblems;
        refreshComputers();
        refreshProblems();
    }

    /**
     * Restores the defaults: two players, Easy level, empty names, default colors, no extra mode and no errors shown.
     */
    public void reset() {
        countChips.get(Player.MIN_PLAYERS).setSelected(true);
        levelChips.get(Game.Level.EASY).setSelected(true);
        additional.setSelected(false);
        versusComputer.setSelected(false);
        teamsMode.setSelected(false);
        eliminationMode.setSelected(false);
        chaosMode.setSelected(false);
        lifelinesOff.setSelected(true);
        countChips.values().forEach(chip -> chip.setEnabled(true));
        modes.setVisible(false);
        tournamentMode.setVisible(false);
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).clear(defaultColor(i));
        }
        showAllProblems = false;
        playerCountChanged();
    }

    /**
     * @param row a player row, from 0
     * @return the color it starts with
     */
    private static Player.Color defaultColor(int row) {
        return Player.Color.PRESETS.get((Theme.colorHelp() ? COLOR_HELP_PRESETS : DEFAULT_PRESETS)[row]);
    }

    /**
     * Shows or hides the note that this is the setup of a test game of the admin's test mode.
     *
     * @param test {@code true} for a test game
     */
    public void setTestMode(boolean test) {
        testNote.setVisible(test);
        revalidate();
    }

    /**
     * Enables only the levels that can be played. Without a readable question bank only Easy can be played, and the
     * screen says why (NFR-27).
     *
     * @param playable the levels that can be chosen
     * @param reason   why the others cannot, or {@code null}
     */
    public void setPlayableLevels(Set<Game.Level> playable, String reason) {
        for (Map.Entry<Game.Level, Keys.Chip> entry : levelChips.entrySet()) {
            entry.getValue().setEnabled(playable.contains(entry.getKey()));
        }
        if (!playable.contains(selectedLevel())) {
            levelChips.get(Game.Level.EASY).setSelected(true);
        }
        levelNote.setText(reason == null ? " " : reason);
        levelNote.setVisible(reason != null);
        revalidate();
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
        setOnStart((level, setups) -> {
            listener.lifelinesChosen(lifelines());
            listener.standInChosen(standIn());
            listener.chaosChosen(chaos());
            listener.startChosen(level, gameMode(), setups);
        });
        onPhones = (level, setups) -> {
            listener.lifelinesChosen(lifelines());
            listener.standInChosen(standIn());
            listener.chaosChosen(chaos());
            listener.phonesChosen(level, gameMode(), setups);
        };
        setOnBack(listener::setupClosed);
        setSetupChecks(setups -> listener.setupProblems(gameMode(), setups), listener::isValidName);
    }

    /**
     * @param handler called with the level and the player setups when Start Game is pressed
     */
    private void setOnStart(BiConsumer<Game.Level, List<Player.Setup>> handler) {
        this.onStart = handler;
    }

    /**
     * @param handler called when Back is pressed
     */
    private void setOnBack(Runnable handler) {
        back.addActionListener(e -> handler.run());
    }

    /**
     * The player count chosen with the chips (2–4).
     */
    private int playerCount() {
        return countChips.entrySet().stream().filter(e -> e.getValue().isSelected())
                .map(Map.Entry::getKey).findFirst().orElse(Player.MIN_PLAYERS);
    }

    /**
     * The level chosen with the chips.
     */
    private Game.Level selectedLevel() {
        return levelChips.entrySet().stream().filter(e -> e.getValue().isSelected())
                .map(Map.Entry::getKey).findFirst().orElse(Game.Level.EASY);
    }

    /**
     * Shows only the rows in use, tells each player their corner and makes sure no two rows share a color. In a match
     * of two teams the two partners share the color of their team.
     */
    private void playerCountChanged() {
        int count = playerCount();
        boolean teams = teamsMode.isSelected();
        List<Board.Seat> seats = Board.Seat.forPlayers(count);
        for (int i = 0; i < rows.size(); i++) {
            PlayerSetupRow row = rows.get(i);
            row.panel.setVisible(i < count);
            if (i < count) {
                row.showSeat(Assets.Texts.get("setup.corner", Assets.Texts.seat(seats.get(i))));
                if (!teams && usedByOtherRow(i, row.color, count)) {
                    row.setColor(firstFreePreset(count));
                }
            }
        }
        // A row that is not in use is a person again; against the computer at least one CPU Panther and one person
        // stay.
        for (int i = count; i < rows.size(); i++) {
            rows.get(i).setComputer(false);
        }
        if (versusComputer.isSelected()) {
            setComputers(Math.max(1, computerCount()));
        }
        refreshComputers();
    }

    /**
     * A player picked a color; if another player had it, that player gets this player's old color (a swap). In a
     * match of two teams the color is picked for the whole team.
     */
    private void colorPicked(int index, Player.Color color) {
        int count = playerCount();
        Player.Color previous = rows.get(index).color;
        if (teamsMode.isSelected()) {
            // Two teams: the color is the team's, so the partner gets it too; a color of the other team is swapped.
            for (int j = 0; j < count; j++) {
                boolean partner = j % 2 == index % 2;
                if (partner) {
                    rows.get(j).setColor(color);
                } else if (rows.get(j).color.rgb() == color.rgb()) {
                    rows.get(j).setColor(previous);
                }
            }
            modeChanged();
            return;
        }
        for (int j = 0; j < count; j++) {
            if (j != index && rows.get(j).color.rgb() == color.rgb()) {
                rows.get(j).setColor(previous);
            }
        }
        rows.get(index).setColor(color);
        refreshProblems();
    }

    /**
     * Whether an earlier row already uses this color.
     */
    private boolean usedByOtherRow(int index, Player.Color color, int count) {
        for (int j = 0; j < index && j < count; j++) {
            if (rows.get(j).color.rgb() == color.rgb()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The first ready-made color no visible row is using.
     */
    private Player.Color firstFreePreset(int count) {
        for (Player.Color preset : Player.Color.PRESETS) {
            boolean taken = false;
            for (int j = 0; j < count; j++) {
                taken |= rows.get(j).color.rgb() == preset.rgb();
            }
            if (!taken) {
                return preset;
            }
        }
        return Player.Color.PRESETS.get(0);
    }

    /**
     * Gives the screen the setup rules. The controller passes the model's checks in, so the screen itself holds no
     * game rules and only shows their result.
     *
     * @param checker  finds the problems of a setup
     * @param nameRule tells whether one player name is allowed
     */
    private void setSetupChecks(java.util.function.Function<List<Player.Setup>, List<Player.SetupProblem>> checker,
                               java.util.function.Predicate<String> nameRule) {
        this.setupChecker = checker;
        this.nameRule = nameRule;
        refreshProblems();
    }

    /**
     * @return {@code true} if every player of the game being set up is a CPU Panther, so the game is only watched
     */
    boolean onlyWatching() {
        List<Player.Setup> setups = collectSetups();
        return !setups.isEmpty() && setups.stream().allMatch(setup -> setup.computer() != null);
    }

    /**
     * The names and colors of the visible rows, as the model expects them.
     */
    private List<Player.Setup> collectSetups() {
        List<Player.Setup> setups = new ArrayList<>();
        for (int i = 0; i < playerCount(); i++) {
            setups.add(new Player.Setup(rows.get(i).name.getText(), rows.get(i).color, rows.get(i).computer()));
        }
        return setups;
    }

    /**
     * Re-checks the setup after every change: enables Start only when everything is valid (FR-12), outlines wrong
     * name fields in red and lists the problems that should be visible now (see the class comment).
     */
    private void refreshProblems() {
        String before = messages.getText();
        List<Player.SetupProblem> problems = setupChecker.apply(collectSetups());
        start.setEnabled(problems.isEmpty());
        // With only CPU Panthers the game is watched, and the key says so.
        boolean watching = onlyWatching();
        String startText = Assets.Texts.get(watching ? "setup.spectate" : "setup.start");
        if (!startText.equals(start.getText())) {
            start.setText(startText);
            start.revalidate();
        }

        List<Player.SetupProblem> visible = problems.stream().filter(this::shouldShow).toList();
        for (int i = 0; i < rows.size(); i++) {
            int row = i;
            rows.get(i).name.setInvalid(visible.stream()
                    .anyMatch(p -> p.nameProblem() && p.playerIndexes().contains(row)));
        }

        if (problems.isEmpty()) {
            messages.setForeground(Theme.neonCyan());
            messages.setText(Assets.Texts.get(watching ? "setup.readySpectate" : "setup.ready"));
        } else if (visible.isEmpty()) {
            messages.setForeground(Theme.textMuted());
            messages.setText(Assets.Texts.get("setup.typeNames"));
        } else {
            messages.setForeground(Theme.error());
            StringBuilder text = new StringBuilder();
            visible.forEach(p -> text.append("• ").append(Assets.Texts.problem(p)).append('\n'));
            messages.setText(text.toString().strip());
        }
        if (isShowing() && !messages.getText().equals(before)) {
            Speech.say(messages::getText);
        }
    }

    /**
     * Whether a problem should be shown yet: color problems always, name problems once the field was used.
     */
    private boolean shouldShow(Player.SetupProblem problem) {
        if (showAllProblems || !problem.nameProblem()) {
            return true;
        }
        return problem.playerIndexes().stream().anyMatch(i -> rows.get(i).touched);
    }

    /**
     * @return an empty row of keys, which keeps them together in its middle
     */
    private static JPanel keys() {
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4)) {
            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                // Keys that wrap take the width they are given and only ask for their height.
                return getLayout() instanceof Widgets.WrapLayout ? new Dimension(60, size.height) : size;
            }

            @Override
            public Dimension getMinimumSize() {
                return getLayout() instanceof Widgets.WrapLayout ? getPreferredSize() : super.getMinimumSize();
            }

            @Override
            public void setBounds(int x, int y, int width, int height) {
                boolean changed = width != getWidth();
                super.setBounds(x, y, width, height);
                if (changed && getLayout() instanceof Widgets.WrapLayout) {
                    // A new width may mean another number of rows: the keys measure their height again.
                    SwingUtilities.invokeLater(this::revalidate);
                }
            }
        };
        keys.setOpaque(false);
        return keys;
    }

    /**
     * A row of choice keys: the caption where reading starts, and the keys in the middle of the card (a space as wide
     * as the caption at the other end keeps them in the middle).
     */
    private static JPanel keysRow(JLabel caption, JPanel keys) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        Dimension size = new Dimension(90, 30);
        caption.setPreferredSize(size);
        panel.add(caption, BorderLayout.LINE_START);
        panel.add(keys, BorderLayout.CENTER);
        panel.add(javax.swing.Box.createRigidArea(size), BorderLayout.LINE_END);
        return panel;
    }

    /**
     * A bold label.
     */
    private static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.Fonts.BOLD);
        label.setForeground(Theme.text());
        return label;
    }

    /**
     * Widgets of one player row: 3D panther preview, "Player n" + corner, the name field and the color picker. Against
     * the computer the name box also holds the small Person / CPU switch, and a CPU Panther shows its locked name, a
     * CPU badge on its picture and the keys of its skill under the name.
     */
    private final class PlayerSetupRow {
        /** The row. */
        private final JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
}
        };
        private final JPanel line = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 4));
        /** "Player n" and, under it or after it, the corner of the board. */
        private final JPanel caption = new JPanel(new GridBagLayout());
        private final JLabel playerLabel;
        /** The name field on its pink side. */
        private final JComponent nameBox;
        /** The size of the name field on a computer. */
        private final Dimension boxSize;
        /** The room before the skill keys on a computer, so they start under the name box. */
        private final Component skillIndent = javax.swing.Box.createRigidArea(new Dimension(48 + 8 + 180, 1));
        private final PantherAvatar avatar = new PantherAvatar(null, 48);
        private final JLabel seat = new JLabel(" ");
        private final Widgets.TextField name = new Widgets.TextField(23, Assets.Texts.get("setup.namePlaceholder"));
        private final ColorPickerButton picker;
        private Player.Color color;
        /** {@code true} once the player typed in or left this name field; only then are its errors shown. */
        private boolean touched;
        /** {@code true} while the program itself changes the text, so that change does not count as typing. */
        private boolean settingText;
        /** Who plays in this row: a person or a CPU Panther; it sits inside the name box. */
        private final Keys.TwoWay kind = new Keys.TwoWay(Assets.Texts.get("setup.who.PERSON"),
                Assets.Texts.get("setup.who.CPU"), new Color(0xC4B5FD));
        /** The small lock after the name of a CPU Panther, whose name cannot be changed. */
        private final LockMark lock = new LockMark();
        /** The small key at the end of the name box: Log in, or Logged in for a player with a profile. */
        private final AccountKey account = new AccountKey();
        /** {@code true} while the player of this row is logged in to a profile; the name is the profile's then. */
        private boolean loggedIn;
        /** The skill of the CPU Panther of this row, one key per skill, under the name. */
        private final Map<ComputerPlayer.Skill, Keys.Chip> skillChips = new EnumMap<>(ComputerPlayer.Skill.class);
        private final JPanel skillLine = keys();
        /** {@code true} if a CPU Panther plays in this row. */
        private boolean computer;
        /** The player's number, from 1. */
        private final int number;
        /** The corner line as the screen gave it. */
        private String seatText = " ";

        /**
         * Shows the corner of the player (and the team in a match of two teams).
         *
         * @param text the corner line
         */
        void showSeat(String text) {
            seatText = text;
            seat.setText(text);
            // A corner line that is longer than its room, as in Spanish, gets smaller letters until it fits.
            Font font = Theme.Fonts.SMALL;
            while (font.getSize2D() > 9f && seat.getFontMetrics(font).stringWidth(text) > SEAT_ROOM) {
                font = font.deriveFont(font.getSize2D() - 0.5f);
            }
            seat.setFont(font);
        }

        /** The width the corner line has under the words "Player n", in pixels. */
        private static final int SEAT_ROOM = 178;

        /** The name of the person who was typed here before the row became a computer. */
        private String personName = "";

        /**
         * @param index the player's index, from 0
         */
        PlayerSetupRow(int index) {
            panel.setOpaque(false);
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            line.setOpaque(false);
            number = index + 1;
            color = defaultColor(index);
            picker = new ColorPickerButton(color);
            picker.setOnPick(picked -> colorPicked(index, picked));

            // "Player n" and the corner under it both start next to the panther picture, also in Hebrew and Arabic.
            caption.setOpaque(false);
            playerLabel = label(Assets.Texts.get("setup.player", index + 1));
            seat.setFont(Theme.Fonts.SMALL);
            seat.setForeground(Theme.textMuted());
            seat.setHorizontalAlignment(SwingConstants.LEADING);
            // The name field stands on a side in the color of the player, which changes with the player's choice.
            nameBox = Keys.raised(name, () -> Theme.colorOf(color));
            panel.add(line);
            panel.add(skillLine());
            // The switch and the lock live inside the name box: the switch at its end, the lock after the name.
            // The box keeps one size, whatever it shows: a typed name, the switch, or the bold name of a CPU Panther.
            boxSize = name.getPreferredSize();
            name.setColumns(0);
            name.setPreferredSize(boxSize);
            name.setLayout(new NameBoxLayout());
            name.add(lock);
            name.add(account);
            account.setName("rowAccount" + index);
            account.addActionListener(e -> {
                if (listener != null) {
                    if (loggedIn) {
                        listener.rowLogoutChosen(index);
                    } else {
                        // The name the player typed in the row is written in the login window already.
                        listener.rowLoginChosen(index, computer ? "" : name.getText().trim());
                    }
                }
            });
            name.setDisabledTextColor(Theme.text());
            kind.setVisible(false);
            lock.setVisible(false);
            kind.setToolTipText(Assets.Texts.get("setup.whoTip"));
            kind.getAccessibleContext().setAccessibleName(Assets.Texts.get("setup.player", number) + ", "
                    + Assets.Texts.get("setup.whoTip"));
            kind.setOnChange(() -> smoothly(() -> kindSwitched(this)));
            name.getAccessibleContext().setAccessibleName(Assets.Texts.get("setup.player", number) + ", "
                    + Assets.Texts.get("setup.namePlaceholder"));

            // Typing: a name only counts as "touched" when it is wrong, so a correct first letter shows no error,
            // while typing a 16th letter or deleting the whole name shows it immediately.
            name.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    edited();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    edited();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    edited();
                }
            });
            // Leaving the field: from now on its errors are shown.
            name.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    if (panel.isVisible()) {
                        touched = true;
                        refreshProblems();
                    }
                }
            });
            // Enter starts the game, or shows everything that is still missing.
            name.addActionListener(e -> {
                if (start.isEnabled()) {
                    start.doClick();
                } else {
                    showAllProblems = true;
                    refreshProblems();
                }
            });
            setColor(color);
        }

        /**
         * Arranges the row: the picture, "Player n" with the corner under it, the name and the color in one line.
         */
        void arrange() {
            line.removeAll();
            caption.removeAll();
            showSeat(seatText);
            playerLabel.setText(Assets.Texts.get("setup.player", number));
            Color captionColor = null;
            playerLabel.setFont(Theme.Fonts.BOLD);
            playerLabel.setForeground(captionColor != null ? captionColor : Theme.text());
            seat.setForeground(captionColor != null ? captionColor : Theme.textMuted());
            // The name field stands on its pink side.
            nameBox.add(name, BorderLayout.CENTER);
            picker.revalidate();
            skillIndent.setVisible(true);
            // The Person / CPU switch sits inside the name box.
            skillLine.removeAll();
            skillLine.setLayout(new FlowLayout(FlowLayout.LEADING, 8, 0));
            skillLine.add(skillIndent);
            for (ComputerPlayer.Skill skill : ComputerPlayer.Skill.values()) {
                    skillLine.add(skillChips.get(skill));
                }
            name.add(kind);
            refreshSkillLine();
            GridBagConstraints cc = new GridBagConstraints();
            cc.gridx = 0;
            cc.gridy = 0;
            cc.anchor = GridBagConstraints.LINE_START;
            cc.weightx = 1;
            caption.add(playerLabel, cc);
            Dimension seatSize = new Dimension(180, 20);
            seat.setMinimumSize(null);
            seat.setPreferredSize(seatSize);
            seat.setMaximumSize(seatSize);
            cc.gridy++;
            caption.add(seat, cc);
            caption.setPreferredSize(new Dimension(180, 44));
            name.setPreferredSize(boxSize);
            line.setLayout(new FlowLayout(FlowLayout.LEADING, 8, 4));
            line.add(avatar);
            line.add(caption);
            line.add(nameBox);
            line.add(picker);
            panel.setBorder(null);
            avatar.setPreferredSize(new Dimension(48, 48));
        }

        /**
         * Called after every change of the name text; decides whether its error may be shown now (see the class
         * comment).
         */
        private void edited() {
            if (!settingText && !name.getText().isEmpty()
                    && !nameRule.test(name.getText())) {
                touched = true;
            }
            if (!settingText && name.getText().isEmpty() && name.hasFocus()) {
                // The player deleted the whole name.
                touched = true;
            }
            refreshProblems();
        }

        /**
         * @return the line under the name with the three skills of a CPU Panther, starting under the name box
         */
        private JPanel skillLine() {
            skillLine.setOpaque(false);
            // As wide as the picture and the caption above it, so the keys start under the name box.
            skillLine.add(skillIndent);
            ButtonGroup group = new ButtonGroup();
            Color[] faces = {new Color(0xBBF7D0), new Color(0xBFDBFE), new Color(0xFECACA)};
            Color[] sides = {new Color(0x22C55E), new Color(0x2E8BFF), new Color(0xEF4444)};
            for (ComputerPlayer.Skill skill : ComputerPlayer.Skill.values()) {
                Keys.Chip chip = new Keys.Chip(Assets.Texts.get("setup.skill." + skill.name()),
                        faces[skill.ordinal()], sides[skill.ordinal()], true);
                chip.setToolTipText(Assets.Texts.get("setup.skillTip"));
                chip.getAccessibleContext().setAccessibleName(Assets.Texts.get("setup.player", number) + ", "
                        + Assets.Texts.get("setup.skillTip") + ": " + chip.getText());
                group.add(chip);
                skillChips.put(skill, chip);
                skillLine.add(chip);
            }
            skillChips.get(ComputerPlayer.Skill.MEDIUM).setSelected(true);
            skillLine.setVisible(false);
            return skillLine;
        }

        /**
         * Shows the line under the name when it has something to show: the skill keys of a CPU Panther.
         */
        private void refreshSkillLine() {
            Color[] faces = {new Color(0xBBF7D0), new Color(0xBFDBFE), new Color(0xFECACA)};
            skillChips.values().forEach(chip -> chip.setVisible(true));
            skillLine.setVisible(computer);
            skillLine.revalidate();
        }

        /**
         * @return the skill of the CPU Panther in this row, or {@code null} for a person
         */
        ComputerPlayer.Skill computer() {
            if (!computer) {
                return null;
            }
            return skillChips.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
                    .findFirst().orElse(ComputerPlayer.Skill.MEDIUM);
        }

        /**
         * Makes this row a CPU Panther or a person. A CPU Panther gets a name of its own that cannot be changed, so
         * the game can start at once, the CPU badge and the keys of its skill; a person gets back the name that was
         * typed before.
         *
         * @param on {@code true} for a CPU Panther
         */
        void setComputer(boolean on) {
            if (computer == on) {
                return;
            }
            computer = on;
            settingText = true;
            if (on) {
                personName = name.getText();
                // The name follows the rules of every name (FR-10), so the invisible direction mark is taken off.
                name.setText(Assets.Texts.get("setup.computerName", number).replace("\u200f", ""));
            } else {
                name.setText(personName);
            }
            settingText = false;
            touched = false;
            name.setEnabled(!on);
            name.setFont(on ? Theme.Fonts.BOLD : Theme.Fonts.BASE);
            lock.setVisible(on);
            refreshSkillLine();
            avatar.setBadge(on ? Assets.Texts.get("setup.who.CPU") : null);
            kind.showChoice(on);
            name.revalidate();
        }

        /**
         * Shows the player of this row as logged in to a profile, or as a guest again.
         *
         * @param profileName the name of the profile, or {@code null} for a guest
         */
        void setAccount(String profileName) {
            boolean in = profileName != null;
            if (in == loggedIn && (!in || profileName.equals(name.getText()))) {
                return;
            }
            loggedIn = in;
            account.showLoggedIn(in);
            if (!computer) {
                settingText = true;
                if (in) {
                    name.setText(profileName);
                }
                settingText = false;
                name.setEnabled(!in);
                name.setFont(in ? Theme.Fonts.BOLD : Theme.Fonts.BASE);
            }
            name.revalidate();
            name.repaint();
        }

        /**
         * Shows or hides the Person / CPU switch of this row.
         *
         * @param visible {@code true} while the game is played against the computer
         */
        void showKind(boolean visible) {
            kind.setVisible(visible);
            refreshSkillLine();
            name.revalidate();
            name.repaint();
        }

        /**
         * Empties the name, forgets that it was touched, sets the default color and makes the player a person again.
         */
        void clear(Player.Color defaultColor) {
            setAccount(null);
            setComputer(false);
            skillChips.get(ComputerPlayer.Skill.MEDIUM).setSelected(true);
            personName = "";
            settingText = true;
            name.setText("");
            settingText = false;
            touched = false;
            setColor(defaultColor);
        }

        /**
         * Places the Person / CPU switch at the end of the name box and the lock right after the name, and keeps the
         * typed name clear of the switch.
         */
        private final class NameBoxLayout implements LayoutManager {

            @Override
            public void addLayoutComponent(String key, Component component) {
                // Nothing to remember: the two parts are known.
            }

            @Override
            public void removeLayoutComponent(Component component) {
                // Nothing to forget.
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                return parent.getSize();
            }

            @Override
            public Dimension minimumLayoutSize(Container parent) {
                return new Dimension(0, 0);
            }

            @Override
            public void layoutContainer(Container parent) {
                boolean leftToRight = name.getComponentOrientation().isLeftToRight();
                Dimension switchSize = kind.getPreferredSize();
                boolean inside = kind.getParent() == name;
                // The account key gives way to the Person / CPU switch and to a CPU Panther.
                boolean accountShown = !(inside && kind.isVisible()) && !computer && accountsOffered;
                account.setVisible(accountShown);
                Dimension accountSize = account.getPreferredSize();
                int room = inside && kind.isVisible() ? switchSize.width + 12
                        : accountShown ? accountSize.width + 14 : 0;
                Insets wanted = new Insets(10, 14 + (leftToRight ? 0 : room), 10, 14 + (leftToRight ? room : 0));
                if (!wanted.equals(name.getInsets())) {
                    name.setBorder(BorderFactory.createEmptyBorder(wanted.top, wanted.left, wanted.bottom,
                            wanted.right));
                }
                if (inside) {
                    kind.setBounds(leftToRight ? name.getWidth() - 9 - switchSize.width : 9,
                            (name.getHeight() - switchSize.height) / 2, switchSize.width, switchSize.height);
                }
                account.setBounds(leftToRight ? name.getWidth() - 10 - accountSize.width : 10,
                        (name.getHeight() - accountSize.height) / 2, accountSize.width, accountSize.height);
                int text = name.getFontMetrics(name.getFont()).stringWidth(name.getText());
                Dimension lockSize = lock.getPreferredSize();
                int x = leftToRight ? wanted.left + text + 7 : name.getWidth() - wanted.right - text - 7 - lockSize.width;
                lock.setBounds(x, (name.getHeight() - lockSize.height) / 2, lockSize.width, lockSize.height);
            }
        }

        /**
         * Shows a new color in the picker, the panther preview and the field outline.
         */
        void setColor(Player.Color newColor) {
            color = newColor;
            picker.setColor(newColor);
            avatar.setColor(Theme.colorOf(newColor));
            name.setAccent(Theme.neonOf(newColor));
        }
    }

    /**
     * The small key at the end of a name box: a white Log in key, or a green Logged in key for a player with a
     * profile on the Panther server.
     */
    private static final class AccountKey extends JButton {

        private boolean in;

        AccountKey() {
            super(Assets.Texts.get("setup.account.logIn"));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(12, true));
            setForeground(new Color(0x24203A));
            setBorder(BorderFactory.createEmptyBorder(3, 12, 5, 12));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("setup.account.logInTip"));
        }

        void showLoggedIn(boolean loggedIn) {
            in = loggedIn;
            setText(Assets.Texts.get(loggedIn ? "setup.account.loggedIn" : "setup.account.logIn"));
            setToolTipText(Assets.Texts.get(loggedIn ? "setup.account.loggedInTip" : "setup.account.logInTip"));
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color ink = new Color(0x24203A);
            double h = getHeight() - 4;
            java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3,
                    h, 10, 10);
            g2.setColor(in ? new Color(0x15803D) : new Color(0x7C3AED));
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(1.5, 3.5, getWidth() - 3, h, 10, 10));
            g2.setColor(in ? new Color(0x4ADE80) : Color.WHITE);
            g2.fill(face);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(face);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * A small padlock, drawn after a name that cannot be changed.
     */
    private static final class LockMark extends JComponent {

        /**
         * Creates the mark in its fixed size.
         */
        LockMark() {
            setOpaque(false);
            setPreferredSize(new Dimension(12, 15));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.textMuted());
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Arc2D.Double(2.5, 1.5, 7, 9, 0, 180, Arc2D.OPEN));
            g2.fill(new RoundRectangle2D.Double(1, 6.5, 10, 7.5, 3, 3));
            g2.dispose();
        }
    }

    /**
     * Pill button showing a player's color (dot + name, NFR-05). Clicking opens a palette of named colors plus
     * "Custom color…", which accepts any color at all (TD-08).
     */
    public static final class ColorPickerButton extends JButton {

        private Player.Color color;
        private Consumer<Player.Color> onPick = c -> { };
        /**
         * @param color initial color
         */
        public ColorPickerButton(Player.Color color) {
            setFont(Theme.Fonts.BOLD);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(10, 38, 10, 32));
            setToolTipText(Assets.Texts.get("color.chooseTip"));
            addActionListener(e -> showPalette());
            setColor(color);
        }

        /**
         * @param color color to show
         */
        public void setColor(Player.Color color) {
            this.color = color;
            setText(Assets.Texts.color(color));
            revalidate();
            repaint();
        }

        /**
         * @return the shown color
         */
        public Player.Color color() {
            return color;
        }

        /**
         * @param handler called with the color the user picked
         */
        public void setOnPick(Consumer<Player.Color> handler) {
            this.onPick = handler;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(Math.max(170, d.width), Math.max(44 + Keys.DEPTH, d.height));
        }

        /**
         * Opens the pop-up with the ready-made colors and a "More colors" option for any custom color (TD-08).
         */
        private void showPalette() {
            JPopupMenu popup = new JPopupMenu();
            popup.setBackground(Theme.surface());
            popup.setBorder(BorderFactory.createLineBorder(Theme.neonPurple(), 1));
            JPanel content = new JPanel(new BorderLayout(0, 10));
            content.setBackground(Theme.surface());
            content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            JLabel title = new JLabel(Assets.Texts.get("color.pick"));
            title.setFont(Theme.Fonts.SMALL);
            title.setForeground(Theme.textMuted());
            content.add(title, BorderLayout.NORTH);

            JPanel grid = new JPanel(new GridLayout(0, 4, 6, 6));
            grid.setOpaque(false);
            for (Player.Color preset : Player.Color.PRESETS) {
                grid.add(new SwatchTile(preset, preset.rgb() == color.rgb(), () -> {
                    popup.setVisible(false);
                    pick(preset);
                }));
            }
            content.add(grid, BorderLayout.CENTER);

            Widgets.Button custom = new Widgets.Button(Assets.Texts.get("color.customButton"), Theme.neonCyan(), false);
            custom.setFont(Theme.Fonts.SMALL);
            custom.addActionListener(e -> {
                popup.setVisible(false);
                // PICK ANY COLOR in the look of the game.
                ColorPickerWindow.show(this, Theme.colorOf(color))
                        .ifPresent(chosen -> pick(Player.Color.of(chosen.getRGB())));
            });
            content.add(custom, BorderLayout.SOUTH);
            popup.add(content);
            Point at = popupLocation(popup.getPreferredSize());
            popup.show(this, at.x, at.y);
        }

        /**
         * Where the palette opens, relative to this button: below it when it fits above the Windows taskbar, otherwise
         * above it (the lower player rows), and never past the edges of the usable screen. Swing itself lets pop-ups
         * overlap the taskbar, which then hides the bottom of the palette with the "Custom color" button.
         *
         * @param size the palette's size
         * @return the palette's top-left corner, relative to this button
         */
        private Point popupLocation(Dimension size) {
            Point below = new Point(0, getHeight());
            if (!isShowing() || getGraphicsConfiguration() == null) {
                return below;
            }
            Rectangle usable = usableScreen(getGraphicsConfiguration());
            Point onScreen = getLocationOnScreen();
            int top = onScreen.y + getHeight();
            if (top + size.height > usable.y + usable.height) {
                int above = onScreen.y - size.height;
                // Above the button if there is room, otherwise as low as possible while still fully visible.
                top = above >= usable.y ? above : Math.max(usable.y, usable.y + usable.height - size.height);
            }
            int left = onScreen.x;
            if (!getComponentOrientation().isLeftToRight()) {
                left = onScreen.x + getWidth() - size.width;
            }
            left = Math.max(usable.x, Math.min(left, usable.x + usable.width - size.width));
            return new Point(left - onScreen.x, top - onScreen.y);
        }

        /**
         * @return the part of the screen not covered by the taskbar
         */
        private static Rectangle usableScreen(GraphicsConfiguration screen) {
            Rectangle bounds = screen.getBounds();
            Insets taskbar = Toolkit.getDefaultToolkit().getScreenInsets(screen);
            return new Rectangle(bounds.x + taskbar.left, bounds.y + taskbar.top,
                    bounds.width - taskbar.left - taskbar.right, bounds.height - taskbar.top - taskbar.bottom);
        }

        /**
         * Shows the chosen color and tells the setup screen.
         */
        void pick(Player.Color picked) {
            setColor(picked);
            onPick.accept(picked);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color swing = Theme.colorOf(color);
            boolean ltr = getComponentOrientation().isLeftToRight();
            // A round key on a side in a deeper shade of the color, with the arrow in a box tinted in the color.
            int arrowWidth = 34;
            Rectangle arrow = new Rectangle(ltr ? getWidth() - arrowWidth - 2 : 2, 0, arrowWidth, getHeight());
            Keys.paintKey(g2, this, swing.darker(), Theme.mix(swing, Keys.face(), 0.22), arrow, true);
            double h = getHeight() - Keys.DEPTH - 3;
            double cy = 1.5 + h / 2;
            if (isFocusOwner()) {
                g2.setColor(Keys.text());
                g2.setStroke(new java.awt.BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Double(5, 5, getWidth() - 10, h - 6, h - 6, h - 6));
            }
            // The color dot where reading starts, the name in the middle, the arrow at the other end.
            paintDot(g2, ltr ? 20 : getWidth() - 20, cy, 9, swing);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Keys.text());
            String name = getText();
            double room = getWidth() - arrowWidth - 36;
            double tx = (ltr ? 32 : arrowWidth + 4) + (room - fm.stringWidth(name)) / 2;
            g2.drawString(name, (float) tx, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            Keys.paintChevron(g2, arrow.getCenterX(), cy);
            g2.dispose();
        }

        /**
         * Glossy color ball.
         */
        static void paintDot(Graphics2D g2, double cx, double cy, double r, Color color) {
            Theme.Glow.paintHalo(g2, cx, cy, r * 2.2, Theme.neon(color), 0.6);
            g2.setPaint(new RadialGradientPaint(new Point2D.Double(cx - r * 0.35, cy - r * 0.4), (float) (r * 1.5),
                    new float[]{0f, 0.6f, 1f},
                    new Color[]{Theme.mix(color, Color.WHITE, 0.5), color, Theme.mix(color, Color.BLACK, 0.6)}));
            g2.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
            g2.setColor(Theme.alpha(Theme.neon(color), 0.8));
            g2.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
        }

        /** One palette entry: glossy dot with the color name below. */
        private static final class SwatchTile extends JComponent {
            private final Player.Color color;
            private final boolean selected;
            private boolean hover;

            /**
             * @param color    the color
             * @param selected {@code true} if it is the current choice
             * @param onClick  run when the tile is clicked
             */
            SwatchTile(Player.Color color, boolean selected, Runnable onClick) {
                this.color = color;
                this.selected = selected;
                setPreferredSize(new Dimension(70, 62));
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setToolTipText(Assets.Texts.color(color));
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        onClick.run();
                    }

                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hover = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hover = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                Color swing = Theme.colorOf(color);
                RoundRectangle2D tile = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
                if (hover || selected) {
                    g2.setColor(Theme.surfaceHighlight());
                    g2.fill(tile);
                    Theme.Glow.paintGlowStroke(g2, tile, Theme.neon(swing), 1.2f, selected ? 0.9 : 0.5);
                }
                paintDot(g2, getWidth() / 2.0, 22, 13, swing);
                g2.setFont(Theme.Fonts.SMALL);
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Theme.text());
                String name = Assets.Texts.color(color);
                g2.drawString(name, (getWidth() - fm.stringWidth(name)) / 2f, getHeight() - 8f);
                g2.dispose();
            }
        }
    }

    /**
     * A round neon panther avatar from the Panther Ludo artwork, in any color (the brand blue when no color is set).
     */
    public static final class PantherAvatar extends JComponent {

        /** Strength of the halo behind the panther, 0–1. */
        private static final double GLOW = 0.5;

        private Color color;
        private final int size;
        /** A short word on a small tag at the bottom corner, e.g. "CPU"; {@code null} for none. */
        private String badge;

        /**
         * @param color fur color, or {@code null} for the black logo panther
         * @param size  width/height in pixels
         */
        public PantherAvatar(Color color, int size) {
            this.color = color;
            this.size = size;
            setOpaque(false);
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(getPreferredSize());
            setMaximumSize(getPreferredSize());
        }

        /**
         * @param color new fur color
         */
        public void setColor(Color color) {
            this.color = color;
            repaint();
        }

        /**
         * @param badge a short word shown on a small tag at the bottom corner of the picture, or {@code null} for none
         */
        public void setBadge(String badge) {
            this.badge = badge;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, size * 0.9, color, GLOW * 0.6);
            if (badge != null) {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(Theme.Fonts.SMALL.deriveFont(9.5f));
                FontMetrics fm = g2.getFontMetrics();
                double w = fm.stringWidth(badge) + 7;
                double h = fm.getAscent() + 3;
                double x = getComponentOrientation().isLeftToRight() ? getWidth() - w - 1 : 1;
                double y = getHeight() - h - 1;
                RoundRectangle2D tag = new RoundRectangle2D.Double(x, y, w, h, 6, 6);
                g2.setColor(Theme.Brand.CYAN);
                g2.fill(tag);
                g2.setColor(Theme.Brand.INK);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(tag);
                g2.drawString(badge, (float) (x + 3.5), (float) (y + fm.getAscent() + 0.5));
            }
            g2.dispose();
        }
    }
}
