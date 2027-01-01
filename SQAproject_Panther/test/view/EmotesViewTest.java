package view;

import model.Game;
import model.Player;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the emotes on the game screen: the pink key is only there when emotes are offered, it opens four clouds
 * with a key that turns to the next page, a picked emote is handed on and the clouds close, and an emote that arrives
 * shows under the panther of the Now playing card.
 */
class EmotesViewTest {

    /**
     * A local match has no emote key; with emotes the key opens the clouds, four on a page, the page key turns to
     * the next four, and a picked cloud is handed on.
     */
    @Test
    void theKeyOpensTheCloudsAndAPickIsHandedOn() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        GamePanel screen = new GamePanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
        frame.validate();
        screen.bind(game.state(), 1);
        AbstractButton key = ComponentFinder.named(screen, "emoteKey");
        boolean local = key.isVisible();
        List<String> picked = new ArrayList<>();
        List<String> keys = new ArrayList<>(GamePanel.baseEmotes());
        keys.add("roar");
        screen.setEmotes(keys, () -> new Color(0x22C55E), picked::add);
        boolean online = key.isVisible();
        key.doClick();
        boolean open = screen.emotePicker().getParent() != null;
        List<String> first = screen.emotePicker().shown();
        screen.emotePicker().pageKey().doClick();
        List<String> second = screen.emotePicker().shown();
        String pageWords = screen.emotePicker().pageKey().getText();
        screen.emotePicker().pageKey().doClick();
        List<String> third = screen.emotePicker().shown();
        ComponentFinder.named(screen.emotePicker(), "emote roar").doClick();
        boolean closed = screen.emotePicker().getParent() == null;
        key.doClick();
        key.doClick();
        boolean closedByKey = screen.emotePicker().getParent() == null;
        screen.unbind();
        frame.dispose();
        assertAll(
                () -> assertFalse(local, "a local match has no emotes"),
                () -> assertTrue(online),
                () -> assertTrue(open),
                () -> assertEquals(List.of("wow", "haha", "nice", "gg"), first),
                () -> assertEquals(List.of("close", "sorry", "nooo", "oops"), second),
                () -> assertEquals("2 OF 3", pageWords),
                () -> assertEquals(List.of("roar"), third, "the emote of the shop is on its own page"),
                () -> assertEquals(List.of("roar"), picked),
                () -> assertTrue(closed, "the clouds close after a pick"),
                () -> assertTrue(closedByKey, "the key closes the clouds it opened"),
                () -> assertFalse(key.isVisible(), "the key goes with the match"));
    }

    /**
     * An emote of the player on the card shows as its word; an emote of another player starts with that player's
     * name; a text that is no emote shows nothing.
     */
    @Test
    void anEmoteShowsUnderThePanther() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        GamePanel screen = new GamePanel();
        screen.bind(game.state(), 1);
        Player onTurn = game.currentPlayer();
        Player other = game.players().stream().filter(p -> p != onTurn).findFirst().orElseThrow();
        String before = screen.shownEmote();
        screen.showEmote(onTurn, "not an emote");
        String nothing = screen.shownEmote();
        screen.showEmote(onTurn, "nice");
        String mine = screen.shownEmote();
        screen.showEmote(other, "roar");
        String theirs = screen.shownEmote();
        screen.unbind();
        assertAll(
                () -> assertEquals("", before),
                () -> assertEquals("", nothing),
                () -> assertEquals("NICE!", mine),
                () -> assertEquals(other.name().toUpperCase() + ": ROAR!", theirs));
    }
}
