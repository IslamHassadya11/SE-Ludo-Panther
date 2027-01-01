package model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The system report for the admin: how the game is used. It is worked out from the log of matches, the log of answers
 * and the question bank for a period of time, and it knows no player names. This class only counts; the screen shows
 * the numbers.
 */
public final class SystemReport {

    /** The time a report covers. */
    public enum Period {
        /** The last thirty days, today included. */
        LAST_30_DAYS,
        /** The semester of today. */
        SEMESTER,
        /** Every match of the log. */
        ALL;

        /**
         * @param today the day the report is made
         * @return the first day of the period
         */
        public LocalDate start(LocalDate today) {
            return switch (this) {
                case LAST_30_DAYS -> today.minusDays(29);
                case SEMESTER -> LecturerReport.Period.SEMESTER.start(today);
                case ALL -> LocalDate.MIN;
            };
        }
    }

    /** The rows of the report: the classic game at each level, then the other ways to play. */
    public enum Kind {
        EASY, MEDIUM, HARD, TEAMS, ELIMINATION, COMPUTER;

        /**
         * @param entry a match
         * @return its row: its level for a classic match, otherwise how it was played
         */
        public static Kind of(GameLog.Entry entry) {
            return switch (entry.mode()) {
                case TEAMS -> TEAMS;
                case ELIMINATION -> ELIMINATION;
                case COMPUTER -> COMPUTER;
                case CLASSIC -> valueOf(entry.level().name());
            };
        }
    }

    /**
     * The matches of one row.
     *
     * @param games    how many matches
     * @param finished how many of them were played to the end
     * @param seconds  how long all of them lasted together
     */
    public record Row(int games, int finished, long seconds) {

        /**
         * @return how many matches were left early
         */
        public int leftEarly() {
            return games - finished;
        }

        /**
         * @return how long a match lasted on average, in seconds; 0 without matches
         */
        public long averageSeconds() {
            return games == 0 ? 0 : Math.round((double) seconds / games);
        }

        Row plus(GameLog.Entry entry) {
            return new Row(games + 1, finished + (entry.finished() ? 1 : 0), seconds + entry.seconds());
        }
    }

    /** How many weeks the games-every-week numbers cover. */
    public static final int WEEKS = 8;

    private final List<GameLog.Entry> games;
    private final List<GameLog.Entry> allGames;
    private final LecturerReport answers;
    private final int bankSize;
    private final Period period;
    private final LocalDate today;

    /**
     * @param gameLog   every match of the game log
     * @param answerLog every answer of the answer log
     * @param bank      the questions of the question bank
     * @param period    the time the report covers
     * @param today     the day the report is made
     */
    public SystemReport(Collection<GameLog.Entry> gameLog, Collection<AnswerLog.Entry> answerLog,
                        Collection<Question> bank, Period period, LocalDate today) {
        this.allGames = List.copyOf(gameLog);
        this.period = period;
        this.today = today;
        LocalDate start = period.start(today);
        this.games = allGames.stream().filter(g -> !g.day().isBefore(start) && !g.day().isAfter(today)).toList();
        // The answers of the same days, counted the way the lecturer report counts them.
        List<AnswerLog.Entry> inPeriod = answerLog.stream()
                .filter(a -> !a.day().isBefore(start) && !a.day().isAfter(today)).toList();
        this.answers = new LecturerReport(inPeriod, bank, LecturerReport.Period.ALL, today);
        this.bankSize = bank.size();
    }

    /**
     * @return the time this report covers
     */
    public Period period() {
        return period;
    }

    /**
     * @return all the matches of the period as one row
     */
    public Row total() {
        Row row = new Row(0, 0, 0);
        for (GameLog.Entry game : games) {
            row = row.plus(game);
        }
        return row;
    }

    /**
     * @return how many different people played in the period
     */
    public int players() {
        Set<String> keys = new HashSet<>();
        games.forEach(game -> keys.addAll(game.players()));
        return keys.size();
    }

    /**
     * @return how many matches of the period were online matches
     */
    public int onlineGames() {
        return (int) games.stream().filter(GameLog.Entry::online).count();
    }

    /**
     * @return the answers of the period and how many were right
     */
    public LecturerReport.Count answers() {
        return answers.total();
    }

    /**
     * @return the answers of the period at each level of difficulty
     */
    public Map<Game.Level, LecturerReport.Count> answersByLevel() {
        return answers.byLevel(null);
    }

    /**
     * @return the matches of every row, also of a row without matches
     */
    public Map<Kind, Row> byKind() {
        Map<Kind, Row> rows = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            rows.put(kind, new Row(0, 0, 0));
        }
        games.forEach(game -> rows.put(Kind.of(game), rows.get(Kind.of(game)).plus(game)));
        return rows;
    }

    /**
     * @return the row that is played most in the period, or empty without matches
     */
    public Optional<Kind> playedMost() {
        return byKind().entrySet().stream().filter(e -> e.getValue().games() > 0)
                .max(Map.Entry.<Kind, Row>comparingByValue((a, b) -> Integer.compare(a.games(), b.games()))
                        .thenComparing(e -> -e.getKey().ordinal())).map(Map.Entry::getKey);
    }

    /**
     * @return the row whose matches are left early most often, by the share of its matches; empty if no match was
     *         left early
     */
    public Optional<Kind> leftEarlyMost() {
        Kind most = null;
        double share = 0;
        for (Map.Entry<Kind, Row> row : byKind().entrySet()) {
            double of = row.getValue().games() == 0 ? 0 : (double) row.getValue().leftEarly() / row.getValue().games();
            if (of > share) {
                share = of;
                most = row.getKey();
            }
        }
        return Optional.ofNullable(most);
    }

    /**
     * The matches of the last weeks, the oldest week first and the week of today last.
     *
     * @return how many matches ended in each of the last {@link #WEEKS} weeks
     */
    public List<Integer> gamesByWeek() {
        List<Integer> weeks = new ArrayList<>();
        for (int i = 0; i < WEEKS; i++) {
            weeks.add(0);
        }
        for (GameLog.Entry game : allGames) {
            if (game.day().isAfter(today)) {
                continue;
            }
            long ago = ChronoUnit.DAYS.between(game.day(), today) / 7;
            if (ago < WEEKS) {
                int index = (int) (WEEKS - 1 - ago);
                weeks.set(index, weeks.get(index) + 1);
            }
        }
        return weeks;
    }

    /**
     * @return how many matches of the period ended on each day of the week
     */
    public Map<DayOfWeek, Integer> gamesByDay() {
        Map<DayOfWeek, Integer> days = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            days.put(day, 0);
        }
        games.forEach(game -> days.merge(game.day().getDayOfWeek(), 1, Integer::sum));
        return days;
    }

    /**
     * @return the day of the week with the most matches in the period, or empty without matches
     */
    public Optional<DayOfWeek> busiestDay() {
        return gamesByDay().entrySet().stream().filter(e -> e.getValue() > 0)
                .max(Map.Entry.<DayOfWeek, Integer>comparingByValue()
                        .thenComparing(e -> -e.getKey().getValue())).map(Map.Entry::getKey);
    }

    /**
     * @return how many questions the bank has
     */
    public int questionsInBank() {
        return bankSize;
    }

    /**
     * @return how many questions of the bank were not asked in the period
     */
    public int neverAsked() {
        return answers.neverAsked();
    }

    /**
     * @return the topic with the biggest share of wrong answers in the period, or empty without answers
     */
    public Optional<Question.Topic> hardestTopic() {
        return answers.total().answers() == 0 ? Optional.empty() : Optional.of(answers.hardestFirst().get(0));
    }
}
