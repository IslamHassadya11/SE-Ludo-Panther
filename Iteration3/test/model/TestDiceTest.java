package model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Decorator pattern (NFR-21) of the test mode: {@link TestDice} wraps the dice of a test game, gives the
 * roll the admin chose first, and otherwise lets the wrapped dice roll unchanged (NFR-30).
 */
class TestDiceTest {

    /**
     * A chosen roll comes first and is used once; after it the wrapped dice roll in their own order.
     */
    @Test
    void chosenRollComesFirstThenTheWrappedDice() {
        Deque<Dice.Roll> chosen = new ArrayDeque<>();
        Dice dice = new TestDice(new ScriptedTestDice().steps(2, 3), chosen);
        chosen.add(Dice.Roll.stepOnly(6));

        assertEquals(6, dice.roll().step());
        assertEquals(2, dice.roll().step());
        assertEquals(3, dice.roll().step());
    }

    /**
     * Without a chosen roll the decorator only passes the roll on: the wrapped dice give exactly what they give alone.
     */
    @Test
    void withoutAChoiceTheWrappedDiceRollUnchanged() {
        Dice alone = new Dice.Boosted(new SplittableRandom(2026), 3);
        Dice wrapped = new TestDice(new Dice.Boosted(new SplittableRandom(2026), 3), new ArrayDeque<>());

        for (int i = 0; i < 200; i++) {
            assertEquals(alone.roll(), wrapped.roll());
        }
    }

    /**
     * The admin chooses both dice of the level: the chosen roll keeps its Boost value, and the next roll is a normal
     * roll of the level's dice again.
     */
    @Test
    void bothDiceOfTheLevelCanBeChosen() {
        Deque<Dice.Roll> chosen = new ArrayDeque<>();
        Dice dice = new TestDice(new Dice.Boosted(new SplittableRandom(7), 3), chosen);
        chosen.add(new Dice.Roll(4, 3));

        assertEquals(new Dice.Roll(4, 3), dice.roll());
        Dice.Roll next = dice.roll();
        assertTrue(next.multiplier() >= 1 && next.multiplier() <= 3, "a normal Boost roll again: " + next);
    }

    /**
     * The normal dice and the extra-roll dice of a test game share the chosen rolls: whichever rolls next uses the
     * chosen roll, and the other one rolls its own dice.
     */
    @Test
    void theChosenRollGoesToWhicheverDiceRollsNext() {
        Deque<Dice.Roll> chosen = new ArrayDeque<>();
        Dice normal = new TestDice(new ScriptedTestDice().steps(1), chosen);
        Dice extra = new TestDice(new ScriptedTestDice().add(new Dice.Roll(2, 2)), chosen);
        chosen.add(new Dice.Roll(5, 6));

        assertEquals(new Dice.Roll(5, 6), extra.roll());
        assertEquals(1, normal.roll().step());
        assertTrue(chosen.isEmpty());
    }
}
