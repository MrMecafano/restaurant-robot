package com.ainirobot.robotos.fragment;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.ainirobot.robotos.LocationStore;
import com.ainirobot.robotos.PinDialog;
import com.ainirobot.robotos.R;
import com.ainirobot.robotos.TableManager;
import com.ainirobot.robotos.TableManager.Table;

import java.util.List;

public class TableGridFragment extends BaseFragment {

    private View mRoot;
    private Context mContext;

    @Override
    public View onCreateView(Context context) {
        mContext = context;
        mRoot = mInflater.inflate(R.layout.fragment_table_grid, null, false);
        hideBackView();
        hideResultView();

        mRoot.findViewById(R.id.btn_back_to_welcome).setOnClickListener(v ->
            switchFragment(WelcomeFragment.newInstance())
        );

        buildGrid();
        return mRoot;
    }

    private void buildGrid() {
        GridLayout grid = mRoot.findViewById(R.id.table_grid);
        grid.removeAllViews();

        List<Table> tables = TableManager.getInstance().getTables();
        int emptyCnt = 0;

        for (Table table : tables) {
            // Capture loop fields as final locals for safe lambda capture
            final String locName  = table.locationName;
            final String locLabel = table.label;
            final boolean hasPos  = LocationStore.has(mContext, locName);

            Button btn = new Button(mContext);
            btn.setText(locLabel);
            btn.setTextColor(0xFFFFFFFF);
            btn.setTextSize(20f);
            btn.setPadding(16, 40, 16, 40);

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width  = 0;
            lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(16, 16, 16, 16);
            btn.setLayoutParams(lp);

            if (table.status == TableManager.Status.EMPTY) {
                emptyCnt++;
                if (hasPos) {
                    btn.setBackgroundColor(0xFF388E3C); // green — ready
                    btn.setOnClickListener(v ->
                        switchFragment(NavigatingToTableFragment.newInstance(locName, locLabel))
                    );
                } else {
                    btn.setBackgroundColor(0xFF546E7A); // grey — no position saved
                    btn.setOnClickListener(v ->
                        Toast.makeText(mContext,
                            locLabel + " position not set. Go to Setup Map first.",
                            Toast.LENGTH_LONG).show()
                    );
                }
            } else {
                btn.setBackgroundColor(0xFFD32F2F); // red — occupied
                btn.setOnClickListener(v ->
                    PinDialog.show(mContext,
                        "Free " + locLabel + "?",
                        () -> {
                            TableManager.getInstance().setEmpty(locName);
                            buildGrid();
                            Toast.makeText(mContext, locLabel + " is now free", Toast.LENGTH_SHORT).show();
                        }
                    )
                );
            }

            grid.addView(btn);
        }

        // Show hint if no table has a saved position yet
        TextView hint = mRoot.findViewById(R.id.table_grid_hint);
        if (hint != null) {
            if (!anyPositionSaved()) {
                hint.setText("No positions saved yet. Tap Setup Map on the welcome screen first.");
                hint.setVisibility(View.VISIBLE);
            } else if (emptyCnt == 0) {
                hint.setText("All tables are occupied. Tap a red table to mark it free.");
                hint.setVisibility(View.VISIBLE);
            } else {
                hint.setVisibility(View.GONE);
            }
        }
    }

    private boolean anyPositionSaved() {
        for (Table t : TableManager.getInstance().getTables()) {
            if (LocationStore.has(mContext, t.locationName)) return true;
        }
        return false;
    }

    public static Fragment newInstance() {
        return new TableGridFragment();
    }
}
