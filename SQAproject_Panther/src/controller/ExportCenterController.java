package controller;

import model.LecturerReport;
import model.PlayerTable;
import view.Assets;
import view.ExportCenterPanel;

import java.util.List;

/**
 * The controller of the Export and Import center of the admin. On OPEN it takes the admin to the screen of that
 * thing: Question Management, the board editor, the game history, the lecturer report or the system report, where
 * the keys for sending out and bringing in are. It remembers that the admin came from the center, so leaving that
 * screen returns here and not to the main menu. The player reports have no screen of their own; their card saves
 * them from the center, with the file window of the game.
 */
final class ExportCenterController implements ExportCenterPanel.Listener {

    private final AppController app;
    private final AdminController admins;
    private final ExportCenterPanel panel;
    /** Where the admin went from the center and has not come back from yet, or {@code null}. */
    private ExportCenterPanel.Thing opened;

    /**
     * @param app    the application controller, which shows the screens and knows the finished games
     * @param admins the controller of the admin, who knows whether the admin is logged in
     * @param panel  the Export and Import center
     */
    ExportCenterController(AppController app, AdminController admins, ExportCenterPanel panel) {
        this.app = app;
        this.admins = admins;
        this.panel = panel;
    }

    /**
     * Opens the Export and Import center. Only the admin sees it.
     */
    void show() {
        opened = null;
        if (!admins.admin().isAdmin()) {
            return;
        }
        panel.showNote(null, true);
        app.showScreen(AppController.Screen.EXPORT_CENTER);
    }

    /**
     * The main menu is about to be shown. If the admin left the center through a card and is now leaving that
     * screen, the center comes back in place of the menu.
     *
     * @return {@code true} if the center was shown
     */
    boolean returnsHere() {
        if (opened == null || !admins.admin().isAdmin()) {
            opened = null;
            return false;
        }
        show();
        return true;
    }

    /**
     * A screen that does not close to the main menu is being closed. If the admin came to it from its card, the
     * center comes back.
     *
     * @param thing the card of the screen
     * @return {@code true} if the center was shown
     */
    boolean returnsFrom(ExportCenterPanel.Thing thing) {
        return opened == thing && returnsHere();
    }

    /**
     * Forgets that the admin came from the center: a match is played or the admin left, so the next way back
     * leads to the main menu.
     */
    void forget() {
        opened = null;
    }

    @Override
    public void exportCenterClosed() {
        opened = null;
        app.showScreen(AppController.Screen.MENU);
    }

    @Override
    public void exportCenterChosen(ExportCenterPanel.Thing thing) {
        if (!admins.admin().isAdmin()) {
            return;
        }
        if (thing == ExportCenterPanel.Thing.PLAYERS) {
            List<PlayerTable.Row> players = PlayerTable.of(app.finishedGames());
            if (players.isEmpty()) {
                panel.showNote(Assets.Texts.get("exportCenter.nothing"), false);
            } else {
                panel.export(players);
            }
            return;
        }
        opened = thing;
        switch (thing) {
            case QUESTIONS -> app.questionsChosen();
            case BOARDS -> app.boardEditorChosen();
            case HISTORY -> app.historyChosen();
            case LECTURER -> app.showLecturerReport(LecturerReport.Period.SEMESTER);
            case SYSTEM -> app.systemReportChosen();
            default -> opened = null;
        }
    }
}
