package io.github.mydouyintv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.TextView;

import java.util.Locale;

final class TvUi {
    static final int BACKGROUND = 0xFF0D0D13;
    static final int PANEL = 0xFF1B1B26;
    static final int TEXT = 0xFFF7F5FA;
    static final int MUTED = 0xFFBDB9CB;
    static final int MINT = 0xFF9CE4D2;
    static final int OUTLINE = 0xFF343241;

    final Context context;
    int accent = MINT;

    TvUi(Context context) {
        this.context = context;
    }

    int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    TextView text(String title, float size, int color) {
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextColor(color);
        label.setTextSize(size);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setIncludeFontPadding(false);
        return label;
    }

    TextView action(String title, Runnable callback) {
        TextView button = action(title);
        button.setOnClickListener(view -> callback.run());
        return button;
    }

    TextView action(String title) {
        TextView button = text(title, 14, TEXT);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(16), 0, dp(16), 0);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_focused}, shape(tint(0xFF22202B, accent, 0.23f), accent, 20));
        states.addState(new int[] {android.R.attr.state_selected}, shape(tint(PANEL, accent, 0.18f), Color.TRANSPARENT, 20));
        states.addState(new int[0], shape(PANEL, OUTLINE, 20));
        button.setBackground(states);
        button.setFocusable(true);
        return button;
    }

    GradientDrawable shape(int fill, int line) {
        return shape(fill, line, 13);
    }

    GradientDrawable shape(int fill, int line, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        result.setStroke(dp(line == accent ? 2 : 1), line);
        return result;
    }

    static int tint(int base, int color, float amount) {
        return Color.rgb(Math.round(Color.red(base) * (1 - amount) + Color.red(color) * amount),
                Math.round(Color.green(base) * (1 - amount) + Color.green(color) * amount),
                Math.round(Color.blue(base) * (1 - amount) + Color.blue(color) * amount));
    }

    static String duration(long seconds) {
        if (seconds < 1) return "";
        if (seconds < 3600) return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
