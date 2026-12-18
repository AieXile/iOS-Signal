package cn.aiexile.pui.networktext;
import android.graphics.*;

final class KeyMark {
    static final class Generation {
        private final Paint main=new Paint(Paint.ANTI_ALIAS_FLAG), small=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect bounds=new Rect();
        Generation(){
            main.setTypeface(Typeface.create(Typeface.DEFAULT,500,false));
            small.setTypeface(Typeface.create(Typeface.DEFAULT,650,false));
            small.setStrokeCap(Paint.Cap.ROUND);
        }
        // Main cap height is the reference for both suffixes. The A shares
        // the baseline and the plus is optically centered just below mid-cap.
        void draw(Canvas c,String label,float left,float centerY,float em,int color){
            if(label.length()<2)return;
            main.setTextSize(em);main.setColor(color);small.setColor(color);
            main.getTextBounds("5G",0,2,bounds);
            float height=bounds.height(),base=centerY-bounds.exactCenterY();
            c.drawText(label,0,2,left,base,main);
            if(label.length()!=3)return;
            float x=left+main.measureText(label,0,2)+.034f*em;
            if(label.charAt(2)=='A'){
                small.setTextSize(em*.72f);small.setTextScaleX(.90f);
                c.drawText("A",x,base,small);
            }else if(label.charAt(2)=='+'){
                float r=height*.245f,y=centerY+.05f*height;
                x+=r+.045f*height;
                small.setStrokeWidth(.113f*height);
                c.drawLine(x-r,y,x+r,y,small);c.drawLine(x,y-r,x,y+r,small);
            }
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
