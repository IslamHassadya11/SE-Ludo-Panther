package view;

import model.Game;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the music: one theme for the menus and one for each level, each at three intensities, all made by the
 * program itself, so they can be tested without a sound card.
 */
class MusicTest {

    /**
     * Every level has its own theme.
     */
    @Test
    void everyLevelHasItsOwnTheme() {
        assertEquals(Assets.Sound.Music.EASY, Assets.Sound.Music.forLevel(Game.Level.EASY));
        assertEquals(Assets.Sound.Music.MEDIUM, Assets.Sound.Music.forLevel(Game.Level.MEDIUM));
        assertEquals(Assets.Sound.Music.HARD, Assets.Sound.Music.forLevel(Game.Level.HARD));
    }

    /**
     * Every theme at every intensity is real sound: not empty, not silent, never louder than full scale.
     */
    @Test
    void everyThemeIsValidSound() {
        for (Assets.Sound.Music music : Assets.Sound.Music.values()) {
            for (int intensity = 0; intensity <= Assets.Sound.MAX_INTENSITY; intensity++) {
                float[] samples = Assets.Sound.Synth.renderSong(music, intensity);
                assertTrue(samples.length > Assets.Sound.Synth.RATE * 10, music + " lasts more than 10 s");
                float peak = 0;
                for (float s : samples) {
                    assertTrue(s >= -1f && s <= 1f, music + " stays within full scale");
                    peak = Math.max(peak, Math.abs(s));
                }
                assertTrue(peak > 0.5f, music + " is not silent");
            }
        }
    }

    /**
     * The final stretch is faster: the same 16 bars take less time.
     */
    @Test
    void highestIntensityIsFaster() {
        for (Assets.Sound.Music music : new Assets.Sound.Music[]{Assets.Sound.Music.EASY, Assets.Sound.Music.MEDIUM,
                Assets.Sound.Music.HARD}) {
            int calm = Assets.Sound.Synth.renderSong(music, 0).length;
            int middle = Assets.Sound.Synth.renderSong(music, 1).length;
            int last = Assets.Sound.Synth.renderSong(music, Assets.Sound.MAX_INTENSITY).length;
            assertEquals(calm, middle, "the same pace until the final stretch");
            assertTrue(last < calm, music + " is faster in the final stretch");
        }
    }

    /**
     * The harder the level, the faster its theme.
     */
    @Test
    void harderLevelsHaveFasterThemes() {
        int easy = Assets.Sound.Synth.renderSong(Assets.Sound.Music.EASY, 0).length;
        int medium = Assets.Sound.Synth.renderSong(Assets.Sound.Music.MEDIUM, 0).length;
        int hard = Assets.Sound.Synth.renderSong(Assets.Sound.Music.HARD, 0).length;
        assertTrue(easy > medium && medium > hard);
    }

    /**
     * The intensity is kept between 0 and the highest, and a new theme starts calm.
     */
    @Test
    void intensityStaysInRange() {
        Assets.Sound.setMusicOn(false);
        Assets.Sound.playMusic(Assets.Sound.Music.HARD);
        Assets.Sound.setIntensity(9);
        assertEquals(Assets.Sound.MAX_INTENSITY, Assets.Sound.currentIntensity());
        Assets.Sound.setIntensity(-3);
        assertEquals(0, Assets.Sound.currentIntensity());
        Assets.Sound.setIntensity(2);
        Assets.Sound.playMusic(Assets.Sound.Music.MEDIUM);
        assertEquals(0, Assets.Sound.currentIntensity(), "a new theme starts calm");
        assertEquals(Assets.Sound.Music.MEDIUM, Assets.Sound.currentMusic());
        Assets.Sound.playMusic(null);
    }

    /**
     * The default theme of the screens outside a match is not the theme of any level, and the three level themes are
     * three different songs.
     */
    @Test
    void defaultThemeDiffersFromTheLevelThemes() {
        java.util.Set<Assets.Sound.Music> levelThemes = java.util.EnumSet.noneOf(Assets.Sound.Music.class);
        for (Game.Level level : Game.Level.values()) {
            levelThemes.add(Assets.Sound.Music.forLevel(level));
        }
        assertEquals(Game.Level.values().length, levelThemes.size());
        assertFalse(levelThemes.contains(Assets.Sound.Music.MENU));
        float[] menu = Assets.Sound.Synth.renderSong(Assets.Sound.Music.MENU, 0);
        for (Assets.Sound.Music level : levelThemes) {
            assertFalse(java.util.Arrays.equals(menu, Assets.Sound.Synth.renderSong(level, 0)), level.name());
        }
    }

    /**
     * The game-over screen stays quiet long enough for the whole winner's fanfare before the default theme returns.
     */
    @Test
    void fanfareEndsBeforeTheDefaultThemeReturns() {
        float[] fanfare = Assets.Sound.Synth.renderEffect(Assets.Sound.Effect.WIN);
        double seconds = fanfare.length / (double) Assets.Sound.Synth.RATE;
        assertTrue(seconds * 1000 < Assets.Sound.FANFARE_MILLIS, seconds + " s");
    }

    /**
     * The same theme asked for again keeps its intensity (e.g. Settings opened during a match keeps the match's
     * theme, so it does not start calm again).
     */
    @Test
    void sameThemeKeepsItsIntensity() {
        Assets.Sound.setMusicOn(false);
        Assets.Sound.playMusic(Assets.Sound.Music.HARD);
        Assets.Sound.setIntensity(2);
        Assets.Sound.playMusic(Assets.Sound.Music.HARD);
        assertEquals(2, Assets.Sound.currentIntensity());
        Assets.Sound.playMusic(null);
    }

    /**
     * Turning sound into data clips values to full scale.
     */
    @Test
    void soundDataIsClipped() {
        byte[] data = Assets.Sound.Synth.toPcmBytes(new float[]{2f, -2f, 0f}, 1.0);
        assertEquals(Short.MAX_VALUE, (short) ((data[1] << 8) | (data[0] & 0xFF)));
        assertEquals(-Short.MAX_VALUE, (short) ((data[3] << 8) | (data[2] & 0xFF)));
        assertEquals(0, (short) ((data[5] << 8) | (data[4] & 0xFF)));
    }
}
