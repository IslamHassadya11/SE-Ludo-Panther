package controller;

import model.Game;
import model.PlayerAccounts;
import model.RoomMessages;
import model.Shop;
import model.Tournament;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of an online tournament over a real connection on this computer: players come in and the host starts, the
 * players of the game being played sit down in its room and play it with the questions of one of them, another
 * player watches the same game without a seat, the server itself knows the score and the winner, a player who
 * leaves a game loses it, a player who does not enter in time loses too, and the champion gets the prize.
 */
class TournamentServerTest {

    @TempDir
    Path folder;

    private RoomServerController server;
    private PlayerAccounts accounts;
    private String address;
    private final List<RoomClientController> clients = new ArrayList<>();

    @BeforeEach
    void startServer() throws Exception {
        accounts = new PlayerAccounts(folder, 1000, new SecureRandom(), Clock.systemUTC());
        server = new RoomServerController("127.0.0.1", 0, accounts);
        address = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void stopServer() {
        clients.forEach(RoomClientController::leave);
        server.stop();
    }

    private OnlineBots.Bot sit(TournamentClient.Place place) throws Exception {
        RoomClientController client = TournamentClient.play(place);
        clients.add(client);
        return new OnlineBots.Bot(client);
    }

    private static void startGame(OnlineBots.Bot first, OnlineBots.Bot second) {
        assertTrue(first.await(() -> first.count(RoomMessages.Type.JOINED) == 2, 20_000));
        assertTrue(second.await(() -> second.count(RoomMessages.Type.JOINED) == 2, 20_000));
        first.client.send("start", RoomMessages.values("questions",
                model.OnlineMatch.encodeQuestions(OnlineBots.questions())));
    }

    /**
     * Three players, two of them logged in. The quarter finals are free passes; the first semi final is played by
     * two bots while the third player watches it from the middle on; the server knows the result. In the final one
     * player leaves the game: the other one is the champion and, being logged in, gets 200 coins and the golden
     * panther.
     */
    @Test
    void aTournamentFromTheFirstPlayerToThePrize() throws Exception {
        String islamVisit = accounts.register("Islam", "long enough for all".toCharArray()).token();
        String danaVisit = accounts.register("Dana", "long enough for all".toCharArray()).token();
        TournamentClient.Entered islam = TournamentClient.create(address, "Islam", 0x2EE66B, Game.Level.EASY,
                islamVisit);
        TournamentClient.Entered rami = TournamentClient.join(address, islam.place().code(), "Rami", 0x3D9BFF, "");
        RoomClientController.Refused twice = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.join(address, islam.place().code(), "rami", 0x3D9BFF, ""));
        RoomClientController.Refused unknown = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.join(address, "ZZZZ", "Omar", 0x3D9BFF, ""));
        TournamentClient.Entered dana = TournamentClient.join(address, islam.place().code(), "Dana", 0xFF4D5E,
                danaVisit);
        RoomClientController.Refused notHost = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.start(rami.place()));
        TournamentClient.State gathering = TournamentClient.state(dana.place());
        RoomClientController.Refused early = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.play(islam.place()));

        TournamentClient.State started = TournamentClient.start(islam.place());
        TournamentClient.State forRami = TournamentClient.state(rami.place());
        RoomClientController.Refused notMine = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.play(rami.place()));

        // The first semi final: Islam against Dana.
        OnlineBots.Bot islamBot = sit(islam.place());
        OnlineBots.Bot danaBot = sit(dana.place());
        RoomClientController again = TournamentClient.play(islam.place());
        startGame(islamBot, danaBot);
        assertTrue(islamBot.await(() -> islamBot.match != null && islamBot.match.handled() >= 12, 30_000));
        // Rami comes to watch in the middle of the game, without a seat.
        TournamentClient.State mid = TournamentClient.state(rami.place());
        RoomClientController watching = TournamentClient.watch(rami.place(), mid.watchable().get(0));
        clients.add(watching);
        OnlineBots.Bot watcher = new OnlineBots.Bot(watching);
        watcher.silent = true;
        assertTrue(islamBot.await(() -> islamBot.match.game().isOver(), 120_000), "the game is played to the end");
        assertTrue(danaBot.await(() -> danaBot.match.game().isOver(), 20_000));
        assertTrue(watcher.await(() -> watcher.match != null && watcher.match.game().isOver(), 20_000));
        boolean islamWon = islamBot.match.game().winner().orElseThrow().name().equals("Islam");
        int winnerHome = islamBot.match.game().winner().orElseThrow().finishedCount();
        TournamentClient.State afterSemi = TournamentClient.state(rami.place());
        Tournament.Bout semi = afterSemi.bracket().bouts().get(4);
        islamBot.client.leave();
        danaBot.client.leave();

        // The final: the winner against Rami, who leaves the game after it started.
        TournamentClient.Place winner = islamWon ? islam.place() : dana.place();
        OnlineBots.Bot winnerBot = sit(winner);
        OnlineBots.Bot ramiBot = sit(rami.place());
        winnerBot.silent = true;
        ramiBot.silent = true;
        startGame(winnerBot, ramiBot);
        assertTrue(ramiBot.await(() -> ramiBot.match != null, 20_000));
        ramiBot.client.leave();
        assertTrue(winnerBot.await(() -> winnerBot.count(RoomMessages.Type.LEFT) == 1, 20_000));
        TournamentClient.State end = TournamentClient.state(winner);
        PlayerAccounts.Profile champion = accounts.profile(islamWon ? islamVisit : danaVisit).orElseThrow();
        PlayerAccounts.Profile other = accounts.profile(islamWon ? danaVisit : islamVisit).orElseThrow();
        TournamentClient.leave(winner);
        RoomClientController.Refused left = assertThrows(RoomClientController.Refused.class,
                () -> TournamentClient.state(winner));
        assertAll(
                () -> assertEquals("sameName", twice.reason()),
                () -> assertEquals("unknown", unknown.reason()),
                () -> assertEquals("notAllowed", notHost.reason()),
                () -> assertEquals(Tournament.Stage.GATHERING, gathering.bracket().stage()),
                () -> assertEquals(3, gathering.bracket().present()),
                () -> assertEquals(-1, gathering.bout()),
                () -> assertEquals("notYours", early.reason()),
                () -> assertEquals(4, started.bout(), "three players: the first real game is a semi final"),
                () -> assertTrue(started.mine()),
                () -> assertFalse(started.in()),
                () -> assertTrue(started.secondsLeft() > 0),
                () -> assertTrue(started.watchable().isEmpty(), "a player of the game needs no key to watch"),
                () -> assertEquals(1, started.games().size()),
                () -> assertFalse(forRami.mine()),
                () -> assertEquals(1, forRami.watchable().size(), "a player who waits can watch the game"),
                () -> assertEquals(started.room(), forRami.watchable().get(0).room()),
                () -> assertEquals("notYours", notMine.reason()),
                () -> assertEquals(islamBot.client.seat(), again.seat(), "asking again gives the same seat"),
                () -> assertTrue(mid.watchable().get(0).events() > 12,
                        "the watcher is told how much happened already"),
                () -> assertTrue(afterSemi.bracket().log().stream().anyMatch(entry -> entry.bout() == 4
                        && entry.kind() == Tournament.Happening.BEAT && entry.who() == (islamWon ? 0 : 2)),
                        "the log of the tournament tells who won the semi final"),
                () -> assertTrue(afterSemi.bracket().log().stream().anyMatch(entry -> entry.bout() == 4
                        && entry.kind() == Tournament.Happening.HOME), "and the big moments of that game"),
                () -> assertEquals(islamBot.digest(), watcher.digest(), "the watcher saw the same game"),
                () -> assertEquals(Tournament.BoutState.DONE, semi.state()),
                () -> assertFalse(semi.walkover()),
                () -> assertEquals(islamWon ? 0 : 2, semi.winner(), "the server knows the winner itself"),
                () -> assertEquals(winnerHome, islamWon ? semi.homeA() : semi.homeB()),
                () -> assertEquals(Tournament.FINAL, afterSemi.bout()),
                () -> assertEquals(Tournament.Stage.DONE, end.bracket().stage()),
                () -> assertTrue(end.bracket().bouts().get(Tournament.FINAL).walkover()),
                () -> assertEquals(islamWon ? "Islam" : "Dana", end.bracket().champion().orElseThrow().name()),
                () -> assertEquals(Tournament.CHAMPION_COINS, champion.coins()),
                () -> assertTrue(champion.owned().contains(Tournament.CHAMPION_ITEM)),
                () -> assertTrue(Shop.find(Tournament.CHAMPION_ITEM).isPresent()),
                () -> assertEquals(0, other.coins()),
                () -> assertEquals("unknown", left.reason(), "a player who left is not told any more"));
    }

    /**
     * A player who does not enter the game in time loses it to the one who sat down; a tournament whose players all
     * stopped asking ends and is removed later.
     */
    @Test
    void aPlayerWhoDoesNotEnterInTimeLoses() throws Exception {
        TournamentClient.Entered islam = TournamentClient.create(address, "Islam", 0x2EE66B, Game.Level.EASY, "");
        TournamentClient.Entered rami = TournamentClient.join(address, islam.place().code(), "Rami", 0x3D9BFF, "");
        TournamentClient.State started = TournamentClient.start(islam.place());
        long now = System.currentTimeMillis();
        // The room of the game waits for its players: the housekeeping leaves it alone while nobody sat down yet.
        server.tidyAt(now + 1_000);
        OnlineBots.Bot ramiBot = sit(rami.place());
        assertTrue(ramiBot.await(() -> ramiBot.count(RoomMessages.Type.JOINED) == 1, 20_000));
        server.tidyAt(now + RoomServerController.ROOM_LINGER_MILLIS + 10_000);
        Thread.sleep(300);
        boolean roomKept = !ramiBot.gone && server.roomCount() == 1;
        server.tidyTournaments(now + Tournament.ENTER_SECONDS * 1000L - 5_000);
        TournamentClient.State waiting = TournamentClient.state(rami.place());
        server.tidyTournaments(now + Tournament.ENTER_SECONDS * 1000L + 5_000);
        TournamentClient.State end = TournamentClient.state(rami.place());
        int before = server.tournamentCount();
        server.tidyTournaments(now + RoomServerController.CUP_LINGER_MILLIS + 200_000);
        int after = server.tournamentCount();
        assertAll(
                () -> assertEquals(Tournament.FINAL, started.bout(), "two players meet in the final"),
                () -> assertTrue(roomKept, "the room of the game is kept while its players come in"),
                () -> assertEquals(Tournament.Stage.PLAYING, waiting.bracket().stage()),
                () -> assertTrue(waiting.in()),
                () -> assertEquals(Tournament.Stage.DONE, end.bracket().stage()),
                () -> assertEquals("Rami", end.bracket().champion().orElseThrow().name()),
                () -> assertTrue(end.bracket().bouts().get(Tournament.FINAL).walkover()),
                () -> assertEquals(0, ramiBot.count(RoomMessages.Type.START)),
                () -> assertEquals(1, before),
                () -> assertEquals(0, after));
    }
}
