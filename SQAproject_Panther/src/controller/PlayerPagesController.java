package controller;

import model.PlayerAccounts;
import model.PlayerReport;
import view.Assets;
import view.FriendsPanel;
import view.MyItemsPanel;
import view.MyReportPanel;
import view.PlayerEditWindow;
import view.PlayerProfilePanel;
import view.ShopPanel;

import javax.swing.Timer;
import java.util.Arrays;
import java.util.List;

/**
 * The pages of a logged-in player: the profile page and the friends page, with the Edit window. Every number on them
 * comes from the Panther server: the profile, the games the reports are worked out from, and the friends with where
 * they are. While the friends page is open it asks the server again every few seconds, so a friend who comes online
 * or an invitation shows up by itself.
 */
final class PlayerPagesController implements PlayerProfilePanel.Listener, FriendsPanel.Listener,
        PlayerEditWindow.Listener, MyReportPanel.Listener, ShopPanel.Listener, MyItemsPanel.Listener {

    /** How often the open friends page asks the server again. */
    private static final int FRIENDS_MILLIS = 8_000;

    private final AppController app;
    private final PlayerAccountController account;
    private PlayerProfilePanel profilePanel;
    private FriendsPanel friendsPanel;
    private MyReportPanel reportPanel;
    private ShopPanel shopPanel;
    private MyItemsPanel itemsPanel;
    /** The screen Back of the shop returns to. */
    private AppController.Screen shopCameFrom = AppController.Screen.MENU;
    /** The games and the achievements of the player, as the server last told them. */
    private AccountClient.Played played = new AccountClient.Played(List.of(), List.of());
    private PlayerAccounts.Friends friends;
    /** The friend who is invited as soon as the room of the player is open, or {@code null}. */
    private String inviteWhenRoomOpens;
    /** The screen Back of the friends page returns to. */
    private AppController.Screen friendsCameFrom = AppController.Screen.PLAYER_PROFILE;
    private final Timer friendsRefresh = new Timer(FRIENDS_MILLIS, e -> refreshFriendsIfShown());
    /** The days in a row the player finished the daily challenge, as the server counts them. */
    private int dailyStreak;

    /**
     * @param app     shows the screens
     * @param account the account of the player at this computer
     */
    PlayerPagesController(AppController app, PlayerAccountController account) {
        this.app = app;
        this.account = account;
    }

    /**
     * Connects this controller to its screens.
     *
     * @param profilePanel the profile page
     * @param friendsPanel the friends page
     * @param reportPanel  My report
     * @param shopPanel    the Panther Shop
     * @param itemsPanel   My items
     */
    void setScreens(PlayerProfilePanel profilePanel, FriendsPanel friendsPanel, MyReportPanel reportPanel,
                    ShopPanel shopPanel, MyItemsPanel itemsPanel) {
        this.shopPanel = shopPanel;
        shopPanel.setListener(this);
        this.itemsPanel = itemsPanel;
        itemsPanel.setListener(this);
        this.profilePanel = profilePanel;
        this.friendsPanel = friendsPanel;
        this.reportPanel = reportPanel;
        profilePanel.setListener(this);
        // The Chat with friends key counts the new lines the server tells about with every sign of life.
        account.setWhenChatsChange(() -> profilePanel.showNewChatLines(account.waitingChats()));
        friendsPanel.setListener(this);
        reportPanel.setListener(this);
    }

    /**
     * @return the games and the achievements of the player, as the server last told them
     */
    AccountClient.Played played() {
        return played;
    }

    // ------------------------------------------------------------------ the profile page

    /**
     * Opens the profile page: it shows what is known at once and then what the server says now.
     */
    void openProfile() {
        if (account.profile().isEmpty()) {
            return;
        }
        showProfile();
        app.showScreen(AppController.Screen.PLAYER_PROFILE);
        account.refresh(problem -> account.call((client, token) -> client.games(token), (games, gamesProblem) -> {
            if (games != null) {
                played = games;
            }
            account.call((client, token) -> client.friends(token), (now, friendsProblem) -> {
                if (now != null) {
                    friends = now;
                }
                showProfile();
                app.refreshSession();
            });
            // The daily streak of the account, for the line beside the coins.
            account.call((client, token) -> client.challengeDay(token, 0), (day, dayProblem) -> {
                if (day != null) {
                    dailyStreak = day.streak();
                    profilePanel.showDailyStreak(dailyStreak);
                }
            });
        }));
    }

    /**
     * Opens the Edit window of the logged-in player over another screen: the admin edits the online profile from the
     * admin's own page.
     *
     * @param over a component of the screen the window stands over
     */
    void editOver(java.awt.Component over) {
        account.profile().ifPresent(profile -> PlayerEditWindow.show(over, profile, this, app.adminIsIn()));
    }

    /**
     * Forgets everything about the player who logs out, so the next player never sees it.
     */
    void forget() {
        friendsRefresh.stop();
        requestsWatch.stop();
        closeChat();
        announced.clear();
        friends = null;
        inviteWhenRoomOpens = null;
        dailyStreak = 0;
        played = new AccountClient.Played(List.of(), List.of());
    }

    /**
     * Fills the pages of the logged-in player again with what is known. The pages are built anew when the language
     * or the look changes, and a page that was open under Settings must come back with everything on it.
     */
    void fillAgain() {
        if (account.profile().isEmpty()) {
            return;
        }
        requestsShownAgain();
        showProfile();
        showFriends();
        account.profile().ifPresent(profile -> {
            itemsPanel.show(profile);
            reportPanel.show(profile, played.games());
        });
    }

    /**
     * The admin of the game sets the panther coins of the admin's own profile, to try out the Panther Shop: a
     * window asks for the number, the Panther server takes it, and the page shows the profile of now.
     */
    @Override
    public void profileCoinsChosen() {
        if (!app.adminIsIn()) {
            return;
        }
        account.profile().ifPresent(profile -> view.CoinsWindow.ask(profilePanel, profile.name(), profile.coins())
                .ifPresent(coins -> app.moderation().setCoins(profile.name(), coins, taken -> {
                    if (!taken) {
                        profilePanel.showMessage(Assets.Texts.get("coins.title"), Assets.Texts.get("coins.failed"));
                        return;
                    }
                    account.refresh(problem -> {
                        showProfile();
                        app.refreshSession();
                        profilePanel.showMessage(Assets.Texts.get("coins.title"), Assets.Texts.get("coins.done"));
                    });
                })));
    }

    private void showProfile() {
        profilePanel.showAdminKeys(app.adminIsIn());
        account.profile().ifPresent(profile -> profilePanel.show(profile, new PlayerReport(played.games(), null),
                played.achievements(), friends));
        profilePanel.showDailyStreak(dailyStreak);
        profilePanel.showNewChatLines(account.waitingChats());
    }

    @Override
    public void profileClosed() {
        app.showMenu();
    }

    @Override
    public void profileShopChosen() {
        openShop(AppController.Screen.PLAYER_PROFILE);
    }

    // ------------------------------------------------------------------ the Panther Shop

    /**
     * Opens the Panther Shop. A guest can look at everything; buying needs a profile.
     *
     * @param from the screen its Back returns to
     */
    void openShop(AppController.Screen from) {
        shopCameFrom = from;
        shopPanel.showMessage(" ", false);
        shopPanel.show(account.profile().orElse(null));
        app.showScreen(AppController.Screen.SHOP);
        // The coins as the server has them now.
        account.refresh(problem -> shopPanel.show(account.profile().orElse(null)));
    }

    @Override
    public void shopClosed() {
        if (shopCameFrom == AppController.Screen.PLAYER_PROFILE && account.isLoggedIn()) {
            openProfile();
        } else if (shopCameFrom == AppController.Screen.FRIENDS && account.isLoggedIn()) {
            openFriends(friendsCameFrom);
        } else {
            app.showMenu();
        }
    }

    @Override
    public void shopBuyRequested(model.Shop.Item item) {
        if (!account.isLoggedIn()) {
            shopPanel.showMessage(Assets.Texts.get("shop.logInToBuy"), true);
            return;
        }
        String name = ShopPanel.words("shop.item." + item.id());
        account.call((client, token) -> client.buy(token, item.id()), (fresh, problem) -> {
            if (fresh == null) {
                shopPanel.showMessage(problem, true);
                return;
            }
            account.adopt(fresh);
            shopPanel.show(fresh.profile());
            shopPanel.showMessage(Assets.Texts.get("shop.bought", name), false);
            app.refreshSession();
        });
    }

    @Override
    public void shopUseRequested(model.Shop.Item item, boolean on) {
        String name = ShopPanel.words("shop.item." + item.id());
        account.call((client, token) -> client.use(token, item.id(), on), (fresh, problem) -> {
            if (fresh == null) {
                shopPanel.showMessage(problem, true);
                return;
            }
            account.adopt(fresh);
            shopPanel.show(fresh.profile());
            shopPanel.showMessage(ShopPanel.words(on ? "shop.nowInUse" : "shop.outOfUse", name), false);
        });
    }

    // ------------------------------------------------------------------ My items

    /**
     * My items on the profile page: the page of everything the player owns opens, as the profile has it now.
     */
    @Override
    public void profileItemsChosen() {
        account.profile().ifPresent(profile -> {
            itemsPanel.show(profile);
            app.showScreen(AppController.Screen.MY_ITEMS);
        });
    }

    /**
     * Back on My items returns to the profile page.
     */
    @Override
    public void myItemsClosed() {
        showProfile();
        app.showScreen(AppController.Screen.PLAYER_PROFILE);
    }

    /**
     * Use on My items, or the pill of the thing in use: the server puts the thing in use or takes it off, and the
     * page and the profile show what it answered.
     */
    @Override
    public void myItemsLookChosen(model.Shop.Item item, boolean on) {
        account.call((client, token) -> client.use(token, item.id(), on), (fresh, problem) -> {
            if (fresh != null) {
                account.adopt(fresh);
                account.profile().ifPresent(itemsPanel::show);
                showProfile();
                app.refreshSession();
            }
        });
    }

    @Override
    public void profileEditChosen() {
        account.profile().ifPresent(profile -> PlayerEditWindow.show(profilePanel, profile, this, app.adminIsIn()));
    }

    @Override
    public void profileLogOutChosen() {
        logOut();
    }

    @Override
    public void profileAchievementsChosen() {
        app.achievementsChosen();
    }

    @Override
    public void profileReportChosen() {
        openReport();
    }

    // ------------------------------------------------------------------ My report

    /**
     * Opens My report with the games the server told last, and asks the server for the games of now.
     */
    void openReport() {
        if (account.profile().isEmpty()) {
            return;
        }
        account.profile().ifPresent(profile -> reportPanel.show(profile, played.games()));
        app.showScreen(AppController.Screen.MY_REPORT);
        account.call((client, token) -> client.games(token), (games, problem) -> {
            if (games != null && !games.equals(played)) {
                played = games;
                account.profile().ifPresent(profile -> reportPanel.show(profile, played.games()));
            }
        });
    }

    @Override
    public void myReportClosed() {
        openProfile();
    }

    @Override
    public void practiceWeakTopics(model.Question.Topic topic) {
        app.practiceTopic(topic);
    }

    @Override
    public void profileFriendsChosen() {
        openFriends(AppController.Screen.PLAYER_PROFILE);
    }

    /** The chat with friends; made when it is first opened. */
    private ChatController chat;

    /**
     * Chat with friends on the Profile screen: the chat window opens over the screen.
     */
    @Override
    public void profileChatChosen() {
        if (chat == null) {
            chat = new ChatController(account, new ChatController.Host() {
                @Override
                public java.util.Optional<PlayerAccounts.Invite> roomForInvite() {
                    return app.roomForInvite();
                }

                @Override
                public void inviteToNewRoom(String name) {
                    friendInviteRequested(name);
                }

                @Override
                public void report(String myName, view.ReportWindows.Candidate friend) {
                    app.moderation().reportPlayer(myName, java.util.List.of(friend), "");
                }

                @Override
                public void newLinesCounted(int count) {
                    profilePanel.showNewChatLines(count);
                }
            });
        }
        chat.open(profilePanel);
    }

    /**
     * Closes the chat with friends if it is open, e.g. when the player logs out or leaves the Profile screen.
     */
    void closeChat() {
        if (chat != null) {
            chat.close();
        }
    }

    private void logOut() {
        app.logOutChosen();
    }

    // ------------------------------------------------------------------ the Edit window

    @Override
    public void colorChosen(PlayerEditWindow.Pane pane, int rgb) {
        account.call((client, token) -> {
            client.recolor(token, rgb);
            return Boolean.TRUE;
        }, (done, problem) -> {
            if (done == null) {
                pane.showMessage(problem, true);
                return;
            }
            pane.showColor(rgb);
            account.refresh(ignored -> {
                showProfile();
                showFriends();
            });
        });
    }

    @Override
    public void pictureChosen(PlayerEditWindow.Pane pane, model.PlayerAccounts.Picture picture) {
        account.call((client, token) -> {
            client.repicture(token, picture, app.moderation().adminVisit());
            return Boolean.TRUE;
        }, (done, problem) -> {
            if (done == null) {
                pane.showMessage(problem, true);
                return;
            }
            pane.showPicture(picture);
            account.refresh(ignored -> {
                showProfile();
                showFriends();
            });
        });
    }

    @Override
    public void passwordChangeRequested(PlayerEditWindow.Pane pane, char[] typed, char[] next) {
        String name = account.profile().map(PlayerAccounts.Profile::name).orElse("");
        if (typed.length == 0 || next.length == 0) {
            pane.showMessage(Assets.Texts.get("player.edit.fill"), true);
            return;
        }
        // A new password that is too short or too long is said at once, before anything is sent.
        if (next.length < PlayerAccounts.PASSWORD_MIN || next.length > PlayerAccounts.PASSWORD_MAX) {
            pane.showMessage(Assets.Texts.get(next.length < PlayerAccounts.PASSWORD_MIN
                    ? "player.problem.password_too_short" : "player.problem.password_too_long"), true);
            Arrays.fill(typed, '\0');
            Arrays.fill(next, '\0');
            return;
        }
        // The password of now is always typed, also by the admin for the online profile. The login of that profile
        // that is kept for the admin follows the new password, so it still opens with the login of the admin.
        char[] current = typed;
        char[] copy = app.knownPasswordOf(name).isPresent() ? next.clone() : new char[0];
        account.call((client, token) -> {
            try {
                client.changePassword(token, current, next);
                return Boolean.TRUE;
            } finally {
                Arrays.fill(current, '\0');
                Arrays.fill(next, '\0');
            }
        }, (done, problem) -> {
            if (done != null && copy.length > 0) {
                app.keepPlayerPassword(name, copy);
            } else {
                Arrays.fill(copy, '\0');
            }
            // Here a wrong password is the one typed as the password of now, not a wrong login.
            String said = Assets.Texts.get("player.problem.wrong_login").equals(problem)
                    ? Assets.Texts.get("player.problem.wrong_current") : problem;
            pane.showMessage(done == null ? said : Assets.Texts.get("player.edit.saved"), done == null);
        });
    }

    // ------------------------------------------------------------------ the friends page

    /**
     * Opens the friends page.
     *
     * @param from the screen its Back returns to
     */
    void openFriends(AppController.Screen from) {
        if (account.profile().isEmpty()) {
            return;
        }
        friendsCameFrom = from;
        showFriends();
        app.showScreen(AppController.Screen.FRIENDS);
        refreshFriends();
        friendsRefresh.start();
    }

    /** Looks for new friend requests while a player is logged in, whatever screen is open. */
    private final Timer requestsWatch = new Timer(FRIENDS_MILLIS, e -> lookForRequests());
    /** The players whose request was shown already, so each request pops up once. */
    private final java.util.Set<String> announced = new java.util.HashSet<>();

    /**
     * Starts or stops looking for friend requests: it runs while a player is logged in.
     */
    void watchRequests() {
        String now = account.profile().map(PlayerAccounts.Profile::name).orElse("");
        if (!now.equals(requestsFor)) {
            // Another player, or nobody: a request that was shown to the player before is not theirs.
            requestsFor = now;
            announced.clear();
            app.frame().closeFriendRequest();
        }
        if (account.isLoggedIn()) {
            if (!requestsWatch.isRunning()) {
                requestsWatch.setInitialDelay(1500);
                requestsWatch.start();
            }
        } else {
            requestsWatch.stop();
        }
    }

    /** The name of the player the friend requests are looked up for; empty while nobody is logged in. */
    private String requestsFor = "";

    /**
     * The screens were built again in another language or look: a request whose card was open is shown again, in
     * the words and colors of now.
     */
    void requestsShownAgain() {
        announced.clear();
        if (requestsWatch.isRunning()) {
            requestsWatch.setInitialDelay(600);
            requestsWatch.restart();
        }
    }

    /**
     * Asks the server for the friend requests and shows a new one in a card over the open screen. During a game
     * and on its end screen nothing pops up: the request is shown when the player is back on another screen.
     */
    private void lookForRequests() {
        if (!account.isLoggedIn()) {
            requestsWatch.stop();
            return;
        }
        AppController.Screen screen = app.currentScreen();
        if (screen == AppController.Screen.GAME || screen == AppController.Screen.GAME_OVER
                || screen == AppController.Screen.SETTINGS) {
            return;
        }
        account.call((client, token) -> client.friends(token), (now, problem) -> {
            if (now == null) {
                return;
            }
            announced.retainAll(now.requests());
            for (String name : now.requests()) {
                if (announced.add(name)) {
                    if (!now.equals(friends)) {
                        friends = now;
                        showFriends();
                    }
                    app.frame().showFriendRequest(name, () -> friendRequestAnswered(name, true));
                    // One card at a time; the next request shows at the next look.
                    return;
                }
            }
        });
    }

    private void showFriends() {
        account.profile().ifPresent(profile -> friendsPanel.show(profile, friends == null
                ? new PlayerAccounts.Friends(List.of(), List.of(), List.of()) : friends));
    }

    private void refreshFriendsIfShown() {
        if (app.currentScreen() != AppController.Screen.FRIENDS || !account.isLoggedIn()) {
            friendsRefresh.stop();
            return;
        }
        refreshFriends();
    }

    private void refreshFriends() {
        account.call((client, token) -> client.friends(token), (now, problem) -> {
            if (now != null && !now.equals(friends)) {
                friends = now;
                showFriends();
            }
        });
    }

    @Override
    public void friendsClosed() {
        friendsRefresh.stop();
        if (friendsCameFrom == AppController.Screen.PLAYER_PROFILE) {
            openProfile();
        } else {
            app.showMenu();
        }
    }

    @Override
    public void friendsShopChosen() {
        friendsRefresh.stop();
        openShop(AppController.Screen.FRIENDS);
    }

    @Override
    public void friendsEditChosen() {
        account.profile().ifPresent(profile -> PlayerEditWindow.show(friendsPanel, profile, this, app.adminIsIn()));
    }

    @Override
    public void friendsLogOutChosen() {
        logOut();
    }

    @Override
    public void friendAddRequested(String username) {
        account.call((client, token) -> {
            client.askFriend(token, username);
            return client.friends(token);
        }, (now, problem) -> {
            if (now == null) {
                friendsPanel.showMessage(problem, true);
                return;
            }
            boolean friendsNow = now.friends().stream().anyMatch(f -> f.name().equalsIgnoreCase(username));
            friends = now;
            showFriends();
            friendsPanel.showMessage(Assets.Texts.get(friendsNow ? "friends.nowFriends" : "friends.sent", username),
                    false);
        });
    }

    @Override
    public void friendRequestAnswered(String name, boolean accept) {
        account.call((client, token) -> {
            client.answerFriend(token, name, accept);
            return client.friends(token);
        }, (now, problem) -> {
            if (now == null) {
                friendsPanel.showMessage(problem, true);
                return;
            }
            friends = now;
            showFriends();
            if (accept) {
                friendsPanel.showMessage(Assets.Texts.get("friends.nowFriends", name), false);
            }
        });
    }

    @Override
    public void friendInviteRequested(String name) {
        if (app.roomForInvite().isPresent()) {
            sendInvite(name);
            return;
        }
        // The player has no room yet: one is opened in the player's name, and the friend is invited once it is open.
        inviteWhenRoomOpens = name;
        friendsRefresh.stop();
        account.profile().ifPresent(profile -> app.openRoomForInvite(profile.name()));
    }

    /**
     * The online room of the player was opened: a friend who waits for an invitation gets it now.
     */
    void roomOpened() {
        if (inviteWhenRoomOpens != null) {
            String name = inviteWhenRoomOpens;
            inviteWhenRoomOpens = null;
            sendInvite(name);
        }
    }

    private void sendInvite(String name) {
        app.roomForInvite().ifPresent(room -> account.call((client, token) -> {
            client.invite(token, name, room);
            return Boolean.TRUE;
        }, (done, problem) -> {
            if (app.currentScreen() == AppController.Screen.FRIENDS) {
                friendsPanel.showMessage(done == null ? problem : Assets.Texts.get("friends.invited", name),
                        done == null);
            }
        }));
    }

    @Override
    public void inviteJoinRequested(PlayerAccounts.Invite invite) {
        friendsRefresh.stop();
        account.call((client, token) -> {
            client.dropInvite(token, invite.from());
            return Boolean.TRUE;
        }, (done, problem) -> { });
        account.profile().ifPresent(profile -> app.joinRoomOfInvite(invite.code(), profile.name()));
    }

    @Override
    public void inviteLaterChosen(PlayerAccounts.Invite invite) {
        account.call((client, token) -> {
            client.dropInvite(token, invite.from());
            return client.friends(token);
        }, (now, problem) -> {
            if (now != null) {
                friends = now;
                showFriends();
            }
        });
    }
}
