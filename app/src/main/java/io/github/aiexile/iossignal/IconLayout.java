package io.github.aiexile.iossignal;

import android.graphics.Matrix;
import android.view.*;
import android.widget.LinearLayout;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import static io.github.aiexile.iossignal.Tuning.Option.*;
import static io.github.aiexile.iossignal.Protection.Feature.ICONS;

/** Add layout deltas after ColorOS positions its slots. Leave native X animations intact. */
final class IconLayout {
    private final Tuning tuning;
    private final Predicate<ViewGroup> label;
    private final BooleanSupplier trimSignal;
    private final Map<ViewGroup,WeakReference<Row>> rows=new WeakHashMap<>();
    private Method visible,slot;
    private Class<?> wifi,mobile,stacked;
    private boolean swapWifiMobile,stackSims;
    private final SimStack sims;
    IconLayout(Tuning tuning,Predicate<ViewGroup> label,BooleanSupplier trimSignal,SimStack sims){
        this.sims=sims;
        this.tuning=tuning;this.label=label;this.trimSignal=trimSignal;
    }
    boolean enabled(){return !ICONS.paused()&&(stackSims||swapWifiMobile||trimSignal.getAsBoolean()||tuning.customIcons());}
    void resolve(ClassLoader cl)throws Exception{
        Class<?> icon=Class.forName(Protocol.SYSTEM+".statusbar.StatusIconDisplayable",false,cl);
        visible=icon.getMethod("getVisibleState");
        slot=icon.getMethod("getSlot");
        String prefix="com.oplus.systemui.statusbar.";
        wifi=Match.owner(cl,prefix+"phone.signal.widget.OplusModernStatusBarWifiView");
        mobile=Match.owner(cl,prefix+"phone.signal.widget.OplusModernStatusBarMobileView");
        try{stacked=Match.owner(cl,prefix+"pipeline.shared.ui.view.OplusSingleBindableStatusBarComposeIconView");}
        catch(ClassNotFoundException legacy){stacked=null;}
    }
    boolean separateSlots(){return mobile!=null&&stacked==null;}
    // Only ColorOS 16 uses two independent slots. The cloud calculator hides
    // the native slots before our pre-draw pass moves the merged signal.
    private CloudSlots cloud;
    void resolveCloudSlots(ClassLoader cl,Class<?> container)throws ReflectiveOperationException{
        cloud=new CloudSlots(cl,container);
    }
    private static final class CloudSlots {
        final Method visible,blocked,alpha;
        final Field state,animate;
        CloudSlots(ClassLoader cl,Class<?> container)throws ReflectiveOperationException{
            Class<?> icon=Match.owner(cl,Protocol.SYSTEM+".statusbar.StatusIconDisplayable");
            visible=icon.getMethod("isIconVisible");
            blocked=icon.getMethod("isIconBlocked");
            Class<?> type=Match.owner(cl,container.getName()+"$StatusIconState");
            state=type.getDeclaredField("visibleState");
            animate=type.getDeclaredField("allowIndependentAlphaAnimation");
            if(state.getType()!=int.class||animate.getType()!=boolean.class)
                throw new NoSuchFieldException("cloud slot state");
            state.setAccessible(true);
            animate.setAccessible(true);
            alpha=Match.instance(type,false,"setAlpha",void.class,float.class);
        }
        boolean allowed(ViewGroup host)throws ReflectiveOperationException{
            return (boolean)visible.invoke(host)&&!(boolean)blocked.invoke(host);
        }
    }
    Object cloudCarrier(ViewGroup container){
        if(!stackSims||cloud==null||ICONS.paused()||Protection.Feature.PLAIN.paused())return null;
        WeakReference<Row> ref=rows.get(container);
        Row row=ref==null?null:ref.get();
        if(row==null||!row.listening)return null;
        ViewGroup host=row.pair.carrier(container);
        if(host==null)return null;
        try{
            int tag=host.getResources().getIdentifier("status_bar_view_state_tag","id",Protocol.SYSTEM);
            Object target=tag==0?null:host.getTag(tag);
            if(cloud.state.getDeclaringClass().isInstance(target)&&cloud.state.getInt(target)==0
                    &&cloud.allowed(host))return target;
        }catch(ReflectiveOperationException|RuntimeException e){ModuleLog.error("读取双卡避让",e);}
        return null;
    }
    void restoreCarrier(Object target){
        // Only undo a visible -> hidden transition made by this calculator.
        // SystemUI applies the target itself after calculateIconTranslations.
        try{
            if(cloud.state.getInt(target)!=2)return;
            cloud.alpha.invoke(target,1f);
            cloud.animate.setBoolean(target,false);
            cloud.state.setInt(target,0);
        }catch(ReflectiveOperationException|RuntimeException e){ModuleLog.error("双卡避让",e);}
    }
    int count(){return rows.size();}
    float labelOffset(ViewGroup container,float density){
        if(ICONS.paused())return 0;
        WeakReference<Row> ref=rows.get(container);
        Row row=ref==null?null:ref.get();
        if(row==null)return 0;
        float shift=row.statusBar?-tuning.iconsX()*density:0;
        return row.hasBattery()?shift+tuning.extra(BATTERY,row.meter.getWidth())+
            tuning.afterBattery(false,true,density):shift;
    }
    private static boolean named(View v,String name){
        int id=v.getResources().getIdentifier(name,"id",Protocol.SYSTEM);
        return id!=0&&v.getId()==id;
    }
    void observe(ViewGroup container){
        if(ICONS.paused())return;
        if(rows.containsKey(container)||!(container.getParent() instanceof LinearLayout parent))return;
        if(!named(container,"statusIcons"))return;
        // In quick_qs_status_icons the battery is a sibling of the icons strip.
        ViewGroup root;
        String battery;
        if(named(parent,"system_icons")){
            root=parent;
            battery="battery";
        }else if(named(parent,"icons")&&parent.getParent() instanceof ViewGroup header
                &&named(header,"quick_qs_status_icons")){
            root=header;
            battery="batteryRemainingIcon";
        }else if(named(parent,"hover_system_icons_container")){
            // The combined header has an icon strip without a battery.
            root=parent;
            battery=null;
        }else return;
        View meter=null;
        if(battery!=null){
            int id=root.getResources().getIdentifier(battery,"id",Protocol.SYSTEM);
            if(id==0)return;
            meter=root.findViewById(id);
            if(meter==null||meter.getParent()!=root)return;
        }
        Row row=new Row(container,parent,root,meter);
        rows.put(container,new WeakReference<>(row));
        container.addOnAttachStateChangeListener(row);
        row.refresh();
    }
    void prepareMirror(View source){
        if(!enabled()||!named(source,"status_bar_end_side_container_for_fake"))return;
        int id=source.getResources().getIdentifier("statusIcons","id",Protocol.SYSTEM);
        if(id==0||!(source.findViewById(id) instanceof ViewGroup container))return;
        WeakReference<Row> ref=rows.get(container);
        Row row=ref==null?null:ref.get();
        if(row!=null&&row.listening)row.onPreDraw();
    }
    Matrix dynamicMirror(View source){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row!=null&&row.dynamic==source&&row.overlay.translated
                    &&row.overlay.shift.equals(source.getAnimationMatrix()))return row.overlay.shift;
        }
        return null;
    }
    // Preview samples the ROM's child order even when all adjustments are off.
    boolean nativeWifiFirst(){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.statusBar||!row.container.isAttachedToWindow())continue;
            for(int i=0;i<row.container.getChildCount();i++){
                View child=row.container.getChildAt(i);
                if(wifi.isInstance(child))return true;
                if(mobile.isInstance(child))return false;
            }
        }
        return false;
    }
    void invalidateSims(){
        if(!stackSims)return;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row!=null&&row.listening)row.container.invalidate();
        }
    }
    void refresh(boolean swapWifiMobile,boolean stackSims){
        this.stackSims=stackSims;
        this.swapWifiMobile=swapWifiMobile;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row!=null)row.refresh();
        }
    }
    static class Translation {
        final Matrix shift=new Matrix();
        boolean translated;
        void move(View view,float x,float y){
            if(!translated&&x==0&&y==0)return;
            Matrix current=view.getAnimationMatrix();
            if(current!=null&&!current.isIdentity()&&(!translated||!current.equals(shift)))return;
            if(x==0&&y==0){view.setAnimationMatrix(null);translated=false;return;}
            shift.setTranslate(x,y);
            if(!shift.equals(current))view.setAnimationMatrix(shift);
            translated=true;
        }
    }
    private static final class Transform extends Translation {
        float sx,sy,scale=1;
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
            move(view,x,0);
        }
    }
    private static View dynamicGroup(View end){
        int id=end.getResources().getIdentifier("dynamic_icon_group","id",Protocol.SYSTEM);
        if(id==0)return null;
        for(ViewParent p=end.getParent();p instanceof View v;p=v.getParent()){
            if(named(v,"status_bar")){
                View group=v.findViewById(id);
                return group!=null&&group.getParent()==v?group:null;
            }
        }
        return null;
    }
    private final class Row implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        final ViewGroup container,parent,root;
        final View meter,end,dynamic;
        final boolean statusBar;
        final Translation group=new Translation(),overlay=new Translation();
        final Tuning.NetworkLayout network=new Tuning.NetworkLayout();
        final SimStack.Pair pair=sims.new Pair();
        final Map<View,Transform> applied=new WeakHashMap<>();
        int margin,frame;
        boolean listening,restoreClip;
        Row(ViewGroup container,ViewGroup parent,ViewGroup root,View meter){
            this.container=container;this.parent=parent;this.root=root;this.meter=meter;
            statusBar=root==parent&&meter!=null;
            end=statusBar&&root.getParent() instanceof View v&&named(v,"status_bar_end_side_content")?v:root;
            dynamic=end==root?null:dynamicGroup(end);
        }
        boolean sameRow(){
            return container.getParent()==parent&&(root==parent||parent.getParent()==root)
                &&(end==root||root.getParent()==end)
                &&(meter==null||meter.getParent()==root);
        }
        void moveRow(float x,float y){
            // Ordinary slots and battery share the end-side layout. ColorOS places
            // dynamic indicators and the privacy chip in a separate status bar child.
            group.move(end,x,y);
            if(dynamic!=null)overlay.move(dynamic,x,y);
        }
        boolean hasBattery(){return meter!=null&&meter.getVisibility()==View.VISIBLE&&meter.getWidth()>0;}
        public void onViewAttachedToWindow(View v){
            if(sameRow()){refresh();return;}
            container.removeOnAttachStateChangeListener(this);
            rows.remove(container);
            observe(container);
        }
        public void onViewDetachedFromWindow(View v){stop();}
        void refresh(){
            if(!enabled()){stop();return;}
            if(!container.isAttachedToWindow())return;
            // The default correction only moves icons inward.
            boolean adjust=stackSims||swapWifiMobile||tuning.customSlots();
            if(adjust&&container.getClipChildren()){
                container.setClipChildren(false);restoreClip=true;
            }else if(!adjust&&restoreClip){
                container.setClipChildren(true);restoreClip=false;
            }
            if(!listening){
                container.getViewTreeObserver().addOnPreDrawListener(this);
                listening=true;
            }
            container.requestLayout();container.invalidate();
        }
        void stop(){
            if(listening&&container.getViewTreeObserver().isAlive())
                container.getViewTreeObserver().removeOnPreDrawListener(this);
            if(restoreClip){container.setClipChildren(true);restoreClip=false;}
            listening=false;
            pair.clear();
            moveRow(0,0);
            applied.forEach((view,t)->t.update(view,1,0));
            applied.clear();reserve(0);
        }
        final Protection.Layout changes=new Protection.Layout();
        void reserve(int next){
            if(next==margin||!(container.getLayoutParams() instanceof LinearLayout.LayoutParams lp))return;
            if(listening)changes.changed(ICONS);
            lp.setMarginStart(lp.getMarginStart()-margin+next);
            margin=next;
            ModuleLog.event("图标布局","起始预留="+margin+"px");
            container.setLayoutParams(lp);
        }
        void place(View view,float scale,float offset){
            if(scale==1&&offset==0)return; // stale transforms are restored below
            Transform t=applied.computeIfAbsent(view,k->new Transform());
            t.frame=frame;
            t.update(view,scale,-offset-(scale-1)*(view.getWidth()-view.getPivotX()));
        }
        boolean shown(View view)throws Exception{
            return view.getVisibility()==View.VISIBLE&&view.getWidth()>0&&(int)visible.invoke(view)==0;
        }
        float placeNetwork(float offset,float density,ViewGroup primary,ViewGroup right,
                           int first,int last,View wlan,int wifiIndex){
            boolean wifiFirst=wlan!=null&&wifiIndex<first;
            boolean swap=swapWifiMobile&&wlan!=null;
            int start=wifiFirst?wifiIndex:first;
            int end=Math.max(last,wifiIndex);
            int trim=start>0&&trimSignal.getAsBoolean()&&wifiFirst==swap?tuning.signalStartTrim(density):0;
            float signalEnd=right.getX()+right.getWidth();
            float span=signalEnd-container.getChildAt(first).getX();
            float scale=tuning.scale(SIGNAL);
            network.set(swap,wifiFirst,wlan==null?0:wlan.getX()+wlan.getWidth(),
                wlan==null?0:wlan.getWidth(),wlan==null?0:tuning.extra(WIFI,wlan.getWidth()),
                signalEnd,span,primary.getX()+primary.getWidth(),primary.getWidth()*scale,
                wlan==null?0:tuning.dp(SIGNAL_WIFI)*density);
            place(primary,scale,offset+network.signal);
            if(wlan!=null)place(wlan,tuning.scale(WIFI),offset+network.wifi);
            for(int i=0;i<container.getChildCount();i++){
                View v=container.getChildAt(i);
                if(v==wlan||i>=first&&i<=last||v.getVisibility()!=View.VISIBLE||v.getWidth()==0)continue;
                place(v,1,offset+(i<start?network.total-trim:i>end?0:network.between));
            }
            return offset+network.total;
        }
        public boolean onPreDraw(){
            try{
                if(ICONS.paused()||container.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR||!sameRow()){
                    stop();return true;
                }
                // SystemIconFakeFrame draws the source even when its window is hidden.
                float d=container.getResources().getDisplayMetrics().density;
                float dx=statusBar?tuning.iconsX()*d:0;
                if(statusBar)moveRow(dx,tuning.iconsY()*d);
                if(container.getWidth()==0)return true;
                frame++;
                ViewGroup signal=null;
                int firstSignal=-1,lastSignal=-1,wifiIndex=-1;
                int count=0;
                View wlan=null;
                for(int i=0;i<container.getChildCount();i++){
                    View child=container.getChildAt(i);
                    if(wifi.isInstance(child)&&shown(child)){wlan=child;wifiIndex=i;}
                    if(child instanceof ViewGroup group&&(mobile.isInstance(child)||
                        stacked!=null&&stacked.isInstance(child)&&"stacked_mobile".equals(slot.invoke(child)))
                        &&(shown(child)||stackSims&&cloud!=null&&pair.isSecondary(group)&&cloud.allowed(group))){
                        if(firstSignal<0)firstSignal=i;
                        lastSignal=i;
                        count++;
                        signal=group;
                    }
                }
                ViewGroup primary=null;
                if(stackSims&&count==2&&mobile.isInstance(signal)&&mobile.isInstance(container.getChildAt(firstSignal))
                        &&(wifiIndex<firstSignal||wifiIndex>lastSignal)){
                    boolean adjacent=true;
                    for(int i=firstSignal+1;i<lastSignal;i++){
                        View v=container.getChildAt(i);
                        if(v.getVisibility()==View.VISIBLE&&v.getWidth()>0&&v.getAlpha()>0)adjacent=false;
                    }
                    if(adjacent)primary=pair.apply((ViewGroup)container.getChildAt(firstSignal),signal);
                }
                if(primary==null)pair.clear();
                if(count==1&&wlan!=null&&swapWifiMobile)primary=signal;
                float offset=0;
                if(hasBattery()){
                    place(meter,tuning.scale(BATTERY),0);
                    offset=tuning.extra(BATTERY,meter.getWidth())+
                        tuning.afterBattery(wlan!=null,signal!=null&&label.test(primary!=null?primary:signal),d);
                }
                if(primary!=null){
                    offset=placeNetwork(offset,d,primary,signal,firstSignal,lastSignal,wlan,wifiIndex);
                }else{
                    if(wlan!=null){
                        place(wlan,tuning.scale(WIFI),offset);
                        offset+=tuning.extra(WIFI,wlan.getWidth());
                        if(signal!=null)offset+=tuning.dp(SIGNAL_WIFI)*d;
                    }
                    int trim=firstSignal>0&&trimSignal.getAsBoolean()?tuning.signalStartTrim(d):0;
                    for(int i=container.getChildCount()-1;i>=0;i--){
                        View v=container.getChildAt(i);
                        if(v==signal||mobile.isInstance(v)&&shown(v)){
                            place(v,tuning.scale(SIGNAL),offset);
                            offset+=tuning.extra(SIGNAL,v.getWidth());
                        }else if(v!=wlan&&v.getVisibility()==View.VISIBLE&&v.getWidth()>0)
                            place(v,1,i<firstSignal?offset-trim:offset);
                    }
                }
                for(Iterator<Map.Entry<View,Transform>> it=applied.entrySet().iterator();it.hasNext();){
                    Map.Entry<View,Transform> e=it.next();
                    if(e.getValue().frame!=frame){e.getValue().update(e.getKey(),1,0);it.remove();}
                }
                reserve(Math.round(offset+Math.max(0,-dx)));
            }catch(Throwable error){
                ICONS.error("图标容器布局",error);
                try{if(ICONS.paused())stop();else pair.clear();}
                catch(RuntimeException e){ModuleLog.error("恢复图标布局",e);}
            }
            return true;
        }
    }
}
