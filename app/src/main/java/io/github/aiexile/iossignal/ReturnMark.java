package io.github.aiexile.iossignal;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import static io.github.aiexile.iossignal.ReturnPolicy.Option.*;

/** Shared geometry for the settings preview and the status bar overlay. */
final class ReturnMark {
    private final TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow=new Path();
    private float height,span,space,offset,travel;
    private String label="";
    private int width;

    void style(View host,StatusFonts fonts,boolean apple,int[] options){
        float d=host.getResources().getDisplayMetrics().density;
        float size=options[SIZE.ordinal()]*d;
        text.setTextSize(size);
        text.setTypeface(fonts.returnFace(host,options[WEIGHT.ordinal()],apple));
        offset=options[OFFSET.ordinal()]*d;
        travel=4*d;
        height=size*.62f*options[ARROW.ordinal()]/100f;
        span=height*1.04f;
        space=size*.34f;
        arrow.rewind();
        // A short rounded tip and a nearly straight back, symmetric around the text centre.
        arrow.moveTo(.06f*span,-.083f*height);
        arrow.lineTo(.862f*span,-.486f*height);
        arrow.cubicTo(.94f*span,-.525f*height,span,-.485f*height,span,-.402f*height);
        arrow.lineTo(span,.402f*height);
        arrow.cubicTo(span,.485f*height,.94f*span,.525f*height,.862f*span,.486f*height);
        arrow.lineTo(.06f*span,.083f*height);
        arrow.cubicTo(-.02f*span,.043f*height,-.02f*span,-.043f*height,.06f*span,-.083f*height);
        arrow.close();
    }
    float centerY(float center,float clockSize){
        return center+(clockSize-text.getTextSize())*.36f+offset;
    }
    int cornerInset(int cx,int cy,int radius,float center,float clockSize){
        float y=centerY(center,clockSize);
        int tip=ReturnPolicy.cornerEdge(cx,cy,radius,y-height*.5f);
        int letters=ReturnPolicy.cornerEdge(cx,cy,radius,y-text.getTextSize()*.6f);
        return Math.max(tip,letters-(int)(span+space));
    }
    int measure(String name,int available,float density,int gapDp){
        float gap=gapDp*density;
        float room=Math.min(64*density,available-gap-span-space);
        label=room>=text.getTextSize()*2?TextUtils.ellipsize(name,text,room,TextUtils.TruncateAt.END).toString():"";
        width=(int)Math.ceil(span+(label.isEmpty()?0:space+text.measureText(label))+gap);
        return width<=available?width:0;
    }
    void draw(Canvas canvas,float x,float center,float clockSize,int color,int reserved,float alpha){
        if(reserved<=0||alpha<=0)return;
        int ink=Color.argb(Math.round(Color.alpha(color)*alpha),Color.red(color),Color.green(color),Color.blue(color));
        text.setColor(ink);
        fill.setColor(ink);
        float y=centerY(center,clockSize);
        int save=canvas.save();
        try{
            canvas.clipRect(x,0,x+reserved,canvas.getHeight());
            canvas.translate(x-(1-alpha)*travel,y);
            canvas.drawPath(arrow,fill);
            if(!label.isEmpty())canvas.drawText(label,span+space,-(text.ascent()+text.descent())*.5f,text);
        }finally{canvas.restoreToCount(save);}
    }
}
