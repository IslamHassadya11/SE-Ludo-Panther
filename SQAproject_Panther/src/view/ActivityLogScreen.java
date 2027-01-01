package view;

import model.ActivityLog;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * The place of the Activity Log among the screens of the game. Every time the admin opens the log, it is built again
 * from the entries as they are at that moment, so a login or a change made a minute ago is already in it.
 */
public final class ActivityLogScreen extends JPanel {

    /** What the screen asks of its controller. */
    public interface Listener {

        /** Back was pressed: the admin leaves the log. */
        void activityLogClosed();
    }

    private Listener listener;

    /**
     * Builds the empty place; {@link #showEntries} fills it.
     */
    public ActivityLogScreen() {
        super(new BorderLayout());
        setOpaque(false);
    }

    /**
     * @param listener who is told when the admin leaves the log
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the log with the given entries.
     *
     * @param entries the entries of the log, newest first
     */
    public void showEntries(List<ActivityLog.Entry> entries) {
        removeAll();
        add(new ActivityLogPage(entries, () -> {
            if (listener != null) {
                listener.activityLogClosed();
            }
        }), BorderLayout.CENTER);
        revalidate();
        repaint();
    }
}
