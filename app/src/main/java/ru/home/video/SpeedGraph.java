package ru.home.video;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Arrays;

/** Last 60 speed observations, independent of the downloader's worker. */
final class SpeedGraph extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private long[] points=new long[0];
    SpeedGraph(Context c){super(c);setContentDescription("График скорости: до 60 последних измерений");}
    void setPoints(long[] next){
        if(!Arrays.equals(points,next)){points=next.clone();invalidate();}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float w=getWidth(),h=getHeight(),pad=8*getResources().getDisplayMetrics().density;
        if(w<=2*pad||h<=2*pad)return;
        paint.setStrokeWidth(1);paint.setColor(0xff424242);
        for(int i=0;i<4;i++){float y=pad+(h-2*pad)*i/3;canvas.drawLine(pad,y,w-pad,y,paint);}
        if(points.length==0)return;
        long max=1;for(long p:points)max=Math.max(max,p);
        paint.setColor(0xff80b82d);paint.setStrokeWidth(2*getResources().getDisplayMetrics().density);
        float prevX=pad,prevY=h-pad-(h-2*pad)*(float)(points[0]/(double)max);
        canvas.drawCircle(prevX,prevY,paint.getStrokeWidth(),paint);
        for(int i=1;i<points.length;i++){
            float x=pad+(w-2*pad)*i/Math.max(1,points.length-1);
            float y=h-pad-(h-2*pad)*(float)(points[i]/(double)max);
            canvas.drawLine(prevX,prevY,x,y,paint);prevX=x;prevY=y;
        }
    }
}
