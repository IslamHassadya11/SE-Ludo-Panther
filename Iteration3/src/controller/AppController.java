package controller;

import model.*;
import view.*;

import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The coordinator of the program: it starts it, creates all screens, switches between them and gives each screen to
 * its controller. It handles the welcome screen, the main menu, Settings, the game history and the game-over screen
 * itself; the setup screen belongs to the {@link SetupController}, the game screen to the {@link GameController} and
 * the admin screens to the {@link AdminController}.
 * <ul>
 *     <li>The program opens on the welcome screen (TD-09): guests play without logging in;
 *         the administrator logs in and additionally sees Question Management.</li>
 *     <li>The Settings choices (appearance, language (FR-06), turn timer (FR-30), sound and the comic effects) are kept
 *         by the model ({@link Settings}), which saves them in {@code data/settings.properties}; this controller
 *         writes every change to the model first and then applies it to the screens.</li>
 *     <li>Screens read their colors and texts when they are built, so changing the appearance or the language
 *         rebuilds the window; a running match moves to the rebuilt window.</li>
 *     <li>Finished games are saved to the game history (FR-56, FR-69) and shown newest first (FR-57). Test games of
 *         the admin's test mode are never saved (NFR-30).</li>
 * </ul>
 * Singleton: the program has exactly one application controller.
 */
public final class AppController implements WelcomePanel.Listener, MenuPanel.Listener,
        SettingsPanel.Listener, HistoryPanel.Listener, GameOverPanel.Listener {

    /** How many players the "hall of fame" of the main menu shows. */
    private static final int HALL_OF_FAME_PLACES = 3;

    /**
     * The screens of the program. This controller shows one of them at a time in the main window.
     */
    enum Screen {
        /** The welcome screen: continue as a guest or log in as the admin. */
        WELCOME,
        /** The main menu. */
        MENU,
        /** The setup of a new game: players, names, colors and level. */
        SETUP,
        /** The game screen with the board. */
        GAME,
        /** The game-over screen with the ranking and the statistics. */
        GAME_OVER,
        /** The game history. */
        HISTORY,
        /** The login of the admin. */
        ADMIN_LOGIN,
        /** Question Management. */
        ADMIN_HOME,
        /** Edit Profile of the admin. */
        PROFILE,
        /** The settings. */
        SETTINGS,
        /** Play Online: create or join a room and wait for the start. */
        ONLINE
    }

    private static AppController uniqueInstance;

    /** The controllers this one works with; it connects all of them when it is built. */
    private AdminController adminController;
    private GameController gameController;
    private SetupController setupController;
    private TestModeController testModeController;
    private OnlineController onlineController;

    /** Finished games and the next game ID (FR-56, FR-69). */
    private final GameHistory history = new GameHistory(Settings.dataDirectory());
    /** The games of the additional game modes, in a file of their own next to the course's history file. */
    private final GameHistory additionalHistory = new GameHistory(Settings.dataDirectory(), true);
    /** The achievements of the players, kept between games (F24). */
    private final Achievements achievements = new Achievements(Settings.dataDirectory());
    /** The tutorial (round 2, F20). */
    private final TutorialController tutorial = new TutorialController(this);

    /**
     * The Settings choices of the players. This object of the model is their one owner: a change is written here
     * first and then shown on the screens, and it is what is saved.
     */
    private Settings choices = Settings.load(Settings.dataDirectory());

    private MainFrame frame;
    private SettingsPanel settings;
    private WelcomePanel welcome;
    private MenuPanel menu;
    private SetupPanel setup;
    private GamePanel gamePanel;
    private GameOverPanel gameOverPanel;
    private HistoryPanel historyPanel;
    private AdminLoginPanel adminLogin;
    private AdminHomePanel adminHome;
    private ProfilePanel profile;
    private OnlinePanel onlinePanel;

    /** The screen on display. */
    private Screen currentScreen;
    /** The match shown on the game-over screen, for its awards. */
    private Game finishedMatch;
    /** The screen Settings returns to (the welcome screen or the main menu). */
    private Screen screenBeforeSettings = Screen.MENU;

    /**
     * Use {@link #instance()}.
     */
    private AppController() {
    }

    /**
     * @return the one application controller of the program
     */
    public static synchronized AppController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new AppController();
            uniqueInstance.connectControllers();
        }
        return uniqueInstance;
    }

    /**
     * Hands every controller the controllers it works with. This is done once, when the application controller is
     * built, so afterwards no controller has to look another one up: each one keeps what it was handed.
     */
    private void connectControllers() {
        adminController = AdminController.instance();
        gameController = GameController.instance();
        setupController = SetupController.instance();
        testModeController = TestModeController.instance();
        adminController.connect(this);
        gameController.connect(this, testModeController);
        setupController.connect(this, adminController);
        testModeController.connect(this, adminController, gameController);
        onlineController = OnlineController.instance();
        onlineController.connect(this, gameController);
    }

    /**
     * Starts the program on the Swing event thread: applies the saved settings, builds the window and shows the
     * welcome screen. Unexpected errors are shown in a window instead of crashing (NFR-24).
     *
     * @param args not used
     */
    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            if (isTextLayoutGlitch(error)) {
                // A known Java bug when it measures Hebrew or Arabic text: only that one drawing is skipped and the
                // program goes on normally, so the player is not bothered with it.
                return;
            }
            SwingUtilities.invokeLater(() -> Popups.Message.unexpectedError(null, error));
        });
        SwingUtilities.invokeLater(() -> instance().start());
    }

    /**
     * Applies the look and the saved settings, builds the window with all its screens and shows the welcome screen.
     * Must run on the Swing event thread.
     */
    void start() {
        Theme.setUp();
        // Every window and pop-up stays on the free part of the user's screen (never under the taskbar).
        Widgets.ScreenFit.watchAllWindows();
        loadSettings();
        // F2 on any screen switches reading aloud on or off, so a player who cannot see can switch it on alone.
        FocusReader.install(() -> {
            readAloudChanged(!Speech.isOn());
            settings.showReadAloud(Speech.isOn());
        });
        // While reading aloud is on, whatever the mouse points at is read, on every screen and in every window.
        HoverReader.install();
        Security.warmUpHashing();
        Assets.Sound.preload();
        buildScreens();
        startProgram();
    }

    /**
     * @param error an error nobody caught
     * @return {@code true} for the Java text-layout bug "TextHitInfo is out of range", which Java's own text views can
     *         throw while measuring right-to-left text; it never affects the game
     */
    private static boolean isTextLayoutGlitch(Throwable error) {
        return error instanceof IllegalArgumentException && error.getMessage() != null
                && error.getMessage().contains("TextHitInfo");
    }

    /**
     * Creates the window and all screens and connects every screen to its controller. Must run on the Swing event
     * thread, after the settings were applied, because the screens read their colors and texts when they are built.
     */
    private void buildScreens() {
        frame = new MainFrame();
        settings = new SettingsPanel(choices.isOn(Settings.TURN_TIMER), choices.isOn(Settings.COMIC_EFFECTS));
        welcome = new WelcomePanel();
        menu = new MenuPanel();
        // The Rules window offers the tutorial while no game is being played (round 2).
        Popups.Rules.offerTutorial(() -> !gameController.isRunning(), this::startTutorial,
                () -> choices.isOn(Settings.TUTORIAL_DONE));
        // Continue Game goes on with a game saved with Save and quit; it is there only while there is one (F11).
        menu.setCanContinue(SavedGame.exists(savedGameFile()));
        setup = new SetupPanel();
        gamePanel = new GamePanel();
        // The keys of the music bar (F12), in the game and under the main menu.
        view.MusicBar.Listener musicKeys = new view.MusicBar.Listener() {
            @Override
            public void previousChosen() {
                Assets.Sound.previous();
            }

            @Override
            public void pauseChosen() {
                Assets.Sound.togglePause();
            }

            @Override
            public void nextChosen() {
                Assets.Sound.next();
            }
        };
        gamePanel.setMusicListener(musicKeys);
        menu.setMusicListener(musicKeys);
        gamePanel.setBoardView(savedBoardView());
        gamePanel.setOnBoardView(mode -> remember(Settings.BOARD_VIEW, mode.name()));
        gameOverPanel = new GameOverPanel();
        historyPanel = new HistoryPanel();
        adminLogin = new AdminLoginPanel();
        adminHome = new AdminHomePanel();
        profile = new ProfilePanel();
        onlinePanel = new OnlinePanel();
        frame.addScreen(Screen.ONLINE.name(), Widgets.scrollWhenSmall(onlinePanel));
        frame.addScreen(Screen.SETTINGS.name(), Widgets.scrollWhenSmall(settings));
        frame.addScreen(Screen.WELCOME.name(), Widgets.scrollWhenSmall(welcome));
        frame.addScreen(Screen.MENU.name(), menu);
        frame.addScreen(Screen.SETUP.name(), Widgets.scrollWhenSmall(setup));
        frame.addScreen(Screen.GAME.name(), gamePanel);
        frame.addScreen(Screen.GAME_OVER.name(), Widgets.scrollWhenSmall(gameOverPanel, true));
        frame.addScreen(Screen.HISTORY.name(), historyPanel);
        frame.addScreen(Screen.ADMIN_LOGIN.name(), Widgets.scrollWhenSmall(adminLogin));
        frame.addScreen(Screen.ADMIN_HOME.name(), adminHome);
        frame.addScreen(Screen.PROFILE.name(), Widgets.scrollWhenSmall(profile));
        welcome.setListener(this);
        menu.setListener(this);
        settings.setListener(this);
        historyPanel.setListener(this);
        gameOverPanel.setListener(this);
        setupController.setScreen(setup);
        gamePanel.setListener(gameController);
        adminController.setScreens(adminLogin, adminHome, profile);
        onlineController.setScreen(onlinePanel);
        applyAppearance();
        frame.setOnCloseRequested(this::exitRequested);
        frame.setOnSettings(this::settingsChosen);
        Assets.Texts.applyOrientation(frame);
    }

    /**
     * @return the window of the program
     */
    MainFrame frame() {
        return frame;
    }

    /**
     * @return the statistics of the questions, in which the answers of the players are counted
     */
    QuestionStats questionStats() {
        return adminController.questionStats();
    }

    /**
     * @return the screen on display
     */
    Screen currentScreen() {
        return currentScreen;
    }

    /**
     * Opens the window filling the whole screen, on the welcome screen (TD-09).
     */
    private void startProgram() {
        showScreen(Screen.WELCOME);
        // The free part of the screen the user has now (whatever its size), then maximized to fill it.
        frame.setBounds(Widgets.ScreenFit.usableArea(null));
        frame.setExtendedState(java.awt.Frame.MAXIMIZED_BOTH);
        frame.setVisible(true);
    }

    // ------------------------------------------------------------------ settings (FR-06, FR-30, TD-11)

    /**
     * Reads the Settings choices of an earlier run (appearance, language, turn timer, sound, comic effects) into the
     * model and applies them, so the game opens the way the players left it. Must run before the screens are built,
     * because they read their colors and texts when they are created. Without a saved choice, or if the file cannot
     * be read, the game opens in light mode, in English, with the timer on.
     */
    private void loadSettings() {
        choices = Settings.load(Settings.dataDirectory());
        try {
            Theme.apply(Theme.Mode.valueOf(choices.get(Settings.APPEARANCE, Theme.Mode.LIGHT.name())));
        } catch (IllegalArgumentException ignored) {
            // An unknown value keeps light mode.
        }
        try {
            Assets.Texts.setLanguage(Assets.Texts.Language.valueOf(
                    choices.get(Settings.LANGUAGE, Assets.Texts.Language.ENGLISH.name())));
        } catch (IllegalArgumentException ignored) {
            // Unknown value: keep English.
        }
        Assets.Sound.setEffectsOn(choices.isOn(Settings.SOUND_EFFECTS));
        Assets.Sound.setMusicOn(choices.isOn(Settings.MUSIC));
        Assets.Sound.setEffectsVolume(choices.isOn(Settings.SOUND_EFFECTS)
                ? number(Settings.EFFECTS_VOLUME, 1, 0, 1) : 0);
        Assets.Sound.setMusicVolume(choices.isOn(Settings.MUSIC) ? number(Settings.MUSIC_VOLUME, 1, 0, 1) : 0);
        Theme.Motion.setSpeed(number(Settings.ANIMATION_SPEED, 1, 0, 1.5));
        Theme.Motion.setShake(!"false".equals(choices.get(Settings.SCREEN_SHAKE, "true")));
        Assets.Sound.setShuffle("true".equals(choices.get(Settings.SHUFFLE, "false")));
        Assets.Sound.setRepeat("true".equals(choices.get(Settings.REPEAT, "false")));
        // The game's own soundtrack: the songs of the music folder (F18).
        Assets.Sound.setSongs(SongList.read(SongList.folder()));
        try {
            Assets.Sound.setSource(Assets.Sound.Source.valueOf(choices.get(Settings.MUSIC_SOURCE,
                    Assets.Sound.Source.SOUNDTRACK.name())));
        } catch (IllegalArgumentException ignored) {
            // An unknown value keeps the soundtrack.
        }
        // The song that played when the game closed goes on from where it stopped.
        String place = choices.get(Settings.MUSIC_PLACE, "");
        int bar = place.lastIndexOf('|');
        if (bar > 0) {
            try {
                Assets.Sound.goOnFrom(new Assets.Sound.Place(place.substring(0, bar),
                        Long.parseLong(place.substring(bar + 1).strip())));
            } catch (NumberFormatException ignored) {
                // A place that cannot be read: the music starts from its first song.
            }
        }
        try {
            Theme.setBackdrop(Theme.Backdrop.valueOf(choices.get(Settings.BACKGROUND, Theme.Backdrop.AURORA.name())));
        } catch (IllegalArgumentException ignored) {
            // Unknown value: keep the aurora.
        }
        Theme.setColorHelp(choices.isSwitchedOn(Settings.COLOR_HELP));
        Speech.setOn(choices.isSwitchedOn(Settings.READ_ALOUD));
        Speech.setRate(Speech.rateOf(choices.get(Settings.READ_SPEED, Speech.Speed.NORMAL.name())));
        BoardPanel.setBoardLook(BoardPanel.BoardLook.BLACK.name().equals(choices.get(Settings.BOARD_LOOK, ""))
                ? BoardPanel.BoardLook.BLACK : BoardPanel.BoardLook.LIGHT);
        // Every choice is written out in full, so a missing or unknown value becomes the one that is shown.
        choices.set(Settings.APPEARANCE, Theme.mode().name());
        choices.set(Settings.LANGUAGE, Assets.Texts.language().name());
        choices.set(Settings.TURN_TIMER, choices.isOn(Settings.TURN_TIMER));
        choices.set(Settings.SOUND_EFFECTS, choices.isOn(Settings.SOUND_EFFECTS));
        choices.set(Settings.MUSIC, choices.isOn(Settings.MUSIC));
        choices.set(Settings.COMIC_EFFECTS, choices.isOn(Settings.COMIC_EFFECTS));
        choices.set(Settings.BACKGROUND, Theme.backdrop().name());
        choices.set(Settings.COLOR_HELP, Theme.colorHelp());
        choices.set(Settings.READ_ALOUD, Speech.isOn());
        choices.set(Settings.READ_SPEED, String.valueOf(Speech.rate()));
        choices.set(Settings.BOARD_LOOK, BoardPanel.boardLook().name());
    }

    /**
     * Remembers one Settings choice: the model keeps it and saves it in the data folder next to the program
     * (NFR-39). Failing to save is not an error for the player; the choice then simply lasts until the program is
     * closed.
     *
     * @param name  the name of the choice, one of the names of {@link Settings}
     * @param value the chosen value
     */
    private void remember(String name, String value) {
        choices.set(name, value);
        choices.save();
    }

    /**
     * Remembers a Settings choice that is on or off, like {@link #remember(String, String)}.
     *
     * @param name the name of the choice, one of the names of {@link Settings}
     * @param on   the chosen value
     */
    private void remember(String name, boolean on) {
        choices.set(name, on);
        choices.save();
    }

    /**
     * Shows a screen and its music (see {@link #musicFor}). The Settings gear floats over every screen except Settings
     * itself.
     */
    private void showScreen(Screen screen) {
        showScreen(screen, true);
    }

    /**
     * The music of a screen:
     * <ul>
     *     <li>outside a match, every screen plays the one default theme, "Night Panther";</li>
     *     <li>during a match the game screen plays the theme of its level: Easy, Medium and Hard each have their own;</li>
     *     <li>Settings (and the Rules window opened from it or from the game) keeps the theme of the running match,
     *         so opening them while playing does not change the music;</li>
     *     <li>the game-over screen starts quiet, so the winner's fanfare is heard; then the default theme returns.</li>
     * </ul>
     *
     * @param screen       the screen that is shown
     * @param runningLevel the level of the match on the game screen, or {@code null} when no match is running
     * @return the theme to play, or {@code null} for silence
     */
    static Assets.Sound.Music musicFor(Screen screen, Game.Level runningLevel) {
        if (screen == Screen.GAME_OVER) {
            return null;
        }
        if (runningLevel != null && (screen == Screen.GAME || screen == Screen.SETTINGS)) {
            return Assets.Sound.Music.forLevel(runningLevel);
        }
        return Assets.Sound.Music.MENU;
    }

    /**
     * Shows a screen and its music, with or without the slide between screens.
     *
     * @param screen  the screen to show
     * @param animate {@code false} to switch at once
     */
    private void showScreen(Screen screen, boolean animate) {
        frame.showScreen(screen.name(), animate);
        currentScreen = screen;
        frame.setCornerButtonsVisible(screen != Screen.SETTINGS);
        if (Speech.isOn()) {
            readScreen(screen);
        }
        if (screen == Screen.MENU) {
            refreshNews();
            menu.setCanContinue(SavedGame.exists(savedGameFile()));
            offerTutorialOnce();
        }
        Game match = screen == Screen.GAME || gameController.isRunning() ? gameController.currentGame() : null;
        Assets.Sound.playMusic(musicFor(screen, match == null ? null : match.level()));
        if (screen == Screen.GAME_OVER) {
            javax.swing.Timer afterFanfare = new javax.swing.Timer(Assets.Sound.FANFARE_MILLIS, e -> {
                if (currentScreen == Screen.GAME_OVER) {
                    Assets.Sound.playMusic(Assets.Sound.Music.MENU);
                }
            });
            afterFanfare.setRepeats(false);
            afterFanfare.start();
        }
    }

    /**
     * Reads the name of a screen aloud and puts the keyboard focus on its first control, so a player who cannot see knows
     * where they are and can go on with Tab. The game screen reads the match itself and is played with its keys.
     */
    private void readScreen(Screen screen) {
        if (screen == Screen.GAME) {
            return;
        }
        String title = switch (screen) {
            case WELCOME -> "welcome.who";
            case MENU -> "admin.mainMenu";
            case SETUP -> "setup.title";
            case GAME_OVER -> "game.over";
            case HISTORY -> "history.title";
            case ADMIN_LOGIN -> "login.title";
            case ADMIN_HOME -> "admin.title";
            case PROFILE -> "profile.title";
            case SETTINGS -> "settings.title";
            case ONLINE -> "online.title";
            case GAME -> "app.window";
        };
        if (screen == Screen.GAME_OVER) {
            // The narrator of the match just read the result: the screen does not interrupt it.
            Speech.announceNext(() -> Assets.Texts.get("read.tab"));
        } else {
            Speech.announce(() -> Assets.Texts.get(title) + ". " + Assets.Texts.get("read.tab"));
        }
        SwingUtilities.invokeLater(() -> frame.focusFirstControl());
    }

    /**
     * Opens the main menu for a guest or the logged-in admin; admin-only items are shown only to the admin.
     */
    void openMenu() {
        refreshSession();
        showScreen(Screen.MENU);
    }

    /**
     * Opens the main menu at once, without the slide between screens: right after the admin logged in, so the login
     * feels instant.
     */
    void openMenuInstantly() {
        refreshSession();
        showScreen(Screen.MENU, false);
    }

    /**
     * Shows the main menu.
     */
    void showMenu() {
        showScreen(Screen.MENU);
    }

    /**
     * Shows the welcome screen.
     */
    void showWelcome() {
        showScreen(Screen.WELCOME);
    }

    /**
     * Shows the admin login screen.
     */
    void showAdminLogin() {
        showScreen(Screen.ADMIN_LOGIN);
    }

    /**
     * Shows question management.
     */
    void showAdminHome() {
        showScreen(Screen.ADMIN_HOME);
    }

    /**
     * Shows Edit Profile.
     */
    void showProfile() {
        showScreen(Screen.PROFILE);
    }

    /**
     * Shows on the main menu who is using the program, e.g. after the admin changed the username.
     */
    void refreshSession() {
        Admin admin = adminController.admin();
        menu.showSession(admin.isAdmin(), admin.username().orElse(""));
    }

    /**
     * Gives the game screen the comic effects setting and remembers it.
     */
    private void applyAppearance() {
        gamePanel.applyAppearance(choices.isOn(Settings.COMIC_EFFECTS));
        choices.save();
    }

    /**
     * Rules on the game screen while no match runs.
     */
    void showGameRules() {
        gamePanel.showRules();
    }

    /**
     * Screens read their colors and texts when they are built, so the window is rebuilt at the same position and for
     * the same user, and it reopens on Settings. A running match (Settings opened from the game) moves to the rebuilt
     * game screen and continues there when Settings is closed.
     */
    private void rebuildScreens() {
        MainFrame old = frame;
        Rectangle bounds = old.getBounds();
        int state = old.getExtendedState();
        boolean running = gameController.isRunning();
        if (!running) {
            gameController.stop();
        }
        buildScreens();
        frame.setBounds(bounds);
        frame.setExtendedState(state);
        Admin admin = adminController.admin();
        menu.showSession(admin.isAdmin(), admin.username().orElse(""));
        if (running) {
            gameController.moveToPanel(gamePanel);
            gameController.setPaused(true);
        }
        showScreen(Screen.SETTINGS);
        frame.setVisible(true);
        Theme.Motion.unsubscribeWithin(old);
        old.dispose();
        gameController.oldScreenClosed();
    }

    // ------------------------------------------------------------------ welcome screen

    /**
     * A guest plays without logging in.
     */
    @Override
    public void guestChosen() {
        adminController.admin().enterAsGuest();
        openMenu();
    }

    /**
     * The administrator wants to log in.
     */
    @Override
    public void adminLoginChosen() {
        adminController.openLogin();
    }

    /**
     * The Settings gear in the top corner of every screen: opens Settings, and Back returns to that screen. During a
     * match the turn timer waits while Settings is open.
     */
    void settingsChosen() {
        if (currentScreen == Screen.SETTINGS) {
            return;
        }
        screenBeforeSettings = currentScreen;
        if (currentScreen == Screen.GAME) {
            gameController.setPaused(true);
        }
        showScreen(Screen.SETTINGS);
    }

    /**
     * Exit button or window close: asks for confirmation while a game is running (FR-03), then closes the program.
     */
    @Override
    public void exitChosen() {
        exitRequested();
    }

    // ------------------------------------------------------------------ main menu

    /**
     * Continue Game: shows the saved game (its players, level, when it was saved and its board) and, after Continue,
     * goes on with it where it was left (F11). The saved game is then removed, so the same game is not continued
     * twice; Save and quit saves it again. A saved game that cannot be opened is removed, and a window says so.
     */
    @Override
    public void continueChosen() {
        Path file = savedGameFile();
        Optional<SavedGame> saved = SavedGame.open(file);
        Game shown;
        try {
            shown = saved.orElseThrow(() -> new IllegalStateException("No saved game")).rebuild();
        } catch (IllegalStateException ex) {
            SavedGame.remove(file);
            menu.setCanContinue(false);
            Popups.Message.error(frame, Assets.Texts.get("save.cannotOpen"), Assets.Texts.get("save.cannotOpenFix"));
            return;
        }
        SavedGame.Summary about = saved.get().summary();
        if (!SaveWindows.askContinue(frame, about.players(), about.level(), about.savedAt(), shown.state())) {
            return;
        }
        // Built again, so its playing time goes on from now and not from when the window opened.
        Game continued = saved.get().rebuild();
        SavedGame.remove(file);
        menu.setCanContinue(false);
        startMatch(continued);
    }

    /**
     * @return the file of the game saved with Save and quit
     */
    private static Path savedGameFile() {
        return Settings.dataDirectory().resolve(SavedGame.FILE_NAME);
    }

    /**
     * How to Play: the tutorial (round 2, F20).
     */
    @Override
    public void howToPlayChosen() {
        startTutorial();
    }

    /**
     * Starts the tutorial: its game on the game screen, in 2D, then its first step.
     */
    void startTutorial() {
        Game game = tutorial.start(gamePanel);
        int number;
        try {
            number = historyOf(game).nextGameId();
        } catch (UncheckedIOException ex) {
            number = 1;
        }
        gameController.startTutorial(game, number, gamePanel);
        gamePanel.setBoardView(BoardPanel.ViewMode.FLAT);
        showScreen(Screen.GAME);
        SwingUtilities.invokeLater(() -> gamePanel.runWhenIdle(tutorial::showFirstStep));
    }

    /**
     * Skip tutorial, or the end of its last step: the tutorial and its game end, and the main menu opens.
     */
    void tutorialSkipped() {
        tutorial.stop();
        gameController.stop();
        gamePanel.setBoardView(savedBoardView());
        showScreen(Screen.MENU);
    }

    /**
     * The end of the last step of the tutorial: it is remembered as done, then it ends like Skip tutorial.
     */
    void tutorialCompleted() {
        remember(Settings.TUTORIAL_DONE, true);
        tutorialSkipped();
    }

    /**
     * The first time the game opens, the main menu offers the tutorial once: FIRST TIME HERE? (round 2).
     */
    private void offerTutorialOnce() {
        if (choices.contains(Settings.TUTORIAL_OFFERED)) {
            return;
        }
        remember(Settings.TUTORIAL_OFFERED, true);
        SwingUtilities.invokeLater(() -> {
            if (currentScreen == Screen.MENU && TutorialCard.askFirstTime(frame)) {
                startTutorial();
            }
        });
    }

    /**
     * Achievements: the achievements and the leaderboard on one page (F24). The leaderboard is built from the game
     * history; the achievements are those of every player in it.
     */
    @Override
    public void achievementsChosen() {
        // The leaderboard of the classic games, and the one of every game with the additional game modes, for the
        // switch of the page.
        List<GameHistory.GameRecord> classicGames = history.readAll().games();
        List<GameHistory.GameRecord> games = new java.util.ArrayList<>(classicGames);
        games.addAll(additionalHistory.readAll().games());
        List<Achievements.Standing> classic = Achievements.leaderboard(classicGames);
        List<Achievements.Standing> standings = Achievements.leaderboard(games);
        Map<String, Map<Achievements.Achievement, java.time.LocalDate>> unlocked = new HashMap<>();
        for (Achievements.Standing standing : standings) {
            unlocked.put(standing.name(), achievements.of(standing.name()));
        }
        reportChangedFiles();
        AchievementsPage.show(frame, classic, standings, unlocked);
    }

    /**
     * Tells the player, once, about a protected file of the data folder that was changed outside the game and what the
     * game did about it: the history file put back from its encrypted copy, or a changed file kept aside.
     */
    private void reportChangedFiles() {
        List<String[]> notes = new java.util.ArrayList<>();
        FileProtection.Repair course = history.takeRepair();
        if (course == FileProtection.Repair.PUT_BACK) {
            notes.add(new String[]{"protect.historyPutBack", "protect.historyPutBackFix"});
        } else if (course == FileProtection.Repair.STARTED_AGAIN) {
            notes.add(new String[]{"protect.historyRestarted", "protect.historyRestartedFix"});
        }
        if (additionalHistory.takeRepair() == FileProtection.Repair.STARTED_AGAIN) {
            notes.add(new String[]{"protect.additional", "protect.additionalFix"});
        }
        if (achievements.takeRepair() == FileProtection.Repair.STARTED_AGAIN) {
            notes.add(new String[]{"protect.achievements", "protect.achievementsFix"});
        }
        if (!notes.isEmpty()) {
            SwingUtilities.invokeLater(() -> {
                for (String[] note : notes) {
                    Popups.Message.error(frame, Assets.Texts.get(note[0]), Assets.Texts.get(note[1]));
                }
            });
        }
    }

    /**
     * "Back" (guest) or "Log Out" (admin): back to the welcome screen.
     */
    @Override
    public void logOutChosen() {
        if (adminController.admin().isAdmin()) {
            adminController.logoutRequested();
        } else {
            showScreen(Screen.WELCOME);
        }
    }

    /**
     * Test &amp; Debug Game on the main menu (admin only): the setup screen of a test game opens (NFR-30); its Back
     * returns to the main menu.
     */
    @Override
    public void testGameChosen() {
        testModeController.openSetup();
    }

    /**
     * Edit Profile (admin only): change the admin's username or password.
     */
    @Override
    public void profileChosen() {
        if (adminController.admin().isAdmin()) {
            adminController.openProfile();
        }
    }

    /**
     * New Game (on the main menu or the game-over screen): the setup of a normal game opens at once, for guests and
     * the admin alike. The admin starts a test game with Test &amp; Debug Game under Manage.
     */
    @Override
    public void newGameChosen() {
        openNormalSetup();
    }

    /**
     * Play Online on the main menu: the screen where friends on different computers meet in a room. A match at one
     * computer (New Game) does not need it and works without internet.
     */
    @Override
    public void onlineChosen() {
        onlineController.open();
        showScreen(Screen.ONLINE);
    }

    /**
     * Opens the setup screen of a normal match.
     */
    private void openNormalSetup() {
        setupController.open();
        showScreen(Screen.SETUP);
    }

    /**
     * Opens the setup screen for a test game of the admin's test mode (NFR-30).
     */
    void openTestSetup() {
        setupController.open(true);
        showScreen(Screen.SETUP);
    }

    /**
     * Activity Log on the main menu (admin only): the log of every admin action on this computer, newest first.
     */
    @Override
    public void activityLogChosen() {
        adminController.activityLogRequested();
    }

    /**
     * Opens the game history, newest game first (FR-57); damaged rows are skipped and counted (NFR-26).
     */
    @Override
    public void historyChosen() {
        historyPanel.setAdmin(adminController.admin().isAdmin());
        refreshHistory();
        showScreen(Screen.HISTORY);
    }

    /**
     * Shows the saved games on the history screen, or that the history cannot be read.
     */
    private void refreshHistory() {
        try {
            historyPanel.showRecords(history.readAll(), additionalHistory.readAll());
        } catch (UncheckedIOException ex) {
            historyPanel.showReadError();
        }
        reportChangedFiles();
    }

    /**
     * Export on the history screen (admin only): saves every game as a CSV file or an Excel workbook, chosen by the
     * admin.
     */
    @Override
    public void historyExportRequested() {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        // First which games: the course's file or the file of the additional game modes; then where to save.
        HistoryFileDialog.choose(historyPanel, false).ifPresent(additional -> ImportDialog.chooseFileToSave(
                historyPanel, Assets.Texts.get("history.exportTitle"), Assets.Texts.get(additional
                        ? "history.exportNameAdditional" : "history.exportName")).ifPresent(file -> {
            try {
                int games = (additional ? additionalHistory : history).export(file);
                adminController.activityLog().record(ActivityLog.Kind.HISTORY_EXPORTED, games, file.getFileName());
                historyPanel.showMessage(Assets.Texts.get("export.exported"),
                        Assets.Texts.get("history.exported", games, file.getFileName()));
            } catch (IOException | UncheckedIOException e) {
                Popups.Message.error(historyPanel, Assets.Texts.get("history.exportFailed"),
                        Assets.Texts.get("export.failedFix"));
            }
        }));
    }

    /**
     * Import on the history screen (admin only): adds the games of a CSV file or Excel workbook to the history and
     * says how many were added, already there, or could not be read.
     */
    @Override
    public void historyImportRequested() {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        // First which games the file has; they go to the file of their kind.
        HistoryFileDialog.choose(historyPanel, true).ifPresent(additional -> ImportDialog.chooseFileToOpen(
                historyPanel, Assets.Texts.get("history.importTitle")).ifPresent(file -> {
            try {
                GameHistory.ImportResult result = (additional ? additionalHistory : history).importFrom(file);
                adminController.activityLog().record(ActivityLog.Kind.HISTORY_IMPORTED, result.added(),
                        file.getFileName());
                refreshHistory();
                historyPanel.showMessage(Assets.Texts.get("import.added.title"), Assets.Texts.get("history.imported",
                        result.added(), result.duplicates(), result.unreadable()));
            } catch (GameHistory.NotAHistoryFileException e) {
                Popups.Message.error(historyPanel, Assets.Texts.get("history.notHistory"),
                        Assets.Texts.get("history.notHistoryFix"));
            } catch (IOException e) {
                Popups.Message.error(historyPanel, Assets.Texts.get("import.cannotRead"),
                        Assets.Texts.get("import.cannotReadFix"));
            } catch (UncheckedIOException e) {
                Popups.Message.error(historyPanel, Assets.Texts.get("history.importFailed"),
                        Assets.Texts.get("game.historyUnreadableFix"));
            }
        }));
    }

    /**
     * Admin-only area (FR-60): only for the logged-in admin, never while a match is running (NFR-30).
     */
    @Override
    public void questionsChosen() {
        Admin admin = adminController.admin();
        if (!admin.isAdmin()) {
            return;
        }
        if (gameController.isRunning()) {
            Popups.Message.info(frame, Assets.Texts.get("game.adminDuringGame"));
            return;
        }
        adminController.openHome(admin.username().orElseThrow());
    }

    /**
     * Gives "Panther News" on the main menu the latest finished games; without a readable history it shows its
     * "no games yet" slides.
     */
    private void refreshNews() {
        try {
            java.util.List<GameHistory.GameRecord> games = history.readAll().games();
            menu.setNews(games, GameHistory.topWinners(games, HALL_OF_FAME_PLACES));
        } catch (UncheckedIOException ex) {
            menu.setNews(java.util.List.of(), java.util.List.of());
        }
        reportChangedFiles();
    }

    // ------------------------------------------------------------------ Settings screen

    /**
     * Switches the appearance (dark or light) and rebuilds the window (TD-11).
     */
    @Override
    public void modeChanged(Theme.Mode mode) {
        if (mode == Theme.mode()) {
            return;
        }
        remember(Settings.APPEARANCE, mode.name());
        Theme.apply(mode);
        rebuildScreens();
    }

    /**
     * Switches the language of every screen (FR-06) and rebuilds the window; Hebrew and Arabic are laid out right to
     * left.
     */
    @Override
    public void languageChanged(Assets.Texts.Language language) {
        if (language == Assets.Texts.language()) {
            return;
        }
        remember(Settings.LANGUAGE, language.name());
        Assets.Texts.setLanguage(language);
        rebuildScreens();
    }

    /**
     * Switches the turn timer on or off for the next matches (FR-30).
     */
    @Override
    public void timerChanged(boolean on) {
        remember(Settings.TURN_TIMER, on);
    }

    /**
     * @return a saved number, kept between its limits, or the default if it is missing or not a number
     */
    private double number(String key, double fallback, double low, double high) {
        try {
            return Math.max(low, Math.min(high, Double.parseDouble(choices.get(key, String.valueOf(fallback)))));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Sets how loud the sound effects are; all the way down switches them off.
     */
    @Override
    public void effectsVolumeChanged(double volume) {
        Assets.Sound.setEffectsVolume(volume);
        remember(Settings.EFFECTS_VOLUME, String.valueOf(Assets.Sound.effectsVolume()));
        remember(Settings.SOUND_EFFECTS, volume > 0);
        Assets.Sound.play(Assets.Sound.Effect.CLICK);
    }

    /**
     * Sets how loud the music is; all the way down switches it off.
     */
    @Override
    public void musicVolumeChanged(double volume) {
        Assets.Sound.setMusicVolume(volume);
        remember(Settings.MUSIC_VOLUME, String.valueOf(Assets.Sound.musicVolume()));
        remember(Settings.MUSIC, volume > 0);
    }

    /**
     * Sets how fast the panthers and the effects move.
     */
    @Override
    public void animationSpeedChanged(double speed) {
        Theme.Motion.setSpeed(speed);
        remember(Settings.ANIMATION_SPEED, String.valueOf(Theme.Motion.speed()));
    }

    /**
     * Where the music comes from: the soundtrack, the themes, both, or none (F18).
     */
    @Override
    public void musicSourceChanged(Assets.Sound.Source source) {
        Assets.Sound.setSource(source);
        remember(Settings.MUSIC_SOURCE, source.name());
    }

    /**
     * Plays a song chosen in the Sound window.
     */
    @Override
    public void trackChosen(int index) {
        Assets.Sound.playTrack(index);
    }

    /**
     * Pauses the music, or goes on with it.
     */
    @Override
    public void musicPauseChosen() {
        Assets.Sound.togglePause();
    }

    /**
     * Plays the tracks in a random order, or in their order.
     */
    @Override
    public void shuffleChanged(boolean on) {
        Assets.Sound.setShuffle(on);
        remember(Settings.SHUFFLE, on);
    }

    /**
     * Plays a track again and again, or goes on to the next.
     */
    @Override
    public void repeatChanged(boolean on) {
        Assets.Sound.setRepeat(on);
        remember(Settings.REPEAT, on);
    }

    /**
     * Lets the board shake a little, or keeps it still.
     */
    @Override
    public void screenShakeChanged(boolean on) {
        Theme.Motion.setShake(on);
        remember(Settings.SCREEN_SHAKE, on);
    }

    /**
     * Switches the sound effects on or off.
     */
    @Override
    public void soundChanged(boolean on) {
        remember(Settings.SOUND_EFFECTS, on);
        Assets.Sound.setEffectsOn(on);
    }

    /**
     * Switches the music on (it starts at once) or off (it stops at once).
     */
    @Override
    public void musicChanged(boolean on) {
        remember(Settings.MUSIC, on);
        Assets.Sound.setMusicOn(on);
    }

    /**
     * Changes the animated background of every screen.
     */
    @Override
    public void backdropChanged(Theme.Backdrop backdrop) {
        remember(Settings.BACKGROUND, backdrop.name());
        Theme.setBackdrop(backdrop);
        frame.repaint();
    }

    /**
     * Switches the comic effects on the board on or off.
     */
    @Override
    public void effectsChanged(boolean on) {
        choices.set(Settings.COMIC_EFFECTS, on);
        applyAppearance();
    }

    /**
     * Switches the color-blind mode and rebuilds the window, because the board and the setup read it when they are built.
     */
    @Override
    public void colorHelpChanged(boolean on) {
        if (on == Theme.colorHelp()) {
            return;
        }
        remember(Settings.COLOR_HELP, on);
        Theme.setColorHelp(on);
        rebuildScreens();
    }

    /**
     * Switches reading aloud on or off; the voice says so when it is switched on.
     */
    @Override
    public void readAloudChanged(boolean on) {
        remember(Settings.READ_ALOUD, on);
        Speech.setOn(on);
        Speech.announce(() -> Assets.Texts.get("read.welcome"));
    }

    /**
     * Changes the look of the board itself, light or black, on every board.
     */
    @Override
    public void boardLookChanged(BoardPanel.BoardLook look) {
        remember(Settings.BOARD_LOOK, look.name());
        BoardPanel.setBoardLook(look);
        frame.repaint();
    }

    /**
     * @return the view of the board that was chosen last (the flat board if none was, or the saved name is unknown)
     */
    private BoardPanel.ViewMode savedBoardView() {
        try {
            return BoardPanel.ViewMode.valueOf(choices.get(Settings.BOARD_VIEW, BoardPanel.ViewMode.FLAT.name()));
        } catch (IllegalArgumentException e) {
            return BoardPanel.ViewMode.FLAT;
        }
    }

    /**
     * Changes how fast the game is read aloud; the voice says the new speed at that speed.
     */
    @Override
    public void readSpeedChanged(double speed) {
        Speech.setRate(speed);
        remember(Settings.READ_SPEED, String.valueOf(Speech.rate()));
        Speech.announce(() -> Assets.Texts.get("read.speed", Math.round(Speech.rate() * 100) + "%"));
    }

    /**
     * Opens the Rules window (FR-07).
     */
    @Override
    public void rulesChosen() {
        Popups.Rules.show(frame);
    }

    /**
     * Back on Settings returns to the screen Settings was opened from; a match continues where it was.
     */
    @Override
    public void settingsClosed() {
        showScreen(screenBeforeSettings);
        if (screenBeforeSettings == Screen.GAME) {
            gameController.setPaused(false);
        }
    }

    // ------------------------------------------------------------------ matches

    /**
     * Starts a match built by the setup screen and opens the game screen. If the game history cannot be read, the
     * match cannot get its ID and a window explains what to do (NFR-07).
     *
     * @param game the new match
     */
    void startMatch(Game game) {
        startMatch(game, false);
    }

    /**
     * @param game a match
     * @return the history file the match goes to: the course's file for a classic match, the file of the additional
     *         game modes otherwise
     */
    private GameHistory historyOf(Game game) {
        return GameHistory.Mode.of(game) == GameHistory.Mode.CLASSIC ? history : additionalHistory;
    }

    /**
     * @param game     a finished match
     * @param unlocked the achievements its players unlocked, by name
     * @return one line for each achievement, in the order of the players, with the color each player played
     */
    private static java.util.List<NewAchievementsWindow.Line> newAchievements(Game game,
            java.util.Map<String, java.util.Set<Achievements.Achievement>> unlocked) {
        java.util.List<NewAchievementsWindow.Line> lines = new java.util.ArrayList<>();
        for (Player player : game.players()) {
            for (Achievements.Achievement achievement : unlocked.getOrDefault(player.name(), java.util.Set.of())) {
                lines.add(new NewAchievementsWindow.Line(player.name(), player.color(), achievement));
            }
        }
        return lines;
    }

    /**
     * Starts a match and opens the game screen, with the opening of a new match first when asked.
     *
     * @param game  the match
     * @param intro {@code true} for a new match: the scratches, then a card for every player
     */
    void startMatch(Game game, boolean intro) {
        try {
            int gameId = historyOf(game).nextGameId();
            gameController.start(game, gameId, gamePanel, choices.isOn(Settings.TURN_TIMER));
            showScreen(Screen.GAME);
            if (intro) {
                gamePanel.playIntro();
            }
        } catch (UncheckedIOException ex) {
            Popups.Message.error(frame, Assets.Texts.get("game.historyUnreadable"),
                    Assets.Texts.get("game.historyUnreadableFix"));
        }
    }

    /**
     * Starts the online match the host of the room started, and opens the game screen. On this computer it gets the
     * next game ID of this computer's own history, like every match played here.
     *
     * @param play the online side of the match
     * @return {@code false} if the match could not get its ID because the game history cannot be read; a window
     *         then explains what to do (NFR-07)
     */
    boolean startOnlineMatch(OnlinePlayController play) {
        try {
            int gameId = history.nextGameId();
            gameController.startOnline(play, gameId, gamePanel);
            showScreen(Screen.GAME);
            return true;
        } catch (UncheckedIOException ex) {
            Popups.Message.error(frame, Assets.Texts.get("game.historyUnreadable"),
                    Assets.Texts.get("game.historyUnreadableFix"));
            return false;
        }
    }

    /**
     * Saves the finished game to the history (FR-56, FR-69), then shows the final ranking and game time (FR-55). If
     * saving fails, the ranking is still shown and a window explains the problem (NFR-07). A match that was quit is not
     * saved; the game-over screen then says that nobody won, or shows only the players who had finished. A test game
     * of the admin's test mode is never saved either (NFR-30).
     *
     * @param game   the finished match
     * @param gameId its ID in the history
     */
    void matchFinished(Game game, int gameId) {
        gameController.stop();
        // An online match is over for its room too; it is saved here like every match played at this computer.
        onlineController.matchEnded();
        finishedMatch = game;
        if (tutorial.isTutorial(game)) {
            // The last step of the tutorial was played to the end: the tutorial is over, and is never saved.
            tutorial.stop();
            gameOverPanel.showTutorial();
            gameOverPanel.showResult(game.state());
            showScreen(Screen.GAME_OVER);
            return;
        }
        if (game.isTestGame()) {
            gameOverPanel.showTestGame();
            gameOverPanel.showResult(game.state());
            showScreen(Screen.GAME_OVER);
            return;
        }
        if (game.wasQuitEarly()) {
            gameOverPanel.showQuit();
            gameOverPanel.showResult(game.state());
            showScreen(Screen.GAME_OVER);
            return;
        }
        boolean saved = true;
        java.util.Map<String, java.util.Set<Achievements.Achievement>> unlocked = java.util.Map.of();
        String label = GameHistory.label(gameId, historyOf(game).isAdditional());
        try {
            // A classic game goes to the course's history file, a game of the additional modes to its own file.
            historyOf(game).append(GameHistory.GameRecord.of(gameId, game, LocalDateTime.now()));
            // The players of a finished game may unlock achievements (F24).
            unlocked = achievements.record(game, java.time.LocalDate.now());
        } catch (UncheckedIOException ex) {
            saved = false;
            Popups.Message.error(frame, Assets.Texts.get("over.saveFailed", label),
                    Assets.Texts.get("over.saveFailedFix"));
        }
        reportChangedFiles();
        gameOverPanel.showSaved(gameId, label, saved);
        gameOverPanel.setNewAchievements(newAchievements(game, unlocked));
        gameOverPanel.showResult(game.state());
        showScreen(Screen.GAME_OVER);
    }

    /**
     * Quit Game or Esc: after a confirmation the match ends now. Nobody wins unless a player already finished by the
     * rules, and the unfinished match is not saved to the history (FR-56).
     */
    void quitGameRequested() {
        if (gameController.isRunning() && gameController.isOnline()) {
            // An online match goes on for the others; only this player leaves, and the computer plays for them.
            if (Popups.Message.confirm(frame, Assets.Texts.get("online.quitConfirm"))
                    && gameController.isRunning() && gameController.isOnline()) {
                onlineController.leaveMatch();
                showScreen(Screen.MENU);
            }
            return;
        }
        if (!gameController.isRunning()) {
            return;
        }
        Game running = gameController.currentGame();
        if (running == null || !SavedGame.canSave(running)) {
            // A test game of the admin is not saved: Quit Game asks only whether to quit.
            if (confirmWhilePaused(Assets.Texts.get("game.quitConfirm"))) {
                gameController.quitConfirmed();
            }
            return;
        }
        // F11: Stay, Save and quit, or Quit without saving.
        switch (askLeaveWhilePaused()) {
            case SAVE_AND_QUIT -> saveAndQuit(running);
            case QUIT_WITHOUT_SAVING -> gameController.quitConfirmed();
            case STAY -> {
                // The game goes on.
            }
        }
    }

    /**
     * Save and quit: saves the match to continue it later and goes back to the main menu, where Continue Game is now
     * shown. If it cannot be saved, a window says so and the match goes on.
     *
     * @param running the match on screen
     */
    private void saveAndQuit(Game running) {
        if (!SavedGame.save(running, savedGameFile())) {
            Popups.Message.error(frame, Assets.Texts.get("save.cannotSave"), Assets.Texts.get("save.cannotSaveFix"));
            return;
        }
        gameController.stop();
        showScreen(Screen.MENU);
    }

    /**
     * Shows the LEAVE THE GAME? window while the match waits: the turn timer does not count and the computer does
     * not play behind the window.
     *
     * @return what was chosen
     */
    private SaveWindows.LeaveChoice askLeaveWhilePaused() {
        boolean wasPaused = gameController.isPaused();
        gameController.setPaused(true);
        try {
            return SaveWindows.askLeave(frame);
        } finally {
            gameController.setPaused(wasPaused);
        }
    }

    /**
     * Asks a yes-or-no question while a match is running. The match waits meanwhile: the turn timer does not count and
     * the computer does not play behind the window.
     *
     * @param question the question
     * @return {@code true} for yes
     */
    private boolean confirmWhilePaused(String question) {
        boolean wasPaused = gameController.isPaused();
        gameController.setPaused(true);
        try {
            return Popups.Message.confirm(frame, question);
        } finally {
            gameController.setPaused(wasPaused);
        }
    }

    /**
     * Asks for confirmation while a game is running (FR-03), then closes the program.
     */
    private void exitRequested() {
        String question = Assets.Texts.get(gameController.isOnline() ? "online.exitRunning" : "game.exitRunning");
        if (!gameController.isRunning() || confirmWhilePaused(question)) {
            gameController.stop();
            // A room this computer is in is told that this player leaves.
            onlineController.leaveBeforeExit();
            // Where the song stopped, so it goes on from there the next time.
            Assets.Sound.place().ifPresent(at -> remember(Settings.MUSIC_PLACE, at.file() + "|" + at.millis()));
            frame.dispose();
            System.exit(0);
        }
    }

    // ------------------------------------------------------------------ game-over and history screens

    /**
     * Main Menu on the game-over screen.
     */
    @Override
    public void menuChosen() {
        showScreen(Screen.MENU);
    }

    /**
     * AWARDS! on the game-over screen: the model works out the awards of the match, and the comic awards page shows
     * them (US-05, FR-55).
     */
    @Override
    public void awardsChosen() {
        if (finishedMatch != null) {
            AwardsPage.show(gameOverPanel, Awards.of(finishedMatch.stats(), finishedMatch.players()));
        }
    }

    /**
     * REVIEW THE QUESTIONS on the victory screen goes through the questions of the match that just ended: each one
     * with the player's answer, the correct answer and why.
     */
    @Override
    public void reviewChosen() {
        if (finishedMatch != null) {
            Popups.Question.review(gameOverPanel, finishedMatch.stats().answers());
        }
    }

    /**
     * Back on the game history returns to the main menu.
     */
    @Override
    public void historyClosed() {
        showScreen(Screen.MENU);
    }

    /**
     * New Game on the card of an empty history starts a game as New Game on the main menu does.
     */
    @Override
    public void historyNewGameRequested() {
        newGameChosen();
    }
}
