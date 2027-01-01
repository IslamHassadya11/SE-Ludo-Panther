package controller;

import model.Replay;
import model.RoomMessages;
import view.GamePanel;

import javax.swing.Timer;
import java.util.Optional;

/**
 * Plays a recording again on the game screen. The match is built at its start, brought without the screen to where
 * the recording begins, and then shown like a match of a room that is only watched: this controller hands the
 * screen one action after the other, each after the time it took when the match was played, so the dice roll, the
 * panthers walk and the questions come up as they did. Nobody can act in it. The replay can rest (Pause) and go on
 * to the next action faster (the speed key); long waits are cut short.
 */
final class ReplayController {

    /**
     * What the replay needs from the app.
     */
    interface Host {

        /**
         * Shows the match on the game screen as a watched match.
         *
         * @param play the side of the match that performs what it is handed
         */
        void showReplay(OnlinePlayController play);

        /**
         * @return the game screen
         */
        GamePanel gameScreen();

        /**
         * The replay is over or was left: the game screen is free again.
         *
         * @param broken {@code true} if the replay stopped because the match could not be played again
         */
        void replayEnded(boolean broken);
    }

    /** How often the replay looks whether the next action is due. */
    private static final int TICK_MILLIS = 40;
    /** The longest wait before an action at the speed it was played. */
    private static final long LONGEST_WAIT = 2600;
    /** The shortest wait before an action. */
    private static final long SHORTEST_WAIT = 350;
    /** How long the last picture stays before the replay closes. */
    private static final long END_REST = 2200;
    /** The speeds the speed key goes through. */
    private static final int[] SPEEDS = {1, 2, 4};

    private final Host host;
    private final Timer timer = new Timer(TICK_MILLIS, e -> tick());
    private Replay.Run run;
    private OnlinePlayController play;
    /** The replay ends before the action with this number. */
    private int until;
    private boolean paused;
    private int speed;
    /** Since when the screen is ready for the next action. */
    private long readySince;
    /** Since when nothing is left to play, or 0. */
    private long overSince;
    /** {@code true} once the keys of the replay were shown on the laid-out game screen. */
    private boolean keysShown;
    /** What the first chip of the top bar says while the recording plays. */
    private String chip = "";
    /** {@code true} while the recording plays for a video file: it has no Pause key and no speed key. */
    private boolean filmed;
    /** The number of the first action of the recording. */
    private int first;
    /** How many actions the whole replay has. */
    private int length;

    /**
     * @param host the app
     */
    ReplayController(Host host) {
        this.host = host;
    }

    /**
     * @return {@code true} while a recording plays on the game screen
     */
    boolean isActive() {
        return run != null;
    }

    /**
     * Starts to play a recording.
     *
     * @param replay the replay of its game
     * @param from   the number of its first action
     * @param to     the number of the action it ends before
     * @param name   what the first chip of the top bar says while it plays
     * @throws IllegalStateException    if the match cannot be played again
     * @throws IllegalArgumentException if the start of a room match cannot start a match
     */
    void watch(Replay replay, int from, int to, String name) {
        watch(replay, from, to, name, false);
    }

    /**
     * Starts to play a recording, for watching or for a video file.
     *
     * @param replay the replay of its game
     * @param from   the number of its first action
     * @param to     the number of the action it ends before
     * @param name   what the first chip of the top bar says while it plays
     * @param film   {@code true} to play it for a video file: once, as it was played, with no keys
     * @throws IllegalStateException    if the match cannot be played again
     * @throws IllegalArgumentException if the start of a room match cannot start a match
     */
    void watch(Replay replay, int from, int to, String name, boolean film) {
        stop();
        filmed = film;
        first = Math.max(0, from);
        length = replay.actions();
        chip = name;
        Replay.Run made = replay.run();
        made.skipTo(Math.max(0, from));
        run = made;
        until = to <= from ? Integer.MAX_VALUE : to;
        paused = false;
        speed = 0;
        overSince = 0;
        keysShown = false;
        // A watcher has no seat: seat -1 never acts, and nothing is sent anywhere.
        play = new OnlinePlayController(GameController.instance(), made.match(), "", -1, values -> {
        }, this::broke);
        host.showReplay(play);
        showKeys();
        readySince = System.currentTimeMillis();
        timer.start();
    }

    /**
     * Pause, or Play: the replay rests or goes on.
     */
    void togglePause() {
        if (run == null || filmed) {
            return;
        }
        paused = !paused;
        readySince = System.currentTimeMillis();
        showKeys();
    }

    /**
     * The speed key: the replay goes on to the next action two times faster, four times faster, then as played.
     */
    void faster() {
        if (run == null || filmed) {
            return;
        }
        speed = (speed + 1) % SPEEDS.length;
        showKeys();
    }

    /**
     * Shows the keys of the replay again, after the game screen was rebuilt.
     */
    void showKeys() {
        if (run == null) {
            return;
        }
        if (filmed) {
            host.gameScreen().showFilm(chip);
        } else {
            host.gameScreen().showReplay(paused, SPEEDS[speed], chip);
        }
    }

    /**
     * @return the part of the recording that has played, from 0 to 1
     */
    double share() {
        Replay.Run now = run;
        if (now == null) {
            return 1;
        }
        int last = until == Integer.MAX_VALUE ? length : until;
        return last <= first ? 1 : Math.max(0, Math.min(1, (now.position() - first) / (double) (last - first)));
    }

    /**
     * Stops the replay without telling the app: the game screen is about to show something else.
     */
    void stop() {
        timer.stop();
        run = null;
        play = null;
    }

    private void broke() {
        if (run != null) {
            stop();
            host.replayEnded(true);
        }
    }

    private void tick() {
        Replay.Run now = run;
        if (now == null || paused) {
            return;
        }
        long time = System.currentTimeMillis();
        GamePanel screen = host.gameScreen();
        if (!keysShown) {
            // Once the game screen is on and laid out, its top bar is set for the replay again.
            keysShown = true;
            showKeys();
        }
        if (!now.isSettled() || screen.isBusy()) {
            // The screen still plays the last action.
            readySince = time;
            return;
        }
        if (now.isOver() || now.position() >= until || now.match().game().isOver()) {
            if (overSince == 0) {
                overSince = time;
            } else if (time - overSince >= END_REST) {
                stop();
                host.replayEnded(false);
            }
            return;
        }
        long wait = Math.max(SHORTEST_WAIT, Math.min(LONGEST_WAIT, now.gapMillis())) / SPEEDS[speed];
        if (time - readySince < wait) {
            return;
        }
        try {
            Optional<RoomMessages.Event> next = now.step();
            OnlinePlayController side = play;
            if (next.isPresent() && side != null) {
                side.receive(next.get());
            }
            readySince = time;
        } catch (RuntimeException ex) {
            broke();
        }
    }
}
