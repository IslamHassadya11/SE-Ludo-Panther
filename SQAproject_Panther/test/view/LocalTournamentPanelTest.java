package view;

import model.ComputerPlayer;
import model.Game;
import model.Player;
import model.Tournament;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JFrame;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the screen Tournament at this computer: two, four or eight players, each a person or the computer with
 * its strength and the color of the panther; the lists of the first games, where everybody plays exactly one game;
 * Shuffle; the problem next to Start tournament; and what Start tournament hands on. Also the bracket as it shows a
 * tournament played at this computer.
 */
class LocalTournamentPanelTest {

    private static final String[] NAMES = {"Islam", "Fahid", "Rami", "Ghazal", "Noa", "Dana", "Omar", "Yosef"};

    /** Keeps what the screen tells its listener, and checks the players as the model does. */
    private static final class Heard implements LocalTournamentPanel.Listener {
        private final List<String> said = new ArrayList<>();
        private Game.Level level;
        private List<Player.Setup> inGames = List.of();

        @Override
        public void localTournamentClosed() {
            said.add("closed");
        }

        @Override
        public void localTournamentStartRequested(Game.Level chosen, List<Player.Setup> players) {
            said.add("start");
            level = chosen;
            inGames = players;
        }

        @Override
        public List<Player.SetupProblem> localTournamentProblems(List<Player.Setup> players) {
            return Tournament.drawProblems(players);
        }
    }

    private static LocalTournamentPanel screen(Heard heard) {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        LocalTournamentPanel screen = new LocalTournamentPanel();
        screen.setListener(heard);
        return screen;
    }

    /**
     * The players, the level and the first games are chosen, and Start tournament hands the players on game by game.
     */
    @Test
    void thePlayersAndTheFirstGamesAreChosen() {
        Heard heard = new Heard();
        LocalTournamentPanel screen = screen(heard);
        int atFirst = screen.playerCount();
        Game.Level firstLevel = screen.level();
        List<String> emptyNames = screen.gameNames(0);
        ComponentFinder.named(screen, "localCupPlayers4").doClick();
        for (int i = 0; i < 4; i++) {
            screen.setPlayerName(i, NAMES[i]);
        }
        ComponentFinder.named(screen, "localCupComputer3").doClick();
        ComponentFinder.named(screen, "localCupStrength3_" + ComputerPlayer.Skill.HARD.ordinal()).doClick();
        screen.chooseInList("localCupColor0", 9);
        ComponentFinder.named(screen, "localCupLevelMEDIUM").doClick();
        List<String> inOrder = new ArrayList<>(screen.gameNames(0));
        inOrder.addAll(screen.gameNames(1));
        // Rami is chosen as the second player of game 1: Fahid, who was there, takes Rami's place in game 2.
        screen.chooseInList("localCupGame0b", 2);
        List<String> swapped = new ArrayList<>(screen.gameNames(0));
        swapped.addAll(screen.gameNames(1));
        ComponentFinder.named(screen, "localCupStart").doClick();
        List<String> started = heard.inGames.stream().map(Player.Setup::name).toList();
        ComponentFinder.named(screen, "localCupPerson3").doClick();
        String personAgain = screen.players().get(3).name();
        assertAll(
                () -> assertEquals(8, atFirst),
                () -> assertEquals(Game.Level.EASY, firstLevel),
                () -> assertEquals(List.of("Player 1", "Player 2"), emptyNames,
                        "a player without a name shows as Player and the number"),
                () -> assertEquals(4, screen.playerCount()),
                () -> assertEquals(List.of("Islam", "Fahid", "Rami", "CPU 4"), inOrder,
                        "the computer has its own name"),
                () -> assertEquals(List.of("Islam", "Rami", "Fahid", "CPU 4"), swapped),
                () -> assertEquals(List.of("start"), heard.said),
                () -> assertEquals(Game.Level.MEDIUM, heard.level),
                () -> assertEquals(List.of("Islam", "Rami", "Fahid", "CPU 4"), started),
                () -> assertEquals(ComputerPlayer.Skill.HARD, heard.inGames.get(3).computer()),
                () -> assertNull(heard.inGames.get(0).computer(), "a person"),
                () -> assertEquals(Player.Color.PRESETS.get(9), heard.inGames.get(0).color()),
                () -> assertEquals(Player.Color.PRESETS.get(2), heard.inGames.get(1).color(),
                        "Rami keeps the color of his row"),
                () -> assertEquals("Ghazal", personAgain, "the typed name comes back with Person"));
    }

    /**
     * A problem of the players shows next to Start tournament once it was pressed, and nothing starts; when it is
     * fixed the problem goes and the tournament starts. Shuffle mixes the players over the games and keeps
     * everybody in exactly one game. A level whose questions cannot be read cannot be chosen.
     */
    @Test
    void problemsShuffleAndLevels() {
        Heard heard = new Heard();
        LocalTournamentPanel screen = screen(heard);
        for (int i = 0; i < 8; i++) {
            screen.setPlayerName(i, NAMES[i]);
        }
        screen.setPlayerName(5, "islam");
        String before = screen.problem();
        ComponentFinder.named(screen, "localCupStart").doClick();
        String sameName = screen.problem();
        int startsWithProblem = heard.said.size();
        screen.setPlayerName(5, "Dana");
        String fixed = screen.problem();
        screen.setColor(6, Player.Color.PRESETS.get(0));
        String sameColor = screen.problem();
        screen.setColor(6, Player.Color.PRESETS.get(6));
        screen.shuffle(new SplittableRandom(11));
        List<String> mixed = new ArrayList<>();
        for (int game = 0; game < 4; game++) {
            mixed.addAll(screen.gameNames(game));
        }
        ComponentFinder.named(screen, "localCupStart").doClick();
        screen.setPlayableLevels(Set.of(Game.Level.EASY));
        AbstractButton hard = ComponentFinder.named(screen, "localCupLevelHARD");
        ComponentFinder.named(screen, "localCupPlayers2").doClick();
        List<String> two = screen.gameNames(0);

        JFrame frame = new JFrame();
        frame.setContentPane(Widgets.scrollWhenSmall(screen));
        frame.setSize(1280, 720);
        frame.validate();
        BufferedImage picture = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.getContentPane().paint(picture.getGraphics()));
        // A screen that needs more room than the window has is drawn smaller, never under FitPane.SMALLEST of its
        // size, and never scrolls; a window of 1280 by 720 leaves about 1264 by 680 under its title bar.
        java.awt.Dimension needed = screen.getPreferredSize();
        assertAll(
                () -> assertEquals("", before, "no problem shows before Start tournament was pressed"),
                () -> assertEquals("Players 1 and 6 are both named \"Islam\". Names must be different "
                        + "(upper/lower case does not count).", sameName),
                () -> assertEquals(0, startsWithProblem),
                () -> assertEquals("", fixed),
                () -> assertTrue(sameColor.startsWith("Players 1 and 7 both chose Green"), sameColor),
                () -> assertNotEquals(List.of(NAMES), mixed, "Shuffle changed the games"),
                () -> assertEquals(Set.of(NAMES), Set.copyOf(mixed), "everybody plays exactly one first game"),
                () -> assertEquals(List.of("start"), heard.said),
                () -> assertEquals(mixed, heard.inGames.stream().map(Player.Setup::name).toList()),
                () -> assertFalse(hard.isEnabled()),
                () -> assertEquals(List.of("Islam", "Fahid"), two, "a new number of players fills the games in order"),
                () -> assertTrue(needed.width * FitPane.SMALLEST <= 1264 && needed.height * FitPane.SMALLEST <= 680,
                        "the screen fits a window of 1280 by 720 without a scroll bar: " + needed));
    }

    /**
     * The bracket of a tournament played at this computer: the title and the line say so, only the next game is
     * marked, the key reads Play next game, nobody watches, the champion box promises no prize, and the box Look how
     * you did is not there.
     */
    @Test
    void theBracketOfATournamentAtThisComputer() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        List<Tournament.Entrant> entrants = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            entrants.add(new Tournament.Entrant(NAMES[i], Player.Color.PRESETS.get(i).rgb(), false));
        }
        Tournament cup = Tournament.drawn(Game.Level.MEDIUM, entrants);
        TournamentPanel screen = new TournamentPanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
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
                heard.add("watch");
            }
        });
        Tournament.Snapshot first = cup.snapshot();
        screen.showLocal(first, first.current(), "Next: Islam against Fahid");
        AbstractButton play = ComponentFinder.named(screen, "tournamentPlay");
        AbstractButton watch = ComponentFinder.named(screen, "tournamentWatch");
        AbstractButton start = ComponentFinder.named(screen, "tournamentStart");
        String line = screen.headLine();
        String key = play.getText();
        boolean onlyPlay = play.isVisible() && play.isEnabled() && !watch.isVisible() && !start.isVisible();
        int round = screen.markedRound();
        List<String> firstGame = screen.rowsOf(4);
        String prize = screen.championWords();
        String note = screen.note();
        play.doClick();
        BufferedImage picture = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        cup.score(4, 4, 1);
        cup.decide(4, first.bouts().get(4).a(), false);
        cup.score(5, 2, 4);
        cup.decide(5, first.bouts().get(5).b(), false);
        cup.score(Tournament.FINAL, 4, 3);
        cup.decide(Tournament.FINAL, first.bouts().get(4).a(), false);
        Tournament.Snapshot end = cup.snapshot();
        screen.showLocal(end, end.current(), "");
        String champion = screen.championWords();
        List<String> lastGame = screen.rowsOf(Tournament.FINAL);
        boolean nothingLeft = play.isVisible() && !play.isEnabled();
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        // The same screen shows an online tournament again with its own words.
        screen.show("4821", first, 0, false, true, List.of(), "");
        String onlineKey = play.getText();
        assertAll(
                () -> assertEquals("4 players, Medium. Every game is one against one and the winner moves on. The "
                        + "games are played here one after another.", line),
                () -> assertEquals("Play next game", key),
                () -> assertTrue(onlyPlay),
                () -> assertEquals(1, round, "four players begin with the semi finals"),
                () -> assertEquals(List.of("ISLAM 0", "FAHID 0"), firstGame),
                () -> assertTrue(prize.startsWith("is the winner of the final."), prize),
                () -> assertEquals("Next: Islam against Fahid", note),
                () -> assertEquals(List.of("play"), heard),
                () -> assertTrue(champion.startsWith("is Islam."), champion),
                () -> assertTrue(nothingLeft),
                () -> assertEquals(List.of("ISLAM 4", "GHAZAL 3"), lastGame),
                () -> assertEquals("Play my game", onlineKey));
    }
}
