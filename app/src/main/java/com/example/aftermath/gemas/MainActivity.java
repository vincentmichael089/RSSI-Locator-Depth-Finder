package com.example.aftermath.gemas;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.provider.Settings;
import android.support.annotation.NonNull;
import android.support.design.widget.FloatingActionButton;
import android.support.design.widget.Snackbar;
import android.support.v4.app.ActivityCompat;
import android.support.v7.app.AppCompatActivity;
import android.support.v7.widget.Toolbar;
import android.util.Log;
import android.view.View;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.TextView;

public class MainActivity extends AppCompatActivity {

    LocationManager locationManager;
    LocationListener locationListener;

    int counter = 0;
    Button scan, result;
    TextView coor1, coor2, coor3;
    Toolbar toolbar;
    double poslat1, poslat2, poslat3, poslon1, poslon2, poslon3;
    private static final String TAG="Main Activity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        scan = findViewById(R.id.button_scan);
        result = findViewById(R.id.button_result);
        coor1 = findViewById(R.id.tv_coor1);
        coor2 = findViewById(R.id.tv_coor2);
        coor3 = findViewById(R.id.tv_coor3);

        result.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d(TAG, "onClick: Button Result Clicked");
                    GPSDistanceConverter gpsDistanceConverter1 = new GPSDistanceConverter(poslat1, poslon1, poslat2, poslon2);
                    GPSDistanceConverter gpsDistanceConverter2 = new GPSDistanceConverter(poslat1, poslon1, poslat3, poslon3);
                    GPSDistanceConverter gpsDistanceConverter3 = new GPSDistanceConverter(poslat2, poslon2, poslat3, poslon3);
                    Log.d(TAG, "onClick: Button Result Clicked : return true "+gpsDistanceConverter1.haversine()+" "+
                            gpsDistanceConverter2.haversine()+" "+gpsDistanceConverter3.haversine());

                    Tetrahedron tetrahedron = new Tetrahedron();
                    tetrahedron.sets1(gpsDistanceConverter1.haversine());
                    tetrahedron.sets2(gpsDistanceConverter2.haversine());
                    tetrahedron.sets3(gpsDistanceConverter3.haversine());
            }
        });

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        locationListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if(counter==1){
                    Log.d(TAG, "onClick: counter "+counter);
                    coor1.setText("LATITUDE: "+location.getLatitude()+"    LONGITUDE: "+location.getLongitude());
                    poslat1 = location.getLatitude();
                    poslon1 = location.getLongitude();
                }else if(counter == 2){
                    Log.d(TAG, "onClick: counter "+counter);
                    coor2.setText("LATITUDE: "+location.getLatitude()+"    LONGITUDE: "+location.getLongitude());
                    poslat2 = location.getLatitude();
                    poslon2 = location.getLongitude();
                }else if(counter == 3){
                    Log.d(TAG, "onClick: counter "+counter);
                    coor3.setText("LATITUDE: "+location.getLatitude()+"    LONGITUDE: "+location.getLongitude());
                    poslat3 = location.getLatitude();
                    poslon3 = location.getLongitude();
                    counter=0;
                }
            }
            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {

            }

            @Override
            public void onProviderEnabled(String provider) {

            }

            @Override
            public void onProviderDisabled(String provider) {
                Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            }
        };
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
           requestPermissions(new String[]{
                   Manifest.permission.ACCESS_COARSE_LOCATION,
                   Manifest.permission.ACCESS_FINE_LOCATION,
                   Manifest.permission.INTERNET
           },10);
            return;
        }
        configureGPS();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        switch(requestCode){
            case 10:
                if(grantResults.length>0 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
                    configureGPS();
                return;
        }
    }

    private void configureGPS(){
        scan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                counter++;
                locationManager.requestLocationUpdates("gps", 500, 1000, locationListener);
            }
        });

    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // Handle action bar item clicks here. The action bar will
        // automatically handle clicks on the Home/Up button, so long
        // as you specify a parent activity in AndroidManifest.xml.
        int id = item.getItemId();

        //noinspection SimplifiableIfStatement
        if (id == R.id.action_refresh) {
            return true;
        }

        return super.onOptionsItemSelected(item);
    }


}
