package controller;

import model.PlayedGame;
import model.PlayerAccounts;
import view.Assets;
import view.PlayerLoginPanel;

import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The account of the player at this computer: logging in and registering on the Panther server, the profile the
 * server last told, and logging out. The server is asked off the screen thread, so the window never freezes while
 * the answer is on its way. A password is sent once, wiped, and never kept here; after that only the key of the visit
 * is used.
 */
final class PlayerAccountController implements PlayerLoginPanel.Listener {

    /** The answer of the server to one request: what it gave, or the sentence that says why it gave nothing. */
    private record Answer<T>(T value, String problem) {
    }

    /** One request to the server. */
    @FunctionalInterface
    interface Request<T> {
        T ask(AccountClient client) throws IOException, AccountClient.Refused;
    }

    /**
     * One request to the server in the name of the logged-in player.
     *
     * @param <T> what the server gives
     */
    @FunctionalInterface
    interface Call<T> {

        /**
         * @param client talks to the server
         * @param token  the key of the visit of the logged-in player
         * @return what the server gave
         * @throws IOException           if the server cannot be reached
         * @throws AccountClient.Refused if the server refused
         */
        T ask(AccountClient client, String token) throws IOException, AccountClient.Refused;
    }

    /**
     * Where the player is right now, for the friends of the player.
     *
     * @param presence in the menu, in a room or in a game
     * @param level    the level of the game, or {@code null}
     */
    record Whereabouts(PlayerAccounts.Presence presence, model.Game.Level level) {
    }

    /** How often the game tells the server that the player is still there. */
    private static final int PRESENCE_MILLIS = 15_000;

    private final Supplier<String> server;
    private PlayerLoginPanel panel;
    /** The visit of the logged-in player, or {@code null} for a guest. */
    private AccountClient.Visit visit;
    /** Says where the player is; asked every time the server is told that the player is still there. */
    private Supplier<Whereabouts> whereabouts = () -> new Whereabouts(PlayerAccounts.Presence.MENU, null);
    /** Tells the server again and again that the player is still there, while a player is logged in. */
    private javax.swing.Timer presence;
    /** How many requests of friends and how many invitations wait for the player, as the server last told. */
    private int waitingRequests;
    private int waitingInvites;
    /**
     * The visits of other players who logged in at this computer through a row of New Game, by their name in small
     * letters. Their games count for their profiles; the pages of the game show the profile of the main player only.
     */
    private final java.util.Map<String, AccountClient.Visit> others = new java.util.LinkedHashMap<>();
    /** Told when the player is in, and when Back was pressed on the login screen. */
    private Runnable whenIn = () -> { };
    /** Told the name of a profile that was just created, right before the player goes in. */
    private java.util.function.Consumer<String> whenCreated = name -> { };
    private Runnable whenCancelled = () -> { };
    /** Checks whether a login of the form is the admin's; {@code null} while only players log in here. */
    private AdminGate adminGate;
    /** Told the name and a copy of the password of a login that worked; {@code null} while nobody keeps it. */
    private java.util.function.BiConsumer<String, char[]> keeper;

    /**
     * The login of the admin, as the one login form sees it. The form does not ask who logs in: a login is first
     * checked here, on this computer, and only a login that is not the admin's goes to the Panther server as the
     * login of a player.
     */
    interface AdminGate {

        /**
         * Checks whether a login is the admin's, without counting a wrong try. Called off the screen thread.
         *
         * @param username the typed username
         * @param password the typed password; the caller wipes it
         * @return the outcome: success logs the admin in
         */
        model.Admin.LoginResult check(String username, char[] password);

        /**
         * The login was the admin's: the game opens for the admin. Called on the screen thread.
         *
         * @param username the typed username
         * @param password the typed password, for the Panther server; wiped by the receiver
         */
        void enter(String username, char[] password);

        /**
         * The login fitted neither the admin nor a player: one wrong try is counted at the login of the admin.
         * Called off the screen thread.
         *
         * @return the outcome, with the seconds to wait before the next try
         */
        model.Admin.LoginResult wrong();
    }

    /**
     * @param server gives the address of the Panther server
     */
    PlayerAccountController(Supplier<String> server) {
        this.server = server;
    }

    /**
     * Connects this controller to the login screen of the player.
     *
     * @param panel the screen
     */
    void setScreen(PlayerLoginPanel panel) {
        this.panel = panel;
        panel.setListener(this);
    }

    /**
     * Prepares the login screen for a new login.
     *
     * @param whenIn        run when the player is logged in
     * @param whenCancelled run when Back is pressed
     */
    void openLogin(Runnable whenIn, Runnable whenCancelled) {
        this.whenIn = whenIn;
        this.whenCancelled = whenCancelled;
        panel.reset();
    }

    /**
     * @return {@code true} if a player is logged in
     */
    boolean isLoggedIn() {
        return visit != null;
    }

    /**
     * @return the key of the visit of the logged-in player, or an empty text for a guest
     */
    String token() {
        return visit == null ? "" : visit.token();
    }

    /**
     * @return the profile of the logged-in player as the server last told it, or empty for a guest
     */
    Optional<PlayerAccounts.Profile> profile() {
        return Optional.ofNullable(visit).map(AccountClient.Visit::profile);
    }

    /**
     * Logs the player out: the key of the visit is forgotten here at once and on the server in the background.
     */
    void logout() {
        if (visit == null) {
            return;
        }
        String token = visit.token();
        visit = null;
        for (String name : new java.util.ArrayList<>(others.keySet())) {
            logoutOther(name);
        }
        waitingRequests = 0;
        waitingInvites = 0;
        chatsCounted(0);
        if (presence != null) {
            presence.stop();
        }
        AccountClient client = new AccountClient(server.get());
        Thread.ofVirtual().start(() -> client.logout(token));
    }

    /**
     * From now on the server is told again and again that the logged-in player is still there and where, so friends
     * see the player online.
     *
     * @param whereabouts says where the player is right now
     */
    void keepPresence(Supplier<Whereabouts> whereabouts) {
        this.whereabouts = whereabouts;
        if (presence == null) {
            presence = new javax.swing.Timer(PRESENCE_MILLIS, e -> tellPresence());
        }
        if (visit != null) {
            presence.start();
            tellPresence();
        }
    }

    /**
     * Tells the server now where the player is, e.g. right after a game started.
     */
    void tellPresence() {
        if (visit == null) {
            return;
        }
        Whereabouts now = whereabouts.get();
        call((client, token) -> client.ping(token, now.presence(), now.level()), (waiting, problem) -> {
            if (waiting != null) {
                waitingRequests = waiting[0];
                waitingInvites = waiting[1];
                boolean more = waiting[2] != waitingChats;
                waitingChats = waiting[2];
                if (more && whenChatsChange != null) {
                    whenChatsChange.run();
                }
            }
        });
    }

    /**
     * Reads the online leaderboard. A guest can read it too, but has no friends to list.
     *
     * @param board  which players to list
     * @param period the time that counts
     * @param additional {@code false} to count only the classic games
     * @param then   run on the screen thread with the rows, or with {@code null} and the problem
     */
    void leaderboard(PlayerAccounts.Board board, PlayerAccounts.Period period, boolean additional,
                     java.util.function.BiConsumer<java.util.List<PlayerAccounts.Standing>, String> then) {
        String token = visit == null ? null : visit.token();
        ask(client -> client.leaderboard(token, board, period, 50, additional),
                answer -> then.accept(answer.value(), answer.problem()));
    }

    /**
     * Takes the profile the server just told for the logged-in player, e.g. after a purchase.
     *
     * @param fresh the visit with the profile of now
     */
    void adopt(AccountClient.Visit fresh) {
        if (visit != null && fresh != null && visit.token().equals(fresh.token())) {
            visit = fresh;
        }
    }

    /** How many lines of the chats with friends are new, as the server last told. */
    private int waitingChats;
    /** Run when the number of new chat lines changed. */
    private Runnable whenChatsChange;

    /**
     * @return how many lines of the chats with friends the player has not read, as the server last told
     */
    int waitingChats() {
        return visit == null ? 0 : waitingChats;
    }

    /**
     * Takes the number of new chat lines the chat window just read from the server.
     *
     * @param count how many lines are new
     */
    void chatsCounted(int count) {
        if (count != waitingChats) {
            waitingChats = count;
            if (whenChatsChange != null) {
                whenChatsChange.run();
            }
        }
    }

    /**
     * @param then run on the screen thread every time the number of new chat lines changed
     */
    void setWhenChatsChange(Runnable then) {
        this.whenChatsChange = then;
    }

    /**
     * @return how many requests of friends and invitations wait for the player, as the server last told
     */
    int waiting() {
        return waitingRequests + waitingInvites;
    }

    /**
     * Asks the server something in the name of the logged-in player, off the screen thread.
     *
     * @param request what to ask
     * @param then    run on the screen thread with what the server gave, or with {@code null} and the problem
     * @param <T>     what the server gives
     */
    <T> void call(Call<T> request, java.util.function.BiConsumer<T, String> then) {
        if (visit == null) {
            then.accept(null, Assets.Texts.get("player.problem.not_logged_in"));
            return;
        }
        String token = visit.token();
        ask(client -> request.ask(client, token), answer -> then.accept(answer.value(), answer.problem()));
    }

    /**
     * Logs another player in at this computer, through a row of New Game. The player who is logged in already is
     * simply found again.
     *
     * @param username the username
     * @param password the password; sent once and wiped
     * @param then     run on the screen thread with the profile, or with {@code null} and the problem
     */
    void loginOther(String username, char[] password, java.util.function.BiConsumer<PlayerAccounts.Profile, String>
            then) {
        ask(client -> {
            try {
                return client.login(username, password);
            } finally {
                Arrays.fill(password, '\0');
            }
        }, answer -> {
            if (answer.value() == null) {
                then.accept(null, answer.problem());
                return;
            }
            AccountClient.Visit in = answer.value();
            if (visit != null && visit.profile().name().equalsIgnoreCase(in.profile().name())) {
                // The main player logged in once more: the new visit is not needed.
                String spare = in.token();
                AccountClient client = new AccountClient(server.get());
                Thread.ofVirtual().start(() -> client.logout(spare));
                then.accept(visit.profile(), null);
                return;
            }
            AccountClient.Visit before = others.put(key(in.profile().name()), in);
            if (before != null) {
                String spare = before.token();
                AccountClient client = new AccountClient(server.get());
                Thread.ofVirtual().start(() -> client.logout(spare));
            }
            then.accept(in.profile(), null);
        });
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Logs out a player who logged in through a row of New Game. The main player stays logged in.
     *
     * @param name the name of the player
     */
    void logoutOther(String name) {
        AccountClient.Visit gone = others.remove(key(name));
        if (gone != null) {
            AccountClient client = new AccountClient(server.get());
            Thread.ofVirtual().start(() -> client.logout(gone.token()));
        }
    }

    /**
     * @param name the name of a player of a game
     * @return {@code true} if a player with that name is logged in at this computer, as the main player or through a
     *         row of New Game
     */
    boolean isLoggedIn(String name) {
        return visit != null && key(visit.profile().name()).equals(key(name)) || others.containsKey(key(name));
    }

    /**
     * Tells the server how a game ended for a player who is logged in at this computer.
     *
     * @param name   the name of the player
     * @param played the game as that player played it
     * @param then   run on the screen thread with the reward, or with {@code null} if there is none
     */
    void reportGame(String name, PlayedGame played, Consumer<PlayerAccounts.Reward> then) {
        if (visit != null && key(visit.profile().name()).equals(key(name))) {
            reportGame(played, then);
            return;
        }
        AccountClient.Visit other = others.get(key(name));
        if (other == null) {
            then.accept(null);
            return;
        }
        ask(client -> client.reward(other.token(), played), answer -> then.accept(answer.value()));
    }

    /**
     * Reads the profile of the logged-in player from the server again, for a screen that shows it.
     *
     * @param then run on the screen thread when the answer is there, with the problem or {@code null}
     */
    void refresh(Consumer<String> then) {
        if (visit == null) {
            then.accept(null);
            return;
        }
        String token = visit.token();
        ask(client -> client.profile(token), answer -> {
            if (answer.value() != null && visit != null && visit.token().equals(token)) {
                visit = answer.value();
            }
            then.accept(answer.problem());
        });
    }

    /**
     * Tells the server how a game ended for the logged-in player; the server keeps the game and decides the reward.
     *
     * @param played the game as the player played it
     * @param then   run on the screen thread with the reward, or with {@code null} if there is none
     */
    void reportGame(PlayedGame played, Consumer<PlayerAccounts.Reward> then) {
        if (visit == null) {
            then.accept(null);
            return;
        }
        String token = visit.token();
        ask(client -> {
            PlayerAccounts.Reward reward = client.reward(token, played);
            AccountClient.Visit fresh = client.profile(token);
            return new Object[]{reward, fresh};
        }, answer -> {
            if (answer.value() == null) {
                then.accept(null);
                return;
            }
            if (visit != null && visit.token().equals(token)) {
                visit = (AccountClient.Visit) answer.value()[1];
            }
            then.accept((PlayerAccounts.Reward) answer.value()[0]);
        });
    }

    /**
     * Reads the games of the logged-in player from the server, for the profile page and My report.
     *
     * @param then run on the screen thread with the games, or with {@code null} and the problem
     */
    void games(java.util.function.BiConsumer<AccountClient.Played, String> then) {
        if (visit == null) {
            then.accept(null, Assets.Texts.get("player.problem.not_logged_in"));
            return;
        }
        String token = visit.token();
        ask(client -> client.games(token), answer -> then.accept(answer.value(), answer.problem()));
    }

    // ------------------------------------------------------------------ the login screen

    @Override
    public void playerLoginRequested(String username, char[] password) {
        enter(username, password, false);
    }

    @Override
    public void playerRegisterRequested(String username, char[] password) {
        enter(username, password, true);
    }

    @Override
    public void playerLoginCancelled() {
        whenCancelled.run();
    }

    /**
     * @param told receives the name of a profile that was just created, right before the player goes in
     */
    void setWhenCreated(java.util.function.Consumer<String> told) {
        whenCreated = told == null ? name -> { } : told;
    }

    /**
     * @param gate the login of the admin, which the one login form checks first
     */
    void setAdminGate(AdminGate gate) {
        adminGate = gate;
    }

    /**
     * @param keeper told the name and a copy of the password when a login of the form worked, or {@code null}; it
     *               wipes the copy
     */
    void setKeeper(java.util.function.BiConsumer<String, char[]> keeper) {
        this.keeper = keeper;
    }

    /**
     * Logs a player in without the login screen.
     *
     * @param request     gives the visit, or {@code null} if there is no login to use; called off the screen thread
     * @param stillWanted {@code false} if the visit is not needed any more when the answer comes
     * @param then        run on the screen thread with the problem or {@code null}, unless it is not wanted any more
     */
    void enterWith(Request<AccountClient.Visit> request, java.util.function.BooleanSupplier stillWanted,
                   Consumer<String> then) {
        ask(request, answer -> {
            AccountClient.Visit in = answer.value();
            if (in != null && (visit != null || !stillWanted.getAsBoolean())) {
                // Somebody is logged in already, or the player left: the new visit is not needed.
                endVisit(in.token());
            } else if (in != null) {
                visit = in;
                if (presence != null) {
                    presence.start();
                }
                tellPresence();
            }
            if (stillWanted.getAsBoolean()) {
                then.accept(answer.problem());
            }
        });
    }

    private void endVisit(String token) {
        AccountClient client = new AccountClient(server.get());
        Thread.ofVirtual().start(() -> client.logout(token));
    }

    private void enter(String username, char[] password, boolean register) {
        panel.setBusy(true);
        AdminGate gate = adminGate;
        if (register || gate == null) {
            enterAsPlayer(username, password, register, null);
            return;
        }
        // One form for everybody: the login is the admin's if it fits the admin of this computer.
        char[] forAdmin = password.clone();
        Thread.ofVirtual().start(() -> {
            model.Admin.LoginResult admin;
            try {
                admin = gate.check(username, forAdmin);
            } catch (RuntimeException e) {
                admin = new model.Admin.LoginResult(model.Admin.LoginResult.Status.NO_MATCH, 0);
            } finally {
                // The copy for the check is wiped whatever the outcome; the admin's entry gets the original.
                Arrays.fill(forAdmin, '\0');
            }
            model.Admin.LoginResult outcome = admin;
            SwingUtilities.invokeLater(() -> {
                if (outcome.isSuccess()) {
                    panel.setBusy(false);
                    panel.reset();
                    gate.enter(username, password);
                    return;
                }
                enterAsPlayer(username, password, false, outcome);
            });
        });
    }

    /**
     * Logs a player in at the Panther server, or makes a new profile there.
     *
     * @param admin what the check of the admin's login said before, or {@code null} if nothing was checked
     */
    private void enterAsPlayer(String username, char[] password, boolean register, model.Admin.LoginResult admin) {
        AdminGate gate = adminGate;
        java.util.function.BiConsumer<String, char[]> keep = keeper;
        char[] copy = keep == null ? new char[0] : password.clone();
        ask(client -> {
            try {
                return register ? client.register(username, password) : client.login(username, password);
            } finally {
                Arrays.fill(password, '\0');
            }
        }, answer -> {
            if (answer.value() == null) {
                Arrays.fill(copy, '\0');
                if (admin == null || gate == null) {
                    panel.showProblem(answer.problem());
                    return;
                }
                switch (admin.status()) {
                    case NO_MATCH -> {
                        // The login opened nothing: it counts as a wrong try at the login of the admin too.
                        String problem = answer.problem();
                        Thread.ofVirtual().start(() -> {
                            gate.wrong();
                            SwingUtilities.invokeLater(() -> panel.showProblem(problem));
                        });
                    }
                    case LOCKED -> panel.showProblem(Assets.Texts.get("login.locked") + " "
                            + Assets.Texts.get("login.wait", admin.waitSeconds()));
                    case TAMPERED -> panel.showProblem(Assets.Texts.get("login.tampered"));
                    default -> panel.showProblem(answer.problem());
                }
                return;
            }
            if (visit != null) {
                // Another player was logged in here, e.g. the admin changes to another profile.
                endVisit(visit.token());
            }
            visit = answer.value();
            if (keep != null) {
                keep.accept(visit.profile().name(), copy);
            }
            panel.reset();
            if (presence != null) {
                presence.start();
            }
            if (register) {
                whenCreated.accept(visit.profile().name());
            }
            whenIn.run();
            tellPresence();
        });
    }

    /**
     * Asks the server for a short share code of a board; nobody needs to be logged in for it.
     *
     * @param shareCode the share code of the board
     * @param then      run on the screen thread with the short code, or with {@code null} if there is none
     */
    void shortBoardCode(String shareCode, Consumer<String> then) {
        ask(client -> client.shortBoardCode(shareCode), answer -> then.accept(
                answer.value() == null || answer.value().isEmpty() ? null : answer.value()));
    }

    /**
     * Asks the server for the board of a short share code.
     *
     * @param shortCode the short code
     * @param then      run on the screen thread with the share code of the board, or with {@code null}
     */
    void boardOfShortCode(String shortCode, Consumer<String> then) {
        ask(client -> client.boardOfShortCode(shortCode), answer -> then.accept(
                answer.value() == null || answer.value().isEmpty() ? null : answer.value()));
    }

    /**
     * Asks the server for the two numbers of the system report; nobody needs to be logged in for them.
     *
     * @param then run on the screen thread with the registered profiles and the server problems, or with
     *             {@code null} if the server gave no answer
     */
    void serverStats(Consumer<int[]> then) {
        ask(AccountClient::stats, answer -> then.accept(answer.value()));
    }

    /**
     * @param until when the ban ends, in milliseconds since 1970; 0 for a ban without an end
     * @param by    who banned the profile: {@code admin}, {@code checker} or {@code leaving}
     * @return what a banned player is told: that the profile is banned, until when, and why
     */
    static String bannedWords(long until, String by) {
        String when = until <= 0 ? Assets.Texts.get("banned.forever") : Assets.Texts.get("banned.until",
                java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(
                        java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault())));
        String why = java.util.Set.of("admin", "checker", "leaving").contains(by)
                ? " " + Assets.Texts.get("banned.by." + by) : "";
        return Assets.Texts.get("banned.title") + ". " + when + why;
    }

    /**
     * Asks the server off the screen thread and hands the answer back on the screen thread.
     */
    private <T> void ask(Request<T> request, Consumer<Answer<T>> then) {
        AccountClient client = new AccountClient(server.get());
        new SwingWorker<Answer<T>, Void>() {
            @Override
            protected Answer<T> doInBackground() {
                try {
                    return new Answer<>(request.ask(client), null);
                } catch (AccountClient.Refused e) {
                    if (e.isBan()) {
                        return new Answer<>(null, bannedWords(e.until(), e.by()));
                    }
                    if ("chat_muted".equals(e.reason()) && e.until() > 0) {
                        // A writer of several messages with bad words is told until when the chats are closed.
                        return new Answer<>(null, Assets.Texts.get("player.problem.chat_muted",
                                java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant
                                        .ofEpochMilli(e.until()).atZone(java.time.ZoneId.systemDefault()))));
                    }
                    // Every reason the game has words for is told with them: a wrong login, an unknown friend, too
                    // few coins in the shop and so on.
                    String words = "player.problem." + e.reason();
                    return new Answer<>(null, Assets.Texts.get(Assets.Texts.contains(words) ? words
                            : "player.problem.unknown"));
                } catch (IOException e) {
                    return new Answer<>(null, Assets.Texts.get("player.problem.offline"));
                }
            }

            @Override
            protected void done() {
                try {
                    then.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    then.accept(new Answer<>(null, Assets.Texts.get("player.problem.unknown")));
                } catch (ExecutionException e) {
                    then.accept(new Answer<>(null, Assets.Texts.get("player.problem.unknown")));
                }
            }
        }.execute();
    }
}
