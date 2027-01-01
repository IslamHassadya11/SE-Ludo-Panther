package model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the two extra ways to play a match: two teams of two (teammates do not eat each other, and the team that is
 * home first wins) and elimination (every four minutes the player who walked the fewest squares goes out; the last
 * player left wins, or the first who brings all four panthers home).
 */
class GameModesTest {

    private static final Board.Seat[] FOUR = Board.Seat.values();

    /**
     * Brings every panther of a player home except, if asked, the first one.
     */
    private static void bringHome(Player player, boolean keepFirst) {
        for (int i = keepFirst ? 1 : 0; i < player.pieces().size(); i++) {
            Piece piece = player.pieces().get(i);
            piece.setProgress(piece.lastIndex());
        }
    }

    /**
     * A classic match has no teams, nobody goes out, and its mode cannot be changed once it began.
     */
    @Test
    void aClassicMatchHasNoTeamsAndNoElimination() {
        GameFixtures.MutableClock clock = new GameFixtures.MutableClock();
        Game game = GameFixtures.game(new ScriptedDice().steps(3), clock, FOUR);
        assertEquals(Game.Mode.CLASSIC, game.mode());
        assertNotEquals(game.team(game.players().get(0)), game.team(game.players().get(2)));
        clock.advance(Duration.ofMinutes(30));
        assertTrue(game.eliminateIfDue().isEmpty());
        assertTrue(game.timeToNextElimination().isEmpty());
        assertTrue(game.winningTeam().isEmpty());
        game.roll();
        assertThrows(IllegalStateException.class, () -> game.playing(Game.Mode.ELIMINATION));
    }

    /**
     * The two teams are the first and third player against the second and fourth.
     */
    @Test
    void theTeamsSitInOppositeCorners() {
        Game game = GameFixtures.game(new ScriptedDice().steps(3), FOUR).playing(Game.Mode.TEAMS);
        List<Player> players = game.players();
        assertEquals(game.team(players.get(0)), game.team(players.get(2)));
        assertEquals(game.team(players.get(1)), game.team(players.get(3)));
        assertNotEquals(game.team(players.get(0)), game.team(players.get(1)));
    }

    /**
     * Two teams need four players: a match of two players cannot be played in teams.
     */
    @Test
    void twoPlayersCannotPlayInTeams() {
        assertThrows(IllegalArgumentException.class, () -> GameFixtures.game(new ScriptedDice().steps(3),
                Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT).playing(Game.Mode.TEAMS));
    }

    /**
     * A panther that lands on a teammate's panther does not eat it; it does eat an opponent's.
     */
    @Test
    void teammatesDoNotEatEachOther() {
        for (boolean teammate : new boolean[]{true, false}) {
            Game game = GameFixtures.game(new ScriptedDice().steps(3), FOUR).playing(Game.Mode.TEAMS);
            Player mover = game.currentPlayer();
            int index = game.players().indexOf(mover);
            Player other = game.players().get((index + (teammate ? 2 : 1)) % 4);
            Piece piece = mover.pieces().get(0);
            Piece victim = other.pieces().get(0);
            int landing = GameFixtures.regularIndexFrom(piece, 20);
            piece.setProgress(landing - 3);
            GameFixtures.place(victim, piece.path().get(landing));
            game.roll();
            Move.Result result = game.move(piece);
            assertEquals(teammate ? 0 : 1, result.captured().size(), teammate ? "a teammate" : "an opponent");
            assertEquals(teammate, victim.isOnBoard());
            assertEquals(teammate ? 0 : 1, game.stats().captures(mover));
        }
    }

    /**
     * The match of two teams goes on after one player is home and ends when that player's teammate is home too: that
     * team wins and its two players rank first.
     */
    @Test
    void theTeamThatIsHomeFirstWins() {
        Game game = GameFixtures.game(new ScriptedDice().steps(1, 1), FOUR).playing(Game.Mode.TEAMS);
        Player first = game.currentPlayer();
        int index = game.players().indexOf(first);
        Player mate = game.players().get((index + 2) % 4);
        bringHome(mate, false);
        bringHome(first, true);
        Piece last = first.pieces().get(0);
        last.setProgress(last.lastIndex() - 1);
        assertTrue(game.winningTeam().isEmpty());
        game.roll();
        game.move(last);
        assertTrue(game.isOver());
        assertEquals(game.team(first), game.winningTeam().orElseThrow());
        assertEquals(java.util.Set.of(first, mate), java.util.Set.copyOf(game.ranking().subList(0, 2)));
        assertEquals(4, game.ranking().size());
    }

    /**
     * One player of a team who is home does not end the match: the teammate still has to come home.
     */
    @Test
    void onePlayerHomeDoesNotWinForTheTeam() {
        Game game = GameFixtures.game(new ScriptedDice().steps(1, 3), FOUR).playing(Game.Mode.TEAMS);
        Player first = game.currentPlayer();
        bringHome(first, true);
        Piece last = first.pieces().get(0);
        last.setProgress(last.lastIndex() - 1);
        game.roll();
        game.move(last);
        assertFalse(game.isOver());
        assertTrue(game.winningTeam().isEmpty());
        assertNotSame(first, game.currentPlayer());
    }

    /**
     * Nobody goes out before four minutes of play. Then the player who walked the fewest squares goes out: the
     * panthers leave the board, the turns are skipped, and the next player goes out four minutes later.
     */
    @Test
    void theSlowestPlayerGoesOutEveryFourMinutes() {
        GameFixtures.MutableClock clock = new GameFixtures.MutableClock();
        Game game = GameFixtures.game(new ScriptedDice().steps(3, 2), clock, FOUR).playing(Game.Mode.ELIMINATION);
        Player first = game.currentPlayer();
        Piece piece = first.pieces().get(0);
        piece.setProgress(GameFixtures.regularIndexFrom(piece, 20));
        game.roll();
        game.move(piece);
        assertEquals(Game.ELIMINATION_INTERVAL, game.timeToNextElimination().orElseThrow());
        clock.advance(Duration.ofMinutes(3).plusSeconds(59));
        assertTrue(game.eliminateIfDue().isEmpty(), "not yet");
        assertEquals(Duration.ofSeconds(1), game.timeToNextElimination().orElseThrow());
        assertSame(first, game.eliminationOrder().get(0), "the player who walked is the safest");

        clock.advance(Duration.ofSeconds(1));
        Player nextOut = game.eliminationOrder().get(3);
        Piece onBoard = nextOut.pieces().get(0);
        onBoard.setProgress(5);
        Player out = game.eliminateIfDue().orElseThrow();
        assertSame(nextOut, out);
        assertNotSame(first, out);
        assertEquals(List.of(out), game.eliminated());
        assertFalse(onBoard.isOnBoard(), "the panthers left the board");
        assertNotSame(out, game.currentPlayer());
        assertEquals(Game.ELIMINATION_INTERVAL, game.timeToNextElimination().orElseThrow());
        assertEquals(3, game.eliminationOrder().size());
        assertTrue(game.eliminateIfDue().isEmpty(), "the next one four minutes later");
        assertFalse(game.isOver());
    }

    /**
     * The last player left wins an elimination match; the players who went out rank behind, the last one out first.
     */
    @Test
    void theLastPlayerLeftWins() {
        GameFixtures.MutableClock clock = new GameFixtures.MutableClock();
        Game game = GameFixtures.game(new ScriptedDice().steps(3), clock, Board.Seat.TOP_LEFT, Board.Seat.TOP_RIGHT,
                Board.Seat.BOTTOM_RIGHT).playing(Game.Mode.ELIMINATION);
        clock.advance(Game.ELIMINATION_INTERVAL);
        Player firstOut = game.eliminateIfDue().orElseThrow();
        clock.advance(Game.ELIMINATION_INTERVAL);
        Player secondOut = game.eliminateIfDue().orElseThrow();
        assertTrue(game.isOver());
        Player winner = game.winner().orElseThrow();
        assertEquals(List.of(winner, secondOut, firstOut), game.ranking());
        assertTrue(game.timeToNextElimination().isEmpty());
    }

    /**
     * The first player who brings all four panthers home wins an elimination match at once.
     */
    @Test
    void theFirstPlayerHomeWinsAnEliminationMatch() {
        Game game = GameFixtures.game(new ScriptedDice().steps(1), FOUR).playing(Game.Mode.ELIMINATION);
        Player first = game.currentPlayer();
        bringHome(first, true);
        Piece last = first.pieces().get(0);
        last.setProgress(last.lastIndex() - 1);
        game.roll();
        game.move(last);
        assertTrue(game.isOver());
        assertSame(first, game.winner().orElseThrow());
        assertEquals(4, game.ranking().size());
    }

    /**
     * A player does not go out in the middle of a move: only once the game waits for a roll again.
     */
    @Test
    void nobodyGoesOutInTheMiddleOfAMove() {
        GameFixtures.MutableClock clock = new GameFixtures.MutableClock();
        Game game = GameFixtures.game(new ScriptedDice().steps(6, 2), clock, FOUR).playing(Game.Mode.ELIMINATION);
        clock.advance(Game.ELIMINATION_INTERVAL);
        game.roll();
        assertEquals(Game.Phase.AWAITING_MOVE, game.phase());
        assertTrue(game.eliminateIfDue().isEmpty());
        game.move(game.legalMoves().get(0).piece());
        assertEquals(Game.Phase.AWAITING_ROLL, game.phase());
        assertTrue(game.eliminateIfDue().isPresent());
    }

    /**
     * A match that is created for two teams puts both partners in the color of their team, the color of the team's
     * first player.
     */
    @Test
    void partnersPlayInTheColorOfTheirTeam() {
        Player.Color green = Player.Color.PRESETS.get(0);
        Player.Color orange = Player.Color.PRESETS.get(6);
        Game game = teamGame(fourInGreenAndOrange());
        assertAll(
                () -> assertEquals(Game.Mode.TEAMS, game.mode()),
                () -> assertEquals(List.of(green, orange, green, orange),
                        game.players().stream().map(Player::color).toList()),
                () -> assertEquals(List.of("Lea", "Dana", "Omar", "Rami"),
                        game.players().stream().map(Player::name).toList()),
                () -> assertEquals(green, game.teamColor(0)),
                () -> assertEquals(orange, game.teamColor(1)));
    }

    /**
     * Before the players choose, the two teams are pink and blue.
     */
    @Test
    void theTeamsArePinkAndBlueAtFirst() {
        assertEquals("Pink", Game.defaultTeamColor(0).name());
        assertEquals("Blue", Game.defaultTeamColor(1).name());
    }

    /**
     * Players in the colors of their teams pass the check of the setup of a team match, where two partners share a
     * color; the same players would be refused in a match without teams.
     */
    @Test
    void partnersMayShareAColorOnlyInATeamMatch() {
        List<Player.Setup> colored = Game.inTeamColors(fourInGreenAndOrange());
        assertTrue(Player.setupProblems(colored, true).isEmpty());
        assertEquals(2, Player.setupProblems(colored, false).stream()
                .filter(problem -> problem.kind() == Player.SetupProblem.Kind.SAME_COLOR).count());
    }

    /**
     * Any two colors can be the team colors, as long as the two teams can be told apart, and a team match needs
     * four players.
     */
    @Test
    void aTeamMatchNeedsTwoColorsAndFourPlayers() {
        Player.Color green = Player.Color.PRESETS.get(0);
        List<Player.Setup> oneColor = List.of(new Player.Setup("Lea", green), new Player.Setup("Dana", green),
                new Player.Setup("Omar", green), new Player.Setup("Rami", green));
        assertThrows(IllegalArgumentException.class, () -> teamGame(oneColor));
        assertThrows(IllegalArgumentException.class, () -> teamGame(fourInGreenAndOrange().subList(0, 3)));
    }

    /**
     * Four players for a team match: the first chose green, the second orange, and their partners chose other colors.
     */
    private static List<Player.Setup> fourInGreenAndOrange() {
        return List.of(new Player.Setup("Lea", Player.Color.PRESETS.get(0)),
                new Player.Setup("Dana", Player.Color.PRESETS.get(6)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(2)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(3)));
    }

    /**
     * A match of the given players that is created for two teams.
     */
    private static Game teamGame(List<Player.Setup> setups) {
        return new Game(Game.Level.EASY, GameFixtures.easyBoard(), setups, new ScriptedDice().steps(3),
                new ScriptedDice().steps(3), difficulty -> {
                    throw new IllegalStateException("No questions in this match");
                }, () -> Surprise.EXTRA_ROLL, GameFixtures.FIRST_IN_ORDER, new GameFixtures.MutableClock(),
                Game.Mode.TEAMS);
    }
}
