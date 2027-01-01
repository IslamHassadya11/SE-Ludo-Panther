package model;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * The daily challenge: one ready board situation a day, the same for everybody. The player has two panthers far along
 * their way and a CPU Panther as the rival; the task is to bring two panthers home in {@link #ROLL_LIMIT} rolls, and
 * every question answered right saves a roll. The dice, the board and the places of the panthers come from the day, so
 * every player who makes the same choices on the same day sees the same game. The best try of the player is kept, and
 * walks next to the player as a ghost on the next try.
 */
public final class DailyChallenge {

    /** How many rolls the task allows. */
    public static final int ROLL_LIMIT = 12;
    /** How many panthers the player must bring home. */
    public static final int PANTHERS = 2;
    /** The coins the first finished challenge of a day gives a logged-in player. */
    public static final int COINS = 25;
    /** The name of the file of the best tries in the data folder. */
    public static final String FILE = "challenge.properties";

    private DailyChallenge() {
    }

    /**
     * @param day a day
     * @return the number the game of that day is made from
     */
    public static long seedOf(LocalDate day) {
        return 0x50414E54484552L ^ (day.toEpochDay() * 0x9E3779B97F4A7C15L);
    }

    /**
     * @param questions the questions of the question bank
     * @return the level of the challenge: Medium, or Easy while there are no questions to ask
     */
    public static Game.Level levelFor(Collection<Question> questions) {
        return questions.isEmpty() ? Game.Level.EASY : Game.Level.MEDIUM;
    }

    /**
     * Builds the game of a day: the board, the dice and the ready situation. The player is on turn.
     *
     * @param day       the day
     * @param you       the name and the color of the player
     * @param rival     the name, the color and the skill of the CPU Panther
     * @param questions the questions of the question bank
     * @return the game, waiting for the first roll of the player
     */
    public static Game build(LocalDate day, Player.Setup you, Player.Setup rival, Collection<Question> questions) {
        // The same numbers on every computer and phone, as in an online match.
        OnlineMatch.SharedRandom rng = new OnlineMatch.SharedRandom(seedOf(day));
        Game.Level level = levelFor(questions);
        List<Player.Setup> setups = List.of(you, rival);
        Board board = Board.build(level, Board.Seat.forPlayers(setups.size()), rng);
        Question.Source source = questions.isEmpty() ? difficulty -> {
            throw new IllegalStateException("No questions");
        } : new Question.Deck(List.copyOf(questions), rng);
        Game game = Game.testGame(level, board, setups, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), source, () -> Surprise.draw(rng), rng,
                Clock.systemUTC());
        Player player = game.players().get(0);
        Player other = game.players().get(1);
        Game.TestControls controls = game.testControls();
        // Two panthers of the player are far along their way; two of the rival stand on the board as well.
        int last = player.pieces().get(0).lastIndex();
        controls.placePiece(player.pieces().get(0), last - 14 - rng.nextInt(9));
        controls.placePiece(player.pieces().get(1), last - 26 - rng.nextInt(12));
        int otherLast = other.pieces().get(0).lastIndex();
        controls.placePiece(other.pieces().get(0), 6 + rng.nextInt(Math.max(1, otherLast / 3)));
        controls.placePiece(other.pieces().get(1), otherLast / 2 + rng.nextInt(Math.max(1, otherLast / 4)));
        controls.giveTurn(player);
        return game;
    }

    /**
     * One try at the challenge: it listens to the game, counts the rolls of the player and the rolls that right
     * answers saved, and remembers after every roll where the player's leading panther stood.
     */
    public static final class Run implements Game.Listener {

        private final Player player;
        private int rolls;
        private int saved;
        private final List<Integer> trail = new ArrayList<>();

        /**
         * @param game a game made by {@link #build}
         */
        public Run(Game game) {
            this.player = game.players().get(0);
            game.addListener(this);
        }

        @Override
        public void diceRolled(Player roller, Dice.Roll roll) {
            if (roller == player) {
                rolls++;
                trail.add(lead());
            }
        }

        @Override
        public void pieceMoved(Move.Result result) {
            if (!trail.isEmpty()) {
                // The place after the move of that roll is what the ghost shows.
                trail.set(trail.size() - 1, lead());
            }
        }

        @Override
        public void questionAnswered(Game.Answer answer) {
            if (answer.player() == player && answer.wasCorrect()) {
                saved++;
            }
        }

        private int lead() {
            return player.pieces().stream().filter(piece -> piece.isOnBoard() && !piece.isFinished())
                    .mapToInt(Piece::progress).max().orElse(-1);
        }

        /**
         * @return how many times the player rolled
         */
        public int rolls() {
            return rolls;
        }

        /**
         * @return the rolls that count: the rolls of the player without the ones right answers saved
         */
        public int counted() {
            return Math.max(0, rolls - saved);
        }

        /**
         * @return how many panthers the player brought home
         */
        public int home() {
            return player.finishedCount();
        }

        /**
         * @return {@code true} if the task is done: two panthers are home
         */
        public boolean isDone() {
            return home() >= PANTHERS;
        }

        /**
         * @return {@code true} if the try is over: the task is done, or the rolls are used up
         */
        public boolean isOver() {
            return isDone() || counted() >= ROLL_LIMIT;
        }

        /**
         * @return where the leading panther of the player stood after each roll, as squares of its path; -1 while no
         *         panther was on the way
         */
        public List<Integer> trail() {
            return List.copyOf(trail);
        }

        /**
         * @return the player of the challenge
         */
        public Player player() {
            return player;
        }
    }

    /**
     * The best try of a day.
     *
     * @param day   the day
     * @param rolls the rolls that counted
     * @param trail where the leading panther stood after each roll
     */
    public record Best(LocalDate day, int rolls, List<Integer> trail) {

        /**
         * Makes the trail unmodifiable.
         */
        public Best {
            trail = List.copyOf(trail);
        }

        /**
         * @param roll the number of a roll, from 1
         * @return the square of the path where the ghost stands after that roll, or -1 if the ghost has no place then
         *         (before the first roll, or after the best try ended)
         */
        public int ghostAt(int roll) {
            return roll < 1 || roll > trail.size() ? -1 : trail.get(roll - 1);
        }
    }

    /**
     * The best tries of this computer, kept in the data folder: the best try of each day, and from them the days in
     * a row.
     */
    public static final class Store {

        /** How many days are kept. */
        private static final int DAYS_KEPT = 30;

        private final Path file;

        /**
         * @param dataDirectory the data folder of the game
         */
        public Store(Path dataDirectory) {
            this.file = dataDirectory.resolve(FILE);
        }

        private Properties read() {
            Properties p = new Properties();
            if (Files.exists(file)) {
                try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    p.load(in);
                } catch (IOException | IllegalArgumentException e) {
                    // A file that cannot be read starts empty.
                }
            }
            return p;
        }

        /**
         * @param day a day
         * @return the best try of that day at this computer, if the task was done that day
         */
        public Optional<Best> best(LocalDate day) {
            String line = read().getProperty(day.toString());
            if (line == null) {
                return Optional.empty();
            }
            try {
                String[] parts = line.split(";", -1);
                List<Integer> trail = new ArrayList<>();
                if (parts.length > 1 && !parts[1].isEmpty()) {
                    for (String square : parts[1].split(",")) {
                        trail.add(Integer.parseInt(square));
                    }
                }
                return Optional.of(new Best(day, Integer.parseInt(parts[0]), trail));
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        }

        /**
         * Keeps a finished try if it is the first of its day or better than the best one.
         *
         * @param day the day
         * @param run the try; it is only kept if its task was done
         * @return {@code true} if it is the best try of the day now
         */
        public boolean keep(LocalDate day, Run run) {
            if (!run.isDone()) {
                return false;
            }
            Optional<Best> before = best(day);
            if (before.isPresent() && before.get().rolls() <= run.counted()) {
                return false;
            }
            Properties p = read();
            List<String> squares = run.trail().stream().map(String::valueOf).toList();
            p.setProperty(day.toString(), run.counted() + ";" + String.join(",", squares));
            // Old days are forgotten.
            List<String> days = new ArrayList<>(p.stringPropertyNames());
            days.sort(Comparator.reverseOrder());
            for (int i = DAYS_KEPT; i < days.size(); i++) {
                p.remove(days.get(i));
            }
            try {
                if (file.getParent() != null) {
                    Files.createDirectories(file.getParent());
                }
                try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    p.store(out, "Panther Ludo daily challenge");
                }
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        /**
         * @param today the day of today
         * @return how many days in a row the task was done, ending today, or yesterday if today is still open
         */
        public int streak(LocalDate today) {
            Properties p = read();
            LocalDate day = p.containsKey(today.toString()) ? today : today.minusDays(1);
            int days = 0;
            while (p.containsKey(day.toString())) {
                days++;
                day = day.minusDays(1);
            }
            return days;
        }

        /**
         * @param today the day of today
         * @return for the seven days that end today, the oldest first: whether the task was done that day
         */
        public List<Boolean> week(LocalDate today) {
            Properties p = read();
            List<Boolean> done = new ArrayList<>();
            for (int back = 6; back >= 0; back--) {
                done.add(p.containsKey(today.minusDays(back).toString()));
            }
            return done;
        }
    }
}
