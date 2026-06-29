package com.ainirobot.robotos.fragment;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import androidx.fragment.app.Fragment;

import com.ainirobot.coreservice.client.Definition;
import com.ainirobot.coreservice.client.RobotApi;
import com.ainirobot.coreservice.client.actionbean.Pose;
import com.ainirobot.coreservice.client.listener.ActionListener;
import com.ainirobot.robotos.LocationStore;
import com.ainirobot.robotos.LogTools;
import com.ainirobot.robotos.R;
import com.ainirobot.robotos.TableManager;
import com.ainirobot.robotos.application.RobotOSApplication;

public class ArrivedAtTableFragment extends BaseFragment {

    private static final String ARG_LOCATION = "location_name";
    private static final String ARG_LABEL    = "table_label";
    private static final String ENTRANCE     = "entrance";

    private String   mLocationName;
    private String   mTableLabel;
    private TextView mStatusText;
    private Button   mDoneBtn;
    private Button   mFixEntranceBtn;
    private volatile boolean mReturning        = false;
    private volatile boolean mReturnDone       = false;
    private volatile boolean mOutOfMapRetried  = false;
    private volatile boolean mRejectionRetried = false;

    // Held as fields: prevents GC during the 90-second navigation window.
    private ActionListener mReturnListener;
    private Handler        mFallbackHandler;
    private Runnable       mFallbackRunnable;
    private Pose           mReturnPose;

    public static Fragment newInstance(String locationName, String tableLabel) {
        ArrivedAtTableFragment f = new ArrivedAtTableFragment();
        Bundle args = new Bundle();
        args.putString(ARG_LOCATION, locationName);
        args.putString(ARG_LABEL, tableLabel);
        f.setArguments(args);
        return f;
    }

    @Override
    public View onCreateView(Context context) {
        View root = mInflater.inflate(R.layout.fragment_arrived_at_table, null, false);
        hideBackView();
        hideResultView();

        mLocationName = getArguments().getString(ARG_LOCATION);
        mTableLabel   = getArguments().getString(ARG_LABEL);

        mStatusText     = root.findViewById(R.id.arrived_status_text);
        mDoneBtn        = root.findViewById(R.id.btn_done);
        mFixEntranceBtn = root.findViewById(R.id.btn_fix_entrance);

        mStatusText.setText("Here is your " + mTableLabel + "!\nEnjoy your meal!");
        speak("Here is your table. Enjoy your meal!");

        mDoneBtn.setOnClickListener(v -> returnToEntrance());
        return root;
    }

    private void speak(String text) {
        if (RobotOSApplication.getInstance().getSkillApi() != null) {
            RobotOSApplication.getInstance().getSkillApi().playText(text, null);
        }
    }

    private void returnToEntrance() {
        if (mReturning) return;
        mReturning = true;
        mDoneBtn.setEnabled(false);
        mDoneBtn.setText("Returning...");
        mStatusText.setText("Returning to entrance...");
        speak("I will now return to the entrance. Goodbye!");

        Pose entrance = LocationStore.load(mActivity, ENTRANCE);
        if (entrance == null) {
            // No entrance saved — nothing to navigate to, just reset.
            goToWelcome(true);
            return;
        }
        mReturnPose = entrance;

        // Explicitly stop any lingering nav state, then wait 2 s for the service to
        // fully reset before starting return navigation.
        RobotApi.getInstance().stopNavigation(0);
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> doStartReturn(mReturnPose), 2000
        );
    }

    private void doStartReturn(Pose entrance) {
        if (mActivity == null) return;

        mFallbackHandler  = new Handler(Looper.getMainLooper());
        mFallbackRunnable = () -> {
            LogTools.info("Return nav: no SDK callback after 95 s");
            handleOutOfMap();
        };

        mReturnListener = new ActionListener() {
            @Override
            public void onResult(int status, String response) throws RemoteException {
                LogTools.info("Return nav onResult status=" + status + " resp=" + response);
                cancelFallback();
                // status=3 is ALWAYS the stop-ack from stopNavigation() — never a real result.
                if (status == 3) {
                    LogTools.info("Return nav: ignoring stop-ack");
                    return;
                }
                goToWelcome(true);
            }

            @Override
            public void onError(int errorCode, String errorString) throws RemoteException {
                LogTools.info("Return nav onError " + errorCode + ": " + errorString);
                cancelFallback();
                // If a retry is still possible or the manual-return message is already
                // showing, don't jump to Welcome — let handleOutOfMap decide.
                if (mOutOfMapRetried && !mReturnDone) {
                    LogTools.info("Return nav: error during retry/manual phase, showing manual prompt");
                    showManualReturnMessage();
                    return;
                }
                goToWelcome(true);
            }

            @Override
            public void onStatusUpdate(int status, String data) throws RemoteException {
                LogTools.info("Return nav status=" + status + " data=" + data);
                if (status == 1020) {
                    // Destination out of map / near wall — handle retry/manual-return flow.
                    cancelFallback();
                    RobotApi.getInstance().stopNavigation(0);
                    LogTools.info("Return nav: Out of map (status 1020)");
                    handleOutOfMap();
                } else if (status == 1049) {
                    // STATUS_NAVI_NEAR_DESTINATION — robot is close, almost done.
                    if (mActivity != null) mActivity.runOnUiThread(() ->
                        mStatusText.setText("Almost at entrance..."));
                } else if (status == 1051) {
                    // STATUS_NAVI_AVOID_IMMEDIATELY — real physical obstacle blocking the path.
                    if (mActivity != null) mActivity.runOnUiThread(() ->
                        mStatusText.setText("Obstacle in the way!\nPlease clear the path."));
                }
                // STATUS_NAVI_AVOID (1018) = local path replanning — fires constantly during
                // normal movement, NOT a real obstacle. Ignore to avoid confusing "obstacle" text.
                // STATUS_NAVI_AVOID_END (1019) = local planner recovered — also ignore.
            }
        };

        // Use name-based navigation to "Stand-by Point" — this is the same approach used by
        // OverSea_Leading (OrionStar's own guest-leading app, usher_place="Stand-by Point").
        // Name-based nav uses the system's validated coordinates from place.json, bypassing
        // the 1020 "out of map" error that fires when our custom entrance coords are near a wall.
        // 1.0m deviation: robot stops 1m from Stand-by Point, well before the wall/obstacle
        // that caused STATUS_NAVI_AVOID at 20cm. OverSea_Leading uses the same place name.
        int rc = RobotApi.getInstance().startNavigation(0, "Stand-by Point", 1.0, 90_000L, mReturnListener);

        if (rc != 0) {
            // Name-based nav rejected — fall back to our stored entrance Pose.
            LogTools.info("Name-based nav rejected rc=" + rc + ", falling back to stored entrance pose");
            rc = RobotApi.getInstance().startNavigation(0, entrance, 0.5, 90_000L, mReturnListener);
        }

        if (rc != 0) {
            cancelFallback();
            LogTools.info("Return nav: both name-based and pose-based rejected rc=" + rc);
            if (!mRejectionRetried) {
                mRejectionRetried = true;
                if (mActivity != null) mActivity.runOnUiThread(() ->
                    mStatusText.setText("Starting return navigation...\nPlease wait."));
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (!mReturnDone) doStartReturn(mReturnPose);
                }, 2000);
            } else {
                showManualReturnMessage();
                mReturning = false;
            }
        } else {
            mFallbackHandler.postDelayed(mFallbackRunnable, 95_000L);
        }
    }

    // Called on Out-of-map status or 95-s fallback timeout.
    // First call: waits 8 s then retries once.
    // Second call: shows manual-return message; robot stays occupied (red) in the grid
    //              until staff taps GO TO MENU.
    private void handleOutOfMap() {
        if (mOutOfMapRetried) {
            LogTools.info("Return nav: Out of map after retry — showing manual return prompt");
            showManualReturnMessage();
            return;
        }
        mOutOfMapRetried = true;
        LogTools.info("Return nav: Out of map — waiting 8 s then retrying");
        if (mActivity != null) {
            mActivity.runOnUiThread(() ->
                mStatusText.setText("Finding path to entrance...\nPlease wait."));
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!mReturnDone && mReturnPose != null) {
                doStartReturn(mReturnPose);
            }
        }, 8_000L);
    }

    // Shows the manual-return prompt. The table is kept OCCUPIED (red in grid) so staff
    // knows a guest is still being served. Staff taps GO TO MENU after manually returning
    // the robot, which frees the table via goToWelcome(false).
    private void showManualReturnMessage() {
        if (mReturnDone) return;
        if (mActivity != null) {
            mActivity.runOnUiThread(() -> {
                mStatusText.setText(
                    "Entrance position is near a wall or map edge.\n\n" +
                    "Go to Setup Map and re-save the Entrance\n" +
                    "at least 1–2 m away from all walls.\n\n" +
                    "Or guide the robot manually, then tap GO TO MENU.");
                mDoneBtn.setText("GO TO MENU");
                mDoneBtn.setEnabled(true);
                mDoneBtn.setOnClickListener(v -> goToWelcome(false));
                if (mFixEntranceBtn != null) {
                    mFixEntranceBtn.setVisibility(View.VISIBLE);
                    mFixEntranceBtn.setOnClickListener(v -> {
                        // Free the table so the grid resets, then open Setup Map.
                        TableManager.getInstance().setEmpty(mLocationName);
                        switchFragment(MapSetupFragment.newInstance());
                    });
                }
            });
        }
    }

    private void cancelFallback() {
        if (mFallbackHandler != null && mFallbackRunnable != null) {
            mFallbackHandler.removeCallbacks(mFallbackRunnable);
        }
    }

    // releaseTable=true  → robot is back at entrance, table is free (green in grid).
    // releaseTable=false → robot is still at the table, table stays occupied (red in grid).
    private void goToWelcome(boolean releaseTable) {
        if (mReturnDone) return;
        mReturnDone = true;
        // Always stop nav on exit — ensures the nav service is clean for the next trip.
        RobotApi.getInstance().stopNavigation(0);
        if (releaseTable) {
            TableManager.getInstance().setEmpty(mLocationName);
        }
        if (mActivity != null) {
            mActivity.runOnUiThread(() -> switchFragment(WelcomeFragment.newInstance()));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelFallback();
        if (mReturning && !mReturnDone) {
            RobotApi.getInstance().stopNavigation(0);
        }
    }
}
