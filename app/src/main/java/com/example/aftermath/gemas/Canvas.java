package com.example.aftermath.gemas;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

public class Canvas extends View {
    Paint paint;
    Rect rect;
    public Canvas(Context context) {
        super(context);
        paint = new Paint();
        rect = new Rect();

    }

    @Override
    protected void onDraw(android.graphics.Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(getResources().getColor(R.color.colorPrimaryLight));
        paint.setStrokeWidth(4f);

        canvas.drawRect(0,0,canvas.getWidth(),canvas.getHeight()/2,paint);
    }
}
