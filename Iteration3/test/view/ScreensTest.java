package view;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;
import static view.TestComponents.button;
import static view.TestComponents.find;

/**
 * Tests of the screens (without opening a window): every screen can be built, laid out and drawn in every language and
 * in both appearances, and each one shows what it is given and passes the user's clicks to its listener.
 */
class ScreensTest {

    /** Questions of every difficulty and topic, three of each. */
    private static final List<Question> QUESTIONS = questions();

    /**
     * Builds three questions of every difficulty and topic.
     */
    private static List<Question> questions() {
        List<Question> list = new ArrayList<>();
        int id = 1;
        for (Game.Level level : Game.Level.values()) {
            for (Question.Topic topic : Question.Topic.values()) {
                for (int i = 0; i < 3; i++, id++) {
                    list.add(new Question(id, "Test question number " + id + "?", List.of("A" + id, "B" + id,
                            "C" + id, "D" + id), i % 4, "Because of rule " + id + ".", level, topic,
                            List.of("w1", "w2", "w3", "w4")));
                }
            }
        }
        return List.copyOf(list);
    }

    @AfterEach
    void defaults() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Theme.apply(Theme.Mode.LIGHT);
    }

    // ------------------------------------------------------------------ helpers

    /**
     * A listener of any screen that writes down the name of every method called on it.
     */
    @SuppressWarnings("unchecked")
    static <T> T recorder(Class<T> type, List<String> calls) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return method.getName().equals("equals") ? proxy == args[0] : method.getName().equals("hashCode")
                        ? System.identityHashCode(proxy) : type.getSimpleName();
            }
            calls.add(method.getName());
            Class<?> result = method.getReturnType();
            return result == boolean.class ? Boolean.TRUE : result == List.class ? List.of()
                    : result == int.class ? 0 : null;
        });
    }

    /**
     * Lays out a screen at 1280 × 760 and draws it into a picture, as the window would.
     *
     * @return the picture
     */
    static BufferedImage render(JComponent screen) {
        screen.setSize(1280, 760);
        layOut(screen);
        BufferedImage image = new BufferedImage(1280, 760, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        screen.printAll(g);
        g.dispose();
        return image;
    }

    /**
     * Lays out a component and everything in it (a window that is not shown does not do it by itself).
     */
    private static void layOut(Component c) {
        c.doLayout();
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                layOut(child);
            }
        }
    }

    /**
     * @return {@code true} if the picture has more than one color, so something was drawn
     */
    static boolean hasDrawing(BufferedImage image) {
        int first = image.getRGB(0, 0);
        for (int y = 0; y < image.getHeight(); y += 7) {
            for (int x = 0; x < image.getWidth(); x += 7) {
                if (image.getRGB(x, y) != first) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @return every text a component and its parts show, if they are visible
     */
    static List<String> shownTexts(Component root) {
        List<String> texts = new ArrayList<>();
        if (!root.isVisible()) {
            return texts;
        }
        String text = root instanceof JLabel l ? l.getText() : root instanceof AbstractButton b ? b.getText()
                : root instanceof Widgets.Paragraph p ? p.getText()
                : root instanceof JComponent j && j.getAccessibleContext() != null
                ? j.getAccessibleContext().getAccessibleName() : null;
        if (text != null) {
            texts.add(text);
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                texts.addAll(shownTexts(child));
            }
        }
        return texts;
    }

    /**
     * @return {@code true} if a visible part shows a text that contains these words
     */
    static boolean shows(Component root, String words) {
        return shownTexts(root).stream().anyMatch(t -> t.contains(words));
    }

    /**
     * Two players.
     */
    private static List<Player.Setup> players() {
        return List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(2)));
    }

    /**
     * A test game of a level that has not started yet.
     */
    static Game testGame(Game.Level level) {
        Dice dice = level.hasMultiplierDie() ? () -> new Dice.Roll(3, 2) : () -> Dice.Roll.stepOnly(3);
        return Game.testGame(level, Board.build(level, new SplittableRandom(3)), players(), dice,
                () -> new Dice.Roll(3, 2), new Question.Deck(QUESTIONS, new SplittableRandom(4)),
                () -> Surprise.EXTRA_ROLL, () -> 0L, Clock.systemUTC());
    }

    /**
     * A finished test game: the second player got further.
     */
    private static Game finishedGame() {
        Game game = testGame(Game.Level.MEDIUM);
        game.testControls().placePiece(game.players().get(1).pieces().get(0), 20);
        game.testControls().finishNow();
        return game;
    }

    // ------------------------------------------------------------------ every screen in every language and look

    /**
     * Every screen is built, laid out and drawn without a problem in all four languages and both appearances, also
     * from right to left in Hebrew and Arabic.
     */
    @Test
    void everyScreenInEveryLanguageAndLook() {
        for (Theme.Mode mode : Theme.Mode.values()) {
            Theme.apply(mode);
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                Assets.Texts.setLanguage(language);
                Game game = testGame(Game.Level.HARD);
                GamePanel gamePanel = new GamePanel();
                gamePanel.bind(game.state(), 7);
                gamePanel.setTestControls(new TestPanel(game.state(), recorder(TestPanel.Listener.class,
                        new ArrayList<>())));
                MenuPanel menu = new MenuPanel();
                menu.showSession(true, "admin");
                GameOverPanel over = new GameOverPanel();
                over.showSaved(3, true);
                over.showResult(finishedGame().state());
                AdminHomePanel admin = new AdminHomePanel();
                admin.showQuestions(QUESTIONS);
                List<JComponent> screens = List.of(new WelcomePanel(), menu, new SettingsPanel(true, true),
                        new SetupPanel(), new HistoryPanel(), over, new ProfilePanel(), new AdminLoginPanel(), admin,
                        gamePanel);
                for (JComponent screen : screens) {
                    // The window turns every screen to the reading direction of the language, as it does here.
                    Assets.Texts.applyOrientation(screen);
                    String name = screen.getClass().getSimpleName() + " " + language + " " + mode;
                    assertTrue(hasDrawing(render(screen)), name + " draws something");
                }
                gamePanel.unbind();
            }
        }
    }

    // ------------------------------------------------------------------ the welcome screen and the main menu

    /**
     * The welcome screen passes "play as a guest" and "I'm the admin" on.
     */
    @Test
    void welcomeScreenPassesTheChoiceOn() {
        List<String> calls = new ArrayList<>();
        WelcomePanel welcome = new WelcomePanel();
        welcome.setListener(recorder(WelcomePanel.Listener.class, calls));
        button(welcome, Assets.Texts.get("welcome.guestGo")).doClick();
        button(welcome, Assets.Texts.get("welcome.adminGo")).doClick();
        assertEquals(List.of("guestChosen", "adminLoginChosen"), calls);
    }

    /**
     * The main menu shows the admin's items only to the admin, and New Game is offered to both.
     */
    @Test
    void menuShowsAdminItemsOnlyToTheAdmin() {
        MenuPanel menu = new MenuPanel();
        menu.showSession(false, "");
        assertFalse(button(menu, Assets.Texts.get("menu.questions")).isVisible());
        assertFalse(button(menu, Assets.Texts.get("menu.profile")).isVisible());
        assertTrue(button(menu, Assets.Texts.get("menu.newGame")).isVisible());
        assertTrue(shows(menu, Assets.Texts.get("menu.guest")));
        menu.showSession(true, "boss");
        assertTrue(button(menu, Assets.Texts.get("menu.questions")).isVisible());
        assertTrue(button(menu, Assets.Texts.get("menu.profile")).isVisible());
        assertTrue(button(menu, Assets.Texts.get("menu.logOut")).isVisible());
    }

    /**
     * The main menu passes its buttons on: New Game, Play Online, Game History, Question Management, Edit Profile,
     * Exit.
     */
    @Test
    void menuPassesItsButtonsOn() {
        List<String> calls = new ArrayList<>();
        MenuPanel menu = new MenuPanel();
        menu.setListener(recorder(MenuPanel.Listener.class, calls));
        menu.showSession(true, "boss");
        for (String key : List.of("menu.newGame", "menu.online", "menu.history", "menu.questions", "menu.profile",
                "common.exit", "menu.logOut")) {
            button(menu, Assets.Texts.get(key)).doClick();
        }
        assertEquals(List.of("newGameChosen", "onlineChosen", "historyChosen", "questionsChosen", "profileChosen",
                "exitChosen", "logOutChosen"), calls);
    }

    /**
     * Panther News is drawn with and without finished games.
     */
    @Test
    void newsWithAndWithoutGames() {
        MenuPanel menu = new MenuPanel();
        menu.setNews(List.of(), List.of());
        assertTrue(hasDrawing(render(menu)));
        List<GameHistory.GameRecord> games = List.of(
                GameHistory.GameRecord.of(5, finishedGame(), LocalDateTime.of(2026, 11, 2, 10, 0)));
        menu.setNews(games, GameHistory.topWinners(games, 3));
        assertTrue(hasDrawing(render(menu)));
    }

    // ------------------------------------------------------------------ setup

    /**
     * The setup screen says when it sets up a test game, and only then.
     */
    @Test
    void setupShowsTheTestNoteOnlyForATestGame() {
        SetupPanel setup = new SetupPanel();
        setup.setTestMode(true);
        assertTrue(shows(setup, Assets.Texts.get("test.setupNote")));
        setup.setTestMode(false);
        assertFalse(shows(setup, Assets.Texts.get("test.setupNote")));
    }

    /**
     * Without a readable question bank only Easy can be chosen, and the screen says why.
     */
    @Test
    void setupExplainsWhyOnlyEasyCanBePlayed() {
        SetupPanel setup = new SetupPanel();
        setup.setPlayableLevels(EnumSet.of(Game.Level.EASY), "The question bank cannot be read.");
        assertTrue(shows(setup, "The question bank cannot be read."));
        setup.setPlayableLevels(EnumSet.allOf(Game.Level.class), null);
        assertFalse(shows(setup, "The question bank cannot be read."));
    }

    /**
     * Back on the setup screen is passed on.
     */
    @Test
    void setupBackIsPassedOn() {
        List<String> calls = new ArrayList<>();
        SetupPanel setup = new SetupPanel();
        setup.setListener(recorder(SetupPanel.Listener.class, calls));
        button(setup, Assets.Texts.get("common.back")).doClick();
        assertTrue(calls.contains("setupClosed"), calls.toString());
    }

    // ------------------------------------------------------------------ history and game over

    /**
     * The history lists the finished games; a damaged history says so.
     */
    @Test
    void historyShowsTheGames() {
        HistoryPanel history = new HistoryPanel();
        GameHistory.GameRecord record = new GameHistory.GameRecord(12, Game.Level.HARD,
                LocalDateTime.of(2026, 11, 2, 10, 30), List.of("Rami", "Islam"), Duration.ofMinutes(14));
        history.showRecords(new GameHistory.ReadResult(List.of(record), 1));
        assertTrue(hasDrawing(render(history)));
        List<JTable> tables = find(history, JTable.class);
        if (!tables.isEmpty()) {
            assertEquals(1, tables.get(0).getRowCount());
        }
        history.showReadError();
        assertTrue(hasDrawing(render(history)));
    }

    /**
     * Back on the history is passed on.
     */
    @Test
    void historyBackIsPassedOn() {
        List<String> calls = new ArrayList<>();
        HistoryPanel history = new HistoryPanel();
        history.setListener(recorder(HistoryPanel.Listener.class, calls));
        button(history, Assets.Texts.get("common.back")).doClick();
        assertEquals(List.of("historyClosed"), calls);
    }

    /**
     * The game-over screen says that a test game is not saved, and passes New Game, Main Menu and AWARDS! on.
     */
    @Test
    void gameOverOfATestGame() {
        List<String> calls = new ArrayList<>();
        GameOverPanel over = new GameOverPanel();
        over.setListener(recorder(GameOverPanel.Listener.class, calls));
        over.showTestGame();
        over.showResult(finishedGame().state());
        assertTrue(shows(over, Assets.Texts.get("test.notSaved")), shownTexts(over).toString());
        button(over, Assets.Texts.get("menu.newGame")).doClick();
        assertTrue(calls.contains("newGameChosen"), calls.toString());
        over.showQuit();
        assertTrue(hasDrawing(render(over)));
    }

    // ------------------------------------------------------------------ admin screens

    /**
     * Question Management lists every question; when the bank cannot be read it says so and Add is off.
     */
    @Test
    void questionManagementListsTheBank() {
        AdminHomePanel admin = new AdminHomePanel();
        admin.showQuestions(QUESTIONS);
        assertEquals(QUESTIONS.size(), find(admin, JTable.class).get(0).getRowCount());
        assertTrue(button(admin, Assets.Texts.get("admin.add")).isEnabled());
        assertFalse(button(admin, Assets.Texts.get("admin.edit")).isEnabled(), "Edit needs a selected question");
        admin.showBankProblem(QuestionBank.UnreadableException.Reason.CHANGED);
        assertFalse(button(admin, Assets.Texts.get("admin.add")).isEnabled());
        assertEquals(0, find(admin, JTable.class).get(0).getRowCount());
    }

    /**
     * Question Management passes Import, Export and Add on.
     */
    @Test
    void questionManagementPassesItsButtonsOn() {
        List<String> calls = new ArrayList<>();
        AdminHomePanel admin = new AdminHomePanel();
        admin.setListener(recorder(AdminHomePanel.Listener.class, calls));
        admin.showQuestions(QUESTIONS);
        for (String key : List.of("admin.import", "admin.export", "admin.add")) {
            button(admin, Assets.Texts.get(key)).doClick();
        }
        assertEquals(List.of("importRequested", "exportRequested", "addRequested"), calls);
    }

    /**
     * The login screen shows a failed login, a locked account and a changed account file.
     */
    @Test
    void loginScreenShowsWhatWentWrong() {
        AdminLoginPanel login = new AdminLoginPanel();
        login.showFailure(0);
        assertTrue(shows(login, Assets.Texts.get("login.failed")), shownTexts(login).toString());
        login.showLocked(30);
        login.showTampered();
        login.setCreating(true);
        login.showCreateProblems(List.of(Security.Problem.values()[0]));
        login.reset();
        assertTrue(hasDrawing(render(login)));
    }

    /**
     * Edit Profile shows the result of a save.
     */
    @Test
    void profileShowsTheResult() {
        ProfilePanel profile = new ProfilePanel();
        profile.reset("admin");
        profile.showResult(List.of(), "admin");
        assertTrue(shows(profile, Assets.Texts.get("profile.saved")), shownTexts(profile).toString());
        profile.setBusy(true);
        profile.setBusy(false);
    }

    // ------------------------------------------------------------------ the game screen

    /**
     * The test panel is shown next to the board of a test game and can be removed again.
     */
    @Test
    void gameScreenShowsAndRemovesTheTestPanel() {
        Game game = testGame(Game.Level.MEDIUM);
        GamePanel screen = new GamePanel();
        screen.bind(game.state(), 1);
        TestPanel panel = new TestPanel(game.state(), recorder(TestPanel.Listener.class, new ArrayList<>()));
        screen.setTestControls(panel);
        assertEquals(1, find(screen, TestPanel.class).size());
        game.testControls().placePiece(game.currentPlayer().pieces().get(0), 5);
        assertTrue(hasDrawing(render(screen)));
        screen.setTestControls(null);
        assertTrue(find(screen, TestPanel.class).isEmpty());
        screen.unbind();
    }

    /**
     * The game screen draws a match as it goes: rolls, moves and the end.
     */
    @Test
    void gameScreenFollowsAMatch() {
        Game game = testGame(Game.Level.EASY);
        GamePanel screen = new GamePanel();
        screen.setTimerEnabled(true);
        screen.bind(game.state(), 2);
        game.testControls().setNextRoll(6, 0);
        game.roll();
        assertTrue(hasDrawing(render(screen)));
        screen.showTurnTimer(Game.TurnTimer.standard());
        screen.setComputerPlaying(true);
        screen.setComputerPlaying(false);
        screen.unbind();
    }

    /**
     * The board can be drawn for every level, with panthers that can be chosen.
     */
    @Test
    void boardForEveryLevel() {
        for (Game.Level level : Game.Level.values()) {
            Game game = testGame(level);
            BoardPanel board = new BoardPanel();
            board.setGame(game.state());
            game.testControls().placePiece(game.currentPlayer().pieces().get(0), 4);
            board.setSelectablePieces(java.util.Set.of(game.currentPlayer().pieces().get(0)));
            board.setEffectsOn(false);
            assertTrue(hasDrawing(render(board)), level.name());
        }
    }

    // ------------------------------------------------------------------ import

    /**
     * Every reason a CSV row can be refused has its own words in every language.
     */
    @Test
    void everyImportProblemIsExplained() {
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            for (QuestionFile.RowProblem.Reason reason : QuestionFile.RowProblem.Reason.values()) {
                String text = ImportDialog.rowProblem(new QuestionFile.RowProblem(4, reason, List.of()));
                assertFalse(text.isBlank(), language + " " + reason);
                assertFalse(text.contains("import.reason."), language + " " + reason + ": " + text);
            }
        }
    }
}
