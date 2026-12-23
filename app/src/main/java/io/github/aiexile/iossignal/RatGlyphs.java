package io.github.aiexile.iossignal;

import android.graphics.*;

// Measure the actual outlines at the selected weight, including the + and A suffixes.
final class RatGlyphs {
    static final float EM=2048f;
    record Glyph(Path path,float left,float bottom,float width,float height){}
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
        plus=glyph(paint,"+");
        // The A is drawn at 70% cap height. Compensate its thinner strokes on
        // the bundled font's weight axis before caching the smaller outline.
        int aWeight=Math.min(1000,Math.round(face.getWeight()*1.38f));
        paint.setFontVariationSettings("'wght' "+aWeight);
        a=glyph(paint,"A");
    }
    static Glyph glyph(Paint paint,String text){
        Path path=new Path();
        paint.getTextPath(text,0,text.length(),0,0,path);
        RectF bounds=new RectF();
        path.computeBounds(bounds,true);
        path.offset(-bounds.left,-bounds.top);
        return new Glyph(path,bounds.left,bounds.bottom,bounds.width(),bounds.height());
    }
}
