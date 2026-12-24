package com.mori.notebook.ui;

import com.mori.notebook.R;
import com.mori.notebook.data.Note;
import com.mori.notebook.util.UiPrefs;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.VH> {
    public interface Listener {
        void onClick(Note note);

        void onLongClick(Note note);

        /** 多选态下长按：弹分享/删除菜单 */
        default void onSelectionLongClick() {
        }

        /** 多选数量变化（默认空实现，旧调用方无需改动） */
        default void onSelectionChanged(int count) {
        }
    }

    private final List<Note> data = new ArrayList<>();
    private final Listener listener;
    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
    private final java.util.HashMap<String, String> previewCache = new java.util.HashMap<>();

    private String previewFor(Note n, String kind) {
        String key = kind + "#" + (n.id == null ? "" : n.id) + "#"
                + (n.content == null ? 0 : n.content.hashCode());
        String v = previewCache.get(key);
        if (v != null) return v;
        if (previewCache.size() > 300) previewCache.clear();
        v = "m".equals(kind) ? mindPreview(n.content) : markdownPreview(n.content);
        previewCache.put(key, v);
        return v;
    }
    private boolean grid;
    /** 多选模式 */
    private boolean selectionMode;
    private final java.util.LinkedHashSet<String> selectedIds = new java.util.LinkedHashSet<>();

    public void setSelectionMode(boolean on) {
        if (selectionMode == on) return;
        selectionMode = on;
        if (!on) selectedIds.clear();
        notifyDataSetChanged();
    }

    public boolean inSelectionMode() {
        return selectionMode;
    }

    public boolean isSelected(String id) {
        return id != null && selectedIds.contains(id);
    }

    public void toggleSelection(Note n) {
        if (n == null || n.id == null) return;
        if (!selectedIds.remove(n.id)) selectedIds.add(n.id);
        notifySelectionChanged();
    }

    public void selectAll() {
        selectedIds.clear();
        for (Note n : data) selectedIds.add(n.id);
        notifySelectionChanged();
    }

    public void clearSelection() {
        selectedIds.clear();
        notifySelectionChanged();
    }

    public int selectedCount() {
        return selectedIds.size();
    }

    public List<Note> selectedNotes() {
        List<Note> out = new ArrayList<>();
        for (Note n : data) {
            if (selectedIds.contains(n.id)) out.add(n);
        }
        return out;
    }

    public List<String> selectedIds() {
        return new ArrayList<>(selectedIds);
    }

    private void notifySelectionChanged() {
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged(selectedIds.size());
    }

    public NoteAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setData(List<Note> notes) {
        data.clear();
        data.addAll(notes);
        notifyDataSetChanged();
    }

    public void setGrid(boolean grid) {
        if (this.grid == grid) return;
        this.grid = grid;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layout = grid ? R.layout.item_note_grid : R.layout.item_note;
        View v = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Note n = data.get(position);
        String title = n.title == null ? "" : n.title.trim();
        h.title.setText(title.isEmpty() ? "无标题" : title);
        float sc = UiPrefs.getHomeTitleScale(h.itemView.getContext());
        h.title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, (grid ? 15f : 16f) * sc);
        h.title.setTypeface(null, UiPrefs.isHomeTitleBold(h.itemView.getContext())
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (n.type == 1) {
            h.type.setText("思维");
            h.preview.setText(previewFor(n, "m"));
        } else {
            h.type.setText("笔记");
            h.preview.setText(previewFor(n, "n"));
        }
        h.meta.setText(fmt.format(n.updatedAt));

        // 置顶角标
        if (h.pin != null) {
            h.pin.setVisibility(n.isPinned() ? View.VISIBLE : View.GONE);
        }
        // 标签行
        if (h.tagsWrap != null) {
            String label = n.tagLabel(grid ? 2 : 3);
            if (label.isEmpty()) {
                h.tagsWrap.setVisibility(View.GONE);
            } else {
                h.tagsWrap.setVisibility(View.VISIBLE);
                h.tagsWrap.setText(label);
            }
        }
        // 收藏角标（复用 pin 位右侧）
        if (h.star != null) {
            h.star.setVisibility(n.starred ? View.VISIBLE : View.GONE);
        }

        boolean sel = selectionMode && selectedIds.contains(n.id);
        if (h.itemView instanceof com.google.android.material.card.MaterialCardView) {
            com.google.android.material.card.MaterialCardView card =
                    (com.google.android.material.card.MaterialCardView) h.itemView;
            float d = h.itemView.getResources().getDisplayMetrics().density;
            int thin = (int) (1 * d), thick = (int) (2 * d);
            boolean pinned = n.isPinned();
            card.setStrokeWidth(sel ? thick : thin);
            int strokeColor = com.google.android.material.color.MaterialColors.getColor(
                    h.itemView, com.google.android.material.R.attr.colorOutlineVariant);
            if (sel || pinned) {
                strokeColor = com.google.android.material.color.MaterialColors.getColor(
                        h.itemView, com.google.android.material.R.attr.colorPrimary);
            }
            card.setStrokeColor(strokeColor);
        }
        h.itemView.setOnClickListener(v -> {
            if (selectionMode) {
                toggleSelection(n);
            } else {
                listener.onClick(n);
            }
        });
        h.itemView.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            if (selectionMode) {
                if (!selectedIds.contains(n.id)) toggleSelection(n);
                listener.onSelectionLongClick();
            } else {
                listener.onLongClick(n);
            }
            return true;
        });
    }

    private String plainPreview(String text) {
        if (text == null) return "";
        String s = text.replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? "空白笔记" : s;
    }

    private String markdownPreview(String md) {
        if (md == null) return "";
        String s = md.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", "[图片]")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("[`*_~>#]", "")
                .replaceAll("(?m)^-\\s+\\[.\\]\\s*", "☐ ")
                .replaceAll("\\s+", " ")
                .trim();
        return s.isEmpty() ? "空白笔记" : s;
    }

    private String mindPreview(String json) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json == null || json.isEmpty() ? "[]" : json);
            List<String> texts = new ArrayList<>();
            collect(arr, texts);
            if (texts.isEmpty()) return "空思维笔记";
            StringBuilder sb = new StringBuilder();
            for (String t : texts) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(t);
                if (sb.length() > 60) break;
            }
            return sb.toString();
        } catch (Exception e) {
            return "空思维笔记";
        }
    }

    private void collect(org.json.JSONArray arr, List<String> out) {
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            out.add(o.optString("text", ""));
            collect(o.optJSONArray("children") == null ? new org.json.JSONArray() : o.optJSONArray("children"), out);
        }
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, preview, meta, type, pin, star, tagsWrap;

        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_title);
            preview = itemView.findViewById(R.id.tv_preview);
            meta = itemView.findViewById(R.id.tv_meta);
            type = itemView.findViewById(R.id.tv_type);
            pin = itemView.findViewById(R.id.tv_pin);
            star = itemView.findViewById(R.id.tv_star);
            tagsWrap = itemView.findViewById(R.id.tv_tags);
        }
    }
}