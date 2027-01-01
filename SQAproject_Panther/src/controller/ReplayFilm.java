package controller;

import model.VideoFile;
import view.ScreenFilm;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Makes a video file of what the window of the game shows while a recording plays. A clock takes a picture of the
 * window {@link VideoFile#FRAMES_A_SECOND} times a second ({@link ScreenFilm}) and a second thread writes the
 * pictures into the file ({@link VideoFile}), so the screen never waits for the file.
 * <p>Writing a picture takes longer than taking it on a slow computer. The pictures that wait are few
 * ({@link #WAITING_MOST}); when no more can wait, the last picture is counted once more in place of a new one, so
 * the video keeps the length of the recording. When the recording is over, {@link #finish()} lets the thread write
 * what still waits and then tells the app.
 */
final class ReplayFilm {

    /** How many pictures may wait to be written; each takes about 1.6 MB. */
    private static final int WAITING_MOST = 16;
    /** How long the last picture of the recording stays at the end of the video. */
    private static final int LAST_STAYS_SECONDS = 2;

    /** One picture, and how many times the file gets it. */
    private static final class Frame {
        private final int[] pixels;
        private int times = 1;

        Frame(int[] pixels) {
            this.pixels = pixels;
        }
    }

    private final Path file;
    private final ScreenFilm camera;
    /** Says what the note of the window shows: gets the part that is done, from 0 to 100. */
    private final IntFunction<String> savingNote;
    private final IntFunction<String> finishingNote;
    /** Told once, on the thread of the screen, how the video ended: the file, or {@code null} if none was made. */
    private final Consumer<Path> whenDone;
    private final Timer clock;
    private final Deque<Frame> waiting = new ArrayDeque<>();
    private final Object lock = new Object();
    /** When the first picture was due, on the clock of {@link System#nanoTime()}. */
    private long startedNanos;
    /** The last picture the clock took. */
    private int[] last;
    /** The pictures the clock took, with those counted once more. */
    private int taken;
    /** The pictures the file got. */
    private int written;
    /** Gives the part of the recording that has played, from 0 to 1. */
    private java.util.function.DoubleSupplier played = () -> 0;
    private boolean ending;
    private boolean cancelled;
    private boolean failed;
    private Thread writer;

    /**
     * @param window        the window of the game
     * @param file          the video file to write
     * @param height        the height of the pictures of the video, in pixels
     * @param savingNote    makes the words of the note while the recording plays, from the percent that played
     * @param finishingNote makes the words of the note while the last pictures are written, from the percent
     *                      that is written
     * @param whenDone      told on the thread of the screen when the video is finished: the file, or
     *                      {@code null} if the video was stopped or could not be written
     */
    ReplayFilm(Window window, Path file, int height, IntFunction<String> savingNote,
               IntFunction<String> finishingNote, Consumer<Path> whenDone) {
        this.file = file;
        this.camera = new ScreenFilm(window, height);
        this.savingNote = savingNote;
        this.finishingNote = finishingNote;
        this.whenDone = whenDone;
        this.clock = new Timer(1000 / VideoFile.FRAMES_A_SECOND, e -> tick());
        this.clock.setCoalesce(true);
    }

    /**
     * @param room gives the free room of the window for the note of the video, so the note does not cover the board
     */
    void noteIn(java.util.function.Supplier<java.awt.Rectangle> room) {
        camera.setNoteRoom(room);
    }

    /**
     * Starts to take pictures and to write them.
     *
     * @param progress gives the part of the recording that has played, from 0 to 1
     */
    void start(java.util.function.DoubleSupplier progress) {
        played = progress;
        startedNanos = System.nanoTime();
        writer = Thread.ofPlatform().name("video-file").daemon(true).start(this::write);
        camera.showNote(savingNote.apply(0));
        clock.start();
    }

    private void tick() {
        int owed;
        synchronized (lock) {
            if (ending || cancelled || failed) {
                return;
            }
            // The video has as many pictures as the time that passed asks for, also when the clock was late
            // because the screen was busy: the picture of now then counts for the moments that were missed.
            long due = (System.nanoTime() - startedNanos) * VideoFile.FRAMES_A_SECOND / 1_000_000_000L + 1;
            owed = (int) Math.min(Integer.MAX_VALUE, due - taken);
            if (owed <= 0) {
                return;
            }
            taken += owed;
            if (waiting.size() >= WAITING_MOST) {
                // The file is behind: the last picture stands in for these moments.
                waiting.peekLast().times += owed;
                return;
            }
        }
        int[] pixels = camera.take();
        synchronized (lock) {
            last = pixels;
            Frame frame = new Frame(pixels);
            frame.times = owed;
            waiting.addLast(frame);
            lock.notifyAll();
        }
        camera.showNote(savingNote.apply(percent(played.getAsDouble())));
    }

    private static int percent(double share) {
        return (int) Math.max(0, Math.min(100, Math.round(share * 100)));
    }

    /**
     * The recording is over: no more pictures are taken. The pictures that wait are written, the file is finished
     * and the app is told.
     */
    void finish() {
        clock.stop();
        synchronized (lock) {
            if (last != null && !cancelled && !failed) {
                // The last picture stays for a moment, so the video does not end on a cut.
                Frame still = new Frame(last);
                still.times = LAST_STAYS_SECONDS * VideoFile.FRAMES_A_SECOND;
                taken += still.times;
                waiting.addLast(still);
            }
            ending = true;
            lock.notifyAll();
        }
        showFinishing();
    }

    private void showFinishing() {
        int total;
        int done;
        boolean over;
        synchronized (lock) {
            total = taken;
            done = written;
            over = cancelled || failed || writer == null || !writer.isAlive();
        }
        if (over) {
            return;
        }
        camera.showNote(finishingNote.apply(percent(total == 0 ? 1 : done / (double) total)));
        Timer again = new Timer(400, e -> showFinishing());
        again.setRepeats(false);
        again.start();
    }

    /**
     * Stops the video: nothing more is written and the unfinished file is deleted.
     */
    void cancel() {
        clock.stop();
        synchronized (lock) {
            cancelled = true;
            waiting.clear();
            lock.notifyAll();
        }
    }

    /**
     * @return {@code true} if the video was stopped by {@link #cancel()}
     */
    boolean wasCancelled() {
        synchronized (lock) {
            return cancelled;
        }
    }

    /**
     * @return {@code true} from the start until the app was told how the video ended
     */
    boolean isBusy() {
        Thread thread = writer;
        return thread != null && thread.isAlive();
    }

    /** The second thread: writes the pictures in the order they were taken. */
    private void write() {
        boolean good = false;
        try (VideoFile video = new VideoFile(file)) {
            while (true) {
                Frame next;
                synchronized (lock) {
                    while (waiting.isEmpty() && !ending && !cancelled) {
                        lock.wait();
                    }
                    if (cancelled || waiting.isEmpty()) {
                        break;
                    }
                    next = waiting.peekFirst();
                }
                video.add(next.pixels, camera.width(), camera.height());
                synchronized (lock) {
                    written++;
                    // The picture leaves the line once the file got it as often as it was counted.
                    if (--next.times <= 0) {
                        waiting.pollFirst();
                    }
                }
            }
            synchronized (lock) {
                good = !cancelled && written > 0;
            }
        } catch (IOException | RuntimeException e) {
            synchronized (lock) {
                failed = true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        boolean keep;
        synchronized (lock) {
            keep = good && !failed && !cancelled;
        }
        if (!keep) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                // The unfinished file stays; nothing else can be done about it.
            }
        }
        SwingUtilities.invokeLater(() -> {
            clock.stop();
            camera.hideNote();
            whenDone.accept(keep ? file : null);
        });
    }
}
