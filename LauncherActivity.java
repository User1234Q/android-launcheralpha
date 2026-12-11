package com.android.jammy.launcheralpha;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LauncherActivity extends Activity {
    private TextView batteryText;
    private final List<ResolveInfo> launchableApps = new ArrayList<>();
    private PackageManager packageManager;
    private GridView appGrid;
    private AppAdapter appAdapter;
    private final ExecutorService appLoader = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Drawable> iconCache = new ConcurrentHashMap<>();

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int percentage = scale > 0 ? Math.round(level * 100f / scale) : 0;
            batteryText.setText(getString(R.string.battery_percentage, percentage));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        packageManager = getPackageManager();
        buildScreen();
        loadLaunchableApps();
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF111111);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), 0, dp(16), 0);
        header.setBackgroundColor(0xFF999999);

        batteryText = new TextView(this);
        batteryText.setText(R.string.battery_placeholder);
        batteryText.setTextColor(0xFFFFFFFF);
        batteryText.setTextSize(16);
        batteryText.setTypeface(null, android.graphics.Typeface.BOLD);

        LinearLayout batteryAndClock = new LinearLayout(this);
        batteryAndClock.setOrientation(LinearLayout.VERTICAL);
        batteryAndClock.setGravity(Gravity.CENTER_VERTICAL);
        batteryAndClock.addView(batteryText);

        TextClock localClock = new TextClock(this);
        localClock.setTextColor(0xFFFFFFFF);
        localClock.setTextSize(12);
        batteryAndClock.addView(localClock);
        header.addView(batteryAndClock, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(16);
        header.addView(title);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        appGrid = new GridView(this);
        appGrid.setNumColumns(4);
        appGrid.setVerticalSpacing(dp(20));
        appGrid.setHorizontalSpacing(dp(8));
        appGrid.setPadding(dp(16), dp(24), dp(16), dp(16));
        appGrid.setClipToPadding(true);
        appGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        appAdapter = new AppAdapter();
        appGrid.setAdapter(appAdapter);
        appGrid.setOnScrollListener(new GridView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(android.widget.AbsListView view, int scrollState) {
                if (scrollState == android.widget.AbsListView.OnScrollListener.SCROLL_STATE_IDLE
                        && view.getChildCount() > 0) {
                    int offset = view.getChildAt(0).getTop() - view.getPaddingTop();
                    if (Math.abs(offset) > dp(2)) {
                        view.smoothScrollBy(offset, 120);
                    }
                }
            }

            @Override
            public void onScroll(android.widget.AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
                if (totalItemCount > 0 && visibleItemCount == 0 && firstVisibleItem > 0) {
                    appGrid.post(() -> appGrid.setSelection(0));
                }
            }
        });
        root.addView(appGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView footer = new TextView(this);
        footer.setText(getString(R.string.launcher_footer, Build.VERSION.RELEASE));
        footer.setTextColor(0xFFDDDDDD);
        footer.setTextSize(14);
        footer.setGravity(Gravity.END);
        footer.setPadding(dp(16), dp(8), dp(20), dp(20));
        root.addView(footer);

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            int navigationBarBottom = windowInsets
                    .getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            root.setPadding(root.getPaddingLeft(), root.getPaddingTop(),
                    root.getPaddingRight(), navigationBarBottom);
            return windowInsets;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    private void loadLaunchableApps() {
        appLoader.execute(() -> {
            Intent launchIntent = new Intent(Intent.ACTION_MAIN);
            launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> results = packageManager.queryIntentActivities(launchIntent, 0);
            Collections.sort(results, (first, second) ->
                    first.loadLabel(packageManager).toString()
                            .compareToIgnoreCase(second.loadLabel(packageManager).toString()));

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                launchableApps.clear();
                launchableApps.addAll(results);
                appAdapter.notifyDataSetChanged();
                appGrid.setSelection(0);
            });
        });
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        appLoader.shutdownNow();
        unregisterReceiver(batteryReceiver);
    }

    private class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return launchableApps.size();
        }

        @Override
        public Object getItem(int position) {
            return launchableApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout tile = recycled instanceof LinearLayout
                    ? (LinearLayout) recycled : createTile();
            ImageView icon = (ImageView) tile.getChildAt(0);
            TextView label = (TextView) tile.getChildAt(1);

            ResolveInfo app = launchableApps.get(position);
            String iconKey = app.activityInfo.packageName + "/" + app.activityInfo.name;
            icon.setTag(iconKey);
            Drawable cachedIcon = iconCache.get(iconKey);
            icon.setImageDrawable(cachedIcon);
            if (cachedIcon == null) {
                appLoader.execute(() -> {
                    Drawable loadedIcon = app.loadIcon(packageManager);
                    iconCache.put(iconKey, loadedIcon);
                    mainHandler.post(() -> {
                        if (Objects.equals(iconKey, icon.getTag())) {
                            icon.setImageDrawable(loadedIcon);
                        }
                    });
                });
            }
            CharSequence appLabel = app.loadLabel(packageManager);
            label.setText(appLabel);
            tile.setContentDescription(appLabel);
            tile.setOnClickListener(view -> {
                String packageName = app.activityInfo.packageName;
                Intent launch = packageManager.getLaunchIntentForPackage(packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                }
            });
            return tile;
        }

        private LinearLayout createTile() {
            LinearLayout tile = new LinearLayout(LauncherActivity.this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(4), dp(4), dp(4), dp(4));
            tile.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(112)));
            tile.setFocusable(true);
            tile.setClickable(true);

            ImageView icon = new ImageView(LauncherActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(56), dp(56));
            tile.addView(icon, iconParams);

            TextView label = new TextView(LauncherActivity.this);
            label.setTextColor(0xFFFFFFFF);
            label.setTextSize(12);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(2);
            label.setPadding(0, dp(4), 0, 0);
            tile.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
            return tile;
        }
    }
}
