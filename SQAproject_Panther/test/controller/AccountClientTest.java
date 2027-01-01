package controller;

import model.PlayerAccounts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the accounts from the game to a real server on this computer: registering, logging in, the profile of a
 * visit, the reward the server decides, logging out, what the server refuses, and a server without accounts.
 */
class AccountClientTest {

    @TempDir
    Path folder;

    private RoomServerController server;

    private AccountClient client(boolean withAccounts) throws Exception {
        PlayerAccounts accounts = withAccounts ? new PlayerAccounts(folder, 1000, new SecureRandom(),
                Clock.systemUTC()) : null;
        server = new RoomServerController("127.0.0.1", 0, accounts);
        return new AccountClient("http://127.0.0.1:" + server.port());
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    /**
     * A player registers, logs in again, gets a reward for a game and sees it in the profile; logging out ends the
     * visit.
     */
    @Test
    void registerLogInRewardAndLogOut() throws Exception {
        AccountClient client = client(true);
        AccountClient.Visit first = client.register("Dana", "long enough for all".toCharArray());
        AccountClient.Visit again = client.login("dana", "long enough for all".toCharArray());
        PlayerAccounts.Reward reward = client.reward(again.token(), played(1, 2, false));
        AccountClient.Visit after = client.profile(again.token());
        AccountClient.Played games = client.games(again.token());
        client.logout(again.token());
        String file = Files.readString(folder.resolve(PlayerAccounts.FILE));
        assertAll(
                () -> assertEquals("Dana", first.profile().name()),
                () -> assertEquals(0, first.profile().xp()),
                () -> assertEquals(1, first.profile().level()),
                () -> assertNotEquals(first.token(), again.token()),
                () -> assertEquals(new PlayerAccounts.Reward(90, 45), reward),
                () -> assertEquals(90, after.profile().xp()),
                () -> assertEquals(45, after.profile().coins()),
                () -> assertEquals(1, after.profile().wins()),
                () -> assertEquals(1, games.games().size()),
                () -> assertEquals(2, games.games().get(0).rightAnswers()),
                () -> assertTrue(games.achievements().isEmpty()),
                () -> assertEquals("not_logged_in",
                        assertThrows(AccountClient.Refused.class, () -> client.profile(again.token())).reason()),
                () -> assertTrue(client.profile(first.token()).profile().games() == 1,
                        "the first visit of the same player is still open"),
                () -> assertFalse(file.contains("long enough"), "the password is not in the server's file"));
    }

    /**
     * The server says why it refuses: a name that is taken, a short password, a wrong login, and a key of a visit
     * it does not know.
     */
    @Test
    void theServerSaysWhyItRefuses() throws Exception {
        AccountClient client = client(true);
        client.register("Dana", "long enough for all".toCharArray());
        assertAll(
                () -> assertEquals("name_taken", assertThrows(AccountClient.Refused.class,
                        () -> client.register("DANA", "another one, longer".toCharArray())).reason()),
                () -> assertEquals("password_too_short", assertThrows(AccountClient.Refused.class,
                        () -> client.register("Omar", "short".toCharArray())).reason()),
                () -> assertEquals("name_invalid", assertThrows(AccountClient.Refused.class,
                        () -> client.register("", "long enough for all".toCharArray())).reason()),
                () -> assertEquals("wrong_login", assertThrows(AccountClient.Refused.class,
                        () -> client.login("Dana", "not my password".toCharArray())).reason()),
                () -> assertEquals("not_logged_in", assertThrows(AccountClient.Refused.class,
                        () -> client.reward("no such key", played(1, 0, false))).reason()));
    }

    /**
     * A server that was started without a data folder has no accounts and says so; a server that is not there cannot
     * be reached.
     */
    @Test
    void aServerWithoutAccountsAndNoServerAtAll() throws Exception {
        AccountClient client = client(false);
        int port = server.port();
        AccountClient.Refused refused = assertThrows(AccountClient.Refused.class,
                () -> client.register("Dana", "long enough for all".toCharArray()));
        server.stop();
        server = null;
        AccountClient nobody = new AccountClient("http://127.0.0.1:" + port + "/");
        assertAll(
                () -> assertEquals("no_accounts", refused.reason()),
                () -> assertThrows(java.io.IOException.class, () -> nobody.login("Dana", "long enough for all".toCharArray())));
    }

    /**
     * Friends over the network: asking, the request on the other side, accepting, where a friend is, an invitation
     * to a room and Later, the color, the password and the online leaderboard.
     */
    @Test
    void friendsInvitationsAndTheLeaderboard() throws Exception {
        AccountClient client = client(true);
        AccountClient.Visit dana = client.register("Dana", "long enough for all".toCharArray());
        AccountClient.Visit omar = client.register("Omar", "long enough for all".toCharArray());
        client.askFriend(dana.token(), "Omar");
        model.PlayerAccounts.Friends asked = client.friends(omar.token());
        int[] waiting = client.ping(omar.token(), PlayerAccounts.Presence.ROOM, null);
        client.answerFriend(omar.token(), "Dana", true);
        client.invite(omar.token(), "Dana", new PlayerAccounts.Invite("", 0, "4821", model.Game.Level.MEDIUM, 2, 4));
        client.ping(omar.token(), PlayerAccounts.Presence.GAME, model.Game.Level.HARD);
        model.PlayerAccounts.Friends seen = client.friends(dana.token());
        client.dropInvite(dana.token(), "Omar");
        client.recolor(dana.token(), 0xABCDEF);
        client.changePassword(dana.token(), "long enough for all".toCharArray(), "a new password too".toCharArray());
        client.reward(dana.token(), played(1, 0, false));
        java.util.List<PlayerAccounts.Standing> board = client.leaderboard(5);
        assertAll(
                () -> assertEquals(java.util.List.of("Dana"), asked.requests()),
                () -> assertEquals(java.util.List.of(1, 0), java.util.List.of(waiting[0], waiting[1])),
                () -> assertEquals(1, seen.friends().size()),
                () -> assertEquals("Omar", seen.friends().get(0).name()),
                () -> assertEquals(PlayerAccounts.Presence.GAME, seen.friends().get(0).presence()),
                () -> assertEquals(model.Game.Level.HARD, seen.friends().get(0).level()),
                () -> assertEquals(1, seen.online()),
                () -> assertEquals(1, seen.invites().size()),
                () -> assertEquals("4821", seen.invites().get(0).code()),
                () -> assertEquals(model.Game.Level.MEDIUM, seen.invites().get(0).level()),
                () -> assertEquals(omar.profile().color(), seen.invites().get(0).color()),
                () -> assertTrue(client.friends(dana.token()).invites().isEmpty()),
                () -> assertEquals(0xABCDEF, client.profile(dana.token()).profile().color()),
                () -> assertEquals("Dana", client.login("Dana", "a new password too".toCharArray()).profile().name()),
                () -> assertEquals(java.util.List.of("Dana"), board.stream().map(PlayerAccounts.Standing::name).toList()),
                () -> assertEquals("not_friends", assertThrows(AccountClient.Refused.class, () -> client.invite(
                        dana.token(), "Nobody", new PlayerAccounts.Invite("", 0, "1234", null, 1, 4))).reason()),
                () -> assertEquals("yourself", assertThrows(AccountClient.Refused.class,
                        () -> client.askFriend(dana.token(), "Dana")).reason()));
    }

    /**
     * A Medium classic game of 20 minutes as one player played it, with these right answers and this place.
     */
    private static model.PlayedGame played(int place, int right, boolean computer) {
        return new model.PlayedGame(java.time.LocalDate.of(2020, 1, 1), model.Game.Level.MEDIUM,
                computer ? model.PlayedGame.Mode.COMPUTER : model.PlayedGame.Mode.CLASSIC, place, 4,
                java.util.List.of(right), java.util.List.of(), 0, 1, 0, 0, 0, 0, 1200, computer);
    }

    /**
     * The server tells the two numbers of the system report without a login: how many profiles are registered, and
     * how many requests ended in an unexpected error since it started.
     */
    @Test
    void theServerTellsTheNumbersOfTheSystemReport() throws Exception {
        AccountClient client = client(true);
        int[] empty = client.stats();
        client.register("Dana", "long enough for all".toCharArray());
        client.register("Omar", "long enough for all".toCharArray());
        // A request the server cannot read at all counts as a server problem; one it refuses does not.
        String address = "http://127.0.0.1:" + server.port();
        RoomClientController room = RoomClientController.create(address, "Dana");
        assertThrows(RoomClientController.Refused.class, () -> RoomClientController.ask(address, "/poll",
                model.RoomMessages.values("code", room.code(), "token", "nobody", "from", "not a number")));
        assertThrows(AccountClient.Refused.class, () -> client.login("Dana", "wrong password".toCharArray()));
        room.leave();
        int[] after = client.stats();
        assertAll(
                () -> assertEquals(java.util.List.of(0, 0), java.util.List.of(empty[0], empty[1])),
                () -> assertEquals(2, after[0]),
                () -> assertEquals(1, after[1]));
    }

    /**
     * The server keeps a board for a short share code and gives the board back for the code; what is no board, and a
     * code the server does not know, are refused.
     */
    @Test
    void theServerKeepsBoardsForShortShareCodes() throws Exception {
        AccountClient client = client(true);
        String board = model.BoardDesign.of("Run", model.Board.build(model.Game.Level.MEDIUM,
                new java.util.SplittableRandom(3))).shareCode();
        String made = client.shortBoardCode(board);
        String back = client.boardOfShortCode(made.toLowerCase(java.util.Locale.ROOT));
        AccountClient.Refused noBoard = assertThrows(AccountClient.Refused.class,
                () -> client.shortBoardCode("BRD-XXXX"));
        AccountClient.Refused unknown = assertThrows(AccountClient.Refused.class,
                () -> client.boardOfShortCode("ZZZZZZ"));
        assertAll(
                () -> assertEquals(model.SharedBoards.CODE_LENGTH, made.length()),
                () -> assertEquals(model.SharedBoards.tidy(board), back),
                () -> assertEquals("not_a_board", noBoard.reason()),
                () -> assertEquals("unknown_board", unknown.reason()),
                () -> assertTrue(Files.exists(folder.resolve(model.SharedBoards.FILE))));
    }

    /**
     * The admin of the game sets the panther coins of a profile through the server: the profile has the coins after
     * it, and the server refuses a visit that is not the admin's, a profile it does not know and a number outside
     * the limits.
     */
    @Test
    void theAdminSetsTheCoinsOfAProfileThroughTheServer() throws Exception {
        char[] password = "PantherLudo-Admin-Test".toCharArray();
        new model.Admin(folder).createAccount("teacher", password.clone(), password.clone());
        AccountClient client = client(true);
        AccountClient.Visit dana = client.register("Dana", "long enough for all".toCharArray());
        String admin = client.adminLogin("teacher", password.clone());
        client.adminCoins(admin, "Dana", 750);
        assertAll(
                () -> assertEquals(0, dana.profile().coins()),
                () -> assertEquals(750, client.profile(dana.token()).profile().coins()),
                // A player's own visit is not the admin's.
                () -> assertThrows(AccountClient.Refused.class, () -> client.adminCoins(dana.token(), "Dana", 9000)),
                () -> assertThrows(AccountClient.Refused.class, () -> client.adminCoins(admin, "Nobody", 10)),
                () -> assertThrows(AccountClient.Refused.class, () -> client.adminCoins(admin, "Dana", -1)),
                () -> assertThrows(AccountClient.Refused.class,
                        () -> client.adminCoins(admin, "Dana", PlayerAccounts.MOST_COINS_SET + 1)),
                () -> assertEquals(750, client.profile(dana.token()).profile().coins()));
    }

    /**
     * The golden picture is the admin's: the server gives it only to a visit that also holds the key of the admin,
     * and refuses it to a player, also to one who asks for it with a made-up key. Every other picture is free.
     */
    @Test
    void theGoldenPictureIsGivenOnlyWithTheVisitOfTheAdmin() throws Exception {
        char[] password = "PantherLudo-Admin-Test".toCharArray();
        new model.Admin(folder).createAccount("teacher", password.clone(), password.clone());
        AccountClient client = client(true);
        AccountClient.Visit dana = client.register("Dana", "long enough for all".toCharArray());
        String admin = client.adminLogin("teacher", password.clone());
        assertAll(
                () -> assertThrows(AccountClient.Refused.class,
                        () -> client.repicture(dana.token(), PlayerAccounts.Picture.GOLD)),
                () -> assertThrows(AccountClient.Refused.class,
                        () -> client.repicture(dana.token(), PlayerAccounts.Picture.GOLD, "made-up-key")),
                () -> assertNotEquals(PlayerAccounts.Picture.GOLD, client.profile(dana.token()).profile().picture()));
        client.repicture(dana.token(), PlayerAccounts.Picture.CROWNED);
        assertEquals(PlayerAccounts.Picture.CROWNED, client.profile(dana.token()).profile().picture());
        client.repicture(dana.token(), PlayerAccounts.Picture.GOLD, admin);
        assertEquals(PlayerAccounts.Picture.GOLD, client.profile(dana.token()).profile().picture());
    }
}
