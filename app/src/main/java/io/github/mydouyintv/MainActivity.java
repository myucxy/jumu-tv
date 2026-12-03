package io.github.mydouyintv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

public final class MainActivity extends Activity {
    private static final int PICK_MEDIA = 1;
    private static final int ALLOW_UPDATE_INSTALL = 2;
    private final ExecutorService network = Executors.newFixedThreadPool(3);
    private final SourceClient sourceClient = new SourceClient();
    private final Bilibili bilibili = new Bilibili();
    private final CoverImages covers = new CoverImages();
    private final LruCache<String, CardPosition> gridPositions = new LruCache<>(24);
    private final EnumMap<Platform, Runnable> modePages = new EnumMap<>(Platform.class);
    private final EnumMap<ProviderFilter, List<MediaEntry>> filterOptions = new EnumMap<>(ProviderFilter.class);
    private TvUi ui;
    private MediaStore store;
    private ProviderBridge bridge;
    private TvPlayer player;
    private TvUpdater updater;
    private LinearLayout page;
    private LinearLayout navigation;
    private TextView brandButton;
    private View activeTab;
    private View firstPageAction;
    private TextView pageFilterButton;
    private ProviderFilter activeFilter;
    private String activeFilterValue;
    private Platform activeMode = Platform.DOUYIN;
    private String gridKey;
    private Runnable back = this::showLibrary;
    private Runnable returnFromMedia = this::showLibrary;
    private int requestVersion;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        ui = new TvUi(this);
        store = new MediaStore(this);
        bridge = new ProviderBridge(this);
        updater = new TvUpdater(this, ALLOW_UPDATE_INSTALL);
        showDouyin("feed", "", 0);
        updater.checkInBackground();
    }

    private LinearLayout layout(int orientation) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(orientation);
        return view;
    }

    private void shell(String selection, Runnable navigateBack) {
        releaseScreen();
        requestVersion++;
        back = navigateBack;
        for (Platform platform : Platform.values()) {
            if (platform.name.equals(selection)) activeMode = platform;
        }
        Platform mode = activeMode;
        ui.accent = mode.accent;
        gridKey = selection;
        activeTab = null;
        firstPageAction = null;
        pageFilterButton = null;
        activeFilter = null;
        activeFilterValue = null;
        LinearLayout root = layout(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{TvUi.tint(TvUi.BACKGROUND, ui.accent, 0.085f), TvUi.BACKGROUND, 0xFF0A0A10}));
        root.setPadding(ui.dp(28), ui.dp(14), ui.dp(28), ui.dp(20));
        LinearLayout header = layout(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(ui.dp(5), ui.dp(4), ui.dp(8), ui.dp(4));
        header.setBackground(ui.shape(0xE81A1923, TvUi.OUTLINE, 16));
        LinearLayout.LayoutParams headerSize = new LinearLayout.LayoutParams(-1, ui.dp(50));
        headerSize.bottomMargin = ui.dp(15);
        root.addView(header, headerSize);

        TextView brand = ui.action(mode.name + "  ▾");
        brandButton = brand;
        brand.setId(View.generateViewId());
        brand.setContentDescription("切换平台 · " + mode.name);
        brand.setSelected(true);
        brand.setOnClickListener(view -> showModeMenu(brand, mode));
        LinearLayout.LayoutParams brandSize = new LinearLayout.LayoutParams(ui.dp(144), ui.dp(38));
        brandSize.rightMargin = ui.dp(12);
        header.addView(brand, brandSize);

        HorizontalScrollView tabs = new HorizontalScrollView(this);
        tabs.setHorizontalScrollBarEnabled(false);
        tabs.setFocusable(false);
        navigation = layout(LinearLayout.HORIZONTAL);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        tabs.addView(navigation, new HorizontalScrollView.LayoutParams(-2, -1));
        header.addView(tabs, new LinearLayout.LayoutParams(0, -1, 1));
        buildTabs(mode);
        View previous = brand;
        brand.setNextFocusLeftId(brand.getId());
        for (int i = 0; i < navigation.getChildCount(); i++) {
            View tab = navigation.getChildAt(i);
            previous.setNextFocusRightId(tab.getId());
            tab.setNextFocusLeftId(previous.getId());
            previous = tab;
        }
        previous.setNextFocusRightId(previous.getId());

        page = layout(LinearLayout.VERTICAL);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private void showModeMenu(View anchor, Platform selected) {
        LinearLayout choices = layout(LinearLayout.VERTICAL);
        choices.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
        PopupWindow menu = new PopupWindow(choices, ui.dp(216), -2, true);
        menu.setBackgroundDrawable(ui.shape(0xFF20202A, TvUi.OUTLINE, 17));
        menu.setElevation(ui.dp(14));
        menu.setOutsideTouchable(true);
        View selectedItem = null;
        for (Platform mode : Platform.values()) {
            View item = addModeOption(choices, mode.name, mode.glyph, mode.accent, mode == selected, () -> {
                menu.dismiss();
                if (mode != selected) switchMode(mode);
            });
            item.setFocusableInTouchMode(true);
            if (mode == selected) selectedItem = item;
        }
        addModeOption(choices, updater.menuTitle(), "更", ui.accent, false, () -> {
            menu.dismiss();
            updater.checkFromMenu();
        }).setFocusableInTouchMode(true);
        menu.setOnDismissListener(anchor::requestFocusFromTouch);
        menu.showAsDropDown(anchor, 0, ui.dp(5));
        if (selectedItem != null) selectedItem.post(selectedItem::requestFocus);
    }

    private void switchMode(Platform mode) {
        Runnable lastPage = modePages.get(mode);
        if (lastPage != null) {
            lastPage.run();
            return;
        }
        switch (mode) {
            case DOUYIN -> showDouyin("feed", "", 0);
            case BILI -> showProvider(mode, "recommend", "", 0);
            case MYTV -> showLibrary();
            default -> showProvider(mode, "feed", "", 0);
        }
    }

    private void buildTabs(Platform mode) {
        addTab("历史", () -> showHistory(mode, null));
        switch (mode) {
            case DOUYIN -> {
                addTab("引力场", () -> showDouyin("feed", "", 0));
                addTab("精选", () -> showDouyin("picks", "0", 0));
                addTab("直播", () -> showDouyin("live", "", 0));
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
            }
            case HONGGUO -> {
                addTab("发现", () -> showProvider(mode, "feed", "", 0));
                addTab("榜单", () -> showProvider(mode, "ranking", "", 0));
                addTab("上新", () -> showProvider(mode, "new", "", 0));
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
            }
            case BILI -> {
                addTab("首页", () -> showProvider(mode, "recommend", "", 0));
                addTab("动态", this::showBiliDynamic);
                addTab("热门", () -> showBili(1, ""));
                addTab("排行榜", () -> showProvider(mode, "ranking", "", 0));
                addTab("番剧", () -> showProvider(mode, "bangumi", "", 0));
                addTab("直播", () -> showProvider(mode, "live", "", 0));
                addTab("我的", () -> showBiliAccount(() -> switchMode(mode)));
            }
            case TIKTOK -> {
                addTab("For You", () -> showProvider(mode, "feed", "", 0));
                addTab("直播", () -> showProvider(mode, "live", "", 0));
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
                addTab("海外代理", () -> showProxySettings(mode));
            }
            case YOUTUBE -> {
                addTab("首页", () -> showProvider(mode, "feed", "", 0));
                addTab("探索", anchor -> showProviderChoices(anchor, ProviderFilter.YOUTUBE_TOPICS));
                addTab("订阅", this::showYouTubeSubscriptions);
                addTab("直播", () -> showProvider(mode, "live", "", 0));
                addTab("我的", this::showYouTubeAccount);
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
                addTab("海外代理", () -> showProxySettings(mode));
            }
            case RENREN -> {
                addTab("首页", () -> showProvider(mode, "feed", "", 0));
                addTab("频道", anchor -> showProviderChoices(anchor, ProviderFilter.RENREN_CHANNELS));
                addTab("榜单", anchor -> showProviderChoices(anchor, ProviderFilter.RENREN_BOARDS));
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
            }
            case MYTV -> {
                addTab("片源", this::showLibrary);
                addTab("添加链接", this::addSource);
                addTab("打开文件", this::pickFile);
                addTab("本机收藏", () -> showSaved(MediaStore.FAVORITES, "本机收藏", mode));
            }
        }
    }

    private void addTab(String title, Runnable open) {
        addTab(title, anchor -> open.run());
    }

    private void addTab(String title, Consumer<View> open) {
        TextView tab = ui.action(title);
        tab.setOnClickListener(anchor -> {
            LinearLayout oldNavigation = navigation;
            open.accept(anchor);
            if (navigation != oldNavigation) {
                View target = currentTab();
                target.post(() -> {
                    if (target.isAttachedToWindow()) target.requestFocusFromTouch();
                });
            }
        });
        tab.setId(View.generateViewId());
        tab.setContentDescription(title);
        tab.setSingleLine(true);
        tab.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, ui.dp(36));
        size.rightMargin = ui.dp(6);
        navigation.addView(tab, size);
    }

    private void selectTab(String title) {
        activeTab = null;
        for (int i = 0; i < navigation.getChildCount(); i++) {
            View item = navigation.getChildAt(i);
            item.setSelected(title.contentEquals(item.getContentDescription()));
            if (item.isSelected()) activeTab = item;
        }
    }

    private View currentTab() {
        return activeTab == null ? navigation.getChildAt(0) : activeTab;
    }

    private void focusBelowNavigation(View target) {
        brandButton.setNextFocusDownId(target.getId());
        for (int i = 0; i < navigation.getChildCount(); i++) {
            navigation.getChildAt(i).setNextFocusDownId(target.getId());
        }
    }

    private void connectContentFocus(View collection) {
        collection.setNextFocusUpId(contentReturnTarget().getId());
        if (pageFilterButton != null) pageFilterButton.setNextFocusDownId(collection.getId());
        if (firstPageAction == null) {
            focusBelowNavigation(pageFilterButton == null ? collection : pageFilterButton);
        } else if (firstPageAction.getParent() instanceof LinearLayout toolbar) {
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                toolbar.getChildAt(i).setNextFocusDownId(collection.getId());
            }
        }
    }

    private View contentReturnTarget() {
        if (pageFilterButton != null) return pageFilterButton;
        return firstPageAction == null ? currentTab() : firstPageAction;
    }

    private View addModeOption(LinearLayout rail, String title, String glyph, int accent, boolean current, Runnable open) {
        LinearLayout action = layout(LinearLayout.HORIZONTAL);
        action.setId(View.generateViewId());
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setPadding(ui.dp(6), 0, ui.dp(4), 0);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, ui.shape(TvUi.tint(TvUi.PANEL, accent, 0.24f), accent));
        states.addState(new int[]{android.R.attr.state_selected}, ui.shape(TvUi.tint(TvUi.PANEL, accent, 0.14f), Color.TRANSPARENT));
        states.addState(new int[0], ui.shape(Color.TRANSPARENT, Color.TRANSPARENT));
        action.setBackground(states);
        action.setFocusable(true);
        action.setContentDescription(title);
        action.setOnClickListener(view -> open.run());
        action.setSelected(current);
        TextView label = ui.text(glyph, 12, accent);
        label.setGravity(Gravity.CENTER);
        label.setBackground(ui.shape(TvUi.tint(TvUi.PANEL, accent, 0.17f), Color.TRANSPARENT, 7));
        action.addView(label, new LinearLayout.LayoutParams(ui.dp(23), ui.dp(23)));
        TextView text = ui.text(title, 13, TvUi.TEXT);
        text.setPadding(ui.dp(8), 0, 0, 0);
        text.setSingleLine();
        action.addView(text, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-1, ui.dp(34));
        rail.addView(action, item);
        return action;
    }

    private void heading(String title, String description, int accent) {
        gridKey += "\n" + title + "\n" + description;
        TextView name = ui.text(title, 27, TvUi.TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        page.addView(name, new LinearLayout.LayoutParams(-1, -2));
        if (!description.isEmpty()) {
            TextView help = ui.text(description, 14, TvUi.tint(TvUi.MUTED, accent, 0.32f));
            help.setMaxLines(2);
            help.setEllipsize(TextUtils.TruncateAt.END);
            help.setPadding(0, ui.dp(7), 0, ui.dp(5));
            page.addView(help);
        }
    }

    private void detailHeading(String title, String description, String cover, Platform platform) {
        gridKey += "\n" + title;
        LinearLayout row = layout(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, ui.dp(4));
        if (!cover.isEmpty()) {
            ImageView picture = new ImageView(this);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setBackground(ui.shape(TvUi.PANEL, TvUi.OUTLINE));
            picture.setClipToOutline(true);
            LinearLayout.LayoutParams frame = new LinearLayout.LayoutParams(ui.dp(platform.episodic ? 64 : 112), ui.dp(platform.episodic ? 90 : 66));
            frame.rightMargin = ui.dp(15);
            row.addView(picture, frame);
            covers.bind(picture, cover);
        }
        LinearLayout metadata = layout(LinearLayout.VERTICAL);
        TextView name = ui.text(title, 26, TvUi.TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        metadata.addView(name);
        if (!description.isEmpty()) {
            TextView help = ui.text(description, 14, TvUi.tint(TvUi.MUTED, platform.accent, 0.32f));
            help.setPadding(0, ui.dp(7), 0, 0);
            help.setMaxLines(2);
            help.setEllipsize(TextUtils.TruncateAt.END);
            metadata.addView(help);
        }
        row.addView(metadata, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(row);
    }

    private LinearLayout actions() {
        return actions(null);
    }

    private LinearLayout browseActions(String viewKey, String context) {
        return browseActions(viewKey, context, null, null);
    }

    private LinearLayout browseActions(String viewKey, String context, String filterLabel, Consumer<View> openFilter) {
        gridKey += "\n" + viewKey;
        return actions(context, filterLabel, openFilter);
    }

    private LinearLayout actions(String context) {
        return actions(context, null, null);
    }

    private LinearLayout actions(String context, String filterLabel, Consumer<View> openFilter) {
        LinearLayout bar = layout(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView controls = new HorizontalScrollView(this);
        controls.setHorizontalScrollBarEnabled(false);
        controls.setFocusable(false);
        controls.addView(bar, new HorizontalScrollView.LayoutParams(-2, -1));

        LinearLayout row = layout(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(controls, new LinearLayout.LayoutParams(0, -1, 1));
        if (filterLabel != null) {
            TextView button = ui.action(filterLabel + "  ▾");
            button.setId(View.generateViewId());
            button.setContentDescription(filterLabel);
            button.setSingleLine();
            button.setEllipsize(TextUtils.TruncateAt.END);
            button.setMaxWidth(ui.dp(Math.min(270, getResources().getConfiguration().screenWidthDp * 0.38f)));
            button.setNextFocusUpId(currentTab().getId());
            button.setNextFocusRightId(button.getId());
            button.setOnClickListener(openFilter::accept);
            pageFilterButton = button;
            focusBelowNavigation(button);
            LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(-2, ui.dp(36));
            buttonSize.leftMargin = ui.dp(12);
            row.addView(button, buttonSize);
        } else if (context != null && !context.isEmpty()) {
            TextView label = ui.text(context, 14, TvUi.MUTED);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setMaxWidth(ui.dp(Math.min(270, getResources().getConfiguration().screenWidthDp * 0.35f)));
            LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-2, -2);
            labelSize.leftMargin = ui.dp(12);
            row.addView(label, labelSize);
        }
        LinearLayout.LayoutParams rowSize = new LinearLayout.LayoutParams(-1, ui.dp(context == null ? 46 : 40));
        rowSize.topMargin = context == null ? ui.dp(8) : 0;
        rowSize.bottomMargin = ui.dp(10);
        page.addView(row, rowSize);
        return bar;
    }

    private TextView addAction(LinearLayout bar, String title, Runnable callback) {
        TextView item = ui.action(title, callback);
        item.setId(View.generateViewId());
        item.setNextFocusUpId(currentTab().getId());
        if (firstPageAction == null) {
            firstPageAction = item;
            focusBelowNavigation(item);
        }
        if (pageFilterButton != null) {
            if (bar.getChildCount() > 0) {
                View previous = bar.getChildAt(bar.getChildCount() - 1);
                previous.setNextFocusRightId(item.getId());
                item.setNextFocusLeftId(previous.getId());
            }
            item.setNextFocusRightId(pageFilterButton.getId());
            pageFilterButton.setNextFocusLeftId(item.getId());
        }
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, ui.dp(36));
        size.rightMargin = ui.dp(8);
        bar.addView(item, size);
        return item;
    }

    private void showLibrary() {
        modePages.put(Platform.MYTV, this::showLibrary);
        shell("影视库", this::finish);
        selectTab("片源");
        List<MediaEntry> sources = store.entries(MediaStore.SOURCES);
        if (sources.isEmpty()) {
            empty("还没有添加来源", "支持 M3U / M3U8、影视 JSON 订阅和可直接播放的视频地址。");
            View tab = currentTab();
            tab.post(tab::requestFocus);
        } else {
            entries(sources, (item, index) -> openSource(item, this::showLibrary),
                    (item, index) -> manage(item, MediaStore.SOURCES, this::showLibrary));
        }
    }

    private void showBili(int pageNumber, String keyword) {
        BrowseFeed<Bilibili.Video> feed = new BrowseFeed<>(pageNumber, Integer.MAX_VALUE,
                number -> keyword.isEmpty() ? bilibili.popular(number) : bilibili.search(keyword, number), Bilibili.Video::id);
        showBili(pageNumber, keyword, feed);
    }

    private void showBili(int pageNumber, String keyword, BrowseFeed<Bilibili.Video> feed) {
        Runnable resume = () -> showBili(pageNumber, keyword, feed);
        Runnable refresh = () -> showBili(pageNumber, keyword);
        modePages.put(Platform.BILI, resume);
        String section = Platform.BILI.name;
        shell(section, keyword.isEmpty() ? () -> showProvider(Platform.BILI, "recommend", "", 0) : () -> showBili(1, ""));
        selectTab("热门");
        LinearLayout bar = browseActions("popular\n" + keyword, keyword.isEmpty() ? "" : "搜索：" + keyword);
        TextView search = biliActions(bar, keyword, resume, refresh);
        search.post(search::requestFocus);
        browseFeed(feed, Platform.BILI, item -> new TvCard.Item(new MediaEntry(item.title(), item.id(), item.creator()),
                        item.cover(), item.duration()),
                index -> showBiliDetail(feed.items.get(index).id(), resume), null, "没有结果", "可以换个关键词搜索，或用 BV 号打开视频。");
    }

    private void showDouyin(String mode, String value, int pageNumber) {
        BrowseFeed<ProviderBridge.Video> feed = new BrowseFeed<>(pageNumber, "feed".equals(mode) ? pageNumber : 24,
                number -> bridge.videos(mode, value, number), ProviderBridge.Video::id);
        showDouyin(mode, value, pageNumber, feed);
    }

    private void showDouyin(String mode, String value, int pageNumber, BrowseFeed<ProviderBridge.Video> feed) {
        Runnable resume = () -> showDouyin(mode, value, pageNumber, feed);
        Runnable refresh = () -> showDouyin(mode, value, pageNumber);
        modePages.put(Platform.DOUYIN, resume);
        Runnable home = () -> showDouyin("feed", "", 0);
        String section = Platform.DOUYIN.name;
        shell(section, mode.equals("feed") ? this::finish : home);
        selectTab(switch (mode) {
            case "live" -> "直播";
            case "picks" -> "精选";
            default -> "引力场";
        });
        String context = "search".equals(mode) ? "搜索：" + value : "";
        LinearLayout bar = browseActions(mode + "\n" + value, context);
        TextView search = addAction(bar, "搜索", () -> textDialog("搜索抖音", "关键词", InputType.TYPE_CLASS_TEXT,
                keyword -> showDouyin("search", keyword, 0)));
        addAction(bar, "按链接打开", () -> textDialog("打开抖音视频", "视频编号或长链接", InputType.TYPE_CLASS_TEXT,
                text -> {
                    String id = ProviderBridge.extractId(text);
                    if (id == null) toast("请输入含视频编号的链接");
                    else showDouyinDetail(id, resume);
                }));
        addAction(bar, "刷新", refresh);
        search.post(search::requestFocus);
        browseFeed(feed, Platform.DOUYIN, item -> providerCard(item, item.live()),
                index -> playDouyin(feed.items, index, resume),
                index -> showDouyinDetail(feed.items.get(index), resume), "暂无视频", "可刷新推荐，或按已知视频链接打开。");
    }

    private void playDouyin(List<ProviderBridge.Video> videos, int index, Runnable goBack) {
        ProviderBridge.Video selected = videos.get(index);
        if (selected.playUrl() == null) {
            showDouyinDetail(selected, goBack);
            return;
        }
        List<MediaEntry> queue = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < videos.size(); i++) {
            if (i == index) start = queue.size();
            if (videos.get(i).playUrl() != null) queue.add(videos.get(i).entry());
        }
        play(queue, start, goBack);
    }

    private void showDouyinDetail(String id, Runnable goBack) {
        shell(Platform.DOUYIN.name, goBack);
        heading("抖音", "正在读取视频…", Platform.DOUYIN.accent);
        addAction(actions(), "返回", goBack);
        query(() -> bridge.detail(id), video -> showDouyinDetail(video, goBack), error -> {
            page.addView(ui.text(friendlyError(error), 16, TvUi.MUTED));
            addAction(actions(), "重试", () -> showDouyinDetail(id, goBack)).requestFocus();
        });
    }

    private void showDouyinDetail(ProviderBridge.Video video, Runnable goBack) {
        shell(Platform.DOUYIN.name, goBack);
        detailHeading(video.title(), video.author(), video.cover(), Platform.DOUYIN);
        LinearLayout bar = actions();
        if (video.playUrl() != null) {
            addAction(bar, "播放", () -> play(Collections.singletonList(video.entry()), 0,
                    () -> showDouyinDetail(video, goBack))).requestFocus();
        } else {
            empty("暂无法播放", "平台没有为这个条目返回可用的视频地址。");
        }
        if (!video.live()) addAction(bar, "评论", () -> showComments(Platform.DOUYIN, video.id(), video.title(), 0,
                () -> showDouyinDetail(video, goBack)));
        addAction(bar, "返回", goBack);
    }

    private void showComments(Platform platform, String id, String title, int pageNumber, Runnable goBack) {
        shell(platform.name, goBack);
        heading("评论", title, platform.accent);
        LinearLayout bar = actions();
        addAction(bar, "返回", goBack);
        TextView status = ui.text("正在读取评论…", 16, TvUi.MUTED);
        page.addView(status);
        query(() -> bridge.comments(platform.id, id, pageNumber), comments -> {
            page.removeView(status);
            List<MediaEntry> items = new ArrayList<>();
            for (ProviderBridge.Comment comment : comments) items.add(new MediaEntry(comment.content(), comment.author(), comment.author()));
            if (items.isEmpty()) empty("没有评论", "");
            else {
                if (pageNumber < 24) addAction(bar, "下一页", () -> showComments(platform, id, title, pageNumber + 1, goBack));
                entries(items, (item, index) -> new AlertDialog.Builder(this).setTitle(item.group())
                        .setMessage(item.title()).setPositiveButton("关闭", null).show(), (item, index) -> {});
            }
        }, error -> status.setText(friendlyError(error)));
    }

    private void showProvider(Platform platform, String mode, String value, int pageNumber) {
        showProvider(platform, mode, value, pageNumber, "");
    }

    private void showProvider(Platform platform, String mode, String value, int pageNumber, String category) {
        boolean paged = platform == Platform.RENREN && (mode.equals("feed") || mode.equals("ranking"))
                || platform == Platform.BILI && (mode.equals("live") || mode.equals("bangumi") || mode.equals("recommend"))
                || platform == Platform.TIKTOK && !mode.equals("feed");
        BrowseFeed<ProviderBridge.Video> feed = new BrowseFeed<>(pageNumber, paged ? 24 : pageNumber,
                number -> bridge.videos(platform.id, mode, value, number), ProviderBridge.Video::id);
        showProvider(platform, mode, value, pageNumber, category, feed);
    }

    private void showProvider(Platform platform, String mode, String value, int pageNumber, String category,
                              BrowseFeed<ProviderBridge.Video> feed) {
        Runnable resume = () -> showProvider(platform, mode, value, pageNumber, category, feed);
        Runnable refresh = () -> showProvider(platform, mode, value, pageNumber, category);
        modePages.put(platform, resume);
        Runnable home = () -> showProvider(platform, platform == Platform.BILI ? "recommend" : "feed", "", 0);
        boolean homepage = "recommend".equals(mode) || "feed".equals(mode) && value.isEmpty();
        shell(platform.name, homepage ? this::finish : home);
        String subtitle = !category.isEmpty() ? category : switch (mode) {
            case "search" -> "搜索 · " + value;
            case "live" -> "直播";
            case "recommend" -> "首页";
            case "dynamic" -> "动态";
            case "ranking" -> "排行榜";
            case "bangumi" -> "番剧";
            case "new" -> "上新";
            case "subscriptions" -> "订阅";
            default -> switch (platform) {
                case TIKTOK -> "For You";
                case RENREN, YOUTUBE -> "首页";
                default -> value.isEmpty() ? "发现" : value;
            };
        };
        selectTab(switch (mode) {
            case "topic" -> "探索";
            case "library" -> "我的";
            case "ranking" -> platform == Platform.BILI ? "排行榜" : "榜单";
            case "feed" -> switch (platform) {
                case HONGGUO -> "发现";
                case RENREN -> value.isEmpty() ? "首页" : "频道";
                default -> subtitle;
            };
            default -> subtitle;
        });
        String context = "search".equals(mode) ? "搜索：" + value : category;
        ProviderFilter filter = ProviderFilter.forPage(platform, mode);
        activeFilter = filter;
        activeFilterValue = value;
        String filterLabel = filter == null ? null : filter.label + " · " + (context.isEmpty() ? filter.defaultLabel : context);
        LinearLayout bar = browseActions(mode + "\n" + value, context, filterLabel, anchor -> showProviderChoices(anchor, filter));
        TextView search = addAction(bar, "搜索", () -> textDialog("搜索" + platform.name, "关键词", InputType.TYPE_CLASS_TEXT,
                keyword -> {
                    if (platform == Platform.BILI) showBili(1, keyword);
                    else showProvider(platform, "search", keyword, 0);
                }));
        if (platform == Platform.BILI) {
            addAction(bar, "打开 BV 号", () -> textDialog("打开哔哩哔哩视频", "BV 号或链接", InputType.TYPE_CLASS_TEXT,
                    text -> openBiliId(text, resume)));
        }
        if (platform == Platform.YOUTUBE) {
            addAction(bar, "输入视频编号", () -> textDialog("打开 YouTube 视频", "11 位视频编号", InputType.TYPE_CLASS_TEXT, id -> {
                if (!id.matches("[A-Za-z0-9_-]{11}")) toast("视频编号格式无效");
                else play(Collections.singletonList(providerEntry(platform, id, "YouTube 视频")), 0, resume);
            }));
        }
        addAction(bar, "刷新", refresh);
        search.post(search::requestFocus);
        boolean live = "live".equals(mode);
        boolean episodic = platform.episodic || "bangumi".equals(mode);
        browseFeed(feed, platform, item -> providerCard(item, live || item.live()), index -> {
            ProviderBridge.Video item = feed.items.get(index);
            if (episodic) showEpisodes(platform, providerCard(item, false).media(), item.cover(), resume);
            else if (platform == Platform.BILI && !live) showBiliDetail(item.id(), resume);
            else {
                List<MediaEntry> queue = new ArrayList<>();
                for (ProviderBridge.Video video : feed.items) queue.add(providerPlayback(platform, video, live));
                play(queue, index, resume);
            }
        }, episodic || platform == Platform.BILI && !live ? null
                : index -> toggleFavorite(providerPlayback(platform, feed.items.get(index), live)), "暂无内容", "可以刷新，或换个关键词搜索。");
    }

    private static TvCard.Item providerCard(ProviderBridge.Video item, boolean live) {
        return new TvCard.Item(new MediaEntry(item.title(), item.id(), item.author()), item.cover(),
                live ? "直播" : TvUi.duration(item.durationSeconds()));
    }

    private static MediaEntry providerPlayback(Platform platform, ProviderBridge.Video item, boolean live) {
        String group = live || item.live() ? "直播" : platform.name;
        String url = item.playUrl() == null || platform == Platform.TIKTOK
                ? "provider:" + platform.id + ":" + item.id() : item.playUrl();
        return new MediaEntry(item.title(), url, group);
    }

    private enum ProviderFilter {
        HONGGUO_TYPES(Platform.HONGGUO, "", "feed", "类型", "推荐"),
        RENREN_CHANNELS(Platform.RENREN, "channels", "feed", "频道", "首页"),
        RENREN_BOARDS(Platform.RENREN, "boards", "ranking", "榜单", ""),
        YOUTUBE_TOPICS(Platform.YOUTUBE, "topics", "topic", "主题", "首页");

        final Platform platform;
        final String method;
        final String resultMode;
        final String label;
        final String defaultLabel;

        ProviderFilter(Platform platform, String method, String resultMode, String label, String defaultLabel) {
            this.platform = platform;
            this.method = method;
            this.resultMode = resultMode;
            this.label = label;
            this.defaultLabel = defaultLabel;
        }

        static ProviderFilter forPage(Platform platform, String mode) {
            return switch (platform) {
                case HONGGUO -> mode.equals("feed") ? HONGGUO_TYPES : null;
                case RENREN -> switch (mode) {
                    case "feed" -> RENREN_CHANNELS;
                    case "ranking" -> RENREN_BOARDS;
                    default -> null;
                };
                case YOUTUBE -> mode.equals("feed") || mode.equals("topic") ? YOUTUBE_TOPICS : null;
                default -> null;
            };
        }
    }

    private void showProviderChoices(View anchor, ProviderFilter filter) {
        String selected = filter == activeFilter ? activeFilterValue : null;
        TvChoiceMenu menu = new TvChoiceMenu(ui, anchor);
        Consumer<List<MediaEntry>> show = choices -> menu.showChoices(choices, selected, item -> {
            if (item.url().equals(selected)) return;
            String mode = item.url().isEmpty() ? "feed" : filter.resultMode;
            showProvider(filter.platform, mode, item.url(), 0, item.url().isEmpty() ? "" : item.title());
        });
        if (filter == ProviderFilter.HONGGUO_TYPES) {
            show.accept(Arrays.asList(new MediaEntry(filter.defaultLabel, "", ""),
                    new MediaEntry("真人剧", "真人剧", ""), new MediaEntry("漫剧", "漫剧", "")));
            return;
        }
        List<MediaEntry> cached = filterOptions.get(filter);
        if (cached != null) show.accept(cached);
        else loadProviderChoices(menu, filter, show);
    }

    private void loadProviderChoices(TvChoiceMenu menu, ProviderFilter filter, Consumer<List<MediaEntry>> show) {
        menu.showStatus("正在读取…", null);
        query(() -> bridge.videos(filter.platform.id, filter.method, "", 0), result -> {
            List<MediaEntry> options = new ArrayList<>();
            if (!filter.defaultLabel.isEmpty()) options.add(new MediaEntry(filter.defaultLabel, "", ""));
            for (ProviderBridge.Video item : result) {
                if (!item.id().isEmpty()) options.add(new MediaEntry(item.title(), item.id(), item.author()));
            }
            if (!result.isEmpty()) filterOptions.put(filter, options);
            if (menu.isShowing()) show.accept(options);
        }, error -> {
            if (menu.isShowing()) menu.showStatus("读取失败 · 确定重试", () -> loadProviderChoices(menu, filter, show));
        });
    }

    private void showBiliDynamic() {
        shell(Platform.BILI.name, () -> switchMode(Platform.BILI));
        selectTab("动态");
        TextView status = ui.text("正在检查账号…", 16, TvUi.MUTED);
        page.addView(status);
        query(bridge::biliLoggedIn, signedIn -> {
            if (signedIn) showProvider(Platform.BILI, "dynamic", "", 0);
            else {
                status.setText("登录后可查看关注的 UP 主的动态。");
                addAction(actions(), "扫码登录", () -> showBiliLogin(this::showBiliDynamic)).requestFocus();
            }
        }, error -> status.setText(friendlyError(error)));
    }

    private void showYouTubeSubscriptions() {
        showYouTubeAccountPage("订阅", true);
    }

    private void showYouTubeAccount() {
        showYouTubeAccountPage("我的", false);
    }

    private void showYouTubeAccountPage(String label, boolean subscriptions) {
        Runnable returnHere = () -> showYouTubeAccountPage(label, subscriptions);
        shell(Platform.YOUTUBE.name, () -> switchMode(Platform.YOUTUBE));
        selectTab(label);
        LinearLayout bar = actions();
        TextView status = ui.text("正在读取账号状态…", 16, TvUi.MUTED);
        page.addView(status);
        query(bridge::youtubeLoggedIn, signedIn -> {
            if (!signedIn) {
                status.setText("用手机授权登录后可查看订阅和账号记录。");
                addAction(bar, "设备授权", () -> showYouTubeLogin(returnHere)).requestFocus();
                return;
            }
            if (subscriptions) {
                showProvider(Platform.YOUTUBE, "subscriptions", "", 0);
                return;
            }
            status.setText("已登录 YouTube");
            addAction(bar, "账号历史", () -> showProvider(Platform.YOUTUBE, "library", "FEhistory", 0, "账号历史"));
            addAction(bar, "稍后观看", () -> showProvider(Platform.YOUTUBE, "library", "VLWL", 0, "稍后观看"));
            addAction(bar, "赞过的视频", () -> showProvider(Platform.YOUTUBE, "library", "VLLL", 0, "赞过的视频"));
            addAction(bar, "退出登录", () -> new AlertDialog.Builder(this).setMessage("退出电视端 YouTube 账号？")
                    .setNegativeButton("取消", null).setPositiveButton("退出登录", (dialog, which) ->
                            query(bridge::youtubeSignOut, ignored -> returnHere.run(), error -> status.setText(friendlyError(error)))).show());
        }, error -> status.setText(friendlyError(error)));
    }

    private void showYouTubeLogin(Runnable goBack) {
        shell(Platform.YOUTUBE.name, goBack);
        selectTab("我的");
        heading("YouTube 设备授权", "用手机扫描二维码，或访问 youtube.com/activate 输入授权码。", Platform.YOUTUBE.accent);
        LinearLayout bar = actions();
        addAction(bar, "刷新授权码", () -> showYouTubeLogin(goBack));
        addAction(bar, "取消", goBack);
        TextView status = ui.text("正在获取授权码…", 16, TvUi.MUTED);
        ImageView image = new ImageView(this);
        image.setContentDescription("YouTube 授权二维码");
        int size = ui.dp(150);
        page.addView(image, new LinearLayout.LayoutParams(size, size));
        page.addView(status);
        query(bridge::youtubeLoginCode, code -> {
            try {
                image.setImageBitmap(qrBitmap(code.address(), size));
                status.setText("授权码  " + code.userCode());
                long deadline = android.os.SystemClock.elapsedRealtime() + code.expiresIn() * 1000L;
                pollYouTubeLogin(code, status, goBack, requestVersion, Math.max(5, code.interval()), deadline);
            } catch (WriterException invalidQr) {
                status.setText("授权码  " + code.userCode());
            }
        }, error -> status.setText(friendlyError(error)));
    }

    private void pollYouTubeLogin(ProviderBridge.YouTubeCode code, TextView status, Runnable goBack,
                                  int version, int interval, long deadline) {
        status.postDelayed(() -> {
            if (version != requestVersion || isFinishing()) return;
            if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                status.setText("授权码已过期，请刷新");
                return;
            }
            if (!hasWindowFocus()) {
                pollYouTubeLogin(code, status, goBack, version, interval, deadline);
                return;
            }
            query(() -> bridge.youtubeLoginStatus(code.deviceCode()), state -> {
                if (state.status() == 4) goBack.run();
                else if (state.status() >= 2) status.setText(state.message());
                else pollYouTubeLogin(code, status, goBack, version, interval + (state.status() == 1 ? 5 : 0), deadline);
            }, error -> status.setText(friendlyError(error)));
        }, interval * 1000L);
    }

    private void showProxySettings(Platform mode) {
        boolean enabled = bridge.hasOverseasProxy();
        String savedAddress = bridge.lastOverseasProxy();
        LinearLayout form = layout(LinearLayout.VERTICAL);
        form.setPadding(ui.dp(22), ui.dp(10), ui.dp(22), ui.dp(6));
        form.addView(ui.text(enabled ? "代理已启用" : "当前使用电视网络", 15, TvUi.TEXT));

        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint("例如 192.168.9.10:7890");
        field.setText(savedAddress);
        field.setSelection(field.length());
        field.setNextFocusDownId(android.R.id.button1);
        form.addView(field);
        form.addView(ui.text("混合端口填主机:端口。纯 SOCKS5 端口请加 socks5://。", 14, TvUi.MUTED));

        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle("TikTok 和 YouTube 的代理")
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存并启用", null);
        if (enabled) {
            builder.setNeutralButton("停用代理", (dialog, which) -> {
                bridge.disableOverseasProxy();
                reloadOverseasPlatform(mode);
            });
        }

        AlertDialog dialog = builder.create();
        Runnable save = () -> {
            try {
                bridge.setOverseasProxy(field.getText().toString());
            } catch (IllegalArgumentException invalid) {
                field.requestFocus();
                field.setError("请输入有效的代理地址和端口（1–65535）");
                return;
            }
            dialog.dismiss();
            reloadOverseasPlatform(mode);
        };
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            save.run();
            return true;
        });
        dialog.setOnShowListener(ignored -> {
            View saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setFocusableInTouchMode(true);
            saveButton.setNextFocusUpId(field.getId());
            saveButton.setOnClickListener(view -> save.run());
            if (savedAddress.isEmpty()) field.requestFocus();
            else saveButton.requestFocus();
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
    }

    private void reloadOverseasPlatform(Platform mode) {
        modePages.remove(Platform.TIKTOK);
        modePages.remove(Platform.YOUTUBE);
        switchMode(mode);
    }

    private void showEpisodes(Platform platform, MediaEntry series, String cover, Runnable goBack) {
        Runnable reload = () -> showEpisodes(platform, series, cover, goBack);
        shell(platform.name, goBack);
        detailHeading(series.title(), series.group(), cover, platform);
        LinearLayout bar = actions();
        addAction(bar, "返回", goBack);
        TextView status = ui.text("正在读取分集…", 16, TvUi.MUTED);
        page.addView(status);
        query(() -> bridge.videos(platform.id, "episodes", series.url(), 0), results -> {
            page.removeView(status);
            List<MediaEntry> queue = new ArrayList<>();
            for (ProviderBridge.Video item : results) queue.add(providerEntry(platform, item.id(), series.title() + " · " + item.title()));
            if (queue.isEmpty()) empty("没有分集", "平台没有为此内容返回分集信息。");
            else entries(queue, (item, index) -> play(queue, index, reload), (item, index) -> toggleFavorite(item));
        }, error -> {
            status.setText(friendlyError(error));
            addAction(bar, "重试", reload);
        });
    }

    private static MediaEntry providerEntry(Platform platform, String id, String title) {
        return new MediaEntry(title, "provider:" + platform.id + ":" + id, platform.name);
    }

    private TextView biliActions(LinearLayout bar, String keyword, Runnable goBack, Runnable refresh) {
        TextView search = addAction(bar, "搜索", () -> textDialog("搜索哔哩哔哩", "关键词", InputType.TYPE_CLASS_TEXT,
                value -> showBili(1, value)));
        addAction(bar, "打开 BV 号", () -> textDialog("打开哔哩哔哩视频", "BV 号或链接", InputType.TYPE_CLASS_TEXT,
                value -> openBiliId(value, goBack)));
        addAction(bar, "刷新", refresh);
        if (!keyword.isEmpty()) addAction(bar, "热门", () -> showBili(1, ""));
        return search;
    }

    private void openBiliId(String value, Runnable goBack) {
        String id = Bilibili.extractId(value);
        if (id == null) toast("链接中没有有效的 BV 号");
        else showBiliDetail(id, goBack);
    }

    private void showBiliAccount(Runnable goBack) {
        shell(Platform.BILI.name, goBack);
        selectTab("我的");
        heading("哔哩哔哩账号", "使用手机扫码确认。", Platform.BILI.accent);
        LinearLayout bar = actions();
        TextView status = ui.text("正在读取账号状态…", 16, TvUi.MUTED);
        page.addView(status);
        addAction(bar, "返回", goBack);
        query(bridge::biliLoggedIn, signedIn -> {
            status.setText(signedIn ? "已登录" : "访客模式");
            if (signedIn) {
                addAction(bar, "退出登录", () -> new AlertDialog.Builder(this)
                        .setMessage("退出电视端的哔哩哔哩账号？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("退出登录", (dialog, which) -> query(bridge::biliSignOut,
                                ignored -> showBiliAccount(goBack), error -> status.setText(friendlyError(error)))).show());
            } else {
                addAction(bar, "生成登录码", () -> showBiliLogin(goBack)).requestFocus();
            }
        }, error -> status.setText(friendlyError(error)));
    }

    private void showBiliLogin(Runnable goBack) {
        Runnable account = () -> showBiliAccount(goBack);
        shell(Platform.BILI.name, account);
        heading("哔哩哔哩扫码登录", "打开手机哔哩哔哩，扫描二维码后确认。", Platform.BILI.accent);
        LinearLayout bar = actions();
        addAction(bar, "刷新二维码", () -> showBiliLogin(goBack));
        addAction(bar, "取消", account);
        TextView status = ui.text("正在生成二维码…", 16, TvUi.MUTED);
        ImageView image = new ImageView(this);
        image.setContentDescription("哔哩哔哩登录二维码");
        int size = ui.dp(158);
        page.addView(image, new LinearLayout.LayoutParams(size, size));
        page.addView(status);
        query(bridge::biliLoginCode, code -> {
            try {
                image.setImageBitmap(qrBitmap(code.address(), size));
                status.setText("等待扫码");
                pollBiliLogin(code.key(), status, account, requestVersion, 0);
            } catch (WriterException invalidQr) {
                status.setText("无法生成二维码");
            }
        }, error -> status.setText(friendlyError(error)));
    }

    private void pollBiliLogin(String key, TextView status, Runnable account, int version, int attempt) {
        status.postDelayed(() -> {
            if (version != requestVersion || isFinishing()) return;
            if (!hasWindowFocus()) {
                pollBiliLogin(key, status, account, version, attempt);
                return;
            }
            if (attempt >= 65) {
                status.setText("二维码已过期，请刷新");
                return;
            }
            query(() -> bridge.biliLoginStatus(key), state -> {
                status.setText(state.message());
                if (state.status() == 3) account.run();
                else if (state.status() != 2) pollBiliLogin(key, status, account, version, attempt + 1);
            }, error -> status.setText(friendlyError(error)));
        }, 1800);
    }

    private static Bitmap qrBitmap(String text, int size) throws WriterException {
        var matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size);
        int[] pixels = new int[matrix.getWidth() * matrix.getHeight()];
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                pixels[y * matrix.getWidth() + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, matrix.getWidth(), matrix.getHeight(), Bitmap.Config.ARGB_8888);
    }

    private void showBiliDetail(String id, Runnable goBack) {
        String section = Platform.BILI.name;
        Runnable reload = () -> showBiliDetail(id, goBack);
        shell(section, goBack);
        heading(section, "正在读取视频…", Platform.BILI.accent);
        addAction(actions(), "返回", goBack);
        query(() -> bilibili.detail(id), result -> {
            shell(section, goBack);
            String description = result.description().replace('\n', ' ').trim();
            if (description.length() > 160) description = description.substring(0, 160) + "…";
            String summary = result.creator().isEmpty() ? description : result.creator() + " · " + description;
            detailHeading(result.title(), summary, result.cover(), Platform.BILI);
            biliDetailActions(goBack, result, reload);
        }, error -> {
            page.addView(ui.text(friendlyError(error), 16, TvUi.MUTED));
            addAction(actions(), "重试", reload).requestFocus();
        });
    }

    private void biliDetailActions(Runnable goBack, Bilibili.Detail result, Runnable reload) {
        LinearLayout bar = actions();
        addAction(bar, "返回", goBack);
        if (result.parts().isEmpty()) {
            empty("没有可播放的分集", "平台没有为该视频返回分集信息。");
            return;
        }
        addAction(bar, "播放", () -> play(result.parts(), 0, reload));
        if (!result.aid().isEmpty()) addAction(bar, "评论", () -> showComments(Platform.BILI, result.aid(), result.title(), 0, reload));
        entries(result.parts(), (item, index) -> play(result.parts(), index, reload), (item, index) -> toggleFavorite(item));
    }

    private void showSaved(String section, String title, Platform platform) {
        shell(platform.name, () -> switchMode(platform));
        selectTab("本机收藏");
        heading(title, "按菜单或长按确定可移除条目。", TvUi.TEXT);
        List<MediaEntry> items = new ArrayList<>();
        for (MediaEntry item : store.entries(section)) {
            if (Platform.forEntry(item) == platform) items.add(item);
        }
        if (items.isEmpty()) {
            empty("这里还没有视频", "播放时长按确定可打开收藏选项。");
        } else {
            Runnable show = () -> showSaved(section, title, platform);
            entries(items, (item, index) -> play(items, index, show), (item, index) -> manage(item, section, show));
        }
    }

    private void showHistory(Platform context, Platform filter) {
        Runnable refresh = () -> showHistory(context, filter);
        shell(context.name, () -> switchMode(context));
        selectTab("历史");
        heading("观看历史", "保存在这台电视上", context.accent);
        Platform[] modes = Platform.values();
        actions("", filter == null ? "全部平台" : filter.name, anchor -> {
            List<MediaEntry> options = new ArrayList<>();
            options.add(new MediaEntry("全部平台", "", ""));
            for (Platform mode : modes) options.add(new MediaEntry(mode.name, mode.name(), ""));
            String current = filter == null ? "" : filter.name();
            new TvChoiceMenu(ui, anchor).showChoices(options, current, item -> {
                if (!item.url().equals(current)) {
                    showHistory(context, item.url().isEmpty() ? null : Platform.valueOf(item.url()));
                }
            });
        });
        List<MediaEntry> items = new ArrayList<>();
        for (MediaEntry item : store.entries(MediaStore.HISTORY)) {
            if (filter == null || filter == Platform.forEntry(item)) items.add(item);
        }
        if (items.isEmpty()) empty("没有观看记录", "播放后可从这里继续观看。");
        else {
            List<MediaEntry> rows = new ArrayList<>();
            for (MediaEntry item : items) {
                String tag = Platform.forEntry(item).name;
                long seconds = store.position(item) / 1000;
                if (seconds > 0) tag += " · " + TvUi.duration(seconds);
                rows.add(new MediaEntry(item.title(), item.url(), tag));
            }
            entries(rows, (item, index) -> play(Collections.singletonList(items.get(index)), 0, refresh),
                    (item, index) -> manage(items.get(index), MediaStore.HISTORY, refresh));
        }
    }

    private void manage(MediaEntry item, String section, Runnable refresh) {
        new AlertDialog.Builder(this).setTitle(item.title())
                .setMessage("从此列表移除？")
                .setNegativeButton("取消", null)
                .setPositiveButton("移除", (dialog, which) -> {
                    store.remove(section, item);
                    refresh.run();
                }).show();
    }

    private void addSource() {
        textDialog("添加播放来源", "https://…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, value -> {
            String url = FeedParser.resolve(null, value);
            if (url == null) {
                toast("请输入有效的 HTTP 或 HTTPS 地址");
                return;
            }
            String name = Uri.parse(url).getLastPathSegment();
            if (name == null || name.trim().isEmpty()) name = Uri.parse(url).getHost();
            MediaEntry source = new MediaEntry(name, url, "链接");
            loadCatalog(source, this::showLibrary, () -> sourceClient.load(source), catalog -> {
                if (!catalog.media().isEmpty() || !catalog.sites().isEmpty()) store.save(MediaStore.SOURCES, source);
            });
        });
    }

    private void showCatalog(MediaEntry source, SourceClient.Catalog catalog, Runnable goBack) {
        Runnable showAll = () -> showCatalog(source, catalog, goBack);
        shell("影视库", goBack);
        String details = catalog.media().size() + " 个条目 · " + catalog.sites().size() + " 个来源";
        if (catalog.skipped() > 0) details += " · " + catalog.skipped() + " 个条目暂无法处理";
        heading(source.title(), details, TvUi.TEXT);
        LinearLayout bar = actions();
        if (!catalog.media().isEmpty()) {
            addAction(bar, "筛选条目", () -> textDialog("查找标题或分组", "关键词", InputType.TYPE_CLASS_TEXT, query -> {
                String keyword = query.toLowerCase(Locale.ROOT);
                List<MediaEntry> matches = new ArrayList<>();
                for (MediaEntry item : catalog.media()) {
                    if ((item.title() + " " + item.group()).toLowerCase(Locale.ROOT).contains(keyword)) matches.add(item);
                }
                showCatalog(new MediaEntry(source.title() + " · " + query, source.url(), source.group()),
                        new SourceClient.Catalog(matches, Collections.emptyList(), 0), showAll);
            }));
        }
        if (source.group().equals("影视接口")) {
            addAction(bar, "搜索站点", () -> textDialog("搜索站点", "片名", InputType.TYPE_CLASS_TEXT,
                    query -> openSite(source, query, showAll)));
        }
        addAction(bar, "返回", goBack);
        List<MediaEntry> combined = new ArrayList<>(catalog.sites());
        combined.addAll(catalog.media());
        if (combined.isEmpty()) {
            empty("没有可播放的条目", "检查地址和格式，或从支持的站点搜索片名。");
            return;
        }
        entries(combined, (item, index) -> {
            if (index >= catalog.sites().size()) play(catalog.media(), index - catalog.sites().size(), showAll);
            else if (item.group().equals("影视接口")) openSite(item, "", showAll);
            else openSource(item, showAll);
        }, (item, index) -> {
            if (index >= catalog.sites().size()) {
                toggleFavorite(item);
            }
        });
    }

    private void openSource(MediaEntry source, Runnable goBack) {
        loadCatalog(source, goBack, () -> sourceClient.load(source));
    }

    private void openSite(MediaEntry source, String query, Runnable goBack) {
        loadCatalog(source, goBack, () -> sourceClient.site(source, query));
    }

    private interface CatalogTask { SourceClient.Catalog load() throws Exception; }

    private void loadCatalog(MediaEntry source, Runnable goBack, CatalogTask task) {
        loadCatalog(source, goBack, task, null);
    }

    private void loadCatalog(MediaEntry source, Runnable goBack, CatalogTask task, Consumer<SourceClient.Catalog> onLoaded) {
        shell("影视库", goBack);
        heading(source.title(), "正在读取来源…", TvUi.TEXT);
        addAction(actions(), "返回", goBack).requestFocus();
        query(task::load, response -> {
            if (onLoaded != null) onLoaded.accept(response);
            showCatalog(source, response, goBack);
        }, error -> {
            shell("影视库", goBack);
            heading(source.title(), "读取失败 · " + friendlyError(error), TvUi.TEXT);
            LinearLayout bar = actions();
            addAction(bar, "重试", () -> loadCatalog(source, goBack, task, onLoaded)).requestFocus();
            addAction(bar, "返回", goBack);
        });
    }

    private <T> void query(Callable<T> task, Consumer<T> success, Consumer<Exception> failure) {
        int version = requestVersion;
        network.execute(() -> {
            try {
                T response = task.call();
                runOnUiThread(() -> {
                    if (version == requestVersion && !isFinishing()) success.accept(response);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (version == requestVersion && !isFinishing()) failure.accept(error);
                });
            }
        });
    }

    private void toggleFavorite(MediaEntry item) {
        if (store.isFavorite(item)) {
            store.remove(MediaStore.FAVORITES, item);
            toast("已取消收藏");
        } else {
            store.save(MediaStore.FAVORITES, item);
            toast("已收藏");
        }
    }

    private static String friendlyError(Exception error) {
        if (error instanceof java.net.SocketTimeoutException) return "网络超时";
        if (error instanceof java.net.UnknownHostException) return "无法解析来源地址";
        String message = error.getMessage();
        return message == null || message.contains("http://") || message.contains("https://") || message.length() > 100
                ? "无法读取此来源" : message;
    }

    private void pickFile() {
        Intent request = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(request, PICK_MEDIA);
        } catch (ActivityNotFoundException unavailable) {
            toast("电视上没有可用的文件选择器");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ALLOW_UPDATE_INSTALL) {
            updater.onInstallSettingsReturn();
            return;
        }
        if (requestCode != PICK_MEDIA || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // The current session can still use the chooser's temporary grant.
        }
        String name = displayName(uri);
        MediaEntry file = new MediaEntry(name, uri.toString(), "本地文件");
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".m3u") || lower.endsWith(".m3u8") || lower.endsWith(".json")) {
            loadCatalog(file, this::showLibrary, () -> {
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("无法打开文件");
                    return sourceClient.parse(null, name, SourceClient.readText(input));
                }
            });
        } else {
            play(Collections.singletonList(file), 0, this::showLibrary);
        }
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (RuntimeException ignored) {
            // Some document providers only expose the URI.
        }
        return "本地文件";
    }

    private void play(List<MediaEntry> queue, int index, Runnable onReturn) {
        releaseScreen();
        requestVersion++;
        ui.accent = Platform.forEntry(queue.get(index)).accent;
        returnFromMedia = onReturn;
        player = new TvPlayer(ui, store, bilibili, bridge, network, queue, index);
        setContentView(player);
        player.requestFocus();
    }

    private interface ItemAction { void accept(MediaEntry entry, int position); }

    private record CardPosition(int index, String mediaId) {}

    private <T> void browseFeed(BrowseFeed<T> feed, Platform platform, Function<T, TvCard.Item> card,
                                IntConsumer select, IntConsumer more, String emptyTitle, String emptyMessage) {
        if (!feed.items.isEmpty()) {
            cards(feed, platform, card, select, more);
            return;
        }
        TextView status = ui.text("正在读取…", 16, TvUi.MUTED);
        page.addView(status);
        query(feed::loadNext, batch -> {
            page.removeView(status);
            feed.append(batch);
            if (feed.items.isEmpty()) empty(emptyTitle, emptyMessage);
            else cards(feed, platform, card, select, more);
        }, error -> status.setText(friendlyError(error)));
    }

    private <T> void cards(BrowseFeed<T> feed, Platform platform, Function<T, TvCard.Item> cardFor,
                           IntConsumer select, IntConsumer more) {
        List<T> items = feed.items;
        GridView grid = new GridView(this);
        int cardWidth = platform.episodic ? 145 : 178;
        boolean featured = !platform.episodic && items.size() <= 2 && !feed.hasMore();
        grid.setId(View.generateViewId());
        grid.setNumColumns(featured ? 2 : GridView.AUTO_FIT);
        grid.setColumnWidth(ui.dp(cardWidth));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(ui.dp(11));
        grid.setVerticalSpacing(ui.dp(12));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(android.R.color.transparent);
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        connectContentFocus(grid);

        String key = gridKey;
        BaseAdapter adapter = new BaseAdapter() {
            private final int height = platform.episodic ? 208 : featured ? 215 : 143;

            @Override public int getCount() { return items.size(); }
            @Override public TvCard.Item getItem(int position) { return cardFor.apply(items.get(position)); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TvCard card = recycled instanceof TvCard existing ? existing : new TvCard(ui, height, platform.glyph, platform.accent);
                card.bind(getItem(position), covers);
                return card;
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            gridPositions.put(key, new CardPosition(position, cardFor.apply(items.get(position)).media().url()));
            select.accept(position);
        });
        if (more != null) {
            grid.setOnItemLongClickListener((parent, view, position, id) -> {
                gridPositions.put(key, new CardPosition(position, cardFor.apply(items.get(position)).media().url()));
                more.accept(position);
                return true;
            });
        }
        View loading = ui.text("正在加载更多…", 14, TvUi.MUTED);
        loading.setVisibility(View.GONE);
        page.addView(loading);
        grid.setOnKeyListener((view, code, event) -> {
            int position = grid.getSelectedItemPosition();
            int columns = Math.max(1, grid.getNumColumns());
            if (event.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_UP
                    && position >= 0 && position < columns) {
                return contentReturnTarget().requestFocus();
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_DOWN
                    && position >= 0 && position / columns == (items.size() - 1) / columns) {
                if (event.getRepeatCount() == 0 && feed.hasMore() && loading.getVisibility() != View.VISIBLE) {
                    loading.setVisibility(View.VISIBLE);
                    query(feed::loadNext, batch -> {
                        loading.setVisibility(View.GONE);
                        int count = items.size();
                        feed.append(batch);
                        if (items.size() == count) {
                            toast("已到底");
                            return;
                        }
                        adapter.notifyDataSetChanged();
                        if (grid.hasFocus() && grid.getSelectedItemPosition() == position) {
                            grid.setSelection(Math.min(Math.max(count, position + columns), items.size() - 1));
                        }
                    }, error -> {
                        loading.setVisibility(View.GONE);
                        toast("加载失败，按下重试");
                    });
                }
                return true;
            }
            if (more == null || code != KeyEvent.KEYCODE_MENU || event.getAction() != KeyEvent.ACTION_UP) return false;
            if (position >= 0) {
                gridPositions.put(key, new CardPosition(position, cardFor.apply(items.get(position)).media().url()));
                more.accept(position);
            }
            return true;
        });
        grid.post(() -> {
            if (!grid.isAttachedToWindow()) return;
            CardPosition previous = gridPositions.get(key);
            int restore = 0;
            if (previous != null) {
                restore = Math.min(previous.index(), items.size() - 1);
                for (int i = 0; i < items.size(); i++) {
                    if (cardFor.apply(items.get(i)).media().url().equals(previous.mediaId())) {
                        restore = i;
                        break;
                    }
                }
            }
            if (hasWindowFocus() && !navigation.hasFocus() && !brandButton.hasFocus()
                    && (pageFilterButton == null || !pageFilterButton.hasFocus())) grid.requestFocusFromTouch();
            grid.setSelection(restore);
        });
    }

    private void entries(List<MediaEntry> items, ItemAction select, ItemAction more) {
        ListView list = new ListView(this);
        list.setId(View.generateViewId());
        list.setDivider(null);
        list.setSelector(ui.shape(TvUi.tint(TvUi.PANEL, ui.accent, 0.2f), ui.accent));
        list.setDrawSelectorOnTop(false);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        connectContentFocus(list);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public MediaEntry getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView row = recycled instanceof TextView old ? old : ui.text("", 17, TvUi.TEXT);
                row.setPadding(ui.dp(16), 0, ui.dp(12), 0);
                row.setSingleLine(true);
                row.setEllipsize(TextUtils.TruncateAt.END);
                row.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, ui.dp(45)));
                MediaEntry entry = getItem(position);
                row.setText(entry.group().isEmpty() ? entry.title() : entry.title() + "    ·    " + entry.group());
                return row;
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> select.accept(items.get(position), position));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            more.accept(items.get(position), position);
            return true;
        });
        list.setOnKeyListener((view, key, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && key == KeyEvent.KEYCODE_DPAD_UP && list.getSelectedItemPosition() == 0) {
                return contentReturnTarget().requestFocus();
            }
            if (key != KeyEvent.KEYCODE_MENU || event.getAction() != KeyEvent.ACTION_UP) return false;
            int index = list.getSelectedItemPosition();
            if (index >= 0) more.accept(items.get(index), index);
            return true;
        });
        ListView current = list;
        current.post(() -> {
            if (current.isAttachedToWindow()) {
                if (hasWindowFocus() && !navigation.hasFocus() && !brandButton.hasFocus()) current.requestFocusFromTouch();
                current.setSelection(0);
            }
        });
    }

    private void empty(String title, String description) {
        LinearLayout card = layout(LinearLayout.VERTICAL);
        card.setBackground(ui.shape(TvUi.PANEL, 0xFF23394A));
        card.setPadding(ui.dp(22), ui.dp(13), ui.dp(22), ui.dp(17));
        card.addView(ui.text(title, 20, TvUi.TEXT));
        TextView subtitle = ui.text(description, 15, TvUi.MUTED);
        subtitle.setPadding(0, ui.dp(6), 0, 0);
        card.addView(subtitle);
        page.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private void textDialog(String title, String hint, int inputType, Consumer<String> done) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(inputType);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint(hint);
        LinearLayout outer = layout(LinearLayout.VERTICAL);
        outer.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        outer.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(outer)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", null).create();
        Runnable submit = () -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty()) field.setError("请输入内容");
            else {
                dialog.dismiss();
                done.accept(value);
            }
        };
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> submit.run());
            field.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                submit.run();
                return true;
            });
            field.requestFocus();
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    @Override public void onBackPressed() {
        if (player != null) returnFromMedia.run();
        else back.run();
    }

    @Override protected void onResume() {
        super.onResume();
        if (player != null) player.resume();
    }

    @Override protected void onPause() {
        if (player != null) player.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        releaseScreen();
        requestVersion++;
        updater.close();
        bridge.close();
        covers.close();
        network.shutdownNow();
        super.onDestroy();
    }

    private void releaseScreen() {
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
