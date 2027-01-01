package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A tournament: up to eight players in a two-sided bracket that meets in the final. The winner of each game moves
 * on. All games of a round whose players are known are played at the same time; a player who waits can watch any
 * game that is being played. A place of the bracket that no player took is a free pass for the player next to it,
 * and so is a player who left: the other one moves on without a game. The tournament keeps a log of what happened:
 * who beat whom, who moved on without a game, and the big moments of the games.
 *
 * <p>The players are numbered in the order they joined. The seven games are numbered 0 to 3 for the quarter finals
 * (0 and 1 on the left side, 2 and 3 on the right side), 4 and 5 for the semi finals and 6 for the final.</p>
 */
public final class Tournament {

    /** How many players a full tournament has. */
    public static final int SIZE = 8;
    /** How many games the bracket has. */
    public static final int BOUTS = 7;
    /** The number of the final. */
    public static final int FINAL = 6;
    /** The fewest players the host can start with. */
    public static final int MIN_PLAYERS = 2;
    /** The coins the champion gets. */
    public static final int CHAMPION_COINS = 200;
    /** The thing of the Panther Shop the champion gets: the golden panther. */
    public static final String CHAMPION_ITEM = "panther-golden";
    /** How long a player has to enter a game that is ready, in seconds; after it the other player moves on. */
    public static final int ENTER_SECONDS = 90;
    /** Nobody: a place without a player. */
    public static final int NOBODY = -1;

    /** Where the players sit in the bracket, in the order they joined: the sides and games fill evenly. */
    private static final int[] SEATING = {0, 4, 2, 6, 1, 5, 3, 7};

    /**
     * Why a request was refused.
     */
    public enum Refusal {
        /** Eight players are in already. */
        FULL,
        /** The tournament has started. */
        STARTED,
        /** A player of the tournament has this name. */
        NAME_TAKEN,
        /** The name is not a player name. */
        NAME_INVALID,
        /** Only the host starts the tournament. */
        NOT_HOST,
        /** The tournament needs two players. */
        TOO_FEW
    }

    /**
     * Where the tournament stands.
     */
    public enum Stage {
        /** Players come in; the host has not started yet. */
        GATHERING,
        /** The games are being played. */
        PLAYING,
        /** The final is decided. */
        DONE
    }

    /**
     * Where a game stands.
     */
    public enum BoutState {
        /** Its players are not known yet, or another game is being played. */
        WAITING,
        /** It is the game being played now. */
        PLAYING,
        /** It is decided. */
        DONE
    }

    /**
     * A player of the tournament.
     *
     * @param name  the name
     * @param color the color of the panther, as RGB
     * @param left  {@code true} if the player left the tournament
     */
    public record Entrant(String name, int color, boolean left) {
    }

    /**
     * One game of the bracket.
     *
     * @param a        the number of its first player, or {@link #NOBODY}
     * @param b        the number of its second player, or {@link #NOBODY}
     * @param homeA    how many panthers the first player brought home
     * @param homeB    how many panthers the second player brought home
     * @param winner   the number of the player who moves on, or {@link #NOBODY}
     * @param state    where the game stands
     * @param walkover {@code true} if it was decided without being played to the end: a free pass, or a player left
     * @param turn     the number of the player whose turn it is while the game is played, or {@link #NOBODY}
     */
    public record Bout(int a, int b, int homeA, int homeB, int winner, BoutState state, boolean walkover,
                       int turn) {

        /**
         * A game in which nobody is known to be on turn.
         */
        public Bout(int a, int b, int homeA, int homeB, int winner, BoutState state, boolean walkover) {
            this(a, b, homeA, homeB, winner, state, walkover, NOBODY);
        }

        /**
         * @return the number of the player who has more panthers home, or {@link #NOBODY} while they are level
         */
        public int ahead() {
            return homeA > homeB ? a : homeB > homeA ? b : NOBODY;
        }

        /**
         * @param entrant the number of a player
         * @return {@code true} if that player plays in this game
         */
        public boolean has(int entrant) {
            return entrant != NOBODY && (a == entrant || b == entrant);
        }
    }

    /**
     * What the log of the tournament tells of.
     */
    public enum Happening {
        /** A player won a game: {@code who} beat {@code other}; the number holds the panthers home of both. */
        BEAT,
        /** A player moved on without a game, or because {@code other} left it. */
        WALKOVER,
        /** The first panther of a game was eaten: {@code who} ate a panther of {@code other}. */
        FIRST_BLOOD,
        /** A panther was eaten: {@code who} ate a panther of {@code other}. */
        EATEN,
        /** A panther reached its home. */
        HOME,
        /** Three sixes in a row. */
        THREE_SIXES,
        /** The final is decided: {@code who} is the champion. */
        CHAMPION;

        /**
         * @return {@code true} for a big moment of a game, {@code false} for a result
         */
        public boolean isMoment() {
            return this == FIRST_BLOOD || this == EATEN || this == HOME || this == THREE_SIXES;
        }
    }

    /**
     * One line of the log.
     *
     * @param bout   the number of the game it happened in
     * @param kind   what happened
     * @param who    the number of the player it belongs to
     * @param other  the number of the other player, or {@link #NOBODY}
     * @param number for a big moment the round of the game it happened in; for a won game the panthers home of
     *               the winner times ten plus those of the other player
     */
    public record Entry(int bout, Happening kind, int who, int other, int number) {
    }

    /**
     * How a player answered the questions of the games so far.
     *
     * @param right how many answers were right
     * @param asked how many questions the player answered
     */
    public record Answers(int right, int asked) {
    }

    /**
     * The answer to a player who wants to join.
     *
     * @param entrant the number of the player, or {@link #NOBODY} if the player was refused
     * @param refusal why the player was refused, or {@code null}
     */
    public record Joined(int entrant, Refusal refusal) {
    }

    /**
     * The tournament at one moment, as every computer in the room shows it.
     *
     * @param level    the level of all its games
     * @param stage    where it stands
     * @param entrants its players, in the order they joined
     * @param bouts    its seven games
     * @param log      what happened so far, oldest first
     * @param answers  how each player answered so far, in the order of the players
     */
    public record Snapshot(Game.Level level, Stage stage, List<Entrant> entrants, List<Bout> bouts,
                           List<Entry> log, List<Answers> answers) {

        /**
         * Makes the lists unmodifiable.
         */
        public Snapshot {
            entrants = List.copyOf(entrants);
            bouts = List.copyOf(bouts);
            log = List.copyOf(log);
            answers = List.copyOf(answers);
        }

        /**
         * A tournament in which nothing has happened yet.
         */
        public Snapshot(Game.Level level, Stage stage, List<Entrant> entrants, List<Bout> bouts) {
            this(level, stage, entrants, bouts, List.of(), List.of());
        }

        /**
         * @return the number of the first game being played now, or -1
         */
        public int current() {
            List<Integer> now = playing();
            return now.isEmpty() ? -1 : now.get(0);
        }

        /**
         * @return the numbers of the games being played now, in the order of the bracket
         */
        public List<Integer> playing() {
            List<Integer> now = new ArrayList<>();
            for (int i = 0; i < bouts.size(); i++) {
                if (bouts.get(i).state() == BoutState.PLAYING) {
                    now.add(i);
                }
            }
            return now;
        }

        /**
         * @param entrant the number of a player
         * @return the number of the game that player plays in now, or -1
         */
        public int boutOf(int entrant) {
            for (int bout : playing()) {
                if (bouts.get(bout).has(entrant)) {
                    return bout;
                }
            }
            return -1;
        }

        /**
         * @param bout the number of a game
         * @return the last big moment of that game, if it had one
         */
        public Optional<Entry> lastMoment(int bout) {
            for (int i = log.size() - 1; i >= 0; i--) {
                if (log.get(i).bout() == bout && log.get(i).kind().isMoment()) {
                    return Optional.of(log.get(i));
                }
            }
            return Optional.empty();
        }

        /**
         * @param entrant the number of a player
         * @return how that player answered so far; nothing asked for a player the tournament has no answers of
         */
        public Answers answersOf(int entrant) {
            return entrant >= 0 && entrant < answers.size() ? answers.get(entrant) : new Answers(0, 0);
        }

        /**
         * @param entrant the number of a player
         * @return how many games that player won, without the games the player moved on from without playing
         */
        public int gamesWon(int entrant) {
            return (int) log.stream().filter(entry -> entry.kind() == Happening.BEAT && entry.who() == entrant)
                    .count();
        }

        /**
         * @param entrant the number of a player
         * @return how many panthers that player brought home in all games so far
         */
        public int pantherHomes(int entrant) {
            int homes = 0;
            for (Bout bout : bouts) {
                homes += bout.a() == entrant ? bout.homeA() : bout.b() == entrant ? bout.homeB() : 0;
            }
            return homes;
        }

        /**
         * @param entrant the number of a player
         * @return how many panthers of other players that player ate so far
         */
        public int captures(int entrant) {
            return (int) log.stream().filter(entry -> (entry.kind() == Happening.EATEN
                    || entry.kind() == Happening.FIRST_BLOOD) && entry.who() == entrant).count();
        }

        /**
         * @return the round the tournament is in: 0 for the quarter finals, 1 for the semi finals, 2 for the final;
         *         while games of two rounds are played, the earlier round
         */
        public int round() {
            int now = current();
            if (now >= 0) {
                return roundOf(now);
            }
            return stage == Stage.DONE ? 2 : 0;
        }

        /**
         * @return the champion, once the final is decided and somebody won it
         */
        public Optional<Entrant> champion() {
            int winner = stage == Stage.DONE ? bouts.get(FINAL).winner() : NOBODY;
            return winner == NOBODY ? Optional.empty() : Optional.of(entrants.get(winner));
        }

        /**
         * @return how many players are in and have not left
         */
        public int present() {
            return (int) entrants.stream().filter(entrant -> !entrant.left()).count();
        }

        /**
         * @return the number of the host: the first player who has not left, or {@link #NOBODY}
         */
        public int host() {
            for (int i = 0; i < entrants.size(); i++) {
                if (!entrants.get(i).left()) {
                    return i;
                }
            }
            return NOBODY;
        }

        /**
         * @return the tournament as one line of text, for the way to the other computers
         */
        public String encode() {
            StringBuilder text = new StringBuilder(level.name()).append(';').append(stage.name()).append(';');
            for (int i = 0; i < entrants.size(); i++) {
                Entrant entrant = entrants.get(i);
                text.append(i == 0 ? "" : ",").append(entrant.name()).append(':')
                        .append(String.format(Locale.ROOT, "%06X", entrant.color() & 0xFFFFFF)).append(':')
                        .append(entrant.left() ? 1 : 0);
            }
            text.append(';');
            for (int i = 0; i < bouts.size(); i++) {
                Bout bout = bouts.get(i);
                text.append(i == 0 ? "" : ",").append(bout.a()).append('.').append(bout.b()).append('.')
                        .append(bout.homeA()).append('.').append(bout.homeB()).append('.').append(bout.winner())
                        .append('.').append(bout.state().name()).append('.').append(bout.walkover() ? 1 : 0)
                        .append('.').append(bout.turn());
            }
            text.append(';');
            for (int i = 0; i < log.size(); i++) {
                Entry entry = log.get(i);
                text.append(i == 0 ? "" : ",").append(entry.bout()).append('.').append(entry.kind().name())
                        .append('.').append(entry.who()).append('.').append(entry.other()).append('.')
                        .append(entry.number());
            }
            text.append(';');
            for (int i = 0; i < answers.size(); i++) {
                text.append(i == 0 ? "" : ",").append(answers.get(i).right()).append('.')
                        .append(answers.get(i).asked());
            }
            return text.toString();
        }

        /**
         * @param text a line made by {@link #encode()}
         * @return the tournament it tells of; empty if the line cannot be read
         */
        public static Optional<Snapshot> decode(String text) {
            try {
                String[] parts = text.split(";", -1);
                if (parts.length != 6) {
                    return Optional.empty();
                }
                List<Entrant> entrants = new ArrayList<>();
                for (String one : parts[2].isEmpty() ? new String[0] : parts[2].split(",")) {
                    String[] fields = one.split(":");
                    entrants.add(new Entrant(fields[0], Integer.parseInt(fields[1], 16), "1".equals(fields[2])));
                }
                List<Bout> bouts = new ArrayList<>();
                for (String one : parts[3].split(",")) {
                    String[] fields = one.split("\\.");
                    bouts.add(new Bout(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                            Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), Integer.parseInt(fields[4]),
                            BoutState.valueOf(fields[5]), "1".equals(fields[6]), Integer.parseInt(fields[7])));
                }
                List<Entry> log = new ArrayList<>();
                for (String one : parts[4].isEmpty() ? new String[0] : parts[4].split(",")) {
                    String[] fields = one.split("\\.");
                    log.add(new Entry(Integer.parseInt(fields[0]), Happening.valueOf(fields[1]),
                            Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), Integer.parseInt(fields[4])));
                }
                List<Answers> answers = new ArrayList<>();
                for (String one : parts[5].isEmpty() ? new String[0] : parts[5].split(",")) {
                    String[] fields = one.split("\\.");
                    answers.add(new Answers(Integer.parseInt(fields[0]), Integer.parseInt(fields[1])));
                }
                if (bouts.size() != BOUTS || entrants.size() > SIZE) {
                    return Optional.empty();
                }
                for (Bout bout : bouts) {
                    for (int who : new int[]{bout.a(), bout.b(), bout.winner(), bout.turn()}) {
                        if (who < NOBODY || who >= entrants.size()) {
                            return Optional.empty();
                        }
                    }
                }
                for (Entry entry : log) {
                    if (entry.bout() < 0 || entry.bout() >= BOUTS || entry.who() < NOBODY
                            || entry.who() >= entrants.size() || entry.other() < NOBODY
                            || entry.other() >= entrants.size()) {
                        return Optional.empty();
                    }
                }
                return Optional.of(new Snapshot(Game.Level.valueOf(parts[0]), Stage.valueOf(parts[1]), entrants,
                        bouts, log, answers));
            } catch (RuntimeException ex) {
                return Optional.empty();
            }
        }
    }

    private final Game.Level level;
    private final List<Entrant> entrants = new ArrayList<>();
    /** The player of each of the eight places of the quarter finals, or {@link #NOBODY}. */
    private final int[] places = new int[SIZE];
    private final Bout[] bouts = new Bout[BOUTS];
    private Stage stage = Stage.GATHERING;
    /** What happened so far, oldest first. */
    private final List<Entry> log = new ArrayList<>();
    /** The right answers and the answered questions of both players of each game: first player, then second. */
    private final int[][] answered = new int[BOUTS][4];

    /**
     * A new tournament without players.
     *
     * @param level the level of all its games
     */
    public Tournament(Game.Level level) {
        this.level = level;
        java.util.Arrays.fill(places, NOBODY);
        java.util.Arrays.fill(bouts, new Bout(NOBODY, NOBODY, 0, 0, NOBODY, BoutState.WAITING, false));
    }

    /**
     * Checks the players of a tournament whose games are chosen at one computer, by the rules of the players of a
     * match: every name has 1 to 10 letters, digits or spaces, no two names are equal, and no two colors are equal
     * or too alike to tell apart. A tournament has two, four or eight players.
     *
     * @param players the players as they were typed and chosen
     * @return everything that prevents the tournament from starting; empty if it can start
     */
    public static List<Player.SetupProblem> drawProblems(List<Player.Setup> players) {
        List<Player.SetupProblem> problems = new ArrayList<>();
        if (players.size() != 2 && players.size() != 4 && players.size() != SIZE) {
            problems.add(new Player.SetupProblem(List.of(), false, Player.SetupProblem.Kind.PLAYER_COUNT, List.of(),
                    "A tournament has 2, 4 or 8 players."));
        }
        for (Player.SetupProblem problem : Player.setupProblems(players)) {
            // A match has at most four players; a tournament has up to eight, two in each game.
            if (problem.kind() != Player.SetupProblem.Kind.PLAYER_COUNT) {
                problems.add(problem);
            }
        }
        return problems;
    }

    /**
     * A tournament whose first games were chosen by the players, already started: two players play the final, four
     * the two semi finals, eight the four quarter finals. The players are given game by game: both players of the
     * first game, then both of the second, and so on.
     *
     * @param level   the level of all its games
     * @param inGames the players in the order of the games: name and color of each
     * @return the tournament, with its first games ready
     * @throws IllegalArgumentException if there are not two, four or eight players, a name is no player name, or
     *                                  two players have the same name
     */
    public static Tournament drawn(Game.Level level, List<Entrant> inGames) {
        int count = inGames.size();
        if (count != 2 && count != 4 && count != SIZE) {
            throw new IllegalArgumentException("A drawn tournament has 2, 4 or 8 players");
        }
        // The players join in the order that seats the two players of each chosen game against each other.
        int[] order = count == SIZE ? new int[]{0, 4, 2, 6, 1, 5, 3, 7} : count == 4 ? new int[]{0, 2, 1, 3}
                : new int[]{0, 1};
        Tournament cup = new Tournament(level);
        for (int index : order) {
            Entrant entrant = inGames.get(index);
            Joined joined = cup.join(entrant.name(), entrant.color());
            if (joined.refusal() != null) {
                throw new IllegalArgumentException(joined.refusal().name());
            }
        }
        cup.start(0);
        return cup;
    }

    /**
     * Takes a game that was played to its end into the tournament: the panthers both players brought home, their
     * answers, the big moments of the game, and its winner, who moves on.
     *
     * @param bout the number of the game in the tournament
     * @param game the match as it ended; its first player is the first player of the game in the bracket
     * @return {@code true} if the game was decided: the match has a winner and was this game of the tournament
     */
    public boolean take(int bout, Game game) {
        if (bout < 0 || bout >= BOUTS || bouts[bout].state() != BoutState.PLAYING || game.players().size() != 2
                || game.winner().isEmpty()) {
            return false;
        }
        Bout played = bouts[bout];
        Player first = game.players().get(0);
        Player second = game.players().get(1);
        score(bout, first.finishedCount(), second.finishedCount());
        int rightFirst = game.stats().questionsRight(first);
        int rightSecond = game.stats().questionsRight(second);
        answers(bout, rightFirst, rightFirst + game.stats().questionsWrong(first), rightSecond,
                rightSecond + game.stats().questionsWrong(second));
        for (Game.BigMoment moment : game.bigMoments()) {
            Happening kind = switch (moment.kind()) {
                case FIRST_BLOOD -> Happening.FIRST_BLOOD;
                case EATEN -> Happening.EATEN;
                case HOME -> Happening.HOME;
                case THREE_SIXES -> Happening.THREE_SIXES;
                default -> null;
            };
            if (kind != null) {
                moment(bout, kind, moment.player() == first ? played.a() : played.b(), moment.other() == null
                        ? NOBODY : moment.other() == first ? played.a() : played.b(), moment.round());
            }
        }
        decide(bout, game.winner().orElseThrow() == first ? played.a() : played.b(), false);
        return true;
    }

    /**
     * @param bout the number of a game
     * @return its round: 0 for a quarter final, 1 for a semi final, 2 for the final
     */
    public static int roundOf(int bout) {
        return bout < 4 ? 0 : bout < FINAL ? 1 : 2;
    }

    /**
     * A player joins while the players come in.
     *
     * @param name  the name; names in one tournament differ
     * @param color the color of the panther, as RGB
     * @return the number of the player, or why the player was refused
     */
    public Joined join(String name, int color) {
        String tidy = name == null ? "" : name.trim();
        if (!Player.isValidName(tidy)) {
            return new Joined(NOBODY, Refusal.NAME_INVALID);
        }
        if (stage != Stage.GATHERING) {
            return new Joined(NOBODY, Refusal.STARTED);
        }
        if (snapshot().present() >= SIZE) {
            return new Joined(NOBODY, Refusal.FULL);
        }
        for (Entrant entrant : entrants) {
            if (!entrant.left() && entrant.name().equalsIgnoreCase(tidy)) {
                return new Joined(NOBODY, Refusal.NAME_TAKEN);
            }
        }
        entrants.add(new Entrant(tidy, freeColor(color & 0xFFFFFF), false));
        return new Joined(entrants.size() - 1, null);
    }

    /**
     * The players of a tournament differ in color, so the bracket tells them apart: a player who wishes a color
     * another player already has gets the first color of the game nobody has yet.
     *
     * @param wished the color the player wishes, as RGB
     * @return the wished color if it is free, otherwise a free one; the wished color if every color is taken
     */
    private int freeColor(int wished) {
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        for (Entrant entrant : entrants) {
            if (!entrant.left()) {
                taken.add(entrant.color());
            }
        }
        if (!taken.contains(wished)) {
            return wished;
        }
        for (Player.Color preset : Player.Color.PRESETS) {
            if (!taken.contains(preset.rgb() & 0xFFFFFF)) {
                return preset.rgb() & 0xFFFFFF;
            }
        }
        return wished;
    }

    /**
     * The host starts the tournament: the players take their places in the bracket and the first game begins.
     *
     * @param entrant the number of the player who asks
     * @return why it was refused; empty if the tournament started
     */
    public Optional<Refusal> start(int entrant) {
        Snapshot now = snapshot();
        if (stage != Stage.GATHERING) {
            return Optional.of(Refusal.STARTED);
        }
        if (entrant != now.host()) {
            return Optional.of(Refusal.NOT_HOST);
        }
        if (now.present() < MIN_PLAYERS) {
            return Optional.of(Refusal.TOO_FEW);
        }
        System.arraycopy(seating(), 0, places, 0, SIZE);
        stage = Stage.PLAYING;
        advance();
        return Optional.empty();
    }

    /**
     * A player leaves the tournament. A game that player is in, or would be in, goes to the other player.
     *
     * @param entrant the number of the player
     */
    public void leave(int entrant) {
        if (entrant < 0 || entrant >= entrants.size() || entrants.get(entrant).left()) {
            return;
        }
        Entrant gone = entrants.get(entrant);
        entrants.set(entrant, new Entrant(gone.name(), gone.color(), true));
        if (stage != Stage.PLAYING) {
            return;
        }
        int now = snapshot().boutOf(entrant);
        if (now >= 0) {
            Bout bout = bouts[now];
            decide(now, bout.a() == entrant ? bout.b() : bout.a(), true);
        } else {
            advance();
        }
    }

    /**
     * Notes how many panthers the players of a game being played brought home.
     *
     * @param bout  the number of the game
     * @param homeA the panthers of its first player
     * @param homeB the panthers of its second player
     */
    public void score(int bout, int homeA, int homeB) {
        Bout old = bouts[bout];
        if (old.state() == BoutState.PLAYING) {
            bouts[bout] = new Bout(old.a(), old.b(), Math.max(0, homeA), Math.max(0, homeB), NOBODY,
                    BoutState.PLAYING, false, old.turn());
        }
    }

    /**
     * Notes whose turn it is in a game being played.
     *
     * @param bout    the number of the game
     * @param entrant the number of the player on turn; a player who is not in the game is nobody
     */
    public void turn(int bout, int entrant) {
        Bout old = bouts[bout];
        if (old.state() == BoutState.PLAYING) {
            bouts[bout] = new Bout(old.a(), old.b(), old.homeA(), old.homeB(), NOBODY, BoutState.PLAYING, false,
                    old.has(entrant) ? entrant : NOBODY);
        }
    }

    /**
     * Notes how the players of a game being played answered its questions so far.
     *
     * @param bout   the number of the game
     * @param rightA the right answers of its first player
     * @param askedA the questions its first player answered
     * @param rightB the right answers of its second player
     * @param askedB the questions its second player answered
     */
    public void answers(int bout, int rightA, int askedA, int rightB, int askedB) {
        if (bouts[bout].state() == BoutState.PLAYING) {
            answered[bout] = new int[]{Math.max(0, rightA), Math.max(0, askedA), Math.max(0, rightB),
                    Math.max(0, askedB)};
        }
    }

    /**
     * Writes a big moment of a game being played into the log.
     *
     * @param bout  the number of the game
     * @param kind  which big moment
     * @param who   the number of the player it belongs to
     * @param other the number of the other player, or {@link #NOBODY}
     * @param round the round of the game it happened in
     */
    public void moment(int bout, Happening kind, int who, int other, int round) {
        if (bouts[bout].state() == BoutState.PLAYING && kind.isMoment() && bouts[bout].has(who)) {
            log.add(new Entry(bout, kind, who, bouts[bout].has(other) ? other : NOBODY, Math.max(0, round)));
        }
    }

    /**
     * A game being played is decided: its winner moves on, and the games that are ready now begin.
     *
     * @param bout     the number of the game
     * @param winner   the number of the player who won; a player who left cannot move on
     * @param walkover {@code true} if the game was not played to the end
     */
    public void decide(int bout, int winner, boolean walkover) {
        Bout old = bouts[bout];
        if (old.state() != BoutState.PLAYING || !old.has(winner)) {
            return;
        }
        int moves = entrants.get(winner).left() ? NOBODY : winner;
        bouts[bout] = new Bout(old.a(), old.b(), old.homeA(), old.homeB(), moves, BoutState.DONE, walkover);
        int other = old.a() == winner ? old.b() : old.a();
        if (moves != NOBODY) {
            int homes = old.a() == winner ? old.homeA() * 10 + old.homeB() : old.homeB() * 10 + old.homeA();
            log.add(new Entry(bout, walkover ? Happening.WALKOVER : Happening.BEAT, winner, other, homes));
        }
        advance();
    }

    /**
     * Brings the bracket up to date: winners take their places in the next round, a game with fewer than two players
     * who are still there is decided without being played, and every game whose two players are known begins, so
     * the games of a round are played at the same time.
     */
    private void advance() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < BOUTS; i++) {
                Bout bout = bouts[i];
                if (bout.state() != BoutState.WAITING) {
                    continue;
                }
                boolean known;
                int a;
                int b;
                if (i < 4) {
                    a = places[2 * i];
                    b = places[2 * i + 1];
                    known = true;
                } else {
                    Bout first = bouts[(i - 4) * 2];
                    Bout second = bouts[(i - 4) * 2 + 1];
                    a = first.state() == BoutState.DONE ? first.winner() : NOBODY;
                    b = second.state() == BoutState.DONE ? second.winner() : NOBODY;
                    known = first.state() == BoutState.DONE && second.state() == BoutState.DONE;
                }
                if (a != bout.a() || b != bout.b()) {
                    bout = new Bout(a, b, 0, 0, NOBODY, BoutState.WAITING, false);
                    bouts[i] = bout;
                }
                if (!known) {
                    continue;
                }
                boolean hasA = a != NOBODY && !entrants.get(a).left();
                boolean hasB = b != NOBODY && !entrants.get(b).left();
                if (!hasA || !hasB) {
                    int moves = hasA ? a : hasB ? b : NOBODY;
                    bouts[i] = new Bout(a, b, 0, 0, moves, BoutState.DONE, true);
                    if (moves != NOBODY) {
                        log.add(new Entry(i, Happening.WALKOVER, moves, hasA ? b : a, 0));
                    }
                    changed = true;
                } else {
                    bouts[i] = new Bout(a, b, 0, 0, NOBODY, BoutState.PLAYING, false);
                    changed = true;
                }
            }
        }
        if (bouts[FINAL].state() == BoutState.DONE && stage != Stage.DONE) {
            stage = Stage.DONE;
            if (bouts[FINAL].winner() != NOBODY) {
                log.add(new Entry(FINAL, Happening.CHAMPION, bouts[FINAL].winner(), NOBODY, 0));
            }
        }
    }

    /**
     * @return how each player answered the questions of all games so far, in the order of the players
     */
    private List<Answers> answersSoFar() {
        int[][] sums = new int[entrants.size()][2];
        for (int i = 0; i < BOUTS; i++) {
            Bout bout = bouts[i];
            if (bout.a() != NOBODY) {
                sums[bout.a()][0] += answered[i][0];
                sums[bout.a()][1] += answered[i][1];
            }
            if (bout.b() != NOBODY) {
                sums[bout.b()][0] += answered[i][2];
                sums[bout.b()][1] += answered[i][3];
            }
        }
        List<Answers> all = new ArrayList<>();
        for (int[] sum : sums) {
            all.add(new Answers(sum[0], sum[1]));
        }
        return all;
    }

    /**
     * @return the player of each of the eight places of the quarter finals, for the players who are in now: they
     *         fill the places in the order they joined, so both sides and all games fill evenly
     */
    private int[] seating() {
        int[] seats = new int[SIZE];
        java.util.Arrays.fill(seats, NOBODY);
        int next = 0;
        for (int i = 0; i < entrants.size(); i++) {
            if (!entrants.get(i).left()) {
                seats[SEATING[next++]] = i;
            }
        }
        return seats;
    }

    /**
     * @return the tournament as it stands now; while the players come in, the quarter finals show them in the
     *         places they would take if the host started now
     */
    public Snapshot snapshot() {
        if (stage != Stage.GATHERING) {
            return new Snapshot(level, stage, entrants, List.of(bouts), log, answersSoFar());
        }
        int[] seats = seating();
        List<Bout> shown = new ArrayList<>(List.of(bouts));
        for (int i = 0; i < 4; i++) {
            shown.set(i, new Bout(seats[2 * i], seats[2 * i + 1], 0, 0, NOBODY, BoutState.WAITING, false));
        }
        return new Snapshot(level, stage, entrants, shown);
    }
}
