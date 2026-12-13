package controller;

import model.*;
import view.*;

import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;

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
        setup = new SetupPanel();
        gamePanel = new GamePanel();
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
        try {
            Theme.setBackdrop(Theme.Backdrop.valueOf(choices.get(Settings.BACKGROUND, Theme.Backdrop.AURORA.name())));
        } catch (IllegalArgumentException ignored) {
            // Unknown value: keep the aurora.
        }
        // Every choice is written out in full, so a missing or unknown value becomes the one that is shown.
        choices.set(Settings.APPEARANCE, Theme.mode().name());
        choices.set(Settings.LANGUAGE, Assets.Texts.language().name());
        choices.set(Settings.TURN_TIMER, choices.isOn(Settings.TURN_TIMER));
        choices.set(Settings.SOUND_EFFECTS, choices.isOn(Settings.SOUND_EFFECTS));
        choices.set(Settings.MUSIC, choices.isOn(Settings.MUSIC));
        choices.set(Settings.COMIC_EFFECTS, choices.isOn(Settings.COMIC_EFFECTS));
        choices.set(Settings.BACKGROUND, Theme.backdrop().name());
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
        if (screen == Screen.MENU) {
            refreshNews();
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
            historyPanel.showRecords(history.readAll());
        } catch (UncheckedIOException ex) {
            historyPanel.showReadError();
        }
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
        ImportDialog.chooseFileToSave(historyPanel, Assets.Texts.get("history.exportTitle"),
                Assets.Texts.get("history.exportName")).ifPresent(file -> {
            try {
                int games = history.export(file);
                Popups.Message.info(historyPanel, Assets.Texts.get("history.exported", games, file.getFileName()));
            } catch (IOException | UncheckedIOException e) {
                Popups.Message.error(historyPanel, Assets.Texts.get("history.exportFailed"),
                        Assets.Texts.get("export.failedFix"));
            }
        });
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
        ImportDialog.chooseFileToOpen(historyPanel, Assets.Texts.get("history.importTitle")).ifPresent(file -> {
            try {
                GameHistory.ImportResult result = history.importFrom(file);
                refreshHistory();
                Popups.Message.info(historyPanel, Assets.Texts.get("history.imported", result.added(),
                        result.duplicates(), result.unreadable()));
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
        });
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
        try {
            int gameId = history.nextGameId();
            gameController.start(game, gameId, gamePanel, choices.isOn(Settings.TURN_TIMER));
            showScreen(Screen.GAME);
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
        try {
            history.append(GameHistory.GameRecord.of(gameId, game, LocalDateTime.now()));
        } catch (UncheckedIOException ex) {
            saved = false;
            Popups.Message.error(frame, Assets.Texts.get("over.saveFailed", gameId),
                    Assets.Texts.get("over.saveFailedFix"));
        }
        gameOverPanel.showSaved(gameId, saved);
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
        if (gameController.isRunning() && confirmWhilePaused(Assets.Texts.get("game.quitConfirm"))) {
            gameController.quitConfirmed();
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
