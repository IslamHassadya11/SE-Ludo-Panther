package model;

import java.util.Deque;
import java.util.Objects;

/**
 * Decorator pattern (NFR-21): the dice of a test game in the admin's test mode (NFR-30). It wraps the dice of the
 * level, {@link Dice.Plain} on Easy or {@link Dice.Boosted} on Medium and Hard, or the dice of the extra-roll
 * surprise, and offers the same {@link Dice} interface, so the game rolls it like any other dice.
 * <ul>
 *     <li>If the admin chose the next roll on the test panel (both dice of the level), that roll comes first.</li>
 *     <li>Otherwise the wrapped dice roll as usual.</li>
 * </ul>
 * The wrapped dice are not changed, and the rules of the game do not know the test mode: only a test game is created
 * with this decorator ({@link Game#testGame}), so a normal game can never get a chosen roll.
 */
public final class TestDice implements Dice {

    private final Dice dice;
    private final Deque<Dice.Roll> chosenRolls;

    /**
     * @param dice        the dice to wrap
     * @param chosenRolls the rolls the admin chose, in order; shared by the normal dice and the extra-roll dice of the
     *                    test game, so the next chosen roll is used by whichever of them rolls next
     */
    public TestDice(Dice dice, Deque<Dice.Roll> chosenRolls) {
        this.dice = Objects.requireNonNull(dice);
        this.chosenRolls = Objects.requireNonNull(chosenRolls);
    }

    /**
     * @return the next roll the admin chose, or else a roll of the wrapped dice
     */
    @Override
    public Roll roll() {
        Roll chosen = chosenRolls.poll();
        return chosen != null ? chosen : dice.roll();
    }
}
