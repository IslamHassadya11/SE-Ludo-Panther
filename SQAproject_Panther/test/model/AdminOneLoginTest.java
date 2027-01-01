package model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The admin on the one login form that players and the admin share.
 */
class AdminOneLoginTest {

    private static final char[] GOOD = "panther-admin-2026".toCharArray();

    private static Admin admin() throws IOException {
        Path folder = Files.createTempDirectory("panther-one-login");
        folder.toFile().deleteOnExit();
        Admin admin = new Admin(folder, 1_000, new SecureRandom(),
                Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC));
        admin.createAccount("boss", GOOD.clone(), GOOD.clone());
        admin.enterAsGuest();
        return admin;
    }

    /**
     * The login of the admin opens the admin on the shared form. A login that is not the admin's is answered with
     * NO_MATCH and is not counted as a wrong try, because it may be the login of a player: the admin's own login
     * still works right after it, without a wait.
     */
    @Test
    void aLoginThatIsNotTheAdminsIsNotCounted() throws IOException {
        Admin admin = admin();
        Admin.LoginResult other = admin.loginIfAdmin("fahid", "some-player-password".toCharArray());
        Admin.LoginResult again = admin.loginIfAdmin("fahid", "some-player-password".toCharArray());
        Admin.LoginResult own = admin.loginIfAdmin("boss", GOOD.clone());
        assertAll(
                () -> assertEquals(Admin.LoginResult.Status.NO_MATCH, other.status()),
                () -> assertEquals(0, other.waitSeconds()),
                () -> assertEquals(Admin.LoginResult.Status.NO_MATCH, again.status()),
                () -> assertTrue(own.isSuccess()));
    }

    /**
     * A login that opened nothing at all, neither the admin nor a player, is counted as one wrong try: the first
     * one asks for a wait, and while that wait runs the next count answers LOCKED.
     */
    @Test
    void aLoginThatOpenedNothingIsCountedAsAWrongTry() throws IOException {
        Admin admin = admin();
        Admin.LoginResult first = admin.countFailedLogin();
        Admin.LoginResult second = admin.countFailedLogin();
        assertAll(
                () -> assertEquals(Admin.LoginResult.Status.FAILED, first.status()),
                () -> assertTrue(first.waitSeconds() >= 1, "the first wrong try asks for a wait"),
                () -> assertEquals(Admin.LoginResult.Status.LOCKED, second.status()));
    }
}
