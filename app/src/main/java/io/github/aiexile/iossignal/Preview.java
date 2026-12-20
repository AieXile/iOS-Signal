package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import static io.github.aiexile.iossignal.Tuning.Option.*;

final class Preview extends View {
    int scene;
    final Tuning model;
    private final Panel panel;
    private final android.content.SharedPreferences prefs;
    private boolean option(String name,android.widget.Switch control,boolean initial){
        return control!=null?control.isChecked():prefs==null?initial:prefs.getBoolean(name,initial);
    }
    final KeyMark.Generation generation=new KeyMark.Generation();
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); final KeyMark mark=new KeyMark();
    final ChargeMark bolt=new ChargeMark();
    int foreground(){return ((Screen)getContext()).ink;}
    final Drawable absent=icon(R.drawable.stat_signal_signal_null_lte);
    final Drawable bars=icon(R.drawable.stat_signal_lte_signal_stacked_primary_4);
    final Drawable dots=icon(R.drawable.stat_signal_lte_signal_stacked_secondary_4);
    final Drawable wifi=icon(R.drawable.stat_signal_wifi_signal_4_os17);
    final Drawable body=icon(R.drawable.stat_battery_horizontal_bg);
    final Drawable glyph=icon(R.drawable.stat_charge_normal);
    private Drawable icon(int id){
        Drawable icon=ChargeMark.load(getResources(),id,null);
        if(icon!=null&&id!=R.drawable.stat_charge_normal)icon.setTint(foreground());
        return icon;
    }
    final RectF batteryRect=new RectF(0,-7.4f,29.4f,7.4f);
    private void battery(Canvas c,float left){
        int save=c.save();
        c.translate(left,0);
        body.setTint(((Screen)getContext()).night?0xff676a72:0xffabaeb4);ChargeMark.draw(c,body,14.7f,0,16);
        int clip=c.save();c.clipRect(0,-8,18.2f,8);
        body.setTint(((Screen)getContext()).night?0xff405477:0xff353941);ChargeMark.draw(c,body,14.7f,0,16);
        c.restoreToCount(clip);
        paint.setColor(Color.WHITE);paint.setTextSize(12.4f);paint.setTypeface(Typeface.DEFAULT_BOLD);
        if(glyph!=null)glyph.setTint(Color.WHITE);
        if(!option("inside",panel==null?null:panel.inside,false)||!bolt.inline(c,batteryRect,"67",paint,glyph)){
            c.drawText("67",13.25f-paint.measureText("67")/2,4.4f,paint);
            if(glyph!=null){glyph.setTint(foreground());ChargeMark.draw(c,glyph,37,0,20);}
        }
        c.restoreToCount(save);
    }
    Preview(android.content.Context context,Tuning model,android.content.SharedPreferences prefs){
        super(context);
        this.model=model;this.panel=context instanceof Panel p?p:null;this.prefs=prefs;
    }
    protected void onDraw(Canvas c){
        if(panel!=null&&(panel.hide==null||panel.merge==null))return;
        boolean unavailable=scene>=8;
        boolean cell=scene==2||scene==3||scene>=5&&scene<=7||scene==9||scene==11,big=cell&&!unavailable&&option("large",panel==null?null:panel.large,true);
        boolean h=unavailable||option("hide",panel==null?null:panel.hide,true)||big,m=option("merge",panel==null?null:panel.merge,true),demoVpn=scene==0;
        String gen=switch(scene){case 3->"4G";case 5->"4G+";case 6->"5G+";case 7->"5GA";default->"5G";};
        boolean separate=demoVpn&&!m;
        boolean showArrows=!unavailable&&!option("arrows",panel==null?null:panel.arrows,true)&&(cell||scene==4);
        float signal=model.scale(SIGNAL),wireless=model.scale(WIFI),power=model.scale(BATTERY);
        float size=model.get(SIZE)==0?13:model.dp(SIZE);
        int weight=model.get(WEIGHT);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT,weight==0?600:weight,false));
        paint.setTextSize(size);paint.setColor(foreground());
        float left=model.dp(LEFT),right=model.dp(RIGHT);
        float timeWidth=paint.measureText("18:40");
        float labelGap=big?Math.max(-3.6f*signal,model.dp(SIGNAL_RAT)):0;
        float end=(cell?(big?(gen.length()>2?58:48):22):22)*signal+labelGap;
        float wifiLeft=end+5+model.dp(SIGNAL_WIFI);
        if(!cell)end=wifiLeft+22*wireless;
        float batteryLeft=end+6+model.afterBattery(!cell,big,1);
        float icons=batteryLeft+(option("inside",panel==null?null:panel.inside,false)?29.4f:43)*power+(showArrows?6:0)*signal+(separate?16:0)+(h?0:4);
        float span=Math.max(190,icons+timeWidth+left+right+34);
        float k=Math.min(getWidth()/span,getHeight()/Math.max(42,size+Math.abs(model.dp(TOP)-model.dp(BOTTOM))+6));
        int base=c.save();
        c.translate(getWidth()/2f,getHeight()/2f);c.scale(k,k);
        float start=-span*.5f+12;
        if(panel!=null&&model!=panel.tuning&&(left>0||right>0)){
            paint.setColor(0x22779ade);
            c.drawRoundRect(start,-14,start+left+timeWidth+right,14,4,4,paint);
            paint.setColor(foreground());
        }
        c.drawText("18:40",start+left,(model.dp(TOP)-model.dp(BOTTOM)-paint.ascent()-paint.descent())*.5f,paint);
        float x=Math.max(start+timeWidth+left+right+8,span*.5f-12-icons);
        c.translate(x+(h?0:4),0);
        if(separate){mark.draw(c,h?5:2,0,1.12f,foreground());c.translate(16,0);}
        paint.setColor(foreground());paint.setStyle(Paint.Style.FILL);
        int save=c.save();c.scale(signal,signal);
        if(unavailable)ChargeMark.draw(c,absent,11,0,18);
        else{
            ChargeMark.draw(c,bars,11,0,18);
            ChargeMark.draw(c,dots,11,0,18);
        }
        if(!h){
            paint.setTextSize(7.1f);paint.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
            paint.setTextScaleX(8.8f/paint.measureText(gen));
            c.drawText(gen,-4,-2.3f,paint);paint.setTextScaleX(1);
        }
        if(showArrows){
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(6f);c.drawText("↑↓",21.6f,6,paint);
        }
        if(big)generation.draw(c,gen,28+labelGap/signal,0,14.4f,foreground());
        c.restoreToCount(save);
        if(showArrows)c.translate(6*signal,0);
        save=c.save();c.translate(batteryLeft,0);c.scale(power,power);
        battery(c,0);
        c.restoreToCount(save);
        if(!cell){
            c.translate(wifiLeft,0);c.scale(wireless,wireless);
            ChargeMark.draw(c,wifi,11.5f,0,17);
            if(m&&demoVpn)mark.draw(c,18.5f,3.45f,1.15f,foreground());
        }
        c.restoreToCount(base);
    }
}
