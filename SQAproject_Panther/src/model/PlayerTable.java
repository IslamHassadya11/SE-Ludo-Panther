package model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The player reports of the admin: for each person in the game history, how many games they played, how often they
 * ended in each place, and when they played last. It is worked out from the finished games of this computer;
 * computer players are left out. This class only counts; the export center writes the rows to a file.
 */
public final class PlayerTable {

    /**
     * What the games of one player add up to.
     *
     * @param name       the name of the player, as it was written in their first game
     * @param games      how many games the player finished
     * @param places     how often the player ended 1st, 2nd, 3rd and 4th, in this order
     * @param lastPlayed when the last of these games ended
     */
    public record Row(String name, int games, List<Integer> places, LocalDateTime lastPlayed) {

        /**
         * Makes the list of places unmodifiable.
         */
        public Row {
            places = List.copyOf(places);
        }

        /**
         * @return how many games the player won
         */
        public int wins() {
            return places.get(0);
        }

        /**
         * @return the share of games the player won, in percent, rounded
         */
        public int percentWon() {
            return games == 0 ? 0 : (int) Math.round(wins() * 100.0 / games);
        }
    }

    /** How many places a game has at most. */
    public static final int PLACES = 4;

    /**
     * Only a static helper; no objects of this class are created.
     */
    private PlayerTable() {
    }

    /**
     * @param games finished games
     * @return one row for each person who played in them, the player with the most wins first; players with the
     *         same wins stand by their games, then by their names
     */
    public static List<Row> of(Collection<GameHistory.GameRecord> games) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, LocalDateTime> last = new LinkedHashMap<>();
        for (GameHistory.GameRecord game : games) {
            for (int i = 0; i < game.placeNames().size(); i++) {
                String name = game.placeNames().get(i).strip();
                if (name.isEmpty() || game.computers().contains(game.placeNames().get(i))) {
                    continue;
                }
                // Two spellings that differ only in capital letters are one player.
                String key = name.toLowerCase(Locale.ROOT);
                names.putIfAbsent(key, name);
                int[] count = counts.computeIfAbsent(key, k -> new int[PLACES + 1]);
                count[0]++;
                count[Math.min(PLACES, game.placeOf(i))]++;
                last.merge(key, game.finishedAt(), (old, now) -> now.isAfter(old) ? now : old);
            }
        }
        List<Row> rows = new ArrayList<>();
        counts.forEach((key, count) -> rows.add(new Row(names.get(key), count[0],
                List.of(count[1], count[2], count[3], count[4]), last.get(key))));
        rows.sort(Comparator.comparingInt(Row::wins).reversed()
                .thenComparing(Comparator.comparingInt(Row::games).reversed())
                .thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        return rows;
    }
}
