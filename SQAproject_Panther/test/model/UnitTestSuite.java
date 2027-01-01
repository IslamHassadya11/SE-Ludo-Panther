package model;

import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;
import org.junit.platform.suite.api.SuiteDisplayName;

/**
 * The four unit test classes of iteration 3 in one suite (JUnit practice lesson: aggregating tests in suites).
 * Running this class runs all of their tests: right click on it in IntelliJ IDEA and Run. The class stays empty; it
 * only holds the annotations.
 */
@Suite
@SuiteDisplayName("Iteration 3 unit tests")
@SelectClasses({MoveRulesTest.class, DiceRollTest.class, BoardLevelsTest.class, TurnRulesTest.class})
class UnitTestSuite {
}
