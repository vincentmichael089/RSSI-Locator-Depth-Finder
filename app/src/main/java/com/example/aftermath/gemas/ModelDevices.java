package com.example.aftermath.gemas;
import java.lang.Math;

public class ModelDevices {
    private String names, address;
    private int RSSI;
    private double RSSIConvert;
    private double a = 0.0000004896135;
    private double b = 3.779668;

    ModelDevices(String names, String address, int RSSI){
        this.names = names;
        this.address = address;
        this.RSSI = RSSI;
        this.RSSIConvert = a*Math.pow(RSSI,b);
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

    public double getRSSIConvert(){
        return RSSIConvert;
    }

    public void setRSSI(int RSSI) {
        this.RSSI = RSSI;
    }
}
