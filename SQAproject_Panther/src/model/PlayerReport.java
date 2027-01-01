package model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the games of one player add up to: the numbers of the profile page and of My report. It is worked out from the
 * games the Panther server keeps for the player, for all levels or for one level.
 */
public final class PlayerReport {

    /**
     * A part of a whole, such as 9 games won of 22.
     *
     * @param part  the part
     * @param whole the whole
     */
    public record Share(int part, int whole) {

        /**
         * @return the part as a share of the whole, 0 to 1; 0 while the whole is empty
         */
        public double share() {
            return whole == 0 ? 0 : (double) part / whole;
        }

        /**
         * @return the share in whole percent
         */
        public int percent() {
            return (int) Math.round(share() * 100);
        }
    }

    private final List<PlayedGame> games;

    /**
     * @param games the games of the player, oldest first
     * @param level the level to look at, or {@code null} for every level
     */
    public PlayerReport(List<PlayedGame> games, Game.Level level) {
        this.games = games.stream().filter(game -> level == null || game.level() == level).toList();
    }

    /**
     * @return the games this report looks at, oldest first
     */
    public List<PlayedGame> games() {
        return games;
    }

    /**
     * @return how many of the games were won
     */
    public Share won() {
        return new Share((int) games.stream().filter(PlayedGame::won).count(), games.size());
    }

    /**
     * @return how many of the answered questions were answered right
     */
    public Share right() {
        int right = games.stream().mapToInt(PlayedGame::rightAnswers).sum();
        return new Share(right, right + games.stream().mapToInt(PlayedGame::wrongAnswers).sum());
    }

    /**
     * @param topic a course topic
     * @return how many of the questions of that topic were answered right
     */
    public Share topic(Question.Topic topic) {
        int i = topic.ordinal();
        int right = games.stream().mapToInt(game -> game.right().get(i)).sum();
        return new Share(right, right + games.stream().mapToInt(game -> game.wrong().get(i)).sum());
    }

    /**
     * @return the topics the player was asked about, the best answered first; topics with the same share keep the
     *         order of the course
     */
    public List<Question.Topic> topicsBestFirst() {
        List<Question.Topic> asked = new ArrayList<>();
        for (Question.Topic topic : Question.Topic.values()) {
            if (topic(topic).whole() > 0) {
                asked.add(topic);
            }
        }
        asked.sort(Comparator.comparingDouble((Question.Topic topic) -> topic(topic).share()).reversed());
        return asked;
    }

    /**
     * @return the topic answered best, if any question was answered
     */
    public Optional<Question.Topic> strongest() {
        return topicsBestFirst().stream().findFirst();
    }

    /**
     * @return the topic answered worst, if questions of two topics or more were answered
     */
    public Optional<Question.Topic> weakest() {
        List<Question.Topic> topics = topicsBestFirst();
        return topics.size() < 2 ? Optional.empty() : Optional.of(topics.get(topics.size() - 1));
    }

    /**
     * @param most how many games at most
     * @return the last games, oldest first
     */
    public List<PlayedGame> last(int most) {
        return games.subList(Math.max(0, games.size() - most), games.size());
    }

    /**
     * @param most how many games at most
     * @return the number of the first of the last games among all the games of this report, counted from 1
     */
    public int numberOfFirstOfLast(int most) {
        return Math.max(0, games.size() - most) + 1;
    }

    /**
     * @return how often the player came 1st, 2nd, 3rd and 4th
     */
    public List<Integer> places() {
        int[] counts = new int[4];
        for (PlayedGame game : games) {
            counts[game.place() - 1]++;
        }
        return List.of(counts[0], counts[1], counts[2], counts[3]);
    }

    /**
     * @param mode a way to play
     * @return how many of the games played that way were won
     */
    public Share mode(PlayedGame.Mode mode) {
        List<PlayedGame> played = games.stream().filter(game -> game.mode() == mode).toList();
        return new Share((int) played.stream().filter(PlayedGame::won).count(), played.size());
    }

    /**
     * @return the way most games were played, with the level most of those games had, if a game was played
     */
    public Optional<Map.Entry<PlayedGame.Mode, Game.Level>> favorite() {
        Optional<PlayedGame.Mode> mode = most(PlayedGame.Mode.class, games, PlayedGame::mode);
        if (mode.isEmpty()) {
            return Optional.empty();
        }
        List<PlayedGame> ofMode = games.stream().filter(game -> game.mode() == mode.get()).toList();
        return Optional.of(Map.entry(mode.get(), most(Game.Level.class, ofMode, PlayedGame::level).orElseThrow()));
    }

    /**
     * @return the way of playing with the largest share of games won, if a game was won; with the same share, the
     *         one played more often
     */
    public Optional<PlayedGame.Mode> bestAt() {
        PlayedGame.Mode best = null;
        for (PlayedGame.Mode mode : PlayedGame.Mode.values()) {
            Share share = mode(mode);
            if (share.part() == 0) {
                continue;
            }
            if (best == null || share.share() > mode(best).share()
                    || share.share() == mode(best).share() && share.whole() > mode(best).whole()) {
                best = mode;
            }
        }
        return Optional.ofNullable(best);
    }

    private static <E extends Enum<E>> Optional<E> most(Class<E> type, List<PlayedGame> games,
                                                        java.util.function.Function<PlayedGame, E> of) {
        Map<E, Integer> counts = new EnumMap<>(type);
        games.forEach(game -> counts.merge(of.apply(game), 1, Integer::sum));
        E most = null;
        for (Map.Entry<E, Integer> count : counts.entrySet()) {
            if (most == null || count.getValue() > counts.get(most)) {
                most = count.getKey();
            }
        }
        return Optional.ofNullable(most);
    }

    /**
     * @return panthers of others the player ate
     */
    public int chomps() {
        return games.stream().mapToInt(PlayedGame::chomps).sum();
    }

    /**
     * @return times a panther of the player was eaten
     */
    public int eaten() {
        return games.stream().mapToInt(PlayedGame::eaten).sum();
    }

    /**
     * @return panthers the player brought home
     */
    public int home() {
        return games.stream().mapToInt(PlayedGame::home).sum();
    }

    /**
     * @return sixes the player rolled
     */
    public int sixes() {
        return games.stream().mapToInt(PlayedGame::sixes).sum();
    }

    /**
     * @return the most right answers in a row in one game
     */
    public int bestStreak() {
        return games.stream().mapToInt(PlayedGame::bestStreak).max().orElse(0);
    }

    /**
     * @return lifelines the player used
     */
    public int lifelines() {
        return games.stream().mapToInt(PlayedGame::lifelines).sum();
    }
}
