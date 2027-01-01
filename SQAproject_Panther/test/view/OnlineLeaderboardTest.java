package view;

import model.Achievements;
import model.PlayerAccounts;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the online leaderboard on the Achievements page: the arrow beside the local title opens it, it asks the
 * server for the chosen list, marks the logged-in player, turns long lists in pages, and tells a guest to log in for
 * the friends.
 */
class OnlineLeaderboardTest {

    private final List<PlayerAccounts.Board> asked = new ArrayList<>();
    private final List<PlayerAccounts.Period> periods = new ArrayList<>();
    /** For every question to the server, whether the additional game modes were asked for. */
    private final List<Boolean> modes = new ArrayList<>();

    private OnlineBoardCard.Source source(String player, int players) {
        return new OnlineBoardCard.Source() {
            @Override
            public void load(PlayerAccounts.Board board, PlayerAccounts.Period period, boolean additional,
                             BiConsumer<List<PlayerAccounts.Standing>, String> then) {
                asked.add(board);
                periods.add(period);
                modes.add(additional);
                if (period == PlayerAccounts.Period.WEEK) {
                    then.accept(null, "The Panther server cannot be reached.");
                    return;
                }
                List<PlayerAccounts.Standing> rows = new ArrayList<>();
                for (int i = 0; i < players; i++) {
                    rows.add(new PlayerAccounts.Standing(i == 2 ? "Islam" : "Player" + i, 0x3D9BFF, 9000 - i * 1000,
                            20 - i, 40));
                }
                then.accept(rows, null);
            }

            @Override
            public String playerName() {
                return player;
            }
        };
    }

    private static AchievementsPage page(OnlineBoardCard.Source source) {
        List<Achievements.Standing> local = List.of(new Achievements.Standing("Islam", 2, 3));
        return new AchievementsPage(local, local, Map.of(), source, () -> { });
    }

    /**
     * The arrow after the local title opens the online leaderboard of everybody for all time; the logged-in player
     * is marked; five players are on a page; the date list has This week, This month, This year and All time, and
     * picking one asks the server again (This week shows why there are no rows); the arrow before the online title
     * leads back.
     */
    @Test
    void arrowOpensTheOnlineLeaderboard() {
        AchievementsPage page = page(source("islam", 7));
        boolean closedAtFirst = page.onlineBoard() == null;
        ComponentFinder.named(page, "boardToOnline").doClick();
        OnlineBoardCard board = page.onlineBoard();
        List<String> first = board.shownNames();
        ComponentFinder.find(board, AbstractButton.class).stream()
                .filter(b -> Assets.Texts.get("file.nextPage").equals(b.getAccessibleContext().getAccessibleName()))
                .findFirst().orElseThrow().doClick();
        List<String> second = board.shownNames();
        board.choose(PlayerAccounts.Period.MONTH);
        String dateKey = ((AbstractButton) ComponentFinder.named(page, "boardDate")).getText();
        List<String> month = board.shownNames();
        board.choose(PlayerAccounts.Period.WEEK);
        String problem = board.noteText();
        List<String> none = board.shownNames();
        boolean backIsOn = ComponentFinder.named(page, "boardToLocal").isEnabled();
        boolean aheadIsOff = !ComponentFinder.named(page, "boardAfterOnline").isEnabled();
        assertAll(
                () -> assertTrue(closedAtFirst, "the server is not asked before the arrow is pressed"),
                () -> assertEquals(List.of("Player0", "Player1", "Islam (you)", "Player3", "Player4"), first),
                () -> assertEquals(List.of("Player5", "Player6"), second),
                () -> assertEquals("The Panther server cannot be reached.", problem),
                () -> assertTrue(none.isEmpty()),
                () -> assertTrue(backIsOn),
                () -> assertTrue(aheadIsOff),
                () -> assertEquals(Assets.Texts.get("leaderboard.period.MONTH"), dateKey),
                () -> assertEquals(5, month.size()),
                () -> assertEquals(PlayerAccounts.Period.WEEK, board.period()),
                () -> assertEquals(List.of(PlayerAccounts.Board.EVERYBODY, PlayerAccounts.Board.EVERYBODY,
                        PlayerAccounts.Board.EVERYBODY), asked),
                () -> assertEquals(List.of(PlayerAccounts.Period.ALL, PlayerAccounts.Period.MONTH,
                        PlayerAccounts.Period.WEEK), periods));
    }

    /**
     * A guest sees everybody, and is told to log in for the friends without the server being asked; a page without
     * an online leaderboard has no arrows.
     */
    @Test
    void aGuestAndAPageWithoutTheOnlineLeaderboard() {
        AchievementsPage page = page(source(null, 2));
        page.showBoard(true);
        ComponentFinder.named(page, "board FRIENDS").doClick();
        String words = page.onlineBoard().noteText();
        AchievementsPage plain = page(null);
        long arrows = ComponentFinder.find(plain, AbstractButton.class).stream()
                .filter(b -> b.getName() != null && b.getName().startsWith("board")).count();
        plain.showBoard(true);
        assertAll(
                () -> assertEquals(Assets.Texts.get("leaderboard.online.logIn"), words),
                () -> assertEquals(List.of(PlayerAccounts.Board.EVERYBODY), asked, "the friends were not asked for"),
                () -> assertEquals(0, arrows),
                () -> assertNull(plain.onlineBoard()));
    }
}
