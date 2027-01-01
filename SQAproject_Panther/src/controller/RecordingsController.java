package controller;

import model.Game;
import model.GameLogs;
import model.Replay;
import model.ReplayShelf;
import model.RoomMessages;
import view.Assets;
import view.GamePanel;
import view.Popups;
import view.RecordingsPanel;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The page My recordings and what its keys do: Watch plays a recording again on the game screen
 * ({@link ReplayController}), Big moments plays only its big moments, Upload keeps it on the server of the game for
 * the logged-in player, and Delete forgets it. Recordings the server keeps for the player and this computer does
 * not have yet are fetched when the page opens, so a player finds them on every computer.
 */
final class RecordingsController implements RecordingsPanel.Listener, ReplayController.Host {

    /**
     * What the recordings need from the app.
     */
    interface Host {

        /**
         * @return the window of the game, for messages
         */
        Component window();

        /**
         * Shows the page My recordings.
         */
        void showRecordings();

        /**
         * @return the game screen
         */
        GamePanel gameScreen();

        /**
         * Shows a match on the game screen as a watched match.
         *
         * @param play  the side of the match that performs what it is handed
         * @param label the number of its game as it is shown
         */
        void showReplay(OnlinePlayController play, String label);

        /**
         * Shows the big moments of a recording.
         *
         * @param game    the game as it stands at the end of the recording
         * @param moments its big moments
         * @param label   the number of the game as it is shown
         */
        void showBigMoments(Game game, List<Game.BigMoment> moments, String label);
    }

    private final Host host;
    private final GameLogs logs;
    private final RecordingsPanel page;
    /** Gives the key of the visit of the logged-in player, or an empty text. */
    private final Supplier<String> token;
    /** Gives the address of the server of the game. */
    private final Supplier<String> server;
    private final ReplayController replay = new ReplayController(this);
    private Runnable back = () -> { };
    /** How many recordings the server keeps for the logged-in player; -1 while that is not known. */
    private int onServer = -1;
    private int serverMost = ReplayShelf.MOST;
    /** The number of the game of the recording that plays now. */
    private String playing = "";
    /** The video that is being made of the recording that plays, or {@code null}. */
    private ReplayFilm film;

    /**
     * @param host   the app
     * @param logs   the logs and recordings of this computer
     * @param page   the page My recordings
     * @param token  gives the key of the visit of the logged-in player, or an empty text
     * @param server gives the address of the server of the game
     */
    RecordingsController(Host host, GameLogs logs, RecordingsPanel page, Supplier<String> token,
                         Supplier<String> server) {
        this.host = host;
        this.logs = logs;
        this.page = page;
        this.token = token;
        this.server = server;
        page.setListener(this);
    }

    /**
     * Opens the page.
     *
     * @param whenClosed where Back leads
     */
    void open(Runnable whenClosed) {
        back = whenClosed;
        onServer = -1;
        fill();
        host.showRecordings();
        askServer();
    }

    private void fill() {
        List<GameLogs.Recording> all = logs.recordings();
        Map<Integer, Long> bytes = new LinkedHashMap<>();
        for (GameLogs.Recording each : all) {
            bytes.put(each.id(), logs.replayBytes(each.label()));
        }
        page.show(all, bytes, onServer, serverMost);
    }

    /**
     * @return {@code true} while a recording plays on the game screen
     */
    boolean isReplaying() {
        return replay.isActive();
    }

    /**
     * Pause or Play on the game screen.
     */
    void togglePause() {
        replay.togglePause();
    }

    /**
     * The speed key on the game screen.
     */
    void faster() {
        replay.faster();
    }

    /**
     * The game screen was rebuilt while a recording plays: its keys show again.
     */
    void screenRebuilt() {
        replay.showKeys();
    }

    /**
     * The game of the recording that plays reached its end: the page shows again. A video that is made of it gets
     * its last pictures and is finished.
     */
    void replayReachedEnd() {
        if (film != null) {
            film.finish();
        }
        closeReplay();
    }

    /**
     * Quit Game while a recording plays: the page shows again. A video that is made of it is stopped and its
     * unfinished file is deleted.
     */
    void leaveReplay() {
        if (film != null) {
            film.cancel();
        }
        closeReplay();
    }

    private void closeReplay() {
        replay.stop();
        // The windows of the match that are still open (a question, a surprise) close with it.
        GameController.instance().endOnline();
        GameController.instance().stop();
        fill();
        host.showRecordings();
    }

    // ------------------------------------------------------------------ the keys of the page

    @Override
    public void recordingsClosed() {
        back.run();
    }

    private Optional<GameLogs.Recording> find(int id) {
        return logs.recordings().stream().filter(each -> each.id() == id).findFirst();
    }

    @Override
    public void recordingWatched(int id) {
        Optional<GameLogs.Recording> recording = find(id);
        Optional<Replay> tape = recording.flatMap(each -> logs.loadReplay(each.label()));
        if (tape.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
            return;
        }
        try {
            playing = recording.get().label();
            // The first chip of the top bar says Replay, with the number of a game that got one in the history.
            String chip = playing.matches("A?[0-9]+") ? Assets.Texts.get("replay.chip", playing)
                    : Assets.Texts.get("replay.pill");
            replay.watch(tape.get(), recording.get().about().fromStep(), recording.get().about().toStep(), chip);
        } catch (RuntimeException ex) {
            replay.stop();
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
        }
    }

    @Override
    public void recordingVideoWanted(int id) {
        if (film != null) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.videoBusy"));
            return;
        }
        if (!model.VideoFile.isAvailable()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.videoMissing"));
            return;
        }
        Optional<GameLogs.Recording> recording = find(id);
        Optional<Replay> tape = recording.flatMap(each -> logs.loadReplay(each.label()));
        if (tape.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
            return;
        }
        // The quality is chosen first; the video is a file of this computer and is never sent to the server.
        int quality = Popups.Message.choose(host.window(), Assets.Texts.get("recordings.videoQuality") + "\n\n"
                + Assets.Texts.get("recordings.videoQualityLine"), Assets.Texts.get("recordings.videoNormal"),
                Assets.Texts.get("recordings.videoHigh"), Assets.Texts.get("common.cancel"));
        if (quality != 0 && quality != 1) {
            return;
        }
        int height = quality == 1 ? view.ScreenFilm.HIGH : view.ScreenFilm.NORMAL;
        Optional<Path> file = view.FileWindow.save(host.window(), Assets.Texts.get("recordings.videoTitle"),
                Assets.Texts.get("file.kind.mp4"), "mp4",
                Assets.Texts.plain("recordings.videoName", recording.get().label()));
        if (file.isEmpty()) {
            return;
        }
        Window window = SwingUtilities.getWindowAncestor(host.gameScreen());
        if (window == null) {
            return;
        }
        try {
            playing = recording.get().label();
            String chip = playing.matches("A?[0-9]+") ? Assets.Texts.get("replay.chip", playing)
                    : Assets.Texts.get("replay.pill");
            replay.watch(tape.get(), recording.get().about().fromStep(), recording.get().about().toStep(), chip,
                    true);
            film = new ReplayFilm(window, file.get(), height, percent -> Assets.Texts.get("film.saving", percent),
                    percent -> Assets.Texts.get("film.finishing", percent), this::videoDone);
            GamePanel screen = host.gameScreen();
            film.noteIn(screen::noteRoom);
            film.start(replay::share);
        } catch (RuntimeException ex) {
            replay.stop();
            film = null;
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
        }
    }

    /**
     * The video is finished, was stopped, or could not be written.
     *
     * @param file the video file, or {@code null} if none was made
     */
    private void videoDone(Path file) {
        ReplayFilm made = film;
        film = null;
        if (file != null) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.videoSaved") + "\n" + file);
        } else if (made != null && made.wasCancelled()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.videoStopped"));
        } else {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.videoFailed"));
        }
    }

    @Override
    public void recordingMomentsWanted(int id) {
        Optional<GameLogs.Recording> recording = find(id);
        Optional<Replay> tape = recording.flatMap(each -> logs.loadReplay(each.label()));
        if (tape.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
            return;
        }
        try {
            GameLogs.About about = recording.get().about();
            // The game is brought to the end of the recording without the screen; its big moments are those the
            // game counted between the start and the end of the recording.
            Replay.Run run = tape.get().run();
            run.skipTo(about.toStep());
            Game game = run.match().game();
            List<Game.BigMoment> all = game.bigMoments();
            int first = Math.max(0, Math.min(about.firstMoment(), all.size()));
            int last = Math.max(first, Math.min(all.size(), first + about.moments()));
            host.showBigMoments(game, all.subList(first, last), recording.get().label());
        } catch (RuntimeException ex) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
        }
    }

    @Override
    public void recordingDeleted(int id) {
        Optional<GameLogs.Recording> recording = find(id);
        logs.deleteRecording(id);
        fill();
        String name = recording.map(each -> each.about().online()).orElse("");
        String visit = token.get();
        if (!name.isEmpty() && !visit.isEmpty()) {
            // The copy on the server goes with it.
            Thread.ofVirtual().start(() -> {
                try {
                    new AccountClient(server.get()).replayDrop(visit, name);
                } catch (IOException | AccountClient.Refused ex) {
                    // It stays on the server; the next visit of the page brings it back.
                }
                askServer();
            });
        }
    }

    @Override
    public void recordingUploadWanted(int id) {
        String visit = token.get();
        if (visit.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.loginFirst"));
            return;
        }
        Optional<GameLogs.Recording> recording = find(id);
        Optional<Replay> tape = recording.flatMap(each -> logs.loadReplay(each.label()));
        if (tape.isEmpty()) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
            return;
        }
        GameLogs.Recording each = recording.get();
        Thread.ofVirtual().start(() -> {
            String problem = null;
            try {
                String name = new AccountClient(server.get()).replayPut(visit, factsOf(each), tape.get().pack());
                logs.setOnline(each.id(), name);
            } catch (AccountClient.Refused ex) {
                problem = "replays_full".equals(ex.reason()) ? "recordings.serverFull" : "recordings.serverRefused";
            } catch (IOException ex) {
                problem = "recordings.serverAway";
            }
            String say = problem;
            SwingUtilities.invokeLater(() -> {
                fill();
                if (say != null) {
                    Popups.Message.info(host.window(), Assets.Texts.get(say, serverMost));
                }
            });
            askServer();
        });
    }

    // ------------------------------------------------------------------ the server

    /**
     * @return what the list shows about a recording, as the server keeps it beside the replay
     */
    private static Map<String, String> factsOf(GameLogs.Recording each) {
        GameLogs.About about = each.about();
        Map<String, String> facts = new LinkedHashMap<>();
        facts.put("level", about.level().name());
        facts.put("winner", about.winner());
        facts.put("stage", about.stage());
        facts.put("color", String.valueOf(about.color()));
        facts.put("fromStep", String.valueOf(about.fromStep()));
        facts.put("toStep", String.valueOf(about.toStep()));
        facts.put("moments", String.valueOf(about.moments()));
        facts.put("firstMoment", String.valueOf(about.firstMoment()));
        facts.put("from", String.valueOf(each.from()));
        facts.put("to", String.valueOf(each.to()));
        facts.put("made", String.valueOf(each.made()));
        return facts;
    }

    /**
     * Asks the server what it keeps for the logged-in player: the counter of the page shows it, and a recording
     * this computer does not have is fetched and joins the list.
     */
    private void askServer() {
        String visit = token.get();
        if (visit.isEmpty()) {
            SwingUtilities.invokeLater(() -> {
                onServer = -1;
                fill();
            });
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                AccountClient client = new AccountClient(server.get());
                AccountClient.KeptReplays kept = client.replayList(visit);
                List<GameLogs.Recording> mine = logs.recordings();
                for (GameLogs.Recording each : mine) {
                    // A recording the server no longer keeps loses its tag.
                    String name = each.about().online();
                    if (!name.isEmpty() && kept.replays().stream().noneMatch(one -> one.name().equals(name))) {
                        logs.setOnline(each.id(), "");
                    }
                }
                for (AccountClient.KeptReplay one : kept.replays()) {
                    if (mine.stream().noneMatch(each -> each.about().online().equals(one.name()))) {
                        fetch(client, visit, one);
                    }
                }
                SwingUtilities.invokeLater(() -> {
                    onServer = kept.replays().size();
                    serverMost = kept.most();
                    fill();
                });
            } catch (IOException | AccountClient.Refused ex) {
                SwingUtilities.invokeLater(() -> {
                    onServer = -1;
                    fill();
                });
            }
        });
    }

    /**
     * Fetches a recording from the server and keeps it on this computer.
     */
    private void fetch(AccountClient client, String visit, AccountClient.KeptReplay one)
            throws IOException, AccountClient.Refused {
        Optional<Replay> tape = Replay.unpack(client.replayGet(visit, one.name()));
        if (tape.isEmpty()) {
            return;
        }
        Map<String, String> v = one.facts();
        try {
            GameLogs.About about = new GameLogs.About(Game.Level.valueOf(v.getOrDefault("level", "EASY")),
                    v.getOrDefault("winner", ""), v.getOrDefault("stage", ""),
                    Integer.parseInt(v.getOrDefault("color", "8141549")),
                    Integer.parseInt(v.getOrDefault("fromStep", "0")),
                    Integer.parseInt(v.getOrDefault("toStep", String.valueOf(Integer.MAX_VALUE))),
                    Integer.parseInt(v.getOrDefault("moments", "0")),
                    Integer.parseInt(v.getOrDefault("firstMoment", "0")), one.name());
            // Its game gets a name of its own here: S and the name the server gave it.
            String label = "S" + one.name().replaceAll("[^0-9]", "");
            if (logs.saveReplay(label, tape.get())) {
                logs.addRecording(label, Long.parseLong(v.getOrDefault("from", "0")),
                        Long.parseLong(v.getOrDefault("to", "0")),
                        Long.parseLong(v.getOrDefault("made", String.valueOf(System.currentTimeMillis()))), about);
            }
        } catch (RuntimeException ex) {
            // Facts this version cannot read: the recording stays on the server only.
        }
    }

    // ------------------------------------------------------------------ the replay on the game screen

    @Override
    public void showReplay(OnlinePlayController play) {
        host.showReplay(play, playing);
    }

    @Override
    public GamePanel gameScreen() {
        return host.gameScreen();
    }

    @Override
    public void replayEnded(boolean broken) {
        if (film != null) {
            if (broken) {
                film.cancel();
            } else {
                // The last pictures are written while the page shows again; the note in the window says how far.
                film.finish();
            }
        }
        GameController.instance().endOnline();
        GameController.instance().stop();
        fill();
        host.showRecordings();
        if (broken) {
            Popups.Message.info(host.window(), Assets.Texts.get("recordings.cannotPlay"));
        }
    }
}
