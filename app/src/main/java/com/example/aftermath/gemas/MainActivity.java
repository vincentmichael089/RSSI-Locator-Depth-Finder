package com.example.aftermath.gemas;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.util.Log;
import android.view.View;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.TextView;

import com.example.aftermath.gemas.domain.GeoPoint;
import com.example.aftermath.gemas.domain.LocalPoint;
import com.example.aftermath.gemas.domain.LocalProjection;
import com.example.aftermath.gemas.domain.RssiDistanceModel;
import com.example.aftermath.gemas.domain.Tetrahedron;
import com.example.aftermath.gemas.domain.TetrahedronError;
import com.example.aftermath.gemas.domain.TetrahedronGeometry;
import com.example.aftermath.gemas.domain.TetrahedronResult;

import java.util.ArrayList;

public class MainActivity extends AppCompatActivity {

    LocationManager locationManager;
    LocationListener locationListener;

    int counter = 0;
    Button scan, result;
    TextView coor1, coor2, coor3;
    TextView predict1, predict2, predict3, depth;
    Toolbar toolbar;
    double poslat1, poslat2, poslat3, poslon1, poslon2, poslon3;
    private static final String TAG="Main Activity";

    BluetoothAdapter bluetoothAdapter;
    public ArrayList<BluetoothDevice> listBluetoothDevice = new ArrayList<>();
    public ArrayList arrayListStrength = new ArrayList();

    public ArrayList<ModelDevices> modelDevicesArrayList = new ArrayList<>();

    private final BroadcastReceiver mBroadcastReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action.equals(BluetoothAdapter.ACTION_STATE_CHANGED)) {
                final int state = getIntent().getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                switch (state){
                    case BluetoothAdapter.STATE_OFF:
                        Log.d(TAG, "onReceive: STATE OFF");
                        break;
                    case BluetoothAdapter.STATE_TURNING_OFF:
                        Log.d(TAG, "onReceive: STATE TURNING OFF");
                        break;
                    case BluetoothAdapter.STATE_ON:
                        Log.d(TAG, "onReceive: STATE ON");
                        break;
                    case BluetoothAdapter.STATE_TURNING_ON:
                        Log.d(TAG, "onReceive: STATE TURNING ON");
                        break;
                }
            }
        }
    };

    private final BroadcastReceiver mBroadcastReceiver2 = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action.equals(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)) {
                int mode = getIntent().getIntExtra(BluetoothAdapter.EXTRA_SCAN_MODE, BluetoothAdapter.ERROR);

                switch (mode){
                    case BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE:
                        Log.d(TAG, "onReceive: DISCOVERABILITY ENABLED.");
                        break;
                    case BluetoothAdapter.SCAN_MODE_CONNECTABLE:
                        Log.d(TAG, "onReceive: ABLE TO RECEIVE CONNECTION");
                        break;
                    case BluetoothAdapter.SCAN_MODE_NONE:
                        Log.d(TAG, "onReceive: NOT ABLE TO RECEIVE CONNECTION");
                        break;
                    case BluetoothAdapter.STATE_CONNECTING:
                        Log.d(TAG, "onReceive: CONNECTING");
                        break;
                    case BluetoothAdapter.STATE_CONNECTED:
                        Log.d(TAG, "onReceive: CONNECTED");
                        break;
                }
            }
        }
    };

    private final BroadcastReceiver mBroadcastReceiver3 = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            Log.d(TAG, "onReceive: ACTION FOUND");

            if (action.equals(BluetoothDevice.ACTION_FOUND)){
                BluetoothDevice device = intent.getParcelableExtra (BluetoothDevice.EXTRA_DEVICE);
                int strength = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE);
                listBluetoothDevice.add(device);
                arrayListStrength.add(strength);
                //Log.d(TAG, "onReceive: " + device.getName() + ": " + device.getAddress());

                ModelDevices modelDevices = new ModelDevices(device.getName(), device.getAddress(), strength);
                Log.d(TAG, "Devices : " +modelDevices.getNames()+" "+modelDevices.getAddress()+" "+modelDevices.getRSSI());
                modelDevicesArrayList.add(modelDevices);

                //biar 1 data yang diambil
                bluetoothAdapter.cancelDiscovery();

                //##################################################################################################
                //deviceListAdapter = new DeviceListAdapter(context, R.layout.adapter_device, listBluetoothDevice, arrayListStrength);
                //lvDevice.setAdapter(deviceListAdapter);
            }
        }
    };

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

        predict1 = findViewById(R.id.tv_predict1);
        predict2 = findViewById(R.id.tv_predict2);
        predict3 = findViewById(R.id.tv_predict3);
        depth = findViewById(R.id.tv_predictdalam);

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

        result.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d(TAG, "==============================");
                Log.d(TAG, "onClick: Button Result Clicked");
                    bluetoothAdapter.cancelDiscovery();
                    Log.d(TAG, "onClick: CANCEL DISCOVERY");
                    if (modelDevicesArrayList.size() < 3) {
                        depth.setText("need 3 readings");
                        return;
                    }
                    // Readings are in capture order: index 0 = P1, 1 = P2, 2 = P3.
                    RssiDistanceModel rssiModel = new RssiDistanceModel(
                            RssiDistanceModel.DEFAULT_TX_POWER,
                            RssiDistanceModel.DEFAULT_PATH_LOSS_EXPONENT);
                    Double d1 = rssiModel.distanceMeters(modelDevicesArrayList.get(0).getRSSI());
                    Double d2 = rssiModel.distanceMeters(modelDevicesArrayList.get(1).getRSSI());
                    Double d3 = rssiModel.distanceMeters(modelDevicesArrayList.get(2).getRSSI());
                    if (d1 == null || d2 == null || d3 == null) {
                        depth.setText("invalid RSSI");
                        return;
                    }

                    LocalProjection projection = new LocalProjection(new GeoPoint(poslat1, poslon1));
                    LocalPoint l2 = projection.toLocal(new GeoPoint(poslat2, poslon2));
                    LocalPoint l3 = projection.toLocal(new GeoPoint(poslat3, poslon3));
                    double s12 = Math.hypot(l2.getEast(), l2.getNorth());
                    double s13 = Math.hypot(l3.getEast(), l3.getNorth());
                    double s23 = Math.hypot(l2.getEast() - l3.getEast(), l2.getNorth() - l3.getNorth());
                    Log.d(TAG, "onClick: sides " + s12 + " " + s13 + " " + s23);

                    TetrahedronResult result = Tetrahedron.INSTANCE.solve(s12, s13, s23, d1, d2, d3);
                    if (result instanceof TetrahedronResult.Success) {
                        TetrahedronGeometry g = ((TetrahedronResult.Success) result).getGeometry();
                        Log.d(TAG, "Area: " + g.getBaseArea() + " Volume: " + g.getVolume());
                        predict1.setText(String.valueOf(g.getHorizontal().getToP1()));
                        predict2.setText(String.valueOf(g.getHorizontal().getToP2()));
                        predict3.setText(String.valueOf(g.getHorizontal().getToP3()));
                        depth.setText(String.valueOf(g.getHeight()));
                    } else {
                        TetrahedronError error = ((TetrahedronResult.Failure) result).getError();
                        predict1.setText("");
                        predict2.setText("");
                        predict3.setText("");
                        depth.setText("no solution: " + error);
                    }
            }
        });

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        locationListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                ///////////////////////////////////
                Log.d(TAG, "onClick: LOOKING FOR NEARBY DEVICE");

                //add remove all recycle data TOLONG INI SEPERTINYA GAPERLU DI CLEAR KARNA
                // BUTUH DATA 3X PENARIKAN, tapi perlu di clear sesudah result
                //atau bikin storage yang ga kehapus
                if(!listBluetoothDevice.isEmpty()) {
                    listBluetoothDevice.clear();
                    arrayListStrength.clear();
                }

                if(bluetoothAdapter.isDiscovering()){
                    bluetoothAdapter.cancelDiscovery();
                    Log.d(TAG, "onClick: CANCEL DISCOVERY");
                    bluetoothAdapter.startDiscovery();
                    checkBluetoothPermission();
                    IntentFilter intentFilter= new IntentFilter(BluetoothDevice.ACTION_FOUND);
                    registerReceiver(mBroadcastReceiver3, intentFilter);
                }

                if(!bluetoothAdapter.isDiscovering()){
                    checkBluetoothPermission();
                    bluetoothAdapter.startDiscovery();
                    IntentFilter intentFilter= new IntentFilter(BluetoothDevice.ACTION_FOUND);
                    registerReceiver(mBroadcastReceiver3, intentFilter);
                }
                //////////////////////////////////

                if(counter==1){
                    bluetoothAdapter.cancelDiscovery();
                    Log.d(TAG, "onClick: CANCEL DISCOVERY");
                    Log.d(TAG, "==============================");
                    Log.d(TAG, "onClick: counter "+counter);
                    coor1.setText("LATITUDE: "+location.getLatitude()+"    LONGITUDE: "+location.getLongitude());
                    poslat1 = location.getLatitude();
                    poslon1 = location.getLongitude();
                }else if(counter == 2){
                    bluetoothAdapter.cancelDiscovery();
                    Log.d(TAG, "onClick: CANCEL DISCOVERY");
                    Log.d(TAG, "==============================");
                    Log.d(TAG, "onClick: counter "+counter);
                    coor2.setText("LATITUDE: "+location.getLatitude()+"    LONGITUDE: "+location.getLongitude());
                    poslat2 = location.getLatitude();
                    poslon2 = location.getLongitude();
                }else if(counter == 3){
                    bluetoothAdapter.cancelDiscovery();
                    Log.d(TAG, "onClick: CANCEL DISCOVERY");
                    Log.d(TAG, "==============================");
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
            finish();
            startActivity(getIntent());
        }

        return super.onOptionsItemSelected(item);
    }

    private void checkBluetoothPermission(){
        if(Build.VERSION.SDK_INT > Build.VERSION_CODES.LOLLIPOP){
            int permissionCheck = this.checkSelfPermission("Manifest.permission.ACCESS_FINE_LOCATION");
            permissionCheck += this.checkSelfPermission("Manifest.permission.ACCESS_COARSE_LOCATION");
            if (permissionCheck != 0) {
                this.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1001); //Any number
            }
        }else{
            Log.d(TAG, "checkBTPermissions: No need to check permissions. SDK version < LOLLIPOP.");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "onDestroy: CALLED.");
        super.onDestroy();
        unregisterReceiver(mBroadcastReceiver);
        unregisterReceiver(mBroadcastReceiver2);
    }
}
