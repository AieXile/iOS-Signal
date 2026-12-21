package io.github.aiexile.iossignal;
import android.graphics.*;

final class KeyMark {
    static final class Generation {
        private final Paint main=new Paint(Paint.ANTI_ALIAS_FLAG), small=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect bounds=new Rect();
        private static final class Apple {
            static final Path FOUR=RatGlyphs.four(), FIVE=RatGlyphs.five(), G=RatGlyphs.g(),
                A=RatGlyphs.a(), PLUS=RatGlyphs.plus();
        }
        Generation(){
            main.setTypeface(Typeface.create(Typeface.DEFAULT,500,false));
            small.setTypeface(Typeface.create(Typeface.DEFAULT,650,false));
            small.setTextScaleX(.90f);
        }
        private void glyph(Canvas c,Path p,float left,float bottom,float scale,float height){
            int saved=c.save();
            c.translate(left,bottom-height*scale);
            c.scale(scale,scale);
            c.drawPath(p,main);
            c.restoreToCount(saved);
        }
        void drawFitted(Canvas c,String label,float start,float width,float centerY,float d,int color,
                        float scale,boolean apple){
            if(label.length()<2)return;
            float em=13.1f*d*scale;
            main.setColor(color);small.setColor(color);
            main.setTextSize(em);small.setTextSize(.72f*em);
            main.getTextBounds(label,0,2,bounds);
            float height=apple?.741f*em:bounds.height();
            float unit=height/1518f, bottom=centerY+height*.5f;
            boolean four=label.charAt(0)=='4';
            float digit=(four?1203:1098)*unit;
            float pair=apple?digit+.06f*em+1345*unit:main.measureText(label,0,2);
            char suffix=label.length()==3?label.charAt(2):0;
            float side=.70f*height;
            float gap=.045f*em;
            float extra=suffix=='A'?(apple?1381*side/1443:small.measureText("A")):
                suffix=='+'?(apple?1141*side/1106:side):0;
            float left=start+4.1f*d;
            float sx=Math.min(1f,(width-4.1f*d-.4f*d*scale)/(pair+(extra==0?0:gap+extra)));
            if(!(sx>0))return;
            int save=c.save();
            try{
                c.scale(sx,1,left,centerY);
                if(apple){
                    glyph(c,four?Apple.FOUR:Apple.FIVE,left,bottom,unit,four?1443:1481);
                    glyph(c,Apple.G,left+digit+.06f*em,bottom,unit,1518);
                }else c.drawText(label,0,2,left,bottom-bounds.bottom,main);
                float x=left+pair+gap;
                if(suffix=='A'){
                    if(apple)glyph(c,Apple.A,x,bottom,side/1443,1443);
                    else c.drawText("A",x,bottom,small);
                }else if(suffix=='+'){
                    if(apple)glyph(c,Apple.PLUS,x,bottom,side/1106,1106);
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
