package controller;

import model.Board;
import model.Dice;
import model.Game;
import model.Piece;
import model.Player;
import model.Question;
import model.RoomMessages;
import model.Surprise;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import view.Assets;

import javax.swing.SwingUtilities;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of a phone as the controller of a player, over a real connection on this computer: the computer opens a pad
 * and a phone joins it with the code, the phone is told what to show in the words of the game, a press on the phone
 * becomes the press in the game only when the game waits for it from that player, and the server keeps the two
 * sides of a pad apart.
 */
class PhonePadControllerTest {

    private static final List<Player.Setup> PLAYERS = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
            new Player.Setup("Rami", Player.Color.PRESETS.get(2)));

    private RoomServerController server;
    private String address;

    @BeforeEach
    void startServer() throws Exception {
        server = new RoomServerController("127.0.0.1", 0);
        address = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    private static void onScreen(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    private static void waitFor(String what, BooleanSupplier done) throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < end) {
            AtomicReference<Boolean> now = new AtomicReference<>(false);
            SwingUtilities.invokeAndWait(() -> now.set(done.getAsBoolean()));
            if (now.get()) {
                return;
            }
            Thread.sleep(30);
        }
        fail("not in time: " + what);
    }

    private Map<String, String> phone(String path, String... namesAndValues) throws Exception {
        return RoomClientController.ask(address, path, RoomMessages.values(namesAndValues));
    }

    /** What the phone is shown now: asked until the wanted value is there. */
    private Map<String, String> shown(String code, String token, String name, String value) throws Exception {
        Map<String, String> state = Map.of();
        long end = System.currentTimeMillis() + 20_000;
        int seen = -1;
        while (System.currentTimeMillis() < end) {
            Map<String, String> answer = phone("/pad/poll", "code", code, "token", token, "v", String.valueOf(seen));
            seen = Integer.parseInt(answer.get("v"));
            state = RoomMessages.decode(answer.getOrDefault("s", ""));
            if (value.equals(state.get(name))) {
                return state;
            }
        }
        fail("the phone was not shown " + name + "=" + value + " in time, but " + state);
        return state;
    }

    private static Game game() {
        SplittableRandom rng = new SplittableRandom(5);
        return Game.testGame(Game.Level.MEDIUM, Board.build(Game.Level.MEDIUM, rng), PLAYERS,
                () -> new Dice.Roll(3, 2), () -> new Dice.Roll(3, 2),
                new Question.Deck(OnlineBots.questions(), rng), () -> Surprise.BACK_THREE, () -> 0L,
                Clock.systemUTC());
    }

    /**
     * The computer opens a pad for Islam and a phone joins with its code. During the match the phone is told who it
     * is, that it is its turn and what the keys say; Roll Dice and a panther pressed on the phone are done in the
     * game; a question reaches the phone with its four answers; a press in the turn of another player, and a press
     * that is no press of the game, do nothing; closing the pads removes them from the server.
     */
    @Test
    void aPhoneRollsAndPicksForItsPlayer() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        PhonePadController pads = new PhonePadController(() -> address);
        AtomicReference<PhonePadController.Pad> opened = new AtomicReference<>();
        AtomicInteger changes = new AtomicInteger();
        onScreen(() -> {
            pads.onPhonesChanged(changes::incrementAndGet);
            pads.open("Islam", opened::set);
        });
        waitFor("the pad", () -> opened.get() != null);
        PhonePadController.Pad pad = opened.get();
        String code = pad.shownCode().replace("-", "");
        boolean waiting = !pad.isPhoneConnected();
        String token = phone("/pad/join", "code", pad.shownCode().toLowerCase()).get("token");
        waitFor("the phone is seen", pad::isPhoneConnected);

        Game game = game();
        Player islam = game.players().get(0);
        Player rami = game.players().get(1);
        AtomicInteger rolls = new AtomicInteger();
        List<Piece> moved = new ArrayList<>();
        onScreen(() -> {
            game.testControls().placePiece(islam.pieces().get(0), 5);
            game.testControls().giveTurn(islam);
            pads.attach(game, new PhonePadController.Presses() {
                @Override
                public void roll() {
                    rolls.incrementAndGet();
                    game.roll();
                }

                @Override
                public void piece(Piece piece) {
                    moved.add(piece);
                    game.move(piece);
                }

                @Override
                public void notice() {
                    game.acknowledgeNotice();
                }
            });
        });
        Map<String, String> atStart = shown(code, token, "phase", "roll");
        phone("/pad/press", "code", code, "token", token, "p", "roll");
        Map<String, String> afterRoll = shown(code, token, "phase", "pick");
        phone("/pad/press", "code", code, "token", token, "p", "pick 3");
        phone("/pad/press", "code", code, "token", token, "p", "dance");
        phone("/pad/press", "code", code, "token", token, "p", "pick 1");
        waitFor("the panther moved", () -> moved.size() == 1);

        // A question for Islam reaches the phone with its answers.
        onScreen(() -> {
            if (game.phase() == Game.Phase.SHOWING_NOTICE) {
                game.acknowledgeNotice();
            }
            game.testControls().giveTurn(islam);
            game.testControls().askQuestion(Game.Level.MEDIUM);
        });
        Map<String, String> asked = shown(code, token, "phase", "question");

        // In the turn of Rami the phone of Islam rolls nothing.
        onScreen(() -> {
            game.answer(game.question().orElseThrow().correctIndex());
            game.continueAfterAnswer();
            if (game.phase() == Game.Phase.SHOWING_NOTICE) {
                game.acknowledgeNotice();
            }
            game.testControls().giveTurn(rami);
        });
        Map<String, String> ramiPlays = shown(code, token, "turn", "0");
        int rollsBefore = rolls.get();
        phone("/pad/press", "code", code, "token", token, "p", "roll");
        Thread.sleep(700);
        waitFor("the press arrived", () -> true);
        int rollsAfter = rolls.get();
        int padsOpen = server.padCount();
        onScreen(pads::closeAll);
        long end = System.currentTimeMillis() + 10_000;
        while (server.padCount() > 0 && System.currentTimeMillis() < end) {
            Thread.sleep(30);
        }
        assertAll(
                () -> assertTrue(waiting, "no phone before one joined"),
                () -> assertEquals(7, pad.shownCode().length(), "three signs, a dash, three signs"),
                () -> assertEquals(address + "/phone?c=" + code, pad.address()),
                () -> assertTrue(changes.get() >= 1, "the screen is told when the phone connects"),
                () -> assertEquals("Islam", atStart.get("name")),
                () -> assertEquals("1", atStart.get("turn")),
                () -> assertEquals("YOUR TURN!", atStart.get("head")),
                () -> assertEquals("ROLL DICE", atStart.get("t.roll")),
                () -> assertEquals("Islam, press Roll Dice.", atStart.get("line")),
                () -> assertTrue(atStart.get("others").startsWith("Rami:"), atStart.get("others")),
                () -> assertEquals(1, rolls.get() - (rollsAfter - rollsBefore), "the phone rolled once"),
                () -> assertEquals("3,2", afterRoll.get("dice")),
                () -> assertEquals("PICK A PANTHER", afterRoll.get("head")),
                () -> assertTrue(afterRoll.get("panthers").startsWith("1:m:can move,2:"), afterRoll.get("panthers")),
                () -> assertTrue(afterRoll.get("log").contains("Islam rolled 3 \u00d7 2."), afterRoll.get("log")),
                () -> assertSame(islam.pieces().get(0), moved.get(0), "panther 3 cannot move: only 1 was moved"),
                () -> assertEquals("1", asked.get("mine")),
                () -> assertFalse(asked.get("q").isBlank()),
                () -> assertFalse(asked.get("a3").isBlank()),
                () -> assertEquals("Islam answers.", asked.get("who")),
                () -> assertTrue(asked.get("ql").startsWith("Medium"), asked.get("ql")),
                () -> assertEquals("RAMI PLAYS", ramiPlays.get("head")),
                () -> assertEquals("Waiting for Rami.", ramiPlays.get("line")),
                () -> assertEquals(rollsBefore, rollsAfter, "not the turn of the phone's player"),
                () -> assertEquals(1, padsOpen),
                () -> assertEquals(0, server.padCount(), "closed pads leave the server"));
    }

    /**
     * The board as a picture: only the computer of the game sends it, only a JPEG file is kept, only the phone
     * that joined the pad gets it, the phone that waits is told at once, and the other fonts of the page are there.
     */
    @Test
    void theBoardPictureGoesOnlyToThePhoneOfThePad() throws Exception {
        Map<String, String> pad = phone("/pad/open", "name", "Dana");
        String code = pad.get("code");
        String key = pad.get("key");
        String token = phone("/pad/join", "code", code).get("token");
        java.awt.image.BufferedImage board = new java.awt.image.BufferedImage(40, 30,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(board, "jpg", bytes);
        String jpeg = java.util.Base64.getUrlEncoder().encodeToString(bytes.toByteArray());
        String before = phone("/pad/poll", "code", code, "token", token, "v", "-1").get("b");
        RoomClientController.Refused phoneSends = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/picture", "code", code, "token", token, "j", jpeg));
        RoomClientController.Refused notAPicture = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/picture", "code", code, "key", key, "j",
                        java.util.Base64.getUrlEncoder().encodeToString("<html>hello</html>".getBytes())));
        Map<String, String> sent = phone("/pad/picture", "code", code, "key", key, "j", jpeg);
        Map<String, String> told = phone("/pad/poll", "code", code, "token", token, "v", "0");
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        List<String> answers = new ArrayList<>();
        for (String path : List.of("/phone/board?c=" + code + "&t=" + token, "/phone/board?c=" + code + "&t=wrong",
                "/phone/board?c=ZZZZZZ&t=" + token, "/phone/font?l=he", "/phone/font?l=ar", "/phone/font?l=ru",
                "/phone/font?l=../../model/Game.class")) {
            java.net.http.HttpResponse<byte[]> answer = http.send(java.net.http.HttpRequest.newBuilder(
                    java.net.URI.create(address + path)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            answers.add(answer.statusCode() + " " + answer.headers().firstValue("Content-Type").orElse("") + " "
                    + answer.body().length);
        }
        long bangers;
        try (java.io.InputStream in = getClass().getResourceAsStream("/view/fonts/Bangers-Regular.ttf")) {
            bangers = in.readAllBytes().length;
        }
        assertAll(
                () -> assertEquals("0", before, "no picture came yet"),
                () -> assertEquals("notAllowed", phoneSends.reason()),
                () -> assertEquals("bad", notAPicture.reason()),
                () -> assertEquals("1", sent.get("b")),
                () -> assertEquals("1", told.get("b"), "the phone that waits hears of the new picture"),
                () -> assertEquals("200 image/jpeg " + bytes.size(), answers.get(0)),
                () -> assertTrue(answers.get(1).startsWith("404"), "another secret gets nothing"),
                () -> assertTrue(answers.get(2).startsWith("404"), "an unknown pad gets nothing"),
                () -> assertTrue(answers.get(3).startsWith("200 font/ttf")),
                () -> assertTrue(answers.get(4).startsWith("200 font/ttf")),
                () -> assertTrue(answers.get(5).startsWith("200 font/ttf")),
                () -> assertEquals("200 font/ttf " + bangers, answers.get(6),
                        "anything else asked for as a font is the comic font, never another file"));
    }

    /**
     * The server keeps the two sides of a pad apart: only the computer says what is shown and reads the presses,
     * only the phone presses; a second phone that joins takes the pad over; a press that is no word is refused; an
     * unknown code is refused; and the phone page with its font and pictures is there for a phone to open.
     */
    @Test
    void theServerKeepsTheSidesOfAPadApart() throws Exception {
        Map<String, String> pad = phone("/pad/open", "name", "Dana");
        String code = pad.get("code");
        String key = pad.get("key");
        String first = phone("/pad/join", "code", code).get("token");
        Map<String, String> told = phone("/pad/state", "code", code, "key", key, "s", "phase=roll");
        RoomClientController.Refused phoneSays = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/state", "code", code, "token", first, "s", "phase=pick"));
        RoomClientController.Refused computerPresses = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/press", "code", code, "key", key, "p", "roll"));
        RoomClientController.Refused noWord = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/press", "code", code, "token", first, "p", "<script>"));
        phone("/pad/press", "code", code, "token", first, "p", "roll");
        String second = phone("/pad/join", "code", code).get("token");
        RoomClientController.Refused oldPhone = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/press", "code", code, "token", first, "p", "roll"));
        phone("/pad/press", "code", code, "token", second, "p", "pick 2");
        Map<String, String> pressed = phone("/pad/presses", "code", code, "key", key, "from", "0", "phone", "1");
        Map<String, String> shown = phone("/pad/poll", "code", code, "token", second, "v", "-1");
        RoomClientController.Refused unknown = assertThrows(RoomClientController.Refused.class,
                () -> phone("/pad/join", "code", "ZZZZZZ"));
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        List<String> files = new ArrayList<>();
        for (String path : List.of("/phone", "/phone/font", "/phone/logo", "/phone/avatar?c=3D9BFF",
                "/phone/../controller/AppController.class")) {
            java.net.http.HttpResponse<byte[]> answer = http.send(java.net.http.HttpRequest.newBuilder(
                    java.net.URI.create(address + path)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            files.add(answer.statusCode() + " " + answer.headers().firstValue("Content-Type").orElse("")
                    + (answer.body().length > 1000 ? " big" : " small"));
        }
        assertAll(
                () -> assertEquals(6, code.length()),
                () -> assertEquals("1", told.get("phone")),
                () -> assertEquals("notAllowed", phoneSays.reason()),
                () -> assertEquals("notAllowed", computerPresses.reason()),
                () -> assertEquals("bad", noWord.reason()),
                () -> assertNotEquals(first, second),
                () -> assertEquals("unknown", oldPhone.reason(), "the phone that joined last is the controller"),
                () -> assertEquals("roll,pick 2", pressed.get("p")),
                () -> assertEquals("2", pressed.get("n")),
                () -> assertEquals("phase=roll", shown.get("s")),
                () -> assertEquals("unknown", unknown.reason()),
                () -> assertEquals("200 text/html; charset=utf-8 big", files.get(0)),
                () -> assertEquals("200 font/ttf big", files.get(1)),
                () -> assertEquals("200 image/png big", files.get(2)),
                () -> assertEquals("200 image/png big", files.get(3)),
                () -> assertTrue(files.get(4).startsWith("404"), "nothing else of the program can be read"));
    }
}
