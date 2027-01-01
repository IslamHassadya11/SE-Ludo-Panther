package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the saved login of the player profile of the admin.
 */
class AdminPlayerTest {

    private static final AdminPlayer.Login LOGIN = new AdminPlayer.Login("Admin12345", "the password of the player");

    @TempDir
    Path folder;

    private AdminPlayer store() {
        return new AdminPlayer(folder, 1000, new SecureRandom());
    }

    /**
     * Only the password of the admin opens the saved login, a changed password opens it too, and nothing of it can be
     * read in the file or while the admin is logged out.
     */
    @Test
    void onlyThePasswordOfTheAdminOpensTheLogin() throws Exception {
        AdminPlayer store = store();
        store.unlock("first admin password".toCharArray());
        assertTrue(store.login().isEmpty());
        store.remember(LOGIN);
        store.lock();
        assertTrue(store.login().isEmpty());
        String file = new String(Files.readAllBytes(folder.resolve("admin-player.dat")), StandardCharsets.ISO_8859_1);
        assertFalse(file.contains(LOGIN.name()) || file.contains(LOGIN.password()));

        AdminPlayer again = store();
        again.unlock("another password".toCharArray());
        assertTrue(again.login().isEmpty());
        again.unlock("first admin password".toCharArray());
        assertEquals(Optional.of(LOGIN), again.login());
        again.changeKey("second admin password".toCharArray());

        AdminPlayer later = store();
        later.unlock("first admin password".toCharArray());
        assertTrue(later.login().isEmpty());
        later.unlock("second admin password".toCharArray());
        assertEquals(Optional.of(LOGIN), later.login());
    }

    /**
     * The names and passwords of new profiles are ones the Panther server takes.
     */
    @Test
    void newProfilesHaveAGoodNameAndPassword() {
        AdminPlayer store = store();
        assertTrue(Player.isValidName(store.newName()));
        assertTrue(store.newPassword().length() >= PlayerAccounts.PASSWORD_MIN);
    }
}
