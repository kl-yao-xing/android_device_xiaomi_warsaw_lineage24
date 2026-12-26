package org.lineageos.warsaw.displayenhance;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.Insets;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class DisplayEnhanceActivity extends AppCompatActivity {
    private static final int[] INPUT_FPS_VALUES = {
            24, 30, 39, 40, 45, 48, 54, 55, 60, 62, 71, 72, 82, 92
    };
    private static final int[] TARGET_FPS_VALUES = {
            24, 30, 60, 90, 120, 144, 165, 185
    };

    private final ArrayList<AppEntry> mAllApps = new ArrayList<>();
    private final ArrayList<AppEntry> mFilteredApps = new ArrayList<>();
    private EditText mSearch;
    private AppAdapter mAdapter;

    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;

        AppEntry(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        setContentView(R.layout.activity_display_enhance);

        final View root = findViewById(R.id.root);
        final int basePadding = Math.round(16 * getResources().getDisplayMetrics().density);
        root.setOnApplyWindowInsetsListener((v, insets) ->
                applyInsets(v, insets, basePadding));
        root.requestApplyInsets();

        mSearch = findViewById(R.id.search);
        ListView list = findViewById(R.id.app_list);
        mAdapter = new AppAdapter();
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < mFilteredApps.size()) {
                showConfigDialog(mFilteredApps.get(position));
            }
        });

        loadApps();
        applyFilter();
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });

        DisplayEnhanceApp.startMonitor(getApplicationContext());
    }

    private static WindowInsets applyInsets(View view, WindowInsets insets, int basePadding) {
        Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
        view.setPadding(basePadding, bars.top + basePadding,
                basePadding, bars.bottom + basePadding);
        return insets;
    }

    private void showConfigDialog(AppEntry entry) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_app_profile, null);
        MaterialSwitch ldsr = content.findViewById(R.id.ldsr_check);
        MaterialSwitch memc = content.findViewById(R.id.memc_check);
        MaterialSwitch limitFps = content.findViewById(R.id.limit_fps_check);
        MaterialSwitch sdr2hdr = content.findViewById(R.id.sdr2hdr_check);
        Spinner inputFps = content.findViewById(R.id.input_fps);
        Spinner targetFps = content.findViewById(R.id.target_fps);

        ldsr.setChecked(Prefs.flag(this, entry.packageName, Prefs.KEY_LDSR));
        memc.setChecked(Prefs.flag(this, entry.packageName, Prefs.KEY_MEMC));
        sdr2hdr.setChecked(Prefs.flag(this, entry.packageName, Prefs.KEY_SDR2HDR));
        limitFps.setChecked(Prefs.flag(this, entry.packageName, Prefs.KEY_LIMIT_FPS));

        inputFps.setAdapter(makeFpsAdapter(INPUT_FPS_VALUES));
        targetFps.setAdapter(makeFpsAdapter(TARGET_FPS_VALUES));
        int savedInput = Prefs.intValue(this, entry.packageName,
                Prefs.KEY_INPUT_FPS, Prefs.DEFAULT_INPUT_FPS);
        int savedTarget = Prefs.intValue(this, entry.packageName,
                Prefs.KEY_TARGET_FPS, Prefs.DEFAULT_TARGET_FPS);
        inputFps.setSelection(indexOf(INPUT_FPS_VALUES, savedInput,
                indexOf(INPUT_FPS_VALUES, Prefs.DEFAULT_INPUT_FPS, 0)));
        targetFps.setSelection(indexOf(TARGET_FPS_VALUES, savedTarget,
                indexOf(TARGET_FPS_VALUES, Prefs.DEFAULT_TARGET_FPS, 0)));

        Runnable updateFpsEnabled = () -> {
            boolean enabled = memc.isChecked();
            inputFps.setEnabled(enabled);
            targetFps.setEnabled(enabled);
            limitFps.setEnabled(enabled);
            if (!enabled) {
                limitFps.setChecked(false);
            }
        };
        memc.setOnCheckedChangeListener((buttonView, isChecked) -> updateFpsEnabled.run());
        updateFpsEnabled.run();

        new MaterialAlertDialogBuilder(this)
                .setTitle(entry.label + "\n" + entry.packageName)
                .setView(content)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    Prefs.setFlag(this, entry.packageName, Prefs.KEY_LDSR,
                            ldsr.isChecked());
                    Prefs.setFlag(this, entry.packageName, Prefs.KEY_MEMC,
                            memc.isChecked());
                    Prefs.setFlag(this, entry.packageName, Prefs.KEY_SDR2HDR,
                            sdr2hdr.isChecked());
                    Prefs.setFlag(this, entry.packageName, Prefs.KEY_LIMIT_FPS,
                            memc.isChecked() && limitFps.isChecked());
                    int inputPos = inputFps.getSelectedItemPosition();
                    int targetPos = targetFps.getSelectedItemPosition();
                    if (inputPos < 0 || inputPos >= INPUT_FPS_VALUES.length) {
                        inputPos = indexOf(INPUT_FPS_VALUES, Prefs.DEFAULT_INPUT_FPS, 0);
                    }
                    if (targetPos < 0 || targetPos >= TARGET_FPS_VALUES.length) {
                        targetPos = indexOf(TARGET_FPS_VALUES, Prefs.DEFAULT_TARGET_FPS, 0);
                    }
                    Prefs.setInt(this, entry.packageName, Prefs.KEY_INPUT_FPS,
                            INPUT_FPS_VALUES[inputPos]);
                    Prefs.setInt(this, entry.packageName, Prefs.KEY_TARGET_FPS,
                            TARGET_FPS_VALUES[targetPos]);
                    mAdapter.notifyDataSetChanged();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private ArrayAdapter<String> makeFpsAdapter(int[] values) {
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            labels[i] = String.valueOf(values[i]);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private static int indexOf(int[] values, int value, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return fallback;
    }

    private String summary(AppEntry entry) {
        boolean ldsr = Prefs.flag(this, entry.packageName, Prefs.KEY_LDSR);
        boolean memc = Prefs.flag(this, entry.packageName, Prefs.KEY_MEMC);
        boolean sdr2hdr = Prefs.flag(this, entry.packageName, Prefs.KEY_SDR2HDR);
        if (!ldsr && !memc && !sdr2hdr) {
            return getString(R.string.summary_off);
        }
        StringBuilder sb = new StringBuilder();
        if (ldsr) {
            sb.append(getString(R.string.summary_ldsr));
        }
        if (memc) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            int input = Prefs.intValue(this, entry.packageName,
                    Prefs.KEY_INPUT_FPS, Prefs.DEFAULT_INPUT_FPS);
            int target = Prefs.intValue(this, entry.packageName,
                    Prefs.KEY_TARGET_FPS, Prefs.DEFAULT_TARGET_FPS);
            sb.append(getString(R.string.summary_memc))
                    .append(' ').append(input).append("→").append(target);
        }
        if (sdr2hdr) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(getString(R.string.summary_sdr2hdr));
        }
        if (memc && Prefs.flag(this, entry.packageName, Prefs.KEY_LIMIT_FPS)) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            int input = Prefs.intValue(this, entry.packageName,
                    Prefs.KEY_INPUT_FPS, Prefs.DEFAULT_INPUT_FPS);
            sb.append(getString(R.string.summary_limit, input));
        }
        return sb.toString();
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Map<String, AppEntry> entries = new LinkedHashMap<>();

        Intent launcher = new Intent(Intent.ACTION_MAIN, null);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> activities = pm.queryIntentActivities(launcher, 0);
        for (ResolveInfo info : activities) {
            ActivityInfo ai = info.activityInfo;
            if (ai == null || ai.packageName == null) {
                continue;
            }
            String pkg = ai.packageName;
            if (pkg.equals(getPackageName()) || entries.containsKey(pkg)) {
                continue;
            }
            CharSequence label = info.loadLabel(pm);
            Drawable icon = null;
            try {
                icon = info.loadIcon(pm);
            } catch (Throwable ignored) {
            }
            entries.put(pkg, new AppEntry(pkg, label != null ? label.toString() : pkg, icon));
        }

        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName == null || ai.packageName.equals(getPackageName())
                        || entries.containsKey(ai.packageName)
                        || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    continue;
                }
                CharSequence label = ai.loadLabel(pm);
                Drawable icon = null;
                try {
                    icon = ai.loadIcon(pm);
                } catch (Throwable ignored) {
                }
                entries.put(ai.packageName,
                        new AppEntry(ai.packageName,
                                label != null ? label.toString() : ai.packageName, icon));
            }
        } catch (Throwable ignored) {
        }

        mAllApps.addAll(entries.values());
        Collator collator = Collator.getInstance(
                getResources().getConfiguration().getLocales().get(0));
        Collections.sort(mAllApps, (a, b) -> collator.compare(a.label, b.label));
    }

    private void applyFilter() {
        String query = mSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        mFilteredApps.clear();
        if (query.isEmpty()) {
            mFilteredApps.addAll(mAllApps);
        } else {
            for (AppEntry entry : mAllApps) {
                if (entry.label.toLowerCase(Locale.ROOT).contains(query)
                        || entry.packageName.toLowerCase(Locale.ROOT).contains(query)) {
                    mFilteredApps.add(entry);
                }
            }
        }
        mAdapter.notifyDataSetChanged();
    }

    private final class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return mFilteredApps.size();
        }

        @Override
        public Object getItem(int position) {
            return mFilteredApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(DisplayEnhanceActivity.this)
                        .inflate(R.layout.item_app, parent, false);
            }
            AppEntry entry = mFilteredApps.get(position);
            ((TextView) view.findViewById(R.id.app_name)).setText(entry.label);
            ((TextView) view.findViewById(R.id.app_package)).setText(entry.packageName);
            ((TextView) view.findViewById(R.id.app_summary)).setText(summary(entry));
            ImageView iconView = view.findViewById(R.id.app_icon);
            if (entry.icon != null) {
                iconView.setImageDrawable(entry.icon);
            } else {
                iconView.setImageResource(R.drawable.ic_display_enhance);
            }
            return view;
        }
    }
}
