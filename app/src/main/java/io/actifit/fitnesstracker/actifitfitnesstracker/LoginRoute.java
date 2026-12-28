package io.actifit.fitnesstracker.actifitfitnesstracker;

/**
 * Where LoginActivity goes once the login outcome is known (#219). Kept free of Android types
 * so every combination is covered by LoginRouteTest.
 */
final class LoginRoute {

    enum Next {
        /** Still signed out (Skip) after a dashboard opened login: return to that dashboard. */
        BACK_TO_DASHBOARD,
        /** Signed in after a dashboard opened login: replace the old dashboard (fresh task). */
        FRESH_DASHBOARD,
        /** Any other caller (launcher, Arena, notifications): open a dashboard on top, as before. */
        NEW_DASHBOARD_ON_TOP
    }

    /**
     * @param freshTaskExtra LoginActivity.EXTRA_FRESH_TASK was set by the caller
     * @param isTaskRoot     login is the root of its task (launcher, or another app started it),
     *                       so there is no dashboard of ours underneath to return to or replace
     * @param signedIn       a user is stored after the login attempt
     */
    static Next afterLogin(boolean freshTaskExtra, boolean isTaskRoot, boolean signedIn) {
        boolean fresh = freshTaskExtra && !isTaskRoot;
        if (fresh && !signedIn) return Next.BACK_TO_DASHBOARD;
        if (fresh) return Next.FRESH_DASHBOARD;
        return Next.NEW_DASHBOARD_ON_TOP;
    }

    private LoginRoute() {
    }
}
