package view;

import model.ComputerPlayer;
import model.Game;
import model.Player;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Tournament at this computer: the screen before a tournament that is played at one computer, built on the frame of
 * the online tournament screen. Two, four or eight players are chosen, each a person or the computer, each with a
 * name and the color of the panther; for every first game two lists choose who plays whom, and Shuffle mixes the
 * players. Every game is one against one. Start tournament hands the players on, game by game.
 */
public final class LocalTournamentPanel extends Widgets.Background {

    /**
     * Receives what the players do on this screen.
     */
    public interface Listener {

        /** Back was pressed. */
        void localTournamentClosed();

        /**
         * Start tournament was pressed with players the tournament can start with.
         *
         * @param level   the level of all games
         * @param inGames the players in the order of the first games: both players of game 1, then both of game 2
         */
        void localTournamentStartRequested(Game.Level level, List<Player.Setup> inGames);

        /**
         * @param players the players as they are typed and chosen now
         * @return everything that prevents the tournament from starting
         */
        List<Player.SetupProblem> localTournamentProblems(List<Player.Setup> players);
    }

    /** The most players of a tournament. */
    public static final int MOST = 8;
    private static final int[] COUNTS = {2, 4, MOST};
    private static final Color INK = ReportParts.INK;
    private static final Color PINK = new Color(0xF9A8D4);
    private static final Color LAVENDER = new Color(0xDDD6FE);
    private static final Color MINT = new Color(0xA7F3D0);
    private static final int ROW_HEIGHT = 38;

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Map<Integer, ReportParts.Pill> countPills = new java.util.LinkedHashMap<>();
    private final Map<Game.Level, ReportParts.Pill> levelPills = new EnumMap<>(Game.Level.class);
    /** Start tournament: the big key of the screen, in the middle under the players and the games. */
    private final Keys.Push start = new Keys.Push(Assets.Texts.get("tournament.start").toUpperCase(Locale.ROOT),
            Theme.Brand.PINK, Theme.Brand.CYAN, new Color(0x6D28D9), 30f);
    /** The face and the side of the three keys of the strength of a computer: green, blue and red. */
    private static final Color[] STRENGTH_FACES = {new Color(0xBBF7D0), new Color(0xBFDBFE), new Color(0xFECACA)};
    private static final Color[] STRENGTH_SIDES = {new Color(0x22C55E), new Color(0x2E8BFF), new Color(0xEF4444)};
    /** The color of the chosen Computer key; the chosen Person key is lavender. */
    private static final Color COMPUTER_CHOSEN = new Color(0x86EFAC);
    private final Widgets.Button shuffle = PlayerParts.key(Assets.Texts.get("localCup.shuffle"), new Color(0xC4B5FD),
            new Color(0x8B5CF6), 13.5f);
    private final JLabel problem = new PlayerParts.FitLabel();
    private final List<Row> rows = new ArrayList<>();
    private final List<GameBox> games = new ArrayList<>();
    /** The player of every place of the first games: places 0 and 1 play game 1, places 2 and 3 game 2. */
    private final int[] slots = new int[MOST];
    private int count = MOST;
    private Game.Level level = Game.Level.EASY;
    /** {@code true} once Start tournament was pressed: from then on the problems show while they are fixed. */
    private boolean showProblems;
    private Listener listener;

    /**
     * Builds the screen with eight players, all people, on the Easy level.
     */
    public LocalTournamentPanel() {
        super(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(18, 26, 10, 26));
        JPanel north = new JPanel(new BorderLayout(0, 6));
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

        JPanel body = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(8, 16, 8, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.anchor = GridBagConstraints.FIRST_LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weighty = 1;
        c.gridx = 0;
        c.weightx = 0.56;
        body.add(playersColumn(), c);
        c.gridx = 1;
        c.weightx = 0.44;
        c.insets = new Insets(0, 26, 0, 0);
        body.add(gamesColumn(), c);
        GridBagConstraints key = new GridBagConstraints();
        key.gridx = 0;
        key.gridy = 1;
        key.gridwidth = 2;
        key.anchor = GridBagConstraints.CENTER;
        key.insets = new Insets(10, 0, 14, 0);
        body.add(start, key);
        add(body, BorderLayout.CENTER);

        back.addActionListener(e -> {
            if (listener != null) {
                listener.localTournamentClosed();
            }
        });
        start.setName("localCupStart");
        start.addActionListener(e -> startPressed());
        shuffle.setName("localCupShuffle");
        shuffle.addActionListener(e -> shuffle(new java.security.SecureRandom()));
        reset();
        Assets.Texts.applyOrientation(this);
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(2, 8, 6, 8));
        row.add(new JLabel(Theme.iconOf("icon_ranking", 48)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float side = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("localCup.title").toUpperCase(Locale.ROOT), 34f);
        title.setAlignmentX(side);
        JLabel line = new PlayerParts.FitLabel();
        line.setText(Assets.Texts.get("localCup.line"));
        line.setFont(Theme.Fonts.baseFont(15, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 0));
        line.setAlignmentX(side);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        pills.setOpaque(false);
        for (int players : COUNTS) {
            ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.get("localCup.players", players), PINK);
            pill.setName("localCupPlayers" + players);
            pill.addActionListener(e -> choosePlayers(players));
            countPills.put(players, pill);
            pills.add(pill);
        }
        pills.add(Box.createHorizontalStrut(14));
        for (Game.Level each : Game.Level.values()) {
            ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.level(each), MINT);
            pill.setName("localCupLevel" + each.name());
            pill.addActionListener(e -> chooseLevel(each));
            levelPills.put(each, pill);
            pills.add(pill);
        }
        row.add(pills, BorderLayout.LINE_START);
        problem.setName("localCupProblem");
        problem.setFont(Theme.Fonts.baseFont(13.5f, true));
        problem.setForeground(new Color(0xDC2626));
        problem.setHorizontalAlignment(SwingConstants.TRAILING);
        row.add(problem, BorderLayout.CENTER);
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        keys.setOpaque(false);
        row.add(keys, BorderLayout.LINE_END);
        return row;
    }

    private static JLabel heading(String key) {
        String words = Assets.Texts.get(key).toUpperCase(Locale.ROOT);
        JLabel label = new JLabel(words);
        label.setFont(Theme.Fonts.comicFont(19f, words));
        label.setForeground(PlayerParts.PURPLE);
        return label;
    }

    private JPanel playersColumn() {
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        head.setOpaque(false);
        head.add(heading("localCup.thePlayers"));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        head.setPreferredSize(new Dimension(10, 34));
        column.add(head);
        for (int i = 0; i < MOST; i++) {
            Row row = new Row(i);
            rows.add(row);
            column.add(row.panel);
            column.add(Box.createVerticalStrut(9));
        }
        return column;
    }

    private JPanel gamesColumn() {
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEADING, 12, 0));
        head.setOpaque(false);
        head.add(heading("localCup.whoPlays"));
        shuffle.setBorder(BorderFactory.createEmptyBorder(7, 22, 8, 22));
        shuffle.setGradient(Theme.Brand.PURPLE, Theme.Brand.PINK);
        shuffle.setFont(Theme.Fonts.comicFont(18f, shuffle.getText()));
        head.add(shuffle);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        head.setPreferredSize(new Dimension(10, 46));
        column.add(head);
        column.add(Box.createVerticalStrut(4));
        for (int i = 0; i < MOST / 2; i++) {
            GameBox box = new GameBox(i);
            games.add(box);
            column.add(box);
            column.add(Box.createVerticalStrut(8));
        }
        return column;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the players do on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Restores the defaults: eight players, all people with empty names and the first eight colors, the Easy level,
     * game 1 for players 1 and 2, game 2 for players 3 and 4, and so on, and no problem shown.
     */
    public void reset() {
        showProblems = false;
        for (int i = 0; i < MOST; i++) {
            rows.get(i).clear(Player.Color.PRESETS.get(i));
        }
        level = Game.Level.EASY;
        choosePlayers(MOST);
        chooseLevel(Game.Level.EASY);
    }

    /**
     * @param playable the levels that can be chosen now; a level whose questions cannot be read cannot be chosen
     */
    public void setPlayableLevels(Set<Game.Level> playable) {
        levelPills.forEach((each, pill) -> pill.setEnabled(playable.contains(each)));
        if (!playable.contains(level)) {
            chooseLevel(Game.Level.EASY);
        }
    }

    /**
     * Chooses how many players the tournament has; the first games are filled again in the order of the players.
     *
     * @param players 2, 4 or 8
     */
    public void choosePlayers(int players) {
        if (!countPills.containsKey(players)) {
            return;
        }
        count = players;
        countPills.forEach((each, pill) -> pill.setChosen(each == players));
        for (int i = 0; i < MOST; i++) {
            slots[i] = i;
            rows.get(i).panel.setVisible(i < players);
        }
        for (int i = 0; i < games.size(); i++) {
            games.get(i).setVisible(i < players / 2);
        }
        refresh();
        revalidate();
        repaint();
    }

    private void chooseLevel(Game.Level chosen) {
        level = chosen;
        levelPills.forEach((each, pill) -> pill.setChosen(each == chosen));
    }

    /**
     * @return how many players the tournament has
     */
    public int playerCount() {
        return count;
    }

    /**
     * @return the chosen level
     */
    public Game.Level level() {
        return level;
    }

    /**
     * Makes a player of the list a person or the computer.
     *
     * @param player   the player, from 0
     * @param computer {@code true} for the computer
     */
    public void setComputer(int player, boolean computer) {
        rows.get(player).setComputer(computer);
        refresh();
    }

    /**
     * @param player a player, from 0
     * @param skill  how good the computer of that player is
     */
    public void setSkill(int player, ComputerPlayer.Skill skill) {
        rows.get(player).skill = skill;
        refresh();
    }

    /**
     * @param player a player, from 0
     * @param color  the color of the panther of that player
     */
    public void setColor(int player, Player.Color color) {
        rows.get(player).color = color;
        refresh();
    }

    /**
     * @param player a player, from 0
     * @param name   the name of that player
     */
    public void setPlayerName(int player, String name) {
        rows.get(player).name.setText(name);
    }

    /**
     * Puts a player into a place of a first game. The player who was there takes the place the player came from,
     * so everybody plays exactly one first game.
     *
     * @param game   the game, from 0
     * @param second {@code false} for the first player of the game, {@code true} for the second
     * @param player the player, from 0
     */
    public void pick(int game, boolean second, int player) {
        int place = game * 2 + (second ? 1 : 0);
        if (place >= count || player < 0 || player >= count) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (slots[i] == player) {
                slots[i] = slots[place];
            }
        }
        slots[place] = player;
        refresh();
    }

    /**
     * Mixes the players over the first games.
     *
     * @param random where the order comes from
     */
    public void shuffle(RandomGenerator random) {
        for (int i = count - 1; i > 0; i--) {
            int other = random.nextInt(i + 1);
            int kept = slots[i];
            slots[i] = slots[other];
            slots[other] = kept;
        }
        refresh();
    }

    /**
     * @param game a first game, from 0
     * @return the names of its two players as the lists show them
     */
    public List<String> gameNames(int game) {
        return List.of(rows.get(slots[game * 2]).shownName(), rows.get(slots[game * 2 + 1]).shownName());
    }

    /**
     * @return the problem that is shown next to Start tournament, or an empty text
     */
    public String problem() {
        return problem.getText().isBlank() ? "" : problem.getText();
    }

    /**
     * @return the players as they are typed and chosen, in the order of the list
     */
    public List<Player.Setup> players() {
        List<Player.Setup> players = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            players.add(rows.get(i).setup());
        }
        return players;
    }

    private void startPressed() {
        showProblems = true;
        if (showProblem() && listener != null) {
            List<Player.Setup> inGames = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                inGames.add(rows.get(slots[i]).setup());
            }
            listener.localTournamentStartRequested(level, inGames);
        }
    }

    /**
     * Shows the first problem of the players next to Start tournament, once Start tournament was pressed.
     *
     * @return {@code true} if there is no problem
     */
    private boolean showProblem() {
        List<Player.SetupProblem> problems = listener == null ? List.of() : listener.localTournamentProblems(players());
        for (int i = 0; i < MOST; i++) {
            int index = i;
            rows.get(i).name.setInvalid(showProblems && problems.stream().anyMatch(each -> each.nameProblem()
                    && each.playerIndexes().contains(index)));
        }
        problem.setText(showProblems && !problems.isEmpty() ? Assets.Texts.problem(problems.get(0)) : " ");
        return problems.isEmpty();
    }

    /** Brings the rows and the lists of the games up to date after a change. */
    private void refresh() {
        for (Row row : rows) {
            row.show();
        }
        for (GameBox box : games) {
            box.fill();
        }
        if (showProblems) {
            showProblem();
        }
        repaint();
    }

    /** @return the name of the strength of a computer player, as New Game names it: Rookie, Professional, Legend. */
    private static String strengthName(ComputerPlayer.Skill skill) {
        return Assets.Texts.get("setup.skill." + skill.name());
    }

    /**
     * One player of the list: the number, the panther in the color, the name, Person or Computer, the strength of
     * the computer, and the list of the color.
     */
    private final class Row {

        private final int index;
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        private final SetupPanel.PantherAvatar avatar = new SetupPanel.PantherAvatar(null, 34);
        private final Widgets.TextField name = new Widgets.TextField(0, Assets.Texts.get("setup.namePlaceholder"));
        private final ReportParts.Pill person = new ReportParts.Pill(Assets.Texts.get("localCup.person"), LAVENDER);
        private final ReportParts.Pill computerKey = new ReportParts.Pill(Assets.Texts.get("localCup.computer"),
                COMPUTER_CHOSEN);
        /** The strength of a computer as three keys, as on the New Game screen: Rookie, Professional, Legend. */
        private final List<Keys.Chip> strength = new ArrayList<>();
        private final ListKey colorKey = new ListKey(false);
        private Player.Color color;
        private boolean computer;
        private ComputerPlayer.Skill skill = ComputerPlayer.Skill.MEDIUM;
        /** The name that was typed before the row became a computer. */
        private String personName = "";
        /** {@code true} while the program itself changes the name. */
        private boolean setting;

        Row(int index) {
            this.index = index;
            panel.setOpaque(false);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_HEIGHT));
            // The number is as wide as its digit and the room around it need, so it is never cut: in a language
            // that reads from right to left every label gets room at both sides.
            JLabel number = new JLabel(String.valueOf(index + 1)) {
                @Override
                public Dimension getPreferredSize() {
                    FontMetrics fm = getFontMetrics(getFont());
                    Insets in = getInsets();
                    return new Dimension(Math.max(14, fm.stringWidth(getText()) + 4 + in.left + in.right), ROW_HEIGHT);
                }
            };
            number.setFont(Theme.Fonts.baseFont(15f, true));
            number.setForeground(PlayerParts.words());
            number.setHorizontalAlignment(SwingConstants.CENTER);
            name.setName("localCupName" + index);
            name.setFont(Theme.Fonts.baseFont(14f, true));
            name.setPreferredSize(new Dimension(150, 34));
            // The field is low: less room above and under the letters, so the tails of g, j, p, q and y are whole.
            name.setBorder(BorderFactory.createEmptyBorder(4, 14, 8, 14));
            name.setDisabledTextColor(Theme.text());
            name.getAccessibleContext().setAccessibleName(Assets.Texts.get("setup.player", index + 1) + ", "
                    + Assets.Texts.get("setup.namePlaceholder"));
            name.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    typed();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    typed();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    typed();
                }
            });
            person.setName("localCupPerson" + index);
            computerKey.setName("localCupComputer" + index);
            person.addActionListener(e -> {
                setComputer(false);
                refresh();
            });
            computerKey.addActionListener(e -> {
                setComputer(true);
                refresh();
            });
            // The strength keeps its room when it is hidden, so the lists of the colors stand in one column.
            JPanel strengthRoom = new JPanel(new FlowLayout(FlowLayout.LEADING, 3, 0));
            strengthRoom.setOpaque(false);
            ButtonGroup oneStrength = new ButtonGroup();
            for (ComputerPlayer.Skill each : ComputerPlayer.Skill.values()) {
                Keys.Chip chip = new Keys.Chip(strengthName(each), STRENGTH_FACES[each.ordinal()],
                        STRENGTH_SIDES[each.ordinal()], true);
                chip.setName("localCupStrength" + index + "_" + each.ordinal());
                chip.setToolTipText(Assets.Texts.get("localCup.strengthTip"));
                chip.setFont(person.getFont());
                chip.setBorder(BorderFactory.createEmptyBorder(6, 7, 7, 7));
                chip.addActionListener(e -> {
                    skill = each;
                    refresh();
                });
                oneStrength.add(chip);
                strength.add(chip);
                strengthRoom.add(chip);
            }
            strengthRoom.setPreferredSize(new Dimension(272, 36));
            colorKey.setName("localCupColor" + index);
            colorKey.setToolTipText(Assets.Texts.get("color.chooseTip"));
            colorKey.setPreferredSize(new Dimension(112, 34));
            colorKey.setColumns(2);
            colorKey.setChoices(() -> {
                List<Choice> choices = new ArrayList<>();
                for (Player.Color preset : Player.Color.PRESETS) {
                    choices.add(new Choice(Assets.Texts.color(preset), Theme.colorOf(preset),
                            preset.rgb() == color.rgb()));
                }
                return choices;
            }, picked -> {
                color = Player.Color.PRESETS.get(picked);
                refresh();
            });
            // Under the ready colors: any color, from the color window of the game.
            colorKey.setExtra(Assets.Texts.get("localCup.chooseColor"), () -> ColorPickerWindow.show(panel,
                    Theme.colorOf(color)).ifPresent(chosen -> {
                        color = Player.Color.of(chosen.getRGB());
                        refresh();
                    }));
            panel.add(number);
            panel.add(avatar);
            // The name stands on a line in the color of the panther, as on the New Game screen.
            panel.add(Keys.raised(name, () -> Theme.colorOf(color)));
            panel.add(person);
            panel.add(computerKey);
            panel.add(colorKey);
            panel.add(strengthRoom);
        }

        private void typed() {
            if (!setting) {
                refresh();
            }
        }

        void clear(Player.Color start) {
            color = start;
            computer = false;
            skill = ComputerPlayer.Skill.MEDIUM;
            personName = "";
            setting = true;
            name.setText("");
            setting = false;
            name.setEnabled(true);
        }

        void setComputer(boolean on) {
            if (computer == on) {
                return;
            }
            computer = on;
            setting = true;
            if (on) {
                // The computer has its own name, which cannot be changed, as on the New Game screen.
                personName = name.getText();
                name.setText(Assets.Texts.get("setup.computerName", index + 1).replace("\u200f", ""));
            } else {
                name.setText(personName);
            }
            setting = false;
            name.setEnabled(!on);
        }

        void show() {
            person.setChosen(!computer);
            computerKey.setChosen(computer);
            for (int i = 0; i < strength.size(); i++) {
                strength.get(i).setVisible(computer);
                strength.get(i).setSelected(i == skill.ordinal());
            }
            colorKey.show(Assets.Texts.color(color), Theme.colorOf(color));
            avatar.setColor(Theme.colorOf(color));
            name.setAccent(Theme.colorOf(color));
        }

        Player.Setup setup() {
            return new Player.Setup(name.getText(), color, computer ? skill : null);
        }

        /** @return the name as the lists of the games show it: the typed name, or Player n while it is empty. */
        String shownName() {
            String typed = name.getText().strip();
            return typed.isEmpty() ? Assets.Texts.get("setup.player", index + 1) : typed;
        }
    }

    /**
     * One first game: its number, and two lists that choose its two players.
     */
    private final class GameBox extends JPanel {

        private final int index;
        private final ListKey first = new ListKey(true);
        private final ListKey second = new ListKey(true);

        GameBox(int index) {
            super(new GridBagLayout());
            this.index = index;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(6, 12, 9, 14));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = 3;
            c.anchor = GridBagConstraints.LINE_START;
            String words = Assets.Texts.get("localCup.game", index + 1).toUpperCase(Locale.ROOT);
            JLabel title = new JLabel(words);
            title.setFont(Theme.Fonts.comicFont(14f, words));
            title.setForeground(PlayerParts.PURPLE);
            add(title, c);
            c.gridy = 1;
            c.gridwidth = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(3, 0, 0, 0);
            add(first, c);
            String versus = Assets.Texts.get("localCup.vs");
            JLabel vs = new JLabel(versus);
            vs.setFont(Theme.Fonts.comicFont(16f, versus));
            vs.setForeground(new Color(0xDB2777));
            c.gridx = 1;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            c.insets = new Insets(3, 10, 0, 10);
            add(vs, c);
            c.gridx = 2;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(3, 0, 0, 0);
            add(second, c);
            for (ListKey key : new ListKey[]{first, second}) {
                boolean isSecond = key == second;
                key.setName("localCupGame" + index + (isSecond ? "b" : "a"));
                key.setPreferredSize(new Dimension(170, 34));
                key.setChoices(() -> {
                    List<Choice> choices = new ArrayList<>();
                    int now = slots[index * 2 + (isSecond ? 1 : 0)];
                    for (int i = 0; i < count; i++) {
                        choices.add(new Choice(rows.get(i).shownName(), Theme.colorOf(rows.get(i).color), i == now));
                    }
                    return choices;
                }, picked -> pick(index, isSecond, picked));
            }
        }

        void fill() {
            Row a = rows.get(slots[index * 2]);
            Row b = rows.get(slots[index * 2 + 1]);
            first.show(a.shownName(), Theme.colorOf(a.color));
            second.show(b.shownName(), Theme.colorOf(b.color));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 6, getHeight() - 6, 12, 12);
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(4.5, 4.5, getWidth() - 6, getHeight() - 6, 12, 12));
            g2.setColor(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /** One line of a list: its words, the color before them (or none), and whether it is the chosen one. */
    private record Choice(String text, Color color, boolean chosen) {
    }

    /**
     * A key that shows what is chosen and opens a list under it: a white pill with the color of a panther (a
     * panther picture or a dot), the words, and a small arrow.
     */
    private static final class ListKey extends JButton {

        /** {@code true}: the color shows as a panther picture; {@code false}: as a dot. */
        private final boolean panther;
        private Color color;
        private Supplier<List<Choice>> choices = List::of;
        private IntConsumer picked = index -> { };
        private String extraWords;
        private Runnable extra;
        private int columns = 1;
        private JPopupMenu list;

        ListKey(boolean panther) {
            this.panther = panther;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(13.5f, true));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> open());
        }

        void setChoices(Supplier<List<Choice>> from, IntConsumer told) {
            choices = from;
            picked = told;
        }

        void setExtra(String words, Runnable pressed) {
            extraWords = words;
            extra = pressed;
        }

        void setColumns(int inColumns) {
            columns = inColumns;
        }

        void show(String words, Color shown) {
            setText(words);
            color = shown;
            repaint();
        }

        /** Presses a line of the list, as a player does. */
        void choose(int index) {
            picked.accept(index);
        }

        private void open() {
            if (!isShowing()) {
                return;
            }
            list = new JPopupMenu();
            list.setBorder(BorderFactory.createEmptyBorder());
            JPanel panel = new JPanel(new BorderLayout(0, 6));
            panel.setBackground(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(INK, 2, true),
                    BorderFactory.createEmptyBorder(6, 6, 6, 6)));
            JPanel lines = new JPanel(new GridLayout(0, columns, 4, 2));
            lines.setOpaque(false);
            List<Choice> now = choices.get();
            for (int i = 0; i < now.size(); i++) {
                int index = i;
                Line line = new Line(now.get(i), panther);
                line.setName(getName() + " " + i);
                line.addActionListener(e -> {
                    list.setVisible(false);
                    picked.accept(index);
                });
                lines.add(line);
            }
            panel.add(lines, BorderLayout.CENTER);
            if (extra != null) {
                ReportParts.Pill more = new ReportParts.Pill(extraWords, LAVENDER);
                more.setName(getName() + " more");
                more.addActionListener(e -> {
                    list.setVisible(false);
                    extra.run();
                });
                JPanel foot = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
                foot.setOpaque(false);
                foot.add(more);
                panel.add(foot, BorderLayout.SOUTH);
            }
            panel.applyComponentOrientation(getComponentOrientation());
            list.add(panel);
            int wide = Math.max(getWidth(), panel.getPreferredSize().width);
            panel.setPreferredSize(new Dimension(wide, panel.getPreferredSize().height));
            list.show(this, getComponentOrientation().isLeftToRight() ? 0 : getWidth() - wide, getHeight() + 2);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double h = getHeight() - 3;
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, 14, 14);
            g2.setColor(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double cy = getHeight() / 2.0;
            // The arrow at the end of the key.
            double ax = ltr ? getWidth() - 21 : 12;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(ax, cy - 2.5);
            arrow.lineTo(ax + 4.5, cy + 2.5);
            arrow.lineTo(ax + 9, cy - 2.5);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(arrow);
            paintChoice(g2, getText(), color, panther, getFont(), ltr, 8, getWidth() - 26, getHeight(),
                    Keys.dark() ? Color.WHITE : INK);
            g2.dispose();
        }
    }

    /**
     * Paints the color and the words of a choice between two edges; words longer than their room get smaller.
     */
    private static void paintChoice(Graphics2D g2, String words, Color color, boolean panther, Font font,
                                    boolean ltr, double from, double to, double height, Color ink) {
        double cy = height / 2.0;
        double mark = color == null ? 0 : panther ? 24 : 14;
        if (color != null) {
            double cx = ltr ? from + mark / 2 : to - mark / 2;
            if (panther) {
                Theme.Panther.paintAvatar(g2, cx, cy, mark, color, 0);
            } else {
                Ellipse2D dot = new Ellipse2D.Double(cx - mark / 2, cy - mark / 2, mark, mark);
                g2.setColor(color);
                g2.fill(dot);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(dot);
            }
        }
        double gap = color == null ? 2 : 6;
        double room = to - from - mark - gap;
        FontMetrics fm = g2.getFontMetrics(font);
        while (fm.stringWidth(words) > room && font.getSize2D() > 9f) {
            font = font.deriveFont(font.getSize2D() - 0.5f);
            fm = g2.getFontMetrics(font);
        }
        g2.setFont(font);
        g2.setColor(ink);
        double x = ltr ? from + mark + gap : to - mark - gap - fm.stringWidth(words);
        g2.drawString(words, (float) x, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    /**
     * One line of an open list.
     */
    private static final class Line extends JButton {

        private final Choice choice;
        private final boolean panther;

        Line(Choice choice, boolean panther) {
            super(choice.text());
            this.choice = choice;
            this.panther = panther;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setFont(Theme.Fonts.baseFont(13.5f, true));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(getText()) + (choice.color() == null ? 24
                    : panther ? 54 : 44), 30);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean over = getModel().isRollover() || isFocusOwner();
            if (choice.chosen() || over) {
                g2.setColor(choice.chosen() ? LAVENDER : Keys.dark() ? new Color(0x3B3760) : new Color(0xF3F0FF));
                g2.fill(new RoundRectangle2D.Double(0, 1, getWidth(), getHeight() - 2, 10, 10));
            }
            paintChoice(g2, getText(), choice.color(), panther, getFont(), getComponentOrientation().isLeftToRight(),
                    8, getWidth() - 8, getHeight(), choice.chosen() || !Keys.dark() ? INK : Color.WHITE);
            g2.dispose();
        }
    }

    /**
     * Presses a line of the list of a key of this screen, as a player does.
     *
     * @param key   the name of the key
     * @param index the line, from 0
     */
    void chooseInList(String key, int index) {
        for (Component each : allOf(this)) {
            if (each instanceof ListKey list && key.equals(list.getName())) {
                list.choose(index);
            }
        }
    }

    private static List<Component> allOf(Container root) {
        List<Component> all = new ArrayList<>();
        for (Component each : root.getComponents()) {
            all.add(each);
            if (each instanceof Container inner) {
                all.addAll(allOf(inner));
            }
        }
        return all;
    }
}
