package model;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Watches who writes bad words in the chats of the server. Every message goes through {@link #judge}: a clean
 * message passes, a message with a bad word is stopped and counted. A writer whose messages were stopped
 * {@link #STRIKES} times within {@link #WINDOW} may not write in any chat for {@link #MUTE}; the server then tells
 * the admin, so the writer shows in the Admin inbox.
 * <p>The counts are kept while the server runs. A writer is known by a name the server chooses: the name of the
 * profile, or the room and the seat of a guest.
 */
public final class ChatGuard {

    /** How many stopped messages lead to a time without chat. */
    public static final int STRIKES = 3;
    /** The time in which the stopped messages are counted. */
    public static final Duration WINDOW = Duration.ofMinutes(10);
    /** How long a writer of many bad words may not write in the chats. */
    public static final Duration MUTE = Duration.ofMinutes(10);
    /** The shortest time between two messages of one writer. */
    public static final Duration PAUSE = Duration.ofMillis(700);

    /** What the server does with a message. */
    public enum Outcome {
        /** The message is delivered. */
        PASSED,
        /** The message had nothing to show. */
        EMPTY,
        /** The message came too soon after the one before it. */
        TOO_FAST,
        /** The message held a bad word: it is not delivered. */
        BAD_WORDS,
        /** The writer may not write in the chats for now. */
        MUTED
    }

    /**
     * The answer to one message.
     *
     * @param outcome  what the server does with the message
     * @param text     the tidied message to deliver; empty unless the message passed
     * @param until    when the writer may write again, in milliseconds; 0 unless the writer is muted
     * @param strikes  how many messages of the writer were stopped in the time that counts
     * @param nowMuted {@code true} only for the message that made the writer muted: the moment to tell the admin
     */
    public record Verdict(Outcome outcome, String text, long until, int strikes, boolean nowMuted) {

        /**
         * @return {@code true} if the message is delivered
         */
        public boolean passed() {
            return outcome == Outcome.PASSED;
        }
    }

    private static final class Writer {
        private final Deque<Long> stopped = new ArrayDeque<>();
        private long mutedUntil;
        private long lastMessage = Long.MIN_VALUE / 2;
    }

    private final Clock clock;
    private final Map<String, Writer> writers = new HashMap<>();

    /**
     * A guard that reads the time of this computer.
     */
    public ChatGuard() {
        this(Clock.systemUTC());
    }

    /**
     * @param clock tells the time
     */
    public ChatGuard(Clock clock) {
        this.clock = clock;
    }

    /**
     * Judges a message before anybody else sees it.
     *
     * @param who the writer, as the server knows them
     * @param raw the message as it was sent
     * @return what to do with it
     */
    public synchronized Verdict judge(String who, String raw) {
        long now = clock.millis();
        Writer writer = writers.computeIfAbsent(key(who), k -> new Writer());
        if (writer.mutedUntil > now) {
            return new Verdict(Outcome.MUTED, "", writer.mutedUntil, strikes(writer, now), false);
        }
        String text = ChatRules.clean(raw);
        if (text.isEmpty()) {
            return new Verdict(Outcome.EMPTY, "", 0, strikes(writer, now), false);
        }
        if (now - writer.lastMessage < PAUSE.toMillis()) {
            return new Verdict(Outcome.TOO_FAST, "", 0, strikes(writer, now), false);
        }
        writer.lastMessage = now;
        if (!ChatRules.isBad(text)) {
            return new Verdict(Outcome.PASSED, text, 0, strikes(writer, now), false);
        }
        writer.stopped.addLast(now);
        int strikes = strikes(writer, now);
        if (strikes >= STRIKES) {
            writer.mutedUntil = now + MUTE.toMillis();
            writer.stopped.clear();
            return new Verdict(Outcome.BAD_WORDS, "", writer.mutedUntil, strikes, true);
        }
        return new Verdict(Outcome.BAD_WORDS, "", 0, strikes, false);
    }

    /**
     * @param who a writer
     * @return when the writer may write again, in milliseconds, or 0 if the writer may write now
     */
    public synchronized long mutedUntil(String who) {
        Writer writer = writers.get(key(who));
        return writer != null && writer.mutedUntil > clock.millis() ? writer.mutedUntil : 0;
    }

    private static int strikes(Writer writer, long now) {
        while (!writer.stopped.isEmpty() && now - writer.stopped.peekFirst() > WINDOW.toMillis()) {
            writer.stopped.removeFirst();
        }
        return writer.stopped.size();
    }

    private static String key(String who) {
        return who == null ? "" : who.strip().toLowerCase(Locale.ROOT);
    }
}
