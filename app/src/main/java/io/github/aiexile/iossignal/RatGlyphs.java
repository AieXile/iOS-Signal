package io.github.aiexile.iossignal;

import android.graphics.*;

// Measure the actual outlines at the selected weight, including the + and A suffixes.
final class RatGlyphs {
    static final float EM=2048f;
    record Glyph(Path path,float width,float height){}
    final Typeface face;
    final Glyph four,five,g,a,plus;

    RatGlyphs(Typeface face){
        this.face=face;
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(face);
        paint.setTextSize(EM);
        four=glyph(paint,"4");
        five=glyph(paint,"5");
        g=glyph(paint,"G");
        a=glyph(paint,"A");
        plus=glyph(paint,"+");
    }
    private static Glyph glyph(Paint paint,String text){
        Path path=new Path();
        paint.getTextPath(text,0,1,0,0,path);
        RectF bounds=new RectF();
        path.computeBounds(bounds,true);
        path.offset(-bounds.left,-bounds.top);
        return new Glyph(path,bounds.width(),bounds.height());
    }
}
