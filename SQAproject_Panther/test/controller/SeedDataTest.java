package controller;

import model.FriendChats;
import model.Moderation;
import model.PlayedGame;
import model.PlayerAccounts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The step that fills the data folder of a new server with sample data from a file: the profiles are made through
 * the rules of the server, on the days the file says; a folder that already holds players is refused; and a file
 * with a mistake changes nothing.
 */
class SeedDataTest {

    private static final Clock NOW = Clock.fixed(Instant.parse("2027-01-01T15:00:00Z"), ZoneOffset.UTC);

    private static final List<String> FILE = List.of(
            "# three players",
            "seed 7",
            "player Dana  first-Password-11 joined=2026-12-01 color=22C55E picture=CROWNED games=20 skill=0.9 "
                    + "items=2 challenges=3",
            "player Omar  second-Password-22 joined=2026-12-05 games=8 skill=0.2",
            "player Zed   third-Password-33 joined=2026-12-10",
            "",
            "friends Dana Omar",
            "friends Omar Dana",
            "request Zed Dana",
            "chat 2026-12-06 Omar Dana Good   game!",
            "chat 2026-12-07 Dana Omar Rematch?",
            "report 2026-12-12 Dana Zed STALLING Waits on every turn.",
            "bug 2026-12-13 Omar The timer stopped.",
            "checker 2026-12-20 Zed LUCK 0.97 41|120|350",
            "ban 2026-12-21 Zed 365",
            "ban 2026-12-22 Omar 7",
            "lift 2026-12-23 Omar");

    @TempDir
    Path folder;

    /**
     * The file becomes the data of a server: profiles that log in with their passwords and joined on their days,
     * games on days of the story with XP and coins worked out by the server, friends, a waiting request, the chat,
     * the reports, and the ban that still runs.
     */
    @Test
    void theFileBecomesTheDataOfAServer() throws Exception {
        Path data = folder.resolve("data");
        SeedData.Summary made = SeedData.run(data, FILE, NOW);
        PlayerAccounts accounts = new PlayerAccounts(data);
        PlayerAccounts.Entry dana = accounts.login("dana", "first-Password-11".toCharArray());
        PlayerAccounts.Entry omar = accounts.login("Omar", "second-Password-22".toCharArray());
        PlayerAccounts.Profile profile = accounts.profile(dana.token()).orElseThrow();
        List<PlayedGame> games = accounts.games(dana.token()).orElseThrow();
        PlayerAccounts.Friends friends = accounts.friends(dana.token()).orElseThrow();
        Moderation moderation = new Moderation(data);
        FriendChats chats = new FriendChats(data);
        String file = Files.readString(data.resolve(PlayerAccounts.FILE));
        assertAll(
                () -> assertEquals(3, made.profiles()),
                () -> assertEquals(1, made.friends(), "a pair that stands on two lines becomes friends once"),
                () -> assertEquals(2, made.chats()),
                () -> assertEquals(3, made.cases()),
                () -> assertEquals(1, made.bans(), "the lifted ban does not run"),
                () -> assertTrue(dana.isIn()),
                () -> assertTrue(omar.isIn()),
                () -> assertEquals(PlayerAccounts.Refusal.WRONG_LOGIN,
                        accounts.login("Zed", "first-Password-11".toCharArray()).refusal()),
                () -> assertFalse(file.contains("first-Password-11"), "only the salted hash of a password is kept"),
                () -> assertEquals("Dana", profile.name()),
                () -> assertEquals(LocalDate.of(2026, 12, 1), profile.joined()),
                () -> assertEquals(0x22C55E, profile.color()),
                () -> assertEquals(made.games(), games.size() + accounts.games(omar.token()).orElseThrow().size()),
                () -> assertTrue(games.size() >= 15, "most of the twenty games found a day"),
                () -> assertEquals(games.size(), profile.games()),
                () -> assertTrue(games.stream().noneMatch(game -> game.day().isBefore(LocalDate.of(2026, 12, 1))
                        || game.day().isAfter(LocalDate.of(2027, 1, 1))), "every game is on a day of the story"),
                () -> assertTrue(games.stream().map(PlayedGame::day).distinct().count() > 5, "on many days"),
                () -> assertTrue(profile.wins() > games.size() / 2, "a strong player wins most games"),
                () -> assertTrue(profile.xp() > 0 && profile.level() > 1, "the server worked the XP out"),
                () -> assertFalse(profile.owned().isEmpty(), "bought with the coins of the games"),
                () -> assertEquals(List.of("Omar"), friends.friends().stream().map(PlayerAccounts.Friend::name)
                        .toList()),
                () -> assertEquals(List.of("Zed"), friends.requests()),
                () -> assertEquals(List.of("Good game!", "Rematch?"), chats.read("Dana", "Omar", 0).stream()
                        .map(FriendChats.Line::text).toList()),
                () -> assertTrue(chats.read("Dana", "Omar", 0).get(0).time()
                        < Instant.parse("2026-12-07T00:00:00Z").toEpochMilli(), "the chat is on its day"),
                () -> assertEquals(List.of(Moderation.Kind.CHECKER, Moderation.Kind.BUG, Moderation.Kind.PLAYER),
                        moderation.cases().stream().map(Moderation.Case::kind).toList(), "newest first"),
                () -> assertTrue(moderation.banOf("Zed").isPresent()),
                () -> assertTrue(moderation.banOf("Omar").isEmpty()),
                () -> assertFalse(Files.exists(folder.resolve("data.seed-work")), "the work folder is gone"));
    }

    /**
     * A folder that already holds players is refused and stays as it was.
     */
    @Test
    void aFolderWithPlayersIsRefused() throws Exception {
        Path data = folder.resolve("data");
        SeedData.run(data, FILE.subList(0, 4), NOW);
        String before = Files.readString(data.resolve(PlayerAccounts.FILE));
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> SeedData.run(data, FILE, NOW));
        assertTrue(refused.getMessage().contains("already holds"));
        assertEquals(before, Files.readString(data.resolve(PlayerAccounts.FILE)));
        assertEquals(2, new PlayerAccounts(data).count());
    }

    /**
     * A file with a mistake names its line and leaves the data folder empty: an unknown kind of line, a player who
     * is not in the file, a day after today, a ban of a length the game does not have, and a password the server
     * refuses.
     */
    @Test
    void aMistakeInTheFileChangesNothing() {
        Path data = folder.resolve("data");
        for (List<String> lines : List.of(
                List.of("player Dana first-Password-11 joined=2026-12-01", "dance Dana"),
                List.of("player Dana first-Password-11 joined=2026-12-01", "friends Dana Nobody"),
                List.of("player Dana first-Password-11 joined=2026-12-01", "bug 2027-02-01 Dana too late"),
                List.of("player Dana first-Password-11 joined=2026-12-01", "ban 2026-12-05 Dana 2"),
                List.of("player Dana first-Password-11 joined=2026-12-01", "report 2026-12-05 Dana Dana LUCK x"))) {
            IllegalArgumentException mistake = assertThrows(IllegalArgumentException.class,
                    () -> SeedData.run(data, lines, NOW), lines.get(1));
            assertTrue(mistake.getMessage().startsWith("Line 2 "), mistake.getMessage());
        }
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> SeedData.run(data, List.of("player Dana short joined=2026-12-01"), NOW));
        assertTrue(refused.getMessage().contains("PASSWORD_TOO_SHORT"), refused.getMessage());
        assertEquals(0, new PlayerAccounts(data).count());
        assertFalse(Files.exists(folder.resolve("data.seed-work")));
    }
}
