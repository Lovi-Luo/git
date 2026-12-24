package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.TextView;

import com.example.monitor.R;
import com.example.monitor.core.JudgmentEngine;
import com.example.monitor.model.Measurement;
import com.example.monitor.util.Fmt;

import java.util.ArrayList;
import java.util.List;

/** 历史记录列表适配器，支持多选模式（长按进入，勾选框显示）。 */
public class MeasurementAdapter extends BaseAdapter {

    private final Context context;
    private final List<Measurement> items = new ArrayList<>();

    /** 多选模式开关 */
    private boolean selectionMode;
    /** 已勾选的记录 id */
    private final java.util.Set<Long> selected = new java.util.HashSet<>();

    public MeasurementAdapter(Context context) {
        this.context = context;
    }

    public void setItems(List<Measurement> list) {
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    public void setSelectionMode(boolean on) {
        selectionMode = on;
        if (!on) {
            selected.clear();
        }
        notifyDataSetChanged();
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    /** 切换某条记录的勾选状态，返回切换后是否选中。 */
    public boolean toggle(long id) {
        if (selected.contains(id)) {
            selected.remove(id);
        } else {
            selected.add(id);
        }
        notifyDataSetChanged();
        return selected.contains(id);
    }

    public void selectAll() {
        for (Measurement m : items) {
            selected.add(m.id);
        }
        notifyDataSetChanged();
    }

    public java.util.Set<Long> getSelected() {
        return selected;
    }

    public int selectedCount() {
        return selected.size();
    }

    public List<Measurement> getItems() {
        return items;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Measurement getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder h;
        if (convertView == null) {
            convertView = LayoutInflater.from(context).inflate(R.layout.item_measurement, parent, false);
            h = new ViewHolder();
            h.time = convertView.findViewById(R.id.tvTime);
            h.note = convertView.findViewById(R.id.tvNote);
            h.temp = convertView.findViewById(R.id.tvTemp);
            h.bp = convertView.findViewById(R.id.tvBp);
            h.level = convertView.findViewById(R.id.tvLevel);
            h.check = convertView.findViewById(R.id.cbSelect);
            convertView.setTag(h);
        } else {
            h = (ViewHolder) convertView.getTag();
        }

        Measurement m = items.get(position);
        h.time.setText(Fmt.dateTime(m.ts));
        h.temp.setText(m.hasTemperature() ? String.format("%.1f℃", m.temperature) : "--");
        h.bp.setText(m.hasBloodPressure() ? m.sbp + "/" + m.dbp : "--/--");

        String level = m.bpLevel.isEmpty() ? m.tempLevel : m.bpLevel;
        h.level.setText(level);
        h.level.setTextColor(severityColor(JudgmentEngine.overallSeverity(m.tempLevel, m.bpLevel)));

        if (m.note != null && !m.note.isEmpty()) {
            h.note.setVisibility(View.VISIBLE);
            h.note.setText(m.note);
        } else {
            h.note.setVisibility(View.GONE);
        }

        // 多选模式：显示勾选框，并轻微高亮已选行
        if (selectionMode) {
            h.check.setVisibility(View.VISIBLE);
            h.check.setChecked(selected.contains(m.id));
            convertView.setBackgroundColor(selected.contains(m.id)
                    ? Color.parseColor("#F3EDFF") : Color.TRANSPARENT);
        } else {
            h.check.setVisibility(View.GONE);
            convertView.setBackgroundColor(Color.TRANSPARENT);
        }
        return convertView;
    }

    private int severityColor(int severity) {
        switch (severity) {
            case 3:
                return Color.parseColor("#B71C1C");
            case 2:
                return Color.parseColor("#E53935");
            case 1:
                return Color.parseColor("#FB8C00");
            default:
                return Color.parseColor("#43A047");
        }
    }

    private static class ViewHolder {
        TextView time;
        TextView note;
        TextView temp;
        TextView bp;
        TextView level;
        CheckBox check;
    }
}
