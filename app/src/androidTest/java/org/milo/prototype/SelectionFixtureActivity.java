package org.milo.prototype;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Test APK only. Pure framework Java so this separate app needs no target runtime. */
public class SelectionFixtureActivity extends Activity {
    private void title(LinearLayout body, String value) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextSize(23); view.setPadding(0, 15, 0, 15);
        body.addView(view);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL); body.setPadding(24, 30, 24, 24);
        title(body, "Selection control test");
        for (String section : new String[]{"Name", "Address"}) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            title(row, section);
            Button edit = new Button(this);
            edit.setText("Edit");
            edit.setAllCaps(false);
            row.addView(edit);
            body.addView(row);
        }
        RadioGroup nativeGroup = new RadioGroup(this);
        String[] labels = {"Option One", "Option Two", "Option Three"};
        for (int i = 0; i < labels.length; i++) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId()); radio.setText(labels[i]); radio.setTextSize(19);
            radio.setChecked(i == 0); nativeGroup.addView(radio);
        }
        body.addView(nativeGroup);
        title(body, "Choose a layout");
        RadioButton[] indicators = new RadioButton[3];
        String[] choices = {"Compact", "Comfortable", "Spacious"};
        for (int i = 0; i < choices.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(100); row.setClickable(true); row.setFocusable(true);
            TextView text = new TextView(this); text.setText(choices[i]); text.setTextSize(21);
            row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            RadioButton indicator = new RadioButton(this);
            indicator.setChecked(i == 1); indicator.setClickable(false); indicator.setFocusable(false);
            indicators[i] = indicator; row.addView(indicator);
            row.setOnClickListener(v -> {
                for (int j = 0; j < indicators.length; j++) indicators[j].setChecked(j == index);
            });
            body.addView(row);
        }
        Switch extra = new Switch(this); extra.setText("Extra contrast"); extra.setStateDescription("Off");
        body.addView(extra);
        EditText notes = new EditText(this); notes.setHint("Notes"); notes.setText("private fixture value");
        notes.setStateDescription("private fixture state"); body.addView(notes);
        body.setFocusableInTouchMode(true); body.requestFocus(); setContentView(body);
    }
}
