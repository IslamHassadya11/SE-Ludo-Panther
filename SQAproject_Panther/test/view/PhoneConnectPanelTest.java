package view;

import model.ComputerPlayer;
import model.Game;
import model.Player;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Connect your phones screen and of the Phones and controllers key of New Game: every person has a
 * card with Phone and This PC, a card shows the code of its player with a QR code and then that the phone is
 * connected, the keys reach the listener, and the key on New Game hands on the players of the match.
 */
class PhoneConnectPanelTest {

    @Test
    void everyPlayerHasACardWithACodeOfItsOwn() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        PhoneConnectPanel screen = new PhoneConnectPanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1440, 900);
        frame.validate();
        List<String> heard = new ArrayList<>();
        screen.setListener(new PhoneConnectPanel.Listener() {
            @Override
            public void phonesClosed() {
                heard.add("closed");
            }

            @Override
            public void phoneWanted(int row, boolean phone) {
                heard.add((phone ? "phone " : "pc ") + row);
            }

            @Override
            public void playWithoutPhones() {
                heard.add("without");
            }

            @Override
            public void startWithPhones() {
                heard.add("start");
            }
        });
        screen.showPlayers(Game.Level.MEDIUM, List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Fahid", Player.Color.PRESETS.get(1)),
                new Player.Setup("CPU 1", Player.Color.PRESETS.get(2), ComputerPlayer.Skill.EASY)));
        String atFirst = screen.wordsOf(0);
        String computer = screen.wordsOf(2);
        ComponentFinder.named(screen, "phone 1").doClick();
        screen.showPad(1, "K7Q-2F9", "https://151.145.80.235/phone?c=K7Q2F9", false);
        String waiting = screen.wordsOf(1);
        boolean code = screen.hasQr(1);
        BufferedImage picture = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        screen.showPad(1, "K7Q-2F9", "https://151.145.80.235/phone?c=K7Q2F9", true);
        String connected = screen.wordsOf(1);
        boolean codeGone = !screen.hasQr(1);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        ComponentFinder.named(screen, "thisPc 1").doClick();
        screen.showThisPc(1, "");
        screen.showThisPc(0, "The Panther server gave no code. Play at this computer.");
        String noServer = screen.wordsOf(0);
        ComponentFinder.named(screen, "phonesWithout").doClick();
        ComponentFinder.named(screen, "phonesStart").doClick();
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        assertAll(
                () -> assertEquals("Islam plays at this computer", atFirst),
                () -> assertEquals(PhoneConnectPanel.Choice.THIS_PC, screen.choiceOf(0)),
                () -> assertEquals("CPU panther", computer),
                () -> assertEquals("K7Q-2F9. Waiting for the phone of Fahid", waiting),
                () -> assertTrue(code, "the card shows a QR code while it waits"),
                () -> assertEquals("Phone connected. Fahid rolls from the phone", connected),
                () -> assertTrue(codeGone),
                () -> assertEquals(PhoneConnectPanel.Choice.THIS_PC, screen.choiceOf(1)),
                () -> assertEquals("The Panther server gave no code. Play at this computer.", noServer),
                () -> assertEquals(List.of("phone 1", "pc 1", "without", "start"), heard));
    }

    /**
     * The Phones and controllers key of New Game hands on the level and the players once the names are fine, with
     * the extra settings told first as for Start Game; with a name missing it does nothing.
     */
    @Test
    void thePhonesKeyOfNewGameHandsOnThePlayers() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        SetupPanel setup = new SetupPanel();
        List<String> heard = new ArrayList<>();
        setup.setListener(new SetupPanel.Listener() {
            @Override
            public void startChosen(Game.Level level, List<Player.Setup> setups) {
                heard.add("start");
            }

            @Override
            public void setupClosed() {
            }

            @Override
            public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
                return Player.setupProblems(setups);
            }

            @Override
            public boolean isValidName(String name) {
                return Player.isValidName(name);
            }

            @Override
            public void lifelinesChosen(boolean on) {
                heard.add("lifelines " + on);
            }

            @Override
            public void phonesChosen(Game.Level level, Game.Mode mode, List<Player.Setup> setups) {
                heard.add("phones " + level.name() + " " + setups.stream().map(Player.Setup::trimmedName).toList());
            }
        });
        ComponentFinder.named(setup, "phonesKey").doClick();
        List<String> withoutNames = List.copyOf(heard);
        List<javax.swing.text.JTextComponent> names = ComponentFinder.find(setup, javax.swing.text.JTextComponent.class);
        names.get(0).setText("Islam");
        names.get(1).setText("Fahid");
        ComponentFinder.named(setup, "phonesKey").doClick();
        assertAll(
                () -> assertEquals(List.of(), withoutNames, "the match cannot start yet: the key waits too"),
                () -> assertEquals(List.of("lifelines false", "phones EASY [Islam, Fahid]"), heard));
    }

    /**
     * In an online room the screen shows only the card of the player at this computer, and under it how the others
     * play: the card starts at This PC, shows the code with a QR code and then that the phone is connected, the keys
     * are Play on this PC and Ready, and the list keeps the code of the card when the room changes.
     */
    @Test
    void anOnlineRoomShowsOnlyTheCodeOfThisComputer() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        PhoneConnectPanel screen = new PhoneConnectPanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1440, 900);
        frame.validate();
        List<String> heard = new ArrayList<>();
        screen.setListener(new PhoneConnectPanel.Listener() {
            @Override
            public void phonesClosed() {
                heard.add("closed");
            }

            @Override
            public void phoneWanted(int row, boolean phone) {
                heard.add((phone ? "phone " : "pc ") + row);
            }

            @Override
            public void playWithoutPhones() {
                heard.add("this pc");
            }

            @Override
            public void startWithPhones() {
                heard.add("ready");
            }
        });
        boolean before = screen.isOnline();
        int green = Player.Color.PRESETS.get(0).rgb();
        screen.showOnline("4821", "Islam", green, List.of(
                new PhoneConnectPanel.Other("Fahid", Player.Color.PRESETS.get(1).rgb(), true),
                new PhoneConnectPanel.Other("Rami", Player.Color.PRESETS.get(2).rgb(), false)));
        frame.validate();
        String atFirst = screen.onlineWords();
        ComponentFinder.named(screen, "phone 0").doClick();
        screen.showOnlinePad("P9T-3KX", "https://151.145.80.235/phone?c=P9T3KX", false);
        String waiting = screen.onlineWords();
        boolean code = screen.hasOnlineQr();
        // The room changes: Rami connects a phone; the card of Islam keeps its code.
        screen.showOnline("4821", "Islam", green, List.of(
                new PhoneConnectPanel.Other("Fahid", Player.Color.PRESETS.get(1).rgb(), true),
                new PhoneConnectPanel.Other("Rami", Player.Color.PRESETS.get(2).rgb(), true)));
        frame.validate();
        String afterChange = screen.onlineWords();
        screen.showOnlinePad("P9T-3KX", "https://151.145.80.235/phone?c=P9T3KX", true);
        String connected = screen.onlineWords();
        boolean codeGone = !screen.hasOnlineQr();
        String without = ((javax.swing.AbstractButton) ComponentFinder.named(screen, "phonesWithout")).getText();
        String start = ((javax.swing.AbstractButton) ComponentFinder.named(screen, "phonesStart")).getText();
        ComponentFinder.named(screen, "phonesStart").doClick();
        ComponentFinder.named(screen, "phonesWithout").doClick();
        screen.showOnlineThisPc("The Panther server gave no code. Play at this computer.");
        String refused = screen.onlineWords();
        BufferedImage picture = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_RGB);
        screen.paint(picture.getGraphics());
        // Back at a match at one computer the screen is the one of all players again.
        screen.showPlayers(Game.Level.EASY, List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Fahid", Player.Color.PRESETS.get(1))));
        boolean after = screen.isOnline();
        frame.dispose();
        assertAll(
                () -> assertFalse(before),
                () -> assertEquals("Islam plays at this computer | Fahid: Phone connected | Rami: Plays on the PC",
                        atFirst),
                () -> assertEquals("P9T-3KX. Waiting for the phone of Islam | Fahid: Phone connected"
                        + " | Rami: Plays on the PC", waiting),
                () -> assertTrue(code, "the card shows a QR code while it waits"),
                () -> assertEquals("P9T-3KX. Waiting for the phone of Islam | Fahid: Phone connected"
                        + " | Rami: Phone connected", afterChange),
                () -> assertEquals("Phone connected. Islam rolls from the phone | Fahid: Phone connected"
                        + " | Rami: Phone connected", connected),
                () -> assertTrue(codeGone),
                () -> assertEquals("PLAY ON THIS PC", without),
                () -> assertEquals("READY", start.toUpperCase(java.util.Locale.ROOT)),
                () -> assertEquals(List.of("phone 0", "ready", "this pc"), heard),
                () -> assertTrue(refused.startsWith("The Panther server gave no code."), refused),
                () -> assertFalse(after));
    }
}
