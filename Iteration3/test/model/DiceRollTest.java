package model;

import java.util.SplittableRandom;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Dice} and its roll {@link Dice.Roll}: the dice of each level, the value ranges and
 * the number of steps (FR-20–24). Test IDs UT-D-01 to UT-D-12 of the tests document (iteration3_tests_Panther).
 */
class DiceRollTest {

    private static final int ROLLS = 2000;

    /**
     * UT-D-01: a roll accepts every step value from 1 to 6.
     */
    @Test
    void everyStepFromOneToSixIsAccepted() {
        for (int step = 1; step <= 6; step++) {
            assertEquals(step, Dice.Roll.stepOnly(step).step());
        }
    }

    /**
     * UT-D-02: a step of 0 is refused (FR-21).
     */
    @Test
    void stepZeroIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(0, 2));
    }

    /**
     * UT-D-03: a step of 7 is refused (FR-21).
     */
    @Test
    void stepSevenIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(7, 2));
    }

    /**
     * UT-D-04: a negative Boost value is refused.
     */
    @Test
    void negativeMultiplierIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(3, -1));
    }

    /**
     * UT-D-05: on Easy the number of steps is the step die (FR-22).
     */
    @Test
    void easyStepsAreTheStepDie() {
        Dice.Roll roll = Dice.Roll.stepOnly(5);
        assertFalse(roll.hasMultiplier());
        assertEquals(5, roll.trackSteps());
    }

    /**
     * UT-D-06: on Medium and Hard the steps are step x (N - 1) (FR-22).
     */
    @Test
    void boostedStepsAreStepTimesNMinusOne() {
        assertEquals(8, new Dice.Roll(4, 3).trackSteps(), "4 x (3 - 1)");
        assertEquals(25, new Dice.Roll(5, 6).trackSteps(), "5 x (6 - 1)");
    }

    /**
     * UT-D-07: a Boost of 1 gives 0 steps, so no panther on the board moves (FR-22).
     */
    @Test
    void boostOfOneGivesZeroSteps() {
        assertEquals(0, new Dice.Roll(6, 1).trackSteps());
    }

    /**
     * UT-D-08: in the home lane only the step die counts (FR-23).
     */
    @Test
    void homeLaneUsesTheStepDieOnly() {
        assertEquals(4, new Dice.Roll(4, 3).homeLaneSteps());
    }

    /**
     * UT-D-09: a 6 on the step die is a six whatever the Boost shows (FR-24).
     */
    @Test
    void sixIsASixWhateverTheBoost() {
        assertTrue(new Dice.Roll(6, 1).isSix());
        assertTrue(Dice.Roll.stepOnly(6).isSix());
        assertFalse(new Dice.Roll(5, 3).isSix());
    }

    /**
     * UT-D-10: the Easy dice roll the step die only, always 1 to 6 (FR-20, FR-21).
     */
    @Test
    void easyDiceRollOnlyTheStepDie() {
        Dice dice = Dice.forLevel(Game.Level.EASY, new SplittableRandom(1));
        for (int i = 0; i < ROLLS; i++) {
            Dice.Roll roll = dice.roll();
            assertFalse(roll.hasMultiplier());
            assertTrue(roll.step() >= 1 && roll.step() <= 6);
        }
    }

    /**
     * UT-D-11: the Medium dice roll a Boost die of 1 to 3, and every value appears (FR-21).
     */
    @Test
    void mediumBoostDieIsOneToThree() {
        Dice dice = Dice.forLevel(Game.Level.MEDIUM, new SplittableRandom(2));
        boolean[] seen = new boolean[4];
        for (int i = 0; i < ROLLS; i++) {
            int n = dice.roll().multiplier();
            assertTrue(n >= 1 && n <= 3, "Boost " + n);
            seen[n] = true;
        }
        assertTrue(seen[1] && seen[2] && seen[3]);
    }

    /**
     * UT-D-12: the Hard dice roll an UltraBoost die of 1 to 6, and every value appears (FR-21).
     */
    @Test
    void hardUltraBoostDieIsOneToSix() {
        Dice dice = Dice.forLevel(Game.Level.HARD, new SplittableRandom(3));
        boolean[] seen = new boolean[7];
        for (int i = 0; i < ROLLS; i++) {
            int n = dice.roll().multiplier();
            assertTrue(n >= 1 && n <= 6, "UltraBoost " + n);
            seen[n] = true;
        }
        for (int n = 1; n <= 6; n++) {
            assertTrue(seen[n], "value " + n);
        }
    }
}
