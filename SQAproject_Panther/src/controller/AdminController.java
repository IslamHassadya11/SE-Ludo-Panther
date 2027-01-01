package controller;

import model.*;
import view.*;

import javax.swing.SwingWorker;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.*;

/**
 * Admin flow (US-11, TD-09): welcome screen → admin login → main menu (admin mode) → question management or Edit
 * Profile → log out.
 * Singleton: the program has exactly one admin controller.
 * <ul>
 *     <li>The login is checked by {@link Admin} with the rules of {@link Security}: salted PBKDF2, one generic failure
 *         message and growing waits (NFR-31–33). On the first run, when no account exists, the login screen creates the one admin account
 *         instead (FR-61, TD-20).</li>
 *     <li>Password checks run on a background thread because PBKDF2 is deliberately slow, so the window stays
 *         responsive (NFR-10). Password arrays are wiped after use.</li>
 *     <li>Question management works on the {@link QuestionBank}: add, edit and delete are saved at once (FR-65–68).
 *         </li>
 *     <li>Questions are imported from and exported to CSV and Excel files through a {@link QuestionFileCreator}
 *         (Factory Method pattern), picked by the file name. Before an import the admin sees what it will do and every
 *         row with an error.</li>
 *     <li>Every login (also a failed or blocked one), log-out, change of the account and change of the questions is
 *         written to the encrypted {@link ActivityLog}, which the admin views from question management. No username
 *         or password is ever written to it.</li>
 * </ul>
 */
public final class AdminController implements AdminLoginPanel.Listener, AdminHomePanel.Listener,
        ProfilePanel.Listener {

    private static AdminController uniqueInstance;

    /** The application controller, which shows the screens; handed over by {@link #connect}. */
    private AppController app;

    private final Admin admin = new Admin(Settings.dataDirectory());
    private final ActivityLog activity = new ActivityLog(Settings.dataDirectory());
    /** How the players answer the questions; the game controller records every answer of a person. */
    private final QuestionStats statistics = new QuestionStats(Settings.dataDirectory());
    private final QuestionBank bank = QuestionBank.instance();
    private AdminLoginPanel loginPanel;
    private AdminHomePanel homePanel;
    private ProfilePanel profilePanel;

    /**
     * Use {@link #instance()}.
     */
    private AdminController() {
    }

    /**
     * @return the one admin controller of the program
     */
    public static synchronized AdminController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new AdminController();
        }
        return uniqueInstance;
    }

    /**
     * Hands this controller the controllers it works with. Called once by the application controller when it is
     * built.
     *
     * @param app the application controller
     */
    void connect(AppController app) {
        this.app = app;
    }

    /**
     * @return the statistics of the questions, so the game controller can record the answers
     */
    QuestionStats questionStats() {
        return statistics;
    }

    /**
     * Connects the controller to the admin screens (again after the window was rebuilt).
     *
     * @param loginPanel   login screen
     * @param homePanel    question-management screen
     * @param profilePanel Edit Profile screen
     */
    void setScreens(AdminLoginPanel loginPanel, AdminHomePanel homePanel, ProfilePanel profilePanel) {
        this.loginPanel = loginPanel;
        this.homePanel = homePanel;
        this.profilePanel = profilePanel;
        loginPanel.setListener(this);
        homePanel.setListener(this);
        profilePanel.setListener(this);
    }

    /**
     * @return who is using the program: a guest or the logged-in admin
     */
    Admin admin() {
        return admin;
    }

    /**
     * @return the admin activity log, so the other controllers can record what the admin does there
     */
    ActivityLog activityLog() {
        return activity;
    }

    /**
     * Opens the login screen with an empty form. The first time, the administrator account the game comes with is
     * created (TD-25); only if that is impossible does the screen ask to create an account.
     */
    void openLogin() {
        loginPanel.reset();
        try {
            admin.ensureDefaultAccount();
            loginPanel.setCreating(!admin.hasAccount());
        } catch (RuntimeException ex) {
            Popups.Message.unexpectedError(loginPanel, ex);
        }
        app.showAdminLogin();
    }

    /**
     * Opens question management for an admin who is already logged in.
     *
     * @param username the logged-in admin
     */
    void openHome(String username) {
        if (!admin.isAdmin()) {
            return;
        }
        homePanel.clear();
        homePanel.setUser(username);
        refreshQuestions();
        app.showAdminHome();
    }

    /**
     * Opens Edit Profile for the logged-in admin.
     */
    void openProfile() {
        profilePanel.reset(admin.username().orElse(""));
        profilePanel.showOnline(app.onlineProfile().orElse(null), false, null);
        app.showProfile();
    }

    /**
     * Opens Edit Profile on the online profile of the admin.
     */
    void openOnlineProfile() {
        openProfile();
        profilePanel.openOnline();
    }

    /**
     * Create online profile: a player profile is made for the admin on the Panther server; this needs the internet.
     */
    @Override
    public void onlineCreateRequested() {
        profilePanel.showOnline(null, true, null);
        app.createAdminOnlineProfile(problem -> {
            app.refreshSession();
            profilePanel.showOnline(app.onlineProfile().orElse(null), false,
                    app.onlineProfile().isPresent() ? null : problem);
        });
    }

    /**
     * Log in to my online profile, or Use another online profile: the login screen of the players opens.
     */
    @Override
    public void onlineLoginRequested() {
        app.openAdminPlayerLogin();
    }

    /**
     * Edit online profile: the Edit window every player has; the page shows what was changed once it closes.
     */
    @Override
    public void onlineEditRequested() {
        app.editAdminOnlineProfile(profilePanel);
        profilePanel.showOnline(app.onlineProfile().orElse(null), false, null);
    }

    /**
     * Open my profile page: the profile page of the online profile, with the friends and the shop.
     */
    @Override
    public void onlinePageRequested() {
        app.playerProfileChosen();
    }

    /**
     * Checks the login in the background (password hashing is slow on purpose, NFR-31) and then opens the admin home,
     * shows the generic failure message (NFR-32) or the wait time (NFR-33). The password characters are wiped from
     * memory afterwards.
     */
    @Override
    public void loginRequested(String username, char[] password) {
        loginPanel.setBusy(true);
        // A copy for the Panther server, where the same login opens the admin inbox; it is wiped after its use.
        char[] forServer = password.clone();
        runInBackground(() -> {
            try {
                return admin.login(username, password);
            } finally {
                Arrays.fill(password, '\0');
            }
        }, result -> {
            loginPanel.setBusy(false);
            if (result.status() != Admin.LoginResult.Status.SUCCESS) {
                Arrays.fill(forServer, '\0');
            }
            switch (result.status()) {
                case SUCCESS -> {
                    app.adminLoggedIn(admin.username().orElse(username.strip()), forServer);
                    activity.record(ActivityLog.Kind.LOGIN, admin.username().orElse(username.strip()));
                    loginPanel.reset();
                    app.openMenuInstantly();
                }
                case FAILED -> {
                    // The typed username is not recorded: it could be the real one, or a password typed by mistake.
                    activity.record(ActivityLog.Kind.LOGIN_FAILED, result.waitSeconds());
                    loginPanel.showFailure(result.waitSeconds());
                }
                case LOCKED -> {
                    activity.record(ActivityLog.Kind.LOGIN_BLOCKED, result.waitSeconds());
                    loginPanel.showLocked(result.waitSeconds());
                }
                case NOT_SET_UP -> loginPanel.setCreating(true);
                case TAMPERED -> {
                    activity.record(ActivityLog.Kind.LOGIN_TAMPERED);
                    loginPanel.showTampered();
                }
                case NO_MATCH -> loginPanel.showFailure(result.waitSeconds());
            }
        }, () -> loginPanel.setBusy(false));
    }

    /**
     * The one login form asks whether a login is the admin's (see {@link PlayerAccountController.AdminGate}). A
     * login that is not the admin's is not counted as a wrong try here, because it may be the login of a player.
     * Called off the screen thread: password hashing is slow on purpose (NFR-31).
     *
     * @param username the typed username
     * @param password the typed password; the caller wipes it
     * @return the outcome: success makes the admin the user of the game
     */
    Admin.LoginResult checkOneLogin(String username, char[] password) {
        try {
            // The first time, the administrator account the game comes with is created (TD-25), as the admin's
            // own login screen does when it opens.
            admin.ensureDefaultAccount();
        } catch (RuntimeException ex) {
            // Without an account file the login simply is not the admin's.
        }
        return admin.loginIfAdmin(username, password);
    }

    /**
     * The login of the one form was the admin's: the game opens for the admin, as after the admin's own login.
     *
     * @param username the typed username
     * @param password the typed password, handed on to the Panther server, where the same login opens the admin
     *                 inbox; it is wiped after its use
     */
    void enterFromOneLogin(String username, char[] password) {
        String name = admin.username().orElse(username.strip());
        app.adminLoggedIn(name, password);
        activity.record(ActivityLog.Kind.LOGIN, name);
        app.openMenuInstantly();
    }

    /**
     * The login of the one form fitted neither the admin nor a player: one wrong try is counted, so guessing the
     * admin's password through the form is slowed down exactly as at the admin's own login (NFR-33). The typed
     * username is not recorded.
     *
     * @return the outcome, with the seconds to wait before the next try
     */
    Admin.LoginResult wrongOneLogin() {
        Admin.LoginResult result = admin.countFailedLogin();
        javax.swing.SwingUtilities.invokeLater(() -> activity.record(result.status() == Admin.LoginResult.Status.LOCKED
                ? ActivityLog.Kind.LOGIN_BLOCKED : ActivityLog.Kind.LOGIN_FAILED, result.waitSeconds()));
        return result;
    }

    /**
     * First run (TD-20): creates the one admin account and logs the admin in.
     */
    @Override
    public void accountCreationRequested(String username, char[] password) {
        loginPanel.setBusy(true);
        // The password is typed once (the screen has a Show button to check it), so the copy stands for the repeat.
        char[] repeat = password.clone();
        // A copy for the Panther server, where the same login opens the admin inbox; it is wiped after its use.
        char[] forServer = password.clone();
        runInBackground(() -> {
            try {
                if (admin.hasAccount()) {
                    // Someone else created the account meanwhile: never replace it from this screen.
                    return List.of(Security.Problem.NO_ACCOUNT);
                }
                return admin.createAccount(username, password, repeat);
            } finally {
                Arrays.fill(password, '\0');
                Arrays.fill(repeat, '\0');
            }
        }, problems -> {
            loginPanel.setBusy(false);
            if (problems.isEmpty()) {
                app.adminLoggedIn(admin.username().orElse(username.strip()), forServer);
                activity.record(ActivityLog.Kind.ACCOUNT_CREATED, admin.username().orElse(username.strip()));
                loginPanel.reset();
                app.openMenuInstantly();
            } else if (admin.hasAccount()) {
                Arrays.fill(forServer, '\0');
                loginPanel.setCreating(false);
            } else {
                Arrays.fill(forServer, '\0');
                loginPanel.showCreateProblems(problems);
            }
        }, () -> loginPanel.setBusy(false));
    }

    /**
     * Edit Profile's Save: checks the current password and saves the new username and/or password in the background
     * (FR-62); all password characters are wiped from memory afterwards. The main menu then greets the new username.
     */
    @Override
    public void profileSaveRequested(String username, char[] current, char[] newPassword, char[] repeat) {
        profilePanel.setBusy(true);
        // What the admin asks to change, worked out before the password characters are wiped.
        boolean nameChange = !Security.normalizeUsername(username).equals(admin.username().orElse(""));
        boolean passwordChange = newPassword.length > 0 || repeat.length > 0;
        runInBackground(() -> {
            try {
                List<Security.Problem> problems = admin.updateProfile(current, username, newPassword, repeat);
                if (problems.isEmpty() && passwordChange) {
                    app.adminPasswordChanged(newPassword.clone());
                }
                return problems;
            } finally {
                Arrays.fill(current, '\0');
                Arrays.fill(newPassword, '\0');
                Arrays.fill(repeat, '\0');
            }
        }, problems -> {
            profilePanel.setBusy(false);
            if (problems.isEmpty()) {
                if (nameChange) {
                    activity.record(ActivityLog.Kind.USERNAME_CHANGED, admin.username().orElse(username.strip()));
                }
                if (passwordChange) {
                    activity.record(ActivityLog.Kind.PASSWORD_CHANGED);
                }
            } else if (problems.contains(Security.Problem.WRONG_CURRENT)) {
                activity.record(ActivityLog.Kind.PROFILE_REFUSED);
            }
            String name = admin.username().orElse("");
            profilePanel.showResult(problems, name);
            app.refreshSession();
        }, () -> profilePanel.setBusy(false));
    }

    /**
     * Back on Edit Profile returns to the main menu; the admin stays logged in.
     */
    @Override
    public void profileClosed() {
        app.showMenu();
    }

    /**
     * Back on the login screen: return to the welcome screen.
     */
    @Override
    public void loginCancelled() {
        app.showWelcome();
    }

    /**
     * Back on the question-management screen: the main menu, and the admin stays logged in.
     */
    @Override
    public void menuRequested() {
        app.showMenu();
    }

    /**
     * Ends the admin session (from the admin screen or the main menu) and returns to the welcome screen.
     */
    @Override
    public void logoutRequested() {
        if (admin.isAdmin()) {
            activity.record(ActivityLog.Kind.LOGOUT);
        }
        homePanel.clear();
        loginPanel.reset();
        admin.enterAsGuest();
        app.adminLoggedOut();
        app.showWelcome();
    }

    /**
     * The Activity Log of the admin: every recorded admin action, newest first.
     *
     * @return the entries of the log, or an empty list for anybody who is not the admin
     */
    public java.util.List<ActivityLog.Entry> activityEntries() {
        return admin.isAdmin() ? activity.entries() : java.util.List.of();
    }

    /**
     * Statistics on the question-management screen: how well the players answer the questions of the bank.
     */
    /**
     * Lecturer report on the question-management screen: the report opens for the semester of today.
     */
    @Override
    public void lecturerReportRequested() {
        if (admin.isAdmin()) {
            app.showLecturerReport(LecturerReport.Period.SEMESTER);
        }
    }

    @Override
    public void statisticsRequested() {
        if (!admin.isAdmin()) {
            return;
        }
        QuestionStatsPage.show(homePanel, statistics.results(bank.questions()));
    }

    /**
     * Restore originals on the question-management screen: after the admin agrees, the questions the game came with
     * are put back as they were. If the admin has questions of their own, the admin chooses first whether to keep
     * them or delete them; Cancel changes nothing.
     */
    @Override
    public void restoreRequested() {
        if (!admin.isAdmin()) {
            return;
        }
        int originals = QuestionBank.originalCount();
        int added = bank.addedCount();
        String question = Assets.Texts.get("restore.question", originals);
        boolean keep = true;
        if (added > 0) {
            int answer = Popups.Message.choose(homePanel, question + "\n\n" + Assets.Texts.get("restore.added", added),
                    Assets.Texts.get("restore.keep"), Assets.Texts.get("restore.delete"),
                    Assets.Texts.get("common.cancel"));
            if (answer != 0 && answer != 1) {
                return;
            }
            keep = answer == 0;
        } else if (!Popups.Message.confirm(homePanel, question)) {
            return;
        }
        try {
            bank.restoreDefaults(keep);
        } catch (IOException e) {
            saveFailed();
            return;
        }
        activity.record(ActivityLog.Kind.QUESTIONS_RESTORED, added, keep ? "KEPT" : "DELETED");
        refreshQuestions();
        homePanel.showDone(Assets.Texts.get("restore.done", originals) + (added == 0 ? ""
                : " " + Assets.Texts.get(keep ? "restore.doneKept" : "restore.doneDeleted", added)));
    }

    // ------------------------------------------------------------------ question management (FR-63–68)

    /**
     * Shows the bank's questions, or why the bank cannot be read (NFR-27).
     */
    private void refreshQuestions() {
        Optional<QuestionBank.UnreadableException.Reason> problem = bank.loadProblem();
        if (problem.isPresent()) {
            homePanel.showBankProblem(problem.get());
        } else {
            homePanel.showQuestions(bank.questions());
        }
    }

    /**
     * Opens the editor for a new question and saves it with the next free id (FR-65, FR-68).
     */
    @Override
    public void addRequested() {
        if (!admin.isAdmin()) {
            return;
        }
        Popups.QuestionEditor.show(homePanel, null).ifPresent(draft -> {
            try {
                Question added = bank.add(draft);
                activity.recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, added);
                refreshQuestions();
                homePanel.select(added.id());
            } catch (IOException e) {
                saveFailed();
            }
        });
    }

    /**
     * Opens the editor with an existing question and saves the changes (FR-66, FR-68).
     */
    @Override
    public void editRequested(int id) {
        Question existing = bank.questions().stream().filter(q -> q.id() == id).findFirst().orElse(null);
        if (existing == null || !admin.isAdmin()) {
            return;
        }
        Popups.QuestionEditor.show(homePanel, existing).ifPresent(changed -> {
            try {
                bank.update(changed);
                activity.recordQuestion(ActivityLog.Kind.QUESTION_EDITED, existing, changed);
                refreshQuestions();
                homePanel.select(id);
            } catch (IllegalStateException e) {
                Popups.Message.error(homePanel, Assets.Texts.get("admin.levelTooSmall", QuestionBank.MIN_PER_LEVEL,
                        Assets.Texts.level(existing.level())), Assets.Texts.get("admin.levelTooSmallFix"));
            } catch (IOException e) {
                saveFailed();
            }
        });
    }

    /**
     * Deletes a question after confirmation, unless too few questions would remain (FR-67, FR-68).
     */
    @Override
    public void deleteRequested(int id) {
        Question question = bank.questions().stream().filter(q -> q.id() == id).findFirst().orElse(null);
        if (question == null || !admin.isAdmin()) {
            return;
        }
        switch (bank.deleteProblem(id)) {
            case TOO_FEW_TOTAL -> Popups.Message.error(homePanel, Assets.Texts.get("admin.tooFewTotal", QuestionBank.MIN_TOTAL),
                    Assets.Texts.get("admin.tooFewFix"));
            case TOO_FEW_AT_LEVEL -> Popups.Message.error(homePanel, Assets.Texts.get("admin.tooFewLevel",
                    QuestionBank.MIN_PER_LEVEL, Assets.Texts.level(question.level())), Assets.Texts.get("admin.tooFewFix"));
            case ALLOWED -> {
                if (Popups.Message.confirm(homePanel, Assets.Texts.get("admin.confirmDelete", id, question.text()))) {
                    try {
                        bank.delete(id);
                        activity.recordQuestion(ActivityLog.Kind.QUESTION_DELETED, question, null);
                        refreshQuestions();
                    } catch (IOException e) {
                        saveFailed();
                    }
                }
            }
        }
    }

    /**
     * Import: reads the chosen CSV file or Excel workbook, shows what importing it would do and every row with an
     * error, and imports the questions the way the admin chose (add or replace). The bank is saved once (FR-68).
     */
    @Override
    public void importRequested() {
        if (!admin.isAdmin()) {
            return;
        }
        Optional<java.nio.file.Path> file = ImportDialog.chooseImportFile(homePanel);
        if (file.isEmpty()) {
            return;
        }
        // The file is read away from the screen while the reading card shows its name (F28).
        java.nio.file.Path chosen = file.get();
        Runnable reading = homePanel.showReading(chosen.getFileName().toString());
        new javax.swing.SwingWorker<QuestionFile.Contents, Void>() {
            @Override
            protected QuestionFile.Contents doInBackground() throws Exception {
                long started = System.nanoTime();
                QuestionFile.Contents read = QuestionFileCreator.forFile(chosen).load(chosen);
                // A short file is read at once: the card stays a moment, so it is seen.
                long left = READING_AT_LEAST_MS - (System.nanoTime() - started) / 1_000_000;
                if (left > 0) {
                    Thread.sleep(left);
                }
                return read;
            }

            @Override
            protected void done() {
                reading.run();
                try {
                    showImport(chosen, get());
                } catch (java.util.concurrent.ExecutionException e) {
                    if (e.getCause() instanceof QuestionFile.NotAQuestionFileException wrong) {
                        Popups.Message.error(homePanel, Assets.Texts.get("import.notQuestions." + wrong.reason().name()),
                                Assets.Texts.get("import.notQuestionsFix"));
                    } else {
                        Popups.Message.error(homePanel, Assets.Texts.get("import.cannotRead"),
                                Assets.Texts.get("import.cannotReadFix"));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /** How long the reading card shows at least, in milliseconds. */
    private static final long READING_AT_LEAST_MS = 700;

    /**
     * Shows what importing the file that was read would do, and imports it the way the admin chose.
     *
     * @param file     the file
     * @param contents what was read from it
     */
    private void showImport(java.nio.file.Path file, QuestionFile.Contents contents) {
        Optional<java.nio.file.Path> chosenFile = Optional.of(file);
        ImportDialog.show(homePanel, chosenFile.get().getFileName().toString(), contents,
                mode -> bank.planImport(contents.questions(), mode)).ifPresent(plan -> {
            try {
                int added = bank.importQuestions(plan);
                // The questions the import added are the newest of the bank; the log keeps them to show them.
                List<Question> all = bank.questions();
                activity.recordImport(plan.mode() == QuestionBank.ImportMode.REPLACE ? ActivityLog.Kind.BANK_REPLACED
                        : ActivityLog.Kind.QUESTIONS_IMPORTED, String.valueOf(chosenFile.get().getFileName()),
                        all.subList(Math.max(0, all.size() - added), all.size()));
                refreshQuestions();
                homePanel.showDone(added == 1 ? Assets.Texts.get("import.doneOne")
                        : Assets.Texts.get("import.done", added));
                homePanel.showAdded(all.subList(Math.max(0, all.size() - added), all.size()).stream()
                        .map(Question::id).toList(), contents.problems().size(),
                        plan.mode() == QuestionBank.ImportMode.REPLACE);
            } catch (IllegalStateException e) {
                Popups.Message.error(homePanel, Assets.Texts.get("import.tooFewTotal", QuestionBank.MIN_TOTAL),
                        Assets.Texts.get("admin.tooFewFix"));
            } catch (IOException e) {
                saveFailed();
            }
        });
    }

    /**
     * Export: writes every question of the bank to a CSV file or an Excel workbook the admin chooses.
     */
    @Override
    public void exportRequested() {
        exportQuestions(homePanel, line -> {
            homePanel.showDone(line);
            homePanel.showExported(line);
        });
    }

    /**
     * Opens the export of the questions over a screen: first the export window, then the file window; every
     * question of the bank is written to the chosen CSV file or Excel workbook.
     *
     * @param parent a component of the screen the windows open over
     * @param done   told the line that says what was written
     */
    void exportQuestions(java.awt.Component parent, java.util.function.Consumer<String> done) {
        if (!admin.isAdmin()) {
            return;
        }
        // First the export window, in the design of the import window; then where to save, in the chosen format.
        java.util.Map<Game.Level, Long> perLevel = bank.questions().stream()
                .collect(java.util.stream.Collectors.groupingBy(Question::level, java.util.stream.Collectors.counting()));
        ExportDialog.show(parent, perLevel.getOrDefault(Game.Level.EASY, 0L).intValue(),
                        perLevel.getOrDefault(Game.Level.MEDIUM, 0L).intValue(),
                        perLevel.getOrDefault(Game.Level.HARD, 0L).intValue())
                .flatMap(excel -> ImportDialog.chooseExportFile(parent, excel)).ifPresent(file -> {
                    try {
                        bank.export(QuestionFileCreator.forFile(file), file);
                        activity.record(ActivityLog.Kind.QUESTIONS_EXPORTED, bank.questions().size(),
                                file.getFileName());
                        int exported = bank.questions().size();
                        done.accept(exported == 1 ? Assets.Texts.get("export.doneOne", file.getFileName())
                                : Assets.Texts.get("export.done", exported, file.getFileName()));
                    } catch (IOException | IllegalStateException e) {
                        Popups.Message.error(parent, Assets.Texts.get("export.failed"),
                                Assets.Texts.get("export.failedFix"));
                    }
                });
    }

    /**
     * The bank file could not be written; the change was undone by the bank (FR-68).
     */
    private void saveFailed() {
        Popups.Message.error(homePanel, Assets.Texts.get("admin.saveFailed"), Assets.Texts.get("admin.saveFailedFix"));
        refreshQuestions();
    }

    /**
     * Runs slow work off the Swing thread, then hands the result (or an error dialog) back on the Swing thread.
     */
    private <T> void runInBackground(Supplier<T> work, Consumer<T> onResult, Runnable onError) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return work.get();
            }

            @Override
            protected void done() {
                try {
                    onResult.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    onError.run();
                } catch (ExecutionException e) {
                    onError.run();
                    Popups.Message.unexpectedError(loginPanel, e.getCause());
                }
            }
        }.execute();
    }
}
