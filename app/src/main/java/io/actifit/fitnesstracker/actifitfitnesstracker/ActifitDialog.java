package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.DialogInterface;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ListAdapter;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * The single way the app builds a popup, so every one looks the same: Actifit logo + title +
 * message (or a list / custom view), on the app's night-safe dialog surface, with the button
 * rule from {@link ActifitDialogButtons}:
 *
 * <ul>
 *   <li>main action: {@code setPositiveButton} (right, filled red)</li>
 *   <li>Close / Cancel / No: {@code setNegativeButton}, or {@link Builder#setCloseButton} for the
 *       standard "Close" (left of the main action, or alone at the right when it is the only button)</li>
 *   <li>"Don't show again" or another secondary action: {@code setNeutralButton} (far left, text link)</li>
 * </ul>
 *
 * The builder is a {@link MaterialAlertDialogBuilder}, so items, single/multi choice lists,
 * custom views, listeners and cancelable flags behave exactly as with any AlertDialog.
 */
public final class ActifitDialog {

    private ActifitDialog() {}

    /** A builder with the Actifit look and the logo already set as the icon. */
    public static Builder builder(@NonNull Context context) {
        return new Builder(context);
    }

    public static class Builder extends MaterialAlertDialogBuilder {

        public Builder(@NonNull Context context) {
            super(context, R.style.ThemeOverlay_Actifit_AlertDialog);
            super.setIcon(R.drawable.actifit_logo);
        }

        /** The standard "Close" button (the CLOSE role). A null listener just closes the dialog. */
        public Builder setCloseButton(@Nullable DialogInterface.OnClickListener l) {
            return setNegativeButton(R.string.close_button, l);
        }

        // ---- covariant overrides so calls chain without losing the Builder type ----

        @NonNull @Override public Builder setTitle(@StringRes int titleId) { super.setTitle(titleId); return this; }
        @NonNull @Override public Builder setTitle(@Nullable CharSequence title) { super.setTitle(title); return this; }
        @NonNull @Override public Builder setCustomTitle(@Nullable View customTitleView) { super.setCustomTitle(customTitleView); return this; }
        @NonNull @Override public Builder setMessage(@StringRes int messageId) { super.setMessage(messageId); return this; }
        @NonNull @Override public Builder setMessage(@Nullable CharSequence message) { super.setMessage(message); return this; }
        @NonNull @Override public Builder setIcon(@DrawableRes int iconId) { super.setIcon(iconId); return this; }
        @NonNull @Override public Builder setIcon(@Nullable Drawable icon) { super.setIcon(icon); return this; }
        @NonNull @Override public Builder setView(int layoutResId) { super.setView(layoutResId); return this; }
        @NonNull @Override public Builder setView(@Nullable View view) { super.setView(view); return this; }
        @NonNull @Override public Builder setCancelable(boolean cancelable) { super.setCancelable(cancelable); return this; }

        @NonNull @Override public Builder setPositiveButton(@StringRes int textId, @Nullable DialogInterface.OnClickListener l) { super.setPositiveButton(textId, l); return this; }
        @NonNull @Override public Builder setPositiveButton(@Nullable CharSequence text, @Nullable DialogInterface.OnClickListener l) { super.setPositiveButton(text, l); return this; }
        @NonNull @Override public Builder setNegativeButton(@StringRes int textId, @Nullable DialogInterface.OnClickListener l) { super.setNegativeButton(textId, l); return this; }
        @NonNull @Override public Builder setNegativeButton(@Nullable CharSequence text, @Nullable DialogInterface.OnClickListener l) { super.setNegativeButton(text, l); return this; }
        @NonNull @Override public Builder setNeutralButton(@StringRes int textId, @Nullable DialogInterface.OnClickListener l) { super.setNeutralButton(textId, l); return this; }
        @NonNull @Override public Builder setNeutralButton(@Nullable CharSequence text, @Nullable DialogInterface.OnClickListener l) { super.setNeutralButton(text, l); return this; }

        @NonNull @Override public Builder setItems(int itemsId, @Nullable DialogInterface.OnClickListener l) { super.setItems(itemsId, l); return this; }
        @NonNull @Override public Builder setItems(@Nullable CharSequence[] items, @Nullable DialogInterface.OnClickListener l) { super.setItems(items, l); return this; }
        @NonNull @Override public Builder setAdapter(@Nullable ListAdapter adapter, @Nullable DialogInterface.OnClickListener l) { super.setAdapter(adapter, l); return this; }
        @NonNull @Override public Builder setSingleChoiceItems(int itemsId, int checkedItem, @Nullable DialogInterface.OnClickListener l) { super.setSingleChoiceItems(itemsId, checkedItem, l); return this; }
        @NonNull @Override public Builder setSingleChoiceItems(@Nullable CharSequence[] items, int checkedItem, @Nullable DialogInterface.OnClickListener l) { super.setSingleChoiceItems(items, checkedItem, l); return this; }
        @NonNull @Override public Builder setSingleChoiceItems(@Nullable ListAdapter adapter, int checkedItem, @Nullable DialogInterface.OnClickListener l) { super.setSingleChoiceItems(adapter, checkedItem, l); return this; }
        @NonNull @Override public Builder setSingleChoiceItems(@Nullable Cursor cursor, int checkedItem, @NonNull String labelColumn, @Nullable DialogInterface.OnClickListener l) { super.setSingleChoiceItems(cursor, checkedItem, labelColumn, l); return this; }
        @NonNull @Override public Builder setMultiChoiceItems(int itemsId, @Nullable boolean[] checkedItems, @Nullable DialogInterface.OnMultiChoiceClickListener l) { super.setMultiChoiceItems(itemsId, checkedItems, l); return this; }
        @NonNull @Override public Builder setMultiChoiceItems(@Nullable CharSequence[] items, @Nullable boolean[] checkedItems, @Nullable DialogInterface.OnMultiChoiceClickListener l) { super.setMultiChoiceItems(items, checkedItems, l); return this; }

        @NonNull @Override public Builder setOnCancelListener(@Nullable DialogInterface.OnCancelListener l) { super.setOnCancelListener(l); return this; }
        @NonNull @Override public Builder setOnDismissListener(@Nullable DialogInterface.OnDismissListener l) { super.setOnDismissListener(l); return this; }
        @NonNull @Override public Builder setOnKeyListener(@Nullable DialogInterface.OnKeyListener l) { super.setOnKeyListener(l); return this; }
    }
}
