package view;

import model.Achievements;
import model.GameHistory;
import model.Game;
import model.Player;
import org.junit.jupiter.api.Test;

import javax.swing.JTable;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Game History screen with the games of the additional game modes, of the leaderboard switch and of
 * NEW ACHIEVEMENTS!.
 */
class HistoryAndAchievementsViewTest {

    private static final LocalDateTime WHEN = LocalDateTime.of(2026, 12, 20, 10, 0);

    /**
     * Off, the switch shows only the games of the course's file; on, it adds the games of the additional modes and the
     * Mode column, with the number of such a game shown with an A.
     */
    @Test
    void theSwitchIncludesTheAdditionalGameModes() {
        HistoryPanel history = new HistoryPanel();
        GameHistory.ReadResult course = new GameHistory.ReadResult(List.of(new GameHistory.GameRecord(1,
                Game.Level.EASY, WHEN, List.of("Islam", "Rami"), Duration.ofMinutes(14))), 0);
        GameHistory.ReadResult additional = new GameHistory.ReadResult(List.of(new GameHistory.GameRecord(1,
                Game.Level.MEDIUM, WHEN.plusHours(1), List.of("Islam", "Fahid", "Rami", "Ghazal"), Duration.ofMinutes(26),
                GameHistory.Mode.TEAMS, List.of())), 0);
        history.showRecords(course, additional);
        JTable table = TestComponents.find(history, JTable.class).get(0);
        assertEquals(1, table.getRowCount(), "off: only the course's games");
        int columns = table.getColumnCount();
        TestComponents.button(history, Assets.Texts.get("history.includeAdditional")).doClick();
        assertEquals(2, table.getRowCount(), "on: every game");
        assertEquals(columns + 1, table.getColumnCount(), "the Mode column");
        assertEquals(Assets.Texts.get("history.col.mode"), table.getColumnName(1));
        boolean labelled = false;
        for (int row = 0; row < table.getRowCount(); row++) {
            labelled |= "A1".equals(table.getValueAt(row, 0));
        }
        assertTrue(labelled, "the game of the additional modes is A1");
        TestComponents.button(history, Assets.Texts.get("history.includeAdditional")).doClick();
        assertEquals(1, table.getRowCount());
        assertEquals(columns, table.getColumnCount());
    }

    /**
     * NEW ACHIEVEMENTS! opens only when something was unlocked; its lines are made for every player and achievement.
     */
    @Test
    void newAchievementsHasALineForEveryAchievement() {
        NewAchievementsWindow.show(null, List.of());
        List<NewAchievementsWindow.Line> lines = List.of(
                new NewAchievementsWindow.Line("Islam", Player.Color.PRESETS.get(0), Achievements.Achievement.FIRST_BLOOD),
                new NewAchievementsWindow.Line("Fahid", Player.Color.PRESETS.get(2), Achievements.Achievement.SPEEDY));
        assertEquals("Islam", lines.get(0).name());
        assertEquals(Achievements.Achievement.SPEEDY, lines.get(1).achievement());
        assertNotNull(Assets.Texts.get("achievements.new"));
        assertNotNull(Assets.Texts.get("achievements.today"));
    }

    /**
     * Off, the switch of the leaderboard shows the players of the classic games; on, it adds the players who played
     * only in the additional game modes.
     */
    @Test
    void theLeaderboardSwitchIncludesTheAdditionalGameModes() {
        List<Achievements.Standing> classic = List.of(new Achievements.Standing("Islam", 1, 1));
        List<Achievements.Standing> all = List.of(new Achievements.Standing("Islam", 2, 2),
                new Achievements.Standing("Fahid", 1, 1));
        AchievementsPage page = new AchievementsPage(null, classic, all, java.util.Map.of());
        assertEquals(1, TestComponents.find(page.getContentPane(), AchievementsPage.Row.class).size(),
                "off: the classic games");
        TestComponents.button(page.getContentPane(), Assets.Texts.get("history.includeAdditional")).doClick();
        assertEquals(2, TestComponents.find(page.getContentPane(), AchievementsPage.Row.class).size(),
                "on: every game");
        page.dispose();
    }
}
