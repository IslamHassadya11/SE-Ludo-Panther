package view;

import model.PlayerAccounts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of small parts several screens share: the red problem box of the forms, the Filter key of the shop and of
 * the page of the players, the order of the players, a report saved as a picture, an empty report, the weather on
 * the board, the picture of who is at the computer, a window that starts over, and New Game keeping its choices.
 */
class FormsFiltersAndPicturesTest {

    @TempDir
    Path folder;

    /**
     * A text in the red of errors is a problem and stands in its box; any other text is a plain line.
     */
    @Test
    void theProblemBoxShowsOnlyAProblemInItsBox() throws Exception {
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            Decor.ProblemBox box = new Decor.ProblemBox(" ", Theme.Fonts.BASE, Theme.text(), 300);
            seen.add(box.showsProblem());
            box.setForeground(Theme.error());
            box.setText("Login failed: wrong username or password.");
            seen.add(box.showsProblem());
            seen.add(box.getText());
            box.setForeground(Theme.textMuted());
            box.setText("Checking");
            seen.add(box.showsProblem());
            box.setForeground(Theme.error());
            box.setText(" ");
            seen.add(box.showsProblem());
        });
        assertEquals(List.of(false, true, "Login failed: wrong username or password.", false, false), seen);
    }

    /**
     * The Filter key tells the part that was pressed which choice it was, and marks the choice of every part.
     */
    @Test
    void theFilterKeyTellsTheChoiceAndMarksIt() throws Exception {
        int[] chosen = {0, 1};
        List<Integer> marks = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            FilterKey key = new FilterKey("Filter", "testFilter", List.of(
                    new FilterKey.Part("Show", List.of("s0", "s1", "s2"), List.of("All", "Some", "None"),
                            () -> chosen[0], place -> chosen[0] = place),
                    new FilterKey.Part("Order", List.of("o0", "o1"), List.of("Up", "Down"),
                            () -> chosen[1], place -> chosen[1] = place)));
            key.mark();
            marks.add(key.marked(0));
            marks.add(key.marked(1));
            key.pick(0, 2);
            key.pick(1, 0);
            marks.add(key.marked(0));
            marks.add(key.marked(1));
        });
        assertAll(
                () -> assertEquals(List.of(0, 1, 2, 0), marks),
                () -> assertEquals(2, chosen[0]),
                () -> assertEquals(0, chosen[1]));
    }

    private static PlayersPanel.Row player(String name, int level, int games, int reports) {
        return new PlayersPanel.Row(name, 0x2EE66B, level, games, 0, 0, "01/01/2026", PlayerAccounts.Presence.OFFLINE,
                reports, 0, -1);
    }

    private static List<String> opened(PlayersPanel panel) {
        List<String> names = new ArrayList<>();
        for (AbstractButton key : ComponentFinder.find(panel, AbstractButton.class)) {
            if (key.getName() != null && key.getName().startsWith("playerOpen")) {
                names.add(key.getName().substring("playerOpen".length()));
            }
        }
        return names;
    }

    /**
     * The page of the players lists them by name, and in the order chosen in the Filter key: the highest level,
     * the most games or the most reports first; a choice of what to show in the list presses the chip of it.
     */
    @Test
    void thePlayersAreListedInTheOrderOfTheFilter() throws Exception {
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
            PlayersPanel panel = new PlayersPanel();
            panel.show(List.of(player("Dana", 2, 9, 0), player("Omar", 7, 1, 3), player("Zed", 4, 5, 1)));
            seen.add(opened(panel));
            panel.orderKey().pick(0, 1);
            seen.add(opened(panel));
            panel.orderKey().pick(0, 2);
            seen.add(opened(panel));
            panel.orderKey().pick(0, 3);
            seen.add(opened(panel));
            panel.filterKey().pick(0, 2);
            seen.add(opened(panel));
            seen.add(((AbstractButton) ComponentFinder.named(panel, "playersREPORTED")).isSelected());
        });
        assertEquals(List.of(List.of("Dana", "Omar", "Zed"), List.of("Omar", "Zed", "Dana"),
                List.of("Dana", "Zed", "Omar"), List.of("Omar", "Zed", "Dana"), List.of("Omar", "Zed"), true), seen);
    }

    /**
     * A report saved as a picture is one picture file with its pages one under the other.
     */
    @Test
    void aReportSavedAsAPictureHoldsItsPagesOneUnderTheOther() throws Exception {
        BufferedImage first = new BufferedImage(200, 120, BufferedImage.TYPE_INT_RGB);
        BufferedImage second = new BufferedImage(160, 80, BufferedImage.TYPE_INT_RGB);
        Path file = folder.resolve("report.png");
        String said = ReportParts.writePicture(file, List.of(first, second));
        BufferedImage read = ImageIO.read(file.toFile());
        String none = ReportParts.writePicture(folder.resolve("empty.png"), List.of());
        assertAll(
                () -> assertEquals(Assets.Texts.get("report.saved", file.getFileName()), said),
                () -> assertEquals(200, read.getWidth()),
                () -> assertEquals(200, read.getHeight()),
                () -> assertEquals(Assets.Texts.get("report.saveFailed"), none),
                () -> assertFalse(Files.exists(folder.resolve("empty.png"))));
    }

    /**
     * An empty report is not sent out at all: nothing is asked of the export and no line is noted.
     */
    @Test
    void anEmptyReportIsNotSentOut() throws Exception {
        List<String> happened = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            JPanel owner = new JPanel();
            ReportParts.exportWithMessage(owner, true, () -> {
                happened.add("exported");
                return Optional.of("saved");
            }, happened::add);
            ReportParts.exportWithMessage(owner, false, () -> {
                happened.add("exported");
                return Optional.of("saved");
            }, happened::add);
        });
        assertEquals(List.of("exported", "saved"), happened);
    }

    private static int painted(BufferedImage picture) {
        int count = 0;
        for (int y = 0; y < picture.getHeight(); y++) {
            for (int x = 0; x < picture.getWidth(); x++) {
                if ((picture.getRGB(x, y) >>> 24) != 0) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Rain, snow and a storm are drawn over the flat board; no weather draws nothing.
     */
    @Test
    void theWeatherIsDrawnOnTheBoard() throws Exception {
        List<Integer> drawn = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (Worlds.Weather weather : List.of(Worlds.Weather.OFF, Worlds.Weather.RAIN, Worlds.Weather.SNOW,
                    Worlds.Weather.STORM)) {
                BufferedImage picture = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = picture.createGraphics();
                Worlds.paintWeatherOnBoard(g2, new Rectangle2D.Double(20, 20, 260, 260), weather, 3.5);
                g2.dispose();
                drawn.add(painted(picture));
            }
        });
        assertAll(
                () -> assertEquals(0, drawn.get(0), "no weather, nothing on the board"),
                () -> assertTrue(drawn.get(1) > 0, "rain"),
                () -> assertTrue(drawn.get(2) > 0, "snow"),
                () -> assertTrue(drawn.get(3) > 0, "storm"));
    }

    /**
     * The picture of who is at the computer is drawn for a guest and for the admin, and not for nobody.
     */
    @Test
    void thePictureOfWhoIsHereIsDrawnForAGuestAndTheAdmin() throws Exception {
        List<Integer> drawn = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (SessionBadge.Who who : List.of(SessionBadge.Who.NOBODY, SessionBadge.Who.GUEST,
                    SessionBadge.Who.ADMIN)) {
                BufferedImage picture = new BufferedImage(80, 80, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = picture.createGraphics();
                SessionBadge.paint(g2, who, null, 40, 40, 60);
                g2.dispose();
                drawn.add(painted(picture));
            }
        });
        assertAll(
                () -> assertEquals(0, drawn.get(0)),
                () -> assertTrue(drawn.get(1) > 500),
                () -> assertTrue(drawn.get(2) > 500));
    }

    /**
     * New Game on a new screen (after the language or the look changed) takes the names that were typed before.
     */
    @Test
    void newGameKeepsItsNamesOnANewScreen() throws Exception {
        List<String> names = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            SetupPanel before = new SetupPanel();
            List<JTextComponent> fields = ComponentFinder.find(before, JTextComponent.class);
            fields.get(0).setText("Dana");
            fields.get(1).setText("Omar");
            SetupPanel after = new SetupPanel();
            after.takeChoicesOf(before);
            List<JTextComponent> now = ComponentFinder.find(after, JTextComponent.class);
            names.add(now.get(0).getText());
            names.add(now.get(1).getText());
        });
        assertEquals(List.of("Dana", "Omar"), names);
    }

    /**
     * A game screen that shows no match has no game actions for a phone and no picture of the board.
     */
    @Test
    void aGameScreenWithoutAMatchHasNothingForAPhone() throws Exception {
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            GamePanel panel = new GamePanel();
            seen.add(panel.recentActions(8).size());
            seen.add(panel.boardPicture(400) == null);
        });
        assertEquals(List.of(0, true), seen);
    }
}
