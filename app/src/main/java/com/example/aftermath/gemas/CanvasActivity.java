package com.example.aftermath.gemas;

import android.graphics.Color;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.support.annotation.Nullable;
import android.support.v7.app.AppCompatActivity;

public class CanvasActivity extends AppCompatActivity {

    Canvas canvas;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState, @Nullable PersistableBundle persistentState) {
        super.onCreate(savedInstanceState, persistentState);
        canvas = new Canvas(this);
        canvas.setBackgroundColor(Color.GRAY);
        setContentView(canvas);
    }
}
