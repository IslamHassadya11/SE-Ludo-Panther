package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The guard of the chats: a clean message passes, a message with a bad word is stopped and counted, and a writer of
 * three such messages within ten minutes may not write for ten minutes.
 */
class ChatGuardTest {

    /** A clock the test moves by hand. */
    private static final class Hand extends Clock {
        private long now = 1_000_000;

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }

        @Override
        public long millis() {
            return now;
        }

        void pass(Duration time) {
            now += time.toMillis();
        }
    }

    private final Hand clock = new Hand();
    private final ChatGuard guard = new ChatGuard(clock);

    private ChatGuard.Verdict say(String who, String text) {
        clock.pass(Duration.ofSeconds(2));
        return guard.judge(who, text);
    }

    /**
     * A clean message passes tidied; an empty one and one that comes too soon do not, and they count as nothing.
     */
    @Test
    void cleanMessagesPassTidied() {
        ChatGuard.Verdict first = say("Dana", "  good   game ");
        ChatGuard.Verdict soon = guard.judge("Dana", "again");
        ChatGuard.Verdict empty = say("Dana", "  \n ");
        ChatGuard.Verdict other = guard.judge("Omar", "hello");
        assertAll(
                () -> assertTrue(first.passed()),
                () -> assertEquals("good game", first.text()),
                () -> assertEquals(ChatGuard.Outcome.TOO_FAST, soon.outcome()),
                () -> assertEquals(ChatGuard.Outcome.EMPTY, empty.outcome()),
                () -> assertTrue(other.passed(), "every writer has a pause of their own"),
                () -> assertEquals(0, empty.strikes()),
                () -> assertEquals(0, guard.mutedUntil("Dana")));
    }

    /**
     * The third stopped message mutes its writer, and only that message says so; until the time is over nothing of
     * the writer passes, in capitals or not; after it the writer starts clean.
     */
    @Test
    void threeStoppedMessagesMuteTheWriter() {
        ChatGuard.Verdict one = say("Dana", "you idiot");
        ChatGuard.Verdict clean = say("Dana", "sorry");
        ChatGuard.Verdict two = say("dana", "sh1t");
        ChatGuard.Verdict three = say("DANA", "f u c k");
        ChatGuard.Verdict muted = say("Dana", "hello");
        ChatGuard.Verdict friend = say("Omar", "hello");
        long until = guard.mutedUntil("Dana");
        clock.pass(ChatGuard.MUTE);
        ChatGuard.Verdict after = say("Dana", "hello again");
        ChatGuard.Verdict again = say("Dana", "shit");
        assertAll(
                () -> assertEquals(ChatGuard.Outcome.BAD_WORDS, one.outcome()),
                () -> assertEquals(1, one.strikes()),
                () -> assertFalse(one.nowMuted()),
                () -> assertTrue(clean.passed()),
                () -> assertEquals(2, two.strikes()),
                () -> assertEquals(ChatGuard.Outcome.BAD_WORDS, three.outcome()),
                () -> assertTrue(three.nowMuted(), "the moment the admin is told"),
                () -> assertEquals(three.until(), until),
                () -> assertEquals(ChatGuard.Outcome.MUTED, muted.outcome()),
                () -> assertFalse(muted.nowMuted()),
                () -> assertEquals(until, muted.until()),
                () -> assertTrue(friend.passed(), "another writer is not touched"),
                () -> assertTrue(after.passed()),
                () -> assertEquals(1, again.strikes(), "the count started again"),
                () -> assertEquals(0, guard.mutedUntil("Dana")));
    }

    /**
     * Stopped messages that are more than ten minutes apart do not add up.
     */
    @Test
    void oldStoppedMessagesAreForgotten() {
        say("Dana", "shit");
        say("Dana", "shit");
        clock.pass(ChatGuard.WINDOW);
        ChatGuard.Verdict late = say("Dana", "shit");
        assertAll(
                () -> assertEquals(1, late.strikes()),
                () -> assertFalse(late.nowMuted()),
                () -> assertEquals(0, guard.mutedUntil("Dana")));
    }
}
