package view;

import model.Game;
import model.Tournament;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.text.JTextComponent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Online tournament screen and of the Tournament tab of the Play Online screen: the bracket shows the
 * players as they come in, the game being played, the winners and the free passes; the keys fit the moment and reach
 * the listener; and the tab hands on the level, the code and the name.
 */
class TournamentPanelTest {

    private static final String[] NAMES = {"Islam", "Rami", "Fahid", "Ghazal", "Noa", "Dana", "Omar", "Yosef"};

    private static Tournament cup(int players) {
        Tournament cup = new Tournament(Game.Level.MEDIUM);
        for (int i = 0; i < players; i++) {
            cup.join(NAMES[i], 0x2EE66B + i * 0x101010);
        }
        return cup;
    }

    /**
     * While the players come in the host sees Start tournament; while the games are played the round is marked, the
     * game being played shows its score, and Watch and Play fit the moment; at the end the champion is named.
     */
    @Test
    void theBracketFollowsTheTournament() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        TournamentPanel screen = new TournamentPanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1440, 900);
        frame.validate();
        List<String> heard = new ArrayList<>();
        screen.setListener(new TournamentPanel.Listener() {
            @Override
            public void tournamentClosed() {
                heard.add("closed");
            }

            @Override
            public void tournamentStartRequested() {
                heard.add("start");
            }

            @Override
            public void tournamentPlayRequested() {
                heard.add("play");
            }

            @Override
            public void tournamentWatchRequested(int bout) {
                heard.add("watch " + bout);
            }
        });
        AbstractButton start = ComponentFinder.named(screen, "tournamentStart");
        AbstractButton play = ComponentFinder.named(screen, "tournamentPlay");
        AbstractButton watch = ComponentFinder.named(screen, "tournamentWatch");

        Tournament one = cup(1);
        screen.show("4821", one.snapshot(), 0, true, false, List.of(), "");
        boolean aloneCannotStart = start.isVisible() && !start.isEnabled();
        Tournament three = cup(3);
        screen.show("4821", three.snapshot(), 0, true, false, List.of(), "You are the host");
        String gatheringLine = screen.headLine();
        List<String> firstGame = screen.rowsOf(0);
        boolean hostCanStart = start.isVisible() && start.isEnabled() && !play.isVisible() && !watch.isVisible();
        int noRound = screen.markedRound();
        String hostNote = screen.note();
        start.doClick();
        screen.show("4821", three.snapshot(), 0, false, false, List.of(), "");
        boolean guestCannotStart = !start.isVisible();
        BufferedImage picture = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));

        Tournament eight = cup(8);
        eight.start(0);
        eight.score(0, 4, 2);
        eight.decide(0, 0, false);
        eight.score(1, 1, 4);
        eight.decide(1, 6, false);
        eight.score(2, 4, 3);
        eight.decide(2, 1, false);
        eight.score(3, 4, 0);
        eight.decide(3, 3, false);
        eight.score(4, 2, 1);
        eight.turn(4, 6);
        eight.moment(4, Tournament.Happening.EATEN, 6, 0, 6);
        screen.show("4821", eight.snapshot(), 0, false, false, List.of(4), "");
        List<String> live = screen.liveOf(4);
        List<String> notPlaying = screen.liveOf(0);
        ComponentFinder.named(screen, "tournamentLog").doClick();
        boolean logShows = screen.showsLog();
        List<String> logLines = screen.logLines();
        List<String> summary = screen.summary();
        ComponentFinder.named(screen, "tournamentLog").doClick();
        boolean bracketAgain = !screen.showsLog();
        String playingLine = screen.headLine();
        int semi = screen.markedRound();
        List<String> quarter = screen.rowsOf(0);
        List<String> playing = screen.rowsOf(4);
        List<String> waiting = screen.rowsOf(Tournament.FINAL);
        boolean watchOnly = watch.isVisible() && watch.isEnabled() && play.isVisible() && !play.isEnabled()
                && !start.isVisible();
        String prize = screen.championWords();
        watch.doClick();
        screen.show("4821", eight.snapshot(), 0, false, true, List.of(), "");
        boolean playOnly = play.isEnabled() && !watch.isEnabled();
        play.doClick();
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));

        eight.decide(4, 0, false);
        eight.decide(5, 3, false);
        eight.score(6, 4, 3);
        eight.decide(6, 0, false);
        screen.show("4821", eight.snapshot(), 0, false, false, List.of(), "");
        String champion = screen.championWords();
        int last = screen.markedRound();
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));

        three.start(0);
        screen.show("4821", three.snapshot(), 0, false, false, List.of(), "");
        List<String> freePass = screen.rowsOf(0);
        List<String> passOn = screen.rowsOf(5);
        assertAll(
                () -> assertTrue(aloneCannotStart, "a tournament needs two players"),
                () -> assertEquals("Room 4821, 3 of 8 players, Medium. Tell the others the code of the room. "
                        + "The host starts the tournament.", gatheringLine),
                () -> assertEquals(List.of("ISLAM 0", "Waiting for a player"), firstGame),
                () -> assertTrue(hostCanStart),
                () -> assertEquals(-1, noRound),
                () -> assertEquals("You are the host", hostNote),
                () -> assertTrue(guestCannotStart),
                () -> assertEquals("Room 4821, 8 players, Medium. The winner of each game moves on. The games of a "
                        + "round are played at the same time, and whoever waits can watch one.", playingLine),
                () -> assertEquals(List.of("Omar's turn", "Islam is ahead", "Omar ate a panther of Islam"), live,
                        "under a game being played: whose turn, who is ahead, its last big moment"),
                () -> assertEquals(List.of(), notPlaying, "a decided game has no live line"),
                () -> assertTrue(logShows && bracketAgain, "the Log pill turns to the log and back"),
                () -> assertEquals("Quarter final | Islam beat Noa | 4 panthers home to 2", logLines.get(0)),
                () -> assertEquals("Semi final | Omar ate a panther of Islam | round 6",
                        logLines.get(logLines.size() - 1)),
                () -> assertEquals(List.of("LOOK HOW YOU DID, ISLAM", "1", "6", "0", "0 of 0", "In the semi final"),
                        summary),
                () -> assertEquals(1, semi),
                () -> assertEquals(List.of("ISLAM 4", "NOA 2"), quarter),
                () -> assertEquals(List.of("ISLAM 2", "OMAR 1"), playing),
                () -> assertEquals(List.of("Waiting for the winner", "Waiting for the winner"), waiting),
                () -> assertTrue(watchOnly),
                () -> assertTrue(prize.startsWith("gets the golden panther and 200 coins."), prize),
                () -> assertTrue(playOnly),
                () -> assertEquals(List.of("start", "watch 4", "play"), heard),
                () -> assertTrue(champion.startsWith("is Islam:"), champion),
                () -> assertEquals(2, last),
                () -> assertEquals(List.of("ISLAM 0", "Free pass"), freePass),
                () -> assertEquals(List.of("RAMI 0", "Free pass"), passOn));
    }

    /**
     * The Tournament tab of the Play Online screen hands on the name with the chosen level, and the name with the
     * typed code.
     */
    @Test
    void theTournamentTabOfPlayOnline() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        OnlinePanel screen = new OnlinePanel();
        List<String> heard = new ArrayList<>();
        screen.setListener(new OnlinePanel.Listener() {
            @Override
            public void createRequested(String name) {
                heard.add("room");
            }

            @Override
            public void joinRequested(String code, String name) {
                heard.add("join room");
            }

            @Override
            public void matchRequested(String name, int players, Game.Level level) {
                heard.add("match");
            }

            @Override
            public void colorChosen(model.Player.Color color) {
            }

            @Override
            public void levelChosen(Game.Level level) {
            }

            @Override
            public void startRequested() {
            }

            @Override
            public void leaveRequested() {
            }

            @Override
            public void onlineClosed() {
            }

            @Override
            public void tournamentCreateRequested(String name, Game.Level level) {
                heard.add("create " + name + " " + level.name());
            }

            @Override
            public void tournamentJoinRequested(String code, String name) {
                heard.add("join " + code + " " + name);
            }
        });
        screen.showEntry("Islam");
        ComponentFinder.button(screen, "Tournament").doClick();
        ComponentFinder.named(screen, "tournamentCreate").doClick();
        JTextComponent code = ComponentFinder.find(screen, JTextComponent.class).stream()
                .filter(field -> "tournamentCode".equals(field.getName())).findFirst().orElseThrow();
        code.setText("ab12");
        ComponentFinder.named(screen, "tournamentJoin").doClick();
        assertEquals(List.of("create Islam MEDIUM", "join AB12 Islam"), heard,
                "the level starts on Medium; a code is typed in capital letters");
    }
}
