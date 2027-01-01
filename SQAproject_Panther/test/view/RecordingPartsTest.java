package view;

import model.Game;
import model.Tournament;
import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Container;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Small parts of the screens around recordings and tournaments: the size of a video, the size tag of a recording,
 * the tiles under the road of the tournament winner, and the direction of parts made after a screen opened.
 */
class RecordingPartsTest {

    /**
     * The pictures of a video are 480 high in normal quality and 720 high in high quality, as wide as the shape of
     * the window asks but never wider than 16 to 9, and both sides are even numbers.
     */
    @Test
    void thePicturesOfAVideoKeepTheShapeOfTheWindow() {
        Dimension wide = ScreenFilm.sizeFor(1366, 768, ScreenFilm.NORMAL);
        Dimension high = ScreenFilm.sizeFor(1366, 768, ScreenFilm.HIGH);
        Dimension narrow = ScreenFilm.sizeFor(1000, 1000, ScreenFilm.NORMAL);
        Dimension veryWide = ScreenFilm.sizeFor(3000, 800, ScreenFilm.HIGH);
        assertAll(
                () -> assertEquals(new Dimension(854, 480), wide),
                () -> assertEquals(new Dimension(1280, 720), high),
                () -> assertEquals(new Dimension(480, 480), narrow),
                () -> assertEquals(new Dimension(1280, 720), veryWide, "never wider than 16 to 9"),
                () -> assertEquals(wide, ScreenFilm.sizeFor(1366, 768), "normal quality is the usual one"),
                () -> assertEquals(0, wide.width % 2 + wide.height % 2 + high.width % 2 + high.height % 2));
    }

    /**
     * The size tag of a recording counts whole kilobytes under a megabyte and megabytes with one digit from there
     * on; its length is in seconds under a minute and in whole minutes from there on.
     */
    @Test
    void theSizeAndTheLengthOfARecordingInWords() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        assertAll(
                () -> assertEquals(Assets.Texts.get("recordings.sizeKb", 184L), RecordingsPanel.sizeOf(184_300)),
                () -> assertEquals(Assets.Texts.get("recordings.sizeKb", 1L), RecordingsPanel.sizeOf(12)),
                () -> assertEquals(Assets.Texts.get("recordings.sizeMb", "2.5"), RecordingsPanel.sizeOf(2_500_000)),
                () -> assertEquals(Assets.Texts.get("recordings.seconds", 45L), RecordingsPanel.lengthOf(45)),
                () -> assertEquals(Assets.Texts.get("gamelog.minutes", 8L), RecordingsPanel.lengthOf(8 * 60 + 10)));
    }

    /**
     * Under the road of the tournament winner stand four tiles: the players, the level, the games, and who quit.
     * When nobody quit the last tile says so in words.
     */
    @Test
    void theWinnerScreenShowsFourTilesOfFacts() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        List<Tournament.Entrant> entrants = new ArrayList<>();
        String[] names = {"Islam", "Fahid", "Rami", "Ghazal"};
        for (int i = 0; i < names.length; i++) {
            entrants.add(new Tournament.Entrant(names[i], 0x2EE66B + i * 0x101010, false));
        }
        Tournament cup = Tournament.drawn(Game.Level.MEDIUM, entrants);
        // Every game that has its two players is played in order: the semi finals, then the final.
        for (int bout = 0; bout < cup.snapshot().bouts().size(); bout++) {
            Tournament.Bout game = cup.snapshot().bouts().get(bout);
            if (game.winner() == Tournament.NOBODY && game.a() != Tournament.NOBODY && game.b() != Tournament.NOBODY) {
                cup.score(bout, 4, 1);
                cup.decide(bout, game.a(), false);
            }
        }
        TournamentWinnerPanel screen = new TournamentWinnerPanel();
        screen.show(cup.snapshot());
        JComponent facts = named(screen, "winnerFacts");
        List<String> words = new ArrayList<>();
        for (JLabel label : labels(facts)) {
            words.add(label.getText());
        }
        assertAll(
                () -> assertEquals(4, facts.getComponentCount(), "four tiles"),
                () -> assertTrue(words.contains("4"), "the number of players: " + words),
                () -> assertTrue(words.contains(Assets.Texts.get("winner.players")), words.toString()),
                () -> assertTrue(words.contains(Assets.Texts.get("winner.level")), words.toString()),
                () -> assertTrue(words.contains(Assets.Texts.level(Game.Level.MEDIUM)), "the level in plain letters"),
                () -> assertTrue(words.contains(Assets.Texts.get("winner.games")), words.toString()),
                () -> assertTrue(words.contains(Assets.Texts.get("winner.nobodyQuit").toUpperCase()), words.toString()));
    }

    /**
     * In Hebrew a part that is put into a right-to-left part takes that direction too, with everything inside it;
     * a part marked as keeping its own direction is left as it is. In English nothing changes.
     */
    @Test
    void aPartAddedLaterFollowsTheDirectionOfItsScreen() {
        Assets.Texts.followDirection();
        try {
            Assets.Texts.setLanguage(Assets.Texts.Language.HEBREW);
            JPanel screen = new JPanel();
            screen.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            JPanel row = new JPanel();
            JLabel inside = new JLabel("x");
            JLabel number = new JLabel("-1");
            number.putClientProperty(Assets.Texts.KEEPS_DIRECTION, Boolean.TRUE);
            row.add(inside);
            row.add(number);
            screen.add(row);
            Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
            JPanel english = new JPanel();
            english.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            JLabel later = new JLabel("y");
            english.add(later);
            assertAll(
                    () -> assertFalse(row.getComponentOrientation().isLeftToRight(), "the row follows its screen"),
                    () -> assertFalse(inside.getComponentOrientation().isLeftToRight(), "and so does what is in it"),
                    () -> assertTrue(number.getComponentOrientation().isLeftToRight(), "a number keeps its own"),
                    () -> assertTrue(later.getComponentOrientation().isLeftToRight(), "English is left alone"));
        } finally {
            Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        }
    }

    private static JComponent named(Container root, String name) {
        for (Component each : root.getComponents()) {
            if (name.equals(each.getName()) && each instanceof JComponent found) {
                return found;
            }
            if (each instanceof Container inner) {
                JComponent deeper = named(inner, name);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    private static List<JLabel> labels(Container root) {
        List<JLabel> all = new ArrayList<>();
        for (Component each : root.getComponents()) {
            if (each instanceof JLabel label) {
                all.add(label);
            }
            if (each instanceof Container inner) {
                all.addAll(labels(inner));
            }
        }
        return all;
    }
}
