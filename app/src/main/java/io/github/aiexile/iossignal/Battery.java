package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.*;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.*;
import java.util.*;
import static io.github.aiexile.iossignal.Protection.Feature.BATTERY;

/** Keep each battery's state separate across status bar, shade and lock screen. */
final class Battery {
    private static final String UI="com.oplus.systemui.statusbar.pipeline.battery.ui.";
    final Method dispatch,drawContent,chargeChanged,iconChanged,bindCharge;
    private final Method getCharge,iconId;
    private final Field visible,percentIn,level,paint;
    private final Class<?> horizontal;
    private final ChargeMark mark=new ChargeMark();
    private final Map<ViewGroup,Slot> slots=new WeakHashMap<>();
    private boolean enabled,inside,measurementFailed;
    private int digitWeight;
    private final StatusFonts fonts;
    private final Map<Drawable,Typeface> originalFaces=new WeakHashMap<>();
    private Method measureDigits;
    private Typeface digits;
    private int bodyId,chargeId,percentId;
    private final Map<TextView,Typeface> externalFaces=new WeakHashMap<>();
    private String lastError="";
    private static final class Slot {
        boolean hidden,posted;
        Object chargeModel;
        int lastId;
        Drawable glyph;
        final InlineCharge inline=new InlineCharge();
        final Protection.Layout changes=new Protection.Layout();
    }
    private static Field field(Class<?> type,String name,Class<?> expected)throws Exception{
        Field f=type.getDeclaredField(name);
        if(f.getType()!=expected||Modifier.isStatic(f.getModifiers()))throw new NoSuchFieldException(name);
        f.setAccessible(true);return f;
    }
    Battery(ClassLoader cl,StatusFonts fonts)throws Exception{
        this.fonts=fonts;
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
        // A missing measurement method must not disable the charging icon hook.
        try{measureDigits=Match.instance(horizontal,true,"updatePercentInTextBounds",void.class);}
        catch(NoSuchMethodException legacy){
            // ColorOS 16 updates textRect inside its typeface setter.
            try{measureDigits=Match.instance(horizontal,true,"setFontTypeface",void.class,Typeface.class);}
            catch(NoSuchMethodException unavailable){ModuleLog.error("电量测量接口",unavailable);lastError="电量文字测量接口未匹配";}
        }
        if(measureDigits!=null)measureDigits.setAccessible(true);
    }
    private void setDigits(Drawable content,Paint pen,Typeface face)throws ReflectiveOperationException{
        if(measureDigits.getParameterCount()==1)measureDigits.invoke(content,face);
        else{
            pen.setTypeface(face);
            measureDigits.invoke(content);
        }
    }
    void start(boolean value,int weight){enabled=true;settings(value,weight);}
    void stop(){
        if(!enabled)return;
        try{settings(false,0);}
        finally{enabled=false;}
    }
    void settings(boolean value,int weight){
        if(!enabled)return;
        inside=value;
        if(weight!=digitWeight){
            // Restore the true system face before storing a different SF Pro instance.
            for(var entry:externalFaces.entrySet()){
                TextView view=entry.getKey();
                if(view!=null&&view.getTypeface()==digits)view.setTypeface(entry.getValue());
            }
            externalFaces.clear();
            restoreDigits();
            digitWeight=weight;
            digits=null;
            measurementFailed=false;
        }
        for(ViewGroup host:new ArrayList<>(slots.keySet()))if(host!=null)changed(host);
    }
    void updateCharge(ViewGroup host,Object model){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        // ColorOS binds the external view before calling setBatteryCharge.
        // The initial bind can also precede the first setter by several frames.
        slots.computeIfAbsent(host,k->new Slot()).chargeModel=model;
        try{
            boolean shown=model!=null&&visible.getBoolean(model);
            ModuleLog.event("充电","显示="+shown+" 类型="+(shown?(int)iconId.invoke(model):0)+" 内置="+inside);
        }catch(ReflectiveOperationException|RuntimeException e){ModuleLog.error("充电采样",e);}
        changed(host);
    }
    private Object model(ViewGroup host,Slot slot)throws Exception{
        return slot.chargeModel!=null?slot.chargeModel:getCharge.invoke(host);
    }
    void changed(ViewGroup host){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        Slot slot=slots.computeIfAbsent(host,k->new Slot());
        prepare(host);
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
        slot.changes.changed(BATTERY);
        host.post(()->{
            slot.posted=false;
            try{if(host.isAttachedToWindow())changed(host);}
            catch(RuntimeException|LinkageError e){BATTERY.error("电池刷新",e);}
        });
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
                if(!(host.findViewById(bodyId) instanceof ImageView image)||!image.isShown())continue;
                View outside=host.findViewById(percentId);
                boolean external=outside instanceof TextView&&outside.isShown();
                out.putExtra("percentOut",external);
                Drawable content=image.getDrawable();
                if(!horizontal.isInstance(content)){
                    if(external){out.putExtra("showPercent",false);return;}
                    continue;
                }
                String text=(String)level.get(content);
                if(text!=null&&text.matches("[0-9]{1,3}%?")){
                    int percent=Integer.parseInt(text.replace("%",""));
                    if(percent<=100)out.putExtra("battery",percent);
                }
                out.putExtra("showPercent",!external&&percentIn.getBoolean(content));
                Object status=model(host,entry.getValue());
                if(status!=null)out.putExtra("charging",visible.getBoolean(status));
                return;
            }catch(Exception ignored){ModuleLog.error("电量预览",ignored);}
        }
    }
    void observe(ViewGroup host){
        if(!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
        Slot slot=slots.computeIfAbsent(host,k->new Slot());
        prepare(host);
        // Run before dispatchDraw visits either child. Posting this check lets
        // a system visibility change leak through for one transition frame.
        if(inside||slot.hidden)sync(host,slot);
    }
    private void sync(ViewGroup host,Slot slot){
        if(bodyId==0||chargeId==0){lastError="电池子视图未匹配";return;}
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
            boolean previousHidden=slot.hidden;
            boolean hide=eligible&&slot.inline.shouldHide(content,id);
            // SystemUI owns the entire external ImageView, including glyph and tint.
            if(hide){
                if(charge.getVisibility()==View.VISIBLE){slot.hidden=true;charge.setVisibility(View.GONE);}
            }else restore(slot,charge,charging);
            if(previousHidden!=slot.hidden)ModuleLog.event("内置充电","接管外置图标="+slot.hidden);
        }catch(Throwable error){BATTERY.error("充电布局",error);
            lastError=Match.reason(error);slot.inline.reset();
            restore(slot,charge,charging);
        }
    }
    private static void restore(Slot slot,ImageView charge,boolean charging){
        if(slot.hidden&&charging&&charge.getVisibility()==View.GONE)charge.setVisibility(View.VISIBLE);
        slot.hidden=false;
    }
    private void restoreDigits(){
        for(Drawable content:new ArrayList<>(originalFaces.keySet())){
            if(content!=null)restoreDigits(content);
        }
    }
    private void restoreDigits(Drawable content){
        try{
            Paint pen=(Paint)paint.get(content);
            // SystemUI may have installed a new system face while the switch was on.
            if(pen.getTypeface()==digits){
                setDigits(content,pen,originalFaces.get(content));
                content.invalidateSelf();
            }
        }catch(Exception error){ModuleLog.error("电量字体还原",error);lastError=Match.reason(error);}
        finally{originalFaces.remove(content);}
    }
    private void prepare(ViewGroup host){
        if(bodyId==0){
            var res=host.getResources();
            bodyId=res.getIdentifier("battery_icon_view","id",Protocol.SYSTEM);
            chargeId=res.getIdentifier("battery_charge_icon","id",Protocol.SYSTEM);
            percentId=res.getIdentifier("battery_percentage_view","id",Protocol.SYSTEM);
        }
        if(digitWeight==0)return;
        try{
            if(digits==null)digits=fonts.face(host,Protocol.AppleFont.BATTERY,digitWeight);
            if(digits==null)return;
            if(percentId!=0&&host.findViewById(percentId) instanceof TextView view
                    &&view.getVisibility()==View.VISIBLE&&view.getTypeface()!=digits){
                externalFaces.put(view,view.getTypeface());
                view.setTypeface(digits);
            }
        }catch(Exception error){BATTERY.error("外置电量字体",error);
            lastError=Match.reason(error);
        }
    }
    private void applyDigits(Drawable content){
        try{
            if(measurementFailed||measureDigits==null||digits==null||!percentIn.getBoolean(content))return;
            Paint pen=(Paint)paint.get(content);
            if(pen.getTypeface()==digits)return;
            originalFaces.put(content,pen.getTypeface());
            // Both drawContent and the inline bolt must use the new ink bounds.
            setDigits(content,pen,digits);
        }catch(Exception error){ModuleLog.error("内置电量字体",error);
            lastError=Match.reason(error);
            measurementFailed=true;
            restoreDigits();
        }
    }
    boolean draw(Drawable content,Canvas canvas,RectF rect){
        if(!enabled||(!inside&&digits==null)||Looper.myLooper()!=Looper.getMainLooper()
            ||!(content.getCallback() instanceof ImageView body)||body.getId()!=bodyId
            ||!(body.getParent() instanceof ViewGroup host)||body.getDrawable()!=content)return false;
        if(digits!=null)applyDigits(content);
        if(!inside)return false;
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
        }catch(Throwable error){BATTERY.error("充电绘制",error);lastError=Match.reason(error);}
        slot.inline.record(content,id,ready);
        if(ready?external:slot.hidden)schedule(host,slot);
        return ready&&!external;
    }
    String details()throws ReflectiveOperationException{
        StringBuilder out=new StringBuilder("\n电池测量可用=").append(measureDigits!=null&&!measurementFailed);
        for(var entry:slots.entrySet()){
            ViewGroup host=entry.getKey();
            if(host==null||!host.isAttachedToWindow())continue;
            Slot slot=entry.getValue();
            out.append("\n").append(LayoutReport.key(host)).append(" 接管=").append(slot.hidden);
            if(bodyId!=0&&host.findViewById(bodyId) instanceof ImageView body&&horizontal.isInstance(body.getDrawable())){
                Drawable content=body.getDrawable();
                Paint p=(Paint)paint.get(content);
                out.append(" 内部百分比=").append(percentIn.getBoolean(content));
                if(p!=null)out.append(" 命中模块字体=").append(digits!=null&&p.getTypeface()==digits)
                    .append(' ').append(LayoutReport.paint(p));
            }
            if(out.length()>2400){out.append("（其余电池省略）");break;}
        }
        return out.toString();
    }
    String report(){
        int count=0;
        for(Slot s:slots.values())if(s.hidden)count++;
        return "电池视图="+slots.size()+"  内置绘制="+count+"  SF Pro 电量="+(originalFaces.size()+externalFaces.size())+(lastError.isEmpty()?"":"  "+lastError);
    }
}
