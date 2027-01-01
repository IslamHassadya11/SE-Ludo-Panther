package model;

import controller.OnlineBots;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of {@link OnlineMatch}: two computers that start from the same START event and perform the same actions
 * always have the same game, and an action that is not allowed changes nothing.
 */
class OnlineMatchTest {

    /** Performs one action on a match, from the seat that may send it. */
    private static boolean play(OnlineMatch match, OnlineMatch.Command command, long salt) {
        return match.perform(command, match.driverOf(match.game().playerToAct()), salt);
    }

    @Test
    void twoComputersWithTheSameActionsShowTheSameGame() {
        for (Game.Level level : Game.Level.values()) {
            RoomMessages.Event start = OnlineBots.start(2026L, level, "Dana", "Omar", "Lea");
            OnlineMatch first = new OnlineMatch(start);
            OnlineMatch second = new OnlineMatch(start);
            assertEquals(first.digest(), second.digest(), "the same board and first player");
            SplittableRandom salts = new SplittableRandom(7);
            for (int i = 0; i < 4000 && !first.game().isOver(); i++) {
                OnlineMatch.Command command = OnlineBots.nextAction(first).orElseThrow();
                long salt = salts.nextLong();
                assertTrue(play(first, command, salt), "the action is performed: " + command);
                assertTrue(play(second, command, salt));
                assertEquals(first.digest(), second.digest(), level + ", after action " + i);
            }
            assertTrue(first.game().isOver(), level + ": the match was played to its end");
            assertEquals(names(first.game().ranking()), names(second.game().ranking()), "the same ranking");
        }
    }

    /** A START event like {@link OnlineBots#start}, with the lifelines the host chose. */
    private static RoomMessages.Event startWithLifelines(long seed, boolean lifelines) {
        RoomMessages.Event plain = OnlineBots.start(seed, Game.Level.MEDIUM, "Dana", "Omar");
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>(plain.data());
        data.put("lifelines", lifelines ? "1" : "");
        return new RoomMessages.Event(0, RoomMessages.Type.START, 0, data);
    }

    /** Plays a match with the simple choices of the bots until a question waits for its answer. */
    private static boolean playToAQuestion(OnlineMatch match, OnlineMatch other, SplittableRandom salts) {
        for (int i = 0; i < 4000 && !match.game().isOver(); i++) {
            if (match.game().phase() == Game.Phase.AWAITING_ANSWER) {
                return true;
            }
            OnlineMatch.Command command = OnlineBots.nextAction(match).orElseThrow();
            long salt = salts.nextLong();
            play(match, command, salt);
            play(other, command, salt);
        }
        return false;
    }

    /**
     * In a match the host started with lifelines, the player who answers uses each lifeline once through the room,
     * and both computers show the same answers taken away, the same votes and the same next question. A second use
     * and a match without lifelines are refused, and the refusal still counts as an action.
     */
    @Test
    void lifelinesGoThroughTheRoomAndStayTheSameOnEveryComputer() {
        RoomMessages.Event start = startWithLifelines(11L, true);
        OnlineMatch first = new OnlineMatch(start);
        OnlineMatch second = new OnlineMatch(start);
        SplittableRandom salts = new SplittableRandom(3);
        assertTrue(playToAQuestion(first, second, salts), "a question came up");
        Player asked = first.game().playerToAct();
        Question before = first.game().question().orElseThrow();
        OnlineMatch.Command half = new OnlineMatch.Command(OnlineMatch.Action.LIFELINE,
                Game.Lifeline.FIFTY_FIFTY.ordinal(), 0);
        boolean halfDone = play(first, half, 21L) && play(second, half, 21L);
        java.util.Set<Integer> hidden = first.game().hiddenAnswers();
        java.util.Set<Integer> hiddenThere = second.game().hiddenAnswers();
        boolean halfAgain = play(first, half, 22L) | play(second, half, 22L);
        OnlineMatch.Command ask = new OnlineMatch.Command(OnlineMatch.Action.LIFELINE,
                Game.Lifeline.ASK_THE_PANTHER.ordinal(), 0);
        boolean askDone = play(first, ask, 23L) && play(second, ask, 23L);
        List<Integer> votes = first.game().votes();
        List<Integer> votesThere = second.game().votes();
        OnlineMatch.Command skip = new OnlineMatch.Command(OnlineMatch.Action.LIFELINE,
                Game.Lifeline.SKIP.ordinal(), 0);
        boolean skipDone = play(first, skip, 24L) && play(second, skip, 24L);
        Question after = first.game().question().orElseThrow();
        boolean noSuchLifeline = play(first, new OnlineMatch.Command(OnlineMatch.Action.LIFELINE, 9, 0), 25L)
                | play(second, new OnlineMatch.Command(OnlineMatch.Action.LIFELINE, 9, 0), 25L);

        OnlineMatch plain = new OnlineMatch(startWithLifelines(11L, false));
        OnlineMatch plainTwin = new OnlineMatch(startWithLifelines(11L, false));
        assertTrue(playToAQuestion(plain, plainTwin, new SplittableRandom(3)));
        int handledBefore = plain.handled();
        boolean withoutLifelines = play(plain, half, 21L);
        assertAll(
                () -> assertTrue(first.game().hasLifelines()),
                () -> assertTrue(halfDone),
                () -> assertEquals(2, hidden.size(), "50:50 takes two wrong answers away"),
                () -> assertFalse(hidden.contains(before.correctIndex())),
                () -> assertEquals(hidden, hiddenThere, "the same two on both computers"),
                () -> assertFalse(halfAgain, "a lifeline works once for a player"),
                () -> assertTrue(askDone),
                () -> assertEquals(Question.ANSWER_COUNT, votes.size()),
                () -> assertEquals(votes, votesThere),
                () -> assertTrue(skipDone),
                () -> assertNotEquals(before.text(), after.text(), "Skip brings another question"),
                () -> assertEquals(after.text(), second.game().question().orElseThrow().text()),
                () -> assertEquals(Game.Phase.AWAITING_ANSWER, first.game().phase()),
                () -> assertTrue(first.game().lifelinesLeft(asked).isEmpty()),
                () -> assertFalse(noSuchLifeline),
                () -> assertEquals(first.digest(), second.digest()),
                () -> assertEquals(first.handled(), second.handled()),
                () -> assertFalse(plain.game().hasLifelines()),
                () -> assertFalse(withoutLifelines, "the host did not start with lifelines"),
                () -> assertEquals(handledBefore + 1, plain.handled(), "a refused action still counts"),
                () -> assertEquals(Optional.of(half), OnlineMatch.Command.parse(half.encode())));
    }

    @Test
    void theGameIsPlayedByTheRulesOfTheModel() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(1L, Game.Level.EASY, "Dana", "Omar"));
        assertEquals(Game.Phase.AWAITING_ROLL, match.game().phase());
        assertEquals(2, match.game().players().size());
        assertEquals(List.of("Dana", "Omar"), names(match.game().players()));
        assertTrue(play(match, new OnlineMatch.Command(OnlineMatch.Action.ROLL), 5L));
        assertTrue(match.game().lastRoll().isPresent(), "the roll comes from the dice of the model");
        assertEquals(1, match.handled());
    }

    @Test
    void differentNumbersFromTheServerGiveDifferentRolls() {
        RoomMessages.Event start = OnlineBots.start(99L, Game.Level.EASY, "Dana", "Omar");
        java.util.Set<Integer> steps = new java.util.HashSet<>();
        for (long salt = 0; salt < 40; salt++) {
            OnlineMatch match = new OnlineMatch(start);
            play(match, new OnlineMatch.Command(OnlineMatch.Action.ROLL), salt);
            steps.add(match.game().lastRoll().orElseThrow().step());
        }
        assertTrue(steps.size() >= 4, "the number of the server decides the roll: " + steps);
    }

    @Test
    void anActionThatDoesNotFitThePhaseIsIgnoredButCounted() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
        String before = match.digest();
        assertFalse(play(match, new OnlineMatch.Command(OnlineMatch.Action.CONTINUE), 1L));
        assertFalse(play(match, new OnlineMatch.Command(OnlineMatch.Action.MOVE, 0, 1), 1L));
        assertFalse(play(match, new OnlineMatch.Command(OnlineMatch.Action.MOVE, 9, 9), 1L));
        assertFalse(play(match, new OnlineMatch.Command(OnlineMatch.Action.ANSWER, 2, 0), 1L));
        assertEquals(before, match.digest(), "the game did not change");
        assertEquals(4, match.handled(), "every computer still counts the action");
    }

    @Test
    void onlyTheComputerOfThePlayerWhoMustActMayAct() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
        Player actor = match.game().playerToAct();
        int other = 1 - match.seatOf(actor);
        String before = match.digest();
        assertFalse(match.perform(new OnlineMatch.Command(OnlineMatch.Action.ROLL), other, 1L),
                "another player cannot roll for the player whose turn it is");
        assertEquals(before, match.digest());
        assertTrue(match.perform(new OnlineMatch.Command(OnlineMatch.Action.ROLL), match.seatOf(actor), 1L));
    }

    @Test
    void theFirstConnectedPlayerActsForAnAbsentPlayer() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(3L, Game.Level.EASY, "Dana", "Omar", "Lea"));
        Player actor = match.game().playerToAct();
        int seat = match.seatOf(actor);
        assertEquals(seat, match.driverOf(actor));
        assertFalse(match.isAbsent(actor));
        match.setPresent(seat, false);
        assertTrue(match.isAbsent(actor));
        int expected = seat == 0 ? 1 : 0;
        assertEquals(expected, match.driverOf(actor), "the first seat that is still connected");
        assertFalse(match.perform(new OnlineMatch.Command(OnlineMatch.Action.ROLL), seat, 1L),
                "the absent player's own computer no longer acts");
        assertTrue(match.perform(new OnlineMatch.Command(OnlineMatch.Action.ROLL), expected, 1L));
        match.setPresent(seat, true);
        assertEquals(seat, match.driverOf(actor), "back: the player acts again");
    }

    @Test
    void aPlayerWhoWasAwayAtTheStartIsAbsent() {
        RoomMessages.Event start = OnlineBots.start(3L, Game.Level.EASY, "Dana", "Omar");
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>(start.data());
        data.put("away", "1");
        OnlineMatch match = new OnlineMatch(new RoomMessages.Event(0, RoomMessages.Type.START, 0, data));
        assertTrue(match.isAbsent(match.playerAt(1).orElseThrow()));
        assertFalse(match.isAbsent(match.playerAt(0).orElseThrow()));
    }

    @Test
    void onlyThePlayerThemselvesHandsTheTurnToTheComputerOrTakesItBack() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
        Player actor = match.game().playerToAct();
        Player other = match.game().players().get(1 - match.game().players().indexOf(actor));
        String before = match.digest();
        assertTrue(match.perform(match.control(OnlineMatch.Action.AUTO_ON, actor), match.seatOf(actor), 0L));
        assertFalse(match.perform(match.control(OnlineMatch.Action.AUTO_ON, actor), match.seatOf(other), 0L));
        assertFalse(match.perform(match.control(OnlineMatch.Action.AUTO_ON, other), match.seatOf(other), 0L));
        assertTrue(match.perform(match.control(OnlineMatch.Action.AUTO_OFF, actor), match.seatOf(actor), 0L));
        assertEquals(before, match.digest(), "who plays is not a step of the game");
        assertEquals(4, match.handled());
    }

    @Test
    void aCommandSurvivesTheWayThroughTheRoom() {
        for (OnlineMatch.Action action : OnlineMatch.Action.values()) {
            OnlineMatch.Command command = new OnlineMatch.Command(action, 2, 3);
            assertEquals(Optional.of(command), OnlineMatch.Command.parse(command.encode()));
        }
        assertTrue(OnlineMatch.Command.parse("FLY 1 2").isEmpty());
        assertTrue(OnlineMatch.Command.parse("").isEmpty());
        assertTrue(OnlineMatch.Command.parse("ROLL").isEmpty());
    }

    @Test
    void theQuestionsOfTheHostArriveUnchanged() {
        List<Question> questions = OnlineBots.questions();
        assertFalse(questions.isEmpty());
        List<Question> arrived = OnlineMatch.decodeQuestions(OnlineMatch.encodeQuestions(questions));
        assertEquals(questions, arrived, "texts, answers, explanations, levels, topics and translations");
        assertEquals(List.of(), OnlineMatch.decodeQuestions(""));
        assertEquals("", OnlineMatch.encodeQuestions(List.of()));
    }

    /**
     * A small pack of questions that grows to a huge size when it is unpacked (a "zip bomb") is refused at once,
     * without filling the memory; before, it crashed every game in the room.
     */
    @Test
    void aPackOfQuestionsThatGrowsTooBigIsRefused() throws java.io.IOException {
        java.io.ByteArrayOutputStream packed = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream gzip = new java.util.zip.GZIPOutputStream(packed)) {
            byte[] zeros = new byte[1024 * 1024];
            for (int i = 0; i < 300; i++) {
                gzip.write(zeros);
            }
        }
        String bomb = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
        assertTrue(bomb.length() < 1024 * 1024, "small enough to pass the room server");
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> OnlineMatch.decodeQuestions(bomb));
        assertEquals("The questions of the room are too big", refused.getMessage());
    }

    /**
     * An event keeps its values on the way through the room, also letters of other languages, signs and a tab.
     */
    @Test
    void anEventSurvivesTheWayThroughTheRoom() {
        RoomMessages.Event event = new RoomMessages.Event(12, RoomMessages.Type.JOINED, 2,
                RoomMessages.values("name", "דנה & Omar=1\t2"));
        assertEquals(event, RoomMessages.Event.parse(event.toLine()));
        assertEquals(List.of(event), RoomMessages.parseEvents(event.toLine() + "\n\n"));
        assertEquals("", event.get("missing"));
    }

    /**
     * An event without values survives the way too, with and without the end of its line.
     */
    @Test
    void anEventWithoutValuesSurvivesTheWayThroughTheRoom() {
        RoomMessages.Event empty = new RoomMessages.Event(3, RoomMessages.Type.LEFT, 1, java.util.Map.of());
        assertEquals(empty, RoomMessages.Event.parse(empty.toLine()));
        assertEquals(List.of(empty), RoomMessages.parseEvents(empty.toLine() + "\n"), "an event without values");
        assertEquals(empty, RoomMessages.Event.parse(empty.toLine().strip()));
    }

    /**
     * A room code is tidied before it is used: no spaces, capital letters.
     */
    @Test
    void aRoomCodeIsTidied() {
        assertEquals("PX4K", RoomMessages.tidyCode(" px 4k "));
    }

    /**
     * A line that is not an event is refused.
     */
    @Test
    void aLineThatIsNotAnEventIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> RoomMessages.Event.parse("not an event"));
    }

    @Test
    void theSharedRandomIsTheSameOnEveryComputer() {
        OnlineMatch.SharedRandom a = new OnlineMatch.SharedRandom(5);
        OnlineMatch.SharedRandom b = new OnlineMatch.SharedRandom(5);
        for (int i = 0; i < 50; i++) {
            a.stir(i);
            b.stir(i);
            assertEquals(a.nextInt(6), b.nextInt(6));
        }
        int[] faces = new int[6];
        for (int i = 0; i < 6000; i++) {
            faces[a.nextInt(6)]++;
        }
        for (int count : faces) {
            assertTrue(count > 850 && count < 1150, "every face comes about as often: " + count);
        }
    }

    /** A START event in which the players wish for these colors (RGB numbers; -1 for no wish). */
    private static RoomMessages.Event startWithColors(int... wishes) {
        RoomMessages.Event start = OnlineBots.start(4L, Game.Level.EASY, "Dana", "Omar", "Lea", "Noa");
        java.util.Map<String, String> colors = new java.util.LinkedHashMap<>();
        for (int i = 0; i < wishes.length; i++) {
            if (wishes[i] >= 0) {
                colors.put(String.valueOf(i), String.valueOf(wishes[i]));
            }
        }
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>(start.data());
        data.put("colors", RoomMessages.encode(colors));
        return new RoomMessages.Event(0, RoomMessages.Type.START, 0, data);
    }

    private static List<Player.Color> colors(OnlineMatch match) {
        List<Player.Color> colors = new java.util.ArrayList<>();
        for (int seat = 0; seat < match.game().players().size(); seat++) {
            colors.add(match.playerAt(seat).orElseThrow().color());
        }
        return colors;
    }

    @Test
    void withoutWishesThePlayersGetTheFirstColorsOfTheGame() {
        OnlineMatch match = new OnlineMatch(OnlineBots.start(4L, Game.Level.EASY, "Dana", "Omar", "Lea", "Noa"));
        assertEquals(Player.Color.PRESETS.subList(0, 4), colors(match));
    }

    @Test
    void everyPlayerGetsTheColorTheyWishedFor() {
        Player.Color red = Player.Color.PRESETS.get(3);
        Player.Color purple = Player.Color.PRESETS.get(4);
        Player.Color custom = Player.Color.of(0x123456);
        OnlineMatch match = new OnlineMatch(startWithColors(red.rgb(), -1, purple.rgb(), custom.rgb()));
        assertEquals(List.of(red, Player.Color.PRESETS.get(0), purple, custom), colors(match),
                "a player without a wish gets the first free color of the game");
    }

    @Test
    void twoPlayersNeverGetTheSameColorOrColorsThatLookAlike() {
        Player.Color green = Player.Color.PRESETS.get(0);
        int almostGreen = green.rgb() + 0x000404;
        OnlineMatch match = new OnlineMatch(startWithColors(green.rgb(), green.rgb(), almostGreen, -1));
        List<Player.Color> colors = colors(match);
        assertEquals(green, colors.get(0), "the first seat keeps the wish");
        for (int i = 0; i < colors.size(); i++) {
            for (int j = i + 1; j < colors.size(); j++) {
                assertNotEquals(colors.get(i).rgb(), colors.get(j).rgb());
                assertFalse(colors.get(i).isTooSimilarTo(colors.get(j)), colors.get(i) + " and " + colors.get(j));
            }
        }
        assertEquals(colors, colors(new OnlineMatch(startWithColors(green.rgb(), green.rgb(), almostGreen, -1))),
                "every computer decides the same colors");
    }

    @Test
    void aWishThatIsNotAColorCountsAsNoWish() {
        assertAll(
                () -> assertNull(OnlineMatch.colorOf("")),
                () -> assertNull(OnlineMatch.colorOf(null)),
                () -> assertNull(OnlineMatch.colorOf("blue")),
                () -> assertNull(OnlineMatch.colorOf("-5")),
                () -> assertNull(OnlineMatch.colorOf("99999999")),
                () -> assertEquals(Player.Color.PRESETS.get(2),
                        OnlineMatch.colorOf(String.valueOf(Player.Color.PRESETS.get(2).rgb()))),
                () -> assertEquals(List.of(Player.Color.PRESETS.get(0), Player.Color.PRESETS.get(1)),
                        OnlineMatch.assignColors(java.util.Arrays.asList(null, null))));
    }

    private static List<String> names(List<Player> players) {
        return players.stream().map(Player::name).toList();
    }
}
