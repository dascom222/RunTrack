package com.example.runtrack;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class MainActivity extends AppCompatActivity implements OnMapReadyCallback {

    // UI элементы
    private TextView tvTime, tvDistance, tvSpeed, tvStatus;
    private Button btnStartStop, btnReset;
    
    // Карта
    private GoogleMap mMap;
    private Polyline currentPolyline;
    private List<LatLng> pathPoints;
    
    // Локация
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private LocationRequest locationRequest;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 100;
    
    // Таймер
    private Handler timerHandler = new Handler(Looper.getMainLooper());
    private Runnable timerRunnable;
    private long startTime = 0;
    private long elapsedTime = 0;
    private boolean isRunning = false;
    
    // Статистика
    private float totalDistance = 0; // в метрах
    private Location previousLocation;
    private float currentSpeed = 0; // в м/с
    
    // Форматы
    private SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        initViews();
        initMap();
        initLocation();
        setupTimer();
        setupButtons();
    }
    
    private void initViews() {
        tvTime = findViewById(R.id.tvTime);
        tvDistance = findViewById(R.id.tvDistance);
        tvSpeed = findViewById(R.id.tvSpeed);
        tvStatus = findViewById(R.id.tvStatus);
        btnStartStop = findViewById(R.id.btnStartStop);
        btnReset = findViewById(R.id.btnReset);
    }
    
    private void initMap() {
        SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager()
                .findFragmentById(R.id.map);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }
    
    private void initLocation() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        pathPoints = new ArrayList<>();
        
        locationRequest = LocationRequest.create();
        locationRequest.setInterval(2000); // 2 секунды
        locationRequest.setFastestInterval(1000); // 1 секунда
        locationRequest.setPriority(LocationRequest.PRIORITY_HIGH_ACCURACY);
        
        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                if (locationResult == null || !isRunning) return;
                
                Location location = locationResult.getLastLocation();
                if (location != null) {
                    updateLocationData(location);
                }
            }
        };
    }
    
    private void setupTimer() {
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                if (isRunning) {
                    elapsedTime = System.currentTimeMillis() - startTime;
                    updateTimerDisplay();
                }
                timerHandler.postDelayed(this, 1000);
            }
        };
    }
    
    private void setupButtons() {
        btnStartStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isRunning) {
                    stopTracking();
                } else {
                    startTracking();
                }
            }
        });
        
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTracking();
            }
        });
    }
    
    private void startTracking() {
        if (!checkLocationPermission()) {
            requestLocationPermission();
            return;
        }
        
        isRunning = true;
        startTime = System.currentTimeMillis() - elapsedTime;
        timerHandler.postDelayed(timerRunnable, 0);
        
        btnStartStop.setText("СТОП");
        tvStatus.setText("Тренировка идет...");
        tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_dark));
        
        startLocationUpdates();
    }
    
    private void stopTracking() {
        isRunning = false;
        timerHandler.removeCallbacks(timerRunnable);
        
        btnStartStop.setText("СТАРТ");
        tvStatus.setText("Тренировка остановлена");
        tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
        
        stopLocationUpdates();
        
        // Сохраняем тренировку
        saveRunSession();
    }
    
    private void resetTracking() {
        stopTracking();
        
        elapsedTime = 0;
        totalDistance = 0;
        currentSpeed = 0;
        previousLocation = null;
        pathPoints.clear();
        
        updateTimerDisplay();
        updateDistanceDisplay();
        updateSpeedDisplay();
        
        if (currentPolyline != null) {
            currentPolyline.remove();
        }
        
        tvStatus.setText("Готов к тренировке");
        tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray));
    }
    
    private void updateLocationData(Location location) {
        LatLng newPoint = new LatLng(location.getLatitude(), location.getLongitude());
        
        // Добавляем точку в путь
        pathPoints.add(newPoint);
        
        // Обновляем полилинию на карте
        updateMapPolyline();
        
        // Рассчитываем дистанцию
        if (previousLocation != null) {
            float distance = previousLocation.distanceTo(location);
            totalDistance += distance;
            updateDistanceDisplay();
        }
        
        // Обновляем скорость
        currentSpeed = location.getSpeed();
        updateSpeedDisplay();
        
        // Центрируем карту на текущей позиции
        if (mMap != null) {
            mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(newPoint, 16f));
        }
        
        previousLocation = location;
    }
    
    private void updateMapPolyline() {
        if (mMap != null && pathPoints.size() > 1) {
            if (currentPolyline != null) {
                currentPolyline.remove();
            }
            
            PolylineOptions polylineOptions = new PolylineOptions()
                    .addAll(pathPoints)
                    .width(10f)
                    .color(ContextCompat.getColor(this, android.R.color.holo_blue_dark));
            
            currentPolyline = mMap.addPolyline(polylineOptions);
        }
    }
    
    private void updateTimerDisplay() {
        long hours = TimeUnit.MILLISECONDS.toHours(elapsedTime);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(elapsedTime) % 60;
        long seconds = TimeUnit.MILLISECONDS.toSeconds(elapsedTime) % 60;
        
        String time = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds);
        tvTime.setText(time);
    }
    
    private void updateDistanceDisplay() {
        float distanceKm = totalDistance / 1000f;
        String distance = String.format(Locale.getDefault(), "%.2f км", distanceKm);
        tvDistance.setText(distance);
    }
    
    private void updateSpeedDisplay() {
        float speedKmh = currentSpeed * 3.6f; // конвертация м/с в км/ч
        String speed = String.format(Locale.getDefault(), "%.1f км/ч", speedKmh);
        tvSpeed.setText(speed);
    }
    
    private void saveRunSession() {
        // Здесь можно реализовать сохранение в базу данных
        float distanceKm = totalDistance / 1000f;
        long duration = elapsedTime / 1000; // в секундах
        
        String summary = String.format(Locale.getDefault(),
                "Тренировка завершена!\nДистанция: %.2f км\nВремя: %s\nСредняя скорость: %.1f км/ч",
                distanceKm,
                tvTime.getText().toString(),
                currentSpeed * 3.6f);
        
        Toast.makeText(this, summary, Toast.LENGTH_LONG).show();
    }
    
    private boolean checkLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }
    
    private void requestLocationPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                LOCATION_PERMISSION_REQUEST_CODE);
    }
    
    private void startLocationUpdates() {
        if (checkLocationPermission()) {
            try {
                fusedLocationClient.requestLocationUpdates(locationRequest,
                        locationCallback,
                        Looper.getMainLooper());
            } catch (SecurityException e) {
                e.printStackTrace();
            }
        }
    }
    
    private void stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback);
    }
    
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (isRunning) {
                    startLocationUpdates();
                }
            } else {
                Toast.makeText(this, "Для отслеживания нужны разрешения на геолокацию", 
                        Toast.LENGTH_LONG).show();
                stopTracking();
            }
        }
    }
    
    @Override
    public void onMapReady(GoogleMap googleMap) {
        mMap = googleMap;
        
        if (checkLocationPermission()) {
            mMap.setMyLocationEnabled(true);
            mMap.getUiSettings().setMyLocationButtonEnabled(true);
            mMap.getUiSettings().setZoomControlsEnabled(true);
            
            // Устанавливаем начальную позицию (Москва)
            LatLng defaultLocation = new LatLng(55.7558, 37.6173);
            mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f));
        }
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        if (isRunning && checkLocationPermission()) {
            startLocationUpdates();
        }
    }
    
    @Override
    protected void onPause() {
        super.onPause();
        stopLocationUpdates();
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        timerHandler.removeCallbacks(timerRunnable);
        stopLocationUpdates();
    }
}