package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the player accounts of the server: registering and logging in, only a salted hash in the file, the wait
 * after wrong passwords, the profile of a visit, and the rewards the server decides.
 */
class PlayerAccountsTest {

    @TempDir
    Path folder;

    private final GameFixtures.MutableClock clock = new GameFixtures.MutableClock();

    /**
     * A game as one player played it: the place, the right answers (all in the first topic) and whether computer
     * players took part; a Medium classic game of 20 minutes in which the player was eaten once.
     */
    static PlayedGame played(int place, int right, boolean computer) {
        return new PlayedGame(LocalDate.of(2020, 1, 1), Game.Level.MEDIUM,
                computer ? PlayedGame.Mode.COMPUTER : PlayedGame.Mode.CLASSIC, place, 4,
                java.util.List.of(right), java.util.List.of(), 0, 1, 0, 0, 0, 0, 1200, computer);
    }

    /**
     * A player's password needs at least eight characters: seven are refused, eight are enough. The password of the
     * admin keeps its own, longer minimum.
     */
    @Test
    void aPlayersPasswordNeedsEightCharacters() {
        PlayerAccounts server = accounts();
        PlayerAccounts.Entry seven = server.register("Dana", "1234567".toCharArray());
        PlayerAccounts.Entry eight = server.register("Dana", "12345678".toCharArray());
        assertAll(
                () -> assertEquals(8, PlayerAccounts.PASSWORD_MIN),
                () -> assertEquals(PlayerAccounts.Refusal.PASSWORD_TOO_SHORT, seven.refusal()),
                () -> assertTrue(eight.isIn()),
                () -> assertTrue(Security.PASSWORD_MIN > PlayerAccounts.PASSWORD_MIN,
                        "the admin's password stays longer"));
    }

    /**
     * The coins of an account can be set, as the admin of the game does to try the shop: the profile shows the new
     * number, also after a new start of the server; an unknown name and a number outside the limits are refused.
     */
    @Test
    void theCoinsOfAnAccountCanBeSet() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        boolean set = server.setCoins("dana", 2500);
        int now = server.profile(dana).orElseThrow().coins();
        boolean unknown = server.setCoins("Nobody", 10);
        boolean negative = server.setCoins("Dana", -1);
        boolean tooMany = server.setCoins("Dana", PlayerAccounts.MOST_COINS_SET + 1);
        PlayerAccounts restarted = accounts();
        String again = restarted.login("Dana", "long enough for all".toCharArray()).token();
        assertAll(
                () -> assertTrue(set),
                () -> assertEquals(2500, now),
                () -> assertFalse(unknown),
                () -> assertFalse(negative),
                () -> assertFalse(tooMany),
                () -> assertEquals(2500, restarted.profile(again).orElseThrow().coins(), "the coins are kept"));
    }

    /**
     * The online leaderboard without the additional game modes counts the classic games only: a player who only
     * played against the computer is not on it, and the others stand by their classic games alone.
     */
    @Test
    void theLeaderboardCanLeaveOutTheAdditionalModes() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        server.reward(dana, played(1, 3, false));
        server.reward(dana, played(1, 3, true));
        server.reward(omar, played(1, 3, true));
        java.util.List<PlayerAccounts.Standing> all = server.leaderboard(null, PlayerAccounts.Board.EVERYBODY,
                PlayerAccounts.Period.ALL, 10, true);
        java.util.List<PlayerAccounts.Standing> classic = server.leaderboard(null, PlayerAccounts.Board.EVERYBODY,
                PlayerAccounts.Period.ALL, 10, false);
        assertAll(
                () -> assertEquals(2, all.size()),
                () -> assertEquals(java.util.List.of("Dana"), classic.stream().map(PlayerAccounts.Standing::name).toList()),
                () -> assertEquals(1, classic.get(0).games(), "only the classic game counts"),
                () -> assertEquals(2, all.stream().filter(row -> row.name().equals("Dana")).findFirst().orElseThrow()
                        .games()));
    }

    private PlayerAccounts accounts() {
        // Few hashing rounds keep the tests quick; the server itself uses the full number.
        return new PlayerAccounts(folder, 1000, new SecureRandom(), clock);
    }

    /**
     * Registering makes an account and logs in; the name must be free and valid and the password long enough; logging
     * in works in any case of the name and from a new start of the server.
     */
    @Test
    void registerAndLogIn() {
        PlayerAccounts server = accounts();
        PlayerAccounts.Entry dana = server.register("Dana", "long enough for all".toCharArray());
        PlayerAccounts.Entry again = server.register("dana", "another one, longer!".toCharArray());
        PlayerAccounts.Entry shortOne = server.register("Omar", "short".toCharArray());
        PlayerAccounts.Entry longOne = server.register("Omar", "x".repeat(129).toCharArray());
        PlayerAccounts.Entry badName = server.register("A name that is too long", "long enough for all".toCharArray());
        PlayerAccounts restarted = accounts();
        PlayerAccounts.Entry back = restarted.login("DANA", "long enough for all".toCharArray());
        PlayerAccounts.Entry wrong = restarted.login("Dana", "not my password".toCharArray());
        PlayerAccounts.Entry nobody = restarted.login("Nobody", "long enough for all".toCharArray());
        assertAll(
                () -> assertTrue(dana.isIn()),
                () -> assertEquals(48, dana.token().length(), "the key of a visit is long and random"),
                () -> assertEquals(PlayerAccounts.Refusal.NAME_TAKEN, again.refusal()),
                () -> assertEquals(PlayerAccounts.Refusal.PASSWORD_TOO_SHORT, shortOne.refusal()),
                () -> assertEquals(PlayerAccounts.Refusal.PASSWORD_TOO_LONG, longOne.refusal()),
                () -> assertEquals(PlayerAccounts.Refusal.NAME_INVALID, badName.refusal()),
                () -> assertEquals(1, restarted.count(), "the account is still there after a new start"),
                () -> assertTrue(back.isIn()),
                () -> assertNotEquals(dana.token(), back.token(), "every visit has its own key"),
                () -> assertEquals(PlayerAccounts.Refusal.WRONG_LOGIN, wrong.refusal()),
                () -> assertEquals(PlayerAccounts.Refusal.WRONG_LOGIN, nobody.refusal(),
                        "an unknown name and a wrong password look the same"),
                () -> assertEquals("Dana", restarted.profile(back.token()).orElseThrow().name()),
                () -> assertEquals(Optional.empty(), restarted.profile(dana.token()),
                        "a new start of the server ends the old visits"));
    }

    /**
     * The file holds no password, only a salt and a hash, and two accounts with the same password have different
     * salts and hashes.
     */
    @Test
    void onlyASaltedHashIsKept() throws Exception {
        PlayerAccounts server = accounts();
        server.register("Dana", "the same password".toCharArray());
        server.register("Omar", "the same password".toCharArray());
        String file = Files.readString(folder.resolve(PlayerAccounts.FILE));
        String[] dana = file.split("\n")[0].split("\\|");
        String[] omar = file.split("\n")[1].split("\\|");
        assertAll(
                () -> assertFalse(file.contains("the same password")),
                () -> assertEquals(32, dana[1].length(), "a salt of 16 bytes"),
                () -> assertNotEquals(dana[1], omar[1], "every account has its own salt"),
                () -> assertNotEquals(dana[2], omar[2], "so the same password gives another hash"),
                () -> assertEquals("1000", dana[3]));
    }

    /**
     * After a wrong password the account waits, also for the right password, and longer after every wrong one (the
     * same growing wait as for the admin); then it works again. Logging out forgets the key of the visit.
     */
    @Test
    void wrongPasswordsMakeTheAccountWait() {
        PlayerAccounts server = accounts();
        PlayerAccounts.Entry first = server.register("Dana", "long enough for all".toCharArray());
        int tries = 4;
        for (int i = 0; i < tries; i++) {
            server.login("Dana", "wrong".toCharArray());
            // Wait out every wait but the last one, so each of the tries is counted.
            if (i < tries - 1) {
                clock.advance(java.time.Duration.ofSeconds(model.Security.LoginThrottle.delaySecondsAfter(i + 1) + 1));
            }
        }
        PlayerAccounts.Entry waiting = server.login("Dana", "long enough for all".toCharArray());
        clock.advance(java.time.Duration.ofSeconds(model.Security.LoginThrottle.delaySecondsAfter(tries) + 1));
        PlayerAccounts.Entry after = server.login("Dana", "long enough for all".toCharArray());
        server.logout(first.token());
        assertAll(
                () -> assertEquals(PlayerAccounts.Refusal.TOO_MANY_TRIES, waiting.refusal()),
                () -> assertTrue(after.isIn()),
                () -> assertEquals(Optional.empty(), server.profile(first.token())),
                () -> assertTrue(server.profile(after.token()).isPresent()));
    }

    /**
     * The server decides the reward: by the place and the right answers, half against the computer, extra coins for
     * the first game of the day, and nothing more once the day's games are used up. Level follows the points.
     */
    @Test
    void theServerDecidesTheReward() {
        PlayerAccounts server = accounts();
        String token = server.register("Dana", "long enough for all".toCharArray()).token();
        PlayerAccounts.Reward first = server.reward(token, played(1, 3, false)).orElseThrow();
        PlayerAccounts.Reward second = server.reward(token, played(4, 50, true)).orElseThrow();
        PlayerAccounts.Profile profile = server.profile(token).orElseThrow();
        for (int i = 2; i < PlayerAccounts.REWARDED_GAMES_A_DAY; i++) {
            server.reward(token, played(2, 0, false));
        }
        PlayerAccounts.Reward tooMany = server.reward(token, played(1, 0, false)).orElseThrow();
        clock.advance(java.time.Duration.ofDays(1));
        PlayerAccounts.Reward nextDay = server.reward(token, played(2, 0, false)).orElseThrow();
        PlayerAccounts.Profile later = accounts().login("Dana", "long enough for all".toCharArray()).isIn()
                ? server.profile(token).orElseThrow() : null;
        assertAll(
                () -> assertEquals(new PlayerAccounts.Reward(95, 45), first, "80 + 3 answers, 35 coins + 10 of the day"),
                () -> assertEquals(new PlayerAccounts.Reward(35, 52,
                                java.util.Set.of(Achievements.Achievement.PROFESSOR)), second,
                        "4th against the computer: half of 20 + 10 answers at most, half of 5 coins, and 50 coins "
                                + "for the achievement of ten right answers in one game"),
                () -> assertEquals(130, profile.xp()),
                () -> assertEquals(97, profile.coins()),
                () -> assertEquals(2, profile.games()),
                () -> assertEquals(1, profile.wins()),
                () -> assertEquals(1, profile.level()),
                () -> assertEquals(130, profile.xpInLevel()),
                () -> assertEquals(LocalDate.ofInstant(clock.instant().minus(java.time.Duration.ofDays(1)),
                        java.time.ZoneOffset.UTC), profile.joined()),
                () -> assertEquals(new PlayerAccounts.Reward(0, 0), tooMany, "the day's rewarded games are used up"),
                () -> assertEquals(new PlayerAccounts.Reward(50, 30), nextDay, "a new day counts again"),
                () -> assertNotNull(later),
                () -> assertTrue(later.level() >= 2, "1000 points make a level"),
                () -> assertEquals(Optional.empty(), server.reward("no such key",
                        played(1, 0, false))));
    }

    /**
     * The server keeps the games of an account with its own day, tells them back after a new start, and an
     * achievement gives its coins only once.
     */
    @Test
    void theGamesAreKeptAndAnAchievementPaysOnce() {
        PlayerAccounts server = accounts();
        String token = server.register("Dana", "long enough for all".toCharArray()).token();
        PlayerAccounts.Reward first = server.reward(token, played(3, 12, false)).orElseThrow();
        PlayerAccounts.Reward second = server.reward(token, played(3, 12, false)).orElseThrow();
        PlayerAccounts restarted = accounts();
        String again = restarted.login("Dana", "long enough for all".toCharArray()).token();
        java.util.List<PlayedGame> games = restarted.games(again).orElseThrow();
        assertAll(
                () -> assertEquals(java.util.Set.of(Achievements.Achievement.PROFESSOR), first.unlocked()),
                () -> assertEquals(10 + 10 + 50, first.coins(), "3rd place, the first game of the day, the achievement"),
                () -> assertEquals(java.util.Set.of(), second.unlocked()),
                () -> assertEquals(10, second.coins()),
                () -> assertEquals(2, games.size()),
                () -> assertEquals(LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC), games.get(0).day(),
                        "the day is the server's, not the one the game sent"),
                () -> assertEquals(12, games.get(0).rightAnswers()),
                () -> assertEquals(java.util.List.of(Achievements.Achievement.PROFESSOR),
                        restarted.achievements(again).orElseThrow()),
                () -> assertEquals(Optional.empty(), restarted.games("no such key")));
    }

    /**
     * Friends: a request waits until it is answered, asking back makes friends at once, No leaves no friends, and
     * the server refuses what makes no sense. The friends survive a new start of the server.
     */
    @Test
    void friendsAreAskedAndAnswered() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        String noa = server.register("Noa", "long enough for all".toCharArray()).token();
        PlayerAccounts.Refusal asked = server.askFriend(dana, "omar");
        PlayerAccounts.Refusal twice = server.askFriend(dana, "Omar");
        java.util.List<String> waiting = server.friends(omar).orElseThrow().requests();
        PlayerAccounts.Refusal accepted = server.answerFriend(omar, "Dana", true);
        PlayerAccounts.Refusal again = server.askFriend(omar, "Dana");
        server.askFriend(noa, "Dana");
        PlayerAccounts.Refusal no = server.answerFriend(dana, "Noa", false);
        server.askFriend(noa, "Omar");
        PlayerAccounts.Refusal back = server.askFriend(omar, "Noa");
        PlayerAccounts restarted = accounts();
        String later = restarted.login("Omar", "long enough for all".toCharArray()).token();
        assertAll(
                () -> assertNull(asked),
                () -> assertEquals(PlayerAccounts.Refusal.ALREADY_ASKED, twice),
                () -> assertEquals(java.util.List.of("Dana"), waiting),
                () -> assertNull(accepted),
                () -> assertEquals(PlayerAccounts.Refusal.ALREADY_FRIENDS, again),
                () -> assertNull(no),
                () -> assertNull(back, "asking back is accepting"),
                () -> assertEquals(java.util.List.of("Omar"), server.profile(dana).orElseThrow().friends()),
                () -> assertEquals(java.util.List.of("Dana", "Noa"), server.profile(omar).orElseThrow().friends()),
                () -> assertTrue(server.friends(dana).orElseThrow().requests().isEmpty()),
                () -> assertEquals(PlayerAccounts.Refusal.YOURSELF, server.askFriend(dana, "Dana")),
                () -> assertEquals(PlayerAccounts.Refusal.UNKNOWN_PLAYER, server.askFriend(dana, "Nobody")),
                () -> assertEquals(PlayerAccounts.Refusal.UNKNOWN_PLAYER, server.answerFriend(dana, "Omar", true),
                        "there is no request to answer"),
                () -> assertEquals(PlayerAccounts.Refusal.NOT_LOGGED_IN, server.askFriend("no such key", "Dana")),
                () -> assertEquals(java.util.List.of("Dana", "Noa"),
                        restarted.profile(later).orElseThrow().friends()));
    }

    /**
     * A friend is online while the game keeps saying so, with where they are; after a while without a word, or after
     * logging out, the friend is offline. An invitation to a room waits for a friend, a newer one replaces it, and
     * it is gone after Later or when it is old.
     */
    @Test
    void presenceAndInvitations() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        String noa = server.register("Noa", "long enough for all".toCharArray()).token();
        server.askFriend(dana, "Omar");
        server.answerFriend(omar, "Dana", true);
        server.touch(omar, PlayerAccounts.Presence.GAME, Game.Level.HARD);
        PlayerAccounts.Friend playing = server.friends(dana).orElseThrow().friends().get(0);
        PlayerAccounts.Refusal stranger = server.invite(noa, "Dana", "4821", Game.Level.MEDIUM, 2, 4);
        server.invite(omar, "Dana", "4821", Game.Level.MEDIUM, 2, 4);
        server.invite(omar, "Dana", "7730", Game.Level.HARD, 3, 4);
        java.util.List<PlayerAccounts.Invite> invites = server.friends(dana).orElseThrow().invites();
        int[] waiting = server.touch(dana, PlayerAccounts.Presence.MENU, null).orElseThrow();
        server.dropInvite(dana, "omar");
        int afterLater = server.friends(dana).orElseThrow().invites().size();
        server.invite(omar, "Dana", "1111", Game.Level.EASY, 1, 2);
        clock.advance(java.time.Duration.ofSeconds(PlayerAccounts.ONLINE_SECONDS + 1));
        PlayerAccounts.Friend silent = server.friends(dana).orElseThrow().friends().get(0);
        server.touch(omar, PlayerAccounts.Presence.ROOM, Game.Level.HARD);
        PlayerAccounts.Friend inRoom = server.friends(dana).orElseThrow().friends().get(0);
        server.logout(omar);
        PlayerAccounts.Friend gone = server.friends(dana).orElseThrow().friends().get(0);
        clock.advance(java.time.Duration.ofSeconds(PlayerAccounts.INVITE_SECONDS));
        int old = server.friends(dana).orElseThrow().invites().size();
        assertAll(
                () -> assertEquals(PlayerAccounts.Presence.GAME, playing.presence()),
                () -> assertEquals(Game.Level.HARD, playing.level()),
                () -> assertEquals(PlayerAccounts.Refusal.NOT_FRIENDS, stranger),
                () -> assertEquals(1, invites.size(), "the newer invitation replaces the older one"),
                () -> assertEquals("7730", invites.get(0).code()),
                () -> assertEquals("Omar", invites.get(0).from()),
                () -> assertEquals(3, invites.get(0).players()),
                () -> assertEquals(java.util.List.of(0, 1), java.util.List.of(waiting[0], waiting[1])),
                () -> assertEquals(0, afterLater),
                () -> assertEquals(PlayerAccounts.Presence.OFFLINE, silent.presence()),
                () -> assertEquals(PlayerAccounts.Presence.ROOM, inRoom.presence()),
                () -> assertNull(inRoom.level(), "only a game has a level"),
                () -> assertEquals(PlayerAccounts.Presence.OFFLINE, gone.presence()),
                () -> assertEquals(0, old),
                () -> assertEquals(1, server.friends(dana).orElseThrow().friends().size()),
                () -> assertEquals(Optional.empty(), server.touch("no such key", PlayerAccounts.Presence.MENU, null)));
    }

    /**
     * The player's own account: the color of the panther and the password can be changed, the password only with
     * the password of now; the online leaderboard lists the players who have played, the most points first.
     */
    @Test
    void colorPasswordAndLeaderboard() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        server.register("Noa", "long enough for all".toCharArray());
        int first = server.profile(dana).orElseThrow().color();
        PlayerAccounts.Refusal recolored = server.recolor(dana, 0x12AB34);
        PlayerAccounts.Refusal wrong = server.changePassword(dana, "not it".toCharArray(), "a new password too".toCharArray());
        // One wrong password makes the account wait a second, as the admin's does.
        clock.advance(java.time.Duration.ofSeconds(2));
        PlayerAccounts.Refusal tooShort = server.changePassword(dana, "long enough for all".toCharArray(), "short".toCharArray());
        PlayerAccounts.Refusal changed = server.changePassword(dana, "long enough for all".toCharArray(),
                "a new password too".toCharArray());
        server.reward(dana, played(2, 0, false));
        server.reward(omar, played(1, 0, false));
        PlayerAccounts restarted = accounts();
        java.util.List<PlayerAccounts.Standing> board = restarted.leaderboard(10);
        boolean oldWorks = restarted.login("Dana", "long enough for all".toCharArray()).isIn();
        clock.advance(java.time.Duration.ofSeconds(2));
        boolean newWorks = restarted.login("Dana", "a new password too".toCharArray()).isIn();
        assertAll(
                () -> assertTrue(Player.Color.PRESETS.stream().anyMatch(c -> c.rgb() == first),
                        "a new account starts with one of the game's colors"),
                () -> assertNull(recolored),
                () -> assertEquals(0x12AB34, server.profile(dana).orElseThrow().color()),
                () -> assertEquals(PlayerAccounts.Refusal.WRONG_LOGIN, wrong),
                () -> assertEquals(PlayerAccounts.Refusal.PASSWORD_TOO_SHORT, tooShort),
                () -> assertNull(changed),
                () -> assertFalse(oldWorks, "the old password is gone"),
                () -> assertTrue(newWorks, "the new password works"),
                () -> assertEquals(java.util.List.of("Omar", "Dana"), board.stream()
                        .map(PlayerAccounts.Standing::name).toList(), "Noa has not played yet"),
                () -> assertEquals(0x12AB34, board.get(1).color()),
                () -> assertEquals(1, board.get(0).wins()),
                () -> assertEquals(1, board.get(0).level()),
                () -> assertEquals(1, restarted.leaderboard(1).size()),
                () -> assertEquals(PlayerAccounts.Refusal.NOT_LOGGED_IN, server.recolor("no such key", 1)));
    }

    /**
     * The online leaderboard of the friends lists the player and the friends, also those who have not played; the
     * leaderboard of this week counts only the games of the last seven days, the one of this month the last thirty
     * days, and the friends can be listed for a time too.
     */
    @Test
    void leaderboardOfFriendsAndOfThisWeek() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        String noa = server.register("Noa", "long enough for all".toCharArray()).token();
        server.askFriend(dana, "Omar");
        server.answerFriend(omar, "Dana", true);
        server.reward(noa, played(1, 4, false));
        server.reward(dana, played(1, 0, false));
        clock.advance(java.time.Duration.ofDays(10));
        server.reward(dana, played(3, 2, false));
        server.reward(omar, played(1, 0, false));
        java.util.List<PlayerAccounts.Standing> friends = server.leaderboard(dana, PlayerAccounts.Board.FRIENDS, 10);
        java.util.List<PlayerAccounts.Standing> week = server.leaderboard(null, PlayerAccounts.Board.EVERYBODY,
                PlayerAccounts.Period.WEEK, 10);
        java.util.List<PlayerAccounts.Standing> month = server.leaderboard(null, PlayerAccounts.Board.EVERYBODY,
                PlayerAccounts.Period.MONTH, 10);
        java.util.List<PlayerAccounts.Standing> friendsWeek = server.leaderboard(omar, PlayerAccounts.Board.FRIENDS,
                PlayerAccounts.Period.WEEK, 10);
        java.util.List<PlayerAccounts.Standing> everybody = server.leaderboard(null, PlayerAccounts.Board.EVERYBODY,
                10);
        assertAll(
                () -> assertEquals(java.util.List.of("Dana", "Omar"), friends.stream()
                        .map(PlayerAccounts.Standing::name).toList(), "Noa is no friend of Dana"),
                () -> assertEquals(java.util.List.of("Omar", "Dana"), week.stream()
                        .map(PlayerAccounts.Standing::name).toList(), "Noa did not play this week"),
                () -> assertEquals(80, week.get(0).xp()),
                () -> assertEquals(40, week.get(1).xp(), "3rd place and two right answers, this week only"),
                () -> assertEquals(1, week.get(1).games()),
                () -> assertEquals(0, week.get(1).wins()),
                () -> assertEquals(java.util.List.of("Dana", "Noa", "Omar"), month.stream()
                        .map(PlayerAccounts.Standing::name).toList(), "everybody played in the last thirty days"),
                () -> assertEquals(2, month.get(0).games(), "both games of Dana are in this month"),
                () -> assertEquals(java.util.List.of("Omar", "Dana"), friendsWeek.stream()
                        .map(PlayerAccounts.Standing::name).toList(), "Omar and his friend, by this week"),
                () -> assertEquals(java.util.List.of("Dana", "Noa", "Omar"), everybody.stream()
                        .map(PlayerAccounts.Standing::name).toList()),
                () -> assertTrue(server.leaderboard(null, PlayerAccounts.Board.FRIENDS, 10).isEmpty(),
                        "a guest has no friends"));
    }

    /**
     * The daily challenge on the server: the first finished try of a day gives 25 coins, a better try replaces the
     * rolls without more coins, the list of the day has the fewest rolls first, and the days in a row and the week
     * follow the days that were finished; all of it survives a new start.
     */
    @Test
    void dailyChallengeOnTheServer() {
        PlayerAccounts server = accounts();
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        String omar = server.register("Omar", "long enough for all".toCharArray()).token();
        Optional<Integer> first = server.challengeDone(dana, 10);
        clock.advance(java.time.Duration.ofDays(1));
        Optional<Integer> second = server.challengeDone(dana, 9);
        Optional<Integer> better = server.challengeDone(dana, 7);
        Optional<Integer> worse = server.challengeDone(dana, 11);
        server.challengeDone(omar, 6);
        PlayerAccounts restarted = accounts();
        String later = restarted.login("Dana", "long enough for all".toCharArray()).token();
        PlayerAccounts.ChallengeDay today = restarted.challengeDay(later, 0, 5);
        PlayerAccounts.ChallengeDay yesterday = restarted.challengeDay(later, 1, 5);
        PlayerAccounts.ChallengeDay guest = restarted.challengeDay(null, 0, 1);
        assertAll(
                () -> assertEquals(Optional.of(DailyChallenge.COINS), first),
                () -> assertEquals(Optional.of(DailyChallenge.COINS), second, "a new day pays again"),
                () -> assertEquals(Optional.of(0), better),
                () -> assertEquals(Optional.of(0), worse),
                () -> assertEquals(java.util.List.of("Omar 6", "Dana 7"), today.best().stream()
                        .map(row -> row.name() + " " + row.rolls()).toList()),
                () -> assertEquals(7, today.mine()),
                () -> assertEquals(2, today.streak()),
                () -> assertEquals(java.util.List.of(false, false, false, false, false, true, true), today.week()),
                () -> assertEquals(java.util.List.of("Dana 10"), yesterday.best().stream()
                        .map(row -> row.name() + " " + row.rolls()).toList()),
                () -> assertEquals(10, yesterday.mine()),
                () -> assertEquals(1, guest.best().size()),
                () -> assertEquals(-1, guest.mine()),
                () -> assertEquals(2 * DailyChallenge.COINS, restarted.profile(later).orElseThrow().coins()),
                () -> assertEquals(Optional.empty(), server.challengeDone("no such key", 5)),
                () -> assertEquals(Optional.empty(), server.challengeDone(dana, 99), "no possible result"));
    }
}
