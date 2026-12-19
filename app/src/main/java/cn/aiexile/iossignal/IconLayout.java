package cn.aiexile.iossignal;

import android.graphics.Matrix;
import android.view.*;
import android.widget.LinearLayout;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Predicate;
import static cn.aiexile.iossignal.Tuning.Option.*;

/** Add layout deltas after ColorOS positions its slots. Leave native X animations intact. */
final class IconLayout {
    private final Tuning tuning;
    private final Predicate<ViewGroup> label;
    private final Map<ViewGroup,WeakReference<Row>> rows=new WeakHashMap<>();
    private Method visible,slot;
    private Class<?> wifi,mobile,stacked;
    IconLayout(Tuning tuning,Predicate<ViewGroup> label){
        this.tuning=tuning;this.label=label;
    }
    void resolve(ClassLoader cl)throws Exception{
        Class<?> icon=Class.forName(Protocol.SYSTEM+".statusbar.StatusIconDisplayable",false,cl);
        visible=icon.getMethod("getVisibleState");
        slot=icon.getMethod("getSlot");
        String prefix="com.oplus.systemui.statusbar.";
        wifi=Match.owner(cl,prefix+"phone.signal.widget.OplusModernStatusBarWifiView");
        mobile=Match.owner(cl,prefix+"phone.signal.widget.OplusModernStatusBarMobileView");
        stacked=Match.owner(cl,prefix+"pipeline.shared.ui.view.OplusSingleBindableStatusBarComposeIconView");
    }
    int count(){return rows.size();}
    float labelOffset(ViewGroup container,float density){
        WeakReference<Row> ref=rows.get(container);
        Row row=ref==null?null:ref.get();
        if(row==null||!row.meter.isShown())return 0;
        return tuning.extra(BATTERY,row.meter.getWidth())+tuning.afterBattery(false,true,density);
    }
    void observe(ViewGroup container){
        if(rows.containsKey(container)||!(container.getParent() instanceof LinearLayout parent))return;
        int id=container.getResources().getIdentifier("system_icons","id",Protocol.SYSTEM);
        if(id==0||parent.getId()!=id)return;
        int batteryId=container.getResources().getIdentifier("battery","id",Protocol.SYSTEM);
        View meter=parent.findViewById(batteryId);
        if(meter==null||meter.getParent()!=parent)return;
        Row row=new Row(container,meter);
        rows.put(container,new WeakReference<>(row));
        container.addOnAttachStateChangeListener(row);
        row.refresh();
    }
    void refresh(){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row!=null)row.refresh();
        }
    }
    private static final class Transform {
        final Matrix shift=new Matrix();
        float sx,sy,scale=1;
        boolean translated;
        int frame;
        void update(View view,float size,float x){
            if(scale!=1||size!=1){
                // SystemUI can reapply its own ViewState during a network transition.
                float xNow=view.getScaleX(),yNow=view.getScaleY();
                if(scale==1||xNow!=sx*scale)sx=xNow;
                if(scale==1||yNow!=sy*scale)sy=yNow;
                if(xNow!=sx*size)view.setScaleX(sx*size);
                if(yNow!=sy*size)view.setScaleY(sy*size);
                scale=size;
            }
            // Translation only. Scaling the animation matrix would multiply the ROM's X.
            if(!translated&&x==0)return;
            Matrix current=view.getAnimationMatrix();
            if(current!=null&&!current.isIdentity()&&(!translated||!current.equals(shift)))return;
            if(x==0){view.setAnimationMatrix(null);translated=false;return;}
            shift.setTranslate(x,0);
            if(!shift.equals(current))view.setAnimationMatrix(shift);
            translated=true;
        }
    }
    private final class Row implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        final ViewGroup container;
        final View meter;
        final Map<View,Transform> applied=new WeakHashMap<>();
        int margin,frame;
        boolean listening;
        Row(ViewGroup container,View meter){this.container=container;this.meter=meter;}
        public void onViewAttachedToWindow(View v){refresh();}
        public void onViewDetachedFromWindow(View v){stop();}
        void refresh(){
            if(!tuning.customIcons()){stop();return;}
            if(!container.isAttachedToWindow())return;
            if(!listening){container.getViewTreeObserver().addOnPreDrawListener(this);listening=true;}
            container.requestLayout();container.invalidate();
        }
        void stop(){
            if(listening&&container.getViewTreeObserver().isAlive())
                container.getViewTreeObserver().removeOnPreDrawListener(this);
            listening=false;
            applied.forEach((view,t)->t.update(view,1,0));
            applied.clear();reserve(0);
        }
        void reserve(int next){
            if(next==margin||!(container.getLayoutParams() instanceof LinearLayout.LayoutParams lp))return;
            lp.setMarginStart(lp.getMarginStart()-margin+next);
            margin=next;
            container.setLayoutParams(lp);
        }
        void place(View view,float scale,float offset){
            Transform t=applied.computeIfAbsent(view,k->new Transform());
            t.frame=frame;
            t.update(view,scale,-offset-(scale-1)*(view.getWidth()-view.getPivotX()));
        }
        boolean shown(View view)throws Exception{
            return view.getVisibility()==View.VISIBLE&&view.getWidth()>0&&(int)visible.invoke(view)==0;
        }
        public boolean onPreDraw(){
            try{
                if(container.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR||meter.getParent()!=container.getParent()){
                    stop();return true;
                }
                if(!container.isShown())return true;
                frame++;
                ViewGroup signal=null;
                View wlan=null;
                for(int i=0;i<container.getChildCount();i++){
                    View child=container.getChildAt(i);
                    if(wifi.isInstance(child)&&shown(child))wlan=child;
                    if(child instanceof ViewGroup group&&(mobile.isInstance(child)||
                        stacked.isInstance(child)&&"stacked_mobile".equals(slot.invoke(child)))&&shown(child))signal=group;
                }
                float d=container.getResources().getDisplayMetrics().density;
                float offset=0;
                if(meter.isShown()){
                    place(meter,tuning.scale(BATTERY),0);
                    offset=tuning.extra(BATTERY,meter.getWidth())+
                        tuning.afterBattery(wlan!=null,signal!=null&&label.test(signal),d);
                }
                if(wlan!=null){
                    place(wlan,tuning.scale(WIFI),offset);
                    offset+=tuning.extra(WIFI,wlan.getWidth());
                    if(signal!=null)offset+=tuning.dp(SIGNAL_WIFI)*d;
                }
                if(signal!=null){
                    place(signal,tuning.scale(SIGNAL),offset);
                    offset+=tuning.extra(SIGNAL,signal.getWidth());
                }
                // Other system icons retain their size and move with the occupied edge.
                for(int i=0;i<container.getChildCount();i++){
                    View v=container.getChildAt(i);
                    if(v!=signal&&v!=wlan&&v.getVisibility()==View.VISIBLE&&v.getWidth()>0&&offset!=0)
                        place(v,1,offset);
                }
                for(Iterator<Map.Entry<View,Transform>> it=applied.entrySet().iterator();it.hasNext();){
                    Map.Entry<View,Transform> e=it.next();
                    if(e.getValue().frame!=frame){e.getValue().update(e.getKey(),1,0);it.remove();}
                }
                reserve(Math.round(offset));
            }catch(Throwable error){stop();}
            return true;
        }
    }
}
