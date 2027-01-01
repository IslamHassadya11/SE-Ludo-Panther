package view;

import model.Game;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the big moments (PANTHER HOME!, THREE SIXES!, FIRST BLOOD!, EATEN!, OUT!): the picture follows the player's
 * color, a moment is drawn while it lasts and not after it, and the game screen shows moments only while the comic
 * effects are on.
 */
class BigMomentsTest {

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * @return how many pixels of a picture are painted
     */
    private static int painted(BufferedImage picture) {
        int count = 0;
        for (int y = 0; y < picture.getHeight(); y += 4) {
            for (int x = 0; x < picture.getWidth(); x += 4) {
                count += picture.getRGB(x, y) >>> 24 > 0 ? 1 : 0;
            }
        }
        return count;
    }

    private static BufferedImage draw(Moments.Moment moment, long now) {
        BufferedImage picture = new BufferedImage(800, 500, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        Moments.paint(g, moment, now, 800, 500);
        g.dispose();
        return picture;
    }

    /**
     * A player with one of the four colors the pictures were painted in gets that picture.
     */
    @Test
    void aPaintedColorGetsItsOwnPicture() {
        assertAll(
                () -> assertEquals("images/moments/home_green.png", Moments.picture(Moments.Kind.HOME,
                        new Color(0x2EE66B))),
                () -> assertEquals("images/moments/sixes_yellow.png", Moments.picture(Moments.Kind.THREE_SIXES,
                        new Color(0xFFD23F))),
                () -> assertEquals("images/moments/blood_blue.png", Moments.picture(Moments.Kind.FIRST_BLOOD,
                        new Color(0x3D9BFF))),
                () -> assertEquals("images/moments/home_red.png", Moments.picture(Moments.Kind.HOME,
                        new Color(0xFF4D5E))),
                () -> assertSame(Assets.Images.get("images/moments/home_green.png"),
                        Moments.pictureFor(Moments.Kind.HOME, new Color(0x2EE66B))),
                () -> assertSame(Assets.Images.get("images/moments/blood_blue.png"),
                        Moments.pictureFor(Moments.Kind.FIRST_BLOOD, new Color(0x3D9BFF))));
    }

    /**
     * @return the color most of the colored points of a picture have, as a place on the color wheel from 0 to 1, or
     *         -1 if hardly any point of the picture has a color
     */
    private static float mainHue(java.awt.image.BufferedImage picture) {
        int[] count = new int[50];
        int colored = 0;
        int seen = 0;
        float[] hsb = new float[3];
        for (int y = 0; y < picture.getHeight(); y += 2) {
            for (int x = 0; x < picture.getWidth(); x += 2) {
                int argb = picture.getRGB(x, y);
                if (argb >>> 24 < 128) {
                    continue;
                }
                seen++;
                Color.RGBtoHSB(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, hsb);
                if (hsb[1] > 0.4f && hsb[2] > 0.35f) {
                    count[Math.min(49, (int) (hsb[0] * 50))]++;
                    colored++;
                }
            }
        }
        if (colored < seen / 25) {
            return -1;
        }
        int best = 0;
        for (int i = 1; i < count.length; i++) {
            best = count[i] > count[best] ? i : best;
        }
        return (best + 0.5f) / 50;
    }

    /**
     * Every color a player can have is supported: each color of the New Game screen and a color the player mixed
     * get every picture in that very color, and a white, grey or black player gets it without a color.
     */
    @Test
    void everyPlayerColorGetsThePictureInItsColor() {
        java.util.List<model.Player.Color> colors = new java.util.ArrayList<>(model.Player.Color.PRESETS);
        colors.add(model.Player.Color.of(0x8B4513));
        colors.add(model.Player.Color.of(0x7FFFD4));
        colors.add(model.Player.Color.of(0x808080));
        for (model.Player.Color player : colors) {
            Color color = Theme.colorOf(player);
            float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
            for (Moments.Kind kind : new Moments.Kind[]{Moments.Kind.HOME, Moments.Kind.THREE_SIXES,
                    Moments.Kind.FIRST_BLOOD}) {
                java.awt.image.BufferedImage picture = Moments.pictureFor(kind, color);
                assertNotNull(picture, kind + " " + player.name());
                float hue = mainHue(picture);
                if (hsb[1] <= 0.25f || hsb[2] < 0.25f) {
                    assertEquals(-1f, hue, kind + " " + player.name() + " has no color of its own");
                } else {
                    float away = Math.abs(hue - hsb[0]);
                    assertTrue(Math.min(away, 1 - away) < 0.06f,
                            kind + " " + player.name() + ": wanted " + hsb[0] + ", painted " + hue);
                }
            }
        }
        // The same picture is not painted twice.
        assertSame(Moments.pictureFor(Moments.Kind.HOME, new Color(0xFF5FC8)),
                Moments.pictureFor(Moments.Kind.HOME, new Color(0xFF5FC8)));
    }

    /**
     * A moment goes from 0 to 1 in its time, is drawn over the whole screen in its middle, and is no longer drawn
     * when it is over. Every kind is drawn, also from right to left.
     */
    @Test
    void aMomentIsDrawnWhileItLasts() {
        long start = 1_000_000_000L;
        for (Assets.Texts.Language language : new Assets.Texts.Language[]{Assets.Texts.Language.ENGLISH,
                Assets.Texts.Language.HEBREW}) {
            Assets.Texts.setLanguage(language);
            for (Moments.Kind kind : Moments.Kind.values()) {
                long middle = start + kind.millis() * 500_000L;
                long over = start + kind.millis() * 1_000_000L;
                Moments.Moment moment = new Moments.Moment(kind, "PANTHER HOME!", "Lea brings a panther home",
                        new Color(0x22C55E), start);
                assertEquals(0, moment.progress(start), 1e-9);
                assertEquals(0.5, moment.progress(middle), 1e-9);
                assertEquals(1, moment.progress(over + 5), 1e-9);
                assertTrue(painted(draw(moment, middle)) > 20_000, kind + " covers the screen");
                assertEquals(0, painted(draw(moment, over)), kind + " is gone when it is over");
            }
        }
    }

    /**
     * PANTHER HOME! starts with claw scratches in the player's color for half a second, and then the moment comes;
     * the other moments start at once.
     */
    @Test
    void aPantherHomeStartsWithClawScratchesInThePlayersColor() {
        long start = 1_000_000_000L;
        Color green = new Color(0x22C55E);
        Moments.Moment home = new Moments.Moment(Moments.Kind.HOME, "PANTHER HOME!", "Lea brings a panther home",
                green, start);
        assertEquals(Moments.CLAW_MILLIS + Moments.MILLIS, Moments.Kind.HOME.millis());
        assertEquals(Moments.MILLIS, Moments.Kind.EATEN.millis());
        BufferedImage claw = draw(home, start + 300_000_000L);
        assertTrue(painted(claw) > 20_000, "the wash covers the screen");
        int greenPixels = 0;
        for (int y = 0; y < claw.getHeight(); y += 2) {
            for (int x = 0; x < claw.getWidth(); x += 2) {
                if ((claw.getRGB(x, y) & 0xFFFFFF) == (green.getRGB() & 0xFFFFFF)) {
                    greenPixels++;
                }
            }
        }
        assertTrue(greenPixels > 1_000, "the scratches are in the player's color: " + greenPixels);
        Moments.Moment sixes = new Moments.Moment(Moments.Kind.THREE_SIXES, "THREE SIXES!", "A line", green, start);
        assertEquals(0, painted(draw(sixes, start)), "the other moments have no scratches");
    }

    /**
     * The game screen shows a big moment only while the comic effects are on.
     */
    @Test
    void momentsArePartOfTheComicEffects() {
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        GamePanel screen = new GamePanel();
        screen.bind(game.state(), 1);
        screen.applyAppearance(false);
        screen.showMoment(Moments.Kind.HOME, "PANTHER HOME!", "A line", game.players().get(0));
        assertNull(screen.moment(), "no moment without comic effects");
        screen.applyAppearance(true);
        screen.showMoment(Moments.Kind.EATEN, "EATEN!", "A line", game.players().get(1));
        assertNotNull(screen.moment());
        assertEquals(Moments.Kind.EATEN, screen.moment().kind());
        assertEquals(Theme.colorOf(game.players().get(1).color()), screen.moment().color());
        screen.unbind();
    }
}
