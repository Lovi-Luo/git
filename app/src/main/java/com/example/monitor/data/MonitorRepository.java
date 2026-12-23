package com.example.monitor.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.monitor.model.AlertRecord;
import com.example.monitor.model.Bed;
import com.example.monitor.model.Measurement;
import com.example.monitor.model.Patient;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据访问统一入口（仓储层）。
 *
 * <p>UI 与业务模块只依赖本类，不直接碰 SQLite，方便后续换成 Room / 云端同步。
 */
public class MonitorRepository {

    private static MonitorRepository instance;

    private final MonitorDbHelper helper;

    private MonitorRepository(Context context) {
        this.helper = new MonitorDbHelper(context.getApplicationContext());
    }

    public static synchronized MonitorRepository get(Context context) {
        if (instance == null) {
            instance = new MonitorRepository(context);
        }
        return instance;
    }

    // ==================== 病人 ====================

    public long insertPatient(Patient p) {
        ContentValues cv = new ContentValues();
        cv.put("name", p.name);
        cv.put("gender", p.gender);
        cv.put("age", p.age);
        cv.put("bed_no", p.bedNo);
        cv.put("admission_no", p.admissionNo);
        cv.put("history", p.history);
        long id = helper.getWritableDatabase().insert(MonitorDbHelper.T_PATIENT, null, cv);
        p.id = id;
        return id;
    }

    public void updatePatient(Patient p) {
        ContentValues cv = new ContentValues();
        cv.put("name", p.name);
        cv.put("gender", p.gender);
        cv.put("age", p.age);
        cv.put("bed_no", p.bedNo);
        cv.put("admission_no", p.admissionNo);
        cv.put("history", p.history);
        helper.getWritableDatabase().update(MonitorDbHelper.T_PATIENT, cv, "_id=?",
                new String[]{String.valueOf(p.id)});
    }

    public List<Patient> listPatients() {
        List<Patient> list = new ArrayList<>();
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_PATIENT, null, null, null,
                null, null, "bed_no ASC");
        try {
            while (c.moveToNext()) {
                list.add(readPatient(c));
            }
        } finally {
            c.close();
        }
        return list;
    }

    public Patient findPatient(long id) {
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_PATIENT, null, "_id=?",
                new String[]{String.valueOf(id)}, null, null, null);
        try {
            if (c.moveToFirst()) {
                return readPatient(c);
            }
        } finally {
            c.close();
        }
        return null;
    }

    private Patient readPatient(Cursor c) {
        Patient p = new Patient();
        p.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        p.name = safe(c.getString(c.getColumnIndexOrThrow("name")));
        p.gender = safe(c.getString(c.getColumnIndexOrThrow("gender")));
        p.age = c.getInt(c.getColumnIndexOrThrow("age"));
        p.bedNo = safe(c.getString(c.getColumnIndexOrThrow("bed_no")));
        p.admissionNo = safe(c.getString(c.getColumnIndexOrThrow("admission_no")));
        p.history = safe(c.getString(c.getColumnIndexOrThrow("history")));
        return p;
    }

    // ==================== 床位总览 ====================

    /** 多床总览数据：床位 + 病人 + 设备状态 + 最新测量 + 未处理报警数。 */
    public List<Bed> listBeds() {
        List<Bed> beds = new ArrayList<>();
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_BED, null, null, null,
                null, null, "ward ASC, bed_no ASC");
        try {
            while (c.moveToNext()) {
                Bed b = new Bed();
                b.id = c.getLong(c.getColumnIndexOrThrow("_id"));
                b.ward = safe(c.getString(c.getColumnIndexOrThrow("ward")));
                b.bedNo = safe(c.getString(c.getColumnIndexOrThrow("bed_no")));
                b.patientId = c.getInt(c.getColumnIndexOrThrow("patient_id"));

                if (b.patientId > 0) {
                    Patient p = findPatient(b.patientId);
                    if (p != null) {
                        b.patientName = p.name;
                        b.gender = p.gender;
                        b.age = p.age;
                    }
                    Measurement m = latestMeasurement(b.patientId);
                    if (m != null) {
                        b.temperature = m.temperature;
                        b.sbp = m.sbp;
                        b.dbp = m.dbp;
                        b.pulse = m.pulse;
                        b.lastTime = m.ts;
                        b.tempLevel = m.tempLevel;
                        b.bpLevel = m.bpLevel;
                    }
                    b.unhandledAlerts = countUnhandledAlerts(b.patientId);
                }
                readDeviceState(b);
                beds.add(b);
            }
        } finally {
            c.close();
        }
        return beds;
    }

    private void readDeviceState(Bed b) {
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_DEVICE,
                new String[]{"battery", "signal", "online"}, "bed_id=?",
                new String[]{String.valueOf(b.id)}, null, null, null);
        try {
            if (c.moveToFirst()) {
                b.battery = c.getInt(0);
                b.signal = c.getInt(1);
                b.deviceOnline = c.getInt(2) == 1;
            }
        } finally {
            c.close();
        }
    }

    // ==================== 测量记录 ====================

    public long insertMeasurement(Measurement m) {
        ContentValues cv = new ContentValues();
        cv.put("patient_id", m.patientId);
        cv.put("bed_no", m.bedNo);
        cv.put("ts", m.ts);
        cv.put("temp", m.temperature);
        cv.put("sbp", m.sbp);
        cv.put("dbp", m.dbp);
        cv.put("pulse", m.pulse);
        cv.put("pp", m.pulsePressure);
        cv.put("map", m.map);
        cv.put("temp_level", m.tempLevel);
        cv.put("bp_level", m.bpLevel);
        cv.put("note", m.note);
        long id = helper.getWritableDatabase().insert(MonitorDbHelper.T_MEASUREMENT, null, cv);
        m.id = id;
        return id;
    }

    public Measurement latestMeasurement(long patientId) {
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_MEASUREMENT, null,
                "patient_id=?", new String[]{String.valueOf(patientId)}, null, null, "ts DESC", "1");
        try {
            if (c.moveToFirst()) {
                return readMeasurement(c);
            }
        } finally {
            c.close();
        }
        return null;
    }

    /** 历史查询：按时间范围倒序。fromTs/toTs 传 0 表示不限。 */
    public List<Measurement> listMeasurements(long patientId, long fromTs, long toTs) {
        StringBuilder where = new StringBuilder("patient_id=?");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(patientId));
        if (fromTs > 0) {
            where.append(" AND ts>=?");
            args.add(String.valueOf(fromTs));
        }
        if (toTs > 0) {
            where.append(" AND ts<=?");
            args.add(String.valueOf(toTs));
        }
        List<Measurement> list = new ArrayList<>();
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_MEASUREMENT, null,
                where.toString(), args.toArray(new String[0]), null, null, "ts DESC");
        try {
            while (c.moveToNext()) {
                list.add(readMeasurement(c));
            }
        } finally {
            c.close();
        }
        return list;
    }

    public void deleteMeasurement(long id) {
        helper.getWritableDatabase().delete(MonitorDbHelper.T_MEASUREMENT, "_id=?",
                new String[]{String.valueOf(id)});
    }

    /** 给某条测量补充备注（实时页「添加备注」用）。 */
    public void updateMeasurementNote(long id, String note) {
        ContentValues cv = new ContentValues();
        cv.put("note", note);
        helper.getWritableDatabase().update(MonitorDbHelper.T_MEASUREMENT, cv, "_id=?",
                new String[]{String.valueOf(id)});
    }

    private Measurement readMeasurement(Cursor c) {
        Measurement m = new Measurement();
        m.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        m.patientId = c.getLong(c.getColumnIndexOrThrow("patient_id"));
        m.bedNo = safe(c.getString(c.getColumnIndexOrThrow("bed_no")));
        m.ts = c.getLong(c.getColumnIndexOrThrow("ts"));
        m.temperature = c.getDouble(c.getColumnIndexOrThrow("temp"));
        m.sbp = c.getInt(c.getColumnIndexOrThrow("sbp"));
        m.dbp = c.getInt(c.getColumnIndexOrThrow("dbp"));
        m.pulse = c.getInt(c.getColumnIndexOrThrow("pulse"));
        m.pulsePressure = c.getInt(c.getColumnIndexOrThrow("pp"));
        m.map = c.getDouble(c.getColumnIndexOrThrow("map"));
        m.tempLevel = safe(c.getString(c.getColumnIndexOrThrow("temp_level")));
        m.bpLevel = safe(c.getString(c.getColumnIndexOrThrow("bp_level")));
        m.note = safe(c.getString(c.getColumnIndexOrThrow("note")));
        return m;
    }

    // ==================== 报警 ====================

    public long insertAlert(AlertRecord a) {
        ContentValues cv = new ContentValues();
        cv.put("patient_id", a.patientId);
        cv.put("bed_no", a.bedNo);
        cv.put("ts", a.ts);
        cv.put("type", a.type);
        cv.put("reason", a.reason);
        cv.put("handled", a.handled ? 1 : 0);
        cv.put("handle_note", a.handleNote);
        cv.put("severity", a.severity);
        long id = helper.getWritableDatabase().insert(MonitorDbHelper.T_ALERT, null, cv);
        a.id = id;
        return id;
    }

    public List<AlertRecord> listAlerts(boolean unhandledOnly, int limit) {
        List<AlertRecord> list = new ArrayList<>();
        String sel = unhandledOnly ? "handled=0" : null;
        Cursor c = helper.getReadableDatabase().query(MonitorDbHelper.T_ALERT, null, sel, null,
                null, null, "severity DESC, ts DESC", limit > 0 ? String.valueOf(limit) : null);
        try {
            while (c.moveToNext()) {
                AlertRecord a = new AlertRecord();
                a.id = c.getLong(c.getColumnIndexOrThrow("_id"));
                a.patientId = c.getLong(c.getColumnIndexOrThrow("patient_id"));
                a.bedNo = safe(c.getString(c.getColumnIndexOrThrow("bed_no")));
                a.ts = c.getLong(c.getColumnIndexOrThrow("ts"));
                a.type = safe(c.getString(c.getColumnIndexOrThrow("type")));
                a.reason = safe(c.getString(c.getColumnIndexOrThrow("reason")));
                a.handled = c.getInt(c.getColumnIndexOrThrow("handled")) == 1;
                a.handleNote = safe(c.getString(c.getColumnIndexOrThrow("handle_note")));
                a.severity = c.getInt(c.getColumnIndexOrThrow("severity"));
                list.add(a);
            }
        } finally {
            c.close();
        }
        return list;
    }

    public int countUnhandledAlerts() {
        return countUnhandledAlerts(0);
    }

    /** patientId <= 0 表示统计全部。 */
    public int countUnhandledAlerts(long patientId) {
        String sql = "SELECT COUNT(*) FROM " + MonitorDbHelper.T_ALERT + " WHERE handled=0";
        String[] args = null;
        if (patientId > 0) {
            sql += " AND patient_id=?";
            args = new String[]{String.valueOf(patientId)};
        }
        Cursor c = helper.getReadableDatabase().rawQuery(sql, args);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public void markAlertHandled(long id, String note) {
        ContentValues cv = new ContentValues();
        cv.put("handled", 1);
        cv.put("handle_note", note);
        helper.getWritableDatabase().update(MonitorDbHelper.T_ALERT, cv, "_id=?",
                new String[]{String.valueOf(id)});
    }

    // ==================== 操作日志 ====================

    public void insertOpLog(String action, String detail) {
        ContentValues cv = new ContentValues();
        cv.put("ts", System.currentTimeMillis());
        cv.put("action", action);
        cv.put("detail", detail);
        helper.getWritableDatabase().insert(MonitorDbHelper.T_OP_LOG, null, cv);
    }

    // ==================== 演示数据 ====================

    /** 首次启动灌入演示床位与病人，方便没有设备时调 UI。 */
    public void seedDemoDataIfEmpty() {
        Cursor c = helper.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM " + MonitorDbHelper.T_BED, null);
        boolean empty;
        try {
            empty = c.moveToFirst() && c.getInt(0) == 0;
        } finally {
            c.close();
        }
        if (!empty) {
            return;
        }

        String[] names = {"张三", "李四", "王五", "赵六"};
        String[] bedNos = {"01", "02", "03", "04"};
        String[] genders = {"男", "女", "男", "女"};
        int[] ages = {67, 54, 72, 45};

        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < names.length; i++) {
                ContentValues pv = new ContentValues();
                pv.put("name", names[i]);
                pv.put("gender", genders[i]);
                pv.put("age", ages[i]);
                pv.put("bed_no", bedNos[i]);
                pv.put("admission_no", "ZY2026" + (1001 + i));
                pv.put("history", i == 0 ? "原发性高血压 3 年" : "");
                long pid = db.insert(MonitorDbHelper.T_PATIENT, null, pv);

                ContentValues bv = new ContentValues();
                bv.put("ward", "一病区");
                bv.put("bed_no", bedNos[i]);
                bv.put("patient_id", pid);
                bv.put("status", 1);
                long bid = db.insert(MonitorDbHelper.T_BED, null, bv);

                ContentValues dv = new ContentValues();
                dv.put("name", "监护仪" + bedNos[i]);
                dv.put("model", "NIBP-3000");
                dv.put("address", "00:11:22:33:44:0" + i);
                dv.put("bed_id", bid);
                dv.put("battery", 80 - i * 10);
                dv.put("signal", 4 - i);
                dv.put("online", 1);
                db.insert(MonitorDbHelper.T_DEVICE, null, dv);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
