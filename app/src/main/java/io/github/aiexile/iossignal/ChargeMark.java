package io.github.aiexile.iossignal;

import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Lay out the current SystemUI charging resource, never a second copy of its path. */
final class ChargeMark {
    private final Rect bounds=new Rect();
    private final Paint digits=new Paint();

    static Drawable load(Resources res,int id,Resources.Theme theme){
        Drawable icon=res.getDrawable(id,theme);
        if(icon==null||icon.getIntrinsicWidth()<=0||icon.getIntrinsicHeight()<=0)return null;
        icon=icon.mutate();
        icon.setTint(Color.WHITE);
        icon.setBounds(0,0,icon.getIntrinsicWidth(),icon.getIntrinsicHeight());
        return icon;
    }

    static void draw(Canvas c,Drawable icon,float x,float y,float height){
        float scale=height/icon.getIntrinsicHeight();
        int saved=c.save();
        try{
            c.translate(x,y);
            c.scale(scale,scale);
            c.translate(-icon.getIntrinsicWidth()*.5f,-icon.getIntrinsicHeight()*.5f);
            icon.draw(c);
        }finally{c.restoreToCount(saved);}
    }

    // A null canvas checks the layout without painting over a visible external bolt.
    boolean inline(Canvas c,RectF rect,String text,Paint systemPaint,Drawable icon){
        if(icon==null||text==null||text.isEmpty()||text.length()>3||systemPaint==null)return false;
        digits.set(systemPaint);digits.setXfermode(null);digits.setColorFilter(null);
        digits.setShader(null);digits.setColor(Color.WHITE);digits.setStyle(Paint.Style.FILL);
        digits.setTextAlign(Paint.Align.LEFT);digits.setAntiAlias(true);
        digits.getTextBounds(text,0,text.length(),bounds);
        if(bounds.isEmpty())return false;
        float h=rect.height(),w=rect.width()*.90f;
        // Include the viewBox padding and leave room for wider wireless icons.
        float ratio=(float)icon.getIntrinsicWidth()/icon.getIntrinsicHeight();
        float iconHeight=Math.min(h,h*.83f/ratio);
        float inkWidth=iconHeight*ratio*(ratio>.8f?.90f:.69f);
        float scale=Protocol.digitScale(w,h,bounds.width(),bounds.height(),inkWidth);
        if(scale<=0)return false;
        if(c==null)return true;
        float gap=h*.065f;
        float left=rect.left+(w-bounds.width()*scale-gap-inkWidth)*.5f;
        draw(c,icon,left+bounds.width()*scale+gap+inkWidth*.5f,rect.centerY(),iconHeight);
        int save=c.save();
        try{
            c.translate(left,rect.centerY());c.scale(scale,scale);
            c.drawText(text,-bounds.left,-bounds.exactCenterY(),digits);
        }finally{c.restoreToCount(save);}
        return true;
    }
}
