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
import static view.ComponentFinder.button;
import static view.ComponentFinder.find;

/**
 * Tests of the screens (without opening a window): every screen can be built, laid out and drawn in every language and
 * in both appearances, and each one shows what it is given and passes the user's clicks to its listener.
 */
class AllScreensTest {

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
        return render(screen, 1280, 760);
    }

    /**
     * Lays out a screen or a part of one at a given size and draws it into a picture.
     *
     * @return the picture
     */
    static BufferedImage render(JComponent screen, int width, int height) {
        screen.setSize(width, height);
        layOut(screen);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        screen.printAll(g);
        g.dispose();
        return image;
    }

    /**
     * The top bar of the game-over screen keeps its facts and its five comic buttons on one row: in a narrow window
     * they become smaller, and Game Recap, Main Menu and New Game have the comic shape of AWARDS!.
     */
    @Test
    void theGameOverBarStaysOnOneRow() throws Exception {
        // On the thread of the screens, so the bar is not fitted again by a resize while it is being checked.
        javax.swing.SwingUtilities.invokeAndWait(AllScreensTest::checkTheGameOverBar);
    }

    /**
     * The checks of {@link #theGameOverBarStaysOnOneRow()}.
     */
    private static void checkTheGameOverBar() {
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            for (int width : new int[]{1280, 1400, 1920}) {
                GameOverPanel over = new GameOverPanel();
                over.showSaved(3, true);
                over.showResult(finishedGameWithAnswers().state());
                Assets.Texts.applyOrientation(over);
                over.setSize(width, 800);
                layOut(over);
                over.fitTopBar();
                layOut(over);
                // Rematch is not offered here, so it is not shown and is not part of the row.
                List<AwardsPage.ComicKey> keys = find(over, AwardsPage.ComicKey.class).stream()
                        .filter(Component::isVisible).toList();
                assertEquals(5, keys.size(), language + " " + width);
                int middle = keys.get(0).getY() + keys.get(0).getHeight() / 2;
                int end = 0;
                for (AwardsPage.ComicKey key : keys) {
                    assertTrue(Math.abs(middle - key.getY() - key.getHeight() / 2) <= 3,
                            language + " " + width + ": " + key.getText() + " is on the row of AWARDS!");
                    end = Math.max(end, key.getParent().getX() + key.getX() + key.getWidth());
                    assertTrue(key.getParent().getX() + key.getX() >= 0, language + " " + width + ": cut off");
                }
                // No fact is pushed to a second row.
                List<Component> facts = List.of(keys.get(0).getParent().getParent().getComponent(0));
                for (Component fact : ((Container) facts.get(0)).getComponents()) {
                    assertTrue(!fact.isVisible() || fact.getY() < 12, language + " " + width + ": a fact wrapped");
                }
                assertTrue(end <= width, language + " " + width + ": the buttons end inside the window");
                assertTrue(over.barSize() <= 1 && over.barSize() > 0.5, language + " " + width);
                assertTrue(hasDrawing(render(over, width, 800)), language + " " + width);
            }
        }
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        GameOverPanel wide = new GameOverPanel();
        wide.showSaved(3, true);
        wide.showResult(finishedGameWithAnswers().state());
        wide.setSize(1920, 900);
        layOut(wide);
        wide.fitTopBar();
        assertEquals("1.0", String.valueOf(wide.barSize()), "a wide window shows the bar at full size");
    }

    /**
     * Lays out a component and everything in it (a window that is not shown does not do it by itself).
     */
    private static void layOut(Component c) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            // On the Swing thread, so no timer of a screen changes its parts in the middle of the layout.
            try {
                javax.swing.SwingUtilities.invokeAndWait(() -> layOut(c));
            } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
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
     * The program's icon ships in every listed size, each a square picture of exactly that size, from small to large.
     */
    @Test
    void programIconInEverySize() {
        List<Image> icons = Assets.Images.appIcons();
        assertEquals(Assets.Images.APP_ICON_SIZES.size(), icons.size(), "one picture per size");
        for (int i = 0; i < icons.size(); i++) {
            int size = Assets.Images.APP_ICON_SIZES.get(i);
            assertEquals(size, icons.get(i).getWidth(null), "width of icon " + size);
            assertEquals(size, icons.get(i).getHeight(null), "height of icon " + size);
        }
    }

    /**
     * The window shows the program's icon (in every size) in place of the plain Java icon. Skipped where no window
     * can be made.
     */
    @Test
    void windowShowsTheProgramIcon() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        MainFrame frame = new MainFrame();
        try {
            assertEquals(Assets.Images.appIcons(), frame.getIconImages());
        } finally {
            frame.dispose();
        }
    }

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
     * The welcome screen passes "play as a guest" and "log in" on. There is one Log in for the players and the
     * admin, so the screen has no key of its own for the admin.
     */
    @Test
    void welcomeScreenPassesTheChoiceOn() {
        List<String> calls = new ArrayList<>();
        WelcomePanel welcome = new WelcomePanel();
        welcome.setListener(recorder(WelcomePanel.Listener.class, calls));
        button(welcome, Assets.Texts.get("welcome.guestGo")).doClick();
        ComponentFinder.named(welcome, "playerLogin").doClick();
        assertEquals(List.of("guestChosen", "playerLoginChosen"), calls);
        assertTrue(ComponentFinder.find(welcome, AbstractButton.class).stream()
                .noneMatch(key -> "adminLogin".equals(key.getName())));
    }

    /**
     * The main menu shows the admin's items only to the admin, and New Game is offered to both.
     */
    @Test
    void menuShowsAdminItemsOnlyToTheAdmin() {
        MenuPanel menu = new MenuPanel();
        menu.showSession(false, "");
        for (String hidden : List.of("menu.questions", "menu.profile", "menu.adminTools")) {
            String words = Assets.Texts.get(hidden);
            assertTrue(ComponentFinder.find(menu, AbstractButton.class).stream()
                    .noneMatch(key -> words.equalsIgnoreCase(key.getText()) && key.isShowing()), hidden);
        }
        assertTrue(button(menu, Assets.Texts.get("menu.newGame")).isVisible());
        assertTrue(shows(menu, Assets.Texts.get("menu.guest")));
        menu.showSession(true, "boss");
        // The tools of the admin have a card of their own, behind the Admin tools key.
        button(menu, Assets.Texts.get("menu.adminTools")).doClick();
        assertTrue(button(menu, Assets.Texts.get("menu.questions")).isVisible());
        assertTrue(button(menu, Assets.Texts.get("menu.profile")).isVisible());
        assertTrue(button(menu, Assets.Texts.get("menu.logOut")).isVisible());
    }

    /**
     * In a window too short for the admin's menu the logo stays: it stands beside the title, the keys of MORE stand
     * two in a row, and the keys of MANAGE stand one in a row on pages. In a high window the shorter menu of a guest
     * keeps the logo above the title and one key per row.
     */
    @Test
    void aShortWindowKeepsTheLogoAndPutsTwoKeysInARow() throws Exception {
        MenuPanel menu = new MenuPanel();
        menu.setSize(1024, 640);
        // A new size makes the menu put its keys into the card again, on the thread of the screen. The test waits
        // until that is done, so it never looks for a key while the card is empty for a moment.
        SwingUtilities.invokeAndWait(() -> { });
        menu.showSession(true, "boss");
        SwingUtilities.invokeAndWait(() -> { });
        AbstractButton practice = button(menu, Assets.Texts.get("menu.myProgress"));
        AbstractButton achievements = button(menu, Assets.Texts.get("menu.howToPlay"));
        AbstractButton tools = button(menu, Assets.Texts.get("menu.adminTools"));
        assertEquals(2, practice.getParent().getComponentCount(), "two keys of the same size share a row");
        assertEquals(2, achievements.getParent().getComponentCount());
        assertEquals(tools.getParent(), button(menu, Assets.Texts.get("common.exit")).getParent());
        assertTrue(ComponentFinder.find(menu, PlayerParts.Pager.class).stream().noneMatch(Component::isShowing),
                "the menu has no pages");
        assertTrue(ComponentFinder.find(menu, Widgets.Logo.class).get(0).isVisible(), "the logo stays");
        tools.doClick();
        SwingUtilities.invokeAndWait(() -> { });
        assertEquals(button(menu, Assets.Texts.get("menu.questions")).getParent(),
                button(menu, Assets.Texts.get("menu.playerManagement")).getParent());
        menu.setSize(1920, 1040);
        SwingUtilities.invokeAndWait(() -> { });
        menu.showSession(false, "");
        SwingUtilities.invokeAndWait(() -> { });
        assertEquals(2, practice.getParent().getComponentCount(), "the same rows in a large window");
        assertTrue(ComponentFinder.find(menu, Widgets.Logo.class).get(0).isVisible());
    }

    /**
     * The main menu passes its buttons on: New Game, Play Online, My progress, Question Management, Edit Profile,
     * Exit.
     */
    @Test
    void menuPassesItsButtonsOn() {
        List<String> calls = new ArrayList<>();
        MenuPanel menu = new MenuPanel();
        menu.setListener(recorder(MenuPanel.Listener.class, calls));
        menu.showSession(true, "boss");
        for (String key : List.of("menu.newGame", "menu.online", "menu.myProgress", "menu.adminTools", "menu.questions",
                "menu.profile", "menu.backToMenu", "common.exit", "menu.logOut")) {
            button(menu, Assets.Texts.get(key)).doClick();
        }
        assertEquals(List.of("newGameChosen", "onlineChosen", "achievementsChosen", "questionsChosen", "profileChosen",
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
     * A setup screen that checks its input with the rules of the model and writes down the players it starts with.
     */
    private static SetupPanel setupWithRules(List<Player.Setup> started) {
        SetupPanel setup = new SetupPanel();
        setup.setListener(new SetupPanel.Listener() {
            @Override
            public void startChosen(Game.Level level, List<Player.Setup> setups) {
                started.addAll(setups);
            }

            @Override
            public void setupClosed() {
                // Not used by these tests.
            }

            @Override
            public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
                return Player.setupProblems(setups);
            }

            @Override
            public boolean isValidName(String name) {
                return Player.isValidName(name);
            }
        });
        return setup;
    }

    /**
     * Turns Additional content on and chooses "vs Computer" on a setup screen.
     */
    private static void playAgainstTheComputer(SetupPanel setup) {
        find(setup, Keys.Toggle.class).get(0).doClick();
        button(setup, Assets.Texts.get("setup.mode.computer")).doClick();
    }

    /**
     * @return the Person / CPU switches of the player rows in use, in seat order
     */
    private static List<Keys.TwoWay> kindSwitches(SetupPanel setup) {
        return find(setup, Keys.TwoWay.class).stream().filter(Component::isVisible)
                .filter(k -> k.getParent().getParent().getParent().getParent().isVisible()).toList();
    }

    /**
     * The extra modes are closed until Additional content is switched on, and close again when it is switched off;
     * the game is then a plain game of people.
     */
    @Test
    void setupOpensTheExtraModesOnlyWithAdditionalContent() {
        List<Player.Setup> started = new ArrayList<>();
        SetupPanel setup = setupWithRules(started);
        AbstractButton mode = button(setup, Assets.Texts.get("setup.mode.computer"));
        Keys.Toggle additional = find(setup, Keys.Toggle.class).get(0);
        assertFalse(mode.getParent().getParent().getParent().isVisible(), "closed at first");
        additional.doClick();
        assertTrue(mode.getParent().getParent().getParent().isVisible(), "open with Additional content");
        mode.doClick();
        assertEquals(2, kindSwitches(setup).size(), "a Person / CPU switch for each of the two players");
        additional.doClick();
        assertFalse(mode.getParent().getParent().getParent().isVisible(), "closed again");
        assertFalse(mode.isSelected(), "vs Computer is dropped");
        assertTrue(kindSwitches(setup).isEmpty(), "no switches in a plain game");
        List<JTextField> names = find(setup, JTextField.class);
        names.get(0).setText("Dana");
        names.get(1).setText("Omar");
        button(setup, Assets.Texts.get("setup.start")).doClick();
        assertEquals(2, started.size());
        assertTrue(started.stream().allMatch(s -> s.computer() == null), "everybody is a person");
    }

    /**
     * "vs Computer" makes the last player a CPU Panther with a name of its own that cannot be changed and the middle
     * skill, so one person can start a game alone; the skill keys under the name change the skill.
     */
    @Test
    void setupAgainstTheComputer() {
        List<Player.Setup> started = new ArrayList<>();
        SetupPanel setup = setupWithRules(started);
        playAgainstTheComputer(setup);
        List<JTextField> names = find(setup, JTextField.class);
        assertEquals(Assets.Texts.get("setup.computerName", 2), names.get(1).getText());
        assertFalse(names.get(1).isEnabled(), "the name of a CPU Panther is locked");
        assertTrue(shows(setup, Assets.Texts.get("setup.cpuHint.youOne") + " " + Assets.Texts.get("setup.pickColor")));
        names.get(0).setText("Dana");
        button(setup, Assets.Texts.get("setup.start")).doClick();
        assertEquals(List.of("Dana", "CPU 2"), started.stream().map(Player.Setup::name).toList());
        assertNull(started.get(0).computer());
        assertEquals(ComputerPlayer.Skill.MEDIUM, started.get(1).computer());

        started.clear();
        find(setup, AbstractButton.class).stream()
                .filter(b -> Assets.Texts.get("setup.skill.HARD").equals(b.getText()) && b.getParent().isVisible())
                .reduce((first, second) -> second).orElseThrow().doClick();
        button(setup, Assets.Texts.get("setup.start")).doClick();
        assertEquals(ComputerPlayer.Skill.HARD, started.get(1).computer());
    }

    /**
     * The New Game screen has its title in the letters of the PANTHER LUDO title, and START GAME is a key on the
     * colors of the game's stripe: pink, purple, cyan.
     */
    @Test
    void setupTitleAndStartKeyHaveTheGameLook() {
        SetupPanel setup = setupWithRules(new ArrayList<>());
        assertEquals(1, find(setup, Decor.ComicTitle.class).size());
        assertTrue(find(setup, Widgets.Title.class).isEmpty());
        Keys.Push start = (Keys.Push) button(setup, Assets.Texts.get("setup.start"));
        assertEquals(Theme.Brand.PURPLE, start.middle());
        assertFalse(setup.onlyWatching());
        // The key is drawn in its three colors: pink at the start, cyan at the end.
        start.setEnabled(true);
        start.setSize(start.getPreferredSize());
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(start.getWidth(), start.getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        start.paint(g);
        g.dispose();
        Color left = new Color(picture.getRGB(14, 8));
        Color right = new Color(picture.getRGB(start.getWidth() - 16, 8));
        assertTrue(left.getRed() > 200 && left.getGreen() < 140, "pink where reading starts: " + left);
        assertTrue(right.getBlue() > 200 && right.getGreen() > 170 && right.getRed() < 120, "cyan at the end: " + right);
    }

    /**
     * The keys of the number of CPU Panthers and the Person / CPU switches follow each other, every player may be a
     * CPU Panther, and without any CPU Panther left "vs Computer" is dropped.
     */
    @Test
    void setupCountOfCpuPanthersFollowsTheSwitches() {
        List<Player.Setup> started = new ArrayList<>();
        SetupPanel setup = setupWithRules(started);
        button(setup, Assets.Texts.get("setup.playerCount", 4)).doClick();
        playAgainstTheComputer(setup);
        assertTrue(button(setup, "1").isSelected(), "one CPU Panther at first");

        button(setup, "3").doClick();
        List<Keys.TwoWay> switches = kindSwitches(setup);
        assertEquals(List.of(false, true, true, true), switches.stream().map(Keys.TwoWay::secondChosen).toList());

        // The last person may become a CPU Panther too: the game is then only watched.
        switches.get(0).choose(true);
        assertTrue(button(setup, "4").isSelected());
        assertTrue(shows(setup, Assets.Texts.get("setup.cpuHint.all", 4)));
        // The key now reads SPECTATE GAME, and the line above it names that key.
        assertTrue(setup.onlyWatching());
        assertTrue(find(setup, AbstractButton.class).stream()
                .noneMatch(b -> b.isShowing() && Assets.Texts.get("setup.start").equals(b.getText())));
        assertTrue(shows(setup, Assets.Texts.get("setup.readySpectate")), shownTexts(setup).toString());
        button(setup, Assets.Texts.get("setup.spectate")).doClick();
        assertEquals(4, started.size());
        assertTrue(started.stream().allMatch(s -> s.computer() != null), "everybody is a CPU Panther");
        switches.get(0).choose(false);
        assertTrue(button(setup, "3").isSelected());
        // With a person in the game again it is START GAME.
        assertFalse(setup.onlyWatching());
        assertNotNull(button(setup, Assets.Texts.get("setup.start")));
        assertFalse(shows(setup, Assets.Texts.get("setup.spectate")), shownTexts(setup).toString());

        // A switch changes the number shown, and a number changes the switches.
        switches.get(1).choose(false);
        assertTrue(button(setup, "2").isSelected());
        button(setup, "1").doClick();
        assertEquals(List.of(false, false, false, true), switches.stream().map(Keys.TwoWay::secondChosen).toList());

        // Fewer players: a game of two has room for one CPU Panther only.
        button(setup, Assets.Texts.get("setup.playerCount", 2)).doClick();
        assertTrue(button(setup, "2").isEnabled());
        assertFalse(button(setup, "3").isEnabled());
        assertTrue(button(setup, "1").isSelected());
        assertEquals(List.of(false, true), kindSwitches(setup).stream().map(Keys.TwoWay::secondChosen).toList());

        // The last CPU Panther becomes a person again: the game is a plain game of people.
        kindSwitches(setup).get(1).choose(false);
        assertFalse(button(setup, Assets.Texts.get("setup.mode.computer")).isSelected());
        assertTrue(kindSwitches(setup).isEmpty());
        assertEquals("", find(setup, JTextField.class).get(1).getText(), "the typed name is back (it was empty)");
    }

    /**
     * A person who becomes a CPU Panther and a person again gets the typed name back.
     */
    @Test
    void setupGivesTheTypedNameBack() {
        SetupPanel setup = setupWithRules(new ArrayList<>());
        List<JTextField> names = find(setup, JTextField.class);
        names.get(1).setText("Omar");
        playAgainstTheComputer(setup);
        assertEquals("CPU 2", names.get(1).getText());
        button(setup, Assets.Texts.get("setup.mode.computer")).doClick();
        assertEquals("Omar", names.get(1).getText());
        assertTrue(names.get(1).isEnabled());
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

    /**
     * A finished Medium test game in which one question was answered right and then one wrong.
     */
    private static Game finishedGameWithAnswers() {
        Game game = testGame(Game.Level.MEDIUM);
        for (boolean right : new boolean[]{true, false}) {
            // A panther of the player on turn is put on squares further along the track until a question can be
            // asked there.
            for (int square = 20; game.question().isEmpty() && square < 40; square++) {
                game.testControls().placePiece(game.currentPlayer().pieces().get(0), square);
                game.testControls().askQuestion(Game.Level.MEDIUM);
            }
            int correct = game.question().orElseThrow().correctIndex();
            game.answer(right ? correct : (correct + 1) % Question.ANSWER_COUNT);
            game.continueAfterAnswer();
        }
        game.testControls().finishNow();
        return game;
    }

    /**
     * The game keeps every answer of the match in the order it was given, for the review.
     */
    @Test
    void theMatchKeepsItsAnswersForTheReview() {
        Game game = finishedGameWithAnswers();
        List<Game.Answer> answers = game.stats().answers();
        assertEquals(2, answers.size());
        assertTrue(answers.get(0).wasCorrect());
        assertFalse(answers.get(1).wasCorrect());
        assertTrue(game.players().contains(answers.get(1).player()));
        assertTrue(finishedGame().stats().answers().isEmpty(), "a match without questions has nothing to review");
    }

    /**
     * REVIEW THE QUESTIONS stands on the victory screen only after a match in which a question was answered, and is
     * passed on.
     */
    @Test
    void victoryScreenOffersTheReview() {
        List<String> calls = new ArrayList<>();
        GameOverPanel over = new GameOverPanel();
        over.setListener(recorder(GameOverPanel.Listener.class, calls));
        over.showResult(finishedGame().state());
        AbstractButton review = button(over, Assets.Texts.get("review.button"));
        assertFalse(review.isVisible(), "no question was answered");
        over.showResult(finishedGameWithAnswers().state());
        assertTrue(review.isVisible());
        review.doClick();
        assertTrue(calls.contains("reviewChosen"), calls.toString());
    }

    /**
     * The review says who got a question right and who missed it, counts the questions, and can be read aloud with
     * the correct answer and why.
     */
    @Test
    void reviewSaysWhoGotItAndWhoMissedIt() {
        List<Game.Answer> answers = finishedGameWithAnswers().stats().answers();
        assertEquals("NAILED IT!", Popups.Question.reviewShout(answers.get(0)));
        assertEquals(answers.get(0).player().name() + " got this one right. Here is why.",
                Popups.Question.reviewLine(answers.get(0)));
        assertEquals("MISSED!", Popups.Question.reviewShout(answers.get(1)));
        assertEquals(answers.get(1).player().name() + " missed this one. Here is why.",
                Popups.Question.reviewLine(answers.get(1)));
        String spoken = Popups.Question.reviewSpoken(answers.get(1), 2, 2);
        assertTrue(spoken.startsWith("Question 2 of 2 in this game"), spoken);
        assertTrue(spoken.contains(answers.get(1).question().text()), spoken);
        assertTrue(spoken.contains(answers.get(1).question().correctAnswer()), spoken);
    }

    // ------------------------------------------------------------------ 2 vs 2 and elimination

    /**
     * A Medium test game of four players that is played in the given way and has not started yet.
     */
    static Game fourPlayers(Game.Mode mode) {
        return fourPlayers(mode, Clock.systemUTC());
    }

    /**
     * A Medium test game of four players that is played in the given way and reads the time from the given clock.
     */
    private static Game fourPlayers(Game.Mode mode, Clock clock) {
        List<Player.Setup> four = List.of(new Player.Setup("Lea", Player.Color.PRESETS.get(7)),
                new Player.Setup("Dana", Player.Color.PRESETS.get(2)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(4)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(5)));
        return Game.testGame(Game.Level.MEDIUM, Board.build(Game.Level.MEDIUM, new SplittableRandom(3)), four,
                () -> new Dice.Roll(3, 2), () -> new Dice.Roll(3, 2),
                new Question.Deck(QUESTIONS, new SplittableRandom(4)), () -> Surprise.EXTRA_ROLL, () -> 0L,
                clock, mode);
    }

    /**
     * The team cards are drawn in the colors of the two teams.
     */
    @Test
    void theTeamsCardShowsTheColorsOfTheTeams() {
        Game game = fourPlayers(Game.Mode.TEAMS);
        assertEquals(game.players().get(0).color(), game.players().get(2).color(), "partners share the team's color");
        assertEquals(game.players().get(1).color(), game.players().get(3).color(), "partners share the team's color");
        GamePanel.TeamsCard teams = new GamePanel.TeamsCard();
        teams.show(game.state());
        assertEquals(Theme.colorOf(game.teamColor(0)), teams.color(0));
        assertEquals(Theme.colorOf(game.teamColor(1)), teams.color(1));
        assertTrue(hasDrawing(render(teams, 330, 101)));
    }

    /**
     * A team is named after its color, or by its number when the color has no name.
     */
    @Test
    void aTeamIsNamedAfterItsColor() {
        assertEquals("Team Green", Assets.Texts.team(Player.Color.PRESETS.get(0), 0));
        assertEquals("Team 2", Assets.Texts.team(Player.Color.of(0x3FA2C8), 1), "a color without a name");
    }

    /**
     * The card of an elimination match shows how much of the time is left and names the player who goes out next as
     * the last.
     */
    @Test
    void theNextOutCardShowsTheTimeLeft() {
        assertAll(
                () -> assertEquals("1.0", String.valueOf(GamePanel.NextOutCard.share(Game.ELIMINATION_INTERVAL))),
                () -> assertEquals("0.5",
                        String.valueOf(GamePanel.NextOutCard.share(Game.ELIMINATION_INTERVAL.dividedBy(2)))),
                () -> assertEquals("0.0", String.valueOf(GamePanel.NextOutCard.share(Duration.ZERO))));
        GamePanel.NextOutCard nextOut = new GamePanel.NextOutCard();
        nextOut.show(fourPlayers(Game.Mode.ELIMINATION).state());
        assertTrue(nextOut.spoken().endsWith(Assets.Texts.get("elimination.last")), nextOut.spoken());
        assertTrue(nextOut.timeLeft() > 0.9, "a new match has nearly all of its time left");
        assertTrue(nextOut.getMinimumSize().width < nextOut.getPreferredSize().width, "it can become narrower");
        assertTrue(hasDrawing(render(nextOut, nextOut.getPreferredSize().width, 97)));
        assertTrue(hasDrawing(render(nextOut, 420, 97)));
    }

    /**
     * The game screen of a 2 vs 2 match shows the two teams above the turn order, and that of an elimination match
     * shows who goes out next in place of the score strip; both are drawn in every language and look.
     */
    @Test
    void gameScreenShowsTheTeamsAndWhoGoesOutNext() {
        for (Theme.Mode look : Theme.Mode.values()) {
            Theme.apply(look);
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                Assets.Texts.setLanguage(language);
                for (Game.Mode mode : Game.Mode.values()) {
                    GamePanel screen = new GamePanel();
                    screen.bind(fourPlayers(mode).state(), 3);
                    Assets.Texts.applyOrientation(screen);
                    assertTrue(hasDrawing(render(screen)), mode + " " + language + " " + look);
                    GamePanel.TeamsCard teams = find(screen, GamePanel.TeamsCard.class).get(0);
                    GamePanel.NextOutCard nextOut = find(screen, GamePanel.NextOutCard.class).get(0);
                    assertEquals(mode == Game.Mode.TEAMS, teams.isVisible(), mode.name());
                    assertEquals(mode == Game.Mode.ELIMINATION, nextOut.isVisible(), mode.name());
                    screen.unbind();
                }
            }
        }
    }

    /**
     * The team cards name the two teams with their players, and the card of an elimination match counts down and
     * lists the players with the squares they walked.
     */
    @Test
    void theCardsOfTheModesSayWhatTheyShow() {
        GamePanel.TeamsCard teams = new GamePanel.TeamsCard();
        teams.show(fourPlayers(Game.Mode.TEAMS).state());
        assertEquals("Team Pink: Lea, Omar. Team Blue: Dana, Rami.", teams.spoken());
        assertEquals("3:07", GamePanel.NextOutCard.clock(Duration.ofSeconds(187)));
        assertEquals("0:01", GamePanel.NextOutCard.clock(Duration.ofMillis(400)));
        assertEquals("0:00", GamePanel.NextOutCard.clock(Duration.ZERO));
        GamePanel.NextOutCard nextOut = new GamePanel.NextOutCard();
        nextOut.show(fourPlayers(Game.Mode.ELIMINATION).state());
        String spoken = nextOut.spoken();
        assertTrue(spoken.startsWith("NEXT OUT"), spoken);
        for (String name : List.of("Lea: 0", "Dana: 0", "Omar: 0", "Rami: 0")) {
            assertTrue(spoken.contains(name), spoken);
        }
    }

    /**
     * A player who goes out of an elimination match is marked as out in the turn order of the game screen, and the
     * card of who goes out next no longer lists that player.
     */
    @Test
    void gameScreenMarksWhoWentOut() {
        java.time.Instant[] now = {java.time.Instant.parse("2026-12-17T10:00:00Z")};
        Clock clock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now[0];
            }
        };
        Game game = fourPlayers(Game.Mode.ELIMINATION, clock);
        GamePanel screen = new GamePanel();
        screen.bind(game.state(), 3);
        game.addListener(screen);
        now[0] = now[0].plus(Game.ELIMINATION_INTERVAL);
        Player out = game.eliminateIfDue().orElseThrow();
        List<GamePanel.RankingRow> rows = find(screen, GamePanel.RankingRow.class);
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(game.players().get(i) == out, rows.get(i).isOut(), game.players().get(i).name());
        }
        assertFalse(find(screen, GamePanel.NextOutCard.class).get(0).spoken().contains(out.name()));
        assertTrue(hasDrawing(render(screen)));
        screen.unbind();
    }

    /**
     * The victory screen of a 2 vs 2 match names the team that won.
     */
    @Test
    void victoryScreenNamesTheWinningTeam() throws Exception {
        Game game = fourPlayers(Game.Mode.TEAMS);
        // The first and the third player are put home; the test reaches past the game's own moves to do so.
        java.lang.reflect.Method put = Piece.class.getDeclaredMethod("setProgress", int.class);
        put.setAccessible(true);
        for (int player : new int[]{0, 2}) {
            for (Piece piece : game.players().get(player).pieces()) {
                put.invoke(piece, piece.lastIndex());
            }
        }
        game.testControls().finishNow();
        assertEquals(0, game.winningTeam().orElseThrow());
        assertEquals("Team Pink wins the Panther Ludo game!", GameOverPanel.caption(game.state()));
        GameOverPanel over = new GameOverPanel();
        over.showResult(game.state());
        assertTrue(hasDrawing(render(over)));
        assertFalse(GameOverPanel.caption(finishedGame().state()).contains("Team"), "a classic match names no team");
    }

    /**
     * On the setup screen 2 vs 2 sets four players and the team colors, Elimination takes its place when it is
     * pressed, and Start Game passes the chosen way to play on.
     */
    @Test
    void setupOffersTheExtraModes() {
        List<Game.Mode> modes = new ArrayList<>();
        SetupPanel setup = new SetupPanel();
        setup.setListener(new SetupPanel.Listener() {
            @Override
            public void startChosen(Game.Level level, List<Player.Setup> setups) {
                modes.add(Game.Mode.CLASSIC);
            }

            @Override
            public void startChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
                modes.add(mode);
                assertEquals(mode == Game.Mode.TEAMS ? 4 : 2, setups.size());
            }

            @Override
            public void setupClosed() {
                // Not used by this test.
            }

            @Override
            public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
                return Player.setupProblems(setups);
            }

            @Override
            public List<Player.SetupProblem> setupProblems(Game.Mode mode, List<Player.Setup> setups) {
                return Player.setupProblems(setups, mode == Game.Mode.TEAMS);
            }

            @Override
            public boolean isValidName(String name) {
                return Player.isValidName(name);
            }
        });
        find(setup, Keys.Toggle.class).get(0).doClick();
        AbstractButton teams = button(setup, Assets.Texts.get("setup.mode.teams"));
        AbstractButton elimination = button(setup, Assets.Texts.get("setup.mode.elimination"));
        List<JTextField> names = find(setup, JTextField.class);
        for (int i = 0; i < names.size(); i++) {
            names.get(i).setText("Player" + (char) ('A' + i));
        }

        teams.doClick();
        assertTrue(button(setup, Assets.Texts.get("setup.playerCount", 4)).isSelected(), "two teams need four players");
        assertFalse(button(setup, Assets.Texts.get("setup.playerCount", 2)).isEnabled());
        assertTrue(shows(setup, Assets.Texts.team(Game.defaultTeamColor(0), 0)), shownTexts(setup).toString());
        // Both partners start in the color of their team, and a color is picked for the whole team.
        List<SetupPanel.ColorPickerButton> colors = find(setup, SetupPanel.ColorPickerButton.class);
        assertEquals(Game.defaultTeamColor(0), colors.get(0).color());
        assertEquals(Game.defaultTeamColor(1), colors.get(1).color());
        assertEquals(colors.get(0).color(), colors.get(2).color());
        assertEquals(colors.get(1).color(), colors.get(3).color());
        Player.Color green = Player.Color.PRESETS.get(0);
        colors.get(2).pick(green);
        assertEquals(green, colors.get(0).color(), "the partner gets the team's new color");
        assertTrue(shows(setup, Assets.Texts.team(green, 0)), shownTexts(setup).toString());
        // The other team picks the same color: the two teams swap their colors.
        colors.get(1).pick(green);
        assertEquals(green, colors.get(3).color());
        assertEquals(Game.defaultTeamColor(1), colors.get(0).color());
        assertEquals(Game.defaultTeamColor(1), colors.get(2).color());
        assertTrue(button(setup, Assets.Texts.get("setup.start")).isEnabled(), "two team colors are enough");
        button(setup, Assets.Texts.get("setup.start")).doClick();

        elimination.doClick();
        assertFalse(teams.isSelected(), "only one of the two");
        assertTrue(button(setup, Assets.Texts.get("setup.playerCount", 2)).isEnabled());
        button(setup, Assets.Texts.get("setup.playerCount", 2)).doClick();
        button(setup, Assets.Texts.get("setup.start")).doClick();

        elimination.doClick();
        button(setup, Assets.Texts.get("setup.start")).doClick();
        assertEquals(List.of(Game.Mode.TEAMS, Game.Mode.ELIMINATION, Game.Mode.CLASSIC), modes);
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
     * Question Management has Restore originals: it passes the press on, and it is off while the bank cannot be read.
     */
    @Test
    void questionManagementHasRestoreOriginals() {
        List<String> calls = new ArrayList<>();
        AdminHomePanel admin = new AdminHomePanel();
        admin.setListener(recorder(AdminHomePanel.Listener.class, calls));
        admin.showQuestions(QUESTIONS);
        AbstractButton restore = button(admin, Assets.Texts.get("admin.restore"));
        assertTrue(restore.isEnabled());
        assertEquals(Assets.Texts.get("admin.restoreTip"), restore.getToolTipText());
        restore.doClick();
        assertEquals(List.of("restoreRequested"), calls);
        admin.showBankProblem(QuestionBank.UnreadableException.Reason.CHANGED);
        assertFalse(button(admin, Assets.Texts.get("admin.restore")).isEnabled());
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
