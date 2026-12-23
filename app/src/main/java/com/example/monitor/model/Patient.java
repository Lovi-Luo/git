package com.example.monitor.model;

/** 病人档案：所有业务数据的归属主体。 */
public class Patient {

    public long id;
    public String name = "";
    public String gender = "";
    public int age;
    public String bedNo = "";
    public String admissionNo = "";
    public String history = "";

    public Patient() {
    }

    public Patient(String name, String gender, int age, String bedNo, String admissionNo, String history) {
        this.name = name;
        this.gender = gender;
        this.age = age;
        this.bedNo = bedNo;
        this.admissionNo = admissionNo;
        this.history = history;
    }

    @Override
    public String toString() {
        return name + " · " + bedNo + "床";
    }
}
