package controller;

import model.GameRecord;
import model.Moderation;
import model.OnlineMatch;
import model.Player;
import model.RoomMessages;

import java.time.Clock;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * The checker of the Panther server for one room. It performs every action of the room's match on the server's own
 * copy of the game, exactly as the computers of the players do, so the server knows the true game: every die, every
 * square and whose turn it is. From that it does three things:
 * <ul>
 *     <li>it keeps the log of the game ({@link GameRecord}), which goes to the admin with a report;</li>
 *     <li>it sees what cannot happen in an honest game, and tells {@link Moderation}, which bans the player:
 *         a computer whose game shows a board or a die the server never gave; a step for a player who is not that
 *         computer's to play; a step the game does not allow at that moment;</li>
 *     <li>when the game is over it adds the rolls of every player to that player's luck, and notes who stayed to
 *         the end and who left.</li>
 * </ul>
 * A player without a profile cannot be banned: what the checker sees about a guest becomes a case without a ban.
 */
final class MatchReferee {

    /** After a player left or came back, steps sent for another player are not judged for this long. */
    static final long PRESENCE_SETTLE_MILLIS = 15_000;
    /** More seats than any room has; a seat nobody sits on has no player. */
    private static final int MOST_SEATS = 16;

    private final Moderation moderation;
    private final String room;
    private final IntFunction<String> accountOf;
    private final IntFunction<String> nameOf;
    private final Clock clock;
    private OnlineMatch match;
    private GameRecord record;
    private long presenceChangedAt;
    private boolean closed;
    /** The seats the checker already made a case about in this match: one case a player a match is enough. */
    private final Set<Integer> flagged = new HashSet<>();

    /**
     * @param moderation keeps the cases and the bans
     * @param room       the code of the room
     * @param accountOf  gives the profile name of a seat, or {@code null} for a guest
     * @param nameOf     gives the name a seat plays with
     * @param clock      tells the time
     */
    MatchReferee(Moderation moderation, String room, IntFunction<String> accountOf, IntFunction<String> nameOf,
                 Clock clock) {
        this.moderation = moderation;
        this.room = room;
        this.accountOf = accountOf;
        this.nameOf = nameOf;
        this.clock = clock;
    }

    /**
     * @return the log of the match as text; empty before a match started
     */
    Optional<String> log() {
        return Optional.ofNullable(record).map(GameRecord::encode);
    }

    /**
     * Follows one event of the room. Nothing an event holds can stop the server: a match the checker cannot follow
     * is left alone from then on.
     *
     * @param event the event, in the order of the room
     */
    void follow(RoomMessages.Event event) {
        try {
            switch (event.type()) {
                case START -> {
                    match = new OnlineMatch(event);
                    record = new GameRecord(match.game(), clock);
                    flagged.clear();
                    closed = false;
                }
                case COMMAND -> command(event);
                case LEFT -> {
                    presence(event.seat(), false);
                    if (match != null && !match.game().isOver() && accountOf.apply(event.seat()) != null) {
                        moderation.leftGame(accountOf.apply(event.seat()));
                    }
                }
                case AWAY -> presence(event.seat(), false);
                case BACK -> presence(event.seat(), true);
                default -> {
                    // What happens in the room before the match is no business of the checker.
                }
            }
        } catch (RuntimeException ex) {
            match = null;
        }
    }

    private void presence(int seat, boolean present) {
        presenceChangedAt = clock.millis();
        if (match != null) {
            match.setPresent(seat, present);
        }
    }

    private void command(RoomMessages.Event event) {
        if (match == null) {
            return;
        }
        int seat = event.seat();
        String theirs = event.get("h");
        boolean told = theirs != null && !theirs.isEmpty();
        boolean same = told && theirs.equals(match.digest());
        Optional<OnlineMatch.Command> parsed = OnlineMatch.Command.parse(event.get("c"));
        OnlineMatch.Command command = parsed.orElse(new OnlineMatch.Command(OnlineMatch.Action.AUTO_OFF, -1, 0));
        boolean over = match.game().isOver();
        Player actor = over ? null : match.game().playerToAct();
        boolean drives = actor != null && match.driverOf(actor) == seat;
        boolean performed = match.perform(command, seat, Long.parseLong(event.get("salt")));
        if (told && !same && !over) {
            // The computer of this seat shows another game than the true one: dice or squares the server never gave.
            found(seat, Moderation.Reason.IMPOSSIBLE_STATE, "");
        } else if (same && !over && !performed && command.action().changesGame()) {
            if (drives) {
                // The right computer, at the right moment, sent a step the game does not offer.
                found(seat, Moderation.Reason.NOT_ALLOWED, command.action().name());
            } else if (clock.millis() - presenceChangedAt > PRESENCE_SETTLE_MILLIS) {
                // A step for a player this computer does not play for, with nobody leaving or coming back around it.
                found(seat, Moderation.Reason.OUT_OF_TURN, command.action().name());
            }
        }
        if (!closed && match.game().isOver()) {
            closed = true;
            gameEnded();
        }
    }

    private void found(int seat, Moderation.Reason reason, String proof) {
        if (!flagged.add(seat)) {
            return;
        }
        String account = accountOf.apply(seat);
        if (account != null) {
            moderation.finding(account, reason, proof, 1, room, record.encode());
        } else {
            moderation.findingAboutGuest(nameOf.apply(seat), reason, proof, room, record.encode());
        }
    }

    /**
     * The match is over: the rolls of every player with a profile count for that player's luck, and everybody who
     * is still there stayed to the end.
     */
    private void gameEnded() {
        for (int seat = 0; seat < MOST_SEATS; seat++) {
            String account = accountOf.apply(seat);
            Optional<Player> player = match.playerAt(seat);
            if (account == null || player.isEmpty()) {
                continue;
            }
            int number = match.game().players().indexOf(player.get());
            if (!match.isAbsent(player.get())) {
                moderation.stayedToTheEnd(account);
            }
            moderation.rolled(account, record.rollsOf(number), record.sixesOf(number), room, record.encode());
        }
    }
}
