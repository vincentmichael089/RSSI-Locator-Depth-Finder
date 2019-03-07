package com.example.aftermath.gemas;

public class GPSDistanceConverter{
    double modpi = Math.PI/180;
    double lat1, lon1, lat2, lon2;
    
    GPSDistanceConverter(double lat1, double lon1, double lat2, double lon2){
        this.lat1 = lat1;
        this.lat2 = lat2;
        this.lon1 = lon1;
        this.lon2 = lon2;
    }

    double haversine(){
        double a =  0.5 - Math.cos((lat2 - lat1) * modpi)/2 + Math.cos(lat1 * modpi) * Math.cos(lat2 * modpi) * (1 - Math.cos((lon2 - lon1) * modpi))/2;
        return  12742 * Math.asin(Math.sqrt(a))*1000;
    }
}