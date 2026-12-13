package controller;

/**
 * Template Method pattern (NFR-21): one scenario of the automated screen test ({@link ScreenTest}). Every scenario is
 * run with the same steps, in the same order, by the final template method {@link #run(ScreenTestRobot)}:
 * <ol>
 *     <li>{@link #setUp(ScreenTestRobot)}: bring the program to the screen where the scenario starts;</li>
 *     <li>{@link #act(ScreenTestRobot)}: do what a player or the admin would do: click, type, choose;</li>
 *     <li>{@link #check(ScreenTestRobot)}: compare what the screens and the model show with what is expected;</li>
 *     <li>a screenshot of the result is saved, whether the scenario passed or failed;</li>
 *     <li>{@link #tearDown(ScreenTestRobot)}: close what the scenario left open (a hook; by default every window
 *         except the main one).</li>
 * </ol>
 * A subclass writes only the three steps that differ; it cannot change their order, skip the screenshot or forget to
 * report a failure. A step that throws, or a wait that runs out of time, fails the scenario with that reason.
 */
public abstract class ScreenTestScenario {

    /**
     * The outcome of one scenario.
     *
     * @param name       the scenario's name
     * @param passed     {@code true} if every check passed
     * @param problem    what was expected and what was seen, or empty if it passed
     * @param screenshot file name of the screenshot, or empty if none could be taken
     */
    public record Result(String name, boolean passed, String problem, String screenshot) {
    }

    /**
     * The template method: runs the steps of the scenario in their fixed order.
     *
     * @param robot drives the real screens
     * @return whether the scenario passed, and why not
     */
    public final Result run(ScreenTestRobot robot) {
        String problem;
        try {
            setUp(robot);
            act(robot);
            problem = check(robot);
        } catch (ScreenTestRobot.TimeoutException e) {
            problem = e.getMessage();
        } catch (RuntimeException e) {
            problem = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        String screenshot = robot.screenshot(name());
        try {
            tearDown(robot);
        } catch (RuntimeException e) {
            problem = problem == null ? "Could not clean up: " + e.getMessage() : problem;
        }
        return new Result(name(), problem == null, problem == null ? "" : problem, screenshot);
    }

    /**
     * @return a short name of the scenario, also used for its screenshot file
     */
    public abstract String name();

    /**
     * Brings the program to the screen where the scenario starts.
     *
     * @param robot drives the real screens
     */
    protected abstract void setUp(ScreenTestRobot robot);

    /**
     * Does what the player or the admin would do.
     *
     * @param robot drives the real screens
     */
    protected abstract void act(ScreenTestRobot robot);

    /**
     * Compares the result with what is expected.
     *
     * @param robot drives the real screens
     * @return {@code null} if everything is as expected, otherwise what was expected and what was seen
     */
    protected abstract String check(ScreenTestRobot robot);

    /**
     * Hook: closes what the scenario left open. By default every window except the main one is closed.
     *
     * @param robot drives the real screens
     */
    protected void tearDown(ScreenTestRobot robot) {
        robot.closeExtraWindows();
    }
}
