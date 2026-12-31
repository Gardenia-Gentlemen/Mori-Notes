/*
 * 倒数日页。
 *
 * 参考自 TimeTrace (https://github.com/KIPPUDESU/KIPPU_Trace)
 * Copyright (c) 2026 切符
 * 依据 MIT License 使用，许可全文见项目根目录 LICENSE-KIPPU_Trace。
 */
package com.mori.notebook.ui;

import com.mori.notebook.R;
import com.mori.notebook.data.Countdown;
import com.mori.notebook.data.CountdownStore;
import com.mori.notebook.data.FontImporter;
import com.mori.notebook.util.ShareUtils;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.view.ViewGroup;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import android.widget.EditText;
import com.mori.notebook.data.CountdownTime;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

/** 倒数日页：列表、点开时间轴、长按拖动排序、多选删除与分享 */
public class CountdownFragment extends Fragment {

    /** 时间范围筛选：0 全部、1 今天、2 未来7天、3 未来30天 */
    private static final String[] FILTER_NAMES = {"全部", "今天", "未来7天", "未来30天"};
    private int filter = 0;
    /** 搜索词（标题/备注） */
    private String query = "";

    private CountdownStore store;
    /** 当前等待导入字体的倒数日（来自卡片三点菜单）。 */
    private Countdown pendingFontItem;
    private CountdownAdapter adapter;
    private ItemTouchHelper dragHelper;
    private RecyclerView recycler;
    private View emptyView;
    /** 是否处于多选态 */
    private boolean selecting;
    /** 字体文件选择器 */
    private ActivityResultLauncher<Intent> fontPicker;
    /** 卡片背景图选择器 */
    private ActivityResultLauncher<Intent> bgPicker;
    /** 当前等待选取背景图的倒数日 */
    private Countdown pendingBgItem;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_countdown, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = CountdownStore.get(requireContext());
        store.addReloadListener(onStoreReloaded);
        recycler = view.findViewById(R.id.recycler_countdown);
        emptyView = view.findViewById(R.id.empty_countdown);
        fontPicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), r -> {
                    if (r.getResultCode() != android.app.Activity.RESULT_OK || r.getData() == null) {
                        return;
                    }
                    Uri src = r.getData().getData();
                    if (src == null || !isAdded()) {
                        return;
                    }
                    Countdown target = pendingFontItem;
                    pendingFontItem = null;
                    if (target != null) {
                        String path = FontImporter.importTo(requireContext(), src);
                        if (path != null) {
                            target.fontPath = path;
                            store.put(target);
                            store.flush();
                            reload();
                            toast("字体已应用到该条");
                        }
                    } else if (FontImporter.importFrom(requireContext(), src)) {
                        reload();
                    }
                });
        bgPicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), r -> {
                    if (r.getResultCode() != android.app.Activity.RESULT_OK || r.getData() == null) {
                        pendingBgItem = null;
                        return;
                    }
                    Uri src = r.getData().getData();
                    Countdown target = pendingBgItem;
                    pendingBgItem = null;
                    if (src == null || target == null || !isAdded()) {
                        return;
                    }
                    CardBgPicker.applyPickedImage(requireContext(), target, src, this::reload);
                });
        adapter = new CountdownAdapter(new CountdownAdapter.Listener() {
            @Override
            public void onClick(Countdown item) {
                if (selecting) {
                    adapter.toggleSelection(item);
                    refreshTitle();
                } else if (Countdown.MODE_UP.equals(item.mode)) {
                    openTimeline(item);
                } else {
                    openFullScreen(item);
                }
            }

            @Override
            public void onLongClick(Countdown item) {
                // 长按卡片：进入多选并选中该条；多选态下弹操作菜单
                if (!selecting) {
                    enterSelection(item);
                } else {
                    showSelectionMenu();
                }
            }

            @Override
            public void onEdit(Countdown item) {
                open(item);
            }
            @Override
            public void onImportFont(Countdown item) {
                showFontMenu(item);
            }

            @Override
            public void onSetBackground(Countdown item, View anchor) {
                showBgMenu(item, anchor);
            }

            @Override
            public void onDelete(Countdown item) {
                confirmDelete(item);
            }
            @Override
            public void onDragStart(RecyclerView.ViewHolder vh) {
                if (dragHelper != null && !selecting) {
                    dragHelper.startDrag(vh);
                }
            }

            @Override
            public void onSelectionChanged() {
                refreshTitle();
            }
        });
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(adapter);
        recycler.setHasFixedSize(true);
        // 多留几屏卡片，减少滑动时的重绑与重建
        recycler.setItemViewCacheSize(12);
        RecyclerView.ItemAnimator animator = recycler.getItemAnimator();
        if (animator instanceof androidx.recyclerview.widget.SimpleItemAnimator) {
            ((androidx.recyclerview.widget.SimpleItemAnimator) animator)
                    .setSupportsChangeAnimations(false);
            animator.setChangeDuration(0);
        }
        attachDragSort();
        FloatingActionButton fab = view.findViewById(R.id.fab_countdown);
        fab.setOnClickListener(v -> create());
        applyToolbar();
        reload();
        store.postLoaded(this::reload);
    }

    /** 顶栏标题：带上搜索词与筛选状态 */
    private String listTitle() {
        StringBuilder sb = new StringBuilder("倒数日");
        if (!query.isEmpty()) {
            sb.append(" ·搜「").append(query).append("」");
        }
        if (filter != 0) {
            sb.append(" · ").append(FILTER_NAMES[filter]);
        }
        return sb.toString();
    }

    /** 按搜索词与时间范围过滤后的列表 */
    private List<Countdown> filtered() {
        List<Countdown> all = store.getAll();
        if (query.isEmpty() && filter == 0) {
            return all;
        }
        long today = CountdownTime.today();
        String q = query.toLowerCase(Locale.getDefault());
        List<Countdown> out = new ArrayList<>();
        for (Countdown c : all) {
            long diff = CountdownTime.dayDiff(c.date, today);
            if (filter == 1 && diff != 0) continue;
            if (filter == 2 && !(diff >= 0 && diff <= 6)) continue;
            if (filter == 3 && !(diff >= 0 && diff <= 29)) continue;
            if (!q.isEmpty()) {
                String hay = ((c.title == null ? "" : c.title) + " "
                        + (c.note == null ? "" : c.note)).toLowerCase(Locale.getDefault());
                if (!hay.contains(q)) continue;
            }
            out.add(c);
        }
        return out;
    }

    /** 搜索：按标题或备注过滤，空串则清空条件 */
    private void showSearchDialog() {
        final EditText et = new EditText(requireContext());
        et.setHint("标题或备注");
        et.setSingleLine(true);
        et.setText(query);
        et.setSelection(et.getText().length());
        // 边输边筛：不用点确认就能看到结果
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence cs, int s1, int c1, int a1) {
            }
            @Override
            public void onTextChanged(CharSequence cs, int s1, int b1, int c1) {
                query = cs.toString().trim();
                reload();
                applyToolbar();
            }
            @Override
            public void afterTextChanged(android.text.Editable e1) {
            }
        });
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("搜索倒数日")
                .setView(et)
                .setNegativeButton("清除", (d, w) -> {
                    query = "";
                    reload();
                    applyToolbar();
                })
                .setPositiveButton("完成", null)
                .show();
    }

    /** 筛选：全部 / 今天 / 未来7天 / 未来30天 */
    private void showFilterDialog() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("时间范围")
                .setSingleChoiceItems(FILTER_NAMES, filter, (d, which) -> {
                    filter = which;
                    d.dismiss();
                    reload();
                    applyToolbar();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 顶栏菜单：普通态为新建/多选/设置，多选态为全选/分享/删除/退出 */
    public void applyToolbar() {
        if (getActivity() instanceof MainActivity
                && !((MainActivity) getActivity()).isCurrentPage(this)) {
            return;
        }
        if (!isAdded() || getView() == null) {
            return;
        }
        MaterialToolbar tb = requireActivity().findViewById(R.id.toolbar);
        if (tb == null) {
            return;
        }
        tb.getMenu().clear();
        if (selecting) {
            tb.inflateMenu(R.menu.menu_countdown_select);
            tb.setTitle(selectTitle());
        } else {
            tb.inflateMenu(R.menu.menu_countdown);
            tb.setTitle(listTitle());
        }
        tb.setOnMenuItemClickListener(item -> handleMenu(item.getItemId()));
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setBottomNavVisible(!selecting);
        }
    }

    private boolean handleMenu(int id) {
        if (id == R.id.action_add_countdown) {
            create();
            return true;
        }
        if (id == R.id.action_search) {
            showSearchDialog();
            return true;
        }
        if (id == R.id.action_filter) {
            showFilterDialog();
            return true;
        }
        if (id == R.id.action_select) {
            enterSelection(null);
            return true;
        }
        if (id == R.id.action_save_image) {
            saveAllImage();
            return true;
        }
        if (id == R.id.action_share_image) {
            shareAllImage();
            return true;
        }
        if (id == R.id.action_fonts) {
            startActivity(new Intent(requireContext(), FontsActivity.class));
            return true;
        }
        if (id == R.id.action_countdown_trash) {
            startActivity(new Intent(requireContext(), CountdownTrashActivity.class));
            return true;
        }
        if (id == R.id.action_settings) {
            startActivity(new Intent(requireContext(), SettingsActivity.class));
            return true;
        }
        if (id == R.id.action_select_all) {
            selectAll();
            return true;
        }
        if (id == R.id.action_sel_save) {
            batchSave();
            return true;
        }
        if (id == R.id.action_sel_share) {
            batchShare();
            return true;
        }
        if (id == R.id.action_sel_delete) {
            batchDelete();
            return true;
        }
        if (id == R.id.action_sel_cancel) {
            exitSelection();
            return true;
        }
        return false;
    }

    private String selectTitle() {
        int n = adapter == null ? 0 : adapter.selectedCount();
        return "已选 " + n + " 项";
    }

    private void enterSelection(Countdown seed) {
        if (adapter == null) {
            return;
        }
        selecting = true;
        adapter.setSelectionMode(true);
        if (seed != null) {
            adapter.toggleSelection(seed);
        }
        applyToolbar();
    }

    private void exitSelection() {
        selecting = false;
        if (adapter != null) {
            adapter.setSelectionMode(false);
        }
        applyToolbar();
    }

    private void refreshTitle() {
        if (!selecting) {
            return;
        }
        MaterialToolbar tb = requireActivity().findViewById(R.id.toolbar);
        if (tb != null) {
            tb.setTitle(selectTitle());
        }
    }

    private void selectAll() {
        if (adapter == null) {
            return;
        }
        adapter.selectAll();
        refreshTitle();
    }

    /** 多选态长按：弹操作菜单 */
    private void showSelectionMenu() {
        if (adapter == null) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(selectTitle())
                .setItems(new String[]{"全选", "保存所选", "分享所选", "删除所选"}, (d, which) -> {
                    if (which == 0) {
                        selectAll();
                    } else if (which == 1) {
                        batchSave();
                    } else if (which == 2) {
                        batchShare();
                    } else {
                        batchDelete();
                    }
                })
                .show();
    }

    /** 主页：把全部倒数日卡片保存为图片 */
    private void saveAllImage() {
        if (store == null) {
            return;
        }
        List<Countdown> all = store.getAll();
        if (all == null || all.isEmpty()) {
            toast("还没有倒数日");
            return;
        }
        ShareUtils.saveCountdownsImage(requireContext(), all);
    }

    /** 主页：把全部倒数日卡片分享为一张长图 */
    private void shareAllImage() {
        if (store == null) {
            return;
        }
        List<Countdown> all = store.getAll();
        if (all == null || all.isEmpty()) {
            toast("还没有倒数日");
            return;
        }
        ShareUtils.shareCountdownsAsImage(requireContext(), all);
    }

    /** 保存所选倒数日卡片为图片 */
    private void batchSave() {
        if (adapter == null) {
            return;
        }
        List<Countdown> sel = adapter.selectedCountdowns();
        if (sel.isEmpty()) {
            toast("请选择倒数日");
            return;
        }
        ShareUtils.saveCountdownsImage(requireContext(), sel);
        exitSelection();
    }

    /** 分享所选倒数日为一张长图 */
    private void batchShare() {
        if (adapter == null) {
            return;
        }
        List<Countdown> sel = adapter.selectedCountdowns();
        if (sel.isEmpty()) {
            toast("请选择倒数日");
            return;
        }
        ShareUtils.shareCountdownsAsImage(requireContext(), sel);
        exitSelection();
    }

    /** 删除所选 */
    private void batchDelete() {
        if (adapter == null || store == null) {
            return;
        }
        final List<String> ids = adapter.selectedIds();
        if (ids.isEmpty()) {
            toast("请选择倒数日");
            return;
        }
        final int n = ids.size();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除 " + n + " 个倒数日")
                .setMessage("将移入回收站，可在回收站中恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    store.deleteBatch(ids);
                    exitSelection();
                    reload();
                    toast("已删除 " + n + " 个");
                })
                .show();
    }

    private void create() {
        startActivity(new Intent(requireContext(), CountdownEditActivity.class));
    }

    /** 打开时间轴页（与旧版一致：点卡片进时间轴，页内菜单可进全屏） */
    private void openTimeline(Countdown item) {
        Intent i = new Intent(requireContext(), CountdownTimelineActivity.class);
        i.putExtra("countdown_id", item.id);
        startActivity(i);
    }

    private void openFullScreen(Countdown item) {
        Intent i = new Intent(requireContext(), CountdownFullScreenActivity.class);
        i.putExtra("countdown_id", item.id);
        startActivity(i);
    }

    private void open(Countdown item) {
        Intent i = new Intent(requireContext(), CountdownEditActivity.class);
        i.putExtra("countdown_id", item.id);
        startActivity(i);
    }

    /** 长按拖动排序：只允许在同一分组内交换卡片；多选态禁用 */
    private void attachDragSort() {
        ItemTouchHelper helper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                // 卡片长按已用于进入多选，拖拽改由长按右侧三点按钮触发
                return false;
            }
            @Override
            public int getMovementFlags(@NonNull RecyclerView rv,
                                        @NonNull RecyclerView.ViewHolder vh) {
                if (selecting || adapter.itemAt(vh.getBindingAdapterPosition()) == null) {
                    return 0;
                }
                return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
            }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (!adapter.canMove(from, to)) {
                    return false;
                }
                adapter.moveRow(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                if (store != null && adapter != null) {
                    store.saveOrder(adapter.orderedItems());
                }
            }
        });
        dragHelper = helper;
        helper.attachToRecyclerView(recycler);
    }

    /** 空列表文案：有关键词时提示未匹配，而非「还没有倒数日」。 */
    private void applyEmptyText() {
        TextView title = emptyView.findViewById(R.id.tv_empty_title);
        TextView hint = emptyView.findViewById(R.id.tv_empty_hint);
        boolean searching = query != null && !query.trim().isEmpty();
        if (title != null) {
            title.setText(searching ? "没有匹配的倒数日" : "还没有倒数日");
        }
        if (hint != null) {
            hint.setText(searching
                    ? "换个关键词试试，或点清除筛选"
                    : "点右下角 + 记一个重要的日子");
        }
    }
    public void reload() {
        if (store == null || adapter == null) {
            return;
        }
        adapter.setData(filtered());
        if (emptyView != null) {
            boolean empty = adapter.isEmpty();
            emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
            if (empty) applyEmptyText();
        }
        if (selecting) {
            refreshTitle();
        }
    }

    /** 存储层重新加载完成（导入、还原、切目录）后刷新列表 */
    private final Runnable onStoreReloaded = new Runnable() {
        @Override
        public void run() {
            reload();
        }
    };

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (store != null) store.removeReloadListener(onStoreReloaded);
    }

    @Override
    public void onPause() {
        super.onPause();
        if (store != null) {
            store.flush();
        }
        if (selecting) {
            exitSelection();
        }
    }
    @Override
    public void onResume() {
        super.onResume();
        if (store != null) {
            // 不再每次回到列表就重读磁盘：刚建的条目还没落盘时会被清掉
            store.postLoaded(this::reload);
        }
        reload();
        applyToolbar();
    }

    /** 卡片三点菜单的「设置背景」：纯色 / 自定义图片 / 与应用背景相同 / 无背景。 */
    private void showBgMenu(final Countdown item, View anchor) {
        CardBgPicker.showMenu(requireContext(), anchor, item, () -> {
            if (bgPicker == null) {
                toast("图片选择器不可用");
                return;
            }
            pendingBgItem = item;
            try {
                bgPicker.launch(Gallery.intent());
            } catch (Exception e) {
                pendingBgItem = null;
                toast("无法打开相册");
            }
        }, this::reload);
    }

    /** 卡片三点菜单的「删除倒数日」：确认后移入回收站。 */
    private void confirmDelete(final Countdown item) {
        String name = item.title == null || item.title.trim().isEmpty()
                ? "无标题" : item.title.trim();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除倒数日")
                .setMessage("「" + name + "」将移入回收站，可在回收站中恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    if (pendingFontItem == item) pendingFontItem = null;
                    if (pendingBgItem == item) pendingBgItem = null;
                    store.delete(item.id);
                    reload();
                    toast("已删除，可在回收站恢复");
                })
                .show();
    }

    /** 选择该条倒数日的字体：跟随系统默认、从字体库选（选项以字体预览展示）、或导入新字体。 */
    private void showFontMenu(final Countdown item) {
        FontChooser.show(requireContext(), FontImporter.list(requireContext()), item.fontPath, item.title,
                new FontChooser.Callback() {
                    @Override
                    public void onPick(String fontPath) {
                        item.fontPath = fontPath;
                        store.put(item);
                        store.flush();
                        reload();
                        toast(fontPath.isEmpty() ? "已恢复默认字体" : "字体已更新");
                    }

                    @Override
                    public void onImport() {
                        pendingFontItem = item;
                        pickFont();
                    }
                });
    }
    /** 选择本地字体文件（ttf / otf / ttc）并导入，列表卡片立即刷新。 */
    private void pickFont() {
        if (fontPicker == null) {
            toast("字体选择器不可用");
            return;
        }
        try {
            fontPicker.launch(FontImporter.pickIntent());
        } catch (Exception e) {
            toast("无法打开文件选择器");
        }
    }

    private void toast(String s) {
        if (isAdded()) {
            com.mori.notebook.util.Tips.show(requireContext(), s, Toast.LENGTH_SHORT);
        }
    }
}