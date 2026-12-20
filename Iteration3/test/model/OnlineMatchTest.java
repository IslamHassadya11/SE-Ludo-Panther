package model;

import controller.OnlineTestBots;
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
            RoomMessages.Event start = OnlineTestBots.start(2026L, level, "Dana", "Omar", "Lea");
            OnlineMatch first = new OnlineMatch(start);
            OnlineMatch second = new OnlineMatch(start);
            assertEquals(first.digest(), second.digest(), "the same board and first player");
            SplittableRandom salts = new SplittableRandom(7);
            for (int i = 0; i < 4000 && !first.game().isOver(); i++) {
                OnlineMatch.Command command = OnlineTestBots.nextAction(first).orElseThrow();
                long salt = salts.nextLong();
                assertTrue(play(first, command, salt), "the action is performed: " + command);
                assertTrue(play(second, command, salt));
                assertEquals(first.digest(), second.digest(), level + ", after action " + i);
            }
            assertTrue(first.game().isOver(), level + ": the match was played to its end");
            assertEquals(names(first.game().ranking()), names(second.game().ranking()), "the same ranking");
        }
    }

    @Test
    void theGameIsPlayedByTheRulesOfTheModel() {
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(1L, Game.Level.EASY, "Dana", "Omar"));
        assertEquals(Game.Phase.AWAITING_ROLL, match.game().phase());
        assertEquals(2, match.game().players().size());
        assertEquals(List.of("Dana", "Omar"), names(match.game().players()));
        assertTrue(play(match, new OnlineMatch.Command(OnlineMatch.Action.ROLL), 5L));
        assertTrue(match.game().lastRoll().isPresent(), "the roll comes from the dice of the model");
        assertEquals(1, match.handled());
    }

    @Test
    void differentNumbersFromTheServerGiveDifferentRolls() {
        RoomMessages.Event start = OnlineTestBots.start(99L, Game.Level.EASY, "Dana", "Omar");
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
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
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
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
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
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(3L, Game.Level.EASY, "Dana", "Omar", "Lea"));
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
        RoomMessages.Event start = OnlineTestBots.start(3L, Game.Level.EASY, "Dana", "Omar");
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>(start.data());
        data.put("away", "1");
        OnlineMatch match = new OnlineMatch(new RoomMessages.Event(0, RoomMessages.Type.START, 0, data));
        assertTrue(match.isAbsent(match.playerAt(1).orElseThrow()));
        assertFalse(match.isAbsent(match.playerAt(0).orElseThrow()));
    }

    @Test
    void onlyThePlayerThemselvesHandsTheTurnToTheComputerOrTakesItBack() {
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(3L, Game.Level.EASY, "Dana", "Omar"));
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
        List<Question> questions = OnlineTestBots.questions();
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

    @Test
    void anEventSurvivesTheWayThroughTheRoom() {
        RoomMessages.Event event = new RoomMessages.Event(12, RoomMessages.Type.JOINED, 2, RoomMessages.values("name", "דנה & Omar=1\t2"));
        assertEquals(event, RoomMessages.Event.parse(event.toLine()));
        assertEquals(List.of(event), RoomMessages.parseEvents(event.toLine() + "\n\n"));
        assertEquals("", event.get("missing"));
        RoomMessages.Event empty = new RoomMessages.Event(3, RoomMessages.Type.LEFT, 1, java.util.Map.of());
        assertEquals(empty, RoomMessages.Event.parse(empty.toLine()));
        assertEquals(List.of(empty), RoomMessages.parseEvents(empty.toLine() + "\n"), "an event without values");
        assertEquals(empty, RoomMessages.Event.parse(empty.toLine().strip()));
        assertEquals("PX4K", RoomMessages.tidyCode(" px 4k "));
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
        RoomMessages.Event start = OnlineTestBots.start(4L, Game.Level.EASY, "Dana", "Omar", "Lea", "Noa");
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
        OnlineMatch match = new OnlineMatch(OnlineTestBots.start(4L, Game.Level.EASY, "Dana", "Omar", "Lea", "Noa"));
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
        assertNull(OnlineMatch.colorOf(""));
        assertNull(OnlineMatch.colorOf(null));
        assertNull(OnlineMatch.colorOf("blue"));
        assertNull(OnlineMatch.colorOf("-5"));
        assertNull(OnlineMatch.colorOf("99999999"));
        assertEquals(Player.Color.PRESETS.get(2), OnlineMatch.colorOf(String.valueOf(Player.Color.PRESETS.get(2).rgb())));
        assertEquals(List.of(Player.Color.PRESETS.get(0), Player.Color.PRESETS.get(1)),
                OnlineMatch.assignColors(java.util.Arrays.asList(null, null)));
    }

    private static List<String> names(List<Player> players) {
        return players.stream().map(Player::name).toList();
    }
}
