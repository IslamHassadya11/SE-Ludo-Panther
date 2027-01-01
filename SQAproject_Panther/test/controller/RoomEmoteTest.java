package controller;

import model.OnlineMatch;
import model.RoomMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the emotes of an online match over a real connection on this computer: an emote reaches every player of
 * the room beside the events of the game, only during the match, not too fast, and only if it looks like an emote.
 */
class RoomEmoteTest {

    private RoomServerController server;
    private String address;
    private final List<RoomClientController> clients = new ArrayList<>();

    /** Records what one player of the room is told. */
    private static final class Ear implements RoomClientController.Listener {
        private final List<RoomMessages.Type> events = new CopyOnWriteArrayList<>();
        private final List<String> emotes = new CopyOnWriteArrayList<>();

        @Override
        public void event(RoomMessages.Event event) {
            events.add(event.type());
        }

        @Override
        public void connection(boolean connected) {
        }

        @Override
        public void roomGone() {
        }

        @Override
        public void emote(int seat, String key) {
            emotes.add(seat + " " + key);
        }
    }

    @BeforeEach
    void startServer() throws IOException {
        server = new RoomServerController("127.0.0.1", 0);
        address = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void stopServer() {
        clients.forEach(RoomClientController::leave);
        server.stop();
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 20_000;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < end, "the room did not tell in time");
            Thread.sleep(20);
        }
    }

    /**
     * An emote sent before the match starts reaches nobody; during the match it reaches both players with the seat of
     * its sender; a second one right after it and one that is no emote reach nobody; after the pause the next one
     * arrives.
     */
    @Test
    void emotesReachEveryPlayerOfTheMatch() throws Exception {
        RoomClientController dana = RoomClientController.create(address, "Dana");
        RoomClientController omar = RoomClientController.join(address, dana.code(), "Omar");
        clients.add(dana);
        clients.add(omar);
        Ear danaHears = new Ear();
        Ear omarHears = new Ear();
        dana.listen(danaHears, Runnable::run);
        omar.listen(omarHears, Runnable::run);
        await(() -> omarHears.events.stream().filter(t -> t == RoomMessages.Type.JOINED).count() == 2);
        dana.send("emote", RoomMessages.values("e", "wow"));
        dana.send("level", RoomMessages.values("level", "EASY"));
        dana.send("start", RoomMessages.values("questions", OnlineMatch.encodeQuestions(OnlineBots.questions())));
        await(() -> omarHears.events.contains(RoomMessages.Type.START)
                && danaHears.events.contains(RoomMessages.Type.START));
        // Both players have asked once since the start, so they know the number of the newest emote.
        Thread.sleep(400);
        omar.send("emote", RoomMessages.values("e", "nice"));
        omar.send("emote", RoomMessages.values("e", "gg"));
        await(() -> danaHears.emotes.size() == 1 && omarHears.emotes.size() == 1);
        dana.send("emote", RoomMessages.values("e", "NOT AN EMOTE!"));
        Thread.sleep(1400);
        dana.send("emote", RoomMessages.values("e", "haha"));
        await(() -> omarHears.emotes.size() == 2 && danaHears.emotes.size() == 2);
        assertAll(
                () -> assertEquals(List.of("1 nice", "0 haha"), omarHears.emotes),
                () -> assertEquals(List.of("1 nice", "0 haha"), danaHears.emotes,
                        "the sender sees the emote too, as everyone does"));
    }
}
