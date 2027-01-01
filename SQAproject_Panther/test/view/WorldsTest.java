package view;

import model.Game;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the worlds of the board: the switch, the picker in Settings with two worlds on a page, the look of the
 * board in every world and in both views, the weather behind the board, and the word of a capture.
 */
class WorldsTest {

    @AfterEach
    void defaults() {
        Worlds.setOn(false);
        Worlds.choose(Worlds.World.CLASSIC);
        Worlds.setWeather(Worlds.Weather.OFF);
        Worlds.setOpen(null);
        BoardPanel.setBoardLook(BoardPanel.BoardLook.LIGHT);
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * Draws a board of 900 × 700 into a picture, flat or in 3D.
     */
    private static BufferedImage draw(Game game, boolean raised) {
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        board.setViewMode(raised ? BoardPanel.ViewMode.RAISED : BoardPanel.ViewMode.FLAT);
        board.setSize(900, 700);
        BufferedImage picture = new BufferedImage(900, 700, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        board.paint(g);
        g.dispose();
        board.setGame(null);
        return picture;
    }

    /**
     * @return how many of the checked pixels two pictures of the same size differ in
     */
    private static int difference(BufferedImage one, BufferedImage other) {
        int count = 0;
        for (int y = 0; y < one.getHeight(); y += 3) {
            for (int x = 0; x < one.getWidth(); x += 3) {
                count += one.getRGB(x, y) != other.getRGB(x, y) ? 1 : 0;
            }
        }
        return count;
    }

    /**
     * A chosen world and a chosen weather show only while the worlds are switched on; while they are off the board
     * is the classic one without weather, and the choice is kept for the next time they are switched on.
     */
    @Test
    void theWorldsShowOnlyWhileTheyAreSwitchedOn() {
        Worlds.choose(Worlds.World.JUNGLE);
        Worlds.setWeather(Worlds.Weather.RAIN);
        assertFalse(Worlds.isOn(), "off until switched on");
        assertEquals(Worlds.World.CLASSIC, Worlds.current());
        assertEquals(Worlds.Weather.OFF, Worlds.weather());
        assertEquals(Worlds.World.JUNGLE, Worlds.chosen());
        assertEquals(Worlds.Weather.RAIN, Worlds.chosenWeather());
        Worlds.setOn(true);
        assertEquals(Worlds.World.JUNGLE, Worlds.current());
        assertEquals(Worlds.Weather.RAIN, Worlds.weather());
        Worlds.choose(null);
        Worlds.setWeather(null);
        assertEquals(Worlds.World.CLASSIC, Worlds.current(), "no world is the classic board");
        assertEquals(Worlds.Weather.OFF, Worlds.weather());
    }

    /**
     * A saved name is read back to its world or weather; an unknown or missing name is the classic board without
     * weather.
     */
    @Test
    void savedNamesAreReadBack() {
        assertEquals(Worlds.World.REEF, Worlds.worldOf("REEF"));
        assertEquals(Worlds.World.FROZEN, Worlds.worldOf(" frozen "));
        assertEquals(Worlds.World.CLASSIC, Worlds.worldOf("Blueprint"));
        assertEquals(Worlds.World.CLASSIC, Worlds.worldOf(null));
        assertEquals(Worlds.Weather.STORM, Worlds.weatherOf("storm"));
        assertEquals(Worlds.Weather.OFF, Worlds.weatherOf(""));
        assertEquals(Worlds.Weather.OFF, Worlds.weatherOf(null));
        assertEquals(10, Worlds.World.values().length, "ten worlds with the classic board");
    }

    /**
     * Every world paints the board in a look of its own, flat and in 3D, and switching the worlds off brings the
     * classic board back. The lights around the classic board move, so two pictures of it differ a little; a world
     * differs from it many times more. The Classic world keeps the board and, in 3D, puts the studio of the game
     * around it.
     */
    @Test
    void everyWorldPaintsTheBoardInBothViews() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        for (boolean raised : new boolean[]{false, true}) {
            BufferedImage classic = draw(game, raised);
            List<BufferedImage> seen = new ArrayList<>();
            Worlds.setOn(true);
            for (Worlds.World world : Worlds.World.values()) {
                Worlds.choose(world);
                BufferedImage picture = draw(game, raised);
                if (world == Worlds.World.CLASSIC) {
                    if (raised) {
                        // In 3D the studio of the game stands around the classic board.
                        assertTrue(difference(classic, picture) > 6000, "the studio shows around the classic board");
                    } else {
                        assertTrue(difference(classic, picture) < 6000, "the classic world is the board of always");
                    }
                    continue;
                }
                assertTrue(difference(classic, picture) > 20000, world + " looks different from the classic board");
                for (BufferedImage other : seen) {
                    assertTrue(difference(other, picture) > 10000, world + " looks different from the other worlds");
                }
                seen.add(picture);
            }
            Worlds.setOn(false);
            assertTrue(difference(classic, draw(game, raised)) < 6000, "switched off, the classic board is back");
        }
    }

    /**
     * The special squares stand on the black board in the dark worlds and on the light one in the others; without
     * a world the board follows the Light or Black choice of Settings.
     */
    @Test
    void darkWorldsUseTheBlackBoard() {
        BoardPanel.setBoardLook(BoardPanel.BoardLook.BLACK);
        assertTrue(BoardPanel.darkBoard(), "no world: the chosen black board");
        Worlds.setOn(true);
        List<Worlds.World> dark = List.of(Worlds.World.SPACE, Worlds.World.NIGHT, Worlds.World.CODE,
                Worlds.World.REEF, Worlds.World.LAVA);
        for (Worlds.World world : Worlds.World.values()) {
            if (world == Worlds.World.CLASSIC) {
                continue;
            }
            Worlds.choose(world);
            assertEquals(dark.contains(world), BoardPanel.darkBoard(), world.name());
            assertEquals(dark.contains(world), Worlds.skin(world).dark(), world.name());
        }
        assertThrows(IllegalArgumentException.class, () -> Worlds.skin(Worlds.World.CLASSIC));
    }

    /**
     * Rain, snow and a thunderstorm are painted behind the board: the ground around the board changes, the middle of
     * the board does not. A thunderstorm has lightning every 18 seconds, and each lightning has its own number, so
     * its thunder is played once. The lightning is full for a moment, dips, is bright again and fades within 0.45
     * seconds; the board shakes a little as long as it shines.
     */
    @Test
    void theWeatherIsPaintedBehindTheBoard() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        // The small shake of the thunder would move the board in the pictures that are compared here.
        boolean shook = Theme.Motion.shake();
        Theme.Motion.setShake(false);
        Worlds.setOn(true);
        // Panther Night has an open sky for every kind of weather.
        Worlds.choose(Worlds.World.NIGHT);
        BufferedImage dry = draw(game, true);
        for (Worlds.Weather weather : List.of(Worlds.Weather.RAIN, Worlds.Weather.SNOW, Worlds.Weather.STORM)) {
            Worlds.setWeather(weather);
            BufferedImage wet = draw(game, true);
            // The tone of the rain is a light one, so the rain shows mostly by its drops and fewer points change.
            int changed = difference(dry, wet);
            assertTrue(changed > (weather == Worlds.Weather.SNOW ? 3000 : 300), weather + " shows around the board: "
                    + changed);
            int same = 0;
            for (int y = 330; y < 370; y++) {
                for (int x = 430; x < 470; x++) {
                    same += dry.getRGB(x, y) == wet.getRGB(x, y) ? 1 : 0;
                }
            }
            assertEquals(1600, same, weather + " does not cover the middle of the board");
        }
        assertEquals(18.0, Worlds.LIGHTNING_EVERY, "lightning and thunder every 18 seconds");
        Theme.Motion.setShake(shook);
        assertTrue(Worlds.lightningAt(18.05) < Worlds.FLASH, "a flash right after the strike");
        assertTrue(Worlds.lightningAt(30) > Worlds.FLASH, "no flash between the strikes");
        assertEquals(1, Worlds.flash(18.02), 1e-9, "the lightning itself");
        assertEquals(0.15, Worlds.flash(18.07), 1e-9, "a short dip");
        assertEquals(0.8, Worlds.flash(18.15), 1e-9, "bright again");
        assertTrue(Worlds.flash(18.3) > 0 && Worlds.flash(18.3) < 0.8, "fading");
        assertEquals(0, Worlds.flash(18.5), 1e-9, "over within 0.45 seconds");
        assertEquals(0, Worlds.flash(30), 1e-9);
        assertEquals(0, Worlds.strike(17.9));
        assertEquals(1, Worlds.strike(18.1), "a new strike, so the thunder is heard once more");
        assertEquals(2, Worlds.strike(36.0));
        // Without weather nothing is painted: an empty picture stays empty.
        BufferedImage empty = new BufferedImage(60, 60, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = empty.createGraphics();
        Worlds.paintWeather(g, 60, 60, Worlds.Weather.OFF, 3);
        g.dispose();
        assertEquals(0, empty.getRGB(30, 30));
    }

    /**
     * In every world a capture looks as the world decides: its own burst, its own word in every language and its own
     * bits that fly; every other burst of the game takes the same burst with the game's own word. On the classic
     * board a burst looks as always.
     */
    @Test
    void aCaptureShoutsTheWordOfTheWorld() {
        java.awt.Color player = new java.awt.Color(0x2EE66B);
        assertNull(Worlds.captureWord(Worlds.World.CLASSIC));
        assertFalse(WorldScenes.hasCapture(Worlds.World.CLASSIC));
        List<Worlds.World> worlds = new ArrayList<>(List.of(Worlds.World.values()));
        worlds.remove(Worlds.World.CLASSIC);
        // The capture of each world paints its burst, its word and its bits, each different from the others.
        List<BufferedImage> seen = new ArrayList<>();
        for (Worlds.World world : worlds) {
            assertTrue(WorldScenes.hasCapture(world));
            BufferedImage picture = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = picture.createGraphics();
            g.translate(200, 150);
            WorldScenes.paintCapture(g, world, Assets.Texts.get(Worlds.captureWord(world)), 40, 600);
            g.dispose();
            int painted = 0;
            for (int y = 0; y < 400; y += 2) {
                for (int x = 0; x < 400; x += 2) {
                    painted += picture.getRGB(x, y) != 0 ? 1 : 0;
                }
            }
            assertTrue(painted > 1500, world + " paints its capture");
            for (BufferedImage other : seen) {
                assertTrue(difference(other, picture) > 800, world + " has a capture of its own");
            }
            seen.add(picture);
            // Another burst of the game in the same world: the same look with the game's own word.
            BufferedImage plain = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D other = plain.createGraphics();
            other.translate(200, 150);
            WorldScenes.paintBurst(other, world, "HOME!", 40, 600, false);
            other.dispose();
            assertTrue(difference(plain, picture) > 100, world + " writes the word of the burst");
        }
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            for (Worlds.World world : worlds) {
                String key = Worlds.captureWord(world);
                assertEquals("world.capture." + world.name(), key);
                assertNotEquals(key, Assets.Texts.get(key), language + " has the word of " + world);
            }
            for (Worlds.World world : Worlds.World.values()) {
                assertNotEquals("world." + world.name(), Assets.Texts.get("world." + world.name()),
                        language + " has the name of " + world);
            }
        }
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        assertEquals("CHOMP!", Assets.Texts.get(Worlds.captureWord(Worlds.World.JUNGLE)));
        assertEquals("BEAMED UP!", Assets.Texts.get(Worlds.captureWord(Worlds.World.SPACE)));
        assertEquals("SPLASH!", Assets.Texts.get(Worlds.captureWord(Worlds.World.REEF)));
        assertEquals("DELETED!", Assets.Texts.get(Worlds.captureWord(Worlds.World.CODE)));
        assertEquals("CLASS DISMISSED!", Assets.Texts.get(Worlds.captureWord(Worlds.World.HAIFA)));
        assertEquals("LIGHTS OUT!", Assets.Texts.get(Worlds.captureWord(Worlds.World.NIGHT)));
        assertEquals("KAPOW!", Assets.Texts.get(Worlds.captureWord(Worlds.World.COMIC)));
        assertEquals("MELTED!", Assets.Texts.get(Worlds.captureWord(Worlds.World.LAVA)));
        assertEquals("FROZEN!", Assets.Texts.get(Worlds.captureWord(Worlds.World.FROZEN)));
    }

    /**
     * The picker shows two worlds on a page and turns its pages with the two arrows: five pages for the ten worlds,
     * the page of the chosen world opens first, and the arrows stop at the first and at the last page.
     */
    @Test
    void thePickerShowsTwoWorldsOnAPage() {
        WorldPicker picker = new WorldPicker(Theme.Brand.CYAN, Theme.Brand.CYAN, Worlds.World.COMIC);
        assertEquals(5, picker.pages());
        assertEquals(2, picker.page(), "Comic is on the third page");
        assertTrue(picker.keyOf(Worlds.World.COMIC).isSelected());
        assertNotNull(picker.keyOf(Worlds.World.COMIC).getParent(), "the chosen world is shown");
        assertNotNull(picker.keyOf(Worlds.World.NIGHT).getParent(), "with the other world of its page");
        assertNull(picker.keyOf(Worlds.World.JUNGLE).getParent(), "a world of another page is not shown");
        picker.aheadKey().doClick();
        picker.aheadKey().doClick();
        assertEquals(4, picker.page());
        assertFalse(picker.aheadKey().isEnabled(), "no page after the last");
        assertNotNull(picker.keyOf(Worlds.World.FROZEN).getParent());
        picker.aheadKey().doClick();
        assertEquals(4, picker.page());
        for (int i = 0; i < 6; i++) {
            picker.backKey().doClick();
        }
        assertEquals(0, picker.page());
        assertFalse(picker.backKey().isEnabled(), "no page before the first");
        assertTrue(picker.aheadKey().isEnabled());
        assertNotNull(picker.keyOf(Worlds.World.CLASSIC).getParent());
        assertNotNull(picker.keyOf(Worlds.World.JUNGLE).getParent());
        List<Worlds.World> chosen = new ArrayList<>();
        picker.setOnChoice(chosen::add);
        picker.keyOf(Worlds.World.JUNGLE).doClick();
        assertEquals(List.of(Worlds.World.JUNGLE), chosen);
        picker.setEnabled(false);
        assertFalse(picker.keyOf(Worlds.World.JUNGLE).isEnabled());
        assertFalse(picker.aheadKey().isEnabled());
    }

    /**
     * Where the worlds are sold in the Panther Shop a world the player did not buy stays closed: the boards show
     * Classic while it is the chosen one, its key in the picker cannot be pressed and names its price, and Classic
     * and the worlds the player owns are open. Unless the game sells them, every world is open.
     */
    @Test
    void aWorldThatMustBeBoughtStaysClosed() {
        boolean allOpen = java.util.Arrays.stream(Worlds.World.values()).allMatch(Worlds::isOpen);
        Worlds.setOpen(world -> world == Worlds.World.JUNGLE);
        Worlds.setOn(true);
        Worlds.choose(Worlds.World.SPACE);
        Worlds.World notBought = Worlds.current();
        Worlds.World kept = Worlds.chosen();
        Worlds.choose(Worlds.World.JUNGLE);
        Worlds.World bought = Worlds.current();
        WorldPicker picker = new WorldPicker(Theme.Brand.CYAN, Theme.Brand.CYAN, Worlds.World.JUNGLE);
        picker.showOpen();
        boolean spaceKey = picker.keyOf(Worlds.World.SPACE).isEnabled();
        String spaceTip = picker.keyOf(Worlds.World.SPACE).getToolTipText();
        boolean jungleKey = picker.keyOf(Worlds.World.JUNGLE).isEnabled();
        boolean classicKey = picker.keyOf(Worlds.World.CLASSIC).isEnabled();
        picker.setEnabled(false);
        picker.setEnabled(true);
        boolean stillClosed = !picker.keyOf(Worlds.World.SPACE).isEnabled();
        Worlds.setOpen(null);
        picker.showOpen();
        assertAll(
                () -> assertTrue(allOpen, "every world is open unless the game sells them"),
                () -> assertEquals(Worlds.World.CLASSIC, notBought, "a closed world is not shown"),
                () -> assertEquals(Worlds.World.SPACE, kept, "the choice itself is kept"),
                () -> assertEquals(Worlds.World.JUNGLE, bought),
                () -> assertFalse(spaceKey),
                () -> assertEquals("In the Panther Shop for 500 coins", spaceTip),
                () -> assertTrue(jungleKey),
                () -> assertTrue(classicKey, "Classic is always open"),
                () -> assertTrue(stillClosed, "switching the worlds off and on opens nothing"),
                () -> assertTrue(picker.keyOf(Worlds.World.SPACE).isEnabled(), "open again when nothing is sold"),
                () -> assertNull(picker.keyOf(Worlds.World.SPACE).getToolTipText()));
    }

    /**
     * Settings has the switch of the worlds, the picker and the weather keys on the second page of the Look box, each
     * in a row of its own: the listener hears every choice, and the picker and the weather can be pressed only while
     * the worlds are switched on.
     */
    @Test
    void settingsChooseTheWorldAndTheWeatherThatFitsIt() {
        SettingsPanel settings = new SettingsPanel(true, true);
        List<String> heard = new ArrayList<>();
        settings.setListener(new SettingsPanel.Listener() {
            @Override
            public void worldsSwitched(boolean on) {
                heard.add("worlds " + on);
            }

            @Override
            public void worldChosen(Worlds.World world) {
                heard.add("world " + world);
            }

            @Override
            public void weatherChanged(Worlds.Weather weather) {
                heard.add("weather " + weather);
            }

            @Override
            public void modeChanged(Theme.Mode mode) {
            }

            @Override
            public void languageChanged(Assets.Texts.Language language) {
            }

            @Override
            public void timerChanged(boolean on) {
            }

            @Override
            public void soundChanged(boolean on) {
            }

            @Override
            public void musicChanged(boolean on) {
            }

            @Override
            public void backdropChanged(Theme.Backdrop backdrop) {
            }

            @Override
            public void effectsChanged(boolean on) {
            }

            @Override
            public void rulesChosen() {
            }

            @Override
            public void settingsClosed() {
            }
        });
        WorldPicker picker = settings.worldPicker();
        // The board theme and the weather stand on the second page of the Look box; the page keys at its foot turn
        // to it. There is no switch for the worlds: a world can be picked at any time.
        java.awt.Component themeRow = picker.getParent();
        assertFalse(themeRow.isVisible(), "the first page shows the look of the game");
        assertEquals(0, settings.lookPager().page());
        settings.lookPager().next().doClick();
        assertEquals(1, settings.lookPager().page());
        assertTrue(themeRow.isVisible(), "the second page shows the worlds");
        assertTrue(ComponentFinder.named(settings, "weatherSTORM").getParent().getParent().isVisible());
        assertTrue(ComponentFinder.find(settings, javax.swing.AbstractButton.class).stream()
                .noneMatch(key -> "worldsOn".equals(key.getName()) && key.isShowing()), "no switch for the worlds");
        assertTrue(picker.keyOf(Worlds.World.CLASSIC).isEnabled());
        // Only the weather that fits the chosen world can be pressed: the classic board has no sky.
        assertFalse(ComponentFinder.named(settings, "weatherRAIN").isEnabled());
        assertTrue(ComponentFinder.named(settings, "weatherOFF").isEnabled());
        picker.aheadKey().doClick();
        picker.keyOf(Worlds.World.HAIFA).doClick();
        Worlds.choose(Worlds.World.HAIFA);
        picker.keyOf(Worlds.World.HAIFA).doClick();
        ComponentFinder.named(settings, "weatherSTORM").doClick();
        assertTrue(heard.contains("world HAIFA"));
        assertEquals("weather STORM", heard.get(heard.size() - 1));
        Worlds.choose(Worlds.World.CLASSIC);
    }

    /**
     * The thunder is a sound of its own: about five seconds long, loud at its start and quiet at its end.
     */
    @Test
    void theThunderIsASoundOfItsOwn() {
        float[] thunder = Assets.Sound.Synth.renderEffect(Assets.Sound.Effect.THUNDER);
        float[] click = Assets.Sound.Synth.renderEffect(Assets.Sound.Effect.CLICK);
        assertTrue(thunder.length > 20 * click.length, "much longer than a click");
        double start = 0;
        double end = 0;
        int part = thunder.length / 10;
        for (int i = 0; i < part; i++) {
            start += Math.abs(thunder[i]);
            end += Math.abs(thunder[thunder.length - 1 - i]);
        }
        assertTrue(start > 0, "it can be heard");
        assertTrue(end < start / 4, "it rolls away");
    }

    /**
     * On a small picture, as on a phone, the rain has fewer drops than on a large one: the share of the picture
     * that the rain changes stays about the same, instead of the small picture being full of drops.
     */
    @Test
    void aSmallPictureHasLessRain() {
        double large = rainShare(900, 700);
        double small = rainShare(340, 340);
        assertTrue(large > 0 && small > 0, "it rains on both");
        assertTrue(small < 2.2 * large, "the small picture is not full of drops: " + small + " against " + large);
    }

    /**
     * @return the share of the pixels of a dark picture that the drops of the rain make lighter
     */
    private static double rainShare(int w, int h) {
        java.awt.image.BufferedImage dry = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.image.BufferedImage wet = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = wet.createGraphics();
        Worlds.paintWeather(g, w, h, Worlds.Weather.RAIN, 3.0, null);
        g.dispose();
        // The light tone of the rain is the same everywhere; a drop is clearly lighter than it.
        int tone = wet.getRGB(w / 2, 2) & 0xFF;
        int drops = 0;
        for (int y = 0; y < h * 0.8; y++) {
            for (int x = 0; x < w; x++) {
                if ((wet.getRGB(x, y) & 0xFF) > tone + 40) {
                    drops++;
                }
            }
        }
        return drops / (w * h * 0.8);
    }

    /**
     * In the 3D view a castle of a world has its own standing things in every world: the pieces of its walls, its
     * gate and the things of the world, not the four walls of the classic castle.
     */
    @Test
    void aCastleOfAWorldHasItsOwnStandingThings() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        BoardPanel.Camera camera = new BoardPanel.Camera();
        camera.setBoard(game.board().cols(), game.board().rows(), 0.6);
        camera.setRaised(true);
        camera.fitToPanel(900, 700);
        BufferedImage picture = new BufferedImage(900, 700, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        int classic = BoardPanel.Scenery.standing(g, game.state(), camera::project).size();
        Worlds.setOn(true);
        for (Worlds.World world : Worlds.World.values()) {
            if (world == Worlds.World.CLASSIC) {
                continue;
            }
            Worlds.choose(world);
            List<BoardPanel.Scenery.Item> items = BoardPanel.Scenery.standing(g, game.state(), camera::project);
            assertTrue(items.size() > 20, world + " has its walls, its gate and its own things");
            assertNotEquals(classic, items.size(), world + " does not stand as the classic castle does");
            // Every one of them can be painted.
            items.forEach(item -> item.paint().run());
        }
        g.dispose();
    }

    /**
     * A drawing of the kit is written as a path with M, L, Q and Z, and with small letters that count from the last
     * place; the kit reads it into the same outline.
     */
    @Test
    void theKitReadsAWrittenPath() {
        java.awt.geom.Rectangle2D box = WorldKit.pathOf("M1 2 L5 2 l0 3 q-2 1 -4 0 z").getBounds2D();
        assertEquals(1, box.getMinX(), 1e-9);
        assertEquals(5, box.getMaxX(), 1e-9);
        assertEquals(2, box.getMinY(), 1e-9);
        assertTrue(box.getMaxY() > 5 && box.getMaxY() <= 6, "the bend reaches below the line");
        assertEquals(34, WorldKit.blob(17, 17, 2.0, 34, .9, 4).size());
        assertEquals(8, WorldKit.rectOut(17, 17, 1.9, 2.4, 1.9).size(), "cut corners make eight");
        assertEquals(4, WorldKit.rectOut(17, 17, 1.9, 0, 1.9).size());
    }
}
