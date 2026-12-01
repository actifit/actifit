package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.DialogInterface;

import java.util.ArrayList;
import java.util.List;

/**
 * The one button rule every Actifit popup follows. Pure Java so it can be unit tested.
 *
 * <pre>
 *   [ Don't show again ]                 [ Close ] [ MAIN ACTION ]
 *     TERTIARY (neutral, text link)      CLOSE (negative)  MAIN (positive, filled red)
 * </pre>
 *
 * A dialog whose only button closes it uses CLOSE ("Close"), so that button always looks the
 * same and sits in the same place (the right edge, since nothing follows it).
 */
public final class ActifitDialogButtons {

    public enum Role {
        /** The far left text link: "Don't show again", "Learn more", "Copy"... */
        TERTIARY,
        /** Close / Cancel / No: right next to the main action, or alone at the right. */
        CLOSE,
        /** The main action, always at the right, filled Actifit red. */
        MAIN
    }

    private ActifitDialogButtons() {}

    /** The AlertDialog slot ({@link DialogInterface#BUTTON_POSITIVE} etc.) a role goes to. */
    public static int whichFor(Role role) {
        switch (role) {
            case MAIN: return DialogInterface.BUTTON_POSITIVE;
            case CLOSE: return DialogInterface.BUTTON_NEGATIVE;
            default: return DialogInterface.BUTTON_NEUTRAL;
        }
    }

    /** The role an AlertDialog slot plays, or null for an unknown slot. */
    public static Role roleFor(int which) {
        switch (which) {
            case DialogInterface.BUTTON_POSITIVE: return Role.MAIN;
            case DialogInterface.BUTTON_NEGATIVE: return Role.CLOSE;
            case DialogInterface.BUTTON_NEUTRAL: return Role.TERTIARY;
            default: return null;
        }
    }

    /**
     * The buttons of a dialog as the user sees them, left to right (in a left-to-right locale;
     * the whole bar mirrors in RTL). AlertDialog lays its slots out neutral, negative, positive.
     */
    public static List<Role> leftToRight(boolean hasMain, boolean hasClose, boolean hasTertiary) {
        List<Role> out = new ArrayList<>(3);
        if (hasTertiary) out.add(Role.TERTIARY);
        if (hasClose) out.add(Role.CLOSE);
        if (hasMain) out.add(Role.MAIN);
        return out;
    }
}
