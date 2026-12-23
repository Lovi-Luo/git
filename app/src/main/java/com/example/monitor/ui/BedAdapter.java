package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.example.monitor.R;
import com.example.monitor.core.JudgmentEngine;
import com.example.monitor.model.Bed;
import com.example.monitor.util.Fmt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 多床总览适配器。
 *
 * <p>排序规则：危急 > 警告 > 提示 > 正常，同级按床号；异常床位自动置顶。
 */
public class BedAdapter extends BaseAdapter {

    private final Context context;
    private final List<Bed> beds = new ArrayList<>();

    public BedAdapter(Context context) {
        this.context = context;
    }

    public void setBeds(List<Bed> list) {
        beds.clear();
        if (list != null) {
            beds.addAll(list);
        }
        Collections.sort(beds, new Comparator<Bed>() {
            @Override
            public int compare(Bed a, Bed b) {
                int sa = JudgmentEngine.overallSeverity(a.tempLevel, a.bpLevel);
                int sb = JudgmentEngine.overallSeverity(b.tempLevel, b.bpLevel);
                if (sa != sb) {
                    return sb - sa;   // 严重的排前面
                }
                return a.bedNo.compareTo(b.bedNo);
            }
        });
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return beds.size();
    }

    @Override
    public Bed getItem(int position) {
        return beds.get(position);
    }

    @Override
    public long getItemId(int position) {
        return beds.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context).inflate(R.layout.item_bed, parent, false);
            holder = new ViewHolder();
            holder.strip = convertView.findViewById(R.id.statusStrip);
            holder.title = convertView.findViewById(R.id.tvBedTitle);
            holder.vitals = convertView.findViewById(R.id.tvVitals);
            holder.meta = convertView.findViewById(R.id.tvMeta);
            holder.level = convertView.findViewById(R.id.tvLevel);
            holder.alert = convertView.findViewById(R.id.tvAlert);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Bed bed = beds.get(position);
        int severity = JudgmentEngine.overallSeverity(bed.tempLevel, bed.bpLevel);
        holder.strip.setBackgroundColor(stripColor(severity));

        holder.title.setText(bed.bedNo + " 床 · " + (bed.occupied() ? bed.patientName : "空床"));
        holder.title.setTextSize(17f);
        holder.title.setAlpha(1f);

        if (bed.hasData()) {
            holder.vitals.setText(formatVitals(bed));
            String device = bed.deviceOnline ? "设备在线" : "设备离线";
            holder.meta.setText(Fmt.ago(bed.lastTime) + " · " + device + (bed.deviceOnline ? " · 电量 " + bed.battery + "%" : ""));
        } else {
            holder.vitals.setText(occupiedHint(bed));
            holder.meta.setText(bed.deviceOnline ? "设备在线 · 等待测量" : "设备离线");
        }

        holder.level.setText(levelText(bed));
        holder.level.setTextColor(stripColor(severity));

        if (bed.unhandledAlerts > 0) {
            holder.alert.setVisibility(View.VISIBLE);
            holder.alert.setText("未处理报警 " + bed.unhandledAlerts);
        } else {
            holder.alert.setVisibility(View.GONE);
        }
        return convertView;
    }

    private String occupiedHint(Bed bed) {
        return bed.occupied() ? "暂无测量数据" : "空床";
    }

    private String formatVitals(Bed bed) {
        StringBuilder sb = new StringBuilder();
        sb.append(bed.temperature > 0 ? String.format("%.1f℃", bed.temperature) : "--");
        sb.append("   ");
        sb.append(bed.sbp > 0 ? bed.sbp + "/" + bed.dbp : "--/--");
        sb.append("   ");
        sb.append(bed.pulse > 0 ? String.valueOf(bed.pulse) : "--");
        return sb.toString();
    }

    private String levelText(Bed bed) {
        if (!bed.occupied()) {
            return "空闲";
        }
        if (bed.tempLevel.isEmpty() && bed.bpLevel.isEmpty()) {
            return "无数据";
        }
        return bed.bpLevel.isEmpty() ? bed.tempLevel : bed.bpLevel;
    }

    private int stripColor(int severity) {
        switch (severity) {
            case 3:
                return Color.parseColor("#B71C1C");   // 危急
            case 2:
                return Color.parseColor("#E53935");   // 警告
            case 1:
                return Color.parseColor("#FB8C00");   // 提示
            default:
                return Color.parseColor("#9E9E9E");   // 正常
        }
    }

    private static class ViewHolder {
        View strip;
        TextView title;
        TextView vitals;
        TextView meta;
        TextView level;
        TextView alert;
    }
}
