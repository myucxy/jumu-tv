package io.github.mydouyintv;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

final class TvChoiceMenu {
    private final TvUi ui;
    private final View anchor;
    private final PopupWindow popup;
    private final ListView list;
    private final int rowHeight;

    TvChoiceMenu(TvUi ui, View anchor) {
        this.ui = ui;
        this.anchor = anchor;
        rowHeight = ui.dp(46);
        list = new ListView(ui.context);
        list.setDivider(null);
        list.setPadding(ui.dp(5), 0, ui.dp(5), 0);
        list.setSelector(ui.shape(TvUi.tint(TvUi.PANEL, ui.accent, 0.25f), ui.accent));
        int width = Math.min(300, ui.context.getResources().getConfiguration().screenWidthDp - 36);
        popup = new PopupWindow(list, ui.dp(width), rowHeight, true);
        popup.setBackgroundDrawable(ui.shape(0xFF20202A, TvUi.OUTLINE, 14));
        popup.setElevation(ui.dp(12));
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOnDismissListener(anchor::requestFocusFromTouch);
    }

    boolean isShowing() { return popup.isShowing(); }

    void showStatus(String text, Runnable retry) {
        showItems(Collections.singletonList(new MediaEntry(text, "", "")), null, item -> {
            if (retry != null) retry.run();
        });
    }

    void showChoices(List<MediaEntry> items, String current, Consumer<MediaEntry> select) {
        if (items.isEmpty()) {
            showStatus("暂无选项", null);
            return;
        }
        showItems(items, current, item -> {
            popup.dismiss();
            select.accept(item);
        });
    }

    private void showItems(List<MediaEntry> items, String current, Consumer<MediaEntry> choose) {
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public MediaEntry getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView label = recycled instanceof TextView old ? old : ui.text("", 15, TvUi.TEXT);
                MediaEntry item = getItem(position);
                boolean checked = item.url().equals(current);
                String title = item.group().isEmpty() ? item.title() : item.title() + " · " + item.group();
                label.setText((checked ? "✓  " : "     ") + title);
                label.setTextColor(checked ? ui.accent : TvUi.TEXT);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setPadding(ui.dp(10), 0, ui.dp(10), 0);
                label.setLayoutParams(new AbsListView.LayoutParams(-1, rowHeight));
                return label;
            }
        });
        list.setOnItemClickListener((parent, row, index, id) -> choose.accept(items.get(index)));
        int offset = ui.dp(6);
        int available = popup.getMaxAvailableHeight(anchor, offset);
        int height = Math.min(Math.min(7, items.size()) * rowHeight, Math.max(rowHeight, available));
        if (popup.isShowing()) popup.update(popup.getWidth(), height);
        else {
            popup.setHeight(height);
            popup.showAsDropDown(anchor, 0, offset, Gravity.RIGHT);
        }
        list.requestFocusFromTouch();
        int selected = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).url().equals(current)) {
                selected = i;
                break;
            }
        }
        list.setSelection(selected);
    }
}
