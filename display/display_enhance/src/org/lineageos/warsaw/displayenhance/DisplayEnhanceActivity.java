package org.lineageos.warsaw.displayenhance;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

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

    private final Map<String, InstalledApp> mInstalledApps = new LinkedHashMap<>();
    private final ArrayList<AppEntry> mAllApps = new ArrayList<>();
    private final ArrayList<Row> mRows = new ArrayList<>();
    private EditText mSearch;
    private RowAdapter mAdapter;

    private static final class InstalledApp {
        final String label;
        final Drawable icon;

        InstalledApp(String label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;
        final String category;
        final boolean custom;

        AppEntry(String packageName, String label, Drawable icon,
                 String category, boolean custom) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.category = category;
            this.custom = custom;
        }
    }

    private static final class Row {
        final String header;
        final AppEntry entry;

        Row(String header, AppEntry entry) {
            this.header = header;
            this.entry = entry;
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
        mAdapter = new RowAdapter();
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < mRows.size()) {
                Row row = mRows.get(position);
                if (row.entry != null) {
                    showConfigDialog(row.entry);
                }
            }
        });

        findViewById(R.id.add_app).setOnClickListener(v -> showAddDialog());

        loadInstalledApps();
        rebuildEntries();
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

    private void loadInstalledApps() {
        mInstalledApps.clear();
        PackageManager pm = getPackageManager();

        Intent launcher = new Intent(Intent.ACTION_MAIN, null);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> activities = pm.queryIntentActivities(launcher, 0);
        for (ResolveInfo info : activities) {
            ActivityInfo ai = info.activityInfo;
            if (ai == null || ai.packageName == null) {
                continue;
            }
            String pkg = ai.packageName;
            if (pkg.equals(getPackageName()) || mInstalledApps.containsKey(pkg)) {
                continue;
            }
            CharSequence label = info.loadLabel(pm);
            Drawable icon = null;
            try {
                icon = info.loadIcon(pm);
            } catch (Throwable ignored) {
            }
            mInstalledApps.put(pkg, new InstalledApp(
                    label != null ? label.toString() : pkg, icon));
        }

        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName == null || ai.packageName.equals(getPackageName())
                        || mInstalledApps.containsKey(ai.packageName)
                        || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    continue;
                }
                CharSequence label = ai.loadLabel(pm);
                Drawable icon = null;
                try {
                    icon = ai.loadIcon(pm);
                } catch (Throwable ignored) {
                }
                mInstalledApps.put(ai.packageName, new InstalledApp(
                        label != null ? label.toString() : ai.packageName, icon));
            }
        } catch (Throwable ignored) {
        }
    }

    private void rebuildEntries() {
        mAllApps.clear();
        for (Map.Entry<String, InstalledApp> e : mInstalledApps.entrySet()) {
            String pkg = e.getKey();
            String category = Prefs.resolveCategory(this, pkg);
            if (category == null) {
                continue;
            }
            InstalledApp base = e.getValue();
            mAllApps.add(new AppEntry(pkg, base.label, base.icon,
                    category, Prefs.isCustom(this, pkg)));
        }
        sortApps();
        applyFilter();
    }

    private void showAddDialog() {
        Collator collator = Collator.getInstance(
                getResources().getConfiguration().getLocales().get(0));
        List<String> candidatePackages = new ArrayList<>();
        for (String pkg : mInstalledApps.keySet()) {
            if (Prefs.resolveCategory(this, pkg) == null) {
                candidatePackages.add(pkg);
            }
        }
        if (candidatePackages.isEmpty()) {
            Toast.makeText(this, R.string.no_other_apps, Toast.LENGTH_SHORT).show();
            return;
        }
        Collections.sort(candidatePackages, (a, b) -> {
            String la = mInstalledApps.get(a).label;
            String lb = mInstalledApps.get(b).label;
            int c = collator.compare(la, lb);
            return c != 0 ? c : a.compareTo(b);
        });
        CharSequence[] labels = new CharSequence[candidatePackages.size()];
        for (int i = 0; i < candidatePackages.size(); i++) {
            String pkg = candidatePackages.get(i);
            labels[i] = mInstalledApps.get(pkg).label + " (" + pkg + ")";
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.choose_app_title)
                .setItems(labels, (dialog, which) -> {
                    if (which >= 0 && which < candidatePackages.size()) {
                        showCategoryDialog(candidatePackages.get(which));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showCategoryDialog(String packageName) {
        String[] options = {
                getString(R.string.category_game_option),
                getString(R.string.category_video_option)
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.choose_category_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        Prefs.setCategory(this, packageName, Prefs.CATEGORY_GAME);
                        rebuildEntries();
                    } else if (which == 1) {
                        showNewVideoActivityDialog(packageName);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showNewVideoActivityDialog(String packageName) {
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        TextView note = new TextView(this);
        note.setText(R.string.activity_input_note);
        note.setTextSize(12);
        container.addView(note);

        EditText input = new EditText(this);
        input.setHint(R.string.activity_input_hint);
        input.setSingleLine(false);
        container.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.activity_input_title)
                .setView(container)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    Prefs.setCategory(this, packageName, Prefs.CATEGORY_VIDEO);
                    Prefs.setManualActivity(this, packageName,
                            input.getText() != null ? input.getText().toString() : "");
                    rebuildEntries();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showConfigDialog(AppEntry entry) {
        final String pkg = entry.packageName;
        final boolean video = Prefs.CATEGORY_VIDEO.equals(entry.category);
        final boolean custom = entry.custom;
        final CloudConfig.Params defaults = Prefs.loadParams(this, pkg);
        final boolean cloudSharpness = !video && CloudConfig.hasCloudSharpness(this, pkg);

        View content = LayoutInflater.from(this).inflate(R.layout.dialog_app_profile, null);
        TextView categoryNote = content.findViewById(R.id.category_note);
        TextView videoActivityNote = content.findViewById(R.id.video_activity_note);
        View activityInputLayout = content.findViewById(R.id.activity_input_layout);
        EditText activityInput = content.findViewById(R.id.activity_input);
        MaterialSwitch ldsr = content.findViewById(R.id.ldsr_check);
        MaterialSwitch memc = content.findViewById(R.id.memc_check);
        MaterialSwitch limitFps = content.findViewById(R.id.limit_fps_check);
        MaterialSwitch sdr2hdr = content.findViewById(R.id.sdr2hdr_check);
        MaterialSwitch sharpness = content.findViewById(R.id.sharpness_check);
        View inputFpsRow = content.findViewById(R.id.input_fps_row);
        Spinner inputFps = content.findViewById(R.id.input_fps);
        EditText memcMode = content.findViewById(R.id.memc_mode);
        EditText ldsrMode = content.findViewById(R.id.ldsr_mode);
        EditText ldsrV2Mode = content.findViewById(R.id.ldsr_v2_mode);
        EditText sdr2hdrMode = content.findViewById(R.id.sdr2hdr_mode);
        EditText sharpnessMode = content.findViewById(R.id.sharpness_mode);
        EditText gexMode = content.findViewById(R.id.gex_mode);
        View advancedSection = content.findViewById(R.id.advanced_section);

        if (video) {
            if (custom) {
                categoryNote.setText(R.string.category_video_custom);
                videoActivityNote.setText(R.string.video_activity_note_custom);
                videoActivityNote.setVisibility(View.VISIBLE);
                activityInputLayout.setVisibility(View.VISIBLE);
                activityInput.setText(Prefs.manualActivity(this, pkg));
            } else {
                categoryNote.setText(R.string.category_video_stock);
                List<String> names = new ArrayList<>();
                for (VideoConfig.ActivityEntry a : VideoConfig.activities(this, pkg)) {
                    names.add(a.name);
                }
                videoActivityNote.setText(getString(R.string.video_activity_note_stock,
                        TextUtils.join("\n", names)));
                videoActivityNote.setVisibility(View.VISIBLE);
                activityInputLayout.setVisibility(View.GONE);
            }
            inputFpsRow.setVisibility(View.GONE);
            limitFps.setVisibility(View.GONE);
            advancedSection.setVisibility(View.GONE);
        } else {
            categoryNote.setText(custom ? R.string.category_game_other
                    : R.string.category_game_cloud);
            videoActivityNote.setVisibility(View.GONE);
            activityInputLayout.setVisibility(View.GONE);
            inputFpsRow.setVisibility(View.VISIBLE);
            limitFps.setVisibility(View.VISIBLE);
            advancedSection.setVisibility(View.VISIBLE);
        }

        ldsr.setChecked(Prefs.flag(this, pkg, Prefs.KEY_LDSR));
        memc.setChecked(Prefs.flag(this, pkg, Prefs.KEY_MEMC));
        sdr2hdr.setChecked(Prefs.flag(this, pkg, Prefs.KEY_SDR2HDR));
        sharpness.setChecked(Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS));
        limitFps.setChecked(!video && Prefs.flag(this, pkg, Prefs.KEY_LIMIT_FPS));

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
        if (!cloudSharpness && !video
                && Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS)
                && savedSharpnessMode <= 0) {
            savedSharpnessMode = 1;
        }
        sharpnessMode.setText(formatMode(savedSharpnessMode));
        gexMode.setText(formatMode(defaults.gexMode));

        if (!video && !cloudSharpness) {
            sharpness.setOnCheckedChangeListener((buttonView, isChecked) ->
                    sharpnessMode.setText(formatMode(isChecked ? 1 : 0)));
        }

        Runnable updateEnabled = () -> {
            if (video) {
                inputFps.setEnabled(false);
                limitFps.setEnabled(false);
                limitFps.setChecked(false);
                return;
            }
            boolean memcOn = memc.isChecked();
            inputFps.setEnabled(memcOn);
            limitFps.setEnabled(memcOn);
            if (!memcOn) {
                limitFps.setChecked(false);
            }
        };
        memc.setOnCheckedChangeListener((buttonView, isChecked) -> updateEnabled.run());
        updateEnabled.run();

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(entry.label + "\n" + pkg)
                .setView(content)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    Prefs.setFlag(this, pkg, Prefs.KEY_LDSR, ldsr.isChecked());
                    Prefs.setFlag(this, pkg, Prefs.KEY_MEMC, memc.isChecked());
                    Prefs.setFlag(this, pkg, Prefs.KEY_SDR2HDR, sdr2hdr.isChecked());
                    boolean sharpnessOn = sharpness.isChecked();
                    Prefs.setFlag(this, pkg, Prefs.KEY_SHARPNESS, sharpnessOn);
                    Prefs.setFlag(this, pkg, Prefs.KEY_LIMIT_FPS,
                            !video && memc.isChecked() && limitFps.isChecked());
                    Prefs.setFlag(this, pkg, Prefs.KEY_VIDEO_MODE, false);

                    if (!video) {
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
                            sharpnessValue = parseMode(sharpnessMode, defaults.sharpnessMode);
                        } else {
                            sharpnessValue = sharpnessOn ? parseMode(sharpnessMode, 1) : 0;
                            if (sharpnessOn && sharpnessValue <= 0) {
                                sharpnessValue = 1;
                            }
                        }
                        Prefs.setInt(this, pkg, Prefs.KEY_SHARPNESS_MODE, sharpnessValue);
                        Prefs.setInt(this, pkg, Prefs.KEY_GEX_MODE,
                                parseMode(gexMode, defaults.gexMode));
                    } else if (custom) {
                        Prefs.setManualActivity(this, pkg,
                                activityInput.getText() != null
                                        ? activityInput.getText().toString() : "");
                    }
                    sortApps();
                    applyFilter();
                })
                .setNeutralButton(R.string.reset_defaults, (dialog, which) -> {
                    Prefs.resetPackage(this, pkg);
                    sortApps();
                    applyFilter();
                })
                .setNegativeButton(R.string.cancel, null);
        builder.show();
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
        boolean video = Prefs.CATEGORY_VIDEO.equals(entry.category);
        boolean ldsr = Prefs.flag(this, pkg, Prefs.KEY_LDSR);
        boolean memc = Prefs.flag(this, pkg, Prefs.KEY_MEMC);
        boolean sdr2hdr = Prefs.flag(this, pkg, Prefs.KEY_SDR2HDR);
        boolean sharpness = Prefs.flag(this, pkg, Prefs.KEY_SHARPNESS);
        String category = getString(entry.custom
                ? (video ? R.string.category_custom_video_short
                         : R.string.category_other_game_short)
                : (video ? R.string.category_stock_video_short
                         : R.string.category_cloud_game_short));
        StringBuilder sb = new StringBuilder(category);
        if (!ldsr && !memc && !sdr2hdr && !sharpness) {
            sb.append(" · ").append(getString(R.string.summary_off));
        } else {
            if (ldsr) {
                sb.append(" · ").append(getString(R.string.summary_ldsr));
            }
            if (memc) {
                if (video) {
                    sb.append(" · ").append(getString(R.string.summary_memc_video));
                } else {
                    int input = Prefs.intValue(this, pkg, Prefs.KEY_INPUT_FPS,
                            Prefs.defaultInputFps(this, pkg));
                    sb.append(" · ").append(getString(R.string.summary_memc, input));
                }
            }
            if (sdr2hdr) {
                sb.append(" · ").append(getString(R.string.summary_sdr2hdr));
            }
            if (sharpness) {
                sb.append(" · ").append(getString(R.string.summary_sharpness));
            }
            if (!video && memc
                    && Prefs.flag(this, pkg, Prefs.KEY_LIMIT_FPS)) {
                int input = Prefs.intValue(this, pkg, Prefs.KEY_INPUT_FPS,
                        Prefs.defaultInputFps(this, pkg));
                sb.append(" · ").append(getString(R.string.summary_limit, input));
            }
        }
        if (video && entry.custom
                && Prefs.manualActivity(this, pkg).trim().isEmpty()) {
            sb.append(" · ").append(getString(R.string.summary_activity_missing));
        }
        return sb.toString();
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
        mRows.clear();
        String[] categories = {Prefs.CATEGORY_GAME, Prefs.CATEGORY_VIDEO};
        for (String category : categories) {
            List<AppEntry> matches = new ArrayList<>();
            for (AppEntry entry : mAllApps) {
                if (!category.equals(entry.category)) {
                    continue;
                }
                if (!query.isEmpty()
                        && !entry.label.toLowerCase(Locale.ROOT).contains(query)
                        && !entry.packageName.toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                matches.add(entry);
            }
            if (matches.isEmpty()) {
                continue;
            }
            int headerRes = Prefs.CATEGORY_GAME.equals(category)
                    ? R.string.section_games : R.string.section_videos;
            mRows.add(new Row(getString(headerRes, matches.size()), null));
            for (AppEntry entry : matches) {
                mRows.add(new Row(null, entry));
            }
        }
        mAdapter.notifyDataSetChanged();
    }

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return mRows.size();
        }

        @Override
        public Object getItem(int position) {
            return mRows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return mRows.get(position).entry == null ? 0 : 1;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row row = mRows.get(position);
            if (row.entry == null) {
                TextView header = (TextView) convertView;
                if (header == null) {
                    header = (TextView) LayoutInflater.from(DisplayEnhanceActivity.this)
                            .inflate(R.layout.item_header, parent, false);
                }
                header.setText(row.header);
                return header;
            }
            View view = convertView;
            if (view == null || !(view instanceof ViewGroup)) {
                view = LayoutInflater.from(DisplayEnhanceActivity.this)
                        .inflate(R.layout.item_app, parent, false);
            }
            AppEntry entry = row.entry;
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
