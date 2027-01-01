package controller;

import model.PlayerAccounts;
import view.Assets;
import view.FriendsChatWindow;
import view.ReportWindows;

import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.awt.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The chat with friends of the logged-in player. It opens the chat window over the Profile screen, asks the Panther
 * server for the friends and the talks, and sends what the player writes. The server keeps the talks and judges
 * every message: only friends can write to each other, and a message with a bad word is not delivered.
 * <p>While the window is open the controller asks the server again every few seconds, so a line a friend writes
 * shows by itself.
 */
final class ChatController implements FriendsChatWindow.Listener {

    /** How often the open window asks the server what is new. */
    private static final int REFRESH_MILLIS = 2500;

    /** What the chat needs from the app around it. */
    interface Host {

        /**
         * @return the online room of the player that friends can join; empty if the player has no room
         */
        java.util.Optional<PlayerAccounts.Invite> roomForInvite();

        /**
         * Invites a friend to a room that is opened for it first; the app leaves the Profile screen.
         *
         * @param name the friend
         */
        void inviteToNewRoom(String name);

        /**
         * Opens Report a player for a friend.
         *
         * @param myName the name of the logged-in player
         * @param friend the friend
         */
        void report(String myName, ReportWindows.Candidate friend);

        /**
         * The number of new chat lines changed.
         *
         * @param count how many lines the player has not read
         */
        void newLinesCounted(int count);
    }

    /** The friends and the chats, read from the server in one go. */
    private record Loaded(PlayerAccounts.Friends friends, AccountClient.ChatState state) {
    }

    private final PlayerAccountController account;
    private final Host host;
    private final Timer refresh = new Timer(REFRESH_MILLIS, e -> refresh());
    private FriendsChatWindow window;
    /** The number of the last line the window shows, by the name of the friend in small letters. */
    private final Map<String, Long> lastLine = new HashMap<>();
    /** {@code true} while an answer with new lines of the open talk is on its way. */
    private boolean reading;

    /**
     * @param account the profile of the logged-in player
     * @param host    the app around the chat
     */
    ChatController(PlayerAccountController account, Host host) {
        this.account = account;
        this.host = host;
    }

    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * Opens the chat window over a screen.
     *
     * @param over any part of the window of the game
     */
    void open(Component over) {
        if (window != null || account.profile().isEmpty()) {
            return;
        }
        window = new FriendsChatWindow(this);
        window.setMyColor(account.profile().get().color());
        lastLine.clear();
        reading = false;
        window.open(over);
        refresh();
        refresh.start();
    }

    /**
     * @return {@code true} while the chat window is open
     */
    boolean isOpen() {
        return window != null;
    }

    /**
     * Closes the chat window, e.g. when the player logs out.
     */
    void close() {
        if (window != null) {
            window.close();
        }
    }

    /** Reads the friends and where the chats stand, and the new lines of the talk that is open. */
    private void refresh() {
        FriendsChatWindow shown = window;
        if (shown == null) {
            return;
        }
        account.call((client, token) -> new Loaded(client.friends(token), client.chatState(token)),
                (loaded, problem) -> {
                    if (shown != window) {
                        return;
                    }
                    if (loaded == null) {
                        shown.showNote(problem, true);
                        return;
                    }
                    showFriends(shown, loaded);
                    readNewLines(shown);
                });
    }

    private void showFriends(FriendsChatWindow shown, Loaded loaded) {
        Map<String, AccountClient.ChatFriend> chats = new HashMap<>();
        for (AccountClient.ChatFriend each : loaded.state().friends()) {
            chats.put(key(each.name()), each);
        }
        List<FriendsChatWindow.Friend> rows = new ArrayList<>();
        int fresh = 0;
        for (PlayerAccounts.Friend friend : loaded.friends().friends()) {
            AccountClient.ChatFriend chat = chats.get(key(friend.name()));
            // The lines of the talk that is open are read as they come, so they are not counted as new.
            boolean open = friend.name().equalsIgnoreCase(shown.chosen());
            int unread = chat == null || open ? 0 : chat.unread();
            fresh += unread;
            rows.add(new FriendsChatWindow.Friend(friend.name(), friend.color(),
                    friend.presence() != PlayerAccounts.Presence.OFFLINE, unread, chat != null && chat.muted()));
        }
        shown.showFriends(rows);
        account.chatsCounted(fresh);
        host.newLinesCounted(fresh);
    }

    private void readNewLines(FriendsChatWindow shown) {
        String friend = shown.chosen();
        if (friend == null || reading) {
            return;
        }
        reading = true;
        long after = lastLine.getOrDefault(key(friend), 0L);
        account.call((client, token) -> client.chatRead(token, friend, after), (lines, problem) -> {
            reading = false;
            if (shown != window || lines == null || !friend.equalsIgnoreCase(shown.chosen())) {
                return;
            }
            add(shown, friend, lines, after == 0);
        });
    }

    private void add(FriendsChatWindow shown, String friend, List<AccountClient.ChatLine> lines, boolean whole) {
        List<FriendsChatWindow.Said> said = new ArrayList<>();
        long last = lastLine.getOrDefault(key(friend), 0L);
        for (AccountClient.ChatLine line : lines) {
            if (line.number() > last) {
                said.add(new FriendsChatWindow.Said(line.mine(), line.text()));
                last = line.number();
            }
        }
        lastLine.put(key(friend), last);
        if (whole) {
            shown.showTalk(friend, said);
        } else {
            shown.addLines(friend, said);
        }
    }

    @Override
    public void chatFriendChosen(String name) {
        FriendsChatWindow shown = window;
        if (shown == null) {
            return;
        }
        lastLine.remove(key(name));
        reading = true;
        account.call((client, token) -> client.chatRead(token, name, 0), (lines, problem) -> {
            reading = false;
            if (shown != window) {
                return;
            }
            if (lines == null) {
                shown.showNote(problem, true);
                return;
            }
            lastLine.remove(key(name));
            add(shown, name, lines, true);
            refresh();
        });
    }

    @Override
    public void chatSendRequested(String name, String text) {
        FriendsChatWindow shown = window;
        if (shown == null) {
            return;
        }
        account.call((client, token) -> client.chatSend(token, name, text), (number, problem) -> {
            if (shown != window) {
                return;
            }
            if (number == null) {
                shown.showNote(problem, true);
                return;
            }
            shown.messageSent();
            readNewLines(shown);
        });
    }

    @Override
    public void chatMuteRequested(String name, boolean on) {
        FriendsChatWindow shown = window;
        if (shown == null) {
            return;
        }
        account.call((client, token) -> {
            client.chatMute(token, name, on);
            return Boolean.TRUE;
        }, (done, problem) -> {
            if (shown != window) {
                return;
            }
            shown.showNote(done == null ? problem : on ? Assets.Texts.get("chat.muted.note", name) : "",
                    done == null);
            refresh();
        });
    }

    @Override
    public void chatInviteRequested(String name) {
        FriendsChatWindow shown = window;
        if (shown == null) {
            return;
        }
        java.util.Optional<PlayerAccounts.Invite> open = host.roomForInvite();
        if (open.isEmpty()) {
            // The player has no room yet: the chat closes, a room is opened, and the friend is invited to it.
            shown.close();
            host.inviteToNewRoom(name);
            return;
        }
        PlayerAccounts.Invite room = open.get();
        account.call((client, token) -> {
            client.invite(token, name, room);
            return Boolean.TRUE;
        }, (done, problem) -> {
            if (shown == window) {
                shown.showNote(done == null ? problem : Assets.Texts.get("friends.invited", name), done == null);
            }
        });
    }

    @Override
    public void chatReportRequested(String name, int rgb) {
        account.profile().ifPresent(profile -> host.report(profile.name(), new ReportWindows.Candidate(name, rgb)));
    }

    @Override
    public void chatClosed() {
        refresh.stop();
        window = null;
    }
}
