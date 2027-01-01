package controller;

import model.PlayerAccounts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.PlayerLoginPanel;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the account of the player at this computer against a real server on this computer: registering and
 * logging in from the login screen, a refused login, the reward of a game, and logging out.
 */
class PlayerAccountControllerTest {

    @TempDir
    Path folder;

    private RoomServerController server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    private PlayerAccountController controller() throws Exception {
        server = new RoomServerController("127.0.0.1", 0,
                new PlayerAccounts(folder, 1000, new SecureRandom(), Clock.systemUTC()));
        String address = "http://127.0.0.1:" + server.port();
        return new PlayerAccountController(() -> address);
    }

    private static void onScreen(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    private static void waitFor(BooleanSupplier done) throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < end) {
            AtomicReference<Boolean> now = new AtomicReference<>(false);
            SwingUtilities.invokeAndWait(() -> now.set(done.getAsBoolean()));
            if (now.get()) {
                return;
            }
            Thread.sleep(20);
        }
        fail("the server did not answer in time");
    }

    /**
     * Register logs the new player in; a wrong password stays on the screen and tells nobody; the right one logs in;
     * a finished game brings the reward the server decided and the profile grows; logging out makes a guest again.
     */
    @Test
    void registerLogInRewardAndLogOut() throws Exception {
        PlayerAccountController account = controller();
        AtomicInteger in = new AtomicInteger();
        AtomicInteger cancelled = new AtomicInteger();
        AtomicReference<PlayerLoginPanel> panel = new AtomicReference<>();
        onScreen(() -> {
            panel.set(new PlayerLoginPanel());
            account.setScreen(panel.get());
            account.openLogin(in::incrementAndGet, cancelled::incrementAndGet);
            account.playerRegisterRequested("Dana", "long enough for all".toCharArray());
        });
        waitFor(() -> in.get() == 1);
        String registered = account.profile().orElseThrow().name();
        onScreen(account::logout);
        boolean guestAgain = !account.isLoggedIn();

        onScreen(() -> {
            account.openLogin(in::incrementAndGet, cancelled::incrementAndGet);
            account.playerLoginRequested("Dana", "not my password".toCharArray());
        });
        // A wrong password makes the account wait a second before the next try.
        Thread.sleep(1400);
        waitFor(() -> true);
        int afterWrong = in.get();
        boolean stillGuest = !account.isLoggedIn();

        onScreen(() -> account.playerLoginRequested("dana", "long enough for all".toCharArray()));
        waitFor(() -> in.get() == 2);
        AtomicReference<PlayerAccounts.Reward> reward = new AtomicReference<>();
        CountDownLatch rewarded = new CountDownLatch(1);
        onScreen(() -> account.reportGame(played(2, 4, false), got -> {
            reward.set(got);
            rewarded.countDown();
        }));
        assertTrue(rewarded.await(20, TimeUnit.SECONDS));
        PlayerAccounts.Profile after = account.profile().orElseThrow();
        onScreen(account::playerLoginCancelled);
        assertAll(
                () -> assertEquals("Dana", registered),
                () -> assertTrue(guestAgain),
                () -> assertEquals(1, afterWrong, "a wrong password logs nobody in"),
                () -> assertTrue(stillGuest),
                () -> assertEquals(new PlayerAccounts.Reward(70, 30), reward.get(),
                        "2nd place with 4 right answers, the first game of the day"),
                () -> assertEquals(70, after.xp()),
                () -> assertEquals(30, after.coins()),
                () -> assertEquals(1, after.games()),
                () -> assertEquals(1, cancelled.get()));
    }

    /**
     * A guest has no profile, and reporting a game or refreshing does nothing but answer.
     */
    @Test
    void aGuestHasNoProfile() throws Exception {
        PlayerAccountController account = controller();
        AtomicReference<Object> reward = new AtomicReference<>("not called");
        AtomicReference<String> problem = new AtomicReference<>("not called");
        onScreen(() -> {
            account.reportGame(played(1, 0, false), reward::set);
            account.refresh(problem::set);
            account.logout();
        });
        assertAll(
                () -> assertFalse(account.isLoggedIn()),
                () -> assertTrue(account.profile().isEmpty()),
                () -> assertNull(reward.get()),
                () -> assertNull(problem.get()));
    }

    /**
     * A Medium classic game of 20 minutes as one player played it, with these right answers and this place.
     */
    private static model.PlayedGame played(int place, int right, boolean computer) {
        return new model.PlayedGame(java.time.LocalDate.of(2020, 1, 1), model.Game.Level.MEDIUM,
                computer ? model.PlayedGame.Mode.COMPUTER : model.PlayedGame.Mode.CLASSIC, place, 4,
                java.util.List.of(right), java.util.List.of(), 0, 1, 0, 0, 0, 0, 1200, computer);
    }
}
