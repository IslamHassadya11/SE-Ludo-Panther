package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the helper panther in the corner of every screen, of the bars of the LOOK box of Settings that stand in
 * the middle between two settings, of the heading of a round in the Detailed game actions window, of the name in the
 * badge of the corner, and of the number typed in the coins window of the admin.
 */
class HelperKeyAndTidyLooksTest {

    private MainFrame frame;

    @AfterEach
    void closeTheWindow() throws Exception {
        if (frame != null) {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    private static <T> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component each : root.getComponents()) {
            if (type.isInstance(each)) {
                found.add(type.cast(each));
            }
            if (each instanceof Container inner) {
                found.addAll(all(inner, type));
            }
        }
        return found;
    }

    private HelperKey helperOf(MainFrame window) {
        List<HelperKey> keys = all(window.getLayeredPane(), HelperKey.class);
        assertEquals(1, keys.size(), "one helper panther in the corner of the window");
        return keys.get(0);
    }

    @Test
    void theHelperPantherStandsInTheCornerOfAScreenAndTellsWhenItIsPressed() throws Exception {
        AtomicInteger pressed = new AtomicInteger();
        SwingUtilities.invokeAndWait(() -> {
            frame = new MainFrame();
            frame.addScreen("PLAIN", new JPanel());
            frame.setOnHelper(pressed::incrementAndGet);
            frame.showScreen("PLAIN", false);
            frame.setVisible(true);
        });
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = helperOf(frame);
            assertTrue(key.isVisible());
            assertEquals("helpKey", key.getName());
            // It stands in the top corner, on the inner side of the gear.
            Widgets.GearButton gear = all(frame.getLayeredPane(), Widgets.GearButton.class).get(0);
            assertTrue(key.getX() + key.getWidth() <= gear.getX(), "the helper panther stands before the gear");
            assertTrue(Math.abs(key.getY() + key.getHeight() / 2 - gear.getY() - gear.getHeight() / 2) <= 2);
            key.doClick();
            // A new handler takes the place of the old one.
            frame.setOnHelper(() -> pressed.addAndGet(10));
            key.doClick();
        });
        assertEquals(11, pressed.get());
    }

    @Test
    void theHelperPantherStepsAsideFromAKeyOfTheScreenAndCoversNothing() throws Exception {
        JButton own = new JButton("Statistics");
        SwingUtilities.invokeAndWait(() -> {
            frame = new MainFrame();
            // A screen that gets a key of its own right where the helper panther would stand.
            JPanel screen = new JPanel(null);
            frame.addScreen("KEYS", screen);
            frame.showScreen("KEYS", false);
            frame.setVisible(true);
        });
        // The window has its size and its corner now.
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = helperOf(frame);
            Container screen = (Container) frame.getContentPane().getComponent(0);
            own.setBounds(key.getX() - 60, key.getY(), 90, key.getHeight());
            screen.add(own);
            frame.showScreen("KEYS", false);
        });
        // The window places its corner once more after the screen has its places.
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = helperOf(frame);
            Rectangle taken = SwingUtilities.convertRectangle(own.getParent(), own.getBounds(), frame.getLayeredPane());
            assertFalse(key.getBounds().intersects(taken), "the helper panther does not cover the key of the screen");
            assertTrue(key.getX() + key.getWidth() <= taken.x, "it stepped to the inner side of that key");
        });
    }

    @Test
    void theHelperPantherCarriesAnAskMeTagAndIsAsWideAsWhatItShows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = new HelperKey(44);
            assertTrue(key.isTagShown(), "the tag is shown unless it has no room");
            assertTrue(key.tagRoom() > 20, "the tag has room for its words");
            assertEquals(new Dimension(44 + key.tagRoom(), 44), key.getPreferredSize());
            key.setTagShown(false);
            assertEquals(new Dimension(44, 44), key.getPreferredSize());
        });
    }

    @Test
    void whereTheTagHasNoRoomTheHelperPantherStandsWithoutItAndCoversNothing() throws Exception {
        JButton own = new JButton("A long row of the screen");
        SwingUtilities.invokeAndWait(() -> {
            frame = new MainFrame();
            JPanel screen = new JPanel(null);
            frame.addScreen("FULL", screen);
            frame.showScreen("FULL", false);
            frame.setVisible(true);
        });
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = helperOf(frame);
            assertTrue(key.isTagShown(), "on a free row the tag is shown");
            Container screen = (Container) frame.getContentPane().getComponent(0);
            // A part of the screen that takes the whole row up to where the picture of the helper panther stands.
            Rectangle at = SwingUtilities.convertRectangle(key.getParent(), key.getBounds(), screen);
            int picture = at.x + at.width - 44;
            own.setBounds(10, at.y, picture - 14 - 10, at.height);
            screen.add(own);
            frame.showScreen("FULL", false);
        });
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> {
            HelperKey key = helperOf(frame);
            Rectangle taken = SwingUtilities.convertRectangle(own.getParent(), own.getBounds(), frame.getLayeredPane());
            assertFalse(key.isTagShown(), "the tag gives its room up");
            assertEquals(44, key.getWidth());
            assertFalse(key.getBounds().intersects(taken), "the helper panther does not cover the row of the screen");
        });
    }

    @Test
    void theSettingsScreenHidesTheGearAndKeepsTheHelperPantherInTheCorner() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame = new MainFrame();
            frame.addScreen("PLAIN", new JPanel());
            frame.showScreen("PLAIN", false);
            frame.setVisible(true);
            int before = helperOf(frame).getX();
            frame.setCornerButtonsVisible(false);
            HelperKey key = helperOf(frame);
            assertTrue(key.isVisible());
            assertTrue(key.getX() > before, "without the gear the helper panther stands in the corner itself");
        });
    }

    @Test
    void theBarsOfTheLookBoxStandInTheMiddleBetweenTwoSettings() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsPanel settings = new SettingsPanel(true, true);
            settings.setSize(1280, 720);
            validateAll(settings);
            String look = Assets.Texts.get("settings.groupLook");
            JPanel box = null;
            for (JPanel each : all(settings, JPanel.class)) {
                if (look.equals(each.getAccessibleContext().getAccessibleName())) {
                    box = each;
                }
            }
            assertNotNull(box, "the LOOK box");
            List<JPanel> items = new ArrayList<>();
            for (Component each : box.getComponents()) {
                if (each instanceof JPanel item && each.isVisible() && item.getLayout() instanceof GridBagLayout
                        && item.getComponentCount() > 0) {
                    items.add(item);
                }
            }
            assertTrue(items.size() >= 3, "the settings of the first page of the LOOK box");
            for (int i = 1; i < items.size(); i++) {
                JPanel above = items.get(i - 1);
                JPanel below = items.get(i);
                // The bar is drawn at the top of the lower setting; the words and keys of each stand in its middle.
                int bar = below.getY();
                int over = bar - (above.getY() + lowest(above));
                int under = below.getY() + highest(below) - bar;
                assertTrue(Math.abs(over - under) <= 3,
                        "the bar stands in the middle: " + over + " above it, " + under + " under it");
            }
        });
    }

    private static void validateAll(Container root) {
        root.doLayout();
        for (Component each : root.getComponents()) {
            if (each instanceof Container inner) {
                validateAll(inner);
            }
        }
    }

    private static int highest(Container item) {
        int top = Integer.MAX_VALUE;
        for (Component each : item.getComponents()) {
            if (each.isVisible()) {
                top = Math.min(top, each.getY());
            }
        }
        return top;
    }

    private static int lowest(Container item) {
        int bottom = 0;
        for (Component each : item.getComponents()) {
            if (each.isVisible()) {
                bottom = Math.max(bottom, each.getY() + each.getHeight());
            }
        }
        return bottom;
    }

    @Test
    void everyRoundOfTheGameActionsHasItsOwnHeading() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<ActionsWindow.Action> actions = List.of(
                    new ActionsWindow.Action(1, "ROLL", Color.BLUE, "Islam rolled 5.", Color.GREEN),
                    new ActionsWindow.Action(1, "MOVE", Color.BLUE, "Islam moved 5 squares.", Color.GREEN),
                    new ActionsWindow.Action(2, "ROLL", Color.BLUE, "Fahid rolled 3.", Color.BLUE));
            ActionsWindow.Lines lines = new ActionsWindow.Lines(actions);
            List<String> headings = new ArrayList<>();
            for (Component each : lines.getComponents()) {
                if (each.getClass().getSimpleName().equals("RoundHead")) {
                    headings.add(each.getAccessibleContext().getAccessibleName());
                    assertTrue(each.getPreferredSize().height >= 30, "the heading has room for its pill");
                }
            }
            // The newest round first, each round named once.
            assertEquals(List.of(Assets.Texts.get("game.round", 2), Assets.Texts.get("game.round", 1)), headings);
        });
    }

    @Test
    void theBadgeOfTheCornerCarriesTheNameBesideThePicture() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SessionBadge badge = new SessionBadge(44);
            // Nobody yet: the badge is the round picture alone, and shows nothing.
            assertEquals(new Dimension(44, 44), badge.getPreferredSize());
            badge.show(SessionBadge.Who.ADMIN, null);
            int admin = badge.getPreferredSize().width;
            assertTrue(admin > 44 + 20, "the name of the admin has room beside the picture");
            assertEquals(44, badge.getPreferredSize().height);
            assertEquals(Assets.Texts.get("badge.admin"), badge.getToolTipText());
            badge.show(SessionBadge.Who.GUEST, null);
            assertTrue(badge.getPreferredSize().width > 44 + 20, "a guest is named too");
            // It paints the pill, the name and the picture without a problem.
            badge.setSize(badge.getPreferredSize());
            java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(badge.getWidth(), 44,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = picture.createGraphics();
            badge.paint(g);
            g.dispose();
            assertNotEquals(0, picture.getRGB(badge.getWidth() - 24, 22) >>> 24, "the pill reaches behind the name");
        });
    }

    @Test
    void aTypedNumberOfCoinsIsReadWithOrWithoutItsCommas() {
        assertEquals(2500, CoinsWindow.typedNumber("2500").getAsInt());
        assertEquals(2500, CoinsWindow.typedNumber(" 2,500 ").getAsInt());
        assertEquals(12000, CoinsWindow.typedNumber("12.000").getAsInt());
        assertEquals(0, CoinsWindow.typedNumber("0").getAsInt());
        // More than a profile can be given counts as the most.
        assertEquals(CoinsWindow.MOST, CoinsWindow.typedNumber("5000000").getAsInt());
        assertEquals(CoinsWindow.MOST, CoinsWindow.typedNumber("999999999999").getAsInt());
        // What is no number is refused: the field then shows its red frame.
        assertTrue(CoinsWindow.typedNumber("").isEmpty());
        assertTrue(CoinsWindow.typedNumber(null).isEmpty());
        assertTrue(CoinsWindow.typedNumber("abc").isEmpty());
        assertTrue(CoinsWindow.typedNumber("-5").isEmpty());
        assertTrue(CoinsWindow.typedNumber("12a").isEmpty());
        assertTrue(CoinsWindow.typedNumber("9999999999999").isEmpty());
    }
}
