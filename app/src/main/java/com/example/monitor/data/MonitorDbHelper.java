package com.example.monitor.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * 数据库定义。所有业务数据落本地 SQLite，版本升级在这里加 onUpgrade 迁移。
 *
 * <p>表结构：
 * <ul>
 *   <li>patient 病人档案</li>
 *   <li>bed 床位（病区 / 床号 / 占用病人）</li>
 *   <li>device 设备台账（编号 / 型号 / 蓝牙地址 / 绑定床位）</li>
 *   <li>measurement 测量记录（含脉压、MAP 等衍生指标与判读结论）</li>
 *   <li>alert_record 报警记录（类型 / 原因 / 处理状态）</li>
 *   <li>op_log 关键操作日志</li>
 * </ul>
 */
public class MonitorDbHelper extends SQLiteOpenHelper {

    public static final String DB_NAME = "monitor.db";
    public static final int DB_VERSION = 1;

    public static final String T_PATIENT = "patient";
    public static final String T_BED = "bed";
    public static final String T_DEVICE = "device";
    public static final String T_MEASUREMENT = "measurement";
    public static final String T_ALERT = "alert_record";
    public static final String T_OP_LOG = "op_log";

    public MonitorDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + T_PATIENT + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "gender TEXT,"
                + "age INTEGER,"
                + "bed_no TEXT,"
                + "admission_no TEXT,"
                + "history TEXT)");

        db.execSQL("CREATE TABLE " + T_BED + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ward TEXT,"
                + "bed_no TEXT,"
                + "patient_id INTEGER DEFAULT 0,"
                + "status INTEGER DEFAULT 0)");

        db.execSQL("CREATE TABLE " + T_DEVICE + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT,"
                + "model TEXT,"
                + "address TEXT,"
                + "bed_id INTEGER DEFAULT 0,"
                + "battery INTEGER DEFAULT 0,"
                + "signal INTEGER DEFAULT 0,"
                + "online INTEGER DEFAULT 0)");

        db.execSQL("CREATE TABLE " + T_MEASUREMENT + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "patient_id INTEGER,"
                + "bed_no TEXT,"
                + "ts INTEGER,"
                + "temp REAL,"           // 体温 ℃
                + "sbp INTEGER,"          // 收缩压 mmHg
                + "dbp INTEGER,"          // 舒张压 mmHg
                + "pulse INTEGER,"        // 脉搏 次/分
                + "pp INTEGER,"           // 脉压
                + "map REAL,"             // 平均动脉压
                + "temp_level TEXT,"
                + "bp_level TEXT,"
                + "note TEXT)");

        db.execSQL("CREATE TABLE " + T_ALERT + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "patient_id INTEGER,"
                + "bed_no TEXT,"
                + "ts INTEGER,"
                + "type TEXT,"
                + "reason TEXT,"
                + "handled INTEGER DEFAULT 0,"
                + "handle_note TEXT,"
                + "severity INTEGER DEFAULT 1)");

        db.execSQL("CREATE TABLE " + T_OP_LOG + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ts INTEGER,"
                + "action TEXT,"
                + "detail TEXT)");

        // 常用查询索引
        db.execSQL("CREATE INDEX idx_measurement_patient_ts ON " + T_MEASUREMENT + "(patient_id, ts)");
        db.execSQL("CREATE INDEX idx_alert_handled ON " + T_ALERT + "(handled, ts)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 骨架阶段直接重建；正式版应逐版本迁移以保留数据
        db.execSQL("DROP TABLE IF EXISTS " + T_PATIENT);
        db.execSQL("DROP TABLE IF EXISTS " + T_BED);
        db.execSQL("DROP TABLE IF EXISTS " + T_DEVICE);
        db.execSQL("DROP TABLE IF EXISTS " + T_MEASUREMENT);
        db.execSQL("DROP TABLE IF EXISTS " + T_ALERT);
        db.execSQL("DROP TABLE IF EXISTS " + T_OP_LOG);
        onCreate(db);
    }
}
