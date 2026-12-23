package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import static io.github.aiexile.iossignal.Tuning.Option.*;

final class Preview extends View {
    private android.os.Bundle state=new android.os.Bundle();
    private final java.util.List<Drawable> right=new java.util.ArrayList<>(),apps=new java.util.ArrayList<>();
    private Typeface marks,digits;
    void fonts(StatusFonts fonts,int ratWeight,int batteryWeight){
        marks=fonts.face(this,Protocol.AppleFont.RAT,ratWeight);
        digits=fonts.face(this,Protocol.AppleFont.BATTERY,batteryWeight);
    }
    private final Paint outsidePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    Tuning model;
    boolean inside,large,hide,merge,arrows,editing;
    boolean builtIn=true,notifications;
    int capsule;
    float notificationScale;
    private Drawable badge,previous;
    private Protocol.Symbol current=Protocol.Symbol.NONE;
    private boolean ios;
    private long changed;

    private Drawable image(String key){
        Bitmap bitmap=state.getParcelable(key,Bitmap.class);
        if(bitmap==null)return null;
        Drawable d=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap).mutate();
        d.setTint(foreground());
        return d;
    }
    private Drawable mark(Protocol.Symbol symbol,boolean preferGlyph){
        for(Protocol.ClockSlot s:Protocol.ClockSlot.values())if(s.glyph==symbol){
            if(!preferGlyph||!ClockGlyph.available(symbol)){
                Drawable d=image("slot"+s.bit);
                if(d!=null)return d;
            }
        }
        Drawable d=ClockGlyph.badge(symbol);
        d.setTint(foreground());
        return d;
    }
    void update(android.os.Bundle values,int mask,Protocol.Symbol custom,boolean focus,boolean capsules,
                boolean glyphs,boolean animate){
        state=values;
        capsule=capsules?state.getInt("capsule"):0;
        int active=state.getInt("slots");
        Protocol.Symbol mode=focus?Protocol.Symbol.valueOf(state.getString("focus","NONE")):Protocol.Symbol.NONE;
        Protocol.Symbol next=Protocol.ClockSlot.choose(active&mask,mode,custom);
        if(next!=current||ios!=glyphs){
            previous=badge;
            changed=animate&&android.animation.ValueAnimator.areAnimatorsEnabled()?android.os.SystemClock.uptimeMillis():0;
            current=next;ios=glyphs;
        }
        badge=next==Protocol.Symbol.NONE?null:mark(next,glyphs);
        apps.clear();right.clear();
        if(notifications)collect(apps,"app",8);
        collect(right,"other",6);
        for(Protocol.ClockSlot slot:Protocol.ClockSlot.values()){
            if((active&slot.bit)==0||slot.glyph==next||slot==Protocol.ClockSlot.ZEN&&mode!=Protocol.Symbol.NONE)continue;
            if(slot==Protocol.ClockSlot.LOCATION&&state.getBoolean("leftLocation")
                    &&Protocol.ClockSlot.replaceLeftLocation(mask,true,next!=Protocol.Symbol.NONE))continue;
            right.add(mark(slot.glyph,glyphs&&slot==Protocol.ClockSlot.LOCATION));
        }
        invalidate();
    }
    private void collect(java.util.List<Drawable> out,String prefix,int count){
        for(int i=0;i<count;i++){
            Drawable d=image(prefix+i);
            if(d==null)break;
            out.add(d);
        }
    }
    private void drawBadge(Canvas c,Drawable d,float x,float y,float size,float opacity){
        if(d==null||opacity<=0)return;
        int saved=c.save();
        c.translate(x,y-size/2);
        c.scale(size/100,size/100);
        d.setBounds(0,0,100,100);
        d.setAlpha(Math.round(255*opacity));
        d.draw(c);
        c.restoreToCount(saved);
    }
    final KeyMark.Generation generation=new KeyMark.Generation();
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); final KeyMark mark=new KeyMark();
    final ChargeMark bolt=new ChargeMark();
    private Palette palette(){return ((Screen)getContext()).appearance.getPalette();}
    int foreground(){return palette().getPreviewInk();}
    final Drawable absent=icon(R.drawable.stat_signal_signal_null_lte);
    private static final int[] single={
        R.drawable.stat_signal_signal_lte_single_0_os17,
        R.drawable.stat_signal_signal_lte_single_1_os17,
        R.drawable.stat_signal_signal_lte_single_2_os17,
        R.drawable.stat_signal_signal_lte_single_3_os17,
        R.drawable.stat_signal_signal_lte_single_4_os17};
    private static final int[] bars={
        R.drawable.stat_signal_lte_signal_stacked_primary_0,
        R.drawable.stat_signal_lte_signal_stacked_primary_1,
        R.drawable.stat_signal_lte_signal_stacked_primary_2,
        R.drawable.stat_signal_lte_signal_stacked_primary_3,
        R.drawable.stat_signal_lte_signal_stacked_primary_4};
    private static final int[] dots={
        R.drawable.stat_signal_lte_signal_stacked_secondary_0,
        R.drawable.stat_signal_lte_signal_stacked_secondary_1,
        R.drawable.stat_signal_lte_signal_stacked_secondary_2,
        R.drawable.stat_signal_lte_signal_stacked_secondary_3,
        R.drawable.stat_signal_lte_signal_stacked_secondary_4};
    private static final int[] wireless={
        R.drawable.stat_signal_wifi_signal_0_os17,
        R.drawable.stat_signal_wifi_signal_1_os17,
        R.drawable.stat_signal_wifi_signal_2_os17,
        R.drawable.stat_signal_wifi_signal_3_os17,
        R.drawable.stat_signal_wifi_signal_4_os17};
    private final android.util.SparseArray<Drawable> cache=new android.util.SparseArray<>();
    private Drawable level(int[] ids,int n){
        int id=ids[Math.min(4,n)];
        Drawable d=cache.get(id);
        if(d==null){d=icon(id);cache.put(id,d);}
        return d;
    }
    final Drawable body=icon(R.drawable.stat_battery_horizontal_bg);
    final Drawable glyph=icon(R.drawable.stat_charge_normal);
    private Drawable icon(int id){
        Drawable icon=ChargeMark.load(getResources(),id,null);
        if(icon!=null&&id!=R.drawable.stat_charge_normal)icon.setTint(foreground());
        return icon;
    }
    final RectF batteryRect=new RectF(0,-7.4f,29.4f,7.4f);
    private boolean inlineCharge(){return inside&&state.getBoolean("showPercent",true);}
    private void battery(Canvas c,int percent,boolean charging){
        String number=state.getBoolean("showPercent",true)?Integer.toString(percent):"";
        Drawable flash=charging?glyph:null;
        int save=c.save();

        if(!builtIn){
            paint.setColor(foreground());
            c.drawRoundRect(1,-7,28,7,2,2,paint);
            c.drawRect(28,-3,30,3,paint);
            paint.setColor(((Screen)getContext()).night?Color.BLACK:Color.WHITE);
            paint.setTextSize(11);paint.setTypeface(digits!=null?digits:Typeface.DEFAULT_BOLD);
            c.drawText(number,(inlineCharge()&&charging?11:14)-paint.measureText(number)/2,4,paint);
            if(flash!=null){
                flash.setTint(inlineCharge()?paint.getColor():foreground());
                ChargeMark.draw(c,flash,inlineCharge()?22:36,0,inlineCharge()?12:19);
            }
            c.restoreToCount(save);
            return;
        }
        body.setTint(((Screen)getContext()).night?0xff676a72:0xffabaeb4);ChargeMark.draw(c,body,14.7f,0,16);
        int clip=c.save();c.clipRect(0,-8,29.4f*percent/100f,8);
        body.setTint(charging?0xff12b644:((Screen)getContext()).night?0xff405477:0xff353941);ChargeMark.draw(c,body,14.7f,0,16);
        c.restoreToCount(clip);
        paint.setColor(Color.WHITE);paint.setTextSize(12.4f);paint.setTypeface(digits!=null?digits:Typeface.DEFAULT_BOLD);
        if(flash!=null)flash.setTint(Color.WHITE);
        if(!inlineCharge()||!bolt.inline(c,batteryRect,number,paint,flash)){
            c.drawText(number,13.25f-paint.measureText(number)/2,4.4f,paint);
            if(flash!=null){flash.setTint(foreground());ChargeMark.draw(c,flash,37,0,20);}
        }
        c.restoreToCount(save);
    }
    Preview(android.content.Context context){super(context);}
    @Override protected void onDraw(Canvas c){
        if(model==null)return;
        String time=state.getString("time","");
        int first=state.getInt("level0",-1),second=state.getInt("level1",-1);
        int strength=state.getInt("strength",-1),battery=state.getInt("battery",-1);
        boolean charging=state.getBoolean("charging"),wifi=state.getBoolean("wifi");
        boolean mobile=state.getBoolean("cell")&&!wifi&&!state.getBoolean("flight");
        String gen=state.getString("rat","");
        if(gen.isEmpty())gen=state.getString("network","");
        boolean big=mobile&&large&&!gen.isEmpty()&&first!=-2;
        boolean small=!hide&&!big&&!gen.isEmpty()&&first>=0;
        boolean roaming=!hide&&state.getBoolean("roaming");
        boolean vpn=state.getBoolean("vpn"),combined=vpn&&merge&&wifi&&strength>=0;
        boolean showWifi=wifi&&strength>=0;
        boolean hasBars=first!=-1||second!=-1;
        String traffic=arrows||!mobile?"":switch(state.getInt("traffic")){
            case 1 -> "↓";case 2 -> "↑";case 3 -> "↑↓";default -> "";
        };
        float signal=model.scale(SIGNAL),wire=model.scale(WIFI),power=model.scale(BATTERY);
        float size=model.get(SIZE)==0?13:model.dp(SIZE);
        int weight=model.get(WEIGHT);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT,weight==0?600:weight,false));
        paint.setTextSize(size);paint.setColor(foreground());
        float left=model.dp(LEFT),margin=model.dp(RIGHT);
        float timeWidth=paint.measureText(time);
        float labelGap=big?model.labelInset(100)/100f:0;
        float label=big?model.labelWidth(gen,100)/100f:0;
        float barsWidth=(hasBars?22:0)+(traffic.isEmpty()?0:7);
        float end=(barsWidth+label+(small||roaming?5:0))*signal;
        float wifiLeft=end+(end>0?5+model.dp(SIGNAL_WIFI):0);
        if(showWifi)end=wifiLeft+22*wire;
        float batteryLeft=end+(end>0?6+model.afterBattery(showWifi,big,1):0);
        float batteryWidth=!inlineCharge()&&charging?44:29.4f;
        String outside=state.getBoolean("percentOut")?battery+"%":"";
        float percentX=batteryWidth+3;
        if(!outside.isEmpty()){
            outsidePaint.setTextSize(12);
            outsidePaint.setColor(foreground());
            outsidePaint.setTypeface(digits!=null?digits:Typeface.DEFAULT);
            batteryWidth=percentX+outsidePaint.measureText(outside);
        }
        float icons=(battery>=0?batteryLeft+batteryWidth*power:end)
            +right.size()*16+(vpn&&!combined?16:0);
        float appSide=notificationScale>0?Math.min(30,size*notificationScale):12;
        float badgeWidth=badge==null?0:size+2;
        float leftExtras=badgeWidth+apps.size()*(appSide+1)+(capsule!=0?6:0);
        float span=Math.max(202,icons+timeWidth+left+margin+34+leftExtras)+Math.abs(model.iconsX());
        float iconHeight=18*Math.max(Math.max(power,wire),Math.max(signal,model.scale(RAT)))+2*Math.abs(model.iconsY())+4;
        float k=Math.min(getWidth()/span,getHeight()/Math.max(Math.max(34,iconHeight),Math.max(size,appSide)+Math.abs(model.dp(TOP)-model.dp(BOTTOM))+10));
        int base=c.save();
        c.translate(getWidth()/2f,getHeight()/2f);c.scale(k,k);
        float start=-span*.5f+12;
        if(editing&&(left>0||margin>0)){
            paint.setColor(palette().getMonochrome()?0x22808080:0x22779ade);
            c.drawRoundRect(start,-14,start+left+timeWidth+margin,14,4,4,paint);
            paint.setColor(foreground());
        }
        float center=Tuning.clockCenterY(model.dp(TOP),model.dp(BOTTOM));
        float timeEnd=start+left+timeWidth;
        if(capsule!=0){
            paint.setColor(capsule);
            c.drawRoundRect(start+left-5,center-size/2-3,timeEnd+5,center+size/2+3,size,size,paint);
            paint.setColor(Color.WHITE);
        }
        c.drawText(time,start+left,center-(paint.ascent()+paint.descent())*.5f,paint);
        float next=timeEnd+(capsule==0?2:8);
        float fade=Math.min(1f,(android.os.SystemClock.uptimeMillis()-changed)/210f);
        drawBadge(c,previous,next,center,size,1-fade);
        drawBadge(c,badge,next,center,size,fade);
        if(fade<1)postInvalidateOnAnimation();else previous=null;
        next+=badgeWidth+margin+2;
        for(Drawable d:apps){drawBadge(c,d,next,center,appSide,1);next+=appSide+1;}
        c.translate(span*.5f-12-icons+model.iconsX(),model.iconsY());
        for(Drawable d:right){drawBadge(c,d,0,0,14,1);c.translate(16,0);}
        if(vpn&&!combined){mark.draw(c,7,0,1.12f,foreground());c.translate(16,0);}
        paint.setColor(foreground());paint.setStyle(Paint.Style.FILL);
        int save=c.save();c.scale(signal,signal);
        if(small||roaming)c.translate(5,0);
        if(hasBars){
            if(first<0&&second<0)ChargeMark.draw(c,absent,11,0,18);
            else if(!builtIn){
                for(int i=0;i<4;i++){
                    paint.setAlpha(i<Math.max(0,first)?255:65);
                    c.drawRect(i*5,3-i*3,i*5+3,7,paint);
                }
                paint.setAlpha(255);
            }else if(second!=-1){
                ChargeMark.draw(c,first<0?icon(R.drawable.stat_signal_lte_signal_stacked_primary_noservice):level(bars,first),11,0,18);
                ChargeMark.draw(c,level(dots,Math.max(0,second)),11,0,18);
            }else ChargeMark.draw(c,level(single,first),11,0,18);
        }
        if(small||roaming){
            paint.setTextSize(7.1f);paint.setTypeface(Typeface.DEFAULT_BOLD);
            if(small){
                paint.setTextScaleX(8.8f/paint.measureText(gen));
                c.drawText(gen,-4,-2.3f,paint);paint.setTextScaleX(1);
            }
            if(roaming)c.drawText("R",-4,6,paint);
        }
        if(!traffic.isEmpty()){
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(6f);c.drawText(traffic,hasBars?21.6f:0,6,paint);
        }
        if(big)generation.drawFitted(c,gen,barsWidth+labelGap,label-labelGap,0,1,foreground(),model.labelScale(),marks);
        c.restoreToCount(save);
        if(battery>=0){
            save=c.save();c.translate(batteryLeft,0);c.scale(power,power);
            battery(c,battery,charging);
            if(!outside.isEmpty())c.drawText(outside,percentX,4.3f,outsidePaint);
            c.restoreToCount(save);
        }
        if(showWifi){
            c.translate(wifiLeft,0);c.scale(wire,wire);
            if(builtIn)ChargeMark.draw(c,level(wireless,strength),11.5f,0,17);
            else{
                paint.setColor(foreground());
                paint.setAlpha(65);c.drawArc(-3,-7,25,21,-133,86,true,paint);
                paint.setAlpha(255);
                float r=3+2.75f*strength;
                c.drawArc(11-r,7-r,11+r,7+r,-133,86,true,paint);
            }
            if(combined)mark.draw(c,18.5f,3.45f,1.15f,foreground());
        }
        c.restoreToCount(base);
    }
}
