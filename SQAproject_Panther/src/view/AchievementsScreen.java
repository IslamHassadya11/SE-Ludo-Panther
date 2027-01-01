package view;

import model.Achievements;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * The place of the achievements and the leaderboard among the screens of the game. Every time the page is opened it
 * is built again from the games as they are at that moment, so a game that just ended is already counted.
 */
public final class AchievementsScreen extends JPanel {

    /** What the screen asks of its controller. */
    public interface Listener {

        /** Back was pressed: the player leaves the page. */
        void achievementsClosed();
    }

    private Listener listener;

    /**
     * Builds the empty place; {@link #showBoards} fills it.
     */
    public AchievementsScreen() {
        super(new BorderLayout());
        setOpaque(false);
    }

    /**
     * @param listener who is told when the player leaves the page
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the achievements and the leaderboard.
     *
     * @param classic  the leaderboard of the classic games, best first
     * @param all      the leaderboard of every game, with the additional game modes, best first
     * @param unlocked the achievements of every player of the leaderboard and the day each was unlocked
     * @param names    asks the Panther server for the online leaderboard
     * @param player   the name of the logged-in player, or {@code null} for a guest
     */
    public void showBoards(List<Achievements.Standing> classic, List<Achievements.Standing> all,
                           Map<String, Map<Achievements.Achievement, LocalDate>> unlocked,
                           AchievementsPage.OnlineBoards names, String player) {
        removeAll();
        add(AchievementsPage.of(classic, all, unlocked, names, player, () -> {
            if (listener != null) {
                listener.achievementsClosed();
            }
        }), BorderLayout.CENTER);
        revalidate();
        repaint();
    }
}
