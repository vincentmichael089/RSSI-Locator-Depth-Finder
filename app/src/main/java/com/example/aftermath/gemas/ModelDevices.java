package com.example.aftermath.gemas;

public class ModelDevices {
    private String names, address;
    /** RSSI in dBm as reported by Android (negative). */
    private int RSSI;

    ModelDevices(String names, String address, int RSSI){
        this.names = names;
        this.address = address;
        this.RSSI = RSSI;
    }
    public String getNames() {
        return names;
    }

    public void setNames(String names) {
        this.names = names;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public int getRSSI() {
        return RSSI;
    }

    public void setRSSI(int RSSI) {
        this.RSSI = RSSI;
    }
}
