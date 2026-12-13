package controller;

import model.Game;
import model.OnlineMatch;
import model.Player;
import model.RoomMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the room server together with its clients, over a real connection on this computer: players without a
 * screen ({@link OnlineTestBots.Bot}) create a room, join it and play whole matches through it.
 */
class RoomServerControllerTest {

    private static final long WAIT_MILLIS = 20_000;
    private static final long MATCH_MILLIS = 180_000;

    private RoomServerController server;
    private String address;
    private final List<RoomClientController> clients = new ArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = new RoomServerController("127.0.0.1", 0);
        address = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void stopServer() {
        clients.forEach(RoomClientController::leave);
        server.stop();
    }

    private OnlineTestBots.Bot host(String name) throws Exception {
        RoomClientController client = RoomClientController.create(address, name);
        clients.add(client);
        return new OnlineTestBots.Bot(client);
    }

    private OnlineTestBots.Bot guest(OnlineTestBots.Bot host, String name) throws Exception {
        RoomClientController client = RoomClientController.join(address, host.client.code(), name);
        clients.add(client);
        return new OnlineTestBots.Bot(client);
    }

    private OnlineTestBots.Bot matched(String name, int size, Game.Level level) throws Exception {
        RoomClientController client = RoomClientController.match(address, name, size, level.name());
        clients.add(client);
        return new OnlineTestBots.Bot(client);
    }

    private static void start(OnlineTestBots.Bot host, Game.Level level) {
        host.client.send("level", RoomMessages.values("level", level.name()));
        host.client.send("start", RoomMessages.values("questions", OnlineMatch.encodeQuestions(OnlineTestBots.questions())));
    }

    private static String refusal(ThrowingCall call) throws Exception {
        try {
            call.run();
            return "accepted";
        } catch (RoomClientController.Refused ex) {
            return ex.reason();
        }
    }

    private interface ThrowingCall {
        void run() throws Exception;
    }

    @Test
    void aRoomGetsACodeAndTheHostSitsInSeatZero() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        assertEquals(RoomMessages.CODE_LENGTH, host.client.code().length());
        assertTrue(host.client.code().chars().allMatch(c -> RoomMessages.CODE_ALPHABET.indexOf(c) >= 0));
        assertEquals(0, host.client.seat());
        assertTrue(host.await(() -> host.count(RoomMessages.Type.JOINED) == 1, WAIT_MILLIS));
        assertEquals("Dana", host.events.get(0).get("name"));
        assertEquals(1, server.roomCount());
    }

    @Test
    void friendsJoinWithTheCodeAndEveryoneSeesEveryone() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        OnlineTestBots.Bot omar = guest(host, "Omar");
        // The code is accepted the way people type it: small letters and spaces.
        RoomClientController typed = RoomClientController.join(address, " " + host.client.code().toLowerCase() + " ", "Lea");
        clients.add(typed);
        OnlineTestBots.Bot lea = new OnlineTestBots.Bot(typed);
        assertEquals(1, omar.client.seat());
        assertEquals(2, lea.client.seat());
        for (OnlineTestBots.Bot bot : List.of(host, omar, lea)) {
            assertTrue(bot.await(() -> bot.count(RoomMessages.Type.JOINED) == 3, WAIT_MILLIS));
            assertEquals(List.of("Dana", "Omar", "Lea"), bot.events.stream()
                    .filter(e -> e.type() == RoomMessages.Type.JOINED).map(e -> e.get("name")).toList());
        }
    }

    @Test
    void aRoomRefusesWhoMayNotJoin() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        String code = host.client.code();
        assertEquals("unknown", refusal(() -> RoomClientController.join(address, "ZZZZ", "Omar")));
        assertEquals("sameName", refusal(() -> RoomClientController.join(address, code, "dana")));
        assertEquals("name", refusal(() -> RoomClientController.join(address, code, "   ")));
        assertEquals("name", refusal(() -> RoomClientController.join(address, code, "ElevenChars")));
        assertEquals("name", refusal(() -> RoomClientController.join(address, code, "Omar!")));
        guest(host, "Omar");
        guest(host, "Lea");
        guest(host, "Noa");
        assertEquals("full", refusal(() -> RoomClientController.join(address, code, "Fifth")));
        start(host, Game.Level.EASY);
        assertTrue(host.await(() -> host.match != null, WAIT_MILLIS));
        assertEquals("started", refusal(() -> RoomClientController.join(address, code, "Late")));
    }

    @Test
    void onlyTheHostStartsAndNotAlone() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        host.client.send("start", RoomMessages.values("questions", ""));
        // The request is sent in the background; it must reach the server while the host is still alone.
        Thread.sleep(500);
        OnlineTestBots.Bot omar = guest(host, "Omar");
        assertTrue(omar.await(() -> omar.count(RoomMessages.Type.JOINED) == 2, WAIT_MILLIS));
        assertNull(host.match, "one player cannot start a match");
        omar.client.send("start", RoomMessages.values("questions", ""));
        omar.client.send("level", RoomMessages.values("level", "HARD"));
        host.client.send("level", RoomMessages.values("level", "MEDIUM"));
        assertTrue(omar.await(() -> omar.count(RoomMessages.Type.LEVEL) == 1, WAIT_MILLIS));
        assertNull(omar.match, "a guest cannot start the match");
        assertEquals("MEDIUM", omar.events.stream().filter(e -> e.type() == RoomMessages.Type.LEVEL).findFirst()
                .orElseThrow().get("level"), "only the host chooses the level");
    }

    @Test
    void threeFriendsPlayTheSameMatchToItsEnd() throws Exception {
        OnlineTestBots.Bot dana = host("Dana");
        OnlineTestBots.Bot omar = guest(dana, "Omar");
        OnlineTestBots.Bot lea = guest(dana, "Lea");
        start(dana, Game.Level.MEDIUM);
        List<OnlineTestBots.Bot> bots = List.of(dana, omar, lea);
        for (OnlineTestBots.Bot bot : bots) {
            assertTrue(bot.await(() -> bot.match != null && bot.match.game().isOver(), MATCH_MILLIS),
                    "the match is played to its end");
        }
        for (OnlineTestBots.Bot bot : bots) {
            assertEquals(dana.digest(), bot.digest(), "every computer shows the same game");
            assertEquals(names(dana.match.game().ranking()), names(bot.match.game().ranking()));
            assertEquals(Game.Level.MEDIUM, bot.match.game().level());
            assertEquals(List.of("Dana", "Omar", "Lea"), names(bot.match.game().players()));
        }
        assertTrue(dana.match.handled() > 100);
    }

    @Test
    void theComputerPlaysForAPlayerWhoLeft() throws Exception {
        OnlineTestBots.Bot dana = host("Dana");
        OnlineTestBots.Bot omar = guest(dana, "Omar");
        OnlineTestBots.Bot lea = guest(dana, "Lea");
        start(dana, Game.Level.EASY);
        assertTrue(lea.await(() -> lea.match != null && lea.match.handled() >= 30, MATCH_MILLIS));
        lea.client.leave();
        for (OnlineTestBots.Bot bot : List.of(dana, omar)) {
            assertTrue(bot.await(() -> bot.count(RoomMessages.Type.LEFT) == 1, WAIT_MILLIS));
            assertTrue(bot.await(() -> bot.match.game().isOver(), MATCH_MILLIS),
                    "the match goes on without the player who left");
            assertTrue(bot.match.isAbsent(bot.match.playerAt(2).orElseThrow()));
        }
        assertEquals(dana.digest(), omar.digest());
        assertEquals(3, dana.match.game().ranking().size(), "the player who left still gets a place");
    }

    @Test
    void theRoomClosesWhenTheHostLeavesBeforeTheStart() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        OnlineTestBots.Bot omar = guest(host, "Omar");
        assertTrue(omar.await(() -> omar.count(RoomMessages.Type.JOINED) == 2, WAIT_MILLIS));
        host.client.leave();
        assertTrue(omar.await(() -> omar.count(RoomMessages.Type.CLOSED) == 1, WAIT_MILLIS));
        assertEquals("unknown", refusal(() -> RoomClientController.join(address, omar.client.code(), "Lea")));
    }

    @Test
    void aGuestWhoLeavesBeforeTheStartFreesTheSeat() throws Exception {
        OnlineTestBots.Bot host = host("Dana");
        OnlineTestBots.Bot omar = guest(host, "Omar");
        guest(host, "Lea");
        guest(host, "Noa");
        omar.client.leave();
        assertTrue(host.await(() -> host.count(RoomMessages.Type.LEFT) == 1, WAIT_MILLIS));
        OnlineTestBots.Bot again = guest(host, "Omar");
        start(host, Game.Level.EASY);
        assertTrue(again.await(() -> again.match != null, WAIT_MILLIS));
        assertEquals(List.of("Dana", "Lea", "Noa", "Omar"), names(again.match.game().players()));
        assertEquals(4, again.client.seat());
        assertEquals("Omar", again.match.playerAt(4).orElseThrow().name());
    }

    @Test
    void twoActionsForTheSameMomentBecomeOne() throws Exception {
        OnlineTestBots.Bot dana = host("Dana");
        OnlineTestBots.Bot omar = guest(dana, "Omar");
        dana.silent = true;
        omar.silent = true;
        start(dana, Game.Level.EASY);
        assertTrue(omar.await(() -> omar.match != null, WAIT_MILLIS));
        String roll = new OnlineMatch.Command(OnlineMatch.Action.ROLL).encode();
        dana.client.send("command", RoomMessages.values("c", roll, "n", "0", "h", ""));
        omar.client.send("command", RoomMessages.values("c", roll, "n", "0", "h", ""));
        dana.client.send("command", RoomMessages.values("c", roll, "n", "0", "h", ""));
        dana.client.send("command", RoomMessages.values("c", roll, "n", "5", "h", ""));
        assertTrue(dana.await(() -> dana.count(RoomMessages.Type.COMMAND) >= 1, WAIT_MILLIS));
        dana.client.send("level", RoomMessages.values("level", "HARD"));
        Thread.sleep(600);
        assertEquals(1, dana.count(RoomMessages.Type.COMMAND), "the room keeps one action for one moment");
        assertEquals(1, omar.count(RoomMessages.Type.COMMAND));
        assertEquals(0, dana.count(RoomMessages.Type.LEVEL) - 1, "the level was chosen once, before the start");
    }

    @Test
    void aStrangerCannotActInARoom() throws Exception {
        OnlineTestBots.Bot dana = host("Dana");
        OnlineTestBots.Bot omar = guest(dana, "Omar");
        dana.silent = true;
        omar.silent = true;
        start(dana, Game.Level.EASY);
        assertTrue(omar.await(() -> omar.match != null, WAIT_MILLIS));
        // Another room: its player knows the code of the first room, but has no seat in it.
        OnlineTestBots.Bot stranger = host("Eve");
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        java.net.http.HttpResponse<String> answer = http.send(java.net.http.HttpRequest.newBuilder(
                        java.net.URI.create(address + "/send"))
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(RoomMessages.encode(RoomMessages.values(
                        "code", dana.client.code(), "token", "0123456789abcdef0123456789abcdef", "kind", "command",
                        "c", "ROLL 0 0", "n", "0")))).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(410, answer.statusCode());
        Thread.sleep(300);
        assertEquals(0, dana.count(RoomMessages.Type.COMMAND));
        assertNotEquals(dana.client.code(), stranger.client.code());
    }

    @Test
    void theServerSurvivesRequestsItDoesNotUnderstand() throws Exception {
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        for (String body : List.of("", "%%%", "code=AAAA&from=x&token=1", "kind=command")) {
            for (String path : List.of("/poll", "/send", "/join", "/create", "/other")) {
                java.net.http.HttpResponse<String> answer = http.send(java.net.http.HttpRequest.newBuilder(
                                java.net.URI.create(address + path))
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                assertTrue(answer.statusCode() >= 400, path + " " + body);
            }
        }
        java.net.http.HttpResponse<String> hello = http.send(java.net.http.HttpRequest.newBuilder(
                java.net.URI.create(address + "/")).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200, hello.statusCode());
        assertTrue(hello.body().contains("Panther Ludo room server"));
        assertNotNull(host("Dana").client.code(), "the server still works");
    }

    @Test
    void playersWhoChoseTheSameMatchShareARoom() throws Exception {
        OnlineTestBots.Bot dana = matched("Dana", 2, Game.Level.EASY);
        OnlineTestBots.Bot three = matched("Noa", 3, Game.Level.EASY);
        OnlineTestBots.Bot hard = matched("Adi", 2, Game.Level.HARD);
        OnlineTestBots.Bot omar = matched("Omar", 2, Game.Level.EASY);
        assertEquals(dana.client.code(), omar.client.code(), "the same number of players and the same level");
        assertEquals(0, dana.client.seat());
        assertEquals(1, omar.client.seat());
        assertNotEquals(dana.client.code(), three.client.code(), "another number of players waits elsewhere");
        assertNotEquals(dana.client.code(), hard.client.code(), "another level waits elsewhere");
        OnlineTestBots.Bot lea = matched("Lea", 2, Game.Level.EASY);
        assertNotEquals(dana.client.code(), lea.client.code(), "a full room takes nobody else");
        assertTrue(dana.await(() -> dana.count(RoomMessages.Type.JOINED) == 2, WAIT_MILLIS));
    }

    @Test
    void twoPlayersWithTheSameNameAreNotMatchedTogether() throws Exception {
        OnlineTestBots.Bot first = matched("Dana", 2, Game.Level.EASY);
        OnlineTestBots.Bot second = matched("dana", 2, Game.Level.EASY);
        assertNotEquals(first.client.code(), second.client.code(), "names in one match must differ");
        OnlineTestBots.Bot omar = matched("Omar", 2, Game.Level.EASY);
        assertEquals(first.client.code(), omar.client.code(), "the room that waited longest is filled first");
    }

    @Test
    void aMatchStartsOnlyWhenItIsFullAndIsPlayedToItsEnd() throws Exception {
        OnlineTestBots.Bot dana = matched("Dana", 3, Game.Level.EASY);
        OnlineTestBots.Bot omar = matched("Omar", 3, Game.Level.EASY);
        omar.client.send("start", RoomMessages.values("questions", ""));
        dana.client.send("level", RoomMessages.values("level", "HARD"));
        // Each client sends in order, so once both colors are seen, the start and the level above were handled.
        omar.client.send("color", RoomMessages.values("color", String.valueOf(Player.Color.PRESETS.get(5).rgb())));
        dana.client.send("color", RoomMessages.values("color", String.valueOf(Player.Color.PRESETS.get(4).rgb())));
        assertTrue(dana.await(() -> dana.count(RoomMessages.Type.COLOR) == 2, WAIT_MILLIS));
        OnlineTestBots.Bot lea = matched("Lea", 3, Game.Level.EASY);
        assertTrue(lea.await(() -> lea.count(RoomMessages.Type.JOINED) == 3, WAIT_MILLIS));
        assertNull(dana.match, "two of three players are not enough");
        assertEquals(0, lea.count(RoomMessages.Type.LEVEL), "the level of a match is the one the players chose");
        // A matched room has no host: any of its players brings the questions, and the first one counts.
        lea.client.send("start", RoomMessages.values("questions", OnlineMatch.encodeQuestions(OnlineTestBots.questions())));
        omar.client.send("start", RoomMessages.values("questions", ""));
        for (OnlineTestBots.Bot bot : List.of(dana, omar, lea)) {
            assertTrue(bot.await(() -> bot.match != null && bot.match.game().isOver(), MATCH_MILLIS));
            assertEquals(1, bot.count(RoomMessages.Type.START));
            assertEquals(Game.Level.EASY, bot.match.game().level());
            assertEquals(dana.digest(), bot.digest());
        }
        assertEquals(List.of("Dana", "Omar", "Lea"), names(dana.match.game().players()));
    }

    @Test
    void aPlayerWhoStopsWaitingFreesThePlace() throws Exception {
        OnlineTestBots.Bot dana = matched("Dana", 3, Game.Level.MEDIUM);
        OnlineTestBots.Bot omar = matched("Omar", 3, Game.Level.MEDIUM);
        dana.client.leave();
        assertTrue(omar.await(() -> omar.count(RoomMessages.Type.LEFT) == 1, WAIT_MILLIS));
        assertEquals(0, omar.count(RoomMessages.Type.CLOSED), "the others go on waiting");
        OnlineTestBots.Bot lea = matched("Lea", 3, Game.Level.MEDIUM);
        OnlineTestBots.Bot noa = matched("Noa", 3, Game.Level.MEDIUM);
        assertEquals(omar.client.code(), lea.client.code());
        assertEquals(omar.client.code(), noa.client.code());
        noa.client.send("start", RoomMessages.values("questions", OnlineMatch.encodeQuestions(OnlineTestBots.questions())));
        assertTrue(omar.await(() -> omar.match != null, WAIT_MILLIS));
        assertEquals(List.of("Omar", "Lea", "Noa"), names(omar.match.game().players()));
    }

    @Test
    void aMatchRoomIsNotJoinedWithACodeAndRefusesWrongChoices() throws Exception {
        OnlineTestBots.Bot dana = matched("Dana", 4, Game.Level.EASY);
        assertEquals("unknown", refusal(() -> RoomClientController.join(address, dana.client.code(), "Omar")));
        assertEquals("bad", refusal(() -> RoomClientController.match(address, "Omar", 5, "EASY")));
        assertEquals("bad", refusal(() -> RoomClientController.match(address, "Omar", 1, "EASY")));
        assertEquals("bad", refusal(() -> RoomClientController.match(address, "Omar", 2, "EXTREME")));
        assertEquals("name", refusal(() -> RoomClientController.match(address, "", 2, "EASY")));
    }

    @Test
    void colorWishesTravelThroughTheRoomAndDecideTheColorsOfTheMatch() throws Exception {
        int red = Player.Color.PRESETS.get(3).rgb();
        int purple = Player.Color.PRESETS.get(4).rgb();
        int cyan = Player.Color.PRESETS.get(5).rgb();
        RoomClientController hostClient = RoomClientController.create(address, "Dana", red);
        clients.add(hostClient);
        OnlineTestBots.Bot dana = new OnlineTestBots.Bot(hostClient);
        RoomClientController guestClient = RoomClientController.join(address, hostClient.code(), "Omar", red);
        clients.add(guestClient);
        OnlineTestBots.Bot omar = new OnlineTestBots.Bot(guestClient);
        OnlineTestBots.Bot lea = guest(dana, "Lea");
        assertTrue(lea.await(() -> lea.count(RoomMessages.Type.JOINED) == 3, WAIT_MILLIS));
        assertEquals(String.valueOf(red), lea.events.get(0).get("color"));
        assertEquals("", lea.events.get(2).get("color"), "Lea has no wish");
        lea.client.send("color", RoomMessages.values("color", String.valueOf(purple)));
        lea.client.send("color", RoomMessages.values("color", "not a color"));
        assertTrue(dana.await(() -> dana.count(RoomMessages.Type.COLOR) == 1, WAIT_MILLIS));
        dana.silent = true;
        omar.silent = true;
        lea.silent = true;
        start(dana, Game.Level.EASY);
        for (OnlineTestBots.Bot bot : List.of(dana, omar, lea)) {
            assertTrue(bot.await(() -> bot.match != null, WAIT_MILLIS));
            assertEquals(red, bot.match.playerAt(0).orElseThrow().color().rgb(), "the first wish for red");
            assertEquals(Player.Color.PRESETS.get(0), bot.match.playerAt(1).orElseThrow().color(),
                    "the second wish for red gets a free color");
            assertEquals(purple, bot.match.playerAt(2).orElseThrow().color().rgb());
        }
        omar.client.send("color", RoomMessages.values("color", String.valueOf(cyan)));
        Thread.sleep(500);
        assertEquals(1, dana.count(RoomMessages.Type.COLOR), "after the start the colors stay");
    }

    private static List<String> names(List<Player> players) {
        return players.stream().map(Player::name).toList();
    }
}
