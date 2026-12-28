package io.actifit.fitnesstracker.actifitfitnesstracker;

/**
 * Where LoginActivity goes once the login outcome is known (#219, #222). Kept free of Android
 * types so every combination is covered by LoginRouteTest.
 */
final class LoginRoute {

    /** Who opened login, from the intent extras. */
    enum Caller {
        /** The dashboard or Settings (LoginActivity.EXTRA_FRESH_TASK). */
        DASHBOARD,
        /** A screen that wants the user back once logged in or skipped, e.g. Arena (EXTRA_RETURN). */
        RETURN,
        /** Launcher, notification tap, anything else. */
        OTHER
    }

    enum Next {
        /** Finish login: the screen underneath (dashboard or Arena) is where the user goes. */
        BACK,
        /** A new login: replace every screen of ours with a fresh dashboard for this account. */
        FRESH_DASHBOARD,
        /** Same account, dashboard on display under login: return to it (CLEAR_TOP|SINGLE_TOP). */
        REUSE_DASHBOARD,
        /** Nothing of ours underneath (launcher, another app's task): open a dashboard, as before. */
        NEW_DASHBOARD_ON_TOP
    }

    /**
     * @param caller        who opened login
     * @param ownTaskBelow  login is not its task's root and the task is ours, so one of our screens
     *                      is underneath. False for the launcher and for another app's task, where
     *                      the extras are ignored (the launcher activity is exported).
     * @param signedIn      a user is stored now
     * @param sameAccount   the stored user (or none) is the one stored when login opened, so the
     *                      dashboard underneath is taken to be built for it. Not always true: after
     *                      Arena's RETURN login the dashboard below Arena was built signed out, and
     *                      relies on MainActivity.onResume refreshing it.
     * @param dashboardShowing the dashboard was the screen on display when login opened, so
     *                      returning to it closes nothing but login
     */
    static Next afterLogin(Caller caller, boolean ownTaskBelow, boolean signedIn, boolean sameAccount,
                           boolean dashboardShowing) {
        if (!ownTaskBelow) return Next.NEW_DASHBOARD_ON_TOP;
        switch (caller) {
            case RETURN:
                return Next.BACK;
            case DASHBOARD:
                return signedIn ? Next.FRESH_DASHBOARD : Next.BACK;
            default:
                // a notification tap re-runs login. A changed account gets a fresh dashboard. With the
                // dashboard on display, return to it; over another screen (a post being written)
                // open one on top as before, so that screen and the Back order are kept
                if (!sameAccount) return Next.FRESH_DASHBOARD;
                return dashboardShowing ? Next.REUSE_DASHBOARD : Next.NEW_DASHBOARD_ON_TOP;
        }
    }

    static Caller caller(boolean freshTaskExtra, boolean returnExtra) {
        if (returnExtra) return Caller.RETURN;
        return freshTaskExtra ? Caller.DASHBOARD : Caller.OTHER;
    }

    private LoginRoute() {
    }
}
