package io.actifit.fitnesstracker.actifitfitnesstracker;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.text.Spanned;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.deepl.api.Translator;
import android.graphics.drawable.Drawable;
import androidx.annotation.Nullable;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.Markwon;
import io.noties.markwon.MarkwonConfiguration;
import io.noties.markwon.html.HtmlPlugin;
import io.noties.markwon.image.glide.GlideImagesPlugin;

public class PostAdapter extends ArrayAdapter<SingleHivePostModel> {

    Context ctx;
    Activity activity;
    ArrayList<SingleHivePostModel> postArray;
    ListView socialView;
    Context socialActivContext;
    ListView commentsList;
    // TextView translationNotice;
    Boolean isComment = false;// flag whether this is a post or a comment
    // Boolean isTranslated = false;
    // Boolean isExpanded = false;
    static JSONArray extraVotesList;
    static Context keyMainContext;
    // obtain an instance of Markwon
    Markwon markwon;
    // Translator translator;
    AiService aiService;

    public int Size() {
        if (postArray != null && postArray.size() > 0) {
            return postArray.size();
        }
        return 0;
    }

    public PostAdapter(Context context, ArrayList<SingleHivePostModel> postArray,
            ListView socialView, Context socialActivContext, Boolean isComment,
            Activity activity) {
        super(context, 0, postArray);
        this.postArray = postArray;
        this.socialView = socialView;
        this.socialActivContext = socialActivContext;
        this.isComment = isComment;
        this.ctx = context;
        this.activity = activity;

        // translate
        // String authKey = ctx.getString(R.string.deepl_api_key);
        // TranslatorOptions options =
        // new TranslatorOptions().; //.setMaxRetries(8).setTimeout(Duration.ofSeconds(
        // 5));
        // this.translator = new Translator(authKey);//, options);
        this.aiService = new AiService(ctx);
        // refresh @hiveio's phishing list if it is due; rows bound before it arrives show as normal
        PhishingAccounts.load(context);

    }

    // Resolve a real AppCompatActivity to host dialogs / obtain a FragmentManager. Casting the
    // static keyMainContext directly (as before) threw ClassCastException for comment votes,
    // where keyMainContext could be a base/application context (e.g. SocialActivity passes
    // getBaseContext()). Prefer the Activity this adapter was built with, then unwrap contexts.
    private AppCompatActivity resolveHostActivity() {
        if (activity instanceof AppCompatActivity) {
            return (AppCompatActivity) activity;
        }
        AppCompatActivity fromCtx = unwrapActivity(ctx);
        if (fromCtx != null) {
            return fromCtx;
        }
        return unwrapActivity(keyMainContext);
    }

    private AppCompatActivity unwrapActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof AppCompatActivity) {
                return (AppCompatActivity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private boolean userNewlyVotedPost(String voter, String permlink) { // int post_id){
        if (extraVotesList != null && extraVotesList.length() > 0) {
            for (int j = 0; j < extraVotesList.length(); j++) {
                try {
                    JSONObject entry = extraVotesList.getJSONObject(j);
                    String entVoter = entry.optString("voter");
                    String permlnk = entry.optString("permlink");
                    // int entPostId = entry.optInt("post_id");

                    // Perform your search or comparison here
                    if (voter.equals(entVoter) && permlink.equals(permlnk)) { // post_id == entPostId) {
                        // Found the desired entry
                        return true;
                    }
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        }
        return false;
    }

    // @RequiresApi(api = Build.VERSION_CODES.O)
    // @SuppressLint("ClickableViewAccessibility")

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        try {

            // ctx = getContext();

            // Get the data item for this position
            final SingleHivePostModel postEntry = getItem(position);
            // Check if an existing view is being reused, otherwise inflate the view
            if (convertView == null) {
                convertView = LayoutInflater.from(ctx).inflate(R.layout.post_entry, parent, false);
            }

            // Lookup view for data population

            CardView entryContainer = convertView.findViewById(R.id.entryContainer);
            TextView title = convertView.findViewById(R.id.title);
            // TextView body = convertView.findViewById(R.id.body);
            // TextView permlink = convertView.findViewById(R.id.permlink);
            TextView author = convertView.findViewById(R.id.author);
            final ImageView userProfilePic = convertView.findViewById(R.id.author_pic);
            TextView date = convertView.findViewById(R.id.date);

            // tapping the author avatar or name opens their native profile
            View.OnClickListener openAuthorProfile = v -> {
                if (postEntry.author != null && !postEntry.author.isEmpty()) {
                    Intent profileIntent = new Intent(ctx, ProfileActivity.class);
                    profileIntent.putExtra(ProfileActivity.EXTRA_USERNAME, postEntry.author);
                    profileIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(profileIntent);
                }
            };
            userProfilePic.setOnClickListener(openAuthorProfile);
            author.setOnClickListener(openAuthorProfile);
            final RelativeLayout carouselContainer = convertView.findViewById(R.id.image_carousel_container);
            final RecyclerView imageCarousel = convertView.findViewById(R.id.image_carousel);
            final TextView imageCounter = convertView.findViewById(R.id.image_counter);
            final ImageView carouselPrev = convertView.findViewById(R.id.carousel_prev);
            final ImageView carouselNext = convertView.findViewById(R.id.carousel_next);
            final LinearLayout dotsContainer = convertView.findViewById(R.id.dots_container);

            // MarkedView mdView = convertView.findViewById(R.id.md_view);
            TextView upvoteCount = convertView.findViewById(R.id.upvote_count);
            TextView commentCount = convertView.findViewById(R.id.comment_count);
            Button expandButton = convertView.findViewById(R.id.expand_button);
            Button retractButton = convertView.findViewById(R.id.retract_button);
            TextView afitRewards = convertView.findViewById(R.id.afit_rewards);
            ImageView afitLogo = convertView.findViewById(R.id.afit_logo);
            TextView payoutVal = convertView.findViewById(R.id.payout_val);
            TextView activityType = convertView.findViewById(R.id.activity_type_list);
            TextView activityCount = convertView.findViewById(R.id.activity_count);
            LinearLayout activityTypeContainer = convertView.findViewById(R.id.activity_type_container);
            LinearLayout activityCountContainer = convertView.findViewById(R.id.activity_count_container);
            Button shareSocialButton = convertView.findViewById(R.id.share_social);
            Button commentButton = convertView.findViewById(R.id.comment_button);
            Button upvoteButton = convertView.findViewById(R.id.upvote_button);
            Button replyButton = convertView.findViewById(R.id.reply_button);
            // translationNotice = convertView.findViewById(R.id.translation_notice_lbl);
            TextView translateBtn = convertView.findViewById(R.id.translate);
            RelativeLayout progressBarBody = convertView.findViewById(R.id.progressBarBody);

            // TextView threadType = convertView.findViewById(R.id.threadType);
            ImageView threadTypeImage = convertView.findViewById(R.id.threadTypeImage);

            if (postEntry != null && postEntry.isThread) {
                // threadType.setVisibility(VISIBLE);
                // threadType.setText(postEntry.threadType);
                // threadImage.setIcon(getResources().getDrawable(R.drawable.actifit_logo));
                if (postEntry.threadType.equals(ctx.getString(R.string.peakd_snaps_account))) {
                    threadTypeImage.setImageDrawable(ctx.getResources().getDrawable(R.drawable.peakd));
                } else if (postEntry.threadType.equals(ctx.getString(R.string.ecency_waves_account))) {
                    threadTypeImage.setImageDrawable(ctx.getResources().getDrawable(R.drawable.ecency));
                } else if (postEntry.threadType.equals(ctx.getString(R.string.leo_threads_account))) {
                    threadTypeImage.setImageDrawable(ctx.getResources().getDrawable(R.drawable.inleo));
                }
                // }else{
                // threadType.setVisibility(GONE);
            }

            TextView body = convertView.findViewById(R.id.body);

            author.setText('@' + postEntry.author);

            commentsList = convertView.findViewById(R.id.comments_list);

            // whether the chain data already reflects this user's vote
            boolean alreadyVotedOnChain = postEntry.active_votes != null
                    && Utils.userVotedPost(MainActivity.username, postEntry.active_votes, postEntry.permlink);
            // only treat as an optimistic "extra" vote if the chain hasn't caught up yet — otherwise
            // the +1 below double-counts once comments are re-fetched with the vote already included
            boolean isExtraVote = !alreadyVotedOnChain
                    && userNewlyVotedPost(MainActivity.username, postEntry.permlink); // postEntry.post_id);

            // check if user has voted for this post
            if (alreadyVotedOnChain || isExtraVote) {
                // upvoteButton.setBackgroundColor(getContext().getResources().getColor(R.color.actifitDarkGreen));
                upvoteButton.setTextColor(getContext().getResources().getColor(R.color.actifitDarkGreen));
            } else {
                // upvoteButton.setBackgroundColor(getContext().getResources().getColor(R.color.actifitRed));
                upvoteButton.setTextColor(getContext().getResources().getColor(R.color.text_on_actifit_red));
            }

            if (postEntry.commentsExpanded) {
                commentsList.setVisibility(VISIBLE);
                // Re-attach the nested comment adapter on every rebind of an expanded row.
                // Previously getView only restored visibility, so after the outer adapter was
                // reset (e.g. by the post-vote refresh) an expanded panel showed blank until the
                // user toggled it closed/open. Re-using the already-loaded postEntry.comments
                // avoids a network refetch, and rebuilding the adapter also prevents a recycled
                // row from showing another post's comments.
                if (postEntry.comments != null && !postEntry.comments.isEmpty()) {
                    commentsList.setAdapter(new PostAdapter(ctx, postEntry.comments,
                            socialView, socialActivContext, true, activity));
                }
                if (!this.isComment) {
                    expandButton.setVisibility(GONE);
                    retractButton.setVisibility(VISIBLE);
                }

            } else {
                commentsList.setVisibility(GONE);
                if (!this.isComment) {
                    expandButton.setVisibility(VISIBLE);
                    retractButton.setVisibility(GONE);
                }
            }

            /*
             * if (postEntry.isTranslated){
             * translationNotice.setVisibility(VISIBLE);
             * }else{
             * translationNotice.setVisibility(GONE);
             * }
             */

            View finalConvertView = convertView;

            replyButton.setOnClickListener(view -> {

                if (MainActivity.username == null || MainActivity.username.isEmpty()) {
                    Toast.makeText(ctx, ctx.getString(R.string.username_missing), Toast.LENGTH_LONG).show();
                    return;
                }

                // show and highlight reply box
                // test fetching hive global properties
                // grabHiveGlobProperties();
                // open modal for voting, passing the currently selected post/comment for vote
                // AlertDialog.Builder voteDialogBuilder = new AlertDialog.Builder(new
                // ContextThemeWrapper(ctx, R.style.Theme_AppCompat_Dialog));//(ctx);

                // need a real host Activity — initiating under a base/application context
                // crashes the app (ClassCastException), which happened for replies on comments
                AppCompatActivity replyHost = resolveHostActivity();
                if (replyHost == null || replyHost.getSupportFragmentManager().isDestroyed()) {
                    Toast.makeText(ctx, ctx.getString(R.string.comment_error), Toast.LENGTH_LONG).show();
                    return;
                }
                PostAdapter.keyMainContext = replyHost;

                CommentModalDialogFragment dialogFragment = CommentModalDialogFragment.newInstance(postEntry);
                dialogFragment.show(replyHost.getSupportFragmentManager(), "comment_modal");

            });

            upvoteButton.setOnClickListener(view -> {
                if (MainActivity.username == null || MainActivity.username.length() < 1) {
                    Toast.makeText(ctx, ctx.getString(R.string.username_missing), Toast.LENGTH_LONG).show();
                    return;
                }
                AppCompatActivity hostActivity = resolveHostActivity();
                if (hostActivity == null || hostActivity.getSupportFragmentManager().isDestroyed()) {
                    Toast.makeText(ctx, ctx.getString(R.string.vote_error), Toast.LENGTH_LONG).show();
                    return;
                }
                // keep the static context valid for downstream usages (e.g. voters-list dialog)
                PostAdapter.keyMainContext = hostActivity;
                VoteModalDialogFragment dialogFragment = new VoteModalDialogFragment(hostActivity,
                        postEntry,
                        extraVotesList, socialView);
                dialogFragment.show(hostActivity.getSupportFragmentManager(), "vote_modal");
            });

            commentButton.setOnClickListener(view -> {
                // if it is already visible, hide it
                commentsList = finalConvertView.findViewById(R.id.comments_list);
                if (commentsList.getVisibility() == VISIBLE) {
                    commentsList.setVisibility(GONE);
                    postEntry.commentsExpanded = false;
                } else {
                    // show loader

                    ProgressBar loader = finalConvertView.findViewById(R.id.loader);
                    Thread thread = new Thread(() -> {
                        // load data
                        activity.runOnUiThread(() -> loader.setVisibility(VISIBLE));
                        postEntry.comments = loadComments(postEntry);

                        PostAdapter commentAdapter = new PostAdapter(ctx, postEntry.comments,
                                socialView, socialActivContext, true, activity);
                        activity.runOnUiThread(() -> {
                            commentsList.setAdapter(commentAdapter);
                            commentsList.setVisibility(VISIBLE);
                            postEntry.commentsExpanded = true;

                            loader.setVisibility(GONE);
                        });
                    });
                    thread.start();

                }
            });

            shareSocialButton.setOnClickListener(view -> shareSocial(postEntry));

            TextView payoutIcon = convertView.findViewById(R.id.payout_icon);
            payoutIcon.setOnClickListener(
                    view -> Toast.makeText(ctx, ctx.getString(R.string.payout_details), Toast.LENGTH_SHORT).show());

            payoutVal.setOnClickListener(view -> Toast
                    .makeText(ctx, ctx.getString(R.string.hive_payout_details), Toast.LENGTH_SHORT).show());

            afitRewards.setOnClickListener(view -> Toast
                    .makeText(ctx, ctx.getString(R.string.afit_payout_details), Toast.LENGTH_SHORT).show());

            expandButton.setOnClickListener(view -> {
                // the phishing list arrived after this row was drawn: redraw it with the warning
                if (PhishingAccounts.isListed(postEntry.author)) {
                    notifyDataSetChanged();
                    return;
                }
                if (expandButton.getVisibility() == VISIBLE) {
                    expandPost(expandButton, retractButton, carouselContainer, postEntry,
                            body, progressBarBody);
                } else {
                    retractPost(expandButton, retractButton, carouselContainer, postEntry,
                            body, progressBarBody);
                }
            });

            retractButton.setOnClickListener(view -> retractPost(expandButton, retractButton,
                    carouselContainer, postEntry, body, progressBarBody));

            translateBtn.setOnClickListener((View v) -> {
                if (PhishingAccounts.isListed(postEntry.author)) {
                    notifyDataSetChanged(); // as for expand above
                    return;
                }
                handleTranslation(postEntry, body, progressBarBody, activity);// , translationNotice);

            });

            // Populate the data into the template view using the data object

            // checkmark
            String checkMark = "&#10003;";// "&#9989;";//"✅";
            // String xMark = "&#10006;";//"&#10060;";//"❌";
            String hourglass = "&#8987;";
            int colorSuccess = ctx.getResources().getColor(R.color.actifitDarkGreen);
            int colorPending = ctx.getResources().getColor(R.color.actifitRed);

            // map post content
            title.setText(postEntry.title);
            // permlink.setText(postEntry.permlink);

            // to be used when setting value upon content retract
            // final String finalShortenedContent = displayContent;

            try {
                String activityTypeStr = postEntry.getActivityType();
                activityType.setText(activityTypeStr);
                if (activityTypeStr == "") {
                    activityTypeContainer.setVisibility(GONE);
                } else {
                    activityTypeContainer.setVisibility(VISIBLE);
                }

                String activityCountStr = postEntry.getActivityCount(true);

                if (Objects.equals(activityCountStr, "")) {
                    activityCountContainer.setVisibility(GONE);
                } else {
                    activityCountContainer.setVisibility(VISIBLE);

                    // only display AFIT rewards on content with activity count
                    // afitRewards.setText (Html.fromHtml(postEntry.afitRewards+" AFIT" +
                    // (postEntry.afitRewards>0?checkMark:hourglass)));
                    afitRewards.setText(Html.fromHtml(postEntry.afitRewards + " AFIT"));

                    // also adjust formatting of activity count
                    String activityCountStrNfmt = postEntry.getActivityCount(false);
                    int actiCountNo = Integer.parseInt(activityCountStrNfmt);
                    activityCount.setText(activityCountStr);
                    if (actiCountNo >= 10000) {
                        activityCount.setTextColor(getContext().getResources().getColor(R.color.actifitDarkGreen));
                    } else if (actiCountNo >= 5000) {
                        activityCount.setTextColor(getContext().getResources().getColor(R.color.actifitRed));
                    } else {
                        activityCount
                                .setTextColor(getContext().getResources().getColor(android.R.color.tab_indicator_text));
                    }

                }

                payoutVal.setText(
                        Html.fromHtml(grabPostPayout(postEntry) + (isPaid(postEntry) ? checkMark : hourglass)));

                if (isPaid(postEntry)) {
                    payoutVal.setTextColor(colorSuccess);
                } else {
                    payoutVal.setTextColor(colorPending);
                }
            } catch (Exception ee) {
                ee.printStackTrace();
            }

            date.setText(Utils.getTimeDifference(postEntry.created));
            int voteCount = (postEntry.active_votes != null) ? postEntry.active_votes.length() : 0;
            if (isExtraVote) {
                voteCount += 1;
            }
            upvoteCount.setText(voteCount + "");
            commentCount.setText(postEntry.children + "");

            // profile pic
            final String userImgUrl = ctx.getString(R.string.hive_image_host_url).replace("USERNAME", postEntry.author);
            Handler uiHandler = new Handler(Looper.getMainLooper());
            uiHandler.post(() -> {
                // load user image
                Glide.with(ctx)
                        .load(userImgUrl)
                        .placeholder(R.drawable.default_pic)
                        .error(R.drawable.default_pic)
                        .into(userProfilePic);
            });

            // mdView.setMDText(finalShortenedContent);
            // parse markdown and create styled text

            this.markwon = Markwon.builder(ctx)
                    // .usePlugin(ImagesPlugin.create())
                    // support HTML
                    .usePlugin(HtmlPlugin.create())

                    // for handling link clicks
                    .usePlugin(new AbstractMarkwonPlugin() {
                        @Override
                        public void configureConfiguration(MarkwonConfiguration.Builder builder) {
                            builder.linkResolver((view, link) -> {
                                // react to link click here

                                // Create an Intent to open the URL in an external browser
                                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                                // Verify that there's an app available to handle this intent
                                if (intent.resolveActivity(view.getContext().getPackageManager()) != null) {
                                    view.getContext().startActivity(intent);
                                }
                            });
                        }
                    })

                    // handle images via available Glide
                    .usePlugin(GlideImagesPlugin.create(ctx))
                    .build();

            // if (this.isComment){
            // expand to fit
            ViewGroup.LayoutParams layoutParams = body.getLayoutParams();
            layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;

            body.setLayoutParams(layoutParams);
            // }

            renderContent(postEntry, body, progressBarBody);// , translationNotice);

            /*
             * final Spanned markdown = markwon.toMarkdown(finalShortenedContent);
             * // use it on a TextView
             * markwon.setParsedMarkdown(body, markdown);
             */

            // show comment content
            /*
             * PostAdapter commentAdapter = new PostAdapter(ctx, postEntry.comments,
             * socialView, this.socialActivContext, false);
             * 
             * // Execute UI-related code on the main thread
             * commentsList = convertView.findViewById(R.id.comments_list);
             * commentsList.setAdapter(commentAdapter);
             * commentsList.setMinimumHeight(200);
             * 
             * 
             * commentsList.setVisibility(View.VISIBLE);
             */
            commentsList = convertView.findViewById(R.id.comments_list);

            // ensure proper scrollability under each post/comment/subcomment list
            commentsList.setOnTouchListener((v, event) -> {
                ListView parentListView = Utils.findParentListView(v);
                if (parentListView != null) {
                    int action = event.getActionMasked();

                    switch (action) {
                        case MotionEvent.ACTION_DOWN:
                            // Disable parent ListView scrolling on touch down
                            parentListView.requestDisallowInterceptTouchEvent(true);
                            break;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            // Enable parent ListView scrolling on touch up or cancel
                            parentListView.requestDisallowInterceptTouchEvent(false);
                            break;
                    }
                }
                // Handle touch events for the nested ListView
                return false;
            });

            // only show this under no comments to save phone space
            if (!this.isComment) {
                // show title
                title.setVisibility(VISIBLE);
                afitRewards.setVisibility(VISIBLE);

                ArrayList<String> imagesList = postEntry.imagesList;

                if (imagesList.size() > 0) {
                    carouselContainer.setVisibility(VISIBLE);
                    PostImageCarouselAdapter carouselAdapter = new PostImageCarouselAdapter(ctx, imagesList);
                    imageCarousel.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false));
                    imageCarousel.setAdapter(carouselAdapter);

                    // clear previous snap helpers if any (since views are recycled)
                    imageCarousel.setOnFlingListener(null);
                    new PagerSnapHelper().attachToRecyclerView(imageCarousel);

                    // Restore position
                    imageCarousel.scrollToPosition(postEntry.currentImageIndex);

                    if (imagesList.size() > 1) {
                        imageCounter.setVisibility(VISIBLE);
                        imageCounter.setText((postEntry.currentImageIndex + 1) + " / " + imagesList.size());

                        // Initialize dots
                        dotsContainer.removeAllViews();
                        dotsContainer.setVisibility(VISIBLE);
                        final ImageView[] dots = new ImageView[imagesList.size()];
                        for (int i = 0; i < imagesList.size(); i++) {
                            dots[i] = new ImageView(ctx);
                            dots[i].setImageDrawable(ctx.getResources().getDrawable(R.drawable.indicator_selector));
                            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                            );
                            params.setMargins(8, 0, 8, 0);
                            dotsContainer.addView(dots[i], params);
                        }
                        // Set selected dot
                        if (postEntry.currentImageIndex < dots.length) {
                            dots[postEntry.currentImageIndex].setSelected(true);
                        }

                        // Arrow visibility
                        carouselPrev.setVisibility(postEntry.currentImageIndex == 0 ? GONE : VISIBLE);
                        carouselNext.setVisibility(postEntry.currentImageIndex == imagesList.size() - 1 ? GONE : VISIBLE);

                        // Clear previous listeners to avoid multiple updates on recycled views
                        imageCarousel.clearOnScrollListeners();

                        imageCarousel.addOnScrollListener(new RecyclerView.OnScrollListener() {
                            @Override
                            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                                super.onScrolled(recyclerView, dx, dy);
                                LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
                                if (layoutManager != null) {
                                    int position = layoutManager.findFirstVisibleItemPosition();
                                    if (position != RecyclerView.NO_POSITION) {
                                        postEntry.currentImageIndex = position;
                                        imageCounter.setText((position + 1) + " / " + imagesList.size());

                                        // Update dots
                                        for (int i = 0; i < imagesList.size(); i++) {
                                            dots[i].setSelected(i == position);
                                        }

                                        // Update arrows
                                        carouselPrev.setVisibility(position == 0 ? GONE : VISIBLE);
                                        carouselNext.setVisibility(position == imagesList.size() - 1 ? GONE : VISIBLE);
                                    }
                                }
                            }
                        });

                        carouselPrev.setOnClickListener(v -> {
                            int currentPos = ((LinearLayoutManager) imageCarousel.getLayoutManager()).findFirstVisibleItemPosition();
                            if (currentPos > 0) {
                                imageCarousel.smoothScrollToPosition(currentPos - 1);
                            }
                        });

                        carouselNext.setOnClickListener(v -> {
                            int currentPos = ((LinearLayoutManager) imageCarousel.getLayoutManager()).findFirstVisibleItemPosition();
                            if (currentPos < imagesList.size() - 1) {
                                imageCarousel.smoothScrollToPosition(currentPos + 1);
                            }
                        });

                    } else {
                        imageCounter.setVisibility(GONE);
                        dotsContainer.setVisibility(GONE);
                        carouselPrev.setVisibility(GONE);
                        carouselNext.setVisibility(GONE);
                    }
                } else {
                    carouselContainer.setVisibility(GONE);
                }

                afitLogo.setVisibility(VISIBLE);
            } else {
                // hide post only sections
                carouselContainer.setVisibility(GONE);
                title.setVisibility(GONE);
                afitRewards.setVisibility(GONE);
                expandButton.setVisibility(GONE);
                afitLogo.setVisibility(GONE);
            }

            ScaleAnimation scaler;
            scaler = new ScaleAnimation(1f, 0.8f, 1f, 0.8f, Animation.RELATIVE_TO_SELF, 0.5f,
                    Animation.RELATIVE_TO_SELF, 0.5f);
            scaler.setDuration(500);
            scaler.setRepeatMode(Animation.REVERSE);
            scaler.setRepeatCount(Animation.INFINITE);

            /*
             * mainImage.setOnClickListener(view -> {
             * if (expandButton.getVisibility() == View.VISIBLE) {
             * expandPost(expandButton, retractButton, mdView, mainImage, postEntry);
             * }else{
             * retractPost(expandButton, retractButton, mdView, mainImage,
             * finalShortenedContent);
             * }
             * });
             * 
             * mdView.setOnClickListener(view -> {
             * if (expandButton.getVisibility() == View.VISIBLE) {
             * expandPost(expandButton, retractButton, mdView, mainImage, postEntry);
             * }else{
             * retractPost(expandButton, retractButton, mdView, mainImage,
             * finalShortenedContent);
             * }
             * });
             */

        } catch (Exception exp) {
            exp.printStackTrace();
        }
        // after the try, so it still runs when binding failed part-way: it overrides the body,
        // images and buttons set up above
        if (convertView != null && position < getCount()) applyPhishingGuard(convertView, getItem(position));
        // Return the completed view to render on screen
        return convertView;
    }

    ArrayList<SingleHivePostModel> loadComments(SingleHivePostModel postEntry) {
        HiveRequests hiveReq = new HiveRequests(ctx);
        ArrayList<SingleHivePostModel> commentList = new ArrayList<>();
        // Thread thread = new Thread(() -> {
        try {
            JSONObject params = new JSONObject();
            params.put("author", postEntry.author);
            params.put("permlink", postEntry.permlink);
            JSONArray result = hiveReq.getComments(params);
            for (int i = 0; i < result.length(); i++) {
                // comments are basically like posts under hive
                SingleHivePostModel commentEntry = new SingleHivePostModel((result.getJSONObject(i)), ctx);
                commentList.add(commentEntry);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return commentList;
        // });
        // thread.start();

    }

    void shareSocial(SingleHivePostModel postEntry) {
        Intent sharingIntent = new Intent(Intent.ACTION_SEND);
        sharingIntent.setType("text/plain");
        sharingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String shareSubject = ctx.getString(R.string.post_title_other);
        String shareBody = ctx.getString(R.string.post_description);
        shareBody += ctx.getString(R.string.post_title_other) + " " + ctx.getString(R.string.actifit_url)
                + postEntry.author + "/" + postEntry.permlink;

        sharingIntent.putExtra(Intent.EXTRA_SUBJECT, shareSubject);
        sharingIntent.putExtra(Intent.EXTRA_TEXT, shareBody);

        socialActivContext.startActivity(Intent.createChooser(sharingIntent, ctx.getString(R.string.share_via)));

    }

    void expandPost(Button expandButton, Button retractButton, // MarkedView mdView,
            RelativeLayout carouselContainer, SingleHivePostModel postEntry,
            TextView body, RelativeLayout progressBarBody) {
        // expand text visibility
        expandButton.setVisibility(GONE);
        retractButton.setVisibility(VISIBLE);
        postEntry.isExpanded = true;
        // mdView.setMDText(Utils.sanitizeContent(postEntry.body, true));

        // body.setText(mdView.text);

        // parse markdown and create styled text
        /*
         * String textToUse = postEntry.body;
         * if (postEntry.isTranslated){
         * textToUse = postEntry.translatedText;
         * }
         */
        renderContent(postEntry, body, progressBarBody);// , translationNotice);

        /*
         * ViewGroup.LayoutParams layoutParams = body.getLayoutParams();
         * layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
         * 
         * body.setLayoutParams(layoutParams);
         */
        // mdView.setMinimumHeight(700);

        carouselContainer.setVisibility(GONE);
    }

    void retractPost(Button expandButton, Button retractButton, // MarkedView mdView,
            RelativeLayout carouselContainer, SingleHivePostModel postEntry,
            TextView body, RelativeLayout progressBarBody) {
        // retract text visibility
        expandButton.setVisibility(VISIBLE);
        retractButton.setVisibility(GONE);
        postEntry.isExpanded = false;

        // maintain current position after close
        int currentPosition = socialView.getFirstVisiblePosition();
        View v = socialView.getChildAt(0);
        int topOffset = (v == null) ? 0 : v.getTop();

        // Restore the scroll position
        socialView.setSelectionFromTop(currentPosition, topOffset);

        // mdView.setMDText(finalShortenedContent);
        renderContent(postEntry, body, progressBarBody);// , translationNotice);

        carouselContainer.setVisibility(VISIBLE);
    }

    void handleTranslation(SingleHivePostModel postEntry, TextView body,
            RelativeLayout progressBarBody, Activity activity) {// , TextView _translationNotice){

        if (!postEntry.isTranslated) {
            progressBarBody.setVisibility(VISIBLE);
            body.setVisibility(GONE);
            // _translationNotice.setVisibility(VISIBLE);
            // if (translatedBody.getVisibility() == View.GONE) {
            Thread thread = new Thread(() -> {
                if (postEntry.translatedText.isEmpty()) {
                    aiService.translatePost(postEntry.author, postEntry.permlink, new AiService.TextResponseCallback() {
                        @Override
                        public void onSuccess(String translatedText) {
                            activity.runOnUiThread(() -> {
                                Log.d("GeminiTranslation", "translatedText: " + translatedText);
                                postEntry.translatedText = translatedText != null ? translatedText.trim() : "";
                                postEntry.isTranslated = true;
                                // FIX: When a new translation is received, force the post to be expanded.
                                // postEntry.isExpanded = true;

                                activity.runOnUiThread(() -> {
                                    renderContent(postEntry, body, progressBarBody);// , _translationNotice);

                                });
                                // translatingPermlinks.remove(postEntry.permlink);
                                notifyDataSetChanged(); // Refresh the whole list to update button states and layout
                            });
                        }

                        @Override
                        public void onFailure(String errorMessage) {
                            activity.runOnUiThread(() -> {
                                Log.e("GeminiTranslation", "Translation failed via AiService: " + errorMessage);
                                Toast.makeText(ctx, errorMessage, Toast.LENGTH_SHORT).show(); // e.g. log in again, daily limit
                                postEntry.isTranslated = false;
                                // translatingPermlinks.remove(postEntry.permlink);
                                notifyDataSetChanged(); // Refresh to hide progress bar
                            });
                        }
                    });

                    /*
                     * try {
                     * 
                     * String result = "";
                     * 
                     * result = translator.translateText(postEntry.body, null, "EN-US").getText();
                     * postEntry.translatedText = result;
                     * postEntry.isTranslated = true;
                     * } catch (DeepLException e) {
                     * Log.e(MainActivity.TAG, "deepl exception" + e.getMessage());
                     * } catch (InterruptedException e) {
                     * Log.e(MainActivity.TAG, "deepl InterruptedException" + e.getMessage());
                     * }
                     */
                } else {
                    postEntry.isTranslated = true;
                    activity.runOnUiThread(() -> {
                        renderContent(postEntry, body, progressBarBody);// , _translationNotice);

                    });
                }
            });
            thread.start();
        } else {
            postEntry.isTranslated = false;
            // _translationNotice.setVisibility(GONE);
            /*
             * if (retractButton.getVisibility() == VISIBLE) {
             * expandPost(expandButton, retractButton, mainImage, postEntry, body);
             * }else{
             * retractPost(expandButton, retractButton, mainImage, finalShortenedContent,
             * body);
             * }
             */
            activity.runOnUiThread(() -> {
                renderContent(postEntry, body, progressBarBody);// , _translationNotice);
            });
            /*
             * translatedBody.setVisibility(View.GONE);
             * body.setVisibility(View.VISIBLE);
             */
            notifyDataSetChanged();
        }
    }

    // Author on @hiveio's phishing list: the body, images, expand and translate give way to a
    // warning, and the text is shown only on request, as plain text with its addresses broken.
    private void applyPhishingGuard(View row, SingleHivePostModel postEntry) {
        View guard = row.findViewById(R.id.phishing_guard);
        boolean flagged = postEntry != null && PhishingAccounts.isListed(postEntry.author);
        row.findViewById(R.id.translate).setVisibility(flagged ? GONE : VISIBLE);
        if (!flagged) {
            guard.setVisibility(GONE);
            return;
        }
        guard.setVisibility(VISIBLE);
        // activity type comes from the post's own metadata, so it could carry a scam address too
        for (int id : new int[]{R.id.body, R.id.progressBarBody, R.id.image_carousel_container,
                R.id.expand_button, R.id.retract_button, R.id.activity_type_container}) {
            row.findViewById(id).setVisibility(GONE);
        }
        ((TextView) row.findViewById(R.id.title)).setText(PhishingAccounts.plainText(postEntry.title));

        TextView notice = row.findViewById(R.id.phishing_notice);
        TextView text = row.findViewById(R.id.phishing_text);
        Button toggle = row.findViewById(R.id.phishing_toggle);
        notice.setText(ctx.getString(R.string.phishing_hidden_notice, postEntry.author));
        Runnable show = () -> {
            boolean revealed = postEntry.phishingRevealed;
            if (revealed && postEntry.phishingPlainText == null) {
                postEntry.phishingPlainText = PhishingAccounts.plainText(
                        postEntry.rawBody != null ? postEntry.rawBody : postEntry.body);
            }
            text.setText(revealed ? postEntry.phishingPlainText : "");
            text.setVisibility(revealed ? VISIBLE : GONE);
            toggle.setText(revealed ? R.string.phishing_hide_text : R.string.phishing_show_text);
        };
        show.run();
        toggle.setOnClickListener(v -> {
            postEntry.phishingRevealed = !postEntry.phishingRevealed;
            show.run();
        });
    }

    void renderContent(SingleHivePostModel postEntry, TextView body, RelativeLayout progressBarBody) {// , TextView
                                                                                                      // translationNotice){
        if (PhishingAccounts.isListed(postEntry.author)) {
            // the guard shows instead; never render this author's markdown, links or images
            body.setVisibility(GONE);
            progressBarBody.setVisibility(GONE);
            return;
        }
        String finalText = postEntry.shortBody;
        if (this.isComment || postEntry.isExpanded) {
            finalText = postEntry.body;
        }
        if (postEntry.isTranslated) {
            // translationNotice.setVisibility(VISIBLE);
            if (this.isComment || postEntry.isExpanded) {
                finalText = postEntry.translatedText;
            } else {
                finalText = postEntry.getTrimmedTranslatedContent();
            }
        }
        // finalText += "ttt";

        String sanitizedText = Utils.sanitizeContent(finalText, true);
        String processedText = convertImageLinksToMarkdown(sanitizedText);
        // processedText = convertYouTubeLinksToEmbed(processedText);
        Spanned markdown = markwon.toMarkdown(processedText);

        // Use it on a TextView
        /*
         * markwon.setParsedMarkdown(body, markdown);
         * body.setVisibility(VISIBLE);
         * progressBarBody.setVisibility(GONE);
         * 
         * String processedText = convertImageLinksToMarkdown(finalText); // Detect &
         * format image URLs
         * Spanned markdown = markwon.toMarkdown(Utils.sanitizeContent(processedText,
         * true));
         */

        // Convert image links to actual images
        // SpannableString spannableString = new SpannableString(markdown);
        // detectAndConvertImageLinks(body, spannableString, ctx);

        // use it on a TextView
        markwon.setParsedMarkdown(body, markdown);
        body.setVisibility(VISIBLE);
        progressBarBody.setVisibility(GONE);
    }

    private Boolean isPaid(SingleHivePostModel postEntry) {
        if (postEntry != null) {
            return postEntry.is_paidout;
        }
        return false;
    }

    private String grabPostPayout(SingleHivePostModel postEntry) {
        if (postEntry.total_payout_value != null &&
                Double.parseDouble(postEntry.total_payout_value.replaceAll("[^\\d.]", "")) != 0)
            return postEntry.total_payout_value;
        if (postEntry.author_payout_value != null &&
                Double.parseDouble(postEntry.author_payout_value.replaceAll("[^\\d.]", "")) != 0)
            return postEntry.author_payout_value;
        if (postEntry.pending_payout_value != null &&
                Double.parseDouble(postEntry.pending_payout_value.replaceAll("[^\\d.]", "")) != 0)
            return postEntry.pending_payout_value;
        return "0.0";
    }

    private String convertImageLinksToMarkdown(String text) {
        // regex to find raw image URLs that are not already part of a markdown or html tag
        Pattern pattern = Pattern.compile("(?<![\"'(])(https?://\\S+?\\.(jpg|jpeg|png|gif))(?![^<]*>)");
        Matcher matcher = pattern.matcher(text);
        StringBuffer modifiedText = new StringBuffer();

        while (matcher.find()) {
            String imageUrl = matcher.group();
            matcher.appendReplacement(modifiedText, "![](" + imageUrl + ")"); // Convert to Markdown
        }
        matcher.appendTail(modifiedText);
        return modifiedText.toString();
    }

    private String convertYouTubeLinksToEmbed(String text) {
        Pattern pattern = Pattern.compile(
                "(https?://(?:www\\.)?(youtube\\.com/(watch\\?v=|shorts/)|youtu\\.be/|you\\.tube/)([a-zA-Z0-9_-]+))");
        Matcher matcher = pattern.matcher(text);
        StringBuffer modifiedText = new StringBuffer();

        while (matcher.find()) {
            String videoId = matcher.group(4);
            String embedCode = "<div style='position: relative; padding-bottom: 56.25%; height: 0; overflow: hidden;'>"
                    +
                    "<iframe style='position: absolute; top: 0; left: 0; width: 100%; height: 100%;' " +
                    "src='https://www.youtube.com/embed/" + videoId + "' frameborder='0' allowfullscreen></iframe>" +
                    "</div>";

            matcher.appendReplacement(modifiedText, embedCode);
        }
        matcher.appendTail(modifiedText);
        return modifiedText.toString();
    }

}
