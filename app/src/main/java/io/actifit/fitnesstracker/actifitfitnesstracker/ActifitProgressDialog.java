package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

/**
 * The app's "please wait" popup, replacing the deprecated platform ProgressDialog. Built with
 * {@link ActifitDialog} so it shares the look of every other popup: an indeterminate progress
 * bar and a message.
 *
 * It keeps ProgressDialog's defaults, so swapping one for the other changes nothing but the
 * look: cancelable with Back and by tapping outside unless the caller says otherwise, and the
 * message can be changed while it shows. hide() keeps the dialog for a later show().
 */
public final class ActifitProgressDialog {

    private final AlertDialog dialog;
    private final TextView messageView;

    public ActifitProgressDialog(@NonNull Context context) {
        ActifitDialog.Builder builder = ActifitDialog.builder(context);
        View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_progress, null);
        messageView = view.findViewById(R.id.dialog_progress_message);
        dialog = builder.setView(view).create();
        dialog.setCanceledOnTouchOutside(true);
    }

    public ActifitProgressDialog setMessage(@Nullable CharSequence message) {
        messageView.setText(message);
        messageView.setVisibility(message == null || message.length() == 0 ? View.GONE : View.VISIBLE);
        return this;
    }

    public ActifitProgressDialog setCancelable(boolean cancelable) {
        dialog.setCancelable(cancelable);
        return this;
    }

    public ActifitProgressDialog setCanceledOnTouchOutside(boolean cancel) {
        dialog.setCanceledOnTouchOutside(cancel);
        return this;
    }

    public ActifitProgressDialog setOnCancelListener(@Nullable DialogInterface.OnCancelListener l) {
        dialog.setOnCancelListener(l);
        return this;
    }

    /**
     * Adds a button in one of the AlertDialog slots (see {@link ActifitDialogButtons}).
     * Must be called before the first show().
     */
    public ActifitProgressDialog setButton(int which, CharSequence text,
                                           @Nullable DialogInterface.OnClickListener l) {
        dialog.setButton(which, text, l);
        return this;
    }

    public void show() { dialog.show(); }

    public void hide() { dialog.hide(); }

    public void dismiss() { dialog.dismiss(); }

    public boolean isShowing() { return dialog.isShowing(); }
}
