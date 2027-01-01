package controller;

import model.*;
import view.*;

import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
        /** The login of a player with a profile on the Panther server, and Register. */
        PLAYER_LOGIN,
        /** The profile page of a logged-in player. */
        PLAYER_PROFILE,
        /** The friends page of a logged-in player. */
        FRIENDS,
        /** My report of a logged-in player. */
        MY_REPORT,
        /** My items of a logged-in player: everything bought in the Panther Shop. */
        MY_ITEMS,
        /** The Panther Shop. */
        SHOP,
        /** Question Management. */
        ADMIN_HOME,
        /** Edit Profile of the admin. */
        PROFILE,
        /** The settings. */
        SETTINGS,
        /** Play Online: create or join a room and wait for the start. */
        ONLINE,
        /** Practice: questions one after another with no board. */
        PRACTICE,
        /** My questions: what the player met in Practice, and the questions answered wrong. */
        PRACTICE_BOOK,
        /** The admin inbox: the reports of the players and the cases of the checker. */
        ADMIN_INBOX,
        /** Player management of the admin: every profile of the server. */
        ADMIN_PLAYERS,
        /** My recordings: the parts of games that were recorded, to watch them again. */
        RECORDINGS,
        /** The log of one game, move by move. */
        GAME_LOG,
        /** Daily challenge: the task of the day, the ghost, the days in a row and the best tries. */
        DAILY_CHALLENGE,
        /** Online tournament: the bracket of the room. */
        TOURNAMENT,
        /** Tournament at this computer: its players and first games. */
        LOCAL_TOURNAMENT,
        /** Tournament at this computer: its bracket. */
        LOCAL_BRACKET,
        /** Tournament at this computer: its winner and the road to the crown. */
        LOCAL_WINNER,
        /** Connect your phones: between New Game and a match. */
        PHONES,
        /** Game recap: the big moments of the match that just ended. */
        RECAP,
        /** The lecturer report of the admin. */
        LECTURER_REPORT,
        /** The system report of the admin. */
        SYSTEM_REPORT,
        /** The activity log of the admin. */
        ACTIVITY_LOG,
        /** The achievements of the player and the leaderboard. */
        ACHIEVEMENTS,
        /** The Export and Import center of the admin. */
        EXPORT_CENTER
    }

    private static AppController uniqueInstance;

    /** The controllers this one works with; it connects all of them when it is built. */
    private AdminController adminController;
    private GameController gameController;
    private SetupController setupController;
    private TestModeController testModeController;
    private OnlineController onlineController;
    /** The account of the player at this computer on the Panther server. */
    private final PlayerAccountController playerAccount =
            new PlayerAccountController(RoomClientController::serverAddress);
    /** The online profile of the admin: a player profile on the Panther server that opens with the login of the admin. */
    private final AdminPlayerController adminPlayer =
            new AdminPlayerController(playerAccount, new model.AdminPlayer(Settings.dataDirectory()));
    /** The profile and friends pages of the logged-in player. */
    private final PlayerPagesController playerPages = new PlayerPagesController(this, playerAccount);
    /** The logs of the games played at this computer, and the recordings. */
    private final GameLogs gameLogs = new GameLogs(Settings.dataDirectory());
    /** Reports of players and bugs, the admin inbox and the page Game log. */
    private final ModerationController moderation = new ModerationController(new ModerationController.Host() {
        @Override
        public java.awt.Component window() {
            return frame;
        }

        @Override
        public void showInbox() {
            showScreen(Screen.ADMIN_INBOX);
        }

        @Override
        public void showGameLog() {
            showScreen(Screen.GAME_LOG);
        }

        @Override
        public void showPlayers() {
            showScreen(Screen.ADMIN_PLAYERS);
        }

        @Override
        public void showMenu() {
            showScreen(Screen.MENU);
        }
    }, RoomClientController::serverAddress, playerAccount::token);
    /** The log of the match on the game screen, or {@code null} before the first match. */
    private GameRecord matchRecord;
    /** Where the recording that runs started, in milliseconds after the start of the match; -1 while none runs. */
    private long recordingFrom = -1;
    /** The number of the action and of the big moment the running recording started at. */
    private int recordingStep;
    private int recordingMoment;
    /** The match whose log runs, for the replay a recording of it keeps. */
    private Game recordedGame;
    /** The stage of the tournament game on the game screen, such as Final, or an empty text. */
    private String stageShown = "";
    /** My recordings: its page, and the replay of a recording on the game screen. */
    private RecordingsController recordings;
    /** Where Back to the results of the game recap leads. */
    private Runnable recapBack = () -> showScreen(Screen.GAME_OVER);
    /** The parts of the match on the game screen that were recorded: where each starts and ends. */
    private final List<long[]> recorded = new java.util.ArrayList<>();
    /** Shows the time of the recording that runs on its key. */
    private final javax.swing.Timer recordClock = new javax.swing.Timer(500, e -> showRecordingTime());

    /** The answers people gave, each with its day, for the reports. */
    private final AnswerLog answerLog = new AnswerLog(Settings.dataDirectory());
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
    /** The name of a profile that was just created and is still to be greeted over the main menu, or {@code null}. */
    private String createdProfile;
    private SetupPanel setup;
    private GamePanel gamePanel;
    private GameOverPanel gameOverPanel;
    private HistoryPanel historyPanel;
    private AdminLoginPanel adminLogin;
    private PlayerLoginPanel playerLogin;
    private AdminHomePanel adminHome;
    private ProfilePanel profile;
    private OnlinePanel onlinePanel;
    /** The lecturer report of the admin. */
    private LecturerReportPanel lecturerPanel;
    /** The Export and Import center of the admin, opened from the Manage part of the menu. */
    private ExportCenterController exportCenter;
    /** The system report of the admin, and the log of the matches it counts. */
    private SystemReportPanel systemPanel;
    private ActivityLogScreen activityLogScreen;
    private AchievementsScreen achievementsScreen;
    private final GameLog gameLog = new GameLog(Settings.dataDirectory());
    /** Game recap: its screen, and the picture of the game screen its moments play over. */
    private RecapPanel recapPanel;
    private java.awt.image.BufferedImage recapBackdrop;
    /** The number of the finished match as it is shown, or {@code null} for a match without a number. */
    private String finishedLabel;
    /** Practice: its screen and the controller of its rounds. */
    private PracticePanel practicePanel;
    private PracticeController practiceController;
    private DailyChallengePanel challengePanel;
    private DailyChallengeController dailyChallenge;
    private TournamentPanel tournamentPanel;
    private TournamentController tournament;
    /** The tournament at this computer: its two screens are built with the others. */
    private LocalTournamentController localTournament;
    /** Connect your phones: the screen between New Game and a match, and the phones of the players. */
    private PhoneConnectPanel phonesPanel;
    private final PhonePadController phonePads = new PhonePadController(RoomClientController::serverAddress);
    /** The match the Connect your phones screen starts: its level, how it is played and its players. */
    private Game.Level phonesLevel;
    private Game.Mode phonesMode;
    private List<Player.Setup> phonesPlayers = List.of();
    /** {@code true} while the phone is the one of the player at this computer in an online room. */
    private boolean phonesOnline;
    /** In an online room: the name of the player at this computer. */
    private String phonesName = "";

    /** The screen on display. */
    private Screen currentScreen;
    /** The match shown on the game-over screen, for its awards. */
    private Game finishedMatch;
    /** The screen Settings returns to (the welcome screen or the main menu). */
    private Screen screenBeforeSettings = Screen.MENU;
    /** The window as it looked when Settings was opened last, for a bug report; {@code null} before that. */
    private java.awt.image.BufferedImage settingsShot;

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
        // A seat in an online room belongs to the profile that is logged in here, so the server knows whose it is.
        RoomClientController.setAccountKey(playerAccount::token);
        gameController.connect(this, testModeController);
        setupController.connect(this, adminController);
        testModeController.connect(this, adminController, gameController);
        onlineController = OnlineController.instance();
        onlineController.connect(this, gameController);
        // The friends of a logged-in player see where the player is: in a game, in a room or in the menu.
        playerAccount.keepPresence(() -> {
            Game running = gameController.isRunning() ? gameController.currentGame() : null;
            return new PlayerAccountController.Whereabouts(running != null ? PlayerAccounts.Presence.GAME
                    : onlineController.isInRoom() ? PlayerAccounts.Presence.ROOM : PlayerAccounts.Presence.MENU,
                    running == null ? null : running.level());
        });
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
        // The window is made once; a change of language or look empties it and fills it again, in place.
        if (frame == null) {
            frame = new MainFrame();
        } else {
            frame.startOver();
        }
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
        playerLogin = new PlayerLoginPanel();
        playerAccount.setScreen(playerLogin);
        PlayerProfilePanel playerProfile = new PlayerProfilePanel();
        FriendsPanel friendsPanel = new FriendsPanel();
        MyReportPanel myReport = new MyReportPanel();
        ShopPanel shopPanel = new ShopPanel();
        MyItemsPanel myItems = new MyItemsPanel();
        playerPages.setScreens(playerProfile, friendsPanel, myReport, shopPanel, myItems);
        frame.addScreen(Screen.SHOP.name(), Widgets.scrollWhenSmall(shopPanel));
        frame.addScreen(Screen.MY_ITEMS.name(), Widgets.scrollWhenSmall(myItems));
        // A player who uses dice of the Panther Shop rolls them in their color.
        gamePanel.setDiceBody(this::shopDiceOf);
        if (Shop.IN_MATCH) {
            // The panther a player has in use stands on the board in its finish, and a world other than Classic is
            // open in Settings once the logged-in player bought it.
            gamePanel.setPantherFinish(player -> shopThingOf(player, Shop.Category.PANTHERS).map(Shop.Item::id)
                    .orElse(null));
            Worlds.setOpen(world -> playerAccount.profile().map(profile -> profile.owned().contains(
                    Shop.boardOf(world.name()))).orElse(false));
        }
        frame.addScreen(Screen.MY_REPORT.name(), Widgets.scrollWhenSmall(myReport));
        frame.addScreen(Screen.PLAYER_PROFILE.name(), Widgets.scrollWhenSmall(playerProfile));
        frame.addScreen(Screen.FRIENDS.name(), Widgets.scrollWhenSmall(friendsPanel));
        adminHome = new AdminHomePanel();
        profile = new ProfilePanel();
        onlinePanel = new OnlinePanel();
        frame.addScreen(Screen.ONLINE.name(), Widgets.scrollWhenSmall(onlinePanel));
        practicePanel = new PracticePanel();
        PracticeController practiceBefore = practiceController;
        practiceController = new PracticeController(practicePanel, () -> showScreen(Screen.MENU));
        practiceController.goOnFrom(practiceBefore);
        // Practice fills a large window as the game screen does: drawn larger, never small in the middle.
        frame.addScreen(Screen.PRACTICE.name(), Widgets.growWithWindow(practicePanel));
        PracticeBookPanel practiceBook = new PracticeBookPanel();
        practiceController.useBook(new PracticeBook(Settings.dataDirectory()), practiceBook,
                () -> showScreen(Screen.PRACTICE_BOOK), () -> showScreen(Screen.PRACTICE));
        frame.addScreen(Screen.PRACTICE_BOOK.name(), Widgets.scrollWhenSmall(practiceBook));
        AdminInboxPanel inboxPanel = new AdminInboxPanel();
        GameLogPanel gameLogPanel = new GameLogPanel();
        moderation.setScreens(inboxPanel, gameLogPanel);
        frame.addScreen(Screen.ADMIN_INBOX.name(), Widgets.scrollWhenSmall(inboxPanel));
        frame.addScreen(Screen.GAME_LOG.name(), Widgets.scrollWhenSmall(gameLogPanel));
        PlayersPanel playersPanel = new PlayersPanel();
        moderation.setPlayersScreen(playersPanel);
        frame.addScreen(Screen.ADMIN_PLAYERS.name(), Widgets.scrollWhenSmall(playersPanel));
        RecordingsPanel recordingsPanel = new RecordingsPanel();
        // The controller is kept when the screens are rebuilt, so a recording that plays goes on.
        boolean replaying = recordings != null && recordings.isReplaying();
        if (!replaying) {
            recordings = new RecordingsController(recordingsHost(), gameLogs, recordingsPanel, playerAccount::token,
                    RoomClientController::serverAddress);
        }
        frame.addScreen(Screen.RECORDINGS.name(), Widgets.scrollWhenSmall(replaying ? new RecordingsPanel()
                : recordingsPanel));
        challengePanel = new DailyChallengePanel();
        // The controller is kept when the screens are rebuilt, so a challenge that is being played goes on.
        dailyChallenge = dailyChallenge != null ? dailyChallenge.onScreen(challengePanel)
                : new DailyChallengeController(new DailyChallengeController.Host() {
            @Override
            public GamePanel play(Game game) {
                return startChallenge(game);
            }

            @Override
            public void showChallengeScreen() {
                showScreen(Screen.DAILY_CHALLENGE);
            }

            @Override
            public void showMenu() {
                showScreen(Screen.MENU);
            }
        }, challengePanel, playerAccount, Settings.dataDirectory(), () -> QuestionBank.instance().questions(),
                java.time.Clock.systemUTC());
        frame.addScreen(Screen.DAILY_CHALLENGE.name(), Widgets.scrollWhenSmall(challengePanel));
        tournamentPanel = new TournamentPanel();
        // The controller is kept when the screens are rebuilt, so the player stays in the tournament.
        tournament = tournament != null ? tournament.onScreen(tournamentPanel)
                : new TournamentController(new TournamentController.Host() {
            @Override
            public void showTournamentScreen() {
                showScreen(Screen.TOURNAMENT);
            }

            @Override
            public void showOnlineScreen() {
                onlineController.open();
                showScreen(Screen.ONLINE);
            }

            @Override
            public boolean isBusyElsewhere() {
                return currentScreen == Screen.TOURNAMENT || currentScreen == Screen.GAME;
            }

            @Override
            public boolean confirm(String question) {
                return Popups.Message.confirm(frame, question);
            }

            @Override
            public String accountToken() {
                return playerAccount.token();
            }
        }, tournamentPanel, onlineController, RoomClientController::serverAddress);
        frame.addScreen(Screen.TOURNAMENT.name(), Widgets.scrollWhenSmall(tournamentPanel));
        LocalTournamentPanel localSetup = new LocalTournamentPanel();
        TournamentPanel localBracket = new TournamentPanel();
        // The controller is kept when the screens are rebuilt, so a tournament that is being played stays.
        localTournament = localTournament != null ? localTournament.onScreens(localSetup, localBracket)
                : new LocalTournamentController(new LocalTournamentController.Host() {
            @Override
            public void showSetupScreen() {
                showScreen(Screen.LOCAL_TOURNAMENT);
            }

            @Override
            public void showBracketScreen() {
                showScreen(Screen.LOCAL_BRACKET);
            }

            @Override
            public void showNewGame() {
                showScreen(Screen.SETUP);
            }

            @Override
            public void showMenu() {
                showScreen(Screen.MENU);
            }

            @Override
            public boolean confirm(String question) {
                return Popups.Message.confirm(frame, question);
            }

            @Override
            public void play(Game game) {
                setProfilePlayers(java.util.Set.of());
                startMatch(game, true);
                // A game of the tournament has no Stand-in: both of its players are needed to the end.
                offerStandIn(false);
            }

            @Override
            public void showFinished(Game game) {
                showPlayedTournamentGame(game);
            }

            @Override
            public void showWinnerScreen() {
                showScreen(Screen.LOCAL_WINNER);
            }

            @Override
            public void showStage(String stage) {
                stageShown = stage == null ? "" : stage;
                gamePanel.setStage(stage);
            }

            @Override
            public void explain(String problem, String fix) {
                Popups.Message.error(frame, problem, fix);
            }
        }, localSetup, localBracket);
        frame.addScreen(Screen.LOCAL_TOURNAMENT.name(), Widgets.scrollWhenSmall(localSetup));
        frame.addScreen(Screen.LOCAL_BRACKET.name(), Widgets.scrollWhenSmall(localBracket));
        TournamentWinnerPanel localWinner = new TournamentWinnerPanel();
        localTournament.withWinnerScreen(localWinner);
        frame.addScreen(Screen.LOCAL_WINNER.name(), Widgets.scrollWhenSmall(localWinner));
        phonesPanel = new PhoneConnectPanel();
        phonesPanel.setListener(new PhoneConnectPanel.Listener() {
            @Override
            public void phonesClosed() {
                showScreen(phonesOnline ? Screen.ONLINE : Screen.SETUP);
            }

            @Override
            public void phonesRulesChosen() {
                // The rules of the level of the match that starts from here; in an online room, all rules.
                Popups.Rules.show(phonesPanel, phonesOnline ? null : phonesLevel);
            }

            @Override
            public void phoneWanted(int row, boolean phone) {
                if (phonesOnline) {
                    onlinePhoneChosen(phone);
                } else {
                    phoneChosen(row, phone);
                }
            }

            @Override
            public void playWithoutPhones() {
                phonePads.closeAll();
                if (phonesOnline) {
                    // Play on this PC: the room hears it, and its page returns.
                    onlineController.tellPhone(false);
                    showScreen(Screen.ONLINE);
                } else {
                    setupController.startChosen(phonesLevel, phonesMode, phonesPlayers);
                }
            }

            @Override
            public void startWithPhones() {
                if (phonesOnline) {
                    // Ready: the page of the room returns, the phone stays the controller.
                    showScreen(Screen.ONLINE);
                } else {
                    setupController.startChosen(phonesLevel, phonesMode, phonesPlayers);
                }
            }
        });
        gameController.setPhones(phonePads);
        phonePads.onPhonesChanged(this::showPhones);
        frame.addScreen(Screen.PHONES.name(), Widgets.scrollWhenSmall(phonesPanel));
        lecturerPanel = new LecturerReportPanel();
        lecturerPanel.setListener(new LecturerReportPanel.Listener() {
            @Override
            public void reportClosed() {
                if (!exportCenter.returnsFrom(ExportCenterPanel.Thing.LECTURER)) {
                    showScreen(Screen.ADMIN_HOME);
                }
            }

            @Override
            public void periodChosen(LecturerReport.Period period) {
                showLecturerReport(period);
            }

            @Override
            public void statisticsRequested() {
                adminController.statisticsRequested();
            }

            @Override
            public void logoutRequested() {
                adminController.logoutRequested();
            }
        });
        frame.addScreen(Screen.LECTURER_REPORT.name(), Widgets.scrollWhenSmall(lecturerPanel));
        systemPanel = new SystemReportPanel();
        systemPanel.setListener(new SystemReportPanel.Listener() {
            @Override
            public void reportClosed() {
                showScreen(Screen.MENU);
            }

            @Override
            public void periodChosen(SystemReport.Period period) {
                showSystemReport(period);
            }
        });
        frame.addScreen(Screen.SYSTEM_REPORT.name(), Widgets.scrollWhenSmall(systemPanel));
        achievementsScreen = new AchievementsScreen();
        achievementsScreen.setListener(() -> showScreen(Screen.MENU));
        frame.addScreen(Screen.ACHIEVEMENTS.name(), achievementsScreen);
        activityLogScreen = new ActivityLogScreen();
        activityLogScreen.setListener(() -> showScreen(Screen.MENU));
        frame.addScreen(Screen.ACTIVITY_LOG.name(), activityLogScreen);
        ExportCenterPanel exportPanel = new ExportCenterPanel();
        exportCenter = new ExportCenterController(this, adminController, exportPanel);
        exportPanel.setListener(exportCenter);
        frame.addScreen(Screen.EXPORT_CENTER.name(), Widgets.scrollWhenSmall(exportPanel));
        recapPanel = new RecapPanel();
        recapPanel.setListener(() -> recapBack.run());
        frame.addScreen(Screen.RECAP.name(), Widgets.scrollWhenSmall(recapPanel));
        frame.addScreen(Screen.SETTINGS.name(), Widgets.scrollWhenSmall(settings));
        frame.addScreen(Screen.WELCOME.name(), Widgets.scrollWhenSmall(welcome));
        frame.addScreen(Screen.MENU.name(), menu);
        frame.addScreen(Screen.SETUP.name(), Widgets.scrollWhenSmall(setup));
        frame.addScreen(Screen.GAME.name(), Widgets.growWithWindow(gamePanel));
        frame.addScreen(Screen.GAME_OVER.name(), Widgets.scrollWhenSmall(gameOverPanel, true));
        frame.addScreen(Screen.HISTORY.name(), historyPanel);
        frame.addScreen(Screen.ADMIN_LOGIN.name(), Widgets.scrollWhenSmall(adminLogin));
        frame.addScreen(Screen.PLAYER_LOGIN.name(), Widgets.scrollWhenSmall(playerLogin));
        frame.addScreen(Screen.ADMIN_HOME.name(), adminHome);
        frame.addScreen(Screen.PROFILE.name(), Widgets.scrollWhenSmall(profile));
        welcome.setListener(this);
        menu.setListener(this);
        ScreenTabs.setListener(this::tabChosen);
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
        // The helper panther in the corner of every screen; in a match its own key tells what is happening.
        frame.setOnHelper(() -> showHelper(frame.getContentPane(), null));
        Assets.Texts.applyOrientation(frame);
        Assets.Texts.followDirection();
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
     * @return the dated log of the answers people gave, which the reports read
     */
    AnswerLog answerLog() {
        return answerLog;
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
        // The music waits for the window: first the welcome screen is seen, then its music starts.
        musicWaitsForWindow = true;
        Runnable startMusic = () -> {
            if (musicWaitsForWindow) {
                musicWaitsForWindow = false;
                Game match = gameController.isRunning() ? gameController.currentGame() : null;
                Assets.Sound.playMusic(musicFor(currentScreen, match == null ? null : match.level()));
            }
        };
        // The window tells when its first picture is on the screen: only then the music starts, however long the
        // computer takes to show the window.
        frame.whenFirstPainted(startMusic);
        // Where a window never paints at all, the music starts a good while later all the same.
        javax.swing.Timer anyway = new javax.swing.Timer(15000, e -> startMusic.run());
        anyway.setRepeats(false);
        anyway.start();
        showScreen(Screen.WELCOME);
        // The free part of the screen the user has now (whatever its size), then maximized to fill it.
        frame.setBounds(Widgets.ScreenFit.usableArea(null));
        frame.setExtendedState(java.awt.Frame.MAXIMIZED_BOTH);
        frame.setVisible(true);
    }

    /** {@code true} after the screens were built anew during a game: its tutorial card moves to the new game screen. */
    private boolean tutorialMoves;

    /** {@code true} from the start of the program until its window is on the screen: the music starts after it. */
    private boolean musicWaitsForWindow;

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
        // The board follows the appearance: light in the light appearance, dark in the dark one.
        BoardPanel.setBoardLook(BoardPanel.BoardLook.LIGHT);
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.ROUND.name().equals(choices.get(Settings.MINIMAP, ""))
                ? BoardPanel.MinimapStyle.ROUND : BoardPanel.MinimapStyle.FLAT);
        // The worlds have no switch any more: a world can be chosen at any time.
        Worlds.setOn(true);
        Worlds.choose(Worlds.worldOf(choices.get(Settings.WORLD, "")));
        Worlds.setWeather(Worlds.weatherOf(choices.get(Settings.WEATHER, "")));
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
        choices.set(Settings.MINIMAP, BoardPanel.minimap().name());
        choices.set(Settings.WORLDS, Worlds.isOn());
        choices.set(Settings.WORLD, Worlds.chosen().name());
        choices.set(Settings.WEATHER, Worlds.chosenWeather().name());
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
    void showScreen(Screen screen) {
        // A tab changes what is under the first line at once; every other change of screen is the quick fade.
        showScreen(screen, !switchingTab);
    }

    /** {@code true} while the screen of a tab is being opened. */
    private boolean switchingTab;

    /**
     * A tab of My progress, Player management or System monitoring was pressed: its screen opens in the place of the
     * one that is shown, with no stop at the main menu.
     *
     * @param tab the screen the user asked for
     */
    void tabChosen(ScreenTabs.Tab tab) {
        if (currentScreen == Screen.PRACTICE) {
            // The steps that explain Practice close with its screen.
            practiceController.screenLeft();
        }
        switchingTab = true;
        try {
            switch (tab) {
                case ACHIEVEMENTS -> achievementsChosen();
                case HISTORY -> historyChosen();
                case DAILY_CHALLENGE -> dailyChallengeChosen();
                case PRACTICE -> practiceChosen();
                case PLAYERS -> adminPlayersChosen();
                case INBOX -> adminInboxChosen();
                case ACTIVITY_LOG -> activityLogChosen();
                case SYSTEM_REPORT -> systemReportChosen();
            }
        } finally {
            switchingTab = false;
        }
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
        if (exportCenter != null) {
            if (screen == Screen.MENU && exportCenter.returnsHere()) {
                // The admin came from a card of the Export and Import center: leaving that screen returns there.
                return;
            }
            if (screen == Screen.WELCOME || screen == Screen.GAME_OVER) {
                exportCenter.forget();
            }
        }
        if (screen != Screen.GAME_OVER && screen != Screen.GAME) {
            // Going away from the victory screen after an online match gives the rematch up.
            onlineController.rematchAbandoned();
        }
        if (screen == Screen.SETUP || screen == Screen.WELCOME || screen == Screen.MENU) {
            // A new match is set up, or the room was left: the phones of the last match are let go.
            phonePads.closeAll();
            phonesOnline = false;
        }
        frame.showScreen(screen.name(), animate);
        currentScreen = screen;
        frame.setCornerButtonsVisible(screen != Screen.SETTINGS);
        // The picture of who is here: not before somebody is in, not on the menu (it stands beside the name
        // there), not on the game screen, whose side panel shows the panthers of its players, and not on the
        // screens that have a key of their own in that corner, which the picture would cover.
        frame.setSessionBadgeVisible(screen != Screen.WELCOME && screen != Screen.PLAYER_LOGIN
                && screen != Screen.ADMIN_LOGIN && screen != Screen.MENU && screen != Screen.GAME
                && screen != Screen.GAME_OVER && screen != Screen.PHONES && screen != Screen.ADMIN_HOME
                && screen != Screen.LECTURER_REPORT);
        if (Speech.isOn()) {
            readScreen(screen);
        }
        if (screen == Screen.MENU) {
            refreshNews();
            menu.setCanContinue(SavedGame.exists(savedGameFile()));
            String created = createdProfile;
            createdProfile = null;
            if (created != null) {
                // The new profile is greeted first; the offer of the tutorial comes when the greeting is closed.
                SwingUtilities.invokeLater(() -> menu.showProfileCreated(created, this::offerTutorialOnce));
            } else {
                offerTutorialOnce();
            }
        }
        Game match = screen == Screen.GAME || gameController.isRunning() ? gameController.currentGame() : null;
        if (!musicWaitsForWindow) {
            Assets.Sound.playMusic(musicFor(screen, match == null ? null : match.level()));
        }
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
            case PLAYER_LOGIN -> "screen.playerLogin";
            case PLAYER_PROFILE -> "profile.player.title";
            case FRIENDS -> "friends.title";
            case MY_REPORT -> "screen.myReport";
            case MY_ITEMS -> "myItems.title";
            case SHOP -> "menu.shop";
            case ADMIN_HOME -> "admin.title";
            case PROFILE -> "profile.title";
            case SETTINGS -> "settings.title";
            case ONLINE -> "online.title";
            case PRACTICE -> "practice.title";
            case PRACTICE_BOOK -> "practice.book.title";
            case ADMIN_INBOX -> "inbox.title";
            case RECORDINGS -> "recordings.title";
            case ADMIN_PLAYERS -> "players.title";
            case GAME_LOG -> "gamelog.title";
            case DAILY_CHALLENGE -> "screen.challenge";
            case TOURNAMENT -> "screen.tournament";
            case LOCAL_TOURNAMENT, LOCAL_BRACKET -> "localCup.title";
            case LOCAL_WINNER -> "winner.title";
            case PHONES -> "screen.phones";
            case RECAP -> "recap.title";
            case LECTURER_REPORT -> "lecturer.title";
            case SYSTEM_REPORT -> "system.title";
            case ACTIVITY_LOG -> "activity.title";
            case ACHIEVEMENTS -> "achievements.hub";
            case EXPORT_CENTER -> "exportCenter.title";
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
        if (!admin.isAdmin()) {
            playerAccount.profile().ifPresent(profile -> {
                menu.showPlayer(profile.name());
                menu.showPlayerPicture(profile);
            });
        }
        // A player who logs in gets the music this player chose the last time.
        String listener = admin.isAdmin() ? "" : playerAccount.profile().map(PlayerAccounts.Profile::name).orElse("");
        if (!listener.equals(musicOwner)) {
            musicOwner = listener;
            if (!listener.isEmpty()) {
                useMusicOf(listener);
            }
        }
        // A logged-in player is told about new friend requests on every screen.
        playerPages.watchRequests();
        // The same picture stands in the corner of the other screens: the golden panther for the admin, the
        // player's own picture for a logged-in player, the grey panther for a guest.
        frame.showSession(admin.isAdmin() ? SessionBadge.Who.ADMIN : playerAccount.profile().isPresent()
                ? SessionBadge.Who.PLAYER : SessionBadge.Who.GUEST, admin.isAdmin() ? null
                : playerAccount.profile().orElse(null));
        // The ribbon of My progress carries the name of the logged-in player.
        ScreenTabs.setPlayerName(admin.isAdmin() ? null
                : playerAccount.profile().map(PlayerAccounts.Profile::name).orElse(null));
    }

    /**
     * @return the controller of the reports, the bans and the other things only the admin does at the server
     */
    ModerationController moderation() {
        return moderation;
    }

    /**
     * @return {@code true} while the admin of the game is logged in at this computer
     */
    boolean adminIsIn() {
        return adminController.admin().isAdmin();
    }

    /**
     * @return the account of the player at this computer
     */
    PlayerAccountController playerAccount() {
        return playerAccount;
    }

    /**
     * Profile, next to the name of a logged-in player on the main menu: the profile page opens.
     */
    @Override
    public void playerProfileChosen() {
        playerPages.openProfile();
    }

    /**
     * Panther Shop on the main menu, or Shop on the player card.
     */
    @Override
    public void shopChosen() {
        openShop();
    }

    /**
     * Opens the Panther Shop from the main menu.
     */
    void openShop() {
        playerPages.openShop(Screen.MENU);
    }

    /**
     * @return the emotes the player at this computer can pick in an online match: the ones every player has, and
     *         those the logged-in player bought in the Panther Shop
     */
    List<String> emotesOfPlayer() {
        List<String> emotes = new java.util.ArrayList<>(GamePanel.baseEmotes());
        playerAccount.profile().ifPresent(profile -> {
            for (String id : profile.owned()) {
                if (Shop.find(id).map(item -> item.category() == Shop.Category.EMOTES).orElse(false)) {
                    emotes.add(id.substring("emote-".length()));
                }
            }
        });
        return emotes;
    }

    /**
     * @param player a player of the match on screen
     * @return the color of the dice of that player, if the things in use show in matches, it is the logged-in
     *         player of the main menu and that player has dice of the Panther Shop in use; otherwise {@code null}
     *         for the usual dice
     */
    private java.awt.Color shopDiceOf(Player player) {
        return shopThingOf(player, Shop.Category.DICE).map(item -> new java.awt.Color(item.rgb())).orElse(null);
    }

    /**
     * @param player a player of the match on screen
     * @param kind   a kind of thing of the Panther Shop
     * @return the thing of that kind the player has in use, if the things in use show in matches and the player is
     *         the logged-in player of the main menu; otherwise empty
     */
    private Optional<Shop.Item> shopThingOf(Player player, Shop.Category kind) {
        Optional<PlayerAccounts.Profile> profile = playerAccount.profile();
        if (!Shop.IN_MATCH || profile.isEmpty() || player == null || player.computer().isPresent()) {
            return Optional.empty();
        }
        Game running = gameController.currentGame();
        boolean mine = gameController.isOnline() ? running != null && gameController.playersHere(running)
                .contains(player) : profile.get().name().equalsIgnoreCase(player.name());
        return mine ? profile.get().inUse(kind) : Optional.empty();
    }

    /**
     * Opens Practice on one topic, from Practice my weak topics on My report.
     *
     * @param topic the topic to practice, or {@code null} for all topics
     */
    void practiceTopic(Question.Topic topic) {
        practiceChosen();
        if (currentScreen == Screen.PRACTICE) {
            practiceController.practiceChosen(topic, Game.Level.EASY);
        }
    }

    /**
     * @return the online room of this computer as an invitation for a friend, if this computer is in a room that
     *         friends can join
     */
    Optional<PlayerAccounts.Invite> roomForInvite() {
        return onlineController.roomForInvite();
    }

    /**
     * Opens Play Online and a new room in the name of the logged-in player, to invite a friend to it.
     *
     * @param name the name of the player
     */
    void openRoomForInvite(String name) {
        onlineController.open();
        showScreen(Screen.ONLINE);
        onlineController.createRequested(name);
    }

    /**
     * Opens Play Online and joins the room of an invitation.
     *
     * @param code the code of the room
     * @param name the name of the player
     */
    void joinRoomOfInvite(String code, String name) {
        if (onlineController.isInRoom()) {
            onlineController.leaveRoom();
        }
        onlineController.open();
        showScreen(Screen.ONLINE);
        onlineController.joinRequested(code, name);
    }

    /**
     * The online room of this computer was opened: a friend who waits for an invitation gets it now, and the friends
     * of the player see that the player is in a room.
     */
    void onlineRoomOpened() {
        playerPages.roomOpened();
        playerAccount.tellPresence();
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
     * Opens the Detailed game actions window of the match on the game screen.
     */
    void showGameActions() {
        gamePanel.showActions();
    }

    /**
     * Report a bug on the game screen: the report carries a picture of the game as it stands.
     */
    void reportGameBug() {
        moderation.reportBug(Screen.GAME.name(), ModerationController.pictureOf(frame));
    }

    /**
     * Screens read their colors and texts when they are built, so the window is rebuilt at the same position and for
     * the same user, and it reopens on Settings. A running match (Settings opened from the game) moves to the rebuilt
     * game screen and continues there when Settings is closed.
     */
    private void rebuildScreens() {
        boolean running = gameController.isRunning();
        if (!running) {
            gameController.stop();
        }
        SetupPanel setupBefore = setup;
        buildScreens();
        refreshSession();
        // New Game keeps what the players had set on it.
        setupController.screenReplaced(setupBefore);
        // The pages of a logged-in player were built empty: they get what they showed back.
        playerPages.fillAgain();
        if (screenBeforeSettings == Screen.HISTORY) {
            refreshHistory();
        }
        if (screenBeforeSettings == Screen.PHONES && !phonesOnline) {
            // Connect your phones shows its players and the codes of their phones again.
            phonesPanel.showPlayers(phonesLevel, phonesPlayers);
            for (int row = 0; row < phonesPlayers.size(); row++) {
                PhonePadController.Pad pad = phonePads.padOf(phonesPlayers.get(row).trimmedName());
                if (pad != null) {
                    phonesPanel.showPad(row, pad.shownCode(), pad.address(), pad.isPhoneConnected());
                }
            }
        }
        if (running) {
            gameController.moveToPanel(gamePanel);
            gameController.setPaused(true);
        }
        showScreen(Screen.SETTINGS);
        frame.revalidate();
        frame.repaint();
        // A tutorial that was running goes on at its step when Settings closes and the new game screen shows.
        tutorialMoves = running;
        gameController.oldScreenClosed();
    }

    // ------------------------------------------------------------------ welcome screen

    /**
     * A guest plays without logging in.
     */
    @Override
    public void guestChosen() {
        adminController.admin().enterAsGuest();
        playerAccount.logout();
        openMenu();
    }

    /**
     * A player wants to log in to the profile on the Panther server: the login screen of the player opens. Logged
     * in, the player comes to the main menu; Back returns here.
     */
    @Override
    public void playerLoginChosen() {
        adminController.admin().enterAsGuest();
        // One login form for players and the admin: a login that fits the admin of this computer opens the game
        // for the admin, any other login is a player's.
        // A profile that was just created is greeted over the main menu, when the menu shows.
        playerAccount.setWhenCreated(name -> createdProfile = name);
        playerAccount.setAdminGate(new PlayerAccountController.AdminGate() {
            @Override
            public model.Admin.LoginResult check(String username, char[] password) {
                return adminController.checkOneLogin(username, password);
            }

            @Override
            public void enter(String username, char[] password) {
                adminController.enterFromOneLogin(username, password);
            }

            @Override
            public model.Admin.LoginResult wrong() {
                return adminController.wrongOneLogin();
            }
        });
        playerAccount.setKeeper(null);
        playerAccount.openLogin(this::openMenuInstantly, this::showWelcome);
        showScreen(Screen.PLAYER_LOGIN);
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
        // The picture a bug report can carry: the screen the player was on when Settings was opened.
        settingsShot = ModerationController.pictureOf(frame);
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
     * Shows the lecturer report for a period, made from the answer log and the question bank as they are now. Only
     * the admin sees it.
     *
     * @param period the time the report covers
     */
    void showLecturerReport(LecturerReport.Period period) {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        fillLecturerReport(period);
        showScreen(Screen.LECTURER_REPORT);
    }

    /**
     * Makes the lecturer report for a period from the answer log and the question bank as they are now, and gives
     * it to the lecturer report screen; the screen on show stays.
     *
     * @param period the time the report covers
     */
    void fillLecturerReport(LecturerReport.Period period) {
        lecturerPanel.showReport(new LecturerReport(answerLog.entries(), QuestionBank.instance().questions(), period,
                java.time.LocalDate.now()));
    }

    /**
     * Makes the system report for a period from the logs and the question bank as they are now, and gives it to
     * the system report screen; the screen on show stays.
     *
     * @param period the time the report covers
     */
    void fillSystemReport(SystemReport.Period period) {
        systemPanel.showReport(new SystemReport(gameLog.entries(), answerLog.entries(),
                QuestionBank.instance().questions(), period, java.time.LocalDate.now()));
    }

    /**
     * Export and Import center on the main menu (admin only): a way to every place where the game sends something
     * out or brings something in.
     */
    @Override
    public void exportCenterChosen() {
        exportCenter.show();
    }

    /**
     * @return every finished game of this computer: the games of the course's file, then the games of the
     *         additional game modes
     */
    List<GameHistory.GameRecord> finishedGames() {
        List<GameHistory.GameRecord> games = new ArrayList<>(history.readAll().games());
        games.addAll(additionalHistory.readAll().games());
        return games;
    }

    /**
     * System report on the main menu (admin only): how the game is used, for the last thirty days.
     */
    @Override
    public void systemReportChosen() {
        showSystemReport(SystemReport.Period.LAST_30_DAYS);
    }

    /**
     * Shows the system report for a period, made from the logs and the question bank as they are now. Only the admin
     * sees it.
     *
     * @param period the time the report covers
     */
    void showSystemReport(SystemReport.Period period) {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        fillSystemReport(period);
        showScreen(Screen.SYSTEM_REPORT);
        // The registered profiles and the server problems come from the Panther server when it answers.
        playerAccount.serverStats(stats -> systemPanel.showServer(stats == null ? null : stats[0],
                stats == null ? null : stats[1]));
    }

    /**
     * Game recap: the big moments of the match that just ended play one after the other.
     */
    @Override
    public void recapChosen() {
        if (finishedMatch == null) {
            return;
        }
        recapBack = () -> showScreen(Screen.GAME_OVER);
        recapPanel.setBackWords(Assets.Texts.get("recap.results"));
        recapPanel.showRecap(finishedMatch.state(), finishedLabel, recapBackdrop);
        showScreen(Screen.RECAP);
    }

    /**
     * Rematch: the same players play the same kind of match again.
     */
    @Override
    public void rematchChosen() {
        if (onlineController.isRematchOpen()) {
            // After an online match the room is told; the rematch begins when the players want it.
            onlineController.rematchRequested();
            return;
        }
        setupController.rematch();
    }

    /**
     * After an online match: the seconds the players have to want a rematch, and how many do.
     *
     * @param seconds the seconds that are left, or -1 once the rematch is no longer offered
     * @param ready   how many players want the rematch
     * @param players how many players are in the room
     */
    void onlineRematchChanged(int seconds, int ready, int players) {
        if (seconds < 0) {
            gameOverPanel.setRematchOffered(false);
        } else {
            gameOverPanel.showRematchTimer(seconds, ready, players);
        }
    }

    /**
     * Practice: a new round of questions with no board.
     */
    @Override
    public void practiceChosen() {
        // Practice has its own questions, apart from the question bank of the game.
        practiceController.start(PracticeQuestions.all());
        showScreen(Screen.PRACTICE);
        if (!choices.contains(Settings.PRACTICE_SHOWN)) {
            // The first time Practice opens it explains itself in three steps, as the tutorial of the game does.
            remember(Settings.PRACTICE_SHOWN, true);
            SwingUtilities.invokeLater(() -> {
                if (currentScreen == Screen.PRACTICE) {
                    practiceController.showTutorial();
                }
            });
        }
    }

    /**
     * Phones on the New Game screen: the Connect your phones screen opens for the players of the
     * match that is about to start. Every player plays at the computer until Phone is chosen.
     *
     * @param level   the level of the match
     * @param mode    how it is played
     * @param players its players
     */
    void openPhones(Game.Level level, Game.Mode mode, List<Player.Setup> players) {
        phonesOnline = false;
        phonesLevel = level;
        phonesMode = mode;
        phonesPlayers = List.copyOf(players);
        phonePads.closeAll();
        phonesPanel.showPlayers(level, phonesPlayers);
        showScreen(Screen.PHONES);
    }

    /**
     * A player chose Phone or This PC on the Connect your phones screen. For Phone the Panther server opens a pad,
     * and the card shows its code; without the server the player stays at the computer.
     */
    private void phoneChosen(int row, boolean phone) {
        if (row < 0 || row >= phonesPlayers.size()) {
            return;
        }
        String name = phonesPlayers.get(row).trimmedName();
        if (!phone) {
            phonePads.close(name);
            phonesPanel.showThisPc(row, "");
            return;
        }
        if (phonePads.padOf(name) != null) {
            return;
        }
        List<Player.Setup> asked = phonesPlayers;
        phonePads.open(name, pad -> {
            if (asked != phonesPlayers || currentScreen != Screen.PHONES) {
                return;
            }
            if (pad == null) {
                phonesPanel.showThisPc(row, Assets.Texts.get("phones.noServer"));
            } else {
                phonesPanel.showPad(row, pad.shownCode(), pad.address(), pad.isPhoneConnected());
            }
        });
    }

    /**
     * Phones on the page of an online room: the Connect your phone screen opens with the code of the
     * player at this computer only, and under it how the other players of the room play.
     */
    void openOnlinePhone() {
        String mine = "";
        for (OnlineController.PhoneRow row : onlineController.phoneRows()) {
            if (row.mine()) {
                mine = row.name();
            }
        }
        if (mine.isEmpty()) {
            return;
        }
        if (!phonesOnline || !mine.equals(phonesName)) {
            // The phone of a match at this computer, or of another name, is let go.
            phonePads.closeAll();
        }
        phonesOnline = true;
        phonesName = mine;
        showScreen(Screen.PHONES);
        onlinePhonesChanged();
    }

    /**
     * The room of this computer changed: the Connect your phone screen follows while it is on view. Without the room
     * the page before it returns.
     */
    void onlinePhonesChanged() {
        if (!phonesOnline || currentScreen != Screen.PHONES) {
            return;
        }
        if (!onlineController.isBeforeMatch()) {
            showScreen(Screen.ONLINE);
            return;
        }
        List<PhoneConnectPanel.Other> others = new ArrayList<>();
        int color = 0x2EE66B;
        for (OnlineController.PhoneRow row : onlineController.phoneRows()) {
            int rgb = row.color() == null ? 0x2EE66B : row.color().rgb();
            if (row.mine()) {
                color = rgb;
            } else {
                others.add(new PhoneConnectPanel.Other(row.name(), rgb, row.phone()));
            }
        }
        phonesPanel.showOnline(onlineController.roomCode(), phonesName, color, others);
        PhonePadController.Pad pad = phonePads.padOf(phonesName);
        if (pad != null) {
            phonesPanel.showOnlinePad(pad.shownCode(), pad.address(), pad.isPhoneConnected());
        }
    }

    /**
     * The player at this computer chose Phone or This PC on the Connect your phone screen of an online room.
     */
    private void onlinePhoneChosen(boolean phone) {
        String name = phonesName;
        if (!phone) {
            phonePads.close(name);
            phonesPanel.showOnlineThisPc("");
            onlineController.tellPhone(false);
            return;
        }
        if (phonePads.padOf(name) != null) {
            return;
        }
        phonePads.open(name, pad -> {
            if (!phonesOnline || !name.equals(phonesName) || currentScreen != Screen.PHONES) {
                return;
            }
            if (pad == null) {
                phonesPanel.showOnlineThisPc(Assets.Texts.get("phones.noServer"));
            } else {
                phonesPanel.showOnlinePad(pad.shownCode(), pad.address(), pad.isPhoneConnected());
            }
        });
    }

    /**
     * A phone connected or went away: the cards of the Connect your phones screen follow.
     */
    private void showPhones() {
        if (phonesOnline) {
            PhonePadController.Pad pad = phonePads.padOf(phonesName);
            // The room hears it whichever screen is on view: the phone may connect a moment later.
            onlineController.tellPhone(pad != null && pad.isPhoneConnected());
            if (currentScreen == Screen.PHONES && pad != null) {
                phonesPanel.showOnlinePad(pad.shownCode(), pad.address(), pad.isPhoneConnected());
            }
            return;
        }
        if (currentScreen != Screen.PHONES) {
            return;
        }
        for (int row = 0; row < phonesPlayers.size(); row++) {
            PhonePadController.Pad pad = phonePads.padOf(phonesPlayers.get(row).trimmedName());
            if (pad != null) {
                phonesPanel.showPad(row, pad.shownCode(), pad.address(), pad.isPhoneConnected());
            }
        }
    }

    /**
     * The Tournament key of More modes on the New Game screen: the screen Tournament at this computer opens.
     */
    void openLocalTournament() {
        localTournament.open();
    }

    /**
     * @return the controller of the online tournament
     */
    TournamentController tournament() {
        return tournament;
    }

    /**
     * Daily challenge, in the row of the name on the main menu: the Daily challenge screen opens on today.
     */
    @Override
    public void dailyChallengeChosen() {
        dailyChallenge.open();
    }

    /**
     * Starts the game of the daily challenge on the game screen, in the view the player uses.
     *
     * @param game the game of the day
     * @return the game screen that shows it
     */
    GamePanel startChallenge(Game game) {
        int number;
        try {
            number = historyOf(game).nextGameId();
        } catch (UncheckedIOException ex) {
            number = 1;
        }
        gameController.startChallenge(game, number, gamePanel);
        showScreen(Screen.GAME);
        return gamePanel;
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
        SwingUtilities.invokeLater(() -> {
            // The offer belongs to the main menu: if the player already left it, the offer waits for the next
            // time the menu shows, and never opens over another screen.
            if (currentScreen != Screen.MENU || choices.contains(Settings.TUTORIAL_OFFERED)) {
                return;
            }
            remember(Settings.TUTORIAL_OFFERED, true);
            if (TutorialCard.askFirstTime(frame)) {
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
        // The arrow beside the title of the local leaderboard leads to the online one, read from the Panther server.
        achievementsScreen.showBoards(classic, standings, unlocked, playerAccount::leaderboard,
                playerAccount.profile().map(PlayerAccounts.Profile::name).orElse(null));
        showScreen(Screen.ACHIEVEMENTS);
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
     * "Back" (guest) or "Log Out" (admin or logged-in player): back to the welcome screen.
     */
    @Override
    public void logOutChosen() {
        if (adminController.admin().isAdmin()) {
            adminController.logoutRequested();
        } else {
            // A logged-in player logs out here; a guest only goes back.
            playerAccount.logout();
            playerPages.forget();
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
     * Edit Profile: the admin changes the username or the password of the admin; a logged-in player comes to the
     * page of the player's profile.
     */
    @Override
    public void profileChosen() {
        if (adminController.admin().isAdmin()) {
            adminController.openProfile();
        } else if (playerAccount.isLoggedIn()) {
            // Edit Profile of a logged-in player opens the page of the player's profile.
            playerProfileChosen();
        }
    }

    /**
     * New Game (on the main menu or the game-over screen): the setup of a normal game opens at once, for guests and
     * the admin alike. The admin starts a test game with Test &amp; Debug Game under Manage.
     */
    @Override
    public void newGameChosen() {
        if (currentScreen == Screen.GAME_OVER && localTournament.isActive()) {
            // After a game of the tournament at this computer the way leads back to its bracket.
            localTournament.showBracket();
            return;
        }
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
     * Board editor on the main menu (admin only): the setup of a test game opens, and the board editor with it.
     */
    public void boardEditorChosen() {
        testModeController.openEditorSetup();
    }

    /**
     * Play it in the board editor: the test game ends without a result and a normal match starts on the board.
     *
     * @param design the board
     * @param setups the players, in seat order
     */
    void playOnBoard(BoardDesign design, java.util.List<Player.Setup> setups) {
        exportCenter.forget();
        gameController.stop();
        setupController.playOnBoard(design, setups);
    }

    /**
     * Activity Log on the main menu (admin only): the log of every admin action on this computer, newest first.
     */
    @Override
    public void activityLogChosen() {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        activityLogScreen.showEntries(adminController.activityEntries());
        showScreen(Screen.ACTIVITY_LOG);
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
        exportHistory(historyPanel, line -> historyPanel.showMessage(Assets.Texts.get("export.exported"), line));
    }

    /**
     * Opens the export of the game history over a screen: first which games (the course's file or the file of the
     * additional game modes), then the file window; every game of the chosen file is written to a CSV file or an
     * Excel workbook.
     *
     * @param parent a component of the screen the windows open over
     * @param done   told the line that says what was written
     */
    void exportHistory(java.awt.Component parent, java.util.function.Consumer<String> done) {
        if (!adminController.admin().isAdmin()) {
            return;
        }
        HistoryFileDialog.choose(parent, false).ifPresent(additional -> ImportDialog.chooseFileToSave(
                parent, Assets.Texts.get("history.exportTitle"), Assets.Texts.get(additional
                        ? "history.exportNameAdditional" : "history.exportName")).ifPresent(file -> {
            try {
                int games = (additional ? additionalHistory : history).export(file);
                adminController.activityLog().record(ActivityLog.Kind.HISTORY_EXPORTED, games, file.getFileName());
                done.accept(Assets.Texts.get("history.exported", games, file.getFileName()));
            } catch (IOException | UncheckedIOException e) {
                Popups.Message.error(parent, Assets.Texts.get("history.exportFailed"),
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
        rememberMusicOfPlayer();
    }

    /** The name of the player whose music choice is in use now; empty for a guest. */
    private String musicOwner = "";

    /**
     * Keeps the music choice of the logged-in player (where the music comes from, random order, repeat and the
     * chosen song) under the player's name on this computer, so it is there again the next time this player logs
     * in. A guest has no choice of their own: the choice of the computer is used.
     */
    private void rememberMusicOfPlayer() {
        if (playerAccount == null || adminController.admin().isAdmin()) {
            return;
        }
        playerAccount.profile().ifPresent(profile -> remember(Settings.MUSIC_OF
                + profile.name().toLowerCase(java.util.Locale.ROOT), new model.MusicChoice(
                Assets.Sound.source().name(), Assets.Sound.isShuffle(), Assets.Sound.isRepeat(),
                Assets.Sound.place().map(Assets.Sound.Place::file).orElse("")).encode()));
    }

    /**
     * A player logged in: the music choice this player made the last time is used again. A player who never chose
     * keeps what plays now. The player can choose again at any time in Settings.
     *
     * @param name the name of the player
     */
    private void useMusicOf(String name) {
        java.util.Optional<model.MusicChoice> chosen = model.MusicChoice.decode(
                choices.get(Settings.MUSIC_OF + name.toLowerCase(java.util.Locale.ROOT), ""));
        if (chosen.isEmpty()) {
            return;
        }
        model.MusicChoice kept = chosen.get();
        try {
            musicSourceOf(Assets.Sound.Source.valueOf(kept.source()));
        } catch (IllegalArgumentException unknown) {
            // A source this version does not know: what plays now stays.
        }
        Assets.Sound.setShuffle(kept.shuffle());
        remember(Settings.SHUFFLE, Assets.Sound.isShuffle());
        Assets.Sound.setRepeat(kept.repeat());
        remember(Settings.REPEAT, Assets.Sound.isRepeat());
        String playing = Assets.Sound.place().map(Assets.Sound.Place::file).orElse("");
        if (!kept.song().isEmpty() && !kept.song().equals(playing)) {
            List<Assets.Sound.Track> tracks = Assets.Sound.tracks();
            for (int i = 0; i < tracks.size(); i++) {
                if (tracks.get(i).song() != null
                        && tracks.get(i).song().file().getFileName().toString().equals(kept.song())) {
                    Assets.Sound.playTrack(i);
                    break;
                }
            }
        }
    }

    private void musicSourceOf(Assets.Sound.Source source) {
        Assets.Sound.setSource(source);
        remember(Settings.MUSIC_SOURCE, source.name());
    }

    /**
     * Plays a song chosen in the Sound window.
     */
    @Override
    public void trackChosen(int index) {
        Assets.Sound.playTrack(index);
        rememberMusicOfPlayer();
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
        rememberMusicOfPlayer();
    }

    /**
     * Plays a track again and again, or goes on to the next.
     */
    @Override
    public void repeatChanged(boolean on) {
        Assets.Sound.setRepeat(on);
        remember(Settings.REPEAT, on);
        rememberMusicOfPlayer();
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
     * Switches the worlds of the board on or off; while they are off every board is the classic one.
     */
    @Override
    public void worldsSwitched(boolean on) {
        remember(Settings.WORLDS, on);
        Worlds.setOn(on);
        frame.repaint();
    }

    /**
     * Changes the world of every board.
     */
    @Override
    public void worldChosen(Worlds.World world) {
        remember(Settings.WORLD, world.name());
        Worlds.choose(world);
        frame.repaint();
    }

    /**
     * Changes the weather over the worlds.
     */
    @Override
    public void weatherChanged(Worlds.Weather weather) {
        remember(Settings.WEATHER, weather.name());
        Worlds.setWeather(weather);
        frame.repaint();
    }

    /**
     * Changes the look of the small map of the 3D view, flat or round, on every board.
     */
    @Override
    public void minimapChanged(BoardPanel.MinimapStyle style) {
        remember(Settings.MINIMAP, style.name());
        BoardPanel.setMinimap(style);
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
     * Opens the helper panther over a screen. The answers are read from the answers file of the language every
     * time, so a change of the file shows at the next opening; the model finds the answer to each question.
     *
     * @param over      a component of the screen the window stands over
     * @param situation what is happening in a match right now, or {@code null} outside a match
     */
    void showHelper(java.awt.Component over, String situation) {
        Helper helper = Helper.parse(Assets.Texts.helperLines());
        HelperWindow.show(over, helper.greeting(), helper.readyQuestions(),
                question -> helper.reply(question, situation).text());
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
            if (tutorialMoves) {
                SwingUtilities.invokeLater(() -> tutorial.moveTo(gamePanel));
            }
        }
        tutorialMoves = false;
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
     * Stand-in of the match that was just started (the extra settings of the New Game screen).
     *
     * @param on {@code true} if a player who has to go can let the computer play on
     */
    void offerStandIn(boolean on) {
        gameController.offerStandIn(on);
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
        if (recordings != null && recordings.isReplaying()) {
            // The game of a recording that is watched again reached its end: nothing is saved, the page returns.
            recordings.replayReachedEnd();
            return;
        }
        // A recording that still runs ends with the match.
        recordClock.stop();
        // The game screen as it stands at the end, for the game recap to play its moments over.
        recapBackdrop = gamePanel.snapshot(960);
        finishedLabel = null;
        gameOverPanel.showReward(0, 0);
        // The people who played at this computer, asked before the match is taken off the screen.
        List<Player> playersHere = gameController.playersHere(game);
        boolean playedOnline = gameController.isOnline();
        gameOverPanel.setRematchOffered(setupController.canRematch(game) && !tutorial.isTutorial(game));
        // After a game of a tournament the way leads back to the tournament: Return to tournament, no New Game.
        boolean ofTournament = localTournament.isGame(game) || tournament.isActive();
        gameOverPanel.setTournament(ofTournament);
        if (localTournament.isGame(game)) {
            tournamentGames.put(game, new PlayedHere(null, -1, recapBackdrop));
        }
        if (onlineController.isWatching()) {
            // A game of the tournament that was only watched here is no match of this computer: nothing is saved,
            // and the bracket shows again.
            gameController.stop();
            onlineController.matchEnded();
            tournament.gameLeft();
            return;
        }
        // A game of the tournament at this computer: its winner moves on in the bracket.
        localTournament.finished(game);
        // Every match that ended goes to the log of the system report, also one that was left early; the tutorial
        // and the admin's test games are not matches of the players.
        if (!tutorial.isTutorial(game) && !game.isTestGame()) {
            gameLog.record(game, gameController.isOnline(), java.time.LocalDate.now());
        }
        gameController.stop();
        // An online match is over for its room too; it is saved here like every match played at this computer.
        onlineController.matchEnded();
        if (localTournament.endedByQuit()) {
            // A player quit a game of the tournament at this computer: the other player moves on, and the bracket
            // shows at once with the versus card of that game.
            localTournament.showBracket();
            return;
        }
        if (dailyChallenge.isChallenge(game)) {
            // The daily challenge is never saved as a match: its result is shown on its own screen.
            dailyChallenge.finished(game);
            return;
        }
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
            keepLog(null);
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
        finishedLabel = label;
        if (saved) {
            keepLog(label);
        }
        if (tournamentGames.containsKey(game)) {
            tournamentGames.put(game, new PlayedHere(label, gameId, recapBackdrop));
        }
        gameOverPanel.showSaved(gameId, label, saved);
        gameOverPanel.setNewAchievements(newAchievements(game, unlocked));
        gameOverPanel.showResult(game.state());
        showScreen(Screen.GAME_OVER);
        rewardLoggedInPlayer(game, playersHere, playedOnline);
    }

    // ------------------------------------------------------------------ the game log, recording and reports

    /**
     * A match came onto the game screen: its log starts, and Record game is offered unless the match is never
     * kept (the tutorial, the daily challenge, a test game of the admin).
     *
     * @param game    the match
     * @param notKept {@code true} for the tutorial and the daily challenge
     */
    void matchShown(Game game, boolean notKept) {
        recordClock.stop();
        recordingFrom = -1;
        recorded.clear();
        if (recordings != null && recordings.isReplaying()) {
            // A recording that is watched again is no match of its own: it has no log and cannot be recorded.
            matchRecord = null;
            recordedGame = null;
            return;
        }
        stageShown = "";
        recordedGame = game;
        matchRecord = new GameRecord(game, java.time.Clock.systemUTC());
        if (gamePanel != null) {
            gamePanel.setRecordOffered(!notKept && !game.isTestGame());
        }
    }

    /**
     * @return how many actions the match on the game screen has had so far, as its replay counts them
     */
    private int actionsNow() {
        if (recordedGame == null) {
            return 0;
        }
        return gameController.isOnline() ? onlineController.tapeActions() : Math.max(0,
                Replay.actionsSoFar(recordedGame));
    }

    /**
     * Record game on the game screen: the first press starts a recording, the next press of the same key stops
     * it. A recording is a part of the log of the match, from the first press to the second.
     */
    void recordToggled() {
        if (recordings != null && recordings.isReplaying()) {
            // While a recording is watched again the same key is Pause and Play.
            recordings.togglePause();
            return;
        }
        if (matchRecord == null) {
            return;
        }
        if (recordingFrom < 0) {
            recordingFrom = matchRecord.now();
            recordingStep = actionsNow();
            recordingMoment = recordedGame == null ? 0 : recordedGame.bigMoments().size();
            recordClock.start();
            showRecordingTime();
        } else {
            stopRecording();
        }
    }

    private void showRecordingTime() {
        if (matchRecord == null || recordingFrom < 0) {
            return;
        }
        long seconds = (matchRecord.now() - recordingFrom) / 1000;
        gamePanel.showRecording(true, String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60,
                seconds % 60));
    }

    private void stopRecording() {
        recordClock.stop();
        if (recordingFrom >= 0 && matchRecord != null) {
            recorded.add(new long[]{recordingFrom, matchRecord.now(), recordingStep, actionsNow(), recordingMoment,
                    recordedGame == null ? recordingMoment : recordedGame.bigMoments().size()});
        }
        recordingFrom = -1;
        gamePanel.showRecording(false, "");
    }

    /**
     * The match on the game screen ended: its log is kept under the number of the game, and with it the parts that
     * were recorded. A match that got no number (it was quit) keeps its log only if a part of it was recorded.
     *
     * @param label the number of the game as it is shown, or {@code null} for a match without a number
     */
    private void keepLog(String label) {
        stopRecording();
        if (matchRecord == null) {
            return;
        }
        String name = label != null ? label : recorded.isEmpty() ? null : "R" + System.currentTimeMillis();
        if (name != null && gameLogs.save(name, matchRecord)) {
            // The replay of the game is kept with its recordings, so Watch can play them again.
            Optional<Replay> replay = recorded.isEmpty() || recordedGame == null ? Optional.empty()
                    : gameController.isOnline() ? onlineController.replay() : Replay.ofGame(recordedGame);
            replay.ifPresent(tape -> gameLogs.saveReplay(name, tape));
            GameRecord.Head head = matchRecord.head();
            int winner = matchRecord.winner().orElse(-1);
            for (long[] part : recorded) {
                gameLogs.addRecording(name, part[0], part[1], System.currentTimeMillis(), new GameLogs.About(
                        head.level(), winner < 0 ? "" : head.names().get(winner), stageShown,
                        head.colors().isEmpty() ? 0x7C3AED : head.colors().get(Math.max(0, winner)),
                        (int) part[2], (int) part[3], (int) Math.max(0, part[5] - part[4]), (int) part[4], ""));
            }
        }
        recorded.clear();
    }

    /**
     * The speed key of a recording that is watched again.
     */
    void replaySpeedRequested() {
        if (recordings != null) {
            recordings.faster();
        }
    }

    /**
     * My recordings on the Game history.
     */
    @Override
    public void historyRecordingsRequested() {
        recordings.open(() -> showScreen(Screen.HISTORY));
    }

    /**
     * @return what the page My recordings and the replay need from the app
     */
    private RecordingsController.Host recordingsHost() {
        return new RecordingsController.Host() {
            @Override
            public java.awt.Component window() {
                return frame;
            }

            @Override
            public void showRecordings() {
                showScreen(Screen.RECORDINGS);
            }

            @Override
            public GamePanel gameScreen() {
                return gamePanel;
            }

            @Override
            public void showReplay(OnlinePlayController play, String label) {
                int number;
                try {
                    number = Integer.parseInt(label.replaceAll("[^0-9]", ""));
                } catch (NumberFormatException ex) {
                    number = 0;
                }
                gameController.startReplay(play, number, gamePanel);
                showScreen(Screen.GAME);
            }

            @Override
            public void showBigMoments(Game game, List<Game.BigMoment> moments, String label) {
                // The game screen as it stands at the end of the recording, for the moments to play over.
                gamePanel.bind(game.state(), 0);
                if (gamePanel.getWidth() <= 0 || gamePanel.getHeight() <= 0) {
                    gamePanel.setSize(frame.getContentPane().getSize());
                }
                gamePanel.validate();
                recapBack = () -> showScreen(Screen.RECORDINGS);
                recapPanel.setBackWords(Assets.Texts.get("recordings.backToMine"));
                recapPanel.showRecap(game.state(), moments, label, gamePanel.snapshot(960));
                showScreen(Screen.RECAP);
            }
        };
    }

    /**
     * Game log on the Game history: the log of the chosen game opens, if this computer kept one.
     *
     * @param label the number of the game as the table shows it
     */
    @Override
    public void historyLogRequested(String label) {
        Optional<GameRecord> log = gameLogs.load(label);
        if (log.isEmpty()) {
            Popups.Message.info(frame, Assets.Texts.get("gamelog.none"));
            return;
        }
        moderation.showLog(log.get(), () -> showScreen(Screen.HISTORY));
    }

    /**
     * The flag of an online match: Report a player opens with the other players of the room.
     */
    void reportPlayerRequested() {
        String mine = "";
        List<ReportWindows.Candidate> others = new java.util.ArrayList<>();
        for (OnlineController.PhoneRow row : onlineController.phoneRows()) {
            if (row.mine()) {
                mine = row.name();
            } else {
                others.add(new ReportWindows.Candidate(row.name(), row.color() == null ? 0x8B5CF6
                        : row.color().rgb() & 0xFFFFFF));
            }
        }
        moderation.reportPlayer(mine, others, onlineController.roomCode());
    }

    /**
     * Report a bug on the Settings screen.
     */
    @Override
    public void bugReportChosen() {
        moderation.reportBug(screenBeforeSettings.name(), settingsShot);
    }

    /**
     * Admin inbox on the main menu of the admin.
     */
    @Override
    public void adminInboxChosen() {
        moderation.openInbox();
    }

    /**
     * Players on the main menu of the admin.
     */
    @Override
    public void adminPlayersChosen() {
        moderation.openPlayers();
    }

    /**
     * The admin logged in at this computer: the same login is used at the Panther server, for the inbox.
     *
     * @param name     the username of the admin
     * @param password a copy of the password; wiped once it was used
     */
    void adminLoggedIn(String name, char[] password) {
        // The online profile of the admin opens together with the login of the admin.
        adminPlayer.adminLoggedIn(password.clone(), this::refreshSession);
        moderation.adminLoggedIn(name, password);
    }

    /**
     * The admin logged out, and with the admin the online profile the admin used.
     */
    void adminLoggedOut() {
        moderation.adminLoggedOut();
        adminPlayer.adminLoggedOut();
        frame.setCursor(java.awt.Cursor.getDefaultCursor());
        playerAccount.logout();
        playerPages.forget();
    }

    /**
     * @return {@code true} while the admin is logged in
     */
    boolean isAdmin() {
        return adminController.admin().isAdmin();
    }

    /**
     * @return the online profile the admin (or a player) is logged in to
     */
    Optional<model.PlayerAccounts.Profile> onlineProfile() {
        return playerAccount.profile();
    }

    /**
     * Create online profile on the admin's page: a player profile is made on the Panther server and kept for the
     * admin, who is logged in to it from now on together with the login of the admin.
     *
     * @param then told what went wrong, or {@code null}, on the screen thread
     */
    void createAdminOnlineProfile(java.util.function.Consumer<String> then) {
        if (!isAdmin()) {
            return;
        }
        frame.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        adminPlayer.open(problem -> {
            frame.setCursor(java.awt.Cursor.getDefaultCursor());
            then.accept(problem);
        });
    }

    /**
     * The admin wants to log in to an online profile, or to another one: the login screen of the players opens.
     * Logged in or registered there, the admin stays the admin, that profile is the online profile of the admin from
     * now on, and the admin's page shows it; Back returns to the admin's page.
     */
    void openAdminPlayerLogin() {
        if (!isAdmin()) {
            return;
        }
        // Here only a login of a player counts: a wrong one must not lock the login of the admin.
        playerAccount.setAdminGate(null);
        playerAccount.setKeeper((name, password) -> {
            if (isAdmin()) {
                adminPlayer.remember(name, password);
            } else {
                java.util.Arrays.fill(password, '\0');
            }
        });
        playerAccount.openLogin(() -> {
            if (isAdmin()) {
                playerPages.forget();
                adminController.openOnlineProfile();
            } else {
                // The admin logged out while the server was still answering.
                playerAccount.logout();
            }
        }, adminController::openOnlineProfile);
        showScreen(Screen.PLAYER_LOGIN);
    }

    /**
     * Edit online profile on the admin's page: the Edit window every player has, over the admin's page.
     *
     * @param over a component of the admin's page
     */
    void editAdminOnlineProfile(java.awt.Component over) {
        playerPages.editOver(over);
    }

    /**
     * @param name the name of the player who is logged in
     * @return the password of the online profile of the admin, if that is the one, so the admin does not type it
     */
    Optional<char[]> knownPasswordOf(String name) {
        return isAdmin() ? adminPlayer.passwordOf(name) : Optional.empty();
    }

    /**
     * The admin changed the password of the online profile: the new one is kept for the next time.
     *
     * @param name     the name of the player
     * @param password a copy of the new password; wiped here
     */
    void keepPlayerPassword(String name, char[] password) {
        adminPlayer.remember(name, password);
    }

    /**
     * The admin changed the password of the admin: the kept login of the online profile is locked with the new one.
     *
     * @param password a copy of the new password; wiped here
     */
    void adminPasswordChanged(char[] password) {
        adminPlayer.adminPasswordChanged(password);
    }

    /**
     * What the game-over screen needs to show a game of the tournament at this computer again.
     *
     * @param label    the number of the game as it is shown, or {@code null} for a game that was quit
     * @param gameId   its number in the history, or -1
     * @param backdrop the game screen as it stood at the end, for the game recap
     */
    private record PlayedHere(String label, int gameId, java.awt.image.BufferedImage backdrop) {
    }

    /** The games of the tournament at this computer that were played, for Game recap on their versus cards. */
    private final java.util.Map<Game, PlayedHere> tournamentGames = new java.util.IdentityHashMap<>();

    /**
     * Game recap on the versus card of a game of the tournament at this computer: its game-over screen shows
     * again, with its awards, its recap and Return to tournament.
     *
     * @param game the game
     */
    private void showPlayedTournamentGame(Game game) {
        PlayedHere kept = tournamentGames.get(game);
        if (kept == null) {
            return;
        }
        finishedMatch = game;
        finishedLabel = kept.label();
        recapBackdrop = kept.backdrop();
        gameOverPanel.showReward(0, 0);
        gameOverPanel.setRematchOffered(false);
        gameOverPanel.setTournament(true);
        gameOverPanel.setNewAchievements(java.util.List.of());
        if (kept.label() == null) {
            gameOverPanel.showQuit();
        } else {
            gameOverPanel.showSaved(kept.gameId(), kept.label(), true);
        }
        gameOverPanel.showResult(game.state());
        showScreen(Screen.GAME_OVER);
    }

    /**
     * The names of the players of the match that was started from New Game who play it with a profile. Empty for a
     * match that was not started there (a continued game): then a player counts by the name of the profile.
     */
    private java.util.Set<String> profilePlayers = java.util.Set.of();

    /**
     * @param names the names of the players of the match that starts now who play it with a profile
     */
    void setProfilePlayers(java.util.Set<String> names) {
        profilePlayers = java.util.Set.copyOf(names);
    }

    /**
     * A game that was played to the end counts for the profiles of the logged-in players who played it: the Panther
     * server keeps the game and decides the experience points and the coins. The victory screen shows the reward of
     * the player of the main menu under the banner, or of the first logged-in player if that one did not play. In an
     * online match the player of this computer plays with the profile of the main menu.
     *
     * @param game        the finished game
     * @param playersHere the people who played it at this computer
     * @param online      {@code true} for an online match
     */
    private void rewardLoggedInPlayer(Game game, List<Player> playersHere, boolean online) {
        Optional<PlayerAccounts.Profile> main = playerAccount.profile();
        java.time.LocalDate today = java.time.LocalDate.now();
        boolean[] shown = {false};
        if (online) {
            if (main.isPresent() && playersHere.size() == 1) {
                playerAccount.reportGame(PlayedGame.of(game, playersHere.get(0), today),
                        reward -> showReward(game, reward, shown, true));
            }
            return;
        }
        for (Player player : playersHere) {
            boolean counts = profilePlayers.isEmpty()
                    ? main.map(profile -> profile.name().equalsIgnoreCase(player.name())).orElse(false)
                    : profilePlayers.stream().anyMatch(name -> name.equalsIgnoreCase(player.name()));
            if (counts && playerAccount.isLoggedIn(player.name())) {
                boolean isMain = main.map(profile -> profile.name().equalsIgnoreCase(player.name())).orElse(false);
                playerAccount.reportGame(player.name(), PlayedGame.of(game, player, today),
                        reward -> showReward(game, reward, shown, isMain));
            }
        }
        profilePlayers = java.util.Set.of();
    }

    private void showReward(Game game, PlayerAccounts.Reward reward, boolean[] shown, boolean ofMainPlayer) {
        if (reward == null || finishedMatch != game || shown[0] && !ofMainPlayer) {
            return;
        }
        shown[0] = true;
        gameOverPanel.showReward(reward.xp(), reward.coins());
    }

    /**
     * Quit Game or Esc: after a confirmation the match ends now. Nobody wins unless a player already finished by the
     * rules, and the unfinished match is not saved to the history (FR-56).
     */
    void quitGameRequested() {
        if (recordings != null && recordings.isReplaying()) {
            // Quit Game while a recording is watched again just closes it.
            recordings.leaveReplay();
            return;
        }
        if (gameController.isRunning() && gameController.isOnline()) {
            if (onlineController.isWatching()) {
                // A watcher of a tournament game just stops watching.
                onlineController.leaveMatch();
                tournament.gameLeft();
                return;
            }
            // An online match goes on for the others; only this player leaves, and the computer plays for them.
            // A game of a tournament is lost by the player who leaves it, and that player is out.
            if (Popups.Message.confirm(frame, Assets.Texts.get(tournament.isActive() ? "tournament.quitGameOnline"
                    : "online.quitConfirm"))
                    && gameController.isRunning() && gameController.isOnline()) {
                // What this player recorded of the match is kept before the room is left.
                keepLog(null);
                onlineController.leaveMatch();
                if (tournament.isActive()) {
                    tournament.gameLeft();
                } else {
                    showScreen(Screen.MENU);
                }
            }
            return;
        }
        if (!gameController.isRunning()) {
            return;
        }
        Game running = gameController.currentGame();
        Optional<Player> leaver = localTournament.wouldQuit(running);
        if (leaver.isPresent()) {
            // A game of the tournament at this computer: who quits loses the game and is out of the tournament.
            if (confirmWhilePaused(Assets.Texts.get("tournament.local.quitGame", leaver.get().name()))) {
                localTournament.quitBy(leaver.get());
                gameController.quitConfirmed();
            }
            return;
        }
        if (running == null || !SavedGame.canSave(running) || localTournament.isGame(running)) {
            // A test game of the admin is not saved: Quit Game asks only whether to quit.
            if (confirmWhilePaused(Assets.Texts.get("game.quitConfirm"))) {
                gameController.quitConfirmed();
            }
            return;
        }
        // F11: Stay, Save and quit, or Quit without saving; with Stand-in also: only this player leaves.
        switch (askLeaveWhilePaused()) {
            case SAVE_AND_QUIT -> saveAndQuit(running);
            case QUIT_WITHOUT_SAVING -> gameController.quitConfirmed();
            case STAND_IN -> gameController.standInForCurrentPlayer();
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
        // What was recorded of the match is kept, as when a match ends or is quit.
        keepLog(null);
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
            return SaveWindows.askLeave(frame, gameController.standInCandidate().map(Player::name).orElse(null));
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
            // A room this computer is in is told that this player leaves, and so is a tournament.
            onlineController.leaveBeforeExit();
            tournament.leaveBeforeExit();
            // Where the song stopped, so it goes on from there the next time.
            Assets.Sound.place().ifPresent(at -> remember(Settings.MUSIC_PLACE, at.file() + "|" + at.millis()));
            if (!musicOwner.isEmpty()) {
                rememberMusicOfPlayer();
            }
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
        if (tournament.isActive()) {
            // After a game of a tournament the way leads back to its bracket.
            tournament.gameLeft();
            return;
        }
        if (localTournament.isActive()) {
            localTournament.showBracket();
            return;
        }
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
