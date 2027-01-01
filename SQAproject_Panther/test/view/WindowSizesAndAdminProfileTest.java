package view;

import model.Game;
import model.PlayerAccounts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the screens in every window size (a screen that grows in a large window, pop-ups that grow with it), of the
 * weather that fits its world, of the keys of the game screen and the main menu, of the signs of the languages, of the
 * round map that shows the whole board after a roll, and of the two profiles on the admin's page.
 */
class WindowSizesAndAdminProfileTest {

    private static final PlayerAccounts.Profile ONLINE = new PlayerAccounts.Profile("Admin12345", 120, 40, 3, 1,
            LocalDate.of(2026, 12, 30), List.of("Fahid", "Rami"), 0x2EE66B);

    @AfterEach
    void defaults() {
        Worlds.setOn(false);
        Worlds.choose(Worlds.World.CLASSIC);
        Worlds.setWeather(Worlds.Weather.OFF);
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.FLAT);
    }

    // ------------------------------------------------------------------ the weather fits the world

    /**
     * Clear weather fits every world; a world without an open sky has no other weather; the jungle and the campus have
     * no snow; the ice has only snow; the night and the comic world have every weather.
     */
    @Test
    void theWeatherFitsTheWorld() {
        for (Worlds.World world : Worlds.World.values()) {
            assertTrue(Worlds.fits(world, Worlds.Weather.OFF), world + " can be clear");
        }
        for (Worlds.World closed : List.of(Worlds.World.CLASSIC, Worlds.World.CODE, Worlds.World.SPACE,
                Worlds.World.REEF, Worlds.World.LAVA)) {
            for (Worlds.Weather weather : List.of(Worlds.Weather.RAIN, Worlds.Weather.SNOW, Worlds.Weather.STORM)) {
                assertFalse(Worlds.fits(closed, weather), closed + " has no " + weather);
            }
        }
        for (Worlds.World green : List.of(Worlds.World.JUNGLE, Worlds.World.HAIFA)) {
            assertTrue(Worlds.fits(green, Worlds.Weather.RAIN));
            assertTrue(Worlds.fits(green, Worlds.Weather.STORM));
            assertFalse(Worlds.fits(green, Worlds.Weather.SNOW), green + " has no snow");
        }
        assertTrue(Worlds.fits(Worlds.World.FROZEN, Worlds.Weather.SNOW));
        assertFalse(Worlds.fits(Worlds.World.FROZEN, Worlds.Weather.RAIN));
        assertFalse(Worlds.fits(Worlds.World.FROZEN, Worlds.Weather.STORM));
        for (Worlds.World open : List.of(Worlds.World.NIGHT, Worlds.World.COMIC)) {
            for (Worlds.Weather weather : Worlds.Weather.values()) {
                assertTrue(Worlds.fits(open, weather), open + " has " + weather);
            }
        }
    }

    /**
     * A weather that was chosen for one world does not show over a world it does not fit.
     */
    @Test
    void aWeatherThatDoesNotFitIsNotShown() {
        Worlds.setOn(true);
        Worlds.choose(Worlds.World.NIGHT);
        Worlds.setWeather(Worlds.Weather.SNOW);
        assertEquals(Worlds.Weather.SNOW, Worlds.weather());
        Worlds.choose(Worlds.World.JUNGLE);
        assertEquals(Worlds.Weather.OFF, Worlds.weather(), "no snow in the jungle");
        Worlds.choose(Worlds.World.FROZEN);
        assertEquals(Worlds.Weather.SNOW, Worlds.weather());
    }

    // ------------------------------------------------------------------ a screen in every window size

    /**
     * A screen that grows with the window has its normal size from a window of 1280 by 720 up to one of 1366 by 768,
     * is drawn larger by the same measure in both directions in a larger window, never larger than the most it was
     * given, and is drawn smaller as a whole in a smaller window.
     */
    @Test
    void aScreenGrowsInALargeWindow() {
        JPanel screen = new JPanel();
        FitPane pane = new FitPane(screen, new Dimension(1366, 768), 1.6);
        pane.setSize(1280, 720);
        pane.doLayout();
        assertEquals(1, pane.scale(), 1e-9, "normal size in a small window");
        assertEquals(new Dimension(1280, 720), screen.getSize());
        pane.setSize(1920, 1080);
        pane.doLayout();
        assertEquals(1920 / 1366.0, pane.scale(), 1e-9);
        assertEquals(1366, screen.getWidth(), 1, "arranged as in a window 1366 wide");
        pane.setSize(3840, 2160);
        pane.doLayout();
        assertEquals(1.6, pane.scale(), 1e-9, "never larger than 1.6 times");
        // A window smaller than 1280 by 720: the screen is arranged as in such a window and drawn smaller as a whole.
        pane.setSize(1024, 640);
        pane.doLayout();
        assertEquals(0.8, pane.scale(), 1e-9);
        assertEquals(1280, screen.getWidth(), 1);
        assertEquals(800, screen.getHeight(), 1);
    }

    /**
     * The content of a pop-up over a grown screen takes room for its larger size and is drawn that much larger.
     */
    @Test
    void aPopUpGrowsWithItsScreen() {
        JPanel content = new JPanel();
        content.setPreferredSize(new Dimension(400, 300));
        FitPane pane = FitPane.enlarged(content, 1.4);
        assertEquals(new Dimension(560, 420), pane.getPreferredSize());
        pane.setSize(pane.getPreferredSize());
        pane.doLayout();
        assertEquals(1.4, pane.scale(), 1e-9);
        assertEquals(1.4, pane.enlargedBy(), 1e-9);
        assertEquals(400, content.getWidth(), 1);
        assertEquals(300, content.getHeight(), 1);
        assertEquals(1, FitPane.grownIn(null), 1e-9, "without a window nothing is grown");
    }

    /**
     * A screen that says how high it must be arranged is arranged that high and drawn smaller in a lower window, so
     * none of its parts leaves the window.
     */
    @Test
    void aScreenThatNeedsMoreHeightIsDrawnSmaller() {
        class Tall extends JPanel implements FitPane.Needs {
            @Override
            public int neededHeight() {
                return 900;
            }
        }
        Tall screen = new Tall();
        FitPane pane = new FitPane(screen, new Dimension(1366, 768), 1.6);
        pane.setSize(1280, 720);
        pane.doLayout();
        assertEquals(0.8, pane.scale(), 1e-9, "720 of the 900 it needs");
        assertEquals(900, screen.getHeight(), 1);
        pane.setSize(1600, 900);
        pane.doLayout();
        assertEquals(1, pane.scale(), 1e-9, "just the height it needs: its normal size");
        pane.setSize(2400, 1350);
        pane.doLayout();
        assertEquals(1.5, pane.scale(), 1e-9, "larger, but never so large that its needed height is lost");
    }

    /**
     * The side panel of the game screen always keeps room for the game actions and the whole turn order: with four
     * players on the hardest level the screen asks for more height than the smallest window has.
     */
    @Test
    void theGameScreenAsksForTheHeightItsSidePanelNeeds() throws Exception {
        Game game = AllScreensTest.testGame(Game.Level.HARD);
        GamePanel screen = new GamePanel();
        javax.swing.JFrame frame = new javax.swing.JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
        screen.bind(game.state(), 1);
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            layOut(frame);
            layOut(frame);
        });
        int needed = screen.neededHeight();
        assertTrue(needed > 0, "the screen knows its needed height once it was arranged");
        // Arranged that high, the side panel holds the game actions and the whole turn order.
        frame.setSize(1280, needed + frame.getHeight() - screen.getHeight());
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            layOut(frame);
            layOut(frame);
        });
        assertTrue(screen.lowerPart().shown().contains("turnOrder"));
        assertTrue(screen.lowerPart().shown().contains("log"), "the game actions stay: " + screen.lowerPart().shown());
    }

    /**
     * When the side panel is too low for the music bar and the game actions (two teams of two in the smallest
     * window), the music bar stands beside the board and keeps its place there: arranging the side panel again
     * does not take its size away.
     */
    @Test
    void theMusicBarBesideTheBoardKeepsItsPlace() throws Exception {
        Game game = AllScreensTest.fourPlayers(Game.Mode.TEAMS);
        GamePanel screen = new GamePanel();
        javax.swing.JFrame frame = new javax.swing.JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
        screen.bind(game.state(), 1);
        for (int round = 0; round < 3; round++) {
            // Between the rounds the screen moves the bar (it does that after the arranging, not in the middle).
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                layOut(frame);
                layOut(frame);
            });
        }
        java.awt.Component bar = find(screen, "MusicBar");
        assertNotNull(bar);
        assertNotSame(screen.lowerPart(), bar.getParent(), "too low for it: the bar left the side panel");
        assertFalse(screen.lowerPart().shown().contains("music"));
        assertTrue(bar.getHeight() > 60 && bar.getWidth() > 150, "the bar keeps its size: " + bar.getBounds());
    }

    /** The first component under a container whose class has the given simple name, or {@code null}. */
    private static java.awt.Component find(java.awt.Container box, String className) {
        for (java.awt.Component child : box.getComponents()) {
            if (child.getClass().getSimpleName().equals(className)) {
                return child;
            }
            if (child instanceof java.awt.Container inner) {
                java.awt.Component found = find(inner, className);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Lays out a component and everything in it (a window that is not shown does not do it by itself). */
    private static void layOut(java.awt.Component c) {
        c.doLayout();
        if (c instanceof java.awt.Container box) {
            for (java.awt.Component child : box.getComponents()) {
                layOut(child);
            }
        }
    }

    // ------------------------------------------------------------------ the weather around a board seen from above

    /**
     * Around a board that is seen from above only whole drops and rings are painted: nothing is painted where the
     * board is, and nothing is cut by it.
     */
    @Test
    void theWeatherAroundAFlatBoardIsWhole() {
        java.awt.geom.Rectangle2D covered = new java.awt.geom.Rectangle2D.Double(20, 20, 260, 260);
        for (Worlds.Weather weather : List.of(Worlds.Weather.RAIN, Worlds.Weather.SNOW, Worlds.Weather.STORM)) {
            BufferedImage picture = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = picture.createGraphics();
            Worlds.paintWeather(g, 300, 300, weather, 3.7, covered);
            g.dispose();
            BufferedImage plain = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
            g = plain.createGraphics();
            Worlds.paintWeather(g, 300, 300, weather, 3.7, new java.awt.geom.Rectangle2D.Double(-10, -10, 320, 320));
            g.dispose();
            int inside = 0;
            int around = 0;
            for (int y = 0; y < 300; y++) {
                for (int x = 0; x < 300; x++) {
                    boolean differs = picture.getRGB(x, y) != plain.getRGB(x, y);
                    if (x >= 24 && x < 276 && y >= 24 && y < 276) {
                        inside += differs ? 1 : 0;
                    } else {
                        around += differs ? 1 : 0;
                    }
                }
            }
            assertEquals(0, inside, weather + ": no drop where the board is");
            assertTrue(around > 20, weather + ": drops around the board: " + around);
        }
    }

    /**
     * In the rain the puddles show around a board seen from above too: their rings are small enough to lie whole in
     * the narrow edge at the two sides of the board, and they lie all along it.
     */
    @Test
    void thePuddlesBesideAFlatBoardAreSmallAndWhole() {
        java.awt.geom.Rectangle2D covered = new java.awt.geom.Rectangle2D.Double(20, 6, 618, 616);
        List<Worlds.EdgeRing> rings = Worlds.edgeRings(660, 628, 3.7, covered);
        assertTrue(rings.size() > 20, "rings at both sides of the board: " + rings.size());
        boolean atLeft = false;
        boolean atRight = false;
        boolean high = false;
        boolean low = false;
        for (Worlds.EdgeRing ring : rings) {
            java.awt.geom.Rectangle2D box = ring.shape().getBounds2D();
            assertFalse(box.intersects(covered), "the board cuts no ring: " + box);
            assertTrue(box.getMinX() >= 0 && box.getMaxX() <= 660 && box.getMinY() >= 0 && box.getMaxY() <= 628,
                    "the ring is whole in the picture: " + box);
            assertTrue(box.getWidth() <= 20, "no wider than the edge: " + box.getWidth());
            atLeft |= box.getMaxX() <= 20;
            atRight |= box.getMinX() >= 638;
            high |= box.getCenterY() < 628 * 0.4;
            low |= box.getCenterY() > 628 * 0.6;
        }
        assertTrue(atLeft && atRight, "at both sides of the board");
        assertTrue(high && low, "all along the edge, not only at its bottom");
        // An edge too narrow for any ring shows none, rather than a cut one.
        assertTrue(Worlds.edgeRings(660, 628, 3.7, new java.awt.geom.Rectangle2D.Double(4, 4, 652, 620)).isEmpty());
    }

    // ------------------------------------------------------------------ the keys of the game screen and the menu

    /**
     * Game actions and Report a bug stand on the game screen and tell the controller that they were pressed.
     */
    @Test
    void theGameScreenPassesGameActionsAndReportABugOn() {
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        GamePanel screen = new GamePanel();
        screen.bind(game.state(), 1);
        List<String> calls = new ArrayList<>();
        screen.setListener(AllScreensTest.recorder(GamePanel.Listener.class, calls));
        ComponentFinder.named(screen, "gameActions").doClick();
        ComponentFinder.named(screen, "gameReportBug").doClick();
        assertEquals(List.of("actionsRequested", "bugRequested"), calls);
    }

    /**
     * Under the stripe line of the main menu a guest has Exit; a logged-in player has Edit Profile and Log out; the
     * admin has Admin tools and Exit, and the tools stand on a card of their own with Back to menu.
     */
    @Test
    void theLastKeysOfTheMenuFollowWhoIsLoggedIn() {
        MenuPanel menu = new MenuPanel();
        menu.showSession(false, "");
        AbstractButton exit = ComponentFinder.button(menu, Assets.Texts.get("common.exit"));
        assertEquals(1, exit.getParent().getComponentCount(), "a guest has Exit alone");
        menu.showPlayer("Islam");
        AbstractButton logOut = ComponentFinder.button(menu, Assets.Texts.get("menu.logOut"));
        assertEquals(2, logOut.getParent().getComponentCount(), "a player has Edit Profile beside Log out");
        List<String> calls = new ArrayList<>();
        menu.setListener(AllScreensTest.recorder(MenuPanel.Listener.class, calls));
        logOut.doClick();
        assertEquals(List.of("logOutChosen"), calls, "the last key of a player logs the player out");
        menu.showSession(true, "boss");
        exit = ComponentFinder.button(menu, Assets.Texts.get("common.exit"));
        AbstractButton tools = ComponentFinder.named(menu, "adminTools");
        assertEquals(tools.getParent(), exit.getParent(), "the admin has Admin tools beside Exit");
        tools.doClick();
        AbstractButton back = ComponentFinder.named(menu, "backToMenu");
        assertTrue(back.getParent() != null && back.getParent().getParent() != null, "the card of the tools shows");
        assertNotNull(ComponentFinder.button(menu, Assets.Texts.get("menu.questions")).getParent().getParent());
        back.doClick();
        assertNotNull(ComponentFinder.named(menu, "adminTools").getParent().getParent(), "back at the keys of the menu");
    }

    // ------------------------------------------------------------------ the signs of the languages

    /**
     * Every language has a sign of its own: the globe for English and a flag for each of the others.
     */
    @Test
    void everyLanguageHasItsOwnSign() {
        List<BufferedImage> signs = new ArrayList<>();
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            BufferedImage sign = new BufferedImage(40, 30, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sign.createGraphics();
            Decor.paintLanguageSign(g, language, 20, 15, java.awt.Color.GREEN, java.awt.Color.BLACK);
            g.dispose();
            int painted = 0;
            for (int y = 0; y < 30; y++) {
                for (int x = 0; x < 40; x++) {
                    painted += sign.getRGB(x, y) != 0 ? 1 : 0;
                }
            }
            assertTrue(painted > 60, language + " has a sign");
            for (BufferedImage other : signs) {
                int differs = 0;
                for (int y = 0; y < 30; y++) {
                    for (int x = 0; x < 40; x++) {
                        differs += sign.getRGB(x, y) != other.getRGB(x, y) ? 1 : 0;
                    }
                }
                assertTrue(differs > 30, language + " differs from the other signs");
            }
            signs.add(sign);
        }
    }

    // ------------------------------------------------------------------ the round map

    /**
     * After a roll the round map shows the whole board, not only the part around one panther.
     */
    @Test
    void theRoundMapShowsTheWholeBoardAfterARoll() {
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.ROUND);
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        board.setViewMode(BoardPanel.ViewMode.RAISED);
        BufferedImage close = draw(board);
        board.showWholeMap();
        BufferedImage whole = draw(board);
        int differs = 0;
        // The round map stands in the lower corner where reading starts.
        for (int y = 520; y < 700; y++) {
            for (int x = 0; x < 200; x++) {
                differs += close.getRGB(x, y) != whole.getRGB(x, y) ? 1 : 0;
            }
        }
        assertTrue(differs > 500, "the map changed from close to the whole board: " + differs);
    }

    private static BufferedImage draw(BoardPanel board) {
        board.setSize(900, 700);
        BufferedImage picture = new BufferedImage(900, 700, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        board.paint(g);
        g.dispose();
        return picture;
    }

    // ------------------------------------------------------------------ the two profiles of the admin

    /**
     * Without an online profile the admin's page offers to create one or to log in to one; with one it offers to edit
     * it, to open its page and to use another one. Every key tells the controller.
     */
    @Test
    void theAdminPageOffersTheOnlineProfile() {
        ProfilePanel page = new ProfilePanel();
        List<String> calls = new ArrayList<>();
        page.setListener(AllScreensTest.recorder(ProfilePanel.Listener.class, calls));
        assertTrue(ComponentFinder.named(page, "profileTabAdmin").isSelected(), "the admin profile shows first");
        ComponentFinder.named(page, "profileTabOnline").doClick();
        assertTrue(ComponentFinder.named(page, "profileTabOnline").isSelected());
        ComponentFinder.named(page, "profile.online.create").doClick();
        ComponentFinder.named(page, "profile.online.login").doClick();
        page.showOnline(ONLINE, false, null);
        assertTrue(AllScreensTest.shows(page, "Admin12345"), "the name of the online profile");
        ComponentFinder.named(page, "profile.online.edit").doClick();
        ComponentFinder.named(page, "profile.online.page").doClick();
        ComponentFinder.named(page, "profile.online.other").doClick();
        assertEquals(List.of("onlineCreateRequested", "onlineLoginRequested", "onlineEditRequested",
                "onlinePageRequested", "onlineLoginRequested"), calls);
        assertTrue(ComponentFinder.find(page, AbstractButton.class).stream()
                .noneMatch(key -> "profile.online.create".equals(key.getName()) && key.getParent() != null
                        && key.isShowing()));
    }

    /**
     * While the Panther server is asked the keys of the online profile wait, and what went wrong is said on the page.
     */
    @Test
    void theOnlinePageWaitsAndSaysWhatWentWrong() {
        ProfilePanel page = new ProfilePanel();
        page.showOnline(null, true, null);
        assertFalse(ComponentFinder.named(page, "profile.online.create").isEnabled());
        assertFalse(ComponentFinder.named(page, "profile.online.login").isEnabled());
        page.showOnline(null, false, "The Panther server cannot be reached.");
        assertTrue(ComponentFinder.named(page, "profile.online.create").isEnabled());
        assertTrue(ComponentFinder.find(page, Widgets.Paragraph.class).stream()
                .anyMatch(words -> "profileOnlineProblem".equals(words.getName())), "the problem is said on the page");
    }
}
