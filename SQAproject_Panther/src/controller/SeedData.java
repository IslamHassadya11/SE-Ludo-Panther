package controller;

import model.FriendChats;
import model.Game;
import model.Moderation;
import model.PlayedGame;
import model.PlayerAccounts;
import model.Question;
import model.Shop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Fills the data folder of a new Panther server with sample data, once, before the server is started for the first
 * time. The data come from a text file that is written for that server and is no part of the game: the profiles
 * with their passwords, who is a friend of whom, the chats, the reports, the bans and the alerts of the checker.
 * <p>Nothing is written into the files of the server directly. The step uses the same classes the running server
 * uses, in the order of the days of the file: a profile is registered, plays its games, buys in the shop, becomes a
 * friend and writes, each on its day. So every number of a profile (XP, coins, achievements, the leaderboards) is
 * worked out by the rules of the server, and only the salted hash of a password is kept.
 * <p>The step refuses a folder that already holds profiles, so it can never change the data of real players.
 * <p>The lines of the file (a line that starts with {@code #} is a note):
 * <pre>
 * seed NUMBER                          the number the random choices start from
 * player NAME PASSWORD joined=DAY [color=RRGGBB] [picture=NAME] [games=N] [skill=0..1] [items=N] [challenges=N]
 * friends NAME NAME [NAME ...]         everyone on the line becomes a friend of everyone else on it
 * request FROM TO                      a friend request that still waits for its answer
 * chat DAY FROM TO WORDS               a line of the chat between two friends
 * report DAY FROM ABOUT REASON WORDS   a player reports another player
 * bug DAY FROM WORDS                   a bug report
 * checker DAY NAME REASON SURE PROOF   an alert of the checker; SURE from 0 to 1, 1 bans for three days
 * ban DAY NAME DAYS                    the admin bans a player; 0 days is a ban without an end
 * lift DAY NAME                        the admin lifts the ban of a player
 * </pre>
 * A day is written as {@code 2026-12-24}.
 */
public final class SeedData {

    /** The most games one profile plays on one day of the sample data. */
    private static final int GAMES_A_DAY = 3;

    /** A clock the step moves from one day of the file to the next. */
    private static final class Hand extends Clock {
        private long now;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }

        @Override
        public long millis() {
            return now;
        }
    }

    /** Something that happens at a moment of the story. */
    private record Event(long at, int order, Runnable what) {
    }

    /** A profile of the file. */
    private static final class Person {
        private final String name;
        private String token;

        Person(String name) {
            this.name = name;
        }
    }

    /**
     * What the step made.
     *
     * @param profiles how many profiles
     * @param games    how many finished games
     * @param friends  how many pairs of friends
     * @param chats    how many lines of chats
     * @param cases    how many reports, bug reports and alerts
     * @param bans     how many bans that run now
     */
    public record Summary(int profiles, int games, int friends, int chats, int cases, int bans) {
    }

    private final Path folder;
    private final long today;
    private final Hand clock = new Hand();
    private final PlayerAccounts accounts;
    private final Moderation moderation;
    private final FriendChats chats;
    private final Map<String, Person> people = new LinkedHashMap<>();
    private final List<Event> events = new ArrayList<>();
    private Random random = new Random(1);
    private int order;
    private int games;
    private int friendPairs;
    private int chatLines;

    private SeedData(Path folder, Clock now) {
        this.folder = folder;
        this.today = now.millis();
        clock.now = today;
        accounts = new PlayerAccounts(folder, model.Security.HASH_ITERATIONS, new SecureRandom(), clock);
        moderation = new Moderation(folder, clock);
        chats = new FriendChats(folder, clock);
    }

    /**
     * Fills a data folder from the lines of a sample data file.
     *
     * @param folder the data folder of a server that has no profiles yet
     * @param lines  the lines of the file
     * @param now    tells the day the story ends on: today
     * @return what was made
     * @throws IllegalStateException    if the folder already holds profiles, reports or chats
     * @throws IllegalArgumentException if a line of the file cannot be read; the message names the line
     */
    public static Summary run(Path folder, List<String> lines, Clock now) {
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new IllegalStateException("The data folder cannot be made: " + folder, e);
        }
        SeedData check = new SeedData(folder, now);
        if (check.accounts.count() > 0 || !check.moderation.cases().isEmpty() || !check.moderation.bans().isEmpty()
                || Files.exists(folder.resolve("chats.txt"))) {
            throw new IllegalStateException("The data folder already holds data of players. Nothing was changed.");
        }
        // The story is played in a folder of its own and moved into the data folder only when all of it worked, so
        // a file with a mistake leaves the data folder as it was.
        Path work = folder.resolveSibling(folder.getFileName() + ".seed-work");
        try {
            clear(work);
            Files.createDirectories(work);
            SeedData seed = new SeedData(work, now);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                try {
                    seed.read(line);
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException("Line " + (i + 1) + " cannot be read: " + line + " ("
                            + e.getMessage() + ")", e);
                }
            }
            Summary made = seed.play();
            try (java.util.stream.Stream<Path> files = Files.list(work)) {
                for (Path file : files.toList()) {
                    Files.move(file, folder.resolve(file.getFileName()),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
            return made;
        } catch (IOException e) {
            throw new IllegalStateException("The sample data could not be written: " + e.getMessage(), e);
        } finally {
            try {
                clear(work);
            } catch (IOException e) {
                // The work folder stays; the next run clears it first.
            }
        }
    }

    private static void clear(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (java.util.stream.Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    // ------------------------------------------------------------------ reading the file

    private static long dayStart(String day) {
        return LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    /** A moment of a day: late enough to be in the day in every time zone of the players. */
    private long moment(String day) {
        long at = dayStart(day) + (8 * 60 + random.nextInt(12 * 60)) * 60_000L + random.nextInt(60_000);
        if (at > today) {
            throw new IllegalArgumentException("the day is after today");
        }
        return at;
    }

    private void at(long when, Runnable what) {
        events.add(new Event(when, order++, what));
    }

    private Person person(String name) {
        Person found = people.get(name.toLowerCase(Locale.ROOT));
        if (found == null) {
            throw new IllegalArgumentException("no player " + name);
        }
        return found;
    }

    private static void done(PlayerAccounts.Refusal refusal, String what) {
        if (refusal != null) {
            throw new IllegalStateException(what + ": " + refusal);
        }
    }

    private void read(String line) {
        String[] words = line.split("\\s+");
        switch (words[0]) {
            case "seed" -> random = new Random(Long.parseLong(words[1]));
            case "player" -> player(words);
            case "friends" -> {
                for (int i = 1; i < words.length; i++) {
                    for (int j = i + 1; j < words.length; j++) {
                        befriend(person(words[i]), person(words[j]));
                    }
                }
            }
            case "request" -> {
                Person from = person(words[1]);
                Person to = person(words[2]);
                at(today - 3_600_000L * (2 + random.nextInt(40)), () -> done(accounts.askFriend(from.token, to.name),
                        "request " + from.name + " " + to.name));
            }
            case "chat" -> {
                Person from = person(words[2]);
                Person to = person(words[3]);
                String text = rest(line, 4);
                at(moment(words[1]), () -> {
                    if (accounts.friendPair(from.token, to.name).isEmpty()) {
                        throw new IllegalStateException(from.name + " and " + to.name + " are not friends yet");
                    }
                    chats.add(from.name, to.name, model.ChatRules.clean(text));
                    chatLines++;
                });
            }
            case "report" -> {
                Person from = person(words[2]);
                Person about = person(words[3]);
                Moderation.Reason reason = Moderation.Reason.valueOf(words[4]);
                if (!reason.isReported()) {
                    throw new IllegalArgumentException("a player cannot report " + reason);
                }
                String text = rest(line, 5);
                at(moment(words[1]), () -> moderation.report(from.name, about.name, reason, text, roomCode(), null));
            }
            case "bug" -> {
                Person from = person(words[2]);
                String text = rest(line, 3);
                at(moment(words[1]), () -> moderation.bug(from.name, text, null));
            }
            case "checker" -> {
                Person about = person(words[2]);
                Moderation.Reason reason = Moderation.Reason.valueOf(words[3]);
                if (reason.isReported() || reason == Moderation.Reason.NONE) {
                    throw new IllegalArgumentException(reason + " is no alert of the checker");
                }
                double sure = Double.parseDouble(words[4]);
                String proof = rest(line, 5);
                at(moment(words[1]), () -> moderation.finding(about.name, reason, proof, sure, roomCode(), null));
            }
            case "ban" -> {
                Person about = person(words[2]);
                int days = Integer.parseInt(words[3]);
                if (!Moderation.BAN_DAYS.contains(days)) {
                    throw new IllegalArgumentException("a ban runs " + Moderation.BAN_DAYS + " days");
                }
                at(moment(words[1]), () -> moderation.ban(about.name, days));
            }
            case "lift" -> {
                Person about = person(words[2]);
                at(moment(words[1]), () -> moderation.lift(about.name));
            }
            default -> throw new IllegalArgumentException("unknown kind of line");
        }
    }

    private static String rest(String line, int fromWord) {
        String[] parts = line.split("\\s+", fromWord + 1);
        if (parts.length <= fromWord || parts[fromWord].isBlank()) {
            throw new IllegalArgumentException("the words are missing");
        }
        return parts[fromWord].strip();
    }

    private String roomCode() {
        String signs = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            code.append(signs.charAt(random.nextInt(signs.length())));
        }
        return code.toString();
    }

    private void player(String[] words) {
        String name = words[1];
        char[] password = words[2].toCharArray();
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 3; i < words.length; i++) {
            int cut = words[i].indexOf('=');
            if (cut <= 0) {
                throw new IllegalArgumentException("expected name=value, found " + words[i]);
            }
            values.put(words[i].substring(0, cut), words[i].substring(cut + 1));
        }
        if (people.containsKey(name.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("the player is there twice");
        }
        Person person = new Person(name);
        people.put(name.toLowerCase(Locale.ROOT), person);
        long joined = dayStart(values.getOrDefault("joined", LocalDate.ofInstant(Instant.ofEpochMilli(today),
                ZoneOffset.UTC).toString())) + 7 * 3_600_000L + random.nextInt(3_600_000);
        if (joined > today) {
            throw new IllegalArgumentException("the day is after today");
        }
        at(joined, () -> {
            PlayerAccounts.Entry entry = accounts.register(name, password);
            java.util.Arrays.fill(password, '\0');
            if (!entry.isIn()) {
                throw new IllegalStateException("player " + name + ": " + entry.refusal());
            }
            person.token = entry.token();
            if (values.containsKey("color")) {
                done(accounts.recolor(person.token, Integer.parseInt(values.get("color"), 16)), "color of " + name);
            }
            if (values.containsKey("picture")) {
                done(accounts.repicture(person.token, PlayerAccounts.Picture.valueOf(values.get("picture"))),
                        "picture of " + name);
            }
        });
        int count = Integer.parseInt(values.getOrDefault("games", "0"));
        double skill = Double.parseDouble(values.getOrDefault("skill", "0.4"));
        long firstDay = joined / 86_400_000L;
        long lastDay = today / 86_400_000L;
        Map<Long, Integer> onDay = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            long day = firstDay + random.nextInt((int) (lastDay - firstDay + 1));
            if (onDay.merge(day, 1, Integer::sum) > GAMES_A_DAY) {
                continue;
            }
            long when = Math.max(joined + 60_000, day * 86_400_000L + (9 * 60 + random.nextInt(13 * 60)) * 60_000L);
            if (when > today) {
                continue;
            }
            PlayedGame game = game(skill);
            at(when, () -> {
                if (accounts.reward(person.token, game).isEmpty()) {
                    throw new IllegalStateException("a game of " + name + " was not kept");
                }
                games++;
            });
        }
        int challenges = Integer.parseInt(values.getOrDefault("challenges", "0"));
        for (int i = 0; i < challenges; i++) {
            long day = lastDay - i - random.nextInt(2) * (i > 2 ? 1 : 0);
            long when = day * 86_400_000L + (10 * 60 + random.nextInt(8 * 60)) * 60_000L;
            if (when > today || when <= joined) {
                continue;
            }
            int rolls = 8 + random.nextInt(5);
            at(when, () -> accounts.challengeDone(person.token, rolls));
        }
        int items = Integer.parseInt(values.getOrDefault("items", "0"));
        if (items > 0) {
            // The shopping is the last thing of the story, with the coins the games gave.
            at(today - 60_000L * (5 + random.nextInt(50)), () -> shop(person, items));
        }
    }

    /** Two players of the file who become friends as soon as both of them have joined. */
    private record Pair(Person one, Person other) {
    }

    private final List<Pair> friendships = new ArrayList<>();

    private void befriend(Person one, Person other) {
        // A pair that stands on two lines of the file becomes friends once.
        boolean known = friendships.stream().anyMatch(pair -> pair.one() == one && pair.other() == other
                || pair.one() == other && pair.other() == one);
        if (one != other && !known) {
            friendships.add(new Pair(one, other));
        }
    }

    /** Makes friends of every pair whose two players have joined by now. */
    private void makeFriends(List<Pair> waiting) {
        for (java.util.Iterator<Pair> each = waiting.iterator(); each.hasNext(); ) {
            Pair pair = each.next();
            if (pair.one().token != null && pair.other().token != null) {
                done(accounts.askFriend(pair.one().token, pair.other().name), "friends " + pair.one().name + " "
                        + pair.other().name);
                done(accounts.answerFriend(pair.other().token, pair.one().name, true), "friends "
                        + pair.other().name + " " + pair.one().name);
                friendPairs++;
                each.remove();
            }
        }
    }

    private PlayedGame game(double skill) {
        Game.Level[] levels = Game.Level.values();
        Game.Level level = levels[Math.min(levels.length - 1, (int) (random.nextDouble() * random.nextDouble() * 3.4))];
        double kind = random.nextDouble();
        PlayedGame.Mode mode = kind < 0.58 ? PlayedGame.Mode.CLASSIC : kind < 0.72 ? PlayedGame.Mode.COMPUTER
                : kind < 0.84 ? PlayedGame.Mode.TEAMS : kind < 0.93 ? PlayedGame.Mode.ELIMINATION
                : PlayedGame.Mode.CHAOS;
        int players = mode == PlayedGame.Mode.TEAMS ? 4 : 2 + random.nextInt(3);
        boolean won = random.nextDouble() < skill;
        int place = won ? 1 : mode == PlayedGame.Mode.TEAMS ? 2 : 2 + random.nextInt(players - 1);
        int topics = Question.Topic.values().length;
        List<Integer> right = new ArrayList<>();
        List<Integer> wrong = new ArrayList<>();
        int asked = level == Game.Level.EASY ? random.nextInt(3) : 3 + random.nextInt(9);
        int[] rights = new int[topics];
        int[] wrongs = new int[topics];
        int streak = 0;
        int best = 0;
        for (int i = 0; i < asked; i++) {
            int topic = random.nextInt(topics);
            if (random.nextDouble() < 0.35 + skill * 0.55) {
                rights[topic]++;
                streak++;
                best = Math.max(best, streak);
            } else {
                wrongs[topic]++;
                streak = 0;
            }
        }
        for (int i = 0; i < topics; i++) {
            right.add(rights[i]);
            wrong.add(wrongs[i]);
        }
        return new PlayedGame(LocalDate.EPOCH, level, mode, place, players, right, wrong, random.nextInt(5),
                random.nextInt(4), won ? 4 : random.nextInt(4), 2 + random.nextInt(8), best, random.nextInt(3),
                600 + random.nextInt(1900), mode == PlayedGame.Mode.COMPUTER);
    }

    private void shop(Person person, int wanted) {
        List<Shop.Item> all = new ArrayList<>(Shop.items());
        java.util.Collections.shuffle(all, random);
        all.sort(Comparator.comparingInt(Shop.Item::price));
        int bought = 0;
        for (Shop.Item item : all) {
            if (bought >= wanted) {
                break;
            }
            // A thing the player cannot pay or cannot own is left in the shop.
            if (accounts.buy(person.token, item.id()) == null) {
                bought++;
                if (random.nextBoolean()) {
                    accounts.use(person.token, item.id(), true);
                }
            }
        }
    }

    // ------------------------------------------------------------------ playing the story

    private Summary play() {
        events.sort(Comparator.comparingLong(Event::at).thenComparingInt(Event::order));
        List<Pair> waiting = new ArrayList<>(friendships);
        for (Event event : events) {
            clock.now = event.at();
            // Friends first, so a chat or a request of this moment finds them.
            makeFriends(waiting);
            event.what().run();
        }
        clock.now = today;
        makeFriends(waiting);
        for (Person person : people.values()) {
            if (person.token != null) {
                accounts.logout(person.token);
            }
        }
        return new Summary(accounts.count(), games, friendPairs, chatLines, moderation.cases().size(),
                moderation.bans().size());
    }

    /**
     * Fills a data folder from a sample data file.
     *
     * @param args the data folder of the server and the sample data file
     */
    public static void main(String[] args) {
        if (args.length != 2) {
            System.out.println("Use: SeedData <data folder of the server> <sample data file>");
            System.exit(2);
            return;
        }
        try {
            Summary made = run(Path.of(args[0]), Files.readAllLines(Path.of(args[1]), StandardCharsets.UTF_8),
                    Clock.systemUTC());
            System.out.println("Sample data written to " + args[0] + ": " + made.profiles() + " profiles, "
                    + made.games() + " games, " + made.friends() + " pairs of friends, " + made.chats()
                    + " chat lines, " + made.cases() + " reports and alerts, " + made.bans() + " bans.");
        } catch (IOException e) {
            System.out.println("The sample data file cannot be read: " + args[1]);
            System.exit(1);
        } catch (IllegalStateException | IllegalArgumentException e) {
            System.out.println(e.getMessage());
            System.exit(1);
        }
    }
}
