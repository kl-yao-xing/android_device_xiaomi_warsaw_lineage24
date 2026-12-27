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
        sortApps();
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

    private static String formatMode(int value) {
        return String.format(Locale.ROOT, "0x%X", value);
    }

    private static int parseMode(EditText field, int fallback) {
        if (field == null) {
            return fallback;
        }
        String text = field.getText().toString().trim();
        if (text.isEmpty()) {
            return fallback;
        }
        try {
            long value;
            if (text.startsWith("0x") || text.startsWith("0X")) {
                value = Long.parseLong(text.substring(2), 16);
            } else {
                value = Long.parseLong(text, 10);
            }
            return (int) value;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void showConfigDialog(AppEntry entry) {
        final String pkg = entry.packageName;
        final boolean official = CloudConfig.isOfficial(this, pkg);
        final CloudConfig.Params defaults = Prefs.loadParams(this, pkg);
        final boolean cloudSharpness = CloudConfig.hasCloudSharpness(this, pkg);

        View content = LayoutInflater.from(this).inflate(R.layout.dialog_app_profile, null);
        TextView categoryNote = content.findViewById(R.id.category_note);
        MaterialSwitch ldsr = content.findViewById(R.id.ldsr_check);
        MaterialSwitch memc = content.findViewById(R.id.memc_check);
        MaterialSwitch limitFps = content.findViewById(R.id.limit_fps_check);
        MaterialSwitch sdr2hdr = content.findViewById(R.id.sdr2hdr_check);
        MaterialSwitch sharpness = content.findViewById(R.id.sharpness_check);
        MaterialSwitch videoMode = content.findViewById(R.id.video_mode_check);
        TextView videoNote = content.findViewById(R.id.video_mode_note);
        Spinner inputFps = content.findViewById(R.id.input_fps);
        EditText memcMode = content.findViewById(R.id.memc_mode);
        EditText ldsrMode = content.findViewById(R.id.ldsr_mode);
        EditText ldsrV2Mode = content.findViewById(R.id.ldsr_v2_mode);
        EditText sdr2hdrMode = content.findViewById(R.id.sdr2hdr_mode);
        EditText sharpnessMode = content.findViewById(R.id.sharpness_mode);
        EditText gexMode = content.findViewById(R.id.gex_mode);

        categoryNote.setText(official ? R.string.category_cloud
                : R.string.category_generic);
        int videoVisibility = official ? View.GONE : View.VISIBLE;
        videoMode.setVisibility(videoVisibility);
        if (videoNote != null) {
            videoNote.setVisibility(videoVisibility);
        }

        ldsr.setChecked(Prefs.flag(this, pkg, Prefs.KEY_LDSR));
        memc.setChecked(Prefs.flag(this, pkg, Prefs.KEY_MEMC));
        sdr2hdr.setChecked(Prefs.flag(this, pkg, Prefs.KEY_SDR2HDR));
        sharpness.setChecked(Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS));
        limitFps.setChecked(Prefs.flag(this, pkg, Prefs.KEY_LIMIT_FPS));
        videoMode.setChecked(!official && Prefs.flag(this, pkg, Prefs.KEY_VIDEO_MODE));

        inputFps.setAdapter(makeFpsAdapter(INPUT_FPS_VALUES));
        int savedInput = Prefs.intValue(this, pkg, Prefs.KEY_INPUT_FPS,
                defaults.inputFps > 0 ? defaults.inputFps : Prefs.DEFAULT_INPUT_FPS);
        inputFps.setSelection(indexOf(INPUT_FPS_VALUES, savedInput,
                indexOf(INPUT_FPS_VALUES,
                        defaults.inputFps > 0 ? defaults.inputFps : Prefs.DEFAULT_INPUT_FPS, 0)));

        memcMode.setText(formatMode(defaults.memcMode));
        ldsrMode.setText(formatMode(defaults.ldsrMode));
        ldsrV2Mode.setText(formatMode(defaults.ldsrV2Mode));
        sdr2hdrMode.setText(formatMode(defaults.sdr2hdrMode));
        int savedSharpnessMode = defaults.sharpnessMode;
        if (Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS)
                && !cloudSharpness && savedSharpnessMode <= 0) {
            savedSharpnessMode = 1;
        }
        sharpnessMode.setText(formatMode(savedSharpnessMode));
        gexMode.setText(formatMode(defaults.gexMode));

        if (!cloudSharpness) {
            // Cloud entries without sharpening (including ZZZ) have 0/0.
            // Manually toggling sharpness switches SharpnessMode between 1 and 0.
            sharpness.setOnCheckedChangeListener((buttonView, isChecked) ->
                    sharpnessMode.setText(formatMode(isChecked ? 1 : 0)));
        }

        Runnable updateEnabled = () -> {
            boolean video = !official && videoMode.isChecked();
            boolean memcOn = memc.isChecked();
            inputFps.setEnabled(memcOn && !video);
            limitFps.setEnabled(memcOn && !video);
            if (!memcOn || video) {
                limitFps.setChecked(false);
            }
        };
        memc.setOnCheckedChangeListener((buttonView, isChecked) -> updateEnabled.run());
        videoMode.setOnCheckedChangeListener((buttonView, isChecked) -> updateEnabled.run());
        updateEnabled.run();

        new MaterialAlertDialogBuilder(this)
                .setTitle(entry.label + "\n" + pkg)
                .setView(content)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    boolean video = !official && videoMode.isChecked();
                    Prefs.setFlag(this, pkg, Prefs.KEY_LDSR, ldsr.isChecked());
                    Prefs.setFlag(this, pkg, Prefs.KEY_MEMC, memc.isChecked());
                    Prefs.setFlag(this, pkg, Prefs.KEY_SDR2HDR, sdr2hdr.isChecked());
                    boolean sharpnessOn = sharpness.isChecked();
                    Prefs.setFlag(this, pkg, Prefs.KEY_SHARPNESS, sharpnessOn);
                    Prefs.setFlag(this, pkg, Prefs.KEY_LIMIT_FPS,
                            memc.isChecked() && limitFps.isChecked() && !video);
                    Prefs.setFlag(this, pkg, Prefs.KEY_VIDEO_MODE, video);
                    int inputPos = inputFps.getSelectedItemPosition();
                    if (inputPos < 0 || inputPos >= INPUT_FPS_VALUES.length) {
                        inputPos = indexOf(INPUT_FPS_VALUES, Prefs.DEFAULT_INPUT_FPS, 0);
                    }
                    Prefs.setInt(this, pkg, Prefs.KEY_INPUT_FPS,
                            INPUT_FPS_VALUES[inputPos]);
                    Prefs.setInt(this, pkg, Prefs.KEY_MEMC_MODE,
                            parseMode(memcMode, defaults.memcMode));
                    Prefs.setInt(this, pkg, Prefs.KEY_LDSR_MODE,
                            parseMode(ldsrMode, defaults.ldsrMode));
                    Prefs.setInt(this, pkg, Prefs.KEY_LDSR_V2_MODE,
                            parseMode(ldsrV2Mode, defaults.ldsrV2Mode));
                    Prefs.setInt(this, pkg, Prefs.KEY_SDR2HDR_MODE,
                            parseMode(sdr2hdrMode, defaults.sdr2hdrMode));
                    int sharpnessValue;
                    if (cloudSharpness) {
                        // Entries with cloud sharpening follow the cloud mode.
                        sharpnessValue = parseMode(sharpnessMode, defaults.sharpnessMode);
                    } else {
                        // Entries without cloud sharpening use 1 when enabled
                        // and 0 when disabled.
                        sharpnessValue = sharpnessOn ? parseMode(sharpnessMode, 1) : 0;
                        if (sharpnessOn && sharpnessValue <= 0) {
                            sharpnessValue = 1;
                        }
                    }
                    Prefs.setInt(this, pkg, Prefs.KEY_SHARPNESS_MODE, sharpnessValue);
                    Prefs.setInt(this, pkg, Prefs.KEY_GEX_MODE,
                            parseMode(gexMode, defaults.gexMode));
                    sortApps();
                    applyFilter();
                })
                .setNeutralButton(R.string.reset_defaults, (dialog, which) -> {
                    Prefs.resetPackage(this, pkg);
                    sortApps();
                    applyFilter();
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
        String pkg = entry.packageName;
        boolean official = CloudConfig.isOfficial(this, pkg);
        boolean ldsr = Prefs.flag(this, pkg, Prefs.KEY_LDSR);
        boolean memc = Prefs.flag(this, pkg, Prefs.KEY_MEMC);
        boolean sdr2hdr = Prefs.flag(this, pkg, Prefs.KEY_SDR2HDR);
        boolean sharpness = Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS);
        boolean video = !official && Prefs.flag(this, pkg, Prefs.KEY_VIDEO_MODE);
        String category = getString(official ? R.string.category_cloud_short
                : R.string.category_generic_short);
        if (!ldsr && !memc && !sdr2hdr && !sharpness && !video) {
            return category + " · " + getString(R.string.summary_off);
        }
        StringBuilder sb = new StringBuilder(category);
        if (ldsr) {
            sb.append(" · ").append(getString(R.string.summary_ldsr));
        }
        if (memc) {
            int input = Prefs.intValue(this, pkg, Prefs.KEY_INPUT_FPS,
                    Prefs.defaultInputFps(this, pkg));
            sb.append(" · ").append(getString(R.string.summary_memc, input));
        }
        if (sdr2hdr) {
            sb.append(" · ").append(getString(R.string.summary_sdr2hdr));
        }
        if (sharpness) {
            sb.append(" · ").append(getString(R.string.summary_sharpness));
        }
        if (video) {
            sb.append(" · ").append(getString(R.string.summary_video));
        }
        if (memc && !video
                && Prefs.flag(this, pkg, Prefs.KEY_LIMIT_FPS)) {
            int input = Prefs.intValue(this, pkg, Prefs.KEY_INPUT_FPS,
                    Prefs.defaultInputFps(this, pkg));
            sb.append(" · ").append(getString(R.string.summary_limit, input));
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
    }

    private void sortApps() {
        Collator collator = Collator.getInstance(
                getResources().getConfiguration().getLocales().get(0));
        Collections.sort(mAllApps, (a, b) -> {
            boolean ae = Prefs.isConfigured(this, a.packageName);
            boolean be = Prefs.isConfigured(this, b.packageName);
            if (ae != be) {
                return ae ? -1 : 1;
            }
            return collator.compare(a.label, b.label);
        });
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
