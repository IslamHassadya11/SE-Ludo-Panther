package controller;

import model.AdminPlayer;

import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * The player profile of the admin. The admin plays like every player: Edit Profile opens the profile page at once.
 * The first time, a profile is made on the Panther server with a name like Admin48213; its login is kept encrypted by
 * {@link AdminPlayer}, and from then on the admin is logged in to it together with the login of the admin.
 */
final class AdminPlayerController {

    /** How many names are tried when a new profile finds its name taken. */
    private static final int NAMES_TO_TRY = 6;

    private final PlayerAccountController account;
    private final AdminPlayer store;
    /** The work on the saved login, one step after the other and never on the screen thread. */
    private volatile CompletableFuture<Void> ready = CompletableFuture.completedFuture(null);
    /** Grows with every login and log-out of the admin, so a late answer of the server is recognised. */
    private volatile int session;
    private boolean opening;

    AdminPlayerController(PlayerAccountController account, AdminPlayer store) {
        this.account = account;
        this.store = store;
    }

    /**
     * The admin logged in: the player profile of the admin, if there is one already, is logged in too.
     *
     * @param password a copy of the password of the admin; wiped here
     * @param whenIn   run on the screen thread once the profile is there
     */
    void adminLoggedIn(char[] password, Runnable whenIn) {
        session++;
        opening = false;
        step(() -> {
            try {
                store.unlock(password);
            } finally {
                Arrays.fill(password, '\0');
            }
        });
        enter(false, problem -> {
            if (account.isLoggedIn()) {
                whenIn.run();
            }
        });
    }

    /**
     * The admin logged out: the saved login is locked again.
     */
    void adminLoggedOut() {
        session++;
        opening = false;
        step(store::lock);
    }

    /**
     * The password of the admin was changed: the saved login is encrypted with the new one.
     *
     * @param password a copy of the new password; wiped here
     */
    void adminPasswordChanged(char[] password) {
        step(() -> {
            try {
                store.changeKey(password);
            } catch (IOException e) {
                // The old file stays; a new profile login is asked for after the next login of the admin.
            } finally {
                Arrays.fill(password, '\0');
            }
        });
    }

    /**
     * Logs the admin in to the player profile, and makes the profile first if there is none.
     *
     * @param then run on the screen thread with the problem, or with {@code null} when the profile is there; not run
     *             if the admin logged out meanwhile or the profile is being opened already
     */
    void open(Consumer<String> then) {
        if (opening) {
            return;
        }
        opening = true;
        enter(true, problem -> {
            opening = false;
            then.accept(problem);
        });
    }

    /**
     * Keeps a login the admin typed, or a password the admin changed, for the next time.
     *
     * @param name     the name of the player
     * @param password a copy of the password; wiped here
     */
    void remember(String name, char[] password) {
        AdminPlayer.Login login = new AdminPlayer.Login(name, new String(password));
        Arrays.fill(password, '\0');
        step(() -> keep(login));
    }

    /**
     * @param name the name of the player who is logged in
     * @return the password of that player if it is the saved one, so the admin does not type it
     */
    Optional<char[]> passwordOf(String name) {
        return store.login().filter(login -> login.name().equalsIgnoreCase(name))
                .map(login -> login.password().toCharArray());
    }

    private void enter(boolean create, Consumer<String> then) {
        int mine = session;
        CompletableFuture<Void> before = ready;
        account.enterWith(client -> {
            before.join();
            Optional<AdminPlayer.Login> saved = store.login();
            if (saved.isPresent()) {
                return client.login(saved.get().name(), saved.get().password().toCharArray());
            }
            return create && mine == session ? register(client) : null;
        }, () -> mine == session, then);
    }

    private AccountClient.Visit register(AccountClient client) throws IOException, AccountClient.Refused {
        String password = store.newPassword();
        for (int left = NAMES_TO_TRY; ; left--) {
            String name = store.newName();
            try {
                AccountClient.Visit visit = client.register(name, password.toCharArray());
                keep(new AdminPlayer.Login(visit.profile().name(), password));
                return visit;
            } catch (AccountClient.Refused e) {
                if (left <= 1 || !"name_taken".equals(e.reason())) {
                    throw e;
                }
            }
        }
    }

    private void keep(AdminPlayer.Login login) {
        try {
            store.remember(login);
        } catch (IOException e) {
            // The profile works until the admin logs out; then the login is asked for again.
        }
    }

    /** Runs a step after the steps before it, also after one that failed. */
    private void step(Runnable work) {
        ready = ready.handleAsync((nothing, failed) -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                // Without the saved login the admin still can log in to a player profile by hand.
            }
            return null;
        });
    }
}
