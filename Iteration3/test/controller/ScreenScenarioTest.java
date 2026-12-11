package controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Template Method pattern (NFR-21) of the automated screen test: every scenario runs its steps in the same
 * fixed order, a failing or crashing step fails the scenario with its reason, and the clean-up always runs.
 */
class ScreenScenarioTest {

    @TempDir
    Path dir;

    /**
     * A scenario that records its steps; it can be told to fail its check or to crash in a step.
     */
    private static final class Recorder extends ScreenScenario {

        final List<String> steps = new ArrayList<>();
        private final String failCheck;
        private final String crashIn;

        Recorder(String failCheck, String crashIn) {
            this.failCheck = failCheck;
            this.crashIn = crashIn;
        }

        @Override
        public String name() {
            return "recorder";
        }

        @Override
        protected void setUp(ScreenRobot robot) {
            step("setUp");
        }

        @Override
        protected void act(ScreenRobot robot) {
            step("act");
        }

        @Override
        protected String check(ScreenRobot robot) {
            step("check");
            return failCheck;
        }

        @Override
        protected void tearDown(ScreenRobot robot) {
            steps.add("tearDown");
        }

        private void step(String name) {
            steps.add(name);
            if (name.equals(crashIn)) {
                throw new IllegalStateException("crash in " + name);
            }
        }
    }

    /**
     * A passing scenario runs set-up, act, check and clean-up, in that order.
     */
    @Test
    void stepsRunInTheirOrder() {
        Recorder scenario = new Recorder(null, null);
        ScreenScenario.Result result = scenario.run(new ScreenRobot(dir, "en"));
        assertTrue(result.passed());
        assertEquals("", result.problem());
        assertEquals("recorder", result.name());
        assertEquals(List.of("setUp", "act", "check", "tearDown"), scenario.steps);
    }

    /**
     * A failing check fails the scenario with what was expected.
     */
    @Test
    void failingCheckFailsTheScenario() {
        Recorder scenario = new Recorder("expected 1 new row, found 0", null);
        ScreenScenario.Result result = scenario.run(new ScreenRobot(dir, "en"));
        assertFalse(result.passed());
        assertEquals("expected 1 new row, found 0", result.problem());
    }

    /**
     * A crash in a step fails the scenario with the reason; the later steps are skipped but the clean-up runs.
     */
    @Test
    void crashFailsTheScenarioAndCleansUp() {
        Recorder scenario = new Recorder(null, "act");
        ScreenScenario.Result result = scenario.run(new ScreenRobot(dir, "en"));
        assertFalse(result.passed());
        assertTrue(result.problem().contains("crash in act"));
        assertEquals(List.of("setUp", "act", "tearDown"), scenario.steps);
    }

    /**
     * A wait that runs out of time says what it waited for.
     */
    @Test
    void timeoutSaysWhatWasAwaited() {
        ScreenRobot.TimeoutException e = new ScreenRobot.TimeoutException("the game screen");
        assertTrue(e.getMessage().contains("the game screen"));
    }

    /**
     * The robot compares button words without the invisible direction marks and letter case.
     */
    @Test
    void wordsAreComparedWithoutDirectionMarks() {
        assertEquals("start game", ScreenRobot.normalize("‏  Start Game "));
    }
}
