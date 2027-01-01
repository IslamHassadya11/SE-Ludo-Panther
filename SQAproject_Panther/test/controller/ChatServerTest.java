package controller;

import model.Moderation;
import model.OnlineMatch;
import model.PlayerAccounts;
import model.RoomMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the two chats over a real connection on this computer. The chat between friends: only friends write to
 * each other, the server counts the new lines and keeps the mute. The game chat: a line reaches every player of the
 * match. In both, the server stops a message with a bad word, mutes who writes such messages again and again, and
 * tells the admin.
 */
class ChatServerTest {

    private static final char[] PASSWORD = "long enough for all".toCharArray();

    @TempDir
    Path folder;

    private RoomServerController server;
    private String address;
    private final List<RoomClientController> rooms = new ArrayList<>();

    private AccountClient start() throws Exception {
        server = new RoomServerController("127.0.0.1", 0, new PlayerAccounts(folder, 1000, new SecureRandom(),
                Clock.systemUTC()));
        address = "http://127.0.0.1:" + server.port();
        return new AccountClient(address);
    }

    @AfterEach
    void stopServer() {
        rooms.forEach(RoomClientController::leave);
        if (server != null) {
            server.stop();
        }
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 20_000;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < end, "the server did not tell in time");
            Thread.sleep(20);
        }
    }

    private static void pause() throws InterruptedException {
        // Longer than the shortest time between two messages of one writer.
        Thread.sleep(model.ChatGuard.PAUSE.toMillis() + 80);
    }

    /**
     * Two friends write to each other: each reads the lines with who wrote them, the server counts the new lines for
     * the Chat with friends key, and a mute hides them. A player who is no friend cannot write, and nobody can without
     * a visit.
     */
    @Test
    void friendsWriteToEachOther() throws Exception {
        AccountClient client = start();
        AccountClient.Visit dana = client.register("Dana", PASSWORD);
        AccountClient.Visit omar = client.register("Omar", PASSWORD);
        AccountClient.Visit zed = client.register("Zed", PASSWORD);
        client.askFriend(omar.token(), "Dana");
        client.answerFriend(dana.token(), "Omar", true);
        long first = client.chatSend(omar.token(), "dana", "  Good   game! ");
        pause();
        client.chatSend(omar.token(), "Dana", "שלום | a:b,c");
        int newForDana = client.ping(dana.token(), PlayerAccounts.Presence.MENU, null)[2];
        AccountClient.ChatState before = client.chatState(dana.token());
        List<AccountClient.ChatLine> whole = client.chatRead(dana.token(), "Omar", 0);
        client.chatSend(dana.token(), "Omar", "Thanks");
        List<AccountClient.ChatLine> later = client.chatRead(omar.token(), "Dana", 2);
        client.chatMute(omar.token(), "Dana", true);
        pause();
        client.chatSend(dana.token(), "Omar", "Are you there?");
        AccountClient.ChatState muted = client.chatState(omar.token());
        client.chatMute(omar.token(), "Dana", false);
        AccountClient.ChatState open = client.chatState(omar.token());
        assertAll(
                () -> assertEquals(1, first),
                () -> assertEquals(2, newForDana),
                () -> assertEquals(List.of(new AccountClient.ChatFriend("Omar", 2, false)), before.friends()),
                () -> assertEquals(0, before.mutedUntil()),
                () -> assertEquals(List.of("Good game!", "שלום | a:b,c"), whole.stream()
                        .map(AccountClient.ChatLine::text).toList(), "tidied, and every sign comes through"),
                () -> assertTrue(whole.stream().noneMatch(AccountClient.ChatLine::mine)),
                () -> assertEquals(0, client.ping(dana.token(), PlayerAccounts.Presence.MENU, null)[2], "read"),
                () -> assertEquals(1, later.size()),
                () -> assertFalse(later.get(0).mine()),
                () -> assertEquals("Thanks", later.get(0).text()),
                () -> assertEquals(List.of(new AccountClient.ChatFriend("Dana", 0, true)), muted.friends()),
                () -> assertEquals(List.of(new AccountClient.ChatFriend("Dana", 1, false)), open.friends()),
                () -> assertEquals("not_friends", assertThrows(AccountClient.Refused.class,
                        () -> client.chatSend(zed.token(), "Dana", "hi")).reason()),
                () -> assertEquals("not_friends", assertThrows(AccountClient.Refused.class,
                        () -> client.chatRead(zed.token(), "Dana", 0)).reason()),
                () -> assertEquals("not_logged_in", assertThrows(AccountClient.Refused.class,
                        () -> client.chatSend("no such visit", "Dana", "hi")).reason()),
                () -> assertEquals("not_friends", assertThrows(AccountClient.Refused.class,
                        () -> client.chatSend(zed.token(), "Zed", "hi")).reason(),
                        "nobody is a friend of themselves"));
    }

    /**
     * The server stops a message with a bad word and does not keep it. After the third one the writer may not write
     * for a while, in any chat, and the admin finds the writer in the inbox, not banned.
     */
    @Test
    void badWordsAreStoppedAndTheWriterIsMuted() throws Exception {
        AccountClient client = start();
        AccountClient.Visit dana = client.register("Dana", PASSWORD);
        AccountClient.Visit omar = client.register("Omar", PASSWORD);
        client.askFriend(omar.token(), "Dana");
        client.answerFriend(dana.token(), "Omar", true);
        List<String> refused = new ArrayList<>();
        for (String text : List.of("you idiot", "sh1t", "f.u.c.k")) {
            refused.add(assertThrows(AccountClient.Refused.class, () -> client.chatSend(omar.token(), "Dana", text))
                    .reason());
            pause();
        }
        AccountClient.Refused muted = assertThrows(AccountClient.Refused.class,
                () -> client.chatSend(omar.token(), "Dana", "sorry"));
        long until = client.chatState(omar.token()).mutedUntil();
        pause();
        long danaWrote = client.chatSend(dana.token(), "Omar", "what happened?");
        List<Moderation.Case> cases = new Moderation(folder).cases();
        assertAll(
                () -> assertEquals(List.of("chat_bad_words", "chat_bad_words", "chat_bad_words"), refused),
                () -> assertEquals("chat_muted", muted.reason()),
                () -> assertFalse(muted.isBan()),
                () -> assertTrue(muted.until() > System.currentTimeMillis()),
                () -> assertEquals(muted.until(), until),
                () -> assertEquals(1, danaWrote, "nothing of Omar was kept, and Dana can write"),
                () -> assertTrue(client.chatRead(dana.token(), "Omar", 0).stream()
                        .allMatch(AccountClient.ChatLine::mine)),
                () -> assertEquals(1, cases.size()),
                () -> assertEquals(Moderation.Kind.CHECKER, cases.get(0).kind()),
                () -> assertEquals(Moderation.Reason.BAD_WORDS, cases.get(0).reason()),
                () -> assertEquals("Omar", cases.get(0).about()),
                () -> assertEquals(Moderation.State.OPEN, cases.get(0).state(), "the admin decides"),
                () -> assertTrue(new Moderation(folder).banOf("Omar").isEmpty(), "a mute of the chat is no ban"),
                () -> assertEquals("Omar", client.profile(omar.token()).profile().name(), "the visit goes on"));
    }

    /** Records what one player of the room is told. */
    private static final class Ear implements RoomClientController.Listener {
        private final List<RoomMessages.Type> events = new CopyOnWriteArrayList<>();
        private final List<String> chat = new CopyOnWriteArrayList<>();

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
        public void chat(int seat, String text) {
            chat.add(seat + " " + text);
        }
    }

    private String say(RoomClientController from, String text) throws InterruptedException {
        List<String> answers = new CopyOnWriteArrayList<>();
        from.sendChat(text, Runnable::run, (problem, until) -> answers.add(problem + (until > 0 ? " until" : "")));
        await(() -> !answers.isEmpty());
        pause();
        return answers.get(0);
    }

    /**
     * The game chat: before the match nobody can write; during it a line reaches both players with the seat of its
     * writer, tidied and in any language; a line with a bad word reaches nobody and its writer is told why; the
     * third one mutes the guest and the admin is told.
     */
    @Test
    void theGameChatReachesEveryPlayerOfTheMatch() throws Exception {
        start();
        RoomClientController dana = RoomClientController.create(address, "Dana");
        RoomClientController omar = RoomClientController.join(address, dana.code(), "Omar");
        rooms.add(dana);
        rooms.add(omar);
        Ear danaHears = new Ear();
        Ear omarHears = new Ear();
        dana.listen(danaHears, Runnable::run);
        omar.listen(omarHears, Runnable::run);
        await(() -> omarHears.events.stream().filter(t -> t == RoomMessages.Type.JOINED).count() == 2);
        String early = say(dana, "hello?");
        dana.send("level", RoomMessages.values("level", "EASY"));
        dana.send("start", RoomMessages.values("questions", OnlineMatch.encodeQuestions(OnlineBots.questions())));
        await(() -> omarHears.events.contains(RoomMessages.Type.START)
                && danaHears.events.contains(RoomMessages.Type.START));
        String first = say(omar, "  Good   luck! ");
        String second = say(dana, "תודה | ¡suerte!");
        await(() -> danaHears.chat.size() == 2 && omarHears.chat.size() == 2);
        List<String> stopped = List.of(say(omar, "you idiot"), say(omar, "SHIT"), say(omar, "b!tch"));
        String muted = say(omar, "sorry");
        String empty = say(dana, "   ");
        String after = say(dana, "ok");
        await(() -> danaHears.chat.size() == 3 && omarHears.chat.size() == 3);
        List<Moderation.Case> cases = new Moderation(folder).cases();
        assertAll(
                () -> assertEquals("notAllowed", early),
                () -> assertEquals("", first),
                () -> assertEquals("", second),
                () -> assertEquals(List.of("1 Good luck!", "0 תודה | ¡suerte!", "0 ok"), danaHears.chat,
                        "the writer sees the own line too, as everyone does"),
                () -> assertEquals(danaHears.chat, omarHears.chat),
                () -> assertEquals(List.of("chat_bad_words", "chat_bad_words", "chat_bad_words until"), stopped),
                () -> assertEquals("chat_muted until", muted),
                () -> assertEquals("chat_empty", empty),
                () -> assertEquals("", after),
                () -> assertEquals(1, cases.size()),
                () -> assertEquals(Moderation.Reason.BAD_WORDS, cases.get(0).reason()),
                () -> assertEquals("Omar", cases.get(0).about()),
                () -> assertEquals(dana.code(), cases.get(0).room()));
    }
}
