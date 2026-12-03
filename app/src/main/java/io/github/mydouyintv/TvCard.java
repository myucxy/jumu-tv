package io.github.mydouyintv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class TvCard extends FrameLayout {
    record Item(MediaEntry media, String cover, String badge) {}

    private final ImageView art;
    private final TextView title;
    private final TextView subtitle;
    private final TextView badge;

    TvCard(TvUi ui, int height, String glyph, int accent) {
        super(ui.context);
        setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(height)));
        setBackground(ui.shape(TvUi.PANEL, TvUi.OUTLINE));
        setClipToOutline(true);

        TextView fallback = ui.text(glyph, 40, TvUi.tint(TvUi.MUTED, accent, 0.65f));
        fallback.setGravity(Gravity.CENTER);
        fallback.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        fallback.setPadding(0, 0, 0, ui.dp(28));
        fallback.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{TvUi.tint(0xFF24222E, accent, 0.2f), 0xFF171620}));
        addView(fallback, new LayoutParams(-1, -1));

        art = new ImageView(ui.context);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(art, new LayoutParams(-1, -1));

        LinearLayout labels = new LinearLayout(ui.context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(ui.dp(12), ui.dp(26), ui.dp(12), ui.dp(10));
        labels.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000E0D14, 0xEF100F16, 0xFF100F16}));
        title = ui.text("", 15, TvUi.TEXT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(title);
        subtitle = ui.text("", 12, TvUi.MUTED);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subtitleSize = new LinearLayout.LayoutParams(-1, -2);
        subtitleSize.topMargin = ui.dp(4);
        labels.addView(subtitle, subtitleSize);
        addView(labels, new LayoutParams(-1, -2, Gravity.BOTTOM));

        badge = ui.text("", 11, TvUi.TEXT);
        badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        badge.setPadding(ui.dp(7), ui.dp(4), ui.dp(7), ui.dp(4));
        badge.setBackground(ui.shape(0xD914131B, Color.TRANSPARENT, 7));
        LayoutParams chip = new LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        chip.setMargins(0, ui.dp(8), ui.dp(8), 0);
        addView(badge, chip);

        StateListDrawable focus = new StateListDrawable();
        focus.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_window_focused},
                ui.shape(Color.TRANSPARENT, accent));
        focus.addState(new int[0], ui.shape(Color.TRANSPARENT, 0x453F3C4B));
        setForeground(focus);
    }

    void bind(Item item, CoverImages images) {
        title.setText(item.media().title());
        subtitle.setText(item.media().group());
        subtitle.setVisibility(item.media().group().isEmpty() ? GONE : VISIBLE);
        badge.setText(item.badge());
        badge.setVisibility(item.badge().isEmpty() ? GONE : VISIBLE);
        images.bind(art, item.cover());
    }
}
