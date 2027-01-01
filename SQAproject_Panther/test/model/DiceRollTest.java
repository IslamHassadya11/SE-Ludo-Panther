package model;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Dice} and its roll {@link Dice.Roll}: the dice of each level, the value ranges and
 * the number of steps (FR-20–24). Each test checks one thing. Test IDs UT-D-01 to UT-D-17 of the tests document
 * (iteration3_tests_Panther).
 */
class DiceRollTest {

    /** How many times the tests of the dice roll them. */
    private static final int ROLLS = 2000;

    private Dice easyDice;
    private Dice mediumDice;
    private Dice hardDice;

    /**
     * Fixture: the dice of the three levels, each with a fixed seed, so every run gives the same rolls.
     */
    @BeforeEach
    void setUp() {
        easyDice = Dice.forLevel(Game.Level.EASY, new SplittableRandom(1));
        mediumDice = Dice.forLevel(Game.Level.MEDIUM, new SplittableRandom(2));
        hardDice = Dice.forLevel(Game.Level.HARD, new SplittableRandom(3));
    }

    /**
     * UT-D-01: a step of 1, the lowest value of the step die, is accepted (FR-21).
     */
    @Test
    void stepOneIsAccepted() {
        assertEquals(1, Dice.Roll.stepOnly(1).step());
    }

    /**
     * UT-D-02: a step of 6, the highest value of the step die, is accepted (FR-21).
     */
    @Test
    void stepSixIsAccepted() {
        assertEquals(6, Dice.Roll.stepOnly(6).step());
    }

    /**
     * UT-D-03: a step of 0 is refused (FR-21).
     */
    @Test
    void stepZeroIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(0, 2));
    }

    /**
     * UT-D-04: a step of 7 is refused (FR-21).
     */
    @Test
    void stepSevenIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(7, 2));
    }

    /**
     * UT-D-05: a negative Boost value is refused (FR-21).
     */
    @Test
    void negativeBoostIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Dice.Roll(3, -1));
    }

    /**
     * UT-D-06: an Easy roll has no second die (FR-20).
     */
    @Test
    void easyRollHasNoSecondDie() {
        assertFalse(Dice.Roll.stepOnly(5).hasMultiplier());
    }

    /**
     * UT-D-07: on Easy the number of steps is the step die (FR-22).
     */
    @Test
    void easyStepsAreTheStepDie() {
        assertEquals(5, Dice.Roll.stepOnly(5).trackSteps());
    }

    /**
     * UT-D-08: on Medium the steps are step x (Boost - 1): 4 x (3 - 1) = 8 (FR-22).
     */
    @Test
    void boostedStepsAreStepTimesBoostMinusOne() {
        assertEquals(8, new Dice.Roll(4, 3).trackSteps());
    }

    /**
     * UT-D-09: on Hard the steps are step x (UltraBoost - 1): 5 x (6 - 1) = 25 (FR-22).
     */
    @Test
    void ultraBoostedStepsAreStepTimesUltraBoostMinusOne() {
        assertEquals(25, new Dice.Roll(5, 6).trackSteps());
    }

    /**
     * UT-D-10: a Boost of 1 gives 0 steps, so no panther on the board moves (FR-22).
     */
    @Test
    void boostOfOneGivesZeroSteps() {
        assertEquals(0, new Dice.Roll(6, 1).trackSteps());
    }

    /**
     * UT-D-11: in the home lane only the step die counts (FR-23).
     */
    @Test
    void homeLaneUsesTheStepDieOnly() {
        assertEquals(4, new Dice.Roll(4, 3).homeLaneSteps());
    }

    /**
     * UT-D-12: a 6 on the step die is a six whatever the Boost shows (FR-24).
     */
    @Test
    void sixIsASixWhateverTheBoost() {
        assertTrue(new Dice.Roll(6, 1).isSix());
    }

    /**
     * UT-D-13: a 5 on the step die is not a six, even with the highest Boost (FR-24).
     */
    @Test
    void fiveIsNotASix() {
        assertFalse(new Dice.Roll(5, 3).isSix());
    }

    /**
     * UT-D-14: in 2,000 rolls the Easy dice never roll a second die (FR-20).
     */
    @Test
    void easyDiceNeverRollASecondDie() {
        int withSecondDie = 0;
        for (int i = 0; i < ROLLS; i++) {
            if (easyDice.roll().hasMultiplier()) {
                withSecondDie++;
            }
        }
        assertEquals(0, withSecondDie);
    }

    /**
     * UT-D-15: in 2,000 rolls of the Medium dice every Boost is from 1 to 3 (FR-21).
     */
    @Test
    void mediumBoostIsAlwaysOneToThree() {
        int outOfRange = 0;
        for (int i = 0; i < ROLLS; i++) {
            int boost = mediumDice.roll().multiplier();
            if (boost < 1 || boost > 3) {
                outOfRange++;
            }
        }
        assertEquals(0, outOfRange);
    }

    /**
     * UT-D-16: in 2,000 rolls of the Hard dice every UltraBoost is from 1 to 6 (FR-21).
     */
    @Test
    void hardUltraBoostIsAlwaysOneToSix() {
        int outOfRange = 0;
        for (int i = 0; i < ROLLS; i++) {
            int ultraBoost = hardDice.roll().multiplier();
            if (ultraBoost < 1 || ultraBoost > 6) {
                outOfRange++;
            }
        }
        assertEquals(0, outOfRange);
    }

    /**
     * UT-D-17 (timeout): 2,000 rolls of the Hard dice take less than one second, so the result of one roll is
     * ready long before the one second of NFR-12. The test fails if it runs longer.
     */
    @Test
    @Timeout(value = 1, unit = TimeUnit.SECONDS)
    void twoThousandRollsTakeLessThanOneSecond() {
        for (int i = 0; i < ROLLS; i++) {
            hardDice.roll();
        }
    }
}
