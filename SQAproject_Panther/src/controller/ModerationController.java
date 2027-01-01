package controller;

import model.GameRecord;
import model.RoomMessages;
import view.AdminInboxPanel;
import view.Assets;
import view.GameLogPanel;
import view.Popups;
import view.ReportWindows;
import view.Theme;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Reports and the admin inbox:
 * <ul>
 *     <li>Report a player and Report a bug: opens the card, sends what was filled in to the Panther server and says
 *         whether it arrived. The moves of the game are not sent from here: the server adds its own log of the
 *         room.</li>
 *     <li>The admin inbox: logs the admin in at the server, reads the reports and the cases of the checker, and
 *         passes what the admin decides (ban, lift, dismiss) back to the server.</li>
 *     <li>The game log of a case, on the page Game log.</li>
 * </ul>
 * Everything that talks to the server runs off the screen thread; the answers come back on it.
 */
final class ModerationController implements AdminInboxPanel.Listener, GameLogPanel.Listener,
        view.PlayersPanel.Listener {

    /**
     * What this controller needs of the app around it.
     */
    interface Host {

        /** @return the window of the game, over which the cards open. */
        Component window();

        /** Shows the admin inbox. */
        void showInbox();

        /** Shows the page Game log. */
        void showGameLog();

        /** Shows the main menu. */
        void showMenu();

        /** Shows the page Player management. */
        default void showPlayers() {
        }
    }

    /** The picture of a bug report is sent at most this wide, as JPEG. */
    static final int PICTURE_WIDTH = 1280;

    private final Host host;
    private final Supplier<String> server;
    private final Supplier<String> playerKey;
    private AdminInboxPanel inbox;
    private GameLogPanel logPage;
    private view.PlayersPanel playersPage;
    /** The ban of each player of the list: its end, its start and who banned (0 admin, 1 checker, 2 leaving). */
    private final java.util.Map<String, long[]> bans = new java.util.HashMap<>();
    /** The key of the visit of the admin at the server, or {@code null} while the admin is not logged in there. */
    private String adminKey;
    /** Where Back of the page Game log leads. */
    private Runnable afterLog = () -> { };

    /**
     * @param host      the app around this controller
     * @param server    gives the address of the Panther server
     * @param playerKey gives the key of the visit of the player who is logged in here, or an empty text
     */
    ModerationController(Host host, Supplier<String> server, Supplier<String> playerKey) {
        this.host = host;
        this.server = server;
        this.playerKey = playerKey;
    }

    /**
     * Connects this controller to its screens.
     *
     * @param inboxPanel the admin inbox
     * @param logPanel   the page Game log
     */
    void setScreens(AdminInboxPanel inboxPanel, GameLogPanel logPanel) {
        inbox = inboxPanel;
        logPage = logPanel;
        inbox.setListener(this);
        logPage.setListener(this);
    }

    /**
     * @param page the page Player management of the admin
     */
    void setPlayersScreen(view.PlayersPanel page) {
        playersPage = page;
        page.setListener(this);
    }

    // ------------------------------------------------------------------ player management

    /**
     * Opens Player management with the profiles the server holds now.
     */
    void openPlayers() {
        if (adminKey == null) {
            Popups.Message.error(host.window(), Assets.Texts.get("inbox.needLogin"), "");
            return;
        }
        refreshPlayers(true);
    }

    private void refreshPlayers(boolean open) {
        String key = adminKey;
        inBackground(() -> client().adminPlayers(key), players -> {
            List<view.PlayersPanel.Row> rows = new ArrayList<>();
            for (AccountClient.ManagedPlayer each : players) {
                String joined = each.joined();
                try {
                    joined = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")
                            .format(java.time.LocalDate.parse(each.joined()));
                } catch (RuntimeException ex) {
                    // The day stays as the server wrote it.
                }
                rows.add(new view.PlayersPanel.Row(each.name(), each.color(), each.level(), each.games(),
                        each.wins(), each.coins(), joined, each.presence(), each.reports(), each.left(),
                        each.bannedUntil()));
                bans.put(each.name().toLowerCase(java.util.Locale.ROOT), new long[]{each.bannedUntil(),
                        each.bannedSince(), "checker".equals(each.bannedBy()) ? 1 : "leaving".equals(each.bannedBy())
                        ? 2 : 0});
            }
            playersPage.show(rows);
            if (open) {
                host.showPlayers();
            } else if (!playersPage.opened().isEmpty()) {
                playerOpened(playersPage.opened());
            }
        }, problem -> Popups.Message.error(host.window(), Assets.Texts.get(problem instanceof AccountClient.Refused
                ? "inbox.needLogin" : "inbox.notReachable"), ""));
    }

    @Override
    public void playersClosed() {
        host.showMenu();
    }

    @Override
    public void playerOpened(String name) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> client().adminPlayer(key, name), file -> {
            List<view.PlayersPanel.Past> past = new ArrayList<>();
            long[] ban = bans.get(name.toLowerCase(java.util.Locale.ROOT));
            if (ban != null && ban[0] >= 0) {
                past.add(view.PlayersPanel.pastBan(ban[1], ban[0], ban[2] == 1 ? "checker" : ban[2] == 2 ? "leaving"
                        : "admin"));
            }
            for (java.util.Map<String, String> v : file.history()) {
                try {
                    past.add(view.PlayersPanel.past(new model.Moderation.Case(0,
                            model.Moderation.Kind.valueOf(v.get("kind")), Long.parseLong(v.get("time")),
                            v.getOrDefault("from", ""), name, model.Moderation.Reason.valueOf(v.get("reason")),
                            v.getOrDefault("words", ""), 0, "", false, false,
                            model.Moderation.State.valueOf(v.get("state")))));
                } catch (RuntimeException ex) {
                    // A line this version cannot read is left out.
                }
            }
            List<view.PlayersPanel.Played> games = new ArrayList<>();
            for (java.util.Map<String, String> v : file.games()) {
                try {
                    games.add(view.PlayersPanel.played(v.get("day"), model.Game.Level.valueOf(v.get("level")),
                            Integer.parseInt(v.get("place")), Integer.parseInt(v.get("players")),
                            "1".equals(v.get("computer"))));
                } catch (RuntimeException ex) {
                    // A line this version cannot read is left out.
                }
            }
            playersPage.showPlayer(name, past, games);
        }, problem -> Popups.Message.error(host.window(), Assets.Texts.get("inbox.notReachable"), ""));
    }

    @Override
    public void playerBanned(String name, int days) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> {
            client().adminBan(key, name, days);
            return Boolean.TRUE;
        }, done -> refreshPlayers(false), problem -> Popups.Message.error(host.window(),
                Assets.Texts.get("inbox.notReachable"), ""));
    }

    @Override
    public void playerBanLifted(String name) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> {
            client().adminLift(key, name);
            return Boolean.TRUE;
        }, done -> refreshPlayers(false), problem -> Popups.Message.error(host.window(),
                Assets.Texts.get("inbox.notReachable"), ""));
    }

    private <T> void inBackground(java.util.concurrent.Callable<T> work, Consumer<T> then, Consumer<Exception> failed) {
        Thread.ofVirtual().start(() -> {
            try {
                T result = work.call();
                SwingUtilities.invokeLater(() -> then.accept(result));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> failed.accept(ex));
            }
        });
    }

    private AccountClient client() {
        return new AccountClient(server.get());
    }

    // ------------------------------------------------------------------ reports

    /**
     * Report a player, from an online match: the card opens with the other players of the room, and what was
     * chosen goes to the server.
     *
     * @param myName the name the player of this computer plays with
     * @param others the other players of the room
     * @param room   the code of the room
     */
    void reportPlayer(String myName, List<ReportWindows.Candidate> others, String room) {
        if (others.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("report.nobody"));
            return;
        }
        Optional<ReportWindows.PlayerReport> filled = ReportWindows.askPlayer(host.window(), others, room);
        if (filled.isEmpty()) {
            return;
        }
        ReportWindows.PlayerReport report = filled.get();
        String key = playerKey.get();
        inBackground(() -> {
            client().report(key, myName, report.about(), report.reason(), report.words(), room);
            return Boolean.TRUE;
        }, done -> Popups.Message.info(host.window(), Assets.Texts.get("report.sent")), problem -> Popups.Message
                .error(host.window(), Assets.Texts.get("report.failed"), ""));
    }

    /**
     * Report a bug: the card opens with the picture of the screen the player was on, and what was written goes to
     * the server with what the game adds by itself.
     *
     * @param screen the name of the screen the player was on when Settings was opened
     * @param shot   the picture of the window as it looked then, or {@code null}
     */
    void reportBug(String screen, BufferedImage shot) {
        Component window = host.window();
        Optional<ReportWindows.BugReport> filled = ReportWindows.askBug(window, shot, "GAME".equals(screen));
        if (filled.isEmpty()) {
            return;
        }
        ReportWindows.BugReport report = filled.get();
        if (report.words().isBlank()) {
            Popups.Message.info(window, Assets.Texts.get("bug.needWords"));
            return;
        }
        String info = "version " + RoomMessages.VERSION + ", " + screen + ", " + window.getWidth() + "x"
                + window.getHeight() + ", " + Theme.mode() + ", " + Assets.Texts.language();
        byte[] picture = report.withPicture() && shot != null ? jpeg(shot) : null;
        String key = playerKey.get();
        inBackground(() -> {
            client().bug(key, report.words(), info, picture);
            return Boolean.TRUE;
        }, done -> Popups.Message.info(window, Assets.Texts.get("bug.sent")), problem -> Popups.Message.error(window,
                Assets.Texts.get("report.failed"), ""));
    }

    /**
     * @param window the window of the game
     * @return a picture of what it shows now, or {@code null} if it has no size yet
     */
    static BufferedImage pictureOf(Component window) {
        if (window == null || window.getWidth() <= 0 || window.getHeight() <= 0) {
            return null;
        }
        BufferedImage shot = new BufferedImage(window.getWidth(), window.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = shot.createGraphics();
        window.paint(g2);
        g2.dispose();
        return shot;
    }

    /**
     * @param shot a picture
     * @return the picture as JPEG bytes, at most {@value #PICTURE_WIDTH} wide; {@code null} if it cannot be written
     */
    static byte[] jpeg(BufferedImage shot) {
        BufferedImage sized = shot;
        if (shot.getWidth() > PICTURE_WIDTH) {
            int height = Math.max(1, shot.getHeight() * PICTURE_WIDTH / shot.getWidth());
            sized = new BufferedImage(PICTURE_WIDTH, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = sized.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(shot, 0, 0, PICTURE_WIDTH, height, null);
            g2.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
            ImageWriteParam how = writer.getDefaultWriteParam();
            how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            how.setCompressionQuality(0.72f);
            try (javax.imageio.stream.ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(sized, null, null), how);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ the admin

    /**
     * The admin logged in at this computer: the same name and password log the admin in at the server, for the
     * inbox. The password is wiped here when the answer is in.
     *
     * @param name     the username of the admin
     * @param password a copy of the password; wiped by this method
     */
    void adminLoggedIn(String name, char[] password) {
        inBackground(() -> {
            try {
                return client().adminLogin(name, password);
            } finally {
                Arrays.fill(password, '\0');
            }
        }, key -> adminKey = key.isEmpty() ? null : key, problem -> adminKey = null);
    }

    /**
     * @return the key of the visit of the admin at the Panther server, or an empty text while the admin is not
     *         logged in there
     */
    String adminVisit() {
        String key = adminKey;
        return key == null ? "" : key;
    }

    /**
     * The admin sets the panther coins of a profile on the Panther server.
     *
     * @param name  the name of the profile
     * @param coins the new number of coins
     * @param then  run on the screen thread with {@code true} if the server took the number
     */
    void setCoins(String name, int coins, Consumer<Boolean> then) {
        String key = adminKey;
        if (key == null) {
            then.accept(false);
            return;
        }
        inBackground(() -> {
            client().adminCoins(key, name, coins);
            return Boolean.TRUE;
        }, then, problem -> then.accept(false));
    }

    /**
     * The admin logged out: the visit at the server is forgotten here.
     */
    void adminLoggedOut() {
        adminKey = null;
    }

    /**
     * Opens the admin inbox with what the server holds now.
     */
    void openInbox() {
        inbox.toFirstView();
        if (adminKey == null) {
            Popups.Message.error(host.window(), Assets.Texts.get("inbox.needLogin"), "");
            return;
        }
        refresh(true);
    }

    private void refresh(boolean open) {
        String key = adminKey;
        inBackground(() -> client().adminInbox(key), items -> {
            List<AdminInboxPanel.Item> shown = new ArrayList<>();
            for (AccountClient.InboxItem each : items) {
                shown.add(new AdminInboxPanel.Item(each.item(), each.bannedUntil(), each.bannedBy(), each.color()));
            }
            inbox.show(shown);
            if (open) {
                host.showInbox();
            }
        }, problem -> Popups.Message.error(host.window(), Assets.Texts.get(problem instanceof AccountClient.Refused
                ? "inbox.needLogin" : "inbox.notReachable"), ""));
    }

    @Override
    public void inboxClosed() {
        host.showMenu();
    }

    @Override
    public void inboxDecided(int id, String what, int days) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> {
            client().adminAct(key, id, what, days);
            return Boolean.TRUE;
        }, done -> refresh(false), problem -> Popups.Message.error(host.window(),
                Assets.Texts.get("inbox.notReachable"), ""));
    }

    @Override
    public void inboxLogWanted(int id) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> client().adminLog(key, id), text -> {
            Optional<GameRecord> record = GameRecord.decode(text);
            if (record.isEmpty()) {
                Popups.Message.info(host.window(), Assets.Texts.get("gamelog.none"));
                return;
            }
            showLog(record.get(), host::showInbox);
        }, problem -> Popups.Message.info(host.window(), Assets.Texts.get("gamelog.none")));
    }

    @Override
    public void inboxPictureWanted(int id) {
        String key = adminKey;
        if (key == null) {
            return;
        }
        inBackground(() -> ImageIO.read(new ByteArrayInputStream(client().adminPicture(key, id))), picture -> {
            if (picture != null) {
                inbox.showPicture(picture);
            }
        }, problem -> Popups.Message.error(host.window(), Assets.Texts.get("inbox.notReachable"), ""));
    }

    // ------------------------------------------------------------------ the game log

    /**
     * Shows the log of a game on the page Game log.
     *
     * @param record the log
     * @param back   where Back of the page leads
     */
    void showLog(GameRecord record, Runnable back) {
        afterLog = back;
        logPage.show(record);
        host.showGameLog();
    }

    @Override
    public void gameLogClosed() {
        afterLog.run();
    }
}
