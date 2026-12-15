package com.eb210.rfinal;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.widget.Button;
import android.widget.Toast;

/** 尚未完成的功能：按鈕變灰、標上「開發中」，按下只提示，不進入功能。 */
final class InDevelopment {

    private InDevelopment() {
    }

    static void mark(Button button, String label) {
        button.setText(label + "（開發中）");
        button.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#D6D6D6")));
        button.setTextColor(Color.parseColor("#7A7A7A"));
        button.setOnClickListener(v -> Toast.makeText(v.getContext(),
                label + "還在開發中，敬請期待", Toast.LENGTH_SHORT).show());
    }
}
