package controller;

import controller.AppController.Screen;
import model.Game;
import org.junit.jupiter.api.Test;
import view.Assets;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of which music each screen plays: one default theme outside a match, the theme of the level during a match,
 * the same theme on Settings opened while playing, and a quiet moment for the fanfare on the game-over screen.
 */
class MusicChoiceTest {

    /** Every screen of the program except the game screen and the game-over screen. */
    private static final List<Screen> OTHER_SCREENS = List.of(Screen.WELCOME, Screen.MENU,
            Screen.SETUP, Screen.HISTORY, Screen.ADMIN_LOGIN, Screen.ADMIN_HOME,
            Screen.PROFILE, Screen.SETTINGS);

    /**
     * Outside a match every screen plays the one default theme.
     */
    @Test
    void outsideAMatchEveryScreenPlaysTheDefaultTheme() {
        for (Screen screen : OTHER_SCREENS) {
            assertEquals(Assets.Sound.Music.MENU, AppController.musicFor(screen, null), screen.name());
        }
        assertEquals(Assets.Sound.Music.MENU, AppController.musicFor(Screen.GAME, null),
                "the game screen without a match (its rules page)");
    }

    /**
     * During a match the game screen plays the theme of its level, a different one for each level.
     */
    @Test
    void eachLevelHasItsOwnMusic() {
        assertEquals(Assets.Sound.Music.EASY, AppController.musicFor(Screen.GAME, Game.Level.EASY));
        assertEquals(Assets.Sound.Music.MEDIUM, AppController.musicFor(Screen.GAME, Game.Level.MEDIUM));
        assertEquals(Assets.Sound.Music.HARD, AppController.musicFor(Screen.GAME, Game.Level.HARD));
    }

    /**
     * Settings (and the Rules opened from it) during a match keep the match's music, not the default theme.
     */
    @Test
    void settingsDuringAMatchKeepTheMatchMusic() {
        for (Game.Level level : Game.Level.values()) {
            assertEquals(Assets.Sound.Music.forLevel(level), AppController.musicFor(Screen.SETTINGS, level),
                    level.name());
        }
    }

    /**
     * The game-over screen starts quiet, so the winner's fanfare is heard.
     */
    @Test
    void gameOverStartsQuiet() {
        assertNull(AppController.musicFor(Screen.GAME_OVER, null));
        assertNull(AppController.musicFor(Screen.GAME_OVER, Game.Level.HARD));
    }
}
