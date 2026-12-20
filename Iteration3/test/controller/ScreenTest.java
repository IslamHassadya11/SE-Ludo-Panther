package controller;

import controller.AppController.Screen;
import model.*;
import view.Assets;
import view.TestPanel;

import javax.swing.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The automated screen test (NFR-29): it starts the real program and plays the scenarios of the report on the real
 * screens, in all four languages, the way a player and the admin would: it clicks the buttons by their words, types
 * names and passwords, answers questions and uses the admin's test mode to reach every situation of the game. Each
 * scenario is a {@link ScreenTestScenario} (Template Method pattern) and leaves a screenshot.
 * <p>Started by running this class ({@link #main}), with the result folder as an optional argument. It never touches
 * the players' data: the run uses its own data folder inside the result folder, with its own admin account. At the
 * end it writes {@code report.txt} (every scenario with PASSED or FAILED, and for a failure what was expected and what
 * was seen) and the screenshots, then closes the program; the exit code is 0 only if every scenario passed.
 */
public final class ScreenTest {

    /** The admin account of the test run, in its own data folder. */
    static final String ADMIN_NAME = "screentest";
    /** The password of that account. */
    static final String ADMIN_PASSWORD = "panther-screen-test-2026";

    /**
     * Time from the start of the program until the opening screen was shown: the Java start before the screen test's
     * own preparations, plus the program's own start (NFR-09).
     */
    private static long openingScreenMillis;

    private final Path folder;
    private final List<String> report = new ArrayList<>();
    private int passed;
    private int failed;

    /**
     * @param folder the result folder
     */
    private ScreenTest(Path folder) {
        this.folder = folder;
    }

    /**
     * Runs the screen test.
     *
     * @param args the result folder; without it the folder {@code screen-test} is used
     */
    public static void main(String[] args) {
        start(args.length > 0 ? Path.of(args[0]) : Path.of("screen-test"));
    }

    /**
     * Starts the program for the screen test and runs every scenario on its own thread.
     *
     * @param folder where the report, the screenshots and the run's own data folder are written
     */
    static void start(Path folder) {
        long beforeMain = java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime();
        Path data = folder.resolve("data");
        try {
            deleteFolder(data);
            Files.createDirectories(data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Settings.useDataDirectoryForThisRun(data);
        new Admin(data).createAccount(ADMIN_NAME, ADMIN_PASSWORD.toCharArray(), ADMIN_PASSWORD.toCharArray());
        long started = System.nanoTime();
        try {
            SwingUtilities.invokeAndWait(() -> AppController.instance().start());
        } catch (Exception e) {
            throw new IllegalStateException("The program could not start", e);
        }
        openingScreenMillis = beforeMain + (System.nanoTime() - started) / 1_000_000;
        Thread runner = new Thread(() -> {
            int exit = new ScreenTest(folder).runAll();
            System.exit(exit);
        }, "screen-test");
        runner.start();
    }

    /**
     * Runs every scenario in every language and writes the report.
     *
     * @return 0 if every scenario passed, otherwise 1
     */
    private int runAll() {
        report.add("Panther Ludo – automated screen test, " + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            ScreenTestRobot robot = new ScreenTestRobot(folder.resolve("screens"), language.code());
            if (robot.read(Assets.Texts::language) != language) {
                robot.onScreen(() -> AppController.instance().languageChanged(language));
                robot.waitForScreen(Screen.SETTINGS);
            }
            report.add("");
            report.add("== " + language.name() + " (" + language.nativeName() + ")");
            for (ScreenTestScenario scenario : scenarios()) {
                ScreenTestScenario.Result result = scenario.run(robot);
                if (result.passed()) {
                    passed++;
                } else {
                    failed++;
                }
                report.add(String.format("%-7s %-28s %s%s", result.passed() ? "PASSED" : "FAILED", result.name(),
                        result.screenshot(), result.passed() ? "" : "\n        " + result.problem()));
            }
        }
        report.add("");
        report.add("Result: " + passed + " of " + (passed + failed) + " scenarios passed.");
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve("report.txt"), report, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("The report could not be written: " + e.getMessage());
        }
        report.forEach(System.out::println);
        return failed == 0 ? 0 : 1;
    }

    /**
     * @return the scenarios, in the order they are played; later ones go on from where earlier ones stopped
     */
    private List<ScreenTestScenario> scenarios() {
        return List.of(new WelcomeScreen(), new GuestMenu(), new LongNameRefused(), new EasyGameStarts(),
                new SaveAndContinue(), new QuitGameNotSaved(), new HistoryScreen(), new RulesWindow(), new WrongLoginRefused(),
                new AdminLogsIn(), new NewGameOffersTestGame(), new QuestionManagement(), new ExportQuestions(folder),
                new ImportSameFile(folder), new ImportNewQuestion(folder), new TestModeSetup(), new TestGameStarts(),
                new SettingsKeepGameMusic(), new SixReleasesPanther(), new CaptureSendsHome(),
                new RightAnswerMovesForward(), new QuestionOfATopic(), new WrongAnswerIsExplained(),
                new SurpriseBackOntoQuestion(), new ResponseTimes(), new SurpriseExtraRoll(), new FinishTestGameNotSaved(), new AwardsPage(),
                new AdminLogsOut());
    }

    // ------------------------------------------------------------------ helpers for the scenarios

    /**
     * @return the match on screen, or {@code null}
     */
    static Game game() {
        return GameController.instance().currentGame();
    }

    /**
     * @return how many games the history of the run's data folder holds
     */
    static int historySize() {
        return new GameHistory(Settings.dataDirectory()).readAll().games().size();
    }

    /**
     * @param robot the robot
     * @return the test panel on screen
     */
    static TestPanel testPanel(ScreenTestRobot robot) {
        robot.waitUntil("the test panel", () -> TestModeController.instance().panel() != null
                && TestModeController.instance().panel().isShowing());
        return robot.read(() -> TestModeController.instance().panel());
    }

    /**
     * Chooses values in the drop-downs of the test panel, in their order on the panel: step, multiplier, panther,
     * question difficulty, question topic and surprise; {@code null} keeps a value.
     */
    static void choose(ScreenTestRobot robot, Object... values) {
        TestPanel panel = testPanel(robot);
        robot.onScreen(() -> {
            List<JComboBox<?>> combos = new ArrayList<>();
            collectCombos(panel, combos);
            // The panel has more lists than the values name (the square list of the BOARD box), so each value goes to
            // the first list, from its own place on, that holds it.
            int from = 0;
            for (int i = 0; i < values.length; i++) {
                if (values[i] == null) {
                    continue;
                }
                for (int c = Math.max(i, from); c < combos.size(); c++) {
                    if (holds(combos.get(c), values[i])) {
                        combos.get(c).setSelectedItem(values[i]);
                        from = c + 1;
                        break;
                    }
                }
            }
        });
    }

    /**
     * @return {@code true} if the list offers this value
     */
    private static boolean holds(JComboBox<?> combo, Object value) {
        for (int k = 0; k < combo.getItemCount(); k++) {
            if (value.equals(combo.getItemAt(k))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts a panther on a square with the test panel's controls.
     */
    static void place(ScreenTestRobot robot, Piece piece, int progress) {
        if (robot.read(() -> game().currentPlayer()) != piece.owner()) {
            // The panel moves only the panthers of the player whose turn it is; an opponent is put there directly.
            robot.onScreen(() -> game().testControls().placePiece(piece, progress));
            robot.waitUntil("the panther on square " + progress, () -> piece.progress() == progress);
            return;
        }
        choose(robot, null, null, piece.number());
        TestPanel panel = testPanel(robot);
        robot.onScreen(() -> {
            List<JSpinner> spinners = new ArrayList<>();
            collect(panel, JSpinner.class, spinners);
            // The spinners in their order on the panel: squares to move, then the square to put it on.
            spinners.get(1).setValue(progress);
        });
        robot.clickText("test.put");
        robot.waitUntil("the panther on square " + progress, () -> piece.progress() == progress);
    }

    /**
     * Puts the owner's other panthers that are on the board back in their castle, so this panther is the one furthest
     * on the board and nothing of its owner stands ahead of it. The board is random, so the scenarios that look for
     * a question square ahead of it then always find one.
     */
    static void othersToCastle(ScreenTestRobot robot, Piece piece) {
        for (Piece other : piece.owner().pieces()) {
            if (other != piece && robot.read(other::isOnBoard)) {
                robot.onScreen(() -> game().testControls().placePiece(other, Piece.IN_CASTLE));
                robot.waitUntil("the panther in its castle", other::isInCastle);
            }
        }
    }

    /**
     * Chooses the next roll with the test panel and rolls with the Roll Dice button.
     */
    static void rollWith(ScreenTestRobot robot, int step, int multiplier) {
        robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
        choose(robot, step, multiplier);
        // SET rolls the chosen roll by itself.
        robot.clickText("test.set");
    }

    /**
     * @return a square index of the piece's path where it can stand, and the squares up to {@code ahead} after it
     *         (or {@code behind} before it) are regular squares without any other panther
     */
    static int quietSquare(Piece piece, int behind, int ahead, Game game) {
        List<Square> path = piece.path();
        for (int i = Math.max(1, behind + 1); i < path.size() - ahead - 8; i++) {
            boolean ok = true;
            for (int k = i - behind; k <= i + ahead && ok; k++) {
                Square square = path.get(k);
                ok = square.type() == Square.Type.REGULAR && occupied(game, square, piece) == 0;
            }
            if (ok) {
                return i;
            }
        }
        throw new IllegalStateException("No free stretch of regular squares on the path");
    }

    /**
     * @return how many panthers other than this one stand on the square
     */
    static int occupied(Game game, Square square, Piece except) {
        int count = 0;
        for (Player player : game.players()) {
            for (Piece p : player.pieces()) {
                if (p != except && p.currentSquare() == square) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Adds every showing drop-down of a container.
     */
    private static void collectCombos(java.awt.Container root, List<JComboBox<?>> list) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof JComboBox<?> combo) {
                list.add(combo);
            } else if (c instanceof java.awt.Container inner) {
                collectCombos(inner, list);
            }
        }
    }

    /**
     * Adds every component of a kind inside a container.
     */
    private static <T> void collect(java.awt.Container root, Class<T> type, List<T> list) {
        for (java.awt.Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                list.add(type.cast(c));
            }
            if (c instanceof java.awt.Container inner) {
                collect(inner, type, list);
            }
        }
    }

    /**
     * @return {@code null} if the condition holds, otherwise the message
     */
    static String expect(boolean condition, String message) {
        return condition ? null : message;
    }

    /**
     * Deletes a folder and everything in it, if it exists.
     */
    private static void deleteFolder(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }

    // ------------------------------------------------------------------ the scenarios

    /** Scenario 1: the program opens on the welcome screen with its two ways in (TD-09). */
    static final class WelcomeScreen extends ScreenTestScenario {
        @Override
        public String name() {
            return "welcome";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().showWelcome());
            robot.waitForScreen(Screen.WELCOME);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.hasButton(Assets.Texts.get("welcome.guestGo"))
                    && robot.hasButton(Assets.Texts.get("welcome.adminGo")), "the guest and admin buttons");
        }
    }

    /** Scenario 2: a guest enters the main menu, which has no admin items (FR-01, FR-60). */
    static final class GuestMenu extends ScreenTestScenario {
        @Override
        public String name() {
            return "guest-menu";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("welcome.guestGo");
            robot.waitForScreen(Screen.MENU);
            // The first time the game opens, the menu offers the tutorial once (round 2).
            robot.settle();
            if (robot.hasButton(Assets.Texts.get("tutorial.notNow"))) {
                robot.clickText("tutorial.notNow");
            }
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.hasButton(Assets.Texts.get("menu.newGame"))
                    && !robot.hasButton(Assets.Texts.get("menu.questions")), "New Game, and no Question Management");
        }
    }

    /** Scenario 3: a name of 11 characters is refused, so Start Game stays off (FR-10, NFR-25). */
    static final class LongNameRefused extends ScreenTestScenario {
        @Override
        public String name() {
            return "long-name-refused";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.clickText("menu.newGame");
            robot.waitForScreen(Screen.SETUP);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            List<view.Widgets.TextField> names = robot.showing(view.Widgets.TextField.class);
            robot.type(names.get(0), "Islam");
            robot.type(names.get(1), "ElevenChars");
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(!robot.isEnabled(Assets.Texts.get("setup.start")), "Start Game switched off");
        }
    }

    /** Scenario 4: two valid names start an Easy game with the level's music (FR-09, FR-13). */
    static final class EasyGameStarts extends ScreenTestScenario {
        @Override
        public String name() {
            return "easy-game";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.type(robot.showing(view.Widgets.TextField.class).get(1), "Rami");
            robot.clickText("setup.start");
            robot.waitForScreen(Screen.GAME);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            Game game = game();
            return expect(game != null && game.level() == Game.Level.EASY && game.players().size() == 2
                    && !game.isTestGame() && Assets.Sound.currentMusic() == Assets.Sound.Music.EASY,
                    "an Easy game of 2 players with the Easy music");
        }
    }

    /** Save and quit goes back to the menu; Continue Game then goes on with the same game where it was (F11). */
    static final class SaveAndContinue extends ScreenTestScenario {
        private List<String> players;
        private int round;

        @Override
        public String name() {
            return "save-and-continue";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            players = game().players().stream().map(Player::name).toList();
            round = game().round();
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.later(() -> AppController.instance().quitGameRequested());
            robot.clickText("save.leave.save");
            robot.waitForScreen(Screen.MENU);
            robot.clickText("menu.continue");
            robot.clickText("save.continue.go");
            robot.waitForScreen(Screen.GAME);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            Game game = game();
            return expect(game != null && game.players().stream().map(Player::name).toList().equals(players)
                    && game.round() == round
                    && !SavedGame.exists(Settings.dataDirectory().resolve(SavedGame.FILE_NAME)),
                    "the same game goes on, and the saved game is gone");
        }
    }

    /** Scenario 5: Quit Game asks first, and a quit game is not saved (FR-03, FR-56). */
    static final class QuitGameNotSaved extends ScreenTestScenario {
        private int before;

        @Override
        public String name() {
            return "quit-not-saved";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            before = historySize();
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.later(() -> AppController.instance().quitGameRequested());
            robot.clickText("save.leave.quit");
            robot.waitForScreen(Screen.GAME_OVER);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(historySize() == before, "no new row in the history");
        }
    }

    /** Scenario 6: after a game, the game history opens from the main menu (FR-57). */
    static final class HistoryScreen extends ScreenTestScenario {
        @Override
        public String name() {
            return "history";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("over.bar.menu");
            robot.waitForScreen(Screen.MENU);
            robot.clickText("menu.history");
            robot.waitForScreen(Screen.HISTORY);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(Screen.HISTORY == robot.read(() -> AppController.instance().currentScreen()),
                    "the history screen");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().historyClosed());
            robot.waitForScreen(Screen.MENU);
        }
    }

    /** Scenario 7: the Rules window opens and explains the game (FR-07). */
    static final class RulesWindow extends ScreenTestScenario {
        @Override
        public String name() {
            return "rules";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.later(() -> AppController.instance().rulesChosen());
            robot.waitUntil("the Rules window", () -> robot.hasDialog(Assets.Texts.get("rules.window")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.hasDialog(Assets.Texts.get("rules.window")), "the Rules window");
        }
    }

    /** Scenario 8: a wrong password gets the one generic message (FR-60, NFR-32). */
    static final class WrongLoginRefused extends ScreenTestScenario {
        @Override
        public String name() {
            return "wrong-login";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().showWelcome());
            robot.waitForScreen(Screen.WELCOME);
            robot.clickText("welcome.adminGo");
            robot.waitForScreen(Screen.ADMIN_LOGIN);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.type(robot.showing(view.Widgets.TextField.class).get(0), ADMIN_NAME);
            robot.type(robot.showing(view.Widgets.PasswordField.class).get(0), "not-the-right-password");
            robot.clickText("login.logIn");
            robot.waitUntil("the failure message", () -> robot.showsText(Assets.Texts.get("login.failed")));
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(Screen.ADMIN_LOGIN == robot.read(() -> AppController.instance().currentScreen()),
                    "still on the login screen");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
        }
    }

    /** Scenario 9: the right password opens the admin's main menu (FR-60). */
    static final class AdminLogsIn extends ScreenTestScenario {
        @Override
        public String name() {
            return "admin-login";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            // The wait after the failed login (NFR-33).
            robot.pause(2500);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.type(robot.showing(view.Widgets.PasswordField.class).get(0), ADMIN_PASSWORD);
            robot.clickText("login.logIn");
            robot.waitForScreen(Screen.MENU);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.hasButton(Assets.Texts.get("menu.questions")), "Question Management on the menu");
        }
    }

    /** Scenario 10: Question Management lists every question of the bank (FR-63). */
    static final class QuestionManagement extends ScreenTestScenario {
        @Override
        public String name() {
            return "question-management";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("menu.questions");
            robot.waitForScreen(Screen.ADMIN_HOME);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            int rows = robot.showing(JTable.class).get(0).getModel().getRowCount();
            int bank = QuestionBank.instance().questions().size();
            return expect(rows == bank && bank >= QuestionBank.MIN_TOTAL, "every question in the table: " + rows + " of "
                    + bank);
        }
    }

    /** Scenario 11: Export, with CSV chosen in the export window, writes every question to the chosen file. */
    static final class ExportQuestions extends ScreenTestScenario {
        private final Path file;

        /**
         * @param folder the result folder
         */
        ExportQuestions(Path folder) {
            this.file = folder.resolve("exported.csv");
        }

        @Override
        public String name() {
            return "export";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("admin.export");
            robot.waitUntil("the export window", () -> robot.hasDialog(Assets.Texts.get("export.title")));
            robot.click(Assets.Texts.get("export.csv"));
            robot.clickText("export.do", robot.read(() -> QuestionBank.instance().questions().size()));
            chooseFile(robot, file, false);
            robot.waitUntil("the exported file", () -> Files.exists(file));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            try {
                long rows = Files.readAllLines(file, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).count();
                int bank = QuestionBank.instance().questions().size();
                return expect(rows >= bank + 1, "a heading and " + bank + " questions, found " + rows + " lines");
            } catch (IOException e) {
                return "the file could not be read: " + e.getMessage();
            }
        }
    }

    /** Scenario 12: importing the same questions again adds nothing: every question is already in the bank. */
    static final class ImportSameFile extends ScreenTestScenario {
        private final Path file;

        /**
         * @param folder the result folder
         */
        ImportSameFile(Path folder) {
            this.file = folder.resolve("exported.csv");
        }

        @Override
        public String name() {
            return "import-duplicates";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("admin.import");
            chooseFile(robot, file, true);
            robot.waitUntil("the import window", () -> robot.hasDialog(Assets.Texts.get("import.title")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(!robot.isEnabled(Assets.Texts.get("import.addMany", 0))
                    && robot.showsText(Assets.Texts.get("import.nothingNew")), "Import switched off: nothing new");
        }
    }

    /** Scenario 13: a file with one new question and one bad row imports the question and names the bad row. */
    static final class ImportNewQuestion extends ScreenTestScenario {
        private final Path file;
        private int before;

        /**
         * @param folder the result folder
         */
        ImportNewQuestion(Path folder) {
            this.file = folder.resolve("new-question.csv");
        }

        @Override
        public String name() {
            return "import-new";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            before = QuestionBank.instance().questions().size();
            try {
                Files.writeString(file, String.join("\r\n",
                        "id,level,topic,question,answer1,answer2,answer3,answer4,correct,explanation",
                        "1,Medium,Agile,\"Which Scrum event, held daily, takes about 15 minutes? ("
                                + Assets.Texts.language().code() + ")\",Daily Scrum,"
                                + "Sprint Review,Retrospective,Planning,1,The Daily Scrum is the 15-minute daily event.",
                        "2,Hard,MVC,Which part of MVC draws the screens?,Model,View,Controller,Router,5,The View."),
                        StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("admin.import");
            chooseFile(robot, file, true);
            robot.waitUntil("the import window", () -> robot.hasDialog(Assets.Texts.get("import.title")));
            robot.settle();
            robot.waitUntil("the bad row named", () -> robot.showsText(Assets.Texts.get("import.errors", 1)));
            robot.clickText("import.addOne");
            robot.waitUntil("the import done", () -> QuestionBank.instance().questions().size() == before + 1);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.showsText(Assets.Texts.get("import.doneOne")), "the message that 1 question was imported");
        }
    }

    /** Scenario 14: Test &amp; Debug Game on the main menu opens the setup screen of a test game (NFR-30). */
    static final class TestModeSetup extends ScreenTestScenario {
        @Override
        public String name() {
            return "test-mode-setup";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().menuChosen());
            robot.waitForScreen(Screen.MENU);
            robot.clickText("menu.testGame");
            robot.waitForScreen(Screen.SETUP);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.showsText(Assets.Texts.get("test.setupNote")), "the test-game note");
        }
    }

    /** Scenario 15: a Medium test game starts with the test bar, the test panel and the Medium music. */
    static final class TestGameStarts extends ScreenTestScenario {
        @Override
        public String name() {
            return "test-game";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.click(Assets.Texts.level(Game.Level.MEDIUM));
            List<view.Widgets.TextField> names = robot.showing(view.Widgets.TextField.class);
            robot.type(names.get(0), "Islam");
            robot.type(names.get(1), "Fahid");
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("setup.start");
            robot.waitForScreen(Screen.GAME);
            testPanel(robot);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            Game game = game();
            return expect(game != null && game.isTestGame() && game.level() == Game.Level.MEDIUM
                    && robot.showsText(Assets.Texts.get("test.banner"))
                    && Assets.Sound.currentMusic() == Assets.Sound.Music.MEDIUM,
                    "a Medium test game with the test bar and the Medium music");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
        }
    }

    /**
     * Scenario: New Game opens the setup of a normal game at once, also for the admin (a test game has its own button,
     * Test &amp; Debug Game, under Manage).
     */
    static final class NewGameOffersTestGame extends ScreenTestScenario {
        @Override
        public String name() {
            return "new-game-normal";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitForScreen(Screen.MENU);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("menu.newGame");
            robot.waitForScreen(Screen.SETUP);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(!robot.showsText(Assets.Texts.get("test.setupNote"))
                            && robot.read(() -> !SetupController.instance().isTestMode()),
                    "the setup of a normal game, without asking first");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
            robot.onScreen(() -> SetupController.instance().setupClosed());
            robot.waitForScreen(Screen.MENU);
        }
    }

    /** Scenario: Settings opened during a match keeps the music of the match's level. */
    static final class SettingsKeepGameMusic extends ScreenTestScenario {
        @Override
        public String name() {
            return "settings-keep-music";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitForScreen(Screen.GAME);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().settingsChosen());
            robot.waitForScreen(Screen.SETTINGS);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.read(Assets.Sound::currentMusic) == Assets.Sound.Music.MEDIUM,
                    "the Medium music on Settings during the Medium game");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().settingsClosed());
            robot.waitForScreen(Screen.GAME);
        }
    }

    /** Scenario: the test panel asks a question of a chosen difficulty and topic. */
    static final class QuestionOfATopic extends ScreenTestScenario {
        private Piece piece;
        private int start;

        @Override
        public String name() {
            return "question-of-a-topic";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            piece = robot.read(() -> game.currentPlayer().pieces().get(0));
            start = robot.read(() -> quietSquare(piece, 0, 2, game));
            place(robot, piece, start);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            choose(robot, null, null, null, Game.Level.MEDIUM, Question.Topic.MVC);
            robot.clickText("test.ask");
            robot.waitUntil("the question window", () -> robot.hasDialog(Assets.Texts.get("question.title")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            model.Question asked = robot.read(() -> game().question().orElseThrow());
            String problem = expect(asked.level() == Game.Level.MEDIUM && asked.topic() == Question.Topic.MVC,
                    "a Medium question about MVC, got " + asked.level() + " / " + asked.topic());
            answer(robot, true);
            robot.waitUntil("the explanation", () -> robot.hasButton(Assets.Texts.get("common.continue")));
            robot.clickText("common.continue");
            robot.waitUntil("the panther 2 squares further", () -> piece.progress() == start + 2);
            return problem;
        }
    }

    /** Scenario 16: a 6 brings a panther out of the castle and gives another roll (FR-24, FR-27). */
    static final class SixReleasesPanther extends ScreenTestScenario {
        private Player player;

        @Override
        public String name() {
            return "six-releases";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            player = robot.read(() -> game().currentPlayer());
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            rollWith(robot, 6, 2);
            clickPanther(robot, player.pieces().get(0));
            robot.waitUntil("a panther on the start square", () -> player.pieces().stream().anyMatch(p -> p.progress() == 0));
            robot.waitUntil("another roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.read(() -> game().currentPlayer()) == player, "the same player rolls again after a 6");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
        }
    }

    /** Scenario 17: landing on a lone opponent on a regular square sends it back to its castle (FR-33). */
    static final class CaptureSendsHome extends ScreenTestScenario {
        private Player eater;
        private Piece victim;

        @Override
        public String name() {
            return "capture";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            Game game = game();
            eater = robot.read(game::currentPlayer);
            Player other = robot.read(() -> game.players().stream().filter(p -> p != eater).findFirst().orElseThrow());
            Piece mover = robot.read(() -> eater.pieces().stream().filter(p -> p.progress() >= 0).findFirst().orElseThrow());
            victim = other.pieces().get(0);
            int from = robot.read(() -> quietSquare(mover, 0, 3, game));
            Square target = mover.path().get(from + 3);
            int victimAt = victim.path().indexOf(target);
            place(robot, mover, from);
            place(robot, victim, victimAt);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            rollWith(robot, 3, 2);
            robot.waitUntil("the opponent back in its castle", () -> victim.isInCastle());
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.read(() -> game().stats().captures(eater)) == 1, "one capture counted");
        }

        @Override
        protected void tearDown(ScreenTestRobot robot) {
        }
    }

    /** Scenario 18: a right answer to a Medium question moves the panther 2 squares forward (FR-43, FR-44). */
    static final class RightAnswerMovesForward extends ScreenTestScenario {
        private Piece piece;
        private int start;

        @Override
        public String name() {
            return "right-answer";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            piece = robot.read(() -> game.currentPlayer().pieces().get(1));
            start = robot.read(() -> quietSquare(piece, 0, 2, game));
            place(robot, piece, start);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            choose(robot, null, null, null, Game.Level.MEDIUM);
            robot.clickText("test.ask");
            answer(robot, true);
            robot.waitUntil("the explanation", () -> robot.hasButton(Assets.Texts.get("common.continue")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            String explanation = robot.read(() -> game().question().map(q -> Assets.Texts.question(q).explanation())
                    .orElse(""));
            String problem = expect(robot.showsText(explanation), "the explanation of the right answer");
            robot.clickText("common.continue");
            robot.waitUntil("the panther 2 squares further", () -> piece.progress() == start + 2);
            return problem;
        }
    }

    /** Scenario 19: a wrong answer to a Hard question says why it is wrong and moves the panther 3 back (FR-44). */
    static final class WrongAnswerIsExplained extends ScreenTestScenario {
        private Piece piece;
        private int start;

        @Override
        public String name() {
            return "wrong-answer";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            piece = robot.read(() -> game.currentPlayer().pieces().get(2));
            start = robot.read(() -> quietSquare(piece, 3, 0, game));
            place(robot, piece, start);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            choose(robot, null, null, null, Game.Level.HARD);
            robot.clickText("test.ask");
            answer(robot, false);
            robot.waitUntil("the explanation", () -> robot.hasButton(Assets.Texts.get("common.continue")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            Game.Answer given = robot.read(() -> {
                model.Question q = game().question().orElseThrow();
                return new Game.Answer(game().currentPlayer(), q, (q.correctIndex() + 1) % 4, false);
            });
            String why = Assets.Texts.question(given.question()).whyWrong(given.chosenIndex());
            String problem = expect(!why.isEmpty() && robot.showsText(why), "why the chosen answer is wrong");
            robot.clickText("common.continue");
            robot.waitUntil("the panther 3 squares back", () -> piece.progress() == start - 3);
            return problem;
        }
    }

    /**
     * Scenario: the "back 3" surprise moves a panther back onto a question square; after the move the question window
     * opens with a question of that square's difficulty (FR-40, FR-51).
     */
    static final class SurpriseBackOntoQuestion extends ScreenTestScenario {
        private Piece piece;
        private int start;

        @Override
        public String name() {
            return "surprise-back-onto-question";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            piece = robot.read(() -> game.currentPlayer().pieces().get(1));
            othersToCastle(robot, piece);
            start = robot.read(() -> threeAfterQuestion(piece, game));
            place(robot, piece, start);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            choose(robot, null, null, null, null, null, Surprise.BACK_THREE);
            robot.clickText("test.draw");
            robot.clickText("common.ok");
            robot.waitUntil("the question window", () -> robot.hasDialog(Assets.Texts.get("question.title")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            Square square = robot.read(() -> piece.path().get(start - 3));
            String problem = expect(robot.read(piece::progress) == start - 3, "the panther 3 squares back");
            if (problem == null) {
                problem = expect(robot.read(() -> game().question().map(model.Question::level).orElse(null))
                        == square.questionLevel(), "a question of the square's difficulty");
            }
            return problem;
        }

        /**
         * Answers the question wrong and waits until the panther has moved back and the next player can roll.
         */
        @Override
        protected void tearDown(ScreenTestRobot robot) {
            int back = robot.read(() -> piece.path().get(start - 3).questionLevel().answerSteps());
            answer(robot, false);
            robot.waitUntil("the explanation", () -> robot.hasButton(Assets.Texts.get("common.continue")));
            robot.clickText("common.continue");
            robot.waitUntil("the panther moved back again", () -> piece.progress() == start - 3 - back);
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            super.tearDown(robot);
        }

        /**
         * A square 3 squares after a question square, ahead of the player's other panthers, with no panther from there
         * back to where a wrong answer leads, and no question or surprise square there, so nothing else happens on the
         * way. Only the squares where the panther stops have an effect, so the squares it passes may be of any kind.
         */
        private static int threeAfterQuestion(Piece piece, Game game) {
            List<Square> path = piece.path();
            int ahead = piece.owner().pieces().stream().filter(p -> p != piece).mapToInt(Piece::progress).max()
                    .orElse(0);
            for (int i = Math.max(ahead + 1, 7); i < path.size() - 8; i++) {
                Square question = path.get(i - 3);
                if (question.type() != Square.Type.QUESTION) {
                    continue;
                }
                int back = question.questionLevel().answerSteps();
                Square.Type end = path.get(i - 3 - back).type();
                boolean free = end != Square.Type.QUESTION && end != Square.Type.SURPRISE;
                for (int k = i - 3 - back; k <= i; k++) {
                    free &= occupied(game, path.get(k), piece) == 0;
                }
                if (free) {
                    return i;
                }
            }
            throw new IllegalStateException("No question square with free squares around it on the path");
        }
    }

    /**
     * Scenario: response times on the real windows. The opening screen appeared within 5 seconds of the program's
     * start (NFR-09), and when a panther stops on a question square, the question window opens within 0.5 seconds
     * (NFR-14). The measured times are printed.
     */
    static final class ResponseTimes extends ScreenTestScenario {
        private Piece piece;
        private int question;
        private long windowMillis = -1;

        @Override
        public String name() {
            return "response-times";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            piece = robot.read(() -> game.currentPlayer().pieces().get(2));
            othersToCastle(robot, piece);
            question = robot.read(() -> freeQuestionSquare(piece, game));
            place(robot, piece, question - 1);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            view.GamePanel screen = robot.showing(view.GamePanel.class).get(0);
            rollWith(robot, 1, 2);
            robot.waitUntil("the dice", () -> game().phase() != Game.Phase.AWAITING_ROLL && !screen.isBusy());
            if (robot.read(() -> game().phase() == Game.Phase.AWAITING_MOVE && piece.progress() == question - 1)) {
                robot.onScreen(() -> GameController.instance().pieceClicked(piece));
            }
            long end = System.currentTimeMillis() + 5_000;
            while (!robot.read(() -> piece.progress() == question && !screen.isBusy())) {
                if (System.currentTimeMillis() > end) {
                    return;
                }
                pause(2);
            }
            long stopped = System.nanoTime();
            String title = Assets.Texts.get("question.title");
            while (!robot.hasDialog(title)) {
                if (System.currentTimeMillis() > end) {
                    return;
                }
                pause(2);
            }
            windowMillis = (System.nanoTime() - stopped) / 1_000_000;
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            System.out.println("NFR-09: opening screen after " + openingScreenMillis + " ms (limit 5000 ms)");
            System.out.println("NFR-14: question window " + windowMillis
                    + " ms after the panther stopped (limit 500 ms)");
            String problem = expect(openingScreenMillis <= 5_000, "the opening screen within 5 seconds");
            if (problem == null) {
                problem = expect(windowMillis >= 0 && windowMillis <= 500,
                        "the question window within 0.5 seconds after the panther stopped");
            }
            return problem;
        }

        /**
         * Answers the question wrong and waits until the panther has moved back and the game waits for a roll.
         */
        @Override
        protected void tearDown(ScreenTestRobot robot) {
            if (robot.read(() -> game().phase() == Game.Phase.AWAITING_ANSWER)) {
                answer(robot, false);
                robot.waitUntil("the explanation", () -> robot.hasButton(Assets.Texts.get("common.continue")));
                robot.clickText("common.continue");
            }
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            super.tearDown(robot);
        }

        /**
         * A free question square ahead of the player's other panthers, so the roll of 1 from the square before it lands
         * on it. A wrong answer leads to a square without effect, and no panther stands between, so nothing else
         * happens on the way.
         */
        private static int freeQuestionSquare(Piece piece, Game game) {
            List<Square> path = piece.path();
            int ahead = piece.owner().pieces().stream().filter(p -> p != piece).mapToInt(Piece::progress).max()
                    .orElse(0);
            for (int i = Math.max(ahead + 2, 5); i < path.size() - 8; i++) {
                if (path.get(i).type() != Square.Type.QUESTION) {
                    continue;
                }
                int back = path.get(i).questionLevel().answerSteps();
                Square.Type end = path.get(i - back).type();
                boolean free = end != Square.Type.QUESTION && end != Square.Type.SURPRISE;
                for (int k = i - back; k <= i; k++) {
                    free &= occupied(game, path.get(k), piece) == 0;
                }
                if (free) {
                    return i;
                }
            }
            throw new IllegalStateException("No free question square on the path");
        }

        /**
         * Waits for this many milliseconds.
         */
        private static void pause(long millis) {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Scenario 20: the extra-roll surprise gives a roll with the UltraBoost die (FR-46, FR-53). */
    static final class SurpriseExtraRoll extends ScreenTestScenario {
        @Override
        public String name() {
            return "surprise-extra-roll";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.waitUntil("the game waiting for a roll", () -> game().phase() == Game.Phase.AWAITING_ROLL);
            Game game = game();
            Piece piece = robot.read(() -> game.currentPlayer().pieces().get(3));
            place(robot, piece, robot.read(() -> quietSquare(piece, 0, 0, game)));
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            choose(robot, null, null, null, null, null, Surprise.EXTRA_ROLL);
            robot.clickText("test.draw");
            robot.clickText("common.ok");
            robot.waitUntil("the extra roll", () -> game().nextRollIsBonus());
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.read(() -> game().nextRollIsBonus()), "the next roll uses the UltraBoost die");
        }
    }

    /** Scenario 21: ending a test game shows the result, and a test game is never saved (NFR-30). */
    static final class FinishTestGameNotSaved extends ScreenTestScenario {
        private int before;

        @Override
        public String name() {
            return "test-game-not-saved";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            before = historySize();
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("test.finish");
            robot.waitForScreen(Screen.GAME_OVER);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(historySize() == before && robot.showsText(Assets.Texts.get("test.notSaved")),
                    "no new row in the history, and the note that the test game was not saved");
        }
    }

    /** Scenario 22: AWARDS! opens the comic awards page (FR-55). */
    static final class AwardsPage extends ScreenTestScenario {
        @Override
        public String name() {
            return "awards";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.clickText("awards.button");
            robot.waitUntil("the awards page", () -> robot.hasDialog(Assets.Texts.get("awards.window")));
            robot.settle();
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(robot.hasDialog(Assets.Texts.get("awards.window")), "the awards page");
        }
    }

    /** Scenario 23: Log Out returns to the welcome screen as a guest. */
    static final class AdminLogsOut extends ScreenTestScenario {
        @Override
        public String name() {
            return "logout";
        }

        @Override
        protected void setUp(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().menuChosen());
            robot.waitForScreen(Screen.MENU);
        }

        @Override
        protected void act(ScreenTestRobot robot) {
            robot.onScreen(() -> AppController.instance().logOutChosen());
            robot.waitForScreen(Screen.WELCOME);
        }

        @Override
        protected String check(ScreenTestRobot robot) {
            return expect(!robot.read(() -> AdminController.instance().admin().isAdmin()), "a guest again");
        }
    }

    // ------------------------------------------------------------------ shared steps

    /**
     * Clicks a glowing panther on the board, once the dice stopped and it can move (the board's click goes to the
     * game controller, like this).
     */
    static void clickPanther(ScreenTestRobot robot, Piece piece) {
        int before = robot.read(piece::progress);
        robot.waitUntil("the panther to move when clicked", () -> {
            if (game().phase() == Game.Phase.AWAITING_MOVE && game().movablePieces().contains(piece)) {
                GameController.instance().pieceClicked(piece);
            }
            return piece.progress() != before;
        });
        robot.settle();
    }

    /**
     * Chooses a file in the file window that is opening, and approves it.
     */
    static void chooseFile(ScreenTestRobot robot, Path file, boolean open) {
        robot.waitUntil("the file window", () -> !robot.showing(JFileChooser.class).isEmpty());
        JFileChooser chooser = robot.showing(JFileChooser.class).get(0);
        robot.later(() -> {
            chooser.setSelectedFile(file.toFile());
            chooser.approveSelection();
        });
        robot.settle();
    }

    /**
     * Waits for the question window and clicks the right answer, or a wrong one.
     */
    static void answer(ScreenTestRobot robot, boolean right) {
        robot.waitUntil("the question window", () -> robot.hasDialog(Assets.Texts.get("question.title")));
        robot.settle();
        // The answers as the window shows them, in the language of the screen.
        model.Question q = robot.read(() -> Assets.Texts.question(game().question().orElseThrow()));
        int choice = right ? q.correctIndex() : (q.correctIndex() + 1) % 4;
        robot.click((char) ('A' + choice) + ".  " + q.answers().get(choice));
    }
}
