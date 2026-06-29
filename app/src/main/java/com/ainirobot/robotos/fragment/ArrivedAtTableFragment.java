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
    private volatile boolean mReturning       = false;
    private volatile boolean mReturnDone      = false;
    private volatile boolean mOutOfMapRetried = false;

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

        mStatusText = root.findViewById(R.id.arrived_status_text);
        mDoneBtn    = root.findViewById(R.id.btn_done);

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

        // 1-second delay so the nav service fully idles after the table navigation.
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> doStartReturn(mReturnPose), 1000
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
                // status=3 is the SDK's stop-acknowledgment from stopNavigation().
                // Ignore it when a retry is pending — it is NOT a navigation result.
                if (status == 3 && mOutOfMapRetried && !mReturnDone) {
                    LogTools.info("Return nav: ignoring stop-ack, retry is pending");
                    return;
                }
                // Any other result (success or genuine failure): robot navigated as far as
                // it could — it may now be at or near the entrance. Free the table.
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
                // status 1020: "The goal is out of map or more dangerous"
                // Fires when the path planner rejects the destination (e.g. entrance is
                // saved against a wall). Stop nav and apply the retry/manual-return flow.
                if (status == 1020 || (data != null && data.toLowerCase().contains("out of map"))) {
                    cancelFallback();
                    RobotApi.getInstance().stopNavigation(0);
                    LogTools.info("Return nav: Out of map (status 1020)");
                    handleOutOfMap();
                }
            }
        };

        int rc = RobotApi.getInstance().startNavigation(0, entrance, 1.5, 90_000L, mReturnListener);

        if (rc != 0) {
            // startNavigation rejected — no callbacks will fire.
            cancelFallback();
            LogTools.info("Return nav: startNavigation rejected rc=" + rc);
            // Robot is still at the table — keep it occupied so staff can see it's in use.
            showManualReturnMessage();
            mReturning = false;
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
                    "Could not navigate back automatically.\n" +
                    "Please guide the robot to the entrance manually,\n" +
                    "then tap GO TO MENU.");
                mDoneBtn.setText("GO TO MENU");
                mDoneBtn.setEnabled(true);
                // false = robot is still at the table; don't free it.
                mDoneBtn.setOnClickListener(v -> goToWelcome(false));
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
