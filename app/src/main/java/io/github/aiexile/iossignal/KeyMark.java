package io.github.aiexile.iossignal;
import android.graphics.*;

final class KeyMark {
    static final class Generation {
        private final Paint main=new Paint(Paint.ANTI_ALIAS_FLAG), small=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect bounds=new Rect();
        private RatGlyphs marks;
        private Typeface lastFace;
        private float fitted;
        private long drawnAt;
        String report(){
            if(drawnAt==0)return "未绘制";
            return "上次绘制距今="+(android.os.SystemClock.elapsedRealtime()-drawnAt)+"ms 横向适配="+fitted+
                (lastFace==null?" 系统文字 "+LayoutReport.paint(main)+" 后缀 "+LayoutReport.paint(small):
                    " 字形路径 "+LayoutReport.face(lastFace)+" 字号="+main.getTextSize());
        }
        Generation(){
            main.setTypeface(Typeface.create(Typeface.DEFAULT,500,false));
            small.setTypeface(Typeface.create(Typeface.DEFAULT,650,false));
            small.setTextScaleX(.90f);
        }
        private void glyph(Canvas c,RatGlyphs.Glyph glyph,float left,float bottom,float scale){
            int saved=c.save();
            c.translate(left,bottom-glyph.height()*scale);
            c.scale(scale,scale);
            c.drawPath(glyph.path(),main);
            c.restoreToCount(saved);
        }
        void drawFitted(Canvas c,String label,float start,float width,float centerY,float d,int color,
                        float scale,Typeface face){
            if(label.length()<2)return;
            boolean apple=face!=null;
            if(apple&&(marks==null||marks.face!=face))marks=new RatGlyphs(face);
            float em=13.1f*d*scale;
            main.setColor(color);small.setColor(color);
            main.setTextSize(em);small.setTextSize(.72f*em);
            main.getTextBounds(label,0,2,bounds);
            float unit=em/RatGlyphs.EM;
            float height=apple?marks.g.height()*unit:bounds.height(), bottom=centerY+height*.5f;
            RatGlyphs.Glyph digit=apple?(label.charAt(0)=='4'?marks.four:marks.five):null;
            float pair=apple?(digit.width()+marks.g.width())*unit+.06f*em:main.measureText(label,0,2);
            char suffix=label.length()==3?label.charAt(2):0;
            float side=.70f*height;
            float gap=.045f*em;
            float extra=suffix=='A'?(apple?marks.a.width()*side/marks.a.height():small.measureText("A")):
                suffix=='+'?(apple?marks.plus.width()*side/marks.plus.height():side):0;
            float left=start+4.1f*d;
            float sx=Math.min(1f,(width-4.1f*d-.4f*d*scale)/(pair+(extra==0?0:gap+extra)));
            if(!(sx>0))return;
            fitted=sx;
            lastFace=face;
            drawnAt=android.os.SystemClock.elapsedRealtime();
            int save=c.save();
            try{
                c.scale(sx,1,left,centerY);
                if(apple){
                    glyph(c,digit,left,bottom,unit);
                    glyph(c,marks.g,left+digit.width()*unit+.06f*em,bottom,unit);
                }else c.drawText(label,0,2,left,bottom-bounds.bottom,main);
                float x=left+pair+gap;
                if(suffix=='A'){
                    if(apple)glyph(c,marks.a,x,bottom,side/marks.a.height());
                    else c.drawText("A",x,bottom,small);
                }else if(suffix=='+'){
                    if(apple)glyph(c,marks.plus,x,bottom,side/marks.plus.height());
                    else{
                        float inset=side*.36f;
                        c.drawRect(x+inset,bottom-side,x+side-inset,bottom,small);
                        c.drawRect(x,bottom-side+inset,x+side,bottom-inset,small);
                    }
                }
            }finally{c.restoreToCount(save);}
        }
    }
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    KeyMark() {
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStyle(Paint.Style.STROKE);
    }
    // Units are dp. The ring and teeth sit in the open corner under the outer arc.
    void draw(Canvas c, float x, float y, float dp, int tint) {
        int saved = c.save();
        try {
            c.translate(x,y);
            c.scale(dp,dp);
            c.rotate(-43f);
            pen.setColor(tint);
            pen.setStrokeWidth(1.34f);
            c.drawCircle(2.18f,0,1.72f,pen);
            c.drawLine(.55f,0,-4.1f,0,pen);
            c.drawLine(-4.1f,0,-4.1f,1.55f,pen);
            c.drawLine(-2.14f,0,-2.14f,1.1f,pen);
        } finally { c.restoreToCount(saved); }
    }
}
