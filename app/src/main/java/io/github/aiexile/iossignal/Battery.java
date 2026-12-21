package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.*;
import android.widget.ImageView;
import java.lang.reflect.*;
import java.util.*;

/** Keep each battery's state separate across status bar, shade and lock screen. */
final class Battery {
    private static final String UI="com.oplus.systemui.statusbar.pipeline.battery.ui.";
    final Method dispatch,drawContent,chargeChanged,iconChanged,bindCharge;
    private final Method getCharge,iconId;
    private final Field visible,percentIn,level,paint;
    private final Class<?> horizontal;
    private final ChargeMark mark=new ChargeMark();
    private final Map<ViewGroup,Slot> slots=new WeakHashMap<>();
    private boolean enabled,inside;
    private int bodyId,chargeId;
    private String lastError="";
    private static final class Slot {
        boolean hidden,posted;
        Object chargeModel;
        int lastId;
        Drawable glyph;
        final InlineCharge inline=new InlineCharge();
    }
    private static Field field(Class<?> type,String name,Class<?> expected)throws Exception{
        Field f=type.getDeclaredField(name);
        if(f.getType()!=expected||Modifier.isStatic(f.getModifiers()))throw new NoSuchFieldException(name);
        f.setAccessible(true);return f;
    }
    Battery(ClassLoader cl)throws Exception{
        Class<?> meter=Match.owner(cl,UI+"view.StatBatteryMeterView").asSubclass(ViewGroup.class);
        Class<?> model=Match.owner(cl,UI+"model.ChargeIcon");
        Class<?> icon=Match.owner(cl,UI+"model.StatBatteryIcon");
        horizontal=Match.owner(cl,UI+"drawable.HorizontalBatteryContentDrawable").asSubclass(Drawable.class);
        getCharge=Match.instance(meter,true,"getBatteryCharge",model);
        iconId=Match.instance(model,true,"getIconId",int.class);
        visible=field(model,"isVisible",boolean.class);
        percentIn=field(horizontal,"isShowPercentIn",boolean.class);
        level=field(horizontal,"levelString",String.class);
        paint=field(horizontal,"percentInPaint",Paint.class);
        dispatch=Match.instance(meter,true,"dispatchDraw",void.class,Canvas.class);
        chargeChanged=Match.instance(meter,true,"setBatteryCharge",void.class,model);
        iconChanged=Match.instance(meter,true,"setBatteryIcon",void.class,icon);
        Class<?> binder=Match.owner(cl,UI+"binder.BatteryViewBinder");
        bindCharge=binder.getDeclaredMethod("bind$updateChargingView",ImageView.class,meter,model);
        if(!Modifier.isStatic(bindCharge.getModifiers())||bindCharge.getReturnType()!=void.class)
            throw new NoSuchMethodException("bind$updateChargingView");
        drawContent=Match.instance(horizontal,true,"drawContent",void.class,Canvas.class,RectF.class);
    }
    void start(boolean value){enabled=true;setInside(value);}
    void setInside(boolean value){
        inside=value;
        for(ViewGroup host:new ArrayList<>(slots.keySet()))if(host!=null)changed(host);
    }
    void updateCharge(ViewGroup host,Object model){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        // ColorOS binds the external view before calling setBatteryCharge.
        // The initial bind can also precede the first setter by several frames.
        slots.computeIfAbsent(host,k->new Slot()).chargeModel=model;
        changed(host);
    }
    private Object model(ViewGroup host,Slot slot)throws Exception{
        return slot.chargeModel!=null?slot.chargeModel:getCharge.invoke(host);
    }
    void changed(ViewGroup host){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        Slot slot=slots.computeIfAbsent(host,k->new Slot());
        // The binder can make the external icon visible again before layout.
        if(slot.hidden||inside)sync(host,slot);
        else slot.inline.reset();
        if(bodyId!=0){
            View body=host.findViewById(bodyId);
            if(body!=null)body.invalidate();
        }
        host.invalidate();
    }
    private void schedule(ViewGroup host,Slot slot){
        if(slot.posted||!host.isAttachedToWindow())return;
        slot.posted=true;
        host.post(()->{slot.posted=false;if(host.isAttachedToWindow())changed(host);});
    }
    private int resource(ViewGroup host,Object model)throws Exception{
        if(model==null||!visible.getBoolean(model))return 0;
        int id=(int)iconId.invoke(model);
        if(id==0)return 0;
        String name=host.getResources().getResourceEntryName(id);
        return switch(name){
            case "stat_charge_normal","stat_charge_super_vooc","stat_charge_wireless_normal","stat_charge_wireless_vooc" -> id;
            default -> 0;
        };
    }
    void preview(android.content.Intent out){
        for(var entry:slots.entrySet()){
            ViewGroup host=entry.getKey();
            if(host==null||!host.isShown()||host.getAlpha()==0)continue;
            try{
                int id=bodyId!=0?bodyId:host.getResources().getIdentifier("battery_icon_view","id",Protocol.SYSTEM);
                if(!(host.findViewById(id) instanceof ImageView image)||!image.isShown())continue;
                Drawable content=image.getDrawable();
                if(!horizontal.isInstance(content))continue;
                String text=(String)level.get(content);
                if(text!=null&&text.matches("[0-9]{1,3}%?")){
                    int percent=Integer.parseInt(text.replace("%",""));
                    if(percent<=100)out.putExtra("battery",percent);
                }
                out.putExtra("showPercent",percentIn.getBoolean(content));
                Object status=model(host,entry.getValue());
                if(status!=null)out.putExtra("charging",visible.getBoolean(status));
                return;
            }catch(Exception ignored){}
        }
    }
    void observe(ViewGroup host){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        Slot slot=slots.computeIfAbsent(host,k->new Slot());
        // Run before dispatchDraw visits either child. Posting this check lets
        // a system visibility change leak through for one transition frame.
        if(inside||slot.hidden)sync(host,slot);
    }
    private void sync(ViewGroup host,Slot slot){
        if(bodyId==0||chargeId==0){
            bodyId=host.getResources().getIdentifier("battery_icon_view","id",Protocol.SYSTEM);
            chargeId=host.getResources().getIdentifier("battery_charge_icon","id",Protocol.SYSTEM);
            if(bodyId==0||chargeId==0){lastError="电池子视图未匹配";return;}
        }
        if(!(host.findViewById(chargeId) instanceof ImageView charge))return;
        boolean charging=false;
        try{
            Object model=model(host,slot);
            charging=model!=null&&visible.getBoolean(model);
            int id=resource(host,model);
            View body=host.findViewById(bodyId);
            Drawable content=body instanceof ImageView image?image.getDrawable():null;
            // Match draw()'s ownership checks before suppressing the system view.
            boolean eligible=inside&&id!=0&&horizontal.isInstance(content)&&percentIn.getBoolean(content)
                    &&body.getParent()==host&&content.getCallback()==body;
            if(!eligible)slot.inline.reset();
            boolean hide=eligible&&slot.inline.shouldHide(content,id);
            // SystemUI owns the entire external ImageView, including glyph and tint.
            if(hide){
                if(charge.getVisibility()==View.VISIBLE){slot.hidden=true;charge.setVisibility(View.GONE);}
            }else restore(slot,charge,charging);
        }catch(Throwable error){
            lastError=Match.reason(error);slot.inline.reset();
            restore(slot,charge,charging);
        }
    }
    private static void restore(Slot slot,ImageView charge,boolean charging){
        if(slot.hidden&&charging&&charge.getVisibility()==View.GONE)charge.setVisibility(View.VISIBLE);
        slot.hidden=false;
    }
    boolean draw(Drawable content,Canvas canvas,RectF rect){
        if(!enabled||!inside||Looper.myLooper()!=Looper.getMainLooper()
            ||!(content.getCallback() instanceof ImageView body)||body.getId()!=bodyId
            ||!(body.getParent() instanceof ViewGroup host)||body.getDrawable()!=content)return false;
        Slot slot=slots.get(host);
        if(slot==null||!(host.findViewById(chargeId) instanceof ImageView charge))return false;
        // On recovery the external child may already be in this frame. Validate
        // now and switch both children together on the next traversal.
        boolean external=charge.getVisibility()==View.VISIBLE;
        boolean ready=false;
        int id=0;
        try{
            id=resource(host,model(host,slot));
            if(id==0||!percentIn.getBoolean(content))return false;
            if(slot.lastId!=id||slot.glyph==null){
                // Resolve the same SystemUI resource as the binder, including its
                // active overlay. Never mutate the external ImageView's drawable.
                slot.glyph=ChargeMark.load(host.getResources(),id,host.getContext().getTheme());
                slot.lastId=id;
            }
            ready=mark.inline(external?null:canvas,rect,(String)level.get(content),(Paint)paint.get(content),slot.glyph);
        }catch(Throwable error){lastError=Match.reason(error);}
        slot.inline.record(content,id,ready);
        if(ready?external:slot.hidden)schedule(host,slot);
        return ready&&!external;
    }
    String report(){
        int count=0;
        for(Slot s:slots.values())if(s.hidden)count++;
        return "电池视图="+slots.size()+"  内置绘制="+count+(lastError.isEmpty()?"":"  "+lastError);
    }
}
