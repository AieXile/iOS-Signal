package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import io.github.aiexile.iossignal.Protocol.Symbol;

/** Status symbols use alpha masks, a vector drawable or paths on a 24-unit grid. */
final class ClockGlyph extends Drawable {
    private final Path path=new Path();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private static final java.util.EnumMap<Symbol,Bitmap> masks=new java.util.EnumMap<>(Symbol.class);
    private static final java.util.EnumMap<Symbol,ConstantState> vectors=new java.util.EnumMap<>(Symbol.class);
    private final Bitmap mask;
    private final RectF target=new RectF();

    // The PNGs are the unmodified images from Apple's iPhone guide. Source
    // rectangles omit the guide's transparent margins without changing aspect.
    static void load(android.content.res.Resources icons){
        if(!masks.isEmpty())return;
        read(icons,Symbol.MOON,R.raw.clock_moon,48,0,58,59);
        read(icons,Symbol.ALARM,R.raw.clock_alarm,47,1,53,58);
        read(icons,Symbol.HEADSET,R.raw.clock_headphones,45,0,58,59);
        vector(icons,Symbol.BELL,R.drawable.clock_silent);
        vector(icons,Symbol.VIBRATE,R.drawable.clock_vibrate);
    }
    private static void vector(android.content.res.Resources icons,Symbol symbol,int id){
        try{vectors.put(symbol,icons.getDrawable(id,null).getConstantState());}
        catch(android.content.res.Resources.NotFoundException ignored){ModuleLog.error(symbol.title+"图标",ignored);}
    }
    static Drawable badge(Symbol symbol){
        ConstantState vector=vectors.get(symbol);
        if(vector!=null)return vector.newDrawable().mutate();
        return new ClockGlyph(symbol);
    }
    private static void read(android.content.res.Resources icons,Symbol symbol,int id,int x,int y,int w,int h){
        try(java.io.InputStream stream=icons.openRawResource(id)){
            Bitmap original=BitmapFactory.decodeStream(stream);
            if(original!=null)masks.put(symbol,Bitmap.createBitmap(original,x,y,w,h).extractAlpha());
        }catch(java.io.IOException|RuntimeException ignored){ModuleLog.error("时钟图形",ignored);}
    }
    static boolean available(Symbol symbol){
        return switch(symbol){
            case MOON,ALARM,HEADSET->masks.containsKey(symbol);
            case BELL,VIBRATE->vectors.get(symbol)!=null;
            default->true;
        };
    }
    private void box(float x,float y,float r,float b,float radius){
        path.addRoundRect(x,y,r,b,radius,radius,Path.Direction.CW);
    }
    private void dot(float x,float y,float radius){path.addCircle(x,y,radius,Path.Direction.CW);}
    private void line(float width,float... points){
        Path stroke=new Path();
        stroke.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2)stroke.lineTo(points[i],points[i+1]);
        Paint pen=new Paint();
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(width);
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
        Path fill=new Path();pen.getFillPath(stroke,fill);path.addPath(fill);
    }
    private void cut(float x,float y,float r,float b,float radius){
        Path hole=new Path();
        hole.addRoundRect(x,y,r,b,radius,radius,Path.Direction.CW);
        path.op(hole,Path.Op.DIFFERENCE);
    }
    ClockGlyph(Symbol symbol){
        mask=masks.get(symbol);
        if(mask!=null)return;
        switch(symbol){
            case ARROW->{
                // The arrow spans 3/4 of the clock text size, just taller than the digits.
                // Mirror both wings across the diagonal, including the small inside radius.
                path.moveTo(18.85f,3.33f);
                path.cubicTo(20.38f,2.6f,21.55f,3.77f,20.82f,5.3f);
                path.lineTo(13.85f,20);
                path.cubicTo(13.52f,20.7f,13.06f,21.05f,12.4f,21.05f);
                path.cubicTo(11.52f,21.05f,11,20.43f,11,19.45f);
                path.lineTo(11,14);
                path.quadTo(11,13.15f,10.15f,13.15f);
                path.lineTo(4.7f,13.15f);
                path.cubicTo(3.72f,13.15f,3.1f,12.63f,3.1f,11.75f);
                path.cubicTo(3.1f,11.09f,3.45f,10.63f,4.15f,10.3f);
                path.close();
            }
            case HEART->{
                path.moveTo(12,21);path.cubicTo(10,20,2,14,2,9);
                path.cubicTo(2,3,9,1,12,6.5f);path.cubicTo(15,1,22,3,22,9);
                path.cubicTo(22,14,14,20,12,21);
            }
            case PLANE->{
                box(10,1,14,21,2);
                path.moveTo(2,12);path.lineTo(12,6);path.lineTo(22,12);path.lineTo(22,14.5f);
                path.lineTo(12,12);path.lineTo(2,14.5f);path.close();
                path.moveTo(7,20);path.lineTo(12,17);path.lineTo(17,20);
                path.lineTo(17,22);path.lineTo(12,21);path.lineTo(7,22);path.close();
            }
            case STAR->{
                for(int i=0;i<10;i++){
                    double a=i*Math.PI/5;float r=i%2==0?11:5.4f;
                    float x=12+r*(float)Math.sin(a),y=12.7f-r*(float)Math.cos(a);
                    if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                path.close();
            }
            case PERSON->{
                dot(12,7,4.6f);path.moveTo(3,19);
                path.cubicTo(3,11,21,11,21,19);path.quadTo(21,21,19,21);
                path.lineTo(5,21);path.quadTo(3,21,3,19);
            }
            case WORK->{
                box(8,3,16,9,2);cut(10,5,14,8,1);box(2,6.5f,22,20,2.5f);
                cut(1,12,10,13.5f,0);cut(14,12,23,13.5f,0);
            }
            case BED->{
                box(1,6,3.5f,20,1);box(2,12,23,17,1);box(20.5f,14,23,20,1);
                box(4.5f,8,10,11,1.4f);box(11,7,23,13,2);
            }
            case CAR->{
                box(2,9,22,18,3);box(3,15,7,21,1.5f);box(17,15,21,21,1.5f);
                line(2.5f,4,10,6,5,18,5,20,10);
                cut(4,12,8,14.5f,2);cut(16,12,20,14.5f,2);
            }
            case GAME->{
                path.moveTo(6,6);path.cubicTo(1,6,-1,22,4,20);
                path.lineTo(9,16);path.lineTo(15,16);path.lineTo(20,20);
                path.cubicTo(25,22,23,6,18,6);path.close();
                cut(4.5f,10,10,11.6f,1);cut(6.5f,8,8,13.6f,1);
                cut(15,10.5f,17.2f,12.7f,2);cut(17.5f,8,19.7f,10.2f,2);
            }
            case NFC->{box(2,2,22,22,5);cut(4,4,20,20,3);line(2,8,16,8,8,16,16,16,8);}
            case BLUETOOTH->line(2.2f,6,7,17.5f,17,11.5f,22,11.5f,2,17.5f,7,6,17);
            default->{}
        }
    }
    void render(Canvas canvas,float left,float top,float size,int color){
        paint.setColor(color);
        if(mask!=null){
            float scale=size*.83f/Math.max(mask.getWidth(),mask.getHeight());
            float w=mask.getWidth()*scale,h=mask.getHeight()*scale;
            float x=left+(size-w)*.5f,y=top+(size-h)*.5f;
            target.set(x,y,x+w,y+h);
            canvas.drawBitmap(mask,null,target,paint);
            return;
        }
        int save=canvas.save();
        canvas.translate(left,top);canvas.scale(size/24,size/24);
        canvas.drawPath(path,paint);canvas.restoreToCount(save);
    }
    @Override public void draw(Canvas canvas){
        Rect b=getBounds();render(canvas,b.left,b.top,Math.min(b.width(),b.height()),paint.getColor());
    }
    @Override public void setTint(int color){paint.setColor(color);}
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
