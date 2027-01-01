package controller;

import model.*;
import view.*;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * The controller of the setup screen (FR-09–12). It asks the model to check the names and colors while the players
 * type, offers only the levels that can be played, and builds the match when Start Game is pressed: a new random
 * board, the dice of the level and a fresh deck of the question bank. Then it hands the match to the
 * {@link AppController}, which shows it.
 * <p>The same screen sets up a test game of the admin's test mode (NFR-30): only the logged-in admin can open it that
 * way, the screen says so, and the match is built as a test game, which is never saved to the history.
 * <p>Singleton: the program has exactly one setup controller.
 */
public final class SetupController implements SetupPanel.Listener {

    private static SetupController uniqueInstance;

    /** The controllers this one works with; handed over by {@link #connect}. */
    private AppController app;
    private AdminController admins;

    private SetupPanel panel;
    /** {@code true} while the screen sets up a test game for the admin. */
    private boolean testMode;
    /** {@code true} if the next match is played with lifelines. */
    private boolean lifelines;
    /** {@code true} if in the next match a player who has to go can let the computer play on. */
    private boolean standIn;
    /** {@code true} if the next match is a Chaos match. */
    private boolean chaos;
    /** The match that was started last on the New Game screen and what it was started with, for a rematch. */
    private Game lastGame;
    private Game.Level lastLevel;
    private Game.Mode lastMode;
    private List<Player.Setup> lastSetups = List.of();

    /**
     * Use {@link #instance()}.
     */
    private SetupController() {
    }

    /**
     * @return the one setup controller of the program
     */
    public static synchronized SetupController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new SetupController();
        }
        return uniqueInstance;
    }

    /**
     * Hands this controller the controllers it works with. Called once by the application controller when it is
     * built.
     *
     * @param app    the application controller
     * @param admins the controller of the admin, who knows whether the admin is logged in
     */
    void connect(AppController app, AdminController admins) {
        this.app = app;
        this.admins = admins;
    }

    /**
     * Connects the controller to the setup screen (again after the window was rebuilt).
     *
     * @param panel the setup screen
     */
    void setScreen(SetupPanel panel) {
        this.panel = panel;
        panel.setListener(this);
    }

    /**
     * The setup screen was built anew, as it is when the language or the look changes: the new screen is prepared as
     * the old one was and takes over everything the players had set on it, the logins of the players as well.
     *
     * @param before the screen that was replaced
     */
    void screenReplaced(SetupPanel before) {
        open(testMode);
        panel.takeChoicesOf(before);
        showRowAccounts();
    }

    /**
     * Prepares the setup screen. Medium and Hard need the question bank; if it cannot be read, only Easy is offered and
     * the screen says why (NFR-27).
     */
    void open() {
        open(false);
    }

    /**
     * Prepares the setup screen for a normal match or for a test game of the admin's test mode.
     *
     * @param test {@code true} for a test game; refused unless the admin is logged in (NFR-30)
     */
    void open(boolean test) {
        testMode = test && admins.admin().isAdmin();
        panel.setTestMode(testMode);
        QuestionBank bank = QuestionBank.instance();
        Set<Game.Level> playable = EnumSet.noneOf(Game.Level.class);
        for (Game.Level level : Game.Level.values()) {
            if (bank.canPlay(level)) {
                playable.add(level);
            }
        }
        String reason = bank.loadProblem()
                .map(p -> Assets.Texts.get("bank.problem." + p.name()) + " " + Assets.Texts.get("bank.easyOnly"))
                .orElse(null);
        panel.setPlayableLevels(playable, reason);
        showRowAccounts();
    }

    /** The rows of New Game whose players are logged in to a profile: the row, from 0, and the name of the profile. */
    private final java.util.Map<Integer, String> rowProfiles = new java.util.TreeMap<>();

    /**
     * Shows which rows play with a profile. A player who logged out since the screen was last open is a guest again;
     * the player who is logged in on the main menu takes the first row, unless another row has that player already.
     */
    private void showRowAccounts() {
        PlayerAccountController accounts = app.playerAccount();
        rowProfiles.values().removeIf(name -> testMode || !accounts.isLoggedIn(name));
        if (!testMode) {
            accounts.profile().ifPresent(profile -> {
                if (!rowProfiles.containsValue(profile.name()) && !rowProfiles.containsKey(0)) {
                    rowProfiles.put(0, profile.name());
                    // The panther of the player has the color of the profile, also a panther of the Panther Shop.
                    panel.setRowColor(0, Player.Color.of(profile.color()));
                }
            });
        }
        for (int row = 0; row < Player.MAX_PLAYERS; row++) {
            panel.setRowAccount(row, rowProfiles.get(row));
        }
    }

    /**
     * The small Log in key of a row: a window asks for the username and the password of that player, and the row
     * plays with the profile from then on.
     */
    @Override
    public void rowLoginChosen(int row) {
        rowLoginChosen(row, "");
    }

    /**
     * The small Log in key of a row, with the name the player typed in the row: the window opens with that name
     * as the username.
     */
    @Override
    public void rowLoginChosen(int row, String typed) {
        if (testMode) {
            return;
        }
        view.RowLoginWindow.show(panel, row + 1, typed, (pane, username, password) ->
                app.playerAccount().loginOther(username, password, (profile, problem) -> {
                    if (profile == null) {
                        pane.showProblem(problem);
                        return;
                    }
                    if (rowProfiles.containsValue(profile.name())) {
                        pane.showProblem(Assets.Texts.get("setup.login.twice", profile.name()));
                        return;
                    }
                    rowProfiles.put(row, profile.name());
                    panel.setRowAccount(row, profile.name());
                    panel.setRowColor(row, Player.Color.of(profile.color()));
                    pane.close();
                }));
    }

    /**
     * The Logged in key of a row: the player of that row plays as a guest. A player who logged in through the row is
     * logged out; the player of the main menu stays logged in there.
     */
    @Override
    public void rowLogoutChosen(int row) {
        // A press on Logged in does not take the profile away at once: the player is asked first.
        String shown = rowProfiles.get(row);
        if (shown != null && !view.Popups.Message.confirm(panel, Assets.Texts.get("setup.login.leaveAsk", shown))) {
            return;
        }
        String name = rowProfiles.remove(row);
        panel.setRowAccount(row, null);
        if (name != null && app.playerAccount().profile().map(profile -> !profile.name().equals(name))
                .orElse(true)) {
            app.playerAccount().logoutOther(name);
        }
    }

    /**
     * @param setups the players of a match that starts
     * @return the names of those of them who play with a profile
     */
    private java.util.Set<String> profilePlayers(List<Player.Setup> setups) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        for (int row = 0; row < setups.size(); row++) {
            String profile = rowProfiles.get(row);
            if (profile != null && profile.equals(setups.get(row).name()) && setups.get(row).computer() == null) {
                names.add(profile);
            }
        }
        return names;
    }

    /**
     * Builds a real match: a new random board for the corners that have a player (FR-16), the dice of the level, a
     * fresh deck of the question bank and the system clock. In the admin's test mode the match is a test game.
     *
     * @param level  difficulty level
     * @param setups player names and colors, in seat order
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid
     * @throws IllegalStateException    if the level needs questions but the question bank cannot be read (NFR-27)
     */
    Game createGame(Game.Level level, List<Player.Setup> setups) {
        return createGame(level, Game.Mode.CLASSIC, setups);
    }

    /**
     * Builds a match that is played in the given way: the classic game, two teams, or elimination.
     *
     * @param level  difficulty level
     * @param mode   how the match is played
     * @param setups player names and colors, in seat order
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams are chosen without four players
     * @throws IllegalStateException    if the level needs questions but the question bank cannot be read (NFR-27)
     */
    Game createGame(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
        return createGame(level, mode, lifelines, setups);
    }

    /**
     * Creates a match as {@link #createGame(Game.Level, Game.Mode, List)} does, with or without lifelines.
     *
     * @param level     the chosen level
     * @param mode      the classic game, two teams, or elimination
     * @param lifelines {@code true} to play with lifelines
     * @param setups    player names and colors, in seat order
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams are chosen without four players
     * @throws IllegalStateException    if the level needs questions but the question bank cannot be read (NFR-27)
     */
    Game createGame(Game.Level level, Game.Mode mode, boolean lifelines, List<Player.Setup> setups) {
        if (mode == Game.Mode.TEAMS && setups.size() != Game.TEAM_PLAYERS) {
            throw new IllegalArgumentException("Two teams need " + Game.TEAM_PLAYERS + " players.");
        }
        // A cryptographically strong generator: the dice, surprises and question order cannot be predicted from
        // earlier rolls, so nobody can work out the next roll and cheat.
        RandomGenerator rng = new SecureRandom();
        QuestionBank bank = QuestionBank.instance();
        if (!bank.canPlay(level)) {
            throw new IllegalStateException("The question bank cannot be read, so only Easy can be played");
        }
        // Two teams: both partners play in the color of their team.
        boolean teams = mode == Game.Mode.TEAMS;
        List<Player.Setup> players = teams ? Game.inTeamColors(setups) : setups;
        List<String> errors = Player.setupMessages(players, teams);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errors));
        }
        if (testMode && admins.admin().isAdmin()) {
            Board board = Board.build(level, Board.Seat.forPlayers(players.size()), rng);
            admins.activityLog().record(ActivityLog.Kind.TEST_GAME, level.name(), players.size());
            Game test = Game.testGame(level, board, players, Dice.forLevel(level, rng),
                    new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), bank.newDeck(rng),
                    () -> Surprise.draw(rng), rng, Clock.systemUTC(), mode);
            test.setLifelines(lifelines);
            test.setChaos(chaos);
            return test;
        }
        // The match keeps its actions, so it can be saved and continued later (F11). A new number from a strong
        // random source is mixed into its random source before every action, so here too nobody can work out the
        // next roll.
        return SavedGame.newGame(level, mode, lifelines, chaos, players, bank.questions());
    }

    /**
     * Keeps whether the next match is played with lifelines, as chosen in the extra settings of the New Game screen.
     *
     * @param on {@code true} for a match with lifelines
     */
    @Override
    public void lifelinesChosen(boolean on) {
        lifelines = on;
    }

    /**
     * Phones on the New Game screen: the Connect your phones screen opens for these players; the
     * match starts from there.
     */
    @Override
    public void phonesChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
        app.openPhones(level, mode, setups);
    }

    /**
     * Keeps whether Stand-in is on for the next match, as chosen in the extra settings of the New Game screen.
     *
     * @param on {@code true} if a player who has to go can let the computer play on
     */
    @Override
    public void standInChosen(boolean on) {
        standIn = on;
    }

    /**
     * Keeps whether the next match is a Chaos match, as chosen in the More modes row of the New Game screen.
     *
     * @param on {@code true} for a Chaos match
     */
    @Override
    public void chaosChosen(boolean on) {
        chaos = on;
    }

    /**
     * The Tournament key of More modes: the screen Tournament at this computer opens.
     */
    @Override
    public void tournamentChosen() {
        app.openLocalTournament();
    }

    /**
     * @param setups the players of a game about to start
     * @return {@code true} if every player is a computer opponent, so the people only watch the game
     */
    static boolean onlyComputers(List<Player.Setup> setups) {
        return !setups.isEmpty() && setups.stream().allMatch(setup -> setup.computer() != null);
    }

    /**
     * Creates the match and opens the game screen. If the model refuses the input, a window explains what to fix
     * (NFR-07). A game of computer opponents only starts after the people agreed to watch it.
     */
    @Override
    public void startChosen(Game.Level level, List<Player.Setup> setups) {
        startChosen(level, Game.Mode.CLASSIC, setups);
    }

    /**
     * Like {@link #startChosen(Game.Level, List)}, for a match that is played in the chosen way.
     */
    @Override
    public void startChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
        // A game of CPU Panthers only has nobody to play it: the people are told that they will only watch.
        if (onlyComputers(setups) && !Popups.Message.confirm(panel, Assets.Texts.get("setup.viewerConfirm"))) {
            return;
        }
        Game game;
        try {
            game = createGame(level, mode, setups);
        } catch (IllegalArgumentException ex) {
            Popups.Message.error(panel, Assets.Texts.get("game.cannotStart", ex.getMessage()),
                    Assets.Texts.get("game.cannotStartFix"));
            return;
        } catch (IllegalStateException ex) {
            Popups.Message.error(panel, QuestionBank.instance().loadProblem()
                    .map(p -> Assets.Texts.get("bank.problem." + p.name()))
                    .orElse(ex.getMessage()), Assets.Texts.get("bank.easyOnly"));
            return;
        }
        lastGame = game;
        lastLevel = level;
        lastMode = mode;
        lastSetups = List.copyOf(setups);
        app.setProfilePlayers(profilePlayers(setups));
        app.startMatch(game, true);
        app.offerStandIn(standIn);
    }

    /**
     * Starts a normal match on a board of the board editor, with the given players.
     *
     * @param design the board
     * @param setups the players, in seat order
     */
    void playOnBoard(BoardDesign design, List<Player.Setup> setups) {
        QuestionBank bank = QuestionBank.instance();
        if (!bank.canPlay(design.level())) {
            Popups.Message.error(panel, bank.loadProblem().map(p -> Assets.Texts.get("bank.problem." + p.name()))
                    .orElse(Assets.Texts.get("bank.easyOnly")), Assets.Texts.get("bank.easyOnly"));
            return;
        }
        try {
            app.startMatch(SavedGame.newGame(design.level(), Game.Mode.CLASSIC, false, false, design, setups,
                    bank.questions()), true);
        } catch (IllegalArgumentException ex) {
            Popups.Message.error(panel, Assets.Texts.get("game.cannotStart", ex.getMessage()),
                    Assets.Texts.get("game.cannotStartFix"));
        }
    }

    /**
     * @param finished a match that is over
     * @return {@code true} if it was started on the New Game screen, so the same match can be started again
     */
    boolean canRematch(Game finished) {
        return finished != null && finished == lastGame;
    }

    /**
     * Rematch: starts a new match with the same players, colors, level, mode and extra settings as the last one.
     */
    void rematch() {
        if (lastGame != null) {
            startChosen(lastLevel, lastMode, lastSetups);
        }
    }

    /**
     * Back returns to the main menu.
     */
    @Override
    public void setupClosed() {
        app.showMenu();
    }

    /**
     * @return {@code true} while the setup screen prepares a test game of the admin
     */
    boolean isTestMode() {
        return testMode;
    }

    /**
     * Asks the model which rules the typed setup breaks (FR-09–11).
     */
    @Override
    public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
        return Player.setupProblems(setups);
    }

    @Override
    public List<Player.SetupProblem> setupProblems(Game.Mode mode, List<Player.Setup> setups) {
        return Player.setupProblems(setups, mode == Game.Mode.TEAMS);
    }

    /**
     * Asks the model whether a typed name is acceptable (FR-10).
     */
    @Override
    public boolean isValidName(String name) {
        return Player.isValidName(name);
    }
}
