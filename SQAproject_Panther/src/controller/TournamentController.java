package controller;

import model.Game;
import model.Tournament;
import view.Assets;
import view.TournamentPanel;

import javax.swing.SwingUtilities;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The online tournament at this computer: creates or joins one, keeps asking the room server where it stands, shows
 * the bracket, lets the host start, and takes the player into the game that is ready for them or into the game being
 * played as a watcher. The room server decides who wins and who moves on; this class only shows it.
 */
final class TournamentController implements TournamentPanel.Listener {

    /** How often the room server is asked where the tournament stands. */
    private static final int ASK_MILLIS = 2000;

    /**
     * What the controller needs from the app around it.
     */
    interface Host {

        /** Opens the Online tournament screen. */
        void showTournamentScreen();

        /** Opens the Play Online screen. */
        void showOnlineScreen();

        /**
         * @return {@code true} while the Online tournament screen or a game is on screen, so the screen need not be
         *         brought forward
         */
        boolean isBusyElsewhere();

        /**
         * Asks whether to leave the tournament.
         *
         * @param question the question
         * @return {@code true} if the player said yes
         */
        boolean confirm(String question);

        /**
         * @return the key of the visit of the logged-in player, or an empty text for a guest
         */
        String accountToken();
    }

    private final Host host;
    private TournamentPanel panel;
    private final OnlineController online;
    private final Supplier<String> address;
    private final Timer asker = new Timer(ASK_MILLIS, e -> ask());
    /** The place of this computer in a tournament, or {@code null} while it is in none. */
    private TournamentClient.Place place;
    /** What the room server said last. */
    private TournamentClient.State state;
    /** {@code true} while a request to the room server is on its way. */
    private boolean asking;
    /** The game of the tournament this computer sat down in or watches, or -1. */
    private int inBout = -1;
    /** A line that stays next to the keys for a moment, such as who left a game. */
    private String notice = "";
    /** Until when that line stays, in milliseconds. */
    private long noticeUntil;
    /** How long such a line stays. */
    private static final long NOTICE_MILLIS = 10_000;
    /** The number of the game that was last announced as ready for this player, so it is announced once. */
    private int announced = -1;
    /** Counts the tournaments this computer was in, so the answer for an old one is ignored. */
    private int visit;

    /**
     * @param host    the app around the controller
     * @param panel   the Online tournament screen
     * @param online  the controller of the rooms, which plays and watches the games
     * @param address gives the address of the room server
     */
    TournamentController(Host host, TournamentPanel panel, OnlineController online, Supplier<String> address) {
        this.host = host;
        this.panel = panel;
        this.online = online;
        this.address = address;
        panel.setListener(this);
    }

    /**
     * The Online tournament screen was rebuilt (a new language or appearance): the new one is used from now on.
     *
     * @param screen the new screen
     * @return this controller
     */
    TournamentController onScreen(TournamentPanel screen) {
        panel = screen;
        screen.setListener(this);
        fill();
        return this;
    }

    /**
     * @return {@code true} while this computer is in a tournament
     */
    boolean isActive() {
        return place != null;
    }

    /**
     * @return what the room server said last about the tournament, or {@code null}
     */
    TournamentClient.State state() {
        return state;
    }

    /**
     * @return the place of this computer in its tournament, or {@code null}
     */
    TournamentClient.Place place() {
        return place;
    }

    /**
     * Opens a new tournament with this player as its host and shows its screen.
     *
     * @param name    the name of the player
     * @param color   the color of the panther, as RGB
     * @param level   the level of all games
     * @param problem told what went wrong, in words for the player
     */
    void create(String name, int color, Game.Level level, Consumer<String> problem) {
        String server = address.get();
        String account = host.accountToken();
        enter(() -> TournamentClient.create(server, name, color, level, account), problem);
    }

    /**
     * Joins a tournament and shows its screen.
     *
     * @param code    the code of the tournament
     * @param name    the name of the player
     * @param color   the color of the panther, as RGB
     * @param problem told what went wrong, in words for the player
     */
    void join(String code, String name, int color, Consumer<String> problem) {
        String server = address.get();
        String account = host.accountToken();
        enter(() -> TournamentClient.join(server, code, name, color, account), problem);
    }

    /** A request that gives a place in a tournament. */
    private interface Entry {
        TournamentClient.Entered ask() throws IOException, RoomClientController.Refused;
    }

    private void enter(Entry entry, Consumer<String> problem) {
        if (place != null) {
            show();
            return;
        }
        int mine = ++visit;
        background(() -> {
            TournamentClient.Entered entered = null;
            String failed = null;
            try {
                entered = entry.ask();
            } catch (RoomClientController.Refused ex) {
                failed = problemText(ex.reason());
            } catch (IOException ex) {
                failed = Assets.Texts.get("tournament.problem.unreachable");
            }
            TournamentClient.Entered result = entered;
            String words = failed;
            SwingUtilities.invokeLater(() -> {
                if (mine != visit || place != null) {
                    if (result != null) {
                        background(() -> TournamentClient.leave(result.place()));
                    }
                    return;
                }
                if (result == null) {
                    problem.accept(words);
                    return;
                }
                place = result.place();
                inBout = -1;
                announced = -1;
                say("");
                took(result.state());
                host.showTournamentScreen();
                asker.start();
            });
        });
    }

    /**
     * @param reason the reason of the room server
     * @return the words for the player
     */
    private static String problemText(String reason) {
        return switch (reason) {
            case "unknown", "started", "full", "sameName", "name", "busy", "version", "alone", "notAllowed",
                 "notYours" -> Assets.Texts.get("tournament.problem." + reason);
            default -> Assets.Texts.get("tournament.problem.other");
        };
    }

    private static void background(Runnable work) {
        Thread worker = new Thread(work, "tournament");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Shows the Online tournament screen with the tournament as it was last told.
     */
    void show() {
        if (place != null && state != null) {
            fill();
            host.showTournamentScreen();
        }
    }

    /**
     * Asks the room server where the tournament stands; the answer is shown when it arrives.
     */
    void ask() {
        if (place == null || asking) {
            return;
        }
        asking = true;
        TournamentClient.Place asked = place;
        background(() -> {
            TournamentClient.State answer = null;
            boolean gone = false;
            try {
                answer = TournamentClient.state(asked);
            } catch (RoomClientController.Refused ex) {
                gone = true;
            } catch (IOException ex) {
                // The connection is tried again with the next question.
            }
            TournamentClient.State told = answer;
            boolean closed = gone;
            SwingUtilities.invokeLater(() -> {
                asking = false;
                if (place != asked) {
                    return;
                }
                if (closed) {
                    ended(Assets.Texts.get("tournament.note.gone"));
                } else if (told == null) {
                    say(Assets.Texts.get("tournament.note.connection"));
                    fill();
                } else {
                    if (notice.equals(Assets.Texts.get("tournament.note.connection"))) {
                        say("");
                    }
                    took(told);
                }
            });
        });
    }

    /**
     * The room server told where the tournament stands: the screen follows, a game that was decided because a
     * player left is taken off the game screen, and a game that became ready for this player brings the bracket
     * forward.
     */
    void took(TournamentClient.State told) {
        state = told;
        Tournament.Snapshot bracket = told.bracket();
        if (inBout >= 0) {
            Tournament.Bout mine = bracket.bouts().get(inBout);
            if (mine.state() == Tournament.BoutState.DONE && mine.walkover() && online.isInRoom()) {
                // A player left the game: the server decided it, so it ends here too.
                String gone = name(bracket, mine.winner() == mine.a() ? mine.b() : mine.a());
                say(Assets.Texts.get("tournament.note.walkover", gone, name(bracket, mine.winner())));
                inBout = -1;
                online.leaveMatch();
                fill();
                host.showTournamentScreen();
                return;
            }
            if (mine.state() == Tournament.BoutState.DONE && !online.isInRoom()) {
                inBout = -1;
            }
        }
        fill();
        if (told.mine() && !told.in() && told.bout() != announced && inBout != told.bout()) {
            // A game is ready for this player: the bracket comes forward, unless a game is on screen.
            announced = told.bout();
            if (!host.isBusyElsewhere()) {
                host.showTournamentScreen();
            }
        }
    }

    /**
     * @param words a line that stays next to the keys for a moment, or an empty text for none
     */
    private void say(String words) {
        notice = words == null ? "" : words;
        noticeUntil = notice.isEmpty() ? 0 : System.currentTimeMillis() + NOTICE_MILLIS;
    }

    private static String name(Tournament.Snapshot bracket, int entrant) {
        return entrant == Tournament.NOBODY ? "" : bracket.entrants().get(entrant).name();
    }

    /**
     * Fills the screen from what the room server said last.
     */
    private void fill() {
        if (place == null || state == null) {
            return;
        }
        Tournament.Snapshot bracket = state.bracket();
        boolean gathering = bracket.stage() == Tournament.Stage.GATHERING;
        boolean isHost = bracket.host() == place.me();
        boolean canPlay = state.mine() && inBout != state.bout();
        // A player who waits can watch any game that is being played.
        List<Integer> watchable = state.watchable().stream().map(TournamentClient.Running::bout)
                .filter(bout -> bout != inBout).toList();
        boolean canWatch = !state.mine() && !watchable.isEmpty();
        // The line about what just happened stays for a moment; a tournament that is over says who won.
        String note = System.currentTimeMillis() < noticeUntil
                && bracket.stage() != Tournament.Stage.DONE ? notice : "";
        if (note.isEmpty()) {
            if (gathering) {
                note = Assets.Texts.get(isHost ? "tournament.note.host" : "tournament.note.waitHost");
            } else if (bracket.stage() == Tournament.Stage.DONE) {
                note = bracket.champion().isPresent()
                        && bracket.bouts().get(Tournament.FINAL).winner() == place.me()
                        ? Assets.Texts.get("tournament.note.youWon") : Assets.Texts.get("tournament.note.over");
            } else if (state.mine() && state.bout() >= 0 && !state.started()) {
                Tournament.Bout now = bracket.bouts().get(state.bout());
                note = inBout == state.bout() ? Assets.Texts.get("tournament.note.waitingFor",
                        name(bracket, now.a() == place.me() ? now.b() : now.a()))
                        : Assets.Texts.get("tournament.note.ready", state.secondsLeft());
            } else {
                List<Integer> playing = bracket.playing();
                if (playing.size() == 1) {
                    Tournament.Bout now = bracket.bouts().get(playing.get(0));
                    note = Assets.Texts.get("tournament.note.watching", name(bracket, now.a()),
                            name(bracket, now.b()));
                } else if (!playing.isEmpty()) {
                    note = Assets.Texts.get("tournament.note.playing." + Tournament.roundOf(playing.get(0)),
                            playing.size());
                }
            }
        }
        panel.show(place.code(), bracket, place.me(), isHost, canPlay, canWatch ? watchable : List.of(), note);
    }

    @Override
    public void tournamentStartRequested() {
        if (place == null) {
            return;
        }
        TournamentClient.Place asked = place;
        background(() -> {
            TournamentClient.State answer = null;
            String failed = null;
            try {
                answer = TournamentClient.start(asked);
            } catch (RoomClientController.Refused ex) {
                failed = problemText(ex.reason());
            } catch (IOException ex) {
                failed = Assets.Texts.get("tournament.problem.unreachable");
            }
            TournamentClient.State told = answer;
            String words = failed;
            SwingUtilities.invokeLater(() -> {
                if (place != asked) {
                    return;
                }
                say(words == null ? "" : words);
                if (told != null) {
                    took(told);
                } else {
                    fill();
                }
            });
        });
    }

    @Override
    public void tournamentPlayRequested() {
        if (place == null || state == null || !state.mine() || inBout == state.bout()) {
            return;
        }
        TournamentClient.Place asked = place;
        int bout = state.bout();
        Game.Level level = state.bracket().level();
        inBout = bout;
        say("");
        fill();
        background(() -> {
            RoomClientController room = null;
            String failed = null;
            try {
                room = TournamentClient.play(asked);
            } catch (RoomClientController.Refused ex) {
                failed = problemText(ex.reason());
            } catch (IOException ex) {
                failed = Assets.Texts.get("tournament.problem.unreachable");
            }
            RoomClientController opened = room;
            String words = failed;
            SwingUtilities.invokeLater(() -> {
                if (place != asked || inBout != bout) {
                    if (opened != null) {
                        background(opened::leave);
                    }
                    return;
                }
                if (opened == null) {
                    inBout = -1;
                    say(words);
                    fill();
                    return;
                }
                online.openTournamentRoom(opened, level, false, 0);
            });
        });
    }

    @Override
    public void tournamentWatchRequested(int bout) {
        if (place == null || state == null || state.mine() || inBout == bout) {
            return;
        }
        TournamentClient.Running game = state.watchable().stream().filter(one -> one.bout() == bout).findFirst()
                .orElse(null);
        if (game == null) {
            return;
        }
        inBout = bout;
        say("");
        online.openTournamentRoom(TournamentClient.watch(place, game), state.bracket().level(), true,
                game.events());
        fill();
    }

    /**
     * A game of the tournament left the game screen at this computer: it was played or watched to the end, or the
     * player quit it. The bracket shows again.
     */
    void gameLeft() {
        inBout = -1;
        if (place != null) {
            show();
            ask();
        }
    }

    /**
     * Back: after a confirmation the player leaves the tournament, and the Play Online screen returns. A tournament
     * that is over is left without a question.
     */
    @Override
    public void tournamentClosed() {
        if (place == null) {
            host.showOnlineScreen();
            return;
        }
        boolean over = state != null && state.bracket().stage() == Tournament.Stage.DONE;
        if (over || host.confirm(Assets.Texts.get("tournament.leaveConfirm"))) {
            leave();
            host.showOnlineScreen();
        }
    }

    /**
     * Leaves the tournament, if this computer is in one; the room server is told in the background.
     */
    void leave() {
        TournamentClient.Place old = place;
        ended("");
        if (old != null) {
            background(() -> TournamentClient.leave(old));
        }
    }

    /**
     * The program is closing: the room server is told before the program ends.
     */
    void leaveBeforeExit() {
        TournamentClient.Place old = place;
        ended("");
        if (old != null) {
            TournamentClient.leave(old);
        }
    }

    /**
     * This computer is in no tournament any more.
     *
     * @param words a line for the screen, or an empty text
     */
    private void ended(String words) {
        asker.stop();
        visit++;
        if (place != null && state != null && !words.isEmpty()) {
            panel.show(place.code(), state.bracket(), place.me(), false, false, List.of(), words);
        }
        place = null;
        boolean inGame = inBout >= 0;
        inBout = -1;
        if (inGame && online.isInRoom()) {
            // The game of the tournament this computer sat in or watched is left with the tournament.
            online.leaveMatch();
        }
    }
}
