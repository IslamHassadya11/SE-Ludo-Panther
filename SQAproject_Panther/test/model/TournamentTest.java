package model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the bracket of a tournament: who may join and start, where the players sit, how winners move on while the
 * games of a round are played at the same time, free passes for empty places, a player who leaves, the log and the
 * numbers of a player, a tournament whose games were chosen at one computer, a finished match that is taken into it,
 * and the text form for the other computers.
 */
class TournamentTest {

    private static Tournament full() {
        Tournament cup = new Tournament(Game.Level.MEDIUM);
        for (String name : List.of("Islam", "Rami", "Fahid", "Ghazal", "Noa", "Dana", "Omar", "Yosef")) {
            cup.join(name, 0x2EE66B);
        }
        return cup;
    }

    /**
     * Eight players come in, a ninth, a name twice and a name that is no player name are refused; only the host
     * starts; after the start nobody joins.
     */
    @Test
    void joiningAndStarting() {
        Tournament cup = new Tournament(Game.Level.MEDIUM);
        Tournament.Joined first = cup.join(" Islam ", 0x2EE66B);
        Tournament.Joined twice = cup.join("islam", 0x3D9BFF);
        Tournament.Joined bad = cup.join("no/name", 0x3D9BFF);
        Optional<Tournament.Refusal> alone = cup.start(0);
        for (String name : List.of("Rami", "Fahid", "Ghazal", "Noa", "Dana", "Omar", "Yosef")) {
            cup.join(name, 0x3D9BFF);
        }
        Tournament.Joined ninth = cup.join("Late", 0x3D9BFF);
        Optional<Tournament.Refusal> notHost = cup.start(3);
        Optional<Tournament.Refusal> started = cup.start(0);
        Tournament.Joined after = cup.join("Later", 0x3D9BFF);
        Optional<Tournament.Refusal> again = cup.start(0);
        assertAll(
                () -> assertEquals(new Tournament.Joined(0, null), first),
                () -> assertEquals(Tournament.Refusal.NAME_TAKEN, twice.refusal()),
                () -> assertEquals(Tournament.Refusal.NAME_INVALID, bad.refusal()),
                () -> assertEquals(Optional.of(Tournament.Refusal.TOO_FEW), alone),
                () -> assertEquals(Tournament.Refusal.FULL, ninth.refusal()),
                () -> assertEquals(Optional.of(Tournament.Refusal.NOT_HOST), notHost),
                () -> assertEquals(Optional.empty(), started),
                () -> assertEquals(Tournament.Refusal.STARTED, after.refusal()),
                () -> assertEquals(Optional.of(Tournament.Refusal.STARTED), again),
                () -> assertEquals("Islam", cup.snapshot().entrants().get(0).name(), "spaces around a name go"));
    }

    /**
     * A full tournament: the players fill both sides evenly, the four quarter finals are played at the same time, a
     * semi final begins as soon as its two players are known, the score of every game being played is kept, winners
     * meet in the semi finals and the final, and the winner of the final is the champion.
     */
    @Test
    void eightPlayersPlayTheGamesOfARoundAtTheSameTime() {
        Tournament cup = full();
        cup.start(0);
        Tournament.Snapshot atStart = cup.snapshot();
        // In every game the player with the lower number wins.
        java.util.List<Integer> order = new java.util.ArrayList<>();
        java.util.List<List<Integer>> playing = new java.util.ArrayList<>();
        for (int i = 0; i < 20 && cup.snapshot().current() >= 0; i++) {
            int now = cup.snapshot().current();
            order.add(now);
            playing.add(cup.snapshot().playing());
            Tournament.Bout bout = cup.snapshot().bouts().get(now);
            cup.score(now, bout.a() < bout.b() ? 4 : 1, bout.a() < bout.b() ? 1 : 4);
            cup.decide(now, Math.min(bout.a(), bout.b()), false);
        }
        Tournament.Snapshot end = cup.snapshot();
        assertAll(
                () -> assertEquals(Tournament.Stage.PLAYING, atStart.stage()),
                () -> assertEquals(0, atStart.current()),
                () -> assertEquals(0, atStart.round()),
                // Joined 0..7 sit in the places 0, 4, 2, 6, 1, 5, 3, 7.
                () -> assertEquals(List.of(0, 4), List.of(atStart.bouts().get(0).a(), atStart.bouts().get(0).b())),
                () -> assertEquals(List.of(2, 6), List.of(atStart.bouts().get(1).a(), atStart.bouts().get(1).b())),
                () -> assertEquals(List.of(1, 5), List.of(atStart.bouts().get(2).a(), atStart.bouts().get(2).b())),
                () -> assertEquals(List.of(3, 7), List.of(atStart.bouts().get(3).a(), atStart.bouts().get(3).b())),
                () -> assertEquals(List.of(0, 1, 2, 3), atStart.playing(), "all quarter finals at the same time"),
                () -> assertEquals(0, atStart.boutOf(4), "Fahid plays in the first quarter final"),
                () -> assertEquals(-1, end.boutOf(0), "nobody plays once the tournament is over"),
                () -> assertEquals(List.of(2, 3, 4), playing.get(2),
                        "the first semi final begins while two quarter finals are still played"),
                () -> assertEquals(List.of(4, 5), playing.get(4), "both semi finals at the same time"),
                () -> assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), order),
                () -> assertEquals(Tournament.Stage.DONE, end.stage()),
                () -> assertEquals(List.of(0, 2), List.of(end.bouts().get(4).a(), end.bouts().get(4).b())),
                () -> assertEquals(List.of(1, 3), List.of(end.bouts().get(5).a(), end.bouts().get(5).b())),
                () -> assertEquals(List.of(0, 1), List.of(end.bouts().get(6).a(), end.bouts().get(6).b())),
                () -> assertEquals(4, end.bouts().get(6).homeA()),
                () -> assertEquals(1, end.bouts().get(6).homeB()),
                () -> assertEquals("Islam", end.champion().orElseThrow().name()),
                () -> assertEquals(2, end.round()),
                () -> assertTrue(end.bouts().stream().noneMatch(Tournament.Bout::walkover)));
    }

    /**
     * Three players: every quarter final is a free pass, the first semi final is a real game and the second a free
     * pass. A player who leaves the game being played loses it, a player who left before a game gives the other one
     * a free pass, and when the host leaves while the players come in the next player is the host.
     */
    @Test
    void freePassesAndPlayersWhoLeave() {
        Tournament cup = new Tournament(Game.Level.EASY);
        cup.join("Islam", 1);
        cup.join("Rami", 2);
        cup.join("Dana", 3);
        cup.start(0);
        Tournament.Snapshot atStart = cup.snapshot();
        cup.decide(4, 1, false);
        Tournament.Snapshot wrongWinner = cup.snapshot();
        cup.leave(2);
        Tournament.Snapshot afterLeave = cup.snapshot();
        cup.leave(1);
        Tournament.Snapshot end = cup.snapshot();

        Tournament gone = new Tournament(Game.Level.EASY);
        gone.join("Islam", 1);
        gone.join("Rami", 2);
        gone.leave(0);
        Tournament.Snapshot hostLeft = gone.snapshot();
        gone.join("Dana", 3);
        gone.start(1);
        gone.leave(1);
        gone.leave(2);
        Tournament.Snapshot empty = gone.snapshot();
        assertAll(
                () -> assertEquals(4, atStart.current(), "the first real game is a semi final"),
                () -> assertEquals(1, atStart.round()),
                () -> assertEquals(List.of(0, 2), List.of(atStart.bouts().get(4).a(), atStart.bouts().get(4).b())),
                () -> assertTrue(atStart.bouts().subList(0, 4).stream().allMatch(Tournament.Bout::walkover)),
                () -> assertEquals(Tournament.BoutState.DONE, atStart.bouts().get(5).state()),
                () -> assertEquals(1, atStart.bouts().get(5).winner()),
                () -> assertEquals(4, wrongWinner.current(), "a player who is not in the game cannot win it"),
                () -> assertEquals(0, afterLeave.bouts().get(4).winner(), "the player who stayed moves on"),
                () -> assertTrue(afterLeave.bouts().get(4).walkover()),
                () -> assertEquals(Tournament.FINAL, afterLeave.current()),
                () -> assertEquals(Tournament.Stage.DONE, end.stage()),
                () -> assertEquals("Islam", end.champion().orElseThrow().name()),
                () -> assertEquals(1, hostLeft.host(), "the next player is the host"),
                () -> assertEquals(1, hostLeft.present()),
                () -> assertEquals(Tournament.Stage.DONE, empty.stage()),
                () -> assertEquals("Dana", empty.champion().orElseThrow().name(),
                        "the player who was still there when the other one left won the final"));
    }

    /**
     * The tournament notes whose turn it is in a game, how its players answered, and its big moments; the log tells
     * who beat whom with the panthers home of both, who moved on without a game and who is the champion; the numbers
     * of a player are counted from it.
     */
    @Test
    void theLogAndTheNumbersOfAPlayer() {
        Tournament cup = full();
        cup.start(0);
        cup.turn(0, 4);
        cup.turn(1, 0);
        cup.score(0, 2, 1);
        cup.answers(0, 3, 4, 1, 2);
        cup.moment(0, Tournament.Happening.FIRST_BLOOD, 0, 4, 3);
        cup.moment(0, Tournament.Happening.HOME, 0, Tournament.NOBODY, 5);
        cup.moment(1, Tournament.Happening.EATEN, 0, 2, 4);
        cup.moment(0, Tournament.Happening.BEAT, 0, 4, 1);
        Tournament.Snapshot mid = cup.snapshot();
        cup.score(0, 4, 1);
        cup.decide(0, 0, false);
        cup.leave(6);
        Tournament.Snapshot later = cup.snapshot();
        Tournament three = new Tournament(Game.Level.EASY);
        three.join("Islam", 1);
        three.join("Rami", 2);
        three.join("Dana", 3);
        three.start(0);
        three.leave(2);
        three.leave(1);
        List<Tournament.Entry> short3 = three.snapshot().log();
        assertAll(
                () -> assertEquals(4, mid.bouts().get(0).turn()),
                () -> assertEquals(Tournament.NOBODY, mid.bouts().get(1).turn(),
                        "a player who is not in the game is not on turn in it"),
                () -> assertEquals(0, mid.bouts().get(0).ahead()),
                () -> assertEquals(Tournament.NOBODY, mid.bouts().get(1).ahead(), "level"),
                () -> assertEquals(List.of(new Tournament.Entry(0, Tournament.Happening.FIRST_BLOOD, 0, 4, 3),
                        new Tournament.Entry(0, Tournament.Happening.HOME, 0, Tournament.NOBODY, 5)), mid.log(),
                        "only big moments of players of the game are written"),
                () -> assertEquals(Optional.of(new Tournament.Entry(0, Tournament.Happening.HOME, 0,
                        Tournament.NOBODY, 5)), mid.lastMoment(0)),
                () -> assertEquals(Optional.empty(), mid.lastMoment(2)),
                () -> assertEquals(new Tournament.Answers(3, 4), mid.answersOf(0)),
                () -> assertEquals(new Tournament.Answers(1, 2), mid.answersOf(4)),
                () -> assertEquals(new Tournament.Answers(0, 0), mid.answersOf(7)),
                () -> assertEquals(new Tournament.Entry(0, Tournament.Happening.BEAT, 0, 4, 41), later.log().get(2)),
                () -> assertEquals(new Tournament.Entry(1, Tournament.Happening.WALKOVER, 2, 6, 0),
                        later.log().get(3), "Dana left the game: Rami moves on without it"),
                () -> assertEquals(1, later.gamesWon(0)),
                () -> assertEquals(0, later.gamesWon(2), "a walkover is not a game won"),
                () -> assertEquals(4, later.pantherHomes(0)),
                () -> assertEquals(1, later.captures(0)),
                () -> assertEquals(List.of(2, 3, 4), later.playing(),
                        "the first semi final began beside the two quarter finals still played"),
                () -> assertEquals(Tournament.Happening.CHAMPION, short3.get(short3.size() - 1).kind()),
                () -> assertEquals(0, short3.get(short3.size() - 1).who()),
                () -> assertEquals(Optional.of(later), Tournament.Snapshot.decode(later.encode()),
                        "the log and the answers travel with the tournament"),
                () -> assertTrue(Tournament.Happening.EATEN.isMoment()),
                () -> assertFalse(Tournament.Happening.BEAT.isMoment()));
    }

    private static List<Tournament.Entrant> entrants(String... names) {
        List<Tournament.Entrant> all = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            all.add(new Tournament.Entrant(names[i], Player.Color.PRESETS.get(i).rgb(), false));
        }
        return all;
    }

    private static List<String> namesOf(Tournament.Snapshot now, int bout) {
        return List.of(now.entrants().get(now.bouts().get(bout).a()).name(),
                now.entrants().get(now.bouts().get(bout).b()).name());
    }

    /**
     * A tournament whose games were chosen at one computer: eight players play the four chosen quarter finals, four
     * players the two chosen semi finals, two players the final; other numbers of players and a name twice are
     * refused. Its players are checked by the rules of the players of a match, for up to eight players.
     */
    @Test
    void aTournamentWhoseGamesWereChosen() {
        Tournament.Snapshot eight = Tournament.drawn(Game.Level.HARD, entrants("Islam", "Fahid", "Rami", "Ghazal",
                "Noa", "Dana", "Omar", "Yosef")).snapshot();
        Tournament.Snapshot four = Tournament.drawn(Game.Level.EASY, entrants("Islam", "Fahid", "Rami", "Ghazal"))
                .snapshot();
        Tournament.Snapshot two = Tournament.drawn(Game.Level.EASY, entrants("Islam", "Fahid")).snapshot();
        List<Player.Setup> good = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            good.add(new Player.Setup("Player " + i, Player.Color.PRESETS.get(i), i % 2 == 0 ? null
                    : ComputerPlayer.Skill.HARD));
        }
        List<Player.Setup> bad = new java.util.ArrayList<>(good.subList(0, 4));
        bad.set(1, new Player.Setup("player 0", Player.Color.PRESETS.get(0)));
        bad.set(2, new Player.Setup("", Player.Color.PRESETS.get(2)));
        List<Player.SetupProblem.Kind> kinds = Tournament.drawProblems(bad).stream()
                .map(Player.SetupProblem::kind).toList();
        assertAll(
                () -> assertEquals(Tournament.Stage.PLAYING, eight.stage()),
                () -> assertEquals(Game.Level.HARD, eight.level()),
                () -> assertEquals(List.of(0, 1, 2, 3), eight.playing()),
                () -> assertEquals(List.of("Islam", "Fahid"), namesOf(eight, 0)),
                () -> assertEquals(List.of("Rami", "Ghazal"), namesOf(eight, 1)),
                () -> assertEquals(List.of("Noa", "Dana"), namesOf(eight, 2)),
                () -> assertEquals(List.of("Omar", "Yosef"), namesOf(eight, 3)),
                () -> assertEquals(List.of(4, 5), four.playing(), "four players begin with the semi finals"),
                () -> assertEquals(List.of("Islam", "Fahid"), namesOf(four, 4)),
                () -> assertEquals(List.of("Rami", "Ghazal"), namesOf(four, 5)),
                () -> assertEquals(List.of(Tournament.FINAL), two.playing(), "two players play the final"),
                () -> assertEquals(List.of("Islam", "Fahid"), namesOf(two, Tournament.FINAL)),
                () -> assertThrows(IllegalArgumentException.class, () -> Tournament.drawn(Game.Level.EASY,
                        entrants("Islam", "Fahid", "Rami"))),
                () -> assertThrows(IllegalArgumentException.class, () -> Tournament.drawn(Game.Level.EASY,
                        entrants("Islam", "islam"))),
                () -> assertEquals(List.of(), Tournament.drawProblems(good), "eight players are no problem"),
                () -> assertEquals(List.of(Player.SetupProblem.Kind.PLAYER_COUNT), Tournament.drawProblems(
                        good.subList(0, 3)).stream().map(Player.SetupProblem::kind).toList()),
                () -> assertTrue(kinds.containsAll(List.of(Player.SetupProblem.Kind.NAME_EMPTY,
                        Player.SetupProblem.Kind.SAME_NAME, Player.SetupProblem.Kind.SAME_COLOR)), kinds.toString()),
                () -> assertFalse(kinds.contains(Player.SetupProblem.Kind.PLAYER_COUNT)));
    }

    /**
     * A match that was played to its end is taken into the tournament: the panthers home of both players, the big
     * moments of the match in the log, and the winner, who moves on. A match without a winner, a match of more than
     * two players and a game that is not being played change nothing.
     */
    @Test
    void aFinishedMatchIsTakenIntoTheTournament() {
        Tournament cup = Tournament.drawn(Game.Level.EASY, entrants("Islam", "Fahid", "Rami", "Ghazal"));
        List<Player.Setup> two = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0),
                ComputerPlayer.Skill.HARD), new Player.Setup("Fahid", Player.Color.PRESETS.get(1),
                ComputerPlayer.Skill.EASY));
        Game unfinished = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, two, List.of());
        boolean early = cup.take(4, unfinished);
        Game match = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, two, List.of());
        java.util.SplittableRandom rng = new java.util.SplittableRandom(7);
        int steps = 0;
        while (!match.isOver()) {
            assertTrue(++steps < 200_000, "the match ends");
            ComputerPlayer computer = match.playerToAct().computer().orElseThrow().strategy();
            switch (match.phase()) {
                case AWAITING_ROLL -> match.roll();
                case AWAITING_MOVE -> match.move(computer.chooseMove(match.legalMoves(), match.level(),
                        match.players(), rng).piece());
                case SHOWING_SURPRISE -> match.acknowledgeSurprise();
                case CHOOSING_VICTIM -> match.chooseVictim(computer.chooseVictim(
                        match.surprise().orElseThrow().victims(), rng));
                case SHOWING_NOTICE -> match.acknowledgeNotice();
                default -> fail("unexpected phase " + match.phase());
            }
        }
        boolean wrongGame = cup.take(Tournament.FINAL, match);
        boolean taken = cup.take(4, match);
        boolean twice = cup.take(4, match);
        Tournament.Snapshot now = cup.snapshot();
        Player winner = match.winner().orElseThrow();
        int winnerEntrant = winner == match.players().get(0) ? now.bouts().get(4).a() : now.bouts().get(4).b();
        assertAll(
                () -> assertFalse(early, "a match that is not over has no winner"),
                () -> assertFalse(wrongGame, "the final is not being played yet"),
                () -> assertTrue(taken),
                () -> assertFalse(twice, "a decided game is not taken again"),
                () -> assertEquals(Tournament.BoutState.DONE, now.bouts().get(4).state()),
                () -> assertEquals(winnerEntrant, now.bouts().get(4).winner()),
                () -> assertEquals(match.players().get(0).finishedCount(), now.bouts().get(4).homeA()),
                () -> assertEquals(match.players().get(1).finishedCount(), now.bouts().get(4).homeB()),
                () -> assertEquals(4, Math.max(now.bouts().get(4).homeA(), now.bouts().get(4).homeB())),
                () -> assertTrue(now.log().stream().anyMatch(entry -> entry.bout() == 4
                        && entry.kind() == Tournament.Happening.HOME), "the big moments are in the log"),
                () -> assertTrue(now.log().stream().anyMatch(entry -> entry.bout() == 4
                        && entry.kind() == Tournament.Happening.BEAT && entry.who() == winnerEntrant)),
                () -> assertEquals(winner.name(), now.entrants().get(now.bouts().get(Tournament.FINAL).a()).name(),
                        "the winner moves on to the final"),
                () -> assertEquals(1, now.gamesWon(winnerEntrant)),
                () -> assertEquals(List.of(5), now.playing(), "the other semi final is still to play"));
    }

    /**
     * The text form brings the same tournament to the other computers; a text that is no tournament gives nothing.
     */
    @Test
    void theTextFormKeepsEverything() {
        Tournament cup = full();
        Tournament.Snapshot gathering = cup.snapshot();
        cup.start(0);
        cup.score(0, 2, 3);
        cup.leave(6);
        Tournament.Snapshot playing = cup.snapshot();
        assertAll(
                () -> assertEquals(Optional.of(gathering), Tournament.Snapshot.decode(gathering.encode())),
                () -> assertEquals(Optional.of(playing), Tournament.Snapshot.decode(playing.encode())),
                () -> assertEquals(Optional.of(new Tournament(Game.Level.HARD).snapshot()),
                        Tournament.Snapshot.decode(new Tournament(Game.Level.HARD).snapshot().encode())),
                () -> assertEquals(Optional.empty(), Tournament.Snapshot.decode("")),
                () -> assertEquals(Optional.empty(), Tournament.Snapshot.decode("MEDIUM;PLAYING;;")),
                () -> assertEquals(Optional.empty(), Tournament.Snapshot.decode(
                        playing.encode().replace("MEDIUM", "NO LEVEL"))),
                () -> assertEquals(Optional.empty(), Tournament.Snapshot.decode(
                        gathering.encode().replace("-1.-1.0.0.-1.WAITING.0.-1", "9.-1.0.0.-1.WAITING.0.-1"))),
                () -> assertEquals(0, Tournament.roundOf(3)),
                () -> assertEquals(1, Tournament.roundOf(5)),
                () -> assertEquals(2, Tournament.roundOf(Tournament.FINAL)));
    }
}
