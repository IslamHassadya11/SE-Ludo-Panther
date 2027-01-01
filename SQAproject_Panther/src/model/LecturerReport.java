package model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The report for the lecturer: what the players get wrong most, by topic and by question, and how the whole class
 * does. It is worked out from the answer log and the question bank for a period of time, and it knows no player
 * names. This class only counts; the screen shows the numbers.
 */
public final class LecturerReport {

    /** The time a report covers. */
    public enum Period {
        /** The semester of today: it starts on 1 October, 1 March or 1 July. */
        SEMESTER,
        /** The month of today. */
        MONTH,
        /** Every answer of the log. */
        ALL;

        /**
         * @param today the day the report is made
         * @return the first day of the period, or the earliest day there is for {@link #ALL}
         */
        public LocalDate start(LocalDate today) {
            return switch (this) {
                case MONTH -> today.withDayOfMonth(1);
                case ALL -> LocalDate.MIN;
                case SEMESTER -> {
                    int month = today.getMonthValue();
                    yield month >= 10 ? LocalDate.of(today.getYear(), 10, 1)
                            : month >= 7 ? LocalDate.of(today.getYear(), 7, 1)
                            : month >= 3 ? LocalDate.of(today.getYear(), 3, 1)
                            : LocalDate.of(today.getYear() - 1, 10, 1);
                }
            };
        }
    }

    /**
     * How many answers were given and how many of them were right.
     *
     * @param answers how many answers
     * @param right   how many of them were right
     */
    public record Count(int answers, int right) {

        /**
         * @return the share of right answers in whole percent; 0 if nothing was answered
         */
        public int percentRight() {
            return answers == 0 ? 0 : (int) Math.round(100.0 * right / answers);
        }

        /**
         * @return the share of wrong answers in whole percent; 0 if nothing was answered
         */
        public int percentWrong() {
            return answers == 0 ? 0 : 100 - percentRight();
        }

        Count plus(boolean wasRight) {
            return new Count(answers + 1, right + (wasRight ? 1 : 0));
        }
    }

    /**
     * A question the players miss.
     *
     * @param question     the question
     * @param count        its answers in the period
     * @param mistake      the number of the wrong answer chosen most often, or -1 if nobody was wrong
     * @param mistakeTimes how often that wrong answer was chosen
     */
    public record Missed(Question question, Count count, int mistake, int mistakeTimes) {
    }

    /** How many weeks the week-by-week numbers of the whole class cover, and those of one topic. */
    public static final int CLASS_WEEKS = 8;
    public static final int TOPIC_WEEKS = 6;
    /** How many of the most missed questions of a topic the report names. */
    public static final int MOST_MISSED = 4;

    private final List<AnswerLog.Entry> entries;
    private final List<AnswerLog.Entry> all;
    private final Map<String, Question> questions = new HashMap<>();
    private final LocalDate today;
    private final Period period;

    /**
     * @param log      every answer of the answer log
     * @param bank     the questions of the question bank
     * @param period   the time the report covers
     * @param today    the day the report is made
     */
    public LecturerReport(Collection<AnswerLog.Entry> log, Collection<Question> bank, Period period, LocalDate today) {
        this.all = List.copyOf(log);
        this.period = period;
        this.today = today;
        LocalDate start = period.start(today);
        this.entries = all.stream().filter(e -> !e.day().isBefore(start) && !e.day().isAfter(today)).toList();
        bank.forEach(question -> questions.put(AnswerLog.fingerprint(question), question));
    }

    /**
     * @return the time this report covers
     */
    public Period period() {
        return period;
    }

    private static Count count(Collection<AnswerLog.Entry> answers) {
        int right = (int) answers.stream().filter(AnswerLog.Entry::right).count();
        return new Count(answers.size(), right);
    }

    /**
     * @return every answer of the period and how many were right
     */
    public Count total() {
        return count(entries);
    }

    /**
     * @return how many different players answered in the period
     */
    public int players() {
        Set<String> keys = new HashSet<>();
        entries.forEach(e -> keys.add(e.player()));
        return keys.size();
    }

    /**
     * @return how many questions of the bank were never asked, in all the time of the log
     */
    public int neverAsked() {
        Set<String> asked = new HashSet<>();
        all.forEach(e -> asked.add(e.question()));
        return (int) questions.keySet().stream().filter(key -> !asked.contains(key)).count();
    }

    /**
     * The topic whose share of right answers grew most from the first half of the answers of the period to the
     * second half. A topic needs answers in both halves.
     *
     * @return that topic, or empty if no topic got better
     */
    public Optional<Question.Topic> mostImproved() {
        Question.Topic best = null;
        int bestGain = 0;
        for (Question.Topic topic : Question.Topic.values()) {
            List<AnswerLog.Entry> of = entries.stream().filter(e -> e.topic() == topic).toList();
            if (of.size() < 2) {
                continue;
            }
            int gain = count(of.subList(of.size() / 2, of.size())).percentRight()
                    - count(of.subList(0, of.size() / 2)).percentRight();
            if (gain > bestGain) {
                bestGain = gain;
                best = topic;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * @return the day of the week with the most answers in the period, or empty if nothing was answered
     */
    public Optional<DayOfWeek> busiestDay() {
        Map<DayOfWeek, Integer> days = new EnumMap<>(DayOfWeek.class);
        entries.forEach(e -> days.merge(e.day().getDayOfWeek(), 1, Integer::sum));
        return days.entrySet().stream().max(Map.Entry.<DayOfWeek, Integer>comparingByValue()
                .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder()))).map(Map.Entry::getKey);
    }

    /**
     * @return the answers of every topic, also of a topic nobody was asked about
     */
    public Map<Question.Topic, Count> byTopic() {
        Map<Question.Topic, Count> topics = new EnumMap<>(Question.Topic.class);
        for (Question.Topic topic : Question.Topic.values()) {
            topics.put(topic, new Count(0, 0));
        }
        entries.forEach(e -> topics.merge(e.topic(), new Count(1, e.right() ? 1 : 0),
                (a, b) -> new Count(a.answers() + b.answers(), a.right() + b.right())));
        return topics;
    }

    /**
     * @return the topics with the hardest first: the biggest share of wrong answers; topics nobody was asked about
     *         come last
     */
    public List<Question.Topic> hardestFirst() {
        Map<Question.Topic, Count> topics = byTopic();
        List<Question.Topic> order = new ArrayList<>(topics.keySet());
        order.sort(Comparator.comparing((Question.Topic t) -> topics.get(t).answers() == 0)
                .thenComparing(t -> -topics.get(t).percentWrong())
                .thenComparing(t -> -topics.get(t).answers()).thenComparing(Enum::ordinal));
        return order;
    }

    /**
     * @return the topics by how often they were asked, the most asked first
     */
    public List<Question.Topic> mostAskedFirst() {
        Map<Question.Topic, Count> topics = byTopic();
        List<Question.Topic> order = new ArrayList<>(topics.keySet());
        order.sort(Comparator.comparing((Question.Topic t) -> -topics.get(t).answers()).thenComparing(Enum::ordinal));
        return order;
    }

    /**
     * The questions of a topic that were missed most in the period, the most missed first. Only questions that are
     * still in the bank and were answered wrong at least once are named.
     *
     * @param topic a topic
     * @return up to {@link #MOST_MISSED} questions
     */
    public List<Missed> mostMissed(Question.Topic topic) {
        Map<String, List<AnswerLog.Entry>> byQuestion = new HashMap<>();
        entries.stream().filter(e -> e.topic() == topic)
                .forEach(e -> byQuestion.computeIfAbsent(e.question(), k -> new ArrayList<>()).add(e));
        List<Missed> missed = new ArrayList<>();
        byQuestion.forEach((key, answers) -> {
            Question question = questions.get(key);
            Count count = count(answers);
            if (question == null || count.right() == count.answers()) {
                return;
            }
            int[] picks = new int[question.answers().size()];
            answers.stream().filter(e -> !e.right() && e.chosen() >= 0 && e.chosen() < picks.length)
                    .forEach(e -> picks[e.chosen()]++);
            int mistake = -1;
            for (int i = 0; i < picks.length; i++) {
                if (picks[i] > 0 && (mistake < 0 || picks[i] > picks[mistake])) {
                    mistake = i;
                }
            }
            missed.add(new Missed(question, count, mistake, mistake < 0 ? 0 : picks[mistake]));
        });
        missed.sort(Comparator.comparing((Missed m) -> -m.count().percentWrong())
                .thenComparing(m -> -m.count().answers()).thenComparing(m -> m.question().id()));
        return missed.size() > MOST_MISSED ? List.copyOf(missed.subList(0, MOST_MISSED)) : List.copyOf(missed);
    }

    /**
     * @param topic a topic, or {@code null} for every topic
     * @return the answers at each level of difficulty in the period
     */
    public Map<Game.Level, Count> byLevel(Question.Topic topic) {
        Map<Game.Level, Count> levels = new EnumMap<>(Game.Level.class);
        for (Game.Level level : Game.Level.values()) {
            levels.put(level, new Count(0, 0));
        }
        entries.stream().filter(e -> topic == null || e.topic() == topic)
                .forEach(e -> levels.put(e.level(), levels.get(e.level()).plus(e.right())));
        return levels;
    }

    /**
     * The answers of the last weeks, the oldest week first and the week of today last. A week is the seven days that
     * end with the same day of the week as today.
     *
     * @param topic a topic, or {@code null} for every topic
     * @param weeks how many weeks
     * @return the answers of each week
     */
    public List<Count> weekByWeek(Question.Topic topic, int weeks) {
        List<Count> counts = new ArrayList<>();
        for (int i = 0; i < weeks; i++) {
            counts.add(new Count(0, 0));
        }
        for (AnswerLog.Entry entry : all) {
            if (topic != null && entry.topic() != topic || entry.day().isAfter(today)) {
                continue;
            }
            long ago = ChronoUnit.DAYS.between(entry.day(), today) / 7;
            if (ago < weeks) {
                int index = (int) (weeks - 1 - ago);
                counts.set(index, counts.get(index).plus(entry.right()));
            }
        }
        return counts;
    }

    /**
     * How the players did: how many players got 0 to 25, 25 to 50, 50 to 75 and 75 to 100 percent of their answers
     * right in the period.
     *
     * @return the number of players in each of the four groups, the lowest group first
     */
    public int[] playersByShare() {
        Map<String, Count> byPlayer = new HashMap<>();
        entries.forEach(e -> byPlayer.put(e.player(), byPlayer.getOrDefault(e.player(), new Count(0, 0))
                .plus(e.right())));
        int[] groups = new int[4];
        for (Count count : byPlayer.values()) {
            groups[Math.min(3, count.percentRight() / 25)]++;
        }
        return groups;
    }
}
