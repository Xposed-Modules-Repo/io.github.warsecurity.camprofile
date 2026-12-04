package com.camprofile;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.*;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public class MainActivity extends Activity {
    private volatile XposedService svc;
    private ListView list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 32);

        list = new ListView(this);
        String[] names = new String[Profiles.ALL.length];
        for (int i = 0; i < names.length; i++) names[i] = Profiles.ALL[i][1] + "  |  " + Profiles.ALL[i][0];
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, names));
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        list.setItemChecked(2, true);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button save = new Button(this);
        save.setText("Save");
        save.setOnClickListener(v -> {
            XposedService s = svc;
            if (s == null) {
                Toast.makeText(this, "Module not active in LSPosed yet", Toast.LENGTH_LONG).show();
                return;
            }
            int idx = list.getCheckedItemPosition();
            if (idx < 0) idx = 2;
            s.getRemotePreferences("profile").edit().putInt("idx", idx).apply();
            Toast.makeText(this, "Saved: " + Profiles.ALL[idx][0], Toast.LENGTH_SHORT).show();
        });
        root.addView(save);
        setContentView(root);

        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override public void onServiceBind(XposedService s) {
                svc = s;
                final int idx = s.getRemotePreferences("profile").getInt("idx", 2);
                runOnUiThread(() -> list.setItemChecked(idx, true));
            }
            @Override public void onServiceDied(XposedService s) { svc = null; }
        });
    }
}
