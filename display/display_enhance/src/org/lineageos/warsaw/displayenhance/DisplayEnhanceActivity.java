package org.lineageos.warsaw.displayenhance;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class DisplayEnhanceActivity extends Activity {
    private final ArrayList<AppEntry> mAllApps = new ArrayList<>();
    private final ArrayList<AppEntry> mFilteredApps = new ArrayList<>();
    private EditText mSearch;
    private AppAdapter mAdapter;

    private static final class AppEntry {
        final String packageName;
        final String label;

        AppEntry(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_display_enhance);

        Switch master = findViewById(R.id.master_switch);
        master.setChecked(Prefs.masterEnabled(this));
        master.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.get(this).edit().putBoolean(Prefs.KEY_MASTER, isChecked).apply());

        mSearch = findViewById(R.id.search);
        ListView list = findViewById(R.id.app_list);
        mAdapter = new AppAdapter();
        list.setAdapter(mAdapter);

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
            entries.put(pkg, new AppEntry(pkg, label != null ? label.toString() : pkg));
        }

        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName == null || ai.packageName.equals(getPackageName())
                        || entries.containsKey(ai.packageName)
                        || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    continue;
                }
                CharSequence label = ai.loadLabel(pm);
                entries.put(ai.packageName,
                        new AppEntry(ai.packageName, label != null ? label.toString() : ai.packageName));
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

            CheckBox ldsr = view.findViewById(R.id.ldsr_check);
            CheckBox memc = view.findViewById(R.id.memc_check);
            ldsr.setOnCheckedChangeListener(null);
            memc.setOnCheckedChangeListener(null);
            ldsr.setChecked(Prefs.flag(DisplayEnhanceActivity.this, entry.packageName,
                    Prefs.KEY_LDSR));
            memc.setChecked(Prefs.flag(DisplayEnhanceActivity.this, entry.packageName,
                    Prefs.KEY_MEMC));
            ldsr.setOnCheckedChangeListener((buttonView, isChecked) ->
                    Prefs.setFlag(DisplayEnhanceActivity.this, entry.packageName,
                            Prefs.KEY_LDSR, isChecked));
            memc.setOnCheckedChangeListener((buttonView, isChecked) ->
                    Prefs.setFlag(DisplayEnhanceActivity.this, entry.packageName,
                            Prefs.KEY_MEMC, isChecked));
            return view;
        }
    }
}
