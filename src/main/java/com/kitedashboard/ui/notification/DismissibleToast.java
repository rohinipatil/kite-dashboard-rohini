package com.kitedashboard.ui.notification;

/** Implemented by all toast popups so NotificationManager can manage them uniformly. */
public interface DismissibleToast {
    void setOnDismiss(Runnable r);
    void startAutoDismiss();
    void dismiss();
    /** Returns pixel width of the toast window (delegates to JWindow.getWidth()). */
    int getWidth();
    void setLocation(int x, int y);
    void setVisible(boolean visible);
}
