package model;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * The achievements of the players (F24). Unlike the awards of one game, achievements are kept between games and stay
 * with the player, by the name the player plays with. They are checked when a finished game is saved to the game
 * history, so only finished games count: not quit games and not the admin's test games.
 * <p>The leaderboard is built from the game history that is already saved: the wins, the games and the win rate of
 * every name in it.</p>
 */
public final class Achievements {

    /** Name of the file of the achievements in the data folder. */
    public static final String FILE_NAME = "achievements.properties";
    /** The right answers in one game for Professor. */
    public static final int PROFESSOR_ANSWERS = 10;
    /** A win in less playing time than this is Speedy. */
    public static final Duration SPEEDY_TIME = Duration.ofMinutes(15);

    /**
     * The achievements, in the order of the page.
     */
    public enum Achievement {
        /** Eat a panther for the first time. */
        FIRST_BLOOD,
        /** 10 right answers in one game. */
        PROFESSOR,
        /** Win without being eaten. */
        UNTOUCHABLE,
        /** Win in under 15 minutes. */
        SPEEDY,
        /** A right answer in all 8 topics. */
        ALL_TOPICS,
        /** Win a Hard game. */
        HARD_CORE
    }

    /**
     * One row of the leaderboard.
     *
     * @param name  the player
     * @param wins  the games the player won
     * @param games the games the player finished
     */
    public record Standing(String name, int wins, int games) {

        /**
         * @return the share of the games that were won, 0 to 1
         */
        public double winRate() {
            return games == 0 ? 0 : (double) wins / games;
        }
    }

    private final Path file;

    /**
     * @param directory the data folder
     */
    public Achievements(Path directory) {
        this.file = directory.resolve(FILE_NAME);
    }

    /**
     * Checks the players of a finished game and keeps every achievement one of them unlocked for the first time.
     *
     * @param game a game that was played to the end
     * @param day  the day it ended
     * @return the achievements unlocked now, by player name
     */
    public Map<String, Set<Achievement>> record(Game game, LocalDate day) {
        Map<String, Set<Achievement>> unlocked = new HashMap<>();
        if (!game.isOver() || game.wasQuitEarly() || game.isTestGame()) {
            return unlocked;
        }
        Properties p = read();
        GameStats stats = game.stats();
        Player winner = game.winner().orElse(null);
        for (Player player : game.players()) {
            Set<Achievement> now = EnumSet.noneOf(Achievement.class);
            boolean won = player == winner;
            if (stats.captures(player) > 0) {
                now.add(Achievement.FIRST_BLOOD);
            }
            if (stats.questionsRight(player) >= PROFESSOR_ANSWERS) {
                now.add(Achievement.PROFESSOR);
            }
            if (won && stats.timesCaptured(player) == 0) {
                now.add(Achievement.UNTOUCHABLE);
            }
            if (won && game.elapsed().compareTo(SPEEDY_TIME) < 0) {
                now.add(Achievement.SPEEDY);
            }
            if (won && game.level() == Game.Level.HARD) {
                now.add(Achievement.HARD_CORE);
            }
            // The topics answered right, over all the player's games.
            String key = key(player.name());
            Set<Question.Topic> topics = topics(p.getProperty(key + ".topics", ""));
            for (Game.Answer answer : stats.answers()) {
                if (answer.player() == player && answer.wasCorrect() && answer.question().topic() != null) {
                    topics.add(answer.question().topic());
                }
            }
            p.setProperty(key + ".topics", String.join(",", topics.stream().map(Enum::name).sorted().toList()));
            if (topics.size() == Question.Topic.values().length) {
                now.add(Achievement.ALL_TOPICS);
            }
            for (Achievement achievement : now) {
                String property = key + "." + achievement.name();
                if (!p.containsKey(property)) {
                    p.setProperty(property, day.toString());
                    unlocked.computeIfAbsent(player.name(), n -> EnumSet.noneOf(Achievement.class)).add(achievement);
                }
            }
        }
        FileProtection.writeProperties(file, p, "Panther Ludo achievements: player.achievement=day it was unlocked");
        return unlocked;
    }

    /**
     * @param name a player
     * @return the achievements of the player and the day each was unlocked
     */
    public Map<Achievement, LocalDate> of(String name) {
        Properties p = read();
        Map<Achievement, LocalDate> unlocked = new EnumMap<>(Achievement.class);
        String key = key(name);
        for (Achievement achievement : Achievement.values()) {
            String day = p.getProperty(key + "." + achievement.name());
            if (day != null) {
                try {
                    unlocked.put(achievement, LocalDate.parse(day.strip()));
                } catch (DateTimeParseException e) {
                    // A day that cannot be read is left out.
                }
            }
        }
        return unlocked;
    }

    /**
     * Builds the leaderboard from the game history: most wins first, then the higher win rate, then by name.
     *
     * @param games the finished games of the history
     * @return one row per player
     */
    public static List<Standing> leaderboard(List<GameHistory.GameRecord> games) {
        Map<String, int[]> counts = new HashMap<>();
        for (GameHistory.GameRecord game : games) {
            for (int i = 0; i < game.placeNames().size(); i++) {
                int[] count = counts.computeIfAbsent(game.placeNames().get(i), n -> new int[2]);
                count[1]++;
                if (i == 0) {
                    count[0]++;
                }
            }
        }
        List<Standing> rows = new ArrayList<>();
        counts.forEach((name, count) -> rows.add(new Standing(name, count[0], count[1])));
        rows.sort(Comparator.comparingInt(Standing::wins).reversed()
                .thenComparing(Comparator.comparingDouble(Standing::winRate).reversed())
                .thenComparing(Standing::name));
        return rows;
    }

    /**
     * @return the saved achievements, or none if the file is missing or cannot be read
     */
    private Properties read() {
        if (!Files.isRegularFile(file)) {
            return new Properties();
        }
        try {
            return FileProtection.readProperties(file);
        } catch (RuntimeException e) {
            return new Properties();
        }
    }

    /**
     * @return the key of a player in the file: the name without spaces at the ends, in small letters
     */
    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the topics written as a list of names
     */
    private static Set<Question.Topic> topics(String text) {
        Set<Question.Topic> topics = EnumSet.noneOf(Question.Topic.class);
        for (String part : text.split(",")) {
            try {
                if (!part.isBlank()) {
                    topics.add(Question.Topic.valueOf(part.strip()));
                }
            } catch (IllegalArgumentException e) {
                // An unknown topic is left out.
            }
        }
        return topics;
    }
}
