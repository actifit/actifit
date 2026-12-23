package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.browser.customtabs.CustomTabsIntent;

import com.bumptech.glide.Glide;

import java.util.ArrayList;

public class NotificationEntryAdapter extends ArrayAdapter<NotificationModel> {

    private String currentUser = "";
    private Context ctx;
    private Activity activity;

    public NotificationEntryAdapter(Context context,
            Activity activity,
            ArrayList<NotificationModel> activityEntry) {
        super(context, 0, activityEntry);
        this.ctx = context;
        this.activity = activity;
        SharedPreferences sharedPreferences = context.getSharedPreferences("actifitSets", context.MODE_PRIVATE);
        currentUser = sharedPreferences.getString("actifitUser", "");
        PhishingAccounts.load(context); // refresh @hiveio's phishing list if it is due
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        // Get the data item for this position
        final NotificationModel notifEntry = getItem(position);
        // Check if an existing view is being reused, otherwise inflate the view
        if (convertView == null) {
            convertView = LayoutInflater.from(getContext()).inflate(R.layout.notification_single_entry, parent, false);
        }

        // Lookup view for data population
        LinearLayout entryContainer = convertView.findViewById(R.id.entryContainer);
        TextView entryDate = convertView.findViewById(R.id.entryDate);
        TextView actionTaker = convertView.findViewById(R.id.actionTaker);
        // TextView notifType = convertView.findViewById(R.id.notificationType);
        TextView entryDetails = convertView.findViewById(R.id.entryDetails);
        ImageView actionTakerPic = convertView.findViewById(R.id.actionTakerPic);
        // FrameLayout picFrame = convertView.findViewById(R.id.picFrame);
        Button detailsButton = convertView.findViewById(R.id.entryDetailsBtn);

        // Populate the data into the template view using the data object

        entryDate.setText(Utils.getTimeDifference(notifEntry.date));
        actionTaker.setText(notifEntry.action_taker);
        // from an account on @hiveio's phishing list: the details stay behind the warning
        PhishingAccounts.bindRowText(entryDetails, notifEntry.action_taker, "", notifEntry.details,
                notifEntry.phishingRevealed, v -> {
                    notifEntry.phishingRevealed = !notifEntry.phishingRevealed;
                    notifyDataSetChanged();
                });

        // set proper image
        final String userImgUrl = getContext().getString(R.string.hive_image_host_url).replace("USERNAME",
                notifEntry.action_taker);
        // Picasso.get().load(postEntry.userProfilePic).into(userProfilePic);
        Handler uiHandler = new Handler(Looper.getMainLooper());
        uiHandler.post(() -> {
            // Picasso.with(ctx)
            // load user image
            Glide.with(ctx)
                    .load(userImgUrl)
                    .into(actionTakerPic);
        });

        // Picasso.with(leaderboardContext).load(postEntry.userProfilePic).into(userProfilePic);

        // handle click on user profile
        actionTakerPic.setOnClickListener(view -> openUserAccount(notifEntry.action_taker));

        // handle click on username
        actionTaker.setOnClickListener(view -> openUserAccount(notifEntry.action_taker));

        // associate proper action with button
        // a listed sender's notification leads to their content: no way through to it from here
        detailsButton.setVisibility(PhishingAccounts.isListed(notifEntry.action_taker) ? View.GONE : View.VISIBLE);
        detailsButton.setOnClickListener(arg0 -> {

            // mark as read
            Utils.markNotifRead(ctx, activity, MainActivity.username, notifEntry._id);

            // Friend-management notifications deep-link into the native Friends screen
            // instead of opening the web CustomTab.
            if ("friendship_request".equals(notifEntry.type)
                    || "friendship_acceptance".equals(notifEntry.type)) {
                Intent friendsIntent = new Intent(ctx, FriendsActivity.class);
                friendsIntent.putExtra(FriendsActivity.EXTRA_INITIAL_TAB,
                        "friendship_request".equals(notifEntry.type)
                                ? FriendsActivity.TAB_REQUESTS : FriendsActivity.TAB_FRIENDS);
                ctx.startActivity(friendsIntent);
                return;
            }

            // A gifted gadget (Frosty Friend) or a reward copy (Sleigh Bell, Spotlight Star; #78) is in
            // the market already: open it natively.
            if ("gadget_gift".equals(notifEntry.type) || "gadget_reward".equals(notifEntry.type)) {
                ctx.startActivity(new Intent(ctx, MarketActivity.class));
                return;
            }

            // Arena notifications (results, closing-soon) open the native challenge screen.
            String arenaId = ArenaLogic.challengeIdFromUrl(notifEntry.url);
            if (arenaId != null) {
                Intent arenaIntent = new Intent(ctx, ArenaChallengeActivity.class);
                arenaIntent.putExtra(ArenaChallengeActivity.EXTRA_CHALLENGE_ID, arenaId);
                ctx.startActivity(arenaIntent);
                return;
            }

            // "Badges to claim" links to the own profile's badges: open them natively.
            if (BadgeLogic.isOwnBadgesUrl(notifEntry.url, ctx.getSharedPreferences("actifitSets",
                    Context.MODE_PRIVATE).getString("actifitUser", ""))) {
                ctx.startActivity(ProfileActivity.badgesIntent(ctx));
                return;
            }

            CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder();

            builder.setToolbarColor(ctx.getResources().getColor(R.color.actifitRed));

            // animation for showing and closing fitbit authorization screen
            builder.setStartAnimations(ctx, R.anim.slide_in_right, R.anim.slide_out_left);

            // animation for back button clicks
            builder.setExitAnimations(ctx, android.R.anim.slide_in_left,
                    android.R.anim.slide_out_right);

            CustomTabsIntent customTabsIntent = builder.build();

            customTabsIntent.launchUrl(ctx, Uri.parse(notifEntry.url));

        });
        // Return the completed view to render on screen
        return convertView;
    }

    private void openUserAccount(String username) {
        if (username != null && !username.isEmpty()) {
            // open the native profile screen (was: web CustomTab to actifit.io/<user>)
            Intent intent = new Intent(getContext(), ProfileActivity.class);
            intent.putExtra(ProfileActivity.EXTRA_USERNAME, username);
            getContext().startActivity(intent);
        }
    }
}
