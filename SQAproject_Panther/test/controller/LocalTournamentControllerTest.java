package controller;

import model.ComputerPlayer;
import model.Game;
import model.Player;
import model.Tournament;
import org.junit.jupiter.api.Test;
import view.Assets;
import view.LocalTournamentPanel;
import view.TournamentPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the tournament at this computer: Start tournament makes the tournament with the chosen first games and
 * shows its bracket; Play next game starts a match of one against one for the two players of the next game; the
 * winner of a match that was played to its end moves on, a match that was quit is still to play; a game of two
 * computers starts only after the players agreed to watch; and Back closes a running tournament only after a yes.
 */
class LocalTournamentControllerTest {

    /** The app around the controller: keeps what it was asked to do, and answers questions as the test says. */
    private static final class App implements LocalTournamentController.Host {
        private final List<String> did = new ArrayList<>();
        private final List<Game> matches = new ArrayList<>();
        private boolean yes = true;

        @Override
        public void showSetupScreen() {
            did.add("setup");
        }

        @Override
        public void showBracketScreen() {
            did.add("bracket");
        }

        @Override
        public void showNewGame() {
            did.add("new game");
        }

        @Override
        public void showMenu() {
            did.add("menu");
        }

        @Override
        public boolean confirm(String question) {
            did.add("asked: " + question);
            return yes;
        }

        @Override
        public void play(Game game) {
            did.add("play");
            matches.add(game);
        }

        @Override
        public void explain(String problem, String fix) {
            did.add("explained");
        }
    }

    private static Player.Setup person(String name, int color) {
        return new Player.Setup(name, Player.Color.PRESETS.get(color));
    }

    private static Player.Setup computer(String name, int color) {
        return new Player.Setup(name, Player.Color.PRESETS.get(color), ComputerPlayer.Skill.MEDIUM);
    }

    /** Plays a match to its end; the first player makes the best moves, so that player usually wins. */
    private static void playToTheEnd(Game match) {
        SplittableRandom rng = new SplittableRandom(3);
        int steps = 0;
        while (!match.isOver()) {
            assertTrue(++steps < 200_000, "the match ends");
            ComputerPlayer mind = (match.playerToAct() == match.players().get(0) ? ComputerPlayer.Skill.HARD
                    : ComputerPlayer.Skill.EASY).strategy();
            switch (match.phase()) {
                case AWAITING_ROLL -> match.roll();
                case AWAITING_MOVE -> match.move(mind.chooseMove(match.legalMoves(), match.level(), match.players(),
                        rng).piece());
                case SHOWING_SURPRISE -> match.acknowledgeSurprise();
                case CHOOSING_VICTIM -> match.chooseVictim(mind.chooseVictim(match.surprise().orElseThrow().victims(),
                        rng));
                case SHOWING_NOTICE -> match.acknowledgeNotice();
                default -> fail("unexpected phase " + match.phase());
            }
        }
    }

    /**
     * A tournament of four from its start to its champion.
     */
    @Test
    void aTournamentOfFourIsPlayedToItsChampion() {
        ControllerTestData.prepare();
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        App app = new App();
        LocalTournamentPanel setup = new LocalTournamentPanel();
        TournamentPanel bracket = new TournamentPanel();
        LocalTournamentController controller = new LocalTournamentController(app, setup, bracket);
        boolean activeBefore = controller.isActive();
        controller.open();
        // A problem of the players starts nothing.
        controller.localTournamentStartRequested(Game.Level.EASY, List.of(person("Islam", 0), person("islam", 1)));
        boolean activeWithProblem = controller.isActive();
        controller.localTournamentStartRequested(Game.Level.EASY, List.of(person("Islam", 0), person("Fahid", 1),
                computer("CPU 3", 2), computer("CPU 4", 3)));
        String line = bracket.headLine();
        String firstNote = bracket.nextWords();
        List<String> semiOne = bracket.rowsOf(4);
        List<String> semiTwo = bracket.rowsOf(5);

        // Game 1: Islam against Fahid, quit before its end; it is still to play.
        controller.tournamentPlayRequested();
        Game quit = app.matches.get(0);
        List<String> firstPlayers = quit.players().stream().map(Player::name).toList();
        boolean isGame = controller.isGame(quit);
        quit.quit();
        controller.finished(quit);
        controller.showBracket();
        String afterQuit = bracket.note();
        List<String> stillOpen = bracket.rowsOf(4);

        // Game 1 again, played to its end.
        controller.tournamentPlayRequested();
        Game first = app.matches.get(1);
        playToTheEnd(first);
        controller.finished(first);
        controller.showBracket();
        String winnerOne = first.winner().orElseThrow().name();
        String secondNote = bracket.nextWords();

        // Game 2: two computers; the players first say no to watching, then yes.
        app.yes = false;
        controller.tournamentPlayRequested();
        int matchesAfterNo = app.matches.size();
        app.yes = true;
        controller.tournamentPlayRequested();
        Game second = app.matches.get(2);
        boolean computers = second.players().stream().allMatch(Player::isComputer);
        playToTheEnd(second);
        controller.finished(second);
        controller.showBracket();
        String winnerTwo = second.winner().orElseThrow().name();

        // Back while the final is still to play: no closes nothing, the tournament goes on.
        app.yes = false;
        controller.tournamentClosed();
        boolean stillActive = controller.isActive();
        app.yes = true;

        // The final.
        controller.tournamentPlayRequested();
        Game last = app.matches.get(3);
        List<String> finalists = last.players().stream().map(Player::name).toList();
        // A match that is not of the tournament changes nothing.
        controller.finished(second);
        playToTheEnd(last);
        controller.finished(last);
        controller.showBracket();
        String champion = last.winner().orElseThrow().name();
        String lastNote = bracket.note();
        String championWords = bracket.championWords();
        controller.tournamentPlayRequested();
        int matchesAtEnd = app.matches.size();
        int questionsBefore = (int) app.did.stream().filter(each -> each.startsWith("asked")).count();
        controller.tournamentClosed();
        int questionsAfter = (int) app.did.stream().filter(each -> each.startsWith("asked")).count();
        assertAll(
                () -> assertFalse(activeBefore),
                () -> assertEquals("setup", app.did.get(0)),
                () -> assertFalse(activeWithProblem, "two players with the same name start no tournament"),
                () -> assertEquals("4 players, Easy. Every game is one against one and the winner moves on. The "
                        + "games are played here one after another.", line),
                () -> assertEquals(Assets.Texts.get("tournament.local.nextRibbon", "Islam", "Fahid").toUpperCase(),
                        firstNote),
                () -> assertEquals(List.of("ISLAM 0", "FAHID 0"), semiOne),
                () -> assertEquals(List.of("CPU 3 0", "CPU 4 0"), semiTwo),
                () -> assertEquals(List.of("Islam", "Fahid"), firstPlayers),
                () -> assertTrue(isGame),
                () -> assertEquals(Game.Level.EASY, quit.level()),
                () -> assertEquals("The game was not played to the end, so it is still to play", afterQuit),
                () -> assertEquals(List.of("ISLAM 0", "FAHID 0"), stillOpen),
                () -> assertEquals(Assets.Texts.get("tournament.local.nextRibbon", "CPU 3", "CPU 4").toUpperCase(),
                        secondNote),
                () -> assertEquals(2, matchesAfterNo, "no match starts when the players do not want to watch"),
                () -> assertTrue(computers),
                () -> assertEquals(ComputerPlayer.Skill.MEDIUM, second.players().get(0).computer().orElseThrow()),
                () -> assertTrue(stillActive),
                () -> assertEquals(List.of(winnerOne, winnerTwo), finalists),
                () -> assertEquals(champion + " is the champion!", lastNote),
                () -> assertTrue(championWords.startsWith("is " + champion + "."), championWords),
                () -> assertEquals(4, matchesAtEnd, "no game is left after the final"),
                () -> assertEquals(questionsBefore, questionsAfter, "a decided tournament closes without a question"),
                () -> assertFalse(controller.isActive()),
                () -> assertEquals("menu", app.did.get(app.did.size() - 1)));
    }

    /**
     * Back on the screen of the players leads to New Game; Back on the bracket of a running tournament asks first.
     */
    @Test
    void backFromBothScreens() {
        ControllerTestData.prepare();
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        App app = new App();
        LocalTournamentController controller = new LocalTournamentController(app, new LocalTournamentPanel(),
                new TournamentPanel());
        controller.localTournamentClosed();
        controller.localTournamentStartRequested(Game.Level.EASY, List.of(person("Islam", 0), person("Fahid", 1)));
        // The screens are built again (a new language): the tournament stays and shows on the new bracket.
        TournamentPanel rebuilt = new TournamentPanel();
        controller.onScreens(new LocalTournamentPanel(), rebuilt);
        List<String> onNewScreen = rebuilt.rowsOf(Tournament.FINAL);
        controller.tournamentClosed();
        assertAll(
                () -> assertEquals("new game", app.did.get(0)),
                () -> assertEquals(List.of("ISLAM 0", "FAHID 0"), onNewScreen),
                () -> assertEquals("asked: Close the tournament? It is not kept.", app.did.get(app.did.size() - 2)),
                () -> assertEquals("menu", app.did.get(app.did.size() - 1)),
                () -> assertFalse(controller.isActive()));
    }
}
