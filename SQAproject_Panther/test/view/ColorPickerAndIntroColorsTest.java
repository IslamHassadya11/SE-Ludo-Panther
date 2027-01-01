package view;

import model.Game;
import model.Player;
import model.QuestionBank;
import model.SavedGame;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the RGB, HSL and CMYK cards of Pick any color, which turn a color into numbers and back, and of the colors
 * of the scratches of the opening of a match.
 */
class ColorPickerAndIntroColorsTest {

    /**
     * A color written as hue, saturation and lightness, or as cyan, magenta, yellow and black, comes back as the same
     * color, within one step of each part.
     */
    @Test
    void theNumbersOfTheCardsGiveTheSameColorBack() {
        for (Color color : List.of(new Color(0xFF4FB8), new Color(0x2EE66B), new Color(0x3D9BFF), new Color(0x8B5CF6),
                Color.WHITE, Color.BLACK, new Color(0x808080))) {
            float hue = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null)[0];
            int[] hsl = ColorPickerWindow.hslOf(color, hue);
            assertClose(color, ColorPickerWindow.fromHsl(hsl[0] % 360, hsl[1], hsl[2]), 4);
            int[] cmyk = ColorPickerWindow.cmykOf(color);
            assertClose(color, ColorPickerWindow.fromCmyk(cmyk[0], cmyk[1], cmyk[2], cmyk[3]), 4);
        }
        assertEquals("[0, 0, 0, 100]", java.util.Arrays.toString(ColorPickerWindow.cmykOf(Color.BLACK)));
        assertEquals("[0, 69, 28, 0]", java.util.Arrays.toString(ColorPickerWindow.cmykOf(new Color(0xFF4FB8))));
        assertEquals(new Color(0xFF0000), ColorPickerWindow.fromHsl(0, 100, 50));
    }

    private static void assertClose(Color expected, Color actual, int slack) {
        assertTrue(Math.abs(expected.getRed() - actual.getRed()) <= slack
                && Math.abs(expected.getGreen() - actual.getGreen()) <= slack
                && Math.abs(expected.getBlue() - actual.getBlue()) <= slack, expected + " came back as " + actual);
    }

    /**
     * With two players each corner of the opening takes a player's color in turn, with four players each corner takes
     * its player's color, and with three players the scratches keep the four colors of the picture.
     */
    @Test
    void theScratchesTakeThePlayersColors() {
        List<Player.Color> colors = Player.Color.PRESETS;
        Game two = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, List.of(new Player.Setup("A", colors.get(0)),
                new Player.Setup("B", colors.get(2))), QuestionBank.startingQuestions());
        Color[] twoColors = Intro.scratchColors(two.players());
        assertEquals(Theme.colorOf(colors.get(0)), twoColors[0]);
        assertEquals(Theme.colorOf(colors.get(2)), twoColors[1]);
        assertEquals(twoColors[0], twoColors[2]);
        assertEquals(twoColors[1], twoColors[3]);
        Game four = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, List.of(new Player.Setup("A", colors.get(0)),
                new Player.Setup("B", colors.get(3)), new Player.Setup("C", colors.get(2)),
                new Player.Setup("D", colors.get(1))), QuestionBank.startingQuestions());
        Color[] fourColors = Intro.scratchColors(four.players());
        for (int i = 0; i < 4; i++) {
            assertEquals(Theme.colorOf(four.players().get(i).color()), fourColors[i]);
        }
        Game three = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, List.of(new Player.Setup("A",
                colors.get(5)), new Player.Setup("B", colors.get(6)), new Player.Setup("C", colors.get(7))),
                QuestionBank.startingQuestions());
        Color[] threeColors = Intro.scratchColors(three.players());
        assertEquals(new Color(0x2EE66B), threeColors[0], "three players keep the colors of the picture");
        assertEquals(new Color(0x3D9BFF), threeColors[3]);
    }
}
