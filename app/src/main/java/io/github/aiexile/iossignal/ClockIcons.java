package io.github.aiexile.iossignal;

import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import static io.github.aiexile.iossignal.Protocol.ClockSlot;
import static io.github.aiexile.iossignal.Protection.Feature.BADGE;
import static io.github.aiexile.iossignal.Protection.Feature.LOCATION;
import static io.github.aiexile.iossignal.Protection.Feature.NOTIFICATIONS;

/** Only the two icon strips belonging to the main status clock participate. */
final class ClockIcons {
    private final StatusClock clocks;
    private int mask;
    private boolean sync,hideApps,glyphs,animate,focusEnabled;
    private Boolean locationActive;
    private int locationRevision;
    private boolean keyguard;
    void installKeyguard(XposedInterface module,ClassLoader cl,Runnable onUnlock)throws Exception{
        Class<?> type=Match.owner(cl,Protocol.SYSTEM+".statusbar.policy.KeyguardStateControllerImpl");
        Method method=Match.instance(type,true,"notifyKeyguardState",void.class,boolean.class,boolean.class);
        android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        module.hook(method).intercept(chain->{
            Object result=chain.proceed();
            boolean showing=(boolean)chain.getArg(0)&&!(boolean)chain.getArg(1);
            main.post(()->{
                if(keyguard==showing)return;
                keyguard=showing;
                if(showing)clocks.capsule.cancel();
                if(clocks.back!=null)clocks.back.keyguard(showing);
                if(!showing)try{onUnlock.run();}
                catch(RuntimeException|LinkageError e){ModuleLog.error("解锁刷新制式",e);}
                for(ViewGroup row:rows.keySet()){
                    TextView time=clock(row);
                    if(time!=null)refreshVisibility(row,time);
                    if(glyphs)invalidateIcons(row);
                }
            });
            return result;
        });
    }
    void installLocation(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> controller=Match.owner(cl,Protocol.SYSTEM+".statusbar.phone.ui.StatusBarIconControllerImpl");
        Method method=Match.instance(controller,true,"setIconVisibility",void.class,String.class,boolean.class);
        android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable settled=()->{
            rescanLocation();
            captureLocation("请求后250ms");
        };
        module.hook(method).intercept(chain->{
            Object result=chain.proceed();
            if("location".equals(chain.getArg(0))){
                boolean shown=(boolean)chain.getArg(1);
                main.post(()->{
                    // A reused ImageView can receive a new drawable without a layout.
                    rescanLocation();
                    main.removeCallbacks(settled);
                    if(shown)main.postDelayed(settled,250);
                    if(locationActive!=null&&locationActive==shown)return;
                    locationActive=shown;
                    DisplayHistory.location.add("系统请求定位="+shown);
                    if((mask&ClockSlot.LOCATION.bit)!=0)changed();
                });
            }
            return result;
        });
    }
    private void rescanLocation(){
        if(LOCATION.paused()||BADGE.paused())return;
        locationRevision++;
        for(ViewGroup row:rows.keySet())row.postInvalidateOnAnimation();
    }
    private Protocol.Symbol custom=Protocol.Symbol.NONE,focus=Protocol.Symbol.NONE;
    private ClockGlyph arrow;
    private boolean loaded;
    private void loadGlyphs(XposedInterface module,View row){
        if(loaded)return;
        loaded=true;
        arrow=new ClockGlyph(Protocol.Symbol.ARROW);
        var packages=row.getContext().getPackageManager();
        try{
            ClockGlyph.load(packages.getResourcesForApplication(module.getModuleApplicationInfo()));
        }catch(Exception unavailable){
            try{ClockGlyph.load(packages.getResourcesForApplication(Protocol.APP));}
            catch(Exception ignored){ModuleLog.error("图标加载",ignored);}
        }
    }
    final ClockEvents events=new ClockEvents(this::changed);
    private boolean enabled(){return !BADGE.paused()&&(mask!=0||focus!=Protocol.Symbol.NONE||custom!=Protocol.Symbol.NONE);}
    private void changed(){
        try{updateRows();}catch(RuntimeException|LinkageError e){BADGE.error("时钟图标刷新",e);}
    }
    private void updateRows(){
        focus=focusEnabled?events.focus():Protocol.Symbol.NONE;
        clocks.capsule(events.activity(),events.target());
        ModuleLog.event("时钟联动","胶囊="+(events.activity().color!=0)+" 专注图标="+(focus!=Protocol.Symbol.NONE)+" 定位指示="+locationActive);
        if(!enabled())returns.clear();
        for(ViewGroup row:rows.keySet()){
            row.requestLayout();
            invalidateIcons(row);
        }
    }
    private static void invalidateIcons(ViewGroup row){
        for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).invalidate();
    }
    private int notificationPercent=Protocol.NOTIFICATION_DEFAULT;
    private Method slot,displaySlot,visible,iconScale,visibleState;
    private Field ignored;
    private Class<?> notifications;
    private final RectF bounds=new RectF();
    private int contentsId,frameId,clockId,systemId,notificationId;
    // Visibility used for the last selection, which can differ from both
    // adjacent pre-draws if the ROM temporarily hides the clock in layout.
    private final Map<ViewGroup,Boolean> rows=new WeakHashMap<>();
    private final Map<ViewGroup,WeakReference<ImageView>> leftLocations=new WeakHashMap<>();
    private ImageView leftLocation(ViewGroup row){
        WeakReference<ImageView> ref=leftLocations.get(row);
        return ref==null?null:ref.get();
    }
    private final Set<ImageView> apps=Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<ViewGroup,Mirror> returns=new WeakHashMap<>();
    private final Map<ViewGroup,String> moved=new WeakHashMap<>();
    ClockIcons(StatusClock clocks){this.clocks=clocks;}

    void refresh(SharedPreferences prefs){
        mask=ClockSlot.selection(prefs.getInt(Protocol.CLOCK_SLOTS,-1),prefs.getInt(Protocol.LEGACY_CLOCK_SLOTS,0));
        if(prefs.getBoolean(Protocol.AUTO_LOCATION,true))mask|=ClockSlot.LOCATION.bit;
        focusEnabled=prefs.getBoolean(Protocol.FOCUS,false);
        custom=Protocol.Symbol.custom(prefs.getString(Protocol.CUSTOM,"NONE"));
        glyphs=prefs.getBoolean(Protocol.GLYPHS,true);
        animate=prefs.getBoolean(Protocol.ANIMATE,true);
        hideApps=!NOTIFICATIONS.paused()&&prefs.getBoolean(Protocol.HIDE_APPS,false);
        sync=!NOTIFICATIONS.paused()&&prefs.getBoolean(Protocol.NOTIFICATION_SIZE,false);
        notificationPercent=prefs.getInt(Protocol.NOTIFICATION_PERCENT,Protocol.NOTIFICATION_DEFAULT);
        events.configure(prefs.getBoolean(Protocol.CAPSULES,false),focusEnabled);
        changed();
        refreshNotifications();
    }
    void restoreNotifications(){
        hideApps=sync=false;
        refreshNotifications();
    }
    private void refreshNotifications(){
        for(ImageView icon:apps){icon.requestLayout();icon.invalidate();}
        for(ViewGroup group:appRows){group.requestLayout();group.invalidate();}
    }

    private void ids(View v){
        if(contentsId!=0)return;
        var r=v.getResources();
        frameId=r.getIdentifier("clock_for_fake","id",Protocol.SYSTEM);
        clockId=r.getIdentifier("clock","id",Protocol.SYSTEM);
        systemId=r.getIdentifier("system_icons","id",Protocol.SYSTEM);
        notificationId=r.getIdentifier("notificationIcons","id",Protocol.SYSTEM);
        contentsId=r.getIdentifier("status_bar_contents","id",Protocol.SYSTEM);
    }
    private TextView clock(View child){
        if(contentsId==0||frameId==0||clockId==0)return null;
        for(ViewParent p=child.getParent();p instanceof View v;p=v.getParent()){
            if(v.getId()!=contentsId)continue;
            return clockIn(v);
        }
        return null;
    }
    private TextView clockIn(View contents){
        View frame=contents.findViewById(frameId);
        return frame!=null&&frame.findViewById(clockId) instanceof TextView t?t:null;
    }
    TextView touchClock(View root){
        if(keyguard||root.getDisplay()==null||root.getDisplay().getDisplayId()!=0)return null;
        ids(root);
        if(contentsId==0||frameId==0||clockId==0)return null;
        View bar=root.findViewById(contentsId);
        if(bar==null||bar.getHeight()==0||root.getHeight()>bar.getHeight()*3)return null;
        TextView time=clockIn(bar);
        return time!=null&&clockVisible(time)?time:null;
    }

    private final Rect visibleBounds=new Rect();
    boolean clockVisible(TextView time){
        if(keyguard||time.length()==0||Color.alpha(time.getCurrentTextColor())==0
                ||time.getWindowVisibility()!=View.VISIBLE||!time.isShown())return false;
        for(View v=time;;){
            if(v.getAlpha()<=.001f||v.getScaleX()==0||v.getScaleY()==0)return false;
            if(!(v.getParent() instanceof View parent))break;
            v=parent;
        }
        return !time.isLaidOut()||time.getGlobalVisibleRect(visibleBounds);
    }
    // ColorOS can hide the source hierarchy while its mirror is still drawing.
    private boolean badgeEligible(ViewGroup row,TextView time,boolean sourceVisible){
        if(keyguard||time.length()==0||!time.isAttachedToWindow())return false;
        BadgeSpace space=active.get(row);
        if(sourceVisible||hasMirror(time)){
            if(space!=null)space.handoff=null;
            return true;
        }
        // Preserve the measured slot while SystemUI switches windows.
        if(space==null)return false;
        if(space.handoff==null){
            space.expired=false;
            space.handoff=new Runnable(){
                public void run(){
                    if(active.get(row)==space&&space.handoff==this){
                        space.expired=true;
                        row.requestLayout();
                    }
                }
            };
            Runnable check=space.handoff;
            row.postOnAnimation(()->row.postOnAnimation(check));
        }
        return !space.expired;
    }
    private boolean hasMirror(TextView time){
        // Different window contexts may wrap the same display in distinct objects.
        var display=time.getDisplay();
        if(display==null)return false;
        for(var entry:returns.entrySet()){
            ViewGroup layer=entry.getKey();
            if(layer!=null&&entry.getValue().expanded&&layer.isShown()&&layer.getDisplay()!=null
                    &&layer.getDisplay().getDisplayId()==display.getDisplayId())return true;
        }
        return false;
    }
    private void refreshVisibility(ViewGroup row,TextView time){
        row.requestLayout();
        time.invalidate();
        for(ViewGroup layer:returns.keySet())
            for(int i=0;i<layer.getChildCount();i++)layer.getChildAt(i).invalidate();
    }
    // Alpha and window changes need not run either strip's layout.
    private final class Visibility implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final ViewGroup row;
        final TextView time;
        final ClockLocation location;
        final Protection.Layout pinRequests=new Protection.Layout(),visibilityRequests=new Protection.Layout();
        boolean restored,sourceVisible,waitingForBadge;
        Visibility(ViewGroup row,TextView time){
            this.row=row;this.time=time;
            location=new ClockLocation(time,displaySlot,contentsId);
            row.addOnAttachStateChangeListener(this);
            if(row.isAttachedToWindow())onViewAttachedToWindow(row);
        }
        @Override public void onViewAttachedToWindow(View v){
            v.getViewTreeObserver().addOnPreDrawListener(this);
            v.getViewTreeObserver().addOnGlobalLayoutListener(this);
        }
        @Override public void onViewDetachedFromWindow(View v){
            sourceVisible=false;
            ViewTreeObserver tree=v.getViewTreeObserver();
            if(tree.isAlive()){
                tree.removeOnPreDrawListener(this);
                tree.removeOnGlobalLayoutListener(this);
            }
            releasePin();
        }
        private void releasePin(){
            leftLocations.remove(row);
            try{location.bind(null);}catch(RuntimeException|LinkageError e){ModuleLog.error("恢复左侧定位",e);}
        }
        private int scannedRevision=-1;
        @Override public void onGlobalLayout(){
            scannedRevision=locationRevision;
            if(LOCATION.paused()||BADGE.paused())return;
            try{
                boolean tracking=(mask&ClockSlot.LOCATION.bit)!=0||clocks.clockOffsetY(time)!=0;
                location.bind(tracking?location.locate():null);
            }catch(RuntimeException|LinkageError e){LOCATION.error("定位布局",e);releasePin();}
        }
        @Override public boolean onPreDraw(){
            try{
                if(BADGE.paused()){
                    if(!restored){
                        restored=true;
                        releasePin();
                        active.remove(row);
                        move(row,null);
                        Drawable[] d=time.getCompoundDrawablesRelative();
                        if(d[2] instanceof Badge)time.setCompoundDrawablesRelative(d[0],d[1],null,d[3]);
                        clocks.badgeWidth(time,0);
                        row.requestLayout();
                    }
                    return true;
                }
                // A mirror may keep the slot eligible throughout the entire drag.
                // Refresh the original display list once when its window returns.
                boolean visible=clockVisible(time);
                boolean returning=visible&&!sourceVisible;
                if(returning&&clocks.hasBadge(time))time.invalidate();
                sourceVisible=visible;
                boolean eligible=badgeEligible(row,time,visible);
                boolean pinChanged=false;
                if(LOCATION.paused())releasePin();
                else try{
                    if(returning||scannedRevision!=locationRevision)onGlobalLayout();
                    pinChanged=syncPin(visible,eligible);
                }catch(RuntimeException|LinkageError e){
                    LOCATION.error("定位绘制",e);
                    releasePin();
                }
                boolean eligibilityChanged=enabled()&&!Objects.equals(rows.get(row),eligible);
                if(eligibilityChanged){
                    visibilityRequests.changed(BADGE);
                    rows.put(row,eligible);
                    refreshVisibility(row,time);
                }
                // A plain left ImageView may first appear after selection in onLayout.
                // Give the requested layout one pass to attach its badge before drawing.
                waitingForBadge=!waitingForBadge&&(pinChanged||eligibilityChanged)&&eligible&&glyphs
                        &&(mask&ClockSlot.LOCATION.bit)!=0&&leftLocation(row)!=null&&!active.containsKey(row);
                return !waitingForBadge;
            }catch(RuntimeException|LinkageError e){BADGE.error("时钟图标可见性",e);}
            return true;
        }
        private boolean tracingPin;
        private int lastFlags;
        private float lastOffset;
        private Protocol.Symbol lastBadge;
        private boolean syncPin(boolean visible,boolean eligible){
            ImageView pin=location.visiblePin();
            boolean changed=pin!=leftLocation(row);
            if(changed){
                if(pin==null)leftLocations.remove(row);
                else leftLocations.put(row,new WeakReference<>(pin));
                if((mask&ClockSlot.LOCATION.bit)!=0){
                    pinRequests.changed(LOCATION);
                    row.requestLayout();
                }
            }
            boolean align=visible&&pin!=null;
            // The mirror can already show the badge while the source clock is transparent.
            boolean replace=pin!=null&&ClockSlot.replaceLeftLocation(mask,visible,glyphs&&eligible,clocks.hasBadge(time));
            location.apply(replace,align?clocks.clockOffsetY(time):0);
            boolean trace=pin!=null||Boolean.TRUE.equals(locationActive);
            if(!trace&&!tracingPin)return changed;
            BadgeSpace space=active.get(row);
            Protocol.Symbol badge=space==null?Protocol.Symbol.NONE:space.symbol;
            int flags=(visible?1:0)|(replace?2:0)|(space!=null&&space.hidden?4:0)|(Boolean.TRUE.equals(locationActive)?8:0);
            float offset=clocks.clockOffsetY(time);
            if(changed||trace!=tracingPin||flags!=lastFlags||badge!=lastBadge||offset!=lastOffset){
                tracingPin=trace;lastFlags=flags;lastBadge=badge;lastOffset=offset;
                locationSnapshot("预绘制",row,time,pin);
            }
            return changed;
        }
    }

    // One settled sample per request. No extra hook, layout or visibility changes.
    void captureLocation(String stage){
        if(!Boolean.TRUE.equals(locationActive)&&leftLocations.isEmpty())return;
        try{
            if(rows.isEmpty())DisplayHistory.location.add(stage+" 未发现时钟图标容器");
            for(ViewGroup row:rows.keySet()){
                if(row==null||!row.isAttachedToWindow())continue;
                TextView time=clock(row);
                if(time!=null)locationSnapshot(stage,row,time,leftLocation(row));
            }
        }catch(RuntimeException|LinkageError e){ModuleLog.error("定位采样",e);}
    }
    private static String geometry(View view){
        int[] xy=new int[2];
        view.getLocationOnScreen(xy);
        String extra="";
        try{extra=" 画布dx="+view.getClass().getMethod("getTransXForCoord").invoke(view);}
        catch(ReflectiveOperationException|RuntimeException ignored){}
        Rect clip=view.getClipBounds();
        return LayoutReport.key(view)+" 父="+(view.getParent() instanceof View p?LayoutReport.key(p):"-")+
            " xy="+xy[0]+","+xy[1]+" "+view.getWidth()+"x"+view.getHeight()+" ty="+view.getTranslationY()+extra+
            " 显示="+view.isShown()+" α="+view.getAlpha()+" 空裁剪="+(clip!=null&&clip.isEmpty());
    }
    private String rightLocation(ViewGroup row){
        try{
            for(int i=0;i<row.getChildCount();i++){
                View v=row.getChildAt(i);
                if(!slot.getDeclaringClass().isInstance(v)||!"location".equals(slot.invoke(v)))continue;
                Collection<String> excluded=ignoredSlots(row);
                return "模型="+visible.invoke(v)+" 状态="+(visibleState==null?"?":visibleState.invoke(v))+
                    " 忽略="+(excluded!=null&&excluded.contains("location"))+" "+geometry(v);
            }
            return "未找到";
        }catch(Exception|LinkageError e){return "读取失败 "+e.getClass().getSimpleName();}
    }
    private void locationSnapshot(String stage,ViewGroup row,TextView time,ImageView pin){
        try{
            int[] xy=new int[2];
            time.getLocationOnScreen(xy);
            Drawable end=time.getCompoundDrawablesRelative()[2];
            BadgeSpace space=active.get(row);
            DisplayHistory.location.add(stage+"@"+Integer.toHexString(System.identityHashCode(row))+
                " 请求="+locationActive+" 启用="+((mask&ClockSlot.LOCATION.bit)!=0)+" 时钟可见="+clockVisible(time)+
                " 时钟xy="+xy[0]+","+xy[1]+" 时钟dy="+clocks.clockOffsetY(time)+" 时钟后="+(end instanceof Badge b?b.symbol.title:"无")+
                " 避让="+(space!=null&&space.hidden)+" 去重定位="+"location".equals(moved.get(row))+
                " 左定位="+(pin==null?"未匹配可见图标":geometry(pin))+" 右定位="+rightLocation(row));
        }catch(Exception|LinkageError e){ModuleLog.error("定位快照",e);}
    }

    void installStatus(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> strip=Class.forName(Protocol.SYSTEM+".statusbar.phone.StatusIconContainer",false,cl);
        Class<?> type=Class.forName(Protocol.SYSTEM+".statusbar.StatusBarIconView",false,cl).asSubclass(ImageView.class);
        slot=Match.instance(type,false,"getSlot",String.class);
        try{displaySlot=Class.forName(Protocol.SYSTEM+".statusbar.StatusIconDisplayable",false,cl).getMethod("getSlot");}
        catch(ReflectiveOperationException unavailable){displaySlot=slot;}
        visible=Match.instance(type,true,"isIconVisible",boolean.class);
        ignored=strip.getDeclaredField("mIgnoredSlots");
        ignored.setAccessible(true);
        Method measure=Match.instance(strip,true,"onMeasure",void.class,int.class,int.class);
        Method layout=Match.instance(strip,true,"onLayout",void.class,boolean.class,int.class,int.class,int.class,int.class);
        // A blocked right-side view stays GONE across state changes. It may
        // not trigger a layout, but its clock counterpart still needs one.
        Method set=Match.instance(type,true,"set",boolean.class,
                Class.forName("com.android.internal.statusbar.StatusBarIcon",false,cl));
        module.hook(set).intercept(chain->{
            Object result=chain.proceed();
            if(!BADGE.paused()&&mask!=0&&chain.getThisObject() instanceof ImageView icon
                    &&icon.getParent() instanceof ViewGroup row&&rows.containsKey(row)){
                try{
                    String name=(String)slot.invoke(icon);
                    if(name!=null&&(mask&ClockSlot.bit(name,events.vibrate()))!=0)row.requestLayout();
                }catch(ReflectiveOperationException ignored){ModuleLog.error("图标布局",ignored);}
            }
            return result;
        });
        // ColorOS also posts updateStates outside onLayout. Reuse the last
        // selection there without mutating the clock during an animation.
        Method update=Match.instance(strip,true,"updateStates",void.class);
        for(Method method:new Method[]{measure,layout,update})module.hook(method).intercept(chain->{
            if(BADGE.paused())return chain.proceed();
            ViewGroup row=(ViewGroup)chain.getThisObject();
            Collection<String> exclusions=null;
            String key=null;
            int added=0;
            try{
                ids(row);
                if(method!=update&&systemId!=0&&row.getParent() instanceof View parent&&parent.getId()==systemId){
                    TextView clock=clock(row);
                    if(clock!=null&&clocks.supportsBadge(clock)){
                        boolean shown=badgeEligible(row,clock,clockVisible(clock));
                        if(rows.put(row,shown)==null){
                            new Visibility(row,clock);
                            row.post(()->{
                                try{events.observeSettings(row.getContext());}
                                catch(RuntimeException|LinkageError e){BADGE.error("时钟状态监听",e);}
                            });
                        }
                        if(glyphs)loadGlyphs(module,row);
                        if(enabled()||active.containsKey(row)||moved.containsKey(row))
                            move(row,select(row,clock,type,shown));
                    }
                }
                key=moved.get(row);
                if(key!=null){
                    exclusions=ignoredSlots(row);
                    added=ClockSlot.exclude(exclusions,key);
                }
            }catch(Exception|LinkageError error){
                BADGE.error("时钟图标布局",error);
                clocks.diagnostics.error("时钟后图标",error);
                android.util.Log.w("iOS27StatusBar","Clock icon: "+Match.reason(error));
            }
            try{return chain.proceed();}
            finally{if(added!=0)ClockSlot.restore(exclusions,key,added);}
        });
        // StatIconView can render its foreground before calling the base onDraw.
        Class<?> stat=Match.owner(cl,"com.oplus.systemui.statusbar.widget.StatIconView").asSubclass(type);
        module.hook(Match.instance(stat,true,"onDraw",void.class,Canvas.class)).intercept(chain->{
            if(drawStatusIcon((ImageView)chain.getThisObject(),(Canvas)chain.getArg(0)))return null;
            return chain.proceed();
        });
    }
    private void move(ViewGroup row,String key){
        String previous=key==null?moved.remove(row):moved.put(row,key);
        if(!Objects.equals(previous,key))invalidateIcons(row);
    }
    private boolean drawStatusIcon(ImageView icon,Canvas canvas){
        if(BADGE.paused()||!(icon.getParent() instanceof ViewGroup row)||!rows.containsKey(row))return false;
        String key=moved.get(row);
        boolean style=glyphs&&!keyguard&&arrow!=null&&visibleState!=null;
        if(key==null&&!style)return false;
        try{
            String name=(String)slot.invoke(icon);
            if(ClockSlot.matches(key,name))return true;
            if(!style||!"location".equals(name)||(int)visibleState.invoke(icon)!=0)return false;
            // SystemUI may record this view for the returning shade while the clock
            // is still hidden. The icon's own state controls drawing in its slot.
            TextView clock=clock(icon);
            if(clock==null)return false;
            float size=Math.min(Math.min(icon.getWidth(),icon.getHeight()),clock.getTextSize());
            if(!(size>0))return false;
            arrow.render(canvas,(icon.getWidth()-size)/2,(icon.getHeight()-size)/2,size,clock.getCurrentTextColor());
            return true;
        }catch(ReflectiveOperationException|RuntimeException e){ModuleLog.error("状态图标绘制",e);return false;}
    }

    private static final class BadgeSpace {
        Protocol.Symbol symbol=Protocol.Symbol.NONE;
        int width;
        boolean hidden,expired;
        Runnable handoff;
        final Protection.Layout changes=new Protection.Layout();
    }
    private final Map<ViewGroup,BadgeSpace> active=new WeakHashMap<>();
    TextView cloudClock(ViewGroup row){
        boolean returning=clocks.back!=null&&clocks.back.enabled();
        return returning||(!BADGE.paused()&&active.containsKey(row))?clock(row):null;
    }
    void avoidCloud(ViewGroup row,TextView clock,List<?> areas,int start,int end){
        if(BADGE.paused())return;
        BadgeSpace space=active.get(row);
        if(space==null)return;
        boolean hide=false;
        if(areas!=null&&!areas.isEmpty()&&clock.getWidth()>0&&end>start){
            // Match StatClock's text measurement even after removing the drawable.
            float scale=(end-start)/(float)clock.getWidth();
            int text=(int)clock.getPaint().measureText(clock.getText().toString());
            int full=clock.getPaddingStart()+text+Protocol.clockEnd(0,0,false,space.width);
            int right=start+Math.round(full*scale);
            int margin=space.hidden?Math.round(clock.getResources().getDisplayMetrics().density):0;
            for(Object area:areas)if(area instanceof Rect r&&!r.isEmpty()&&
                    Protocol.badgeOverlap(start,right,r.left,r.right,margin)){
                hide=true;break;
            }
        }
        if(space.hidden==hide)return;
        space.hidden=hide;
        space.changes.changed(BADGE);
        // The ROM computes cloud positions inside the right strip's onLayout.
        row.post(row::requestLayout);
    }
    @SuppressWarnings("unchecked")
    private Collection<String> ignoredSlots(ViewGroup row)throws IllegalAccessException{
        return (Collection<String>)ignored.get(row);
    }
    // Clone only the small glyph, never the notification, title or icon view.
    private static Bitmap thumbnail(ImageView icon){
        try{
            Drawable d=icon.getDrawable();
            if(d==null||d.getConstantState()==null)return null;
            Drawable copy=d.getConstantState().newDrawable(icon.getResources()).mutate();
            copy.setState(d.getState());copy.setLevel(d.getLevel());
            Bitmap b=Bitmap.createBitmap(36,36,Bitmap.Config.ARGB_8888);
            copy.setBounds(0,0,36,36);
            copy.draw(new Canvas(b));
            return b;
        }catch(RuntimeException ignored){ModuleLog.error("图标缩略",ignored);return null;}
    }
    void preview(android.content.Intent message){
        message.putExtra("focus",events.focus().name()).putExtra("capsule",events.activity().color);
        ImageView pin=null;
        for(ViewGroup row:rows.keySet()){
            if(!row.isShown())continue;
            TextView time=clock(row);
            if(time!=null&&time.isShown()&&time.length()>0&&time.length()<=24)
                message.putExtra("time",time.getText().toString());
            int bits=0,other=0;
            Boolean location=null;
            for(int i=0;i<row.getChildCount();i++){
                if(!(row.getChildAt(i) instanceof ImageView icon))continue;
                try{
                    String name=(String)slot.invoke(icon);
                    if(name==null||name.equals("vpn"))continue;
                    int bit=ClockSlot.bit(name,events.vibrate());
                    boolean on=(boolean)visible.invoke(icon);
                    if(bit==ClockSlot.LOCATION.bit)location=on;
                    if(!on)continue;
                    boolean shown=icon.isShown()&&icon.getAlpha()>0&&(int)visibleState.invoke(icon)==0;
                    if(!shown&&(bit&mask)==0)continue;
                    Bitmap image=thumbnail(icon);
                    if(bit!=0){
                        bits|=bit;
                        if(image!=null)message.putExtra("slot"+bit,image);
                    }else if(image!=null&&other<6)message.putExtra("other"+other++,image);
                }catch(Exception ignored){ModuleLog.error("状态预览",ignored);}
            }
            pin=leftLocation(row);
            if(pin!=null||ClockSlot.locationVisible(location,locationActive))bits|=ClockSlot.LOCATION.bit;
            if(pin!=null){
                message.putExtra("leftLocation",true);
                message.putExtra("slot"+ClockSlot.LOCATION.bit,thumbnail(pin));
            }
            message.putExtra("slots",bits);
            break;
        }
        for(ViewGroup row:appRows){
            if(!row.isShown()||hideApps)continue;
            int count=0;
            for(int i=0;i<row.getChildCount()&&count<8;i++){
                if(!(row.getChildAt(i) instanceof ImageView v)||!v.isShown()||v.getAlpha()<=0)continue;
                if(v==pin)continue;
                try{
                    if((int)visibleState.invoke(v)!=0)continue;
                    Bitmap image=thumbnail(v);
                    if(image!=null)message.putExtra("app"+count++,image);
                }catch(Exception ignored){ModuleLog.error("图标预览",ignored);}
            }
            break;
        }
    }
    private static boolean canCopy(Drawable d){
        return d!=null&&d.getConstantState()!=null&&d.getIntrinsicHeight()>0&&d.getIntrinsicWidth()>0;
    }
    private String select(ViewGroup row,TextView clock,Class<?> type,boolean shown)throws Exception{
        Drawable[] drawables=clock.getCompoundDrawablesRelative();
        Badge old=drawables[2] instanceof Badge b?b:null;
        if(old==null&&drawables[2]!=null)return null;
        int best=0;
        String key=null;
        Drawable source=null;
        boolean eligible=enabled()&&clock.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR&&shown;
        if(eligible){
            Boolean location=null;
            for(int i=0;i<row.getChildCount();i++){
                if(!(row.getChildAt(i) instanceof ImageView v)||!type.isInstance(v))continue;
                String name=(String)slot.invoke(v);
                if(name==null)continue;
                int bit=ClockSlot.bit(name,events.vibrate());
                // isIconVisible reads the model. isIconBlocked and ignored
                // slots only describe the user's right-hand strip.
                if(!ClockSlot.prefer(mask,best,bit))continue;
                boolean on=(boolean)visible.invoke(v);
                if(bit==ClockSlot.LOCATION.bit)location=on;
                if(!on)continue;
                Drawable d=v.getDrawable();
                if((!glyphs||!ClockGlyph.available(ClockSlot.choose(bit,Protocol.Symbol.NONE,Protocol.Symbol.NONE)))
                        &&!canCopy(d))continue;
                best=bit;source=d;key=name;
            }
            // A visible native pin is also a source when the right-hand slot is absent
            // or blocked, including when iOS glyphs are turned off.
            if(best==0&&(mask&ClockSlot.LOCATION.bit)!=0){
                ImageView pin=leftLocation(row);
                Drawable d=pin==null?null:pin.getDrawable();
                if(canCopy(d)||glyphs&&arrow!=null&&(pin!=null||ClockSlot.locationVisible(location,locationActive))){
                    best=ClockSlot.LOCATION.bit;
                    source=d;
                    key="location";
                }
            }
        }
        Protocol.Symbol symbol=eligible?ClockSlot.choose(best,focus,custom):Protocol.Symbol.NONE;
        if(focus!=Protocol.Symbol.NONE||best==0||best==ClockSlot.LOCATION.bit&&custom!=Protocol.Symbol.NONE){
            if(best!=ClockSlot.ZEN.bit)key=null;
            source=null;
        }else if(glyphs&&ClockGlyph.available(symbol))source=null;
        int size=Math.round(clock.getTextSize());
        if(symbol!=Protocol.Symbol.NONE&&size>0){
            BadgeSpace space=active.computeIfAbsent(row,ignored->new BadgeSpace());
            space.symbol=symbol;
            int width=source==null?size:Math.round(size*(float)source.getIntrinsicWidth()/source.getIntrinsicHeight());
            int gap=clocks.inset(clock)+Math.round(2f*clock.getResources().getDisplayMetrics().density);
            space.width=width+gap+clock.getCompoundDrawablePadding();
            if(space.hidden){
                key=null;
                if(old==null)return key;
                drawables[2]=null;
            }else{
                if(old!=null&&old.symbol==symbol&&old.source.get()==source&&old.size==size
                        &&old.getBounds().width()==width+gap)return key;
                Badge badge=new Badge(clock,symbol,source,size,width,gap);
                drawables[2]=badge;
                if(animate&&clock.isShown()&&android.animation.ValueAnimator.areAnimatorsEnabled()&&(old==null||old.symbol!=symbol))
                    badge.fade(old);
            }
        }else{
            active.remove(row);
            if(old==null)return null;
            drawables[2]=null;
            key=null;
        }
        clock.setCompoundDrawablesRelative(drawables[0],drawables[1],drawables[2],drawables[3]);
        int reserved=drawables[2]==null?0:drawables[2].getBounds().width()+clock.getCompoundDrawablePadding();
        clocks.diagnostics.badge(reserved,symbol!=Protocol.Symbol.NONE&&reserved==0);
        clocks.badgeWidth(clock,reserved);
        return key;
    }

    // SystemUI may keep animating transitionAlpha after the drag stops.
    private final class Mirror implements ViewTreeObserver.OnPreDrawListener {
        final WeakReference<ViewGroup> parent;
        WeakReference<View> notifications=new WeakReference<>(null);
        WeakReference<ViewTreeObserver> observer=new WeakReference<>(null);
        boolean expanded;
        int alpha=255;
        float scaleX,scaleY;
        Mirror(ViewGroup layer){parent=new WeakReference<>(layer);}
        void observe(ViewTreeObserver tree){
            ViewTreeObserver old=observer.get();
            if(old==tree)return;
            if(old!=null&&old.isAlive())old.removeOnPreDrawListener(this);
            observer=new WeakReference<>(tree);
            if(tree!=null&&tree.isAlive())tree.addOnPreDrawListener(this);
        }
        @Override public boolean onPreDraw(){
            ViewGroup layer=parent.get();
            if(layer==null||returns.get(layer)!=this||!layer.isAttachedToWindow()){
                observe(null);
                return true;
            }
            View row=notifications.get();
            int next=row==null?255:Protocol.badgeAlpha(row.isShown()?row.getAlpha()*row.getTransitionAlpha():0,
                    layer.getAlpha()*layer.getTransitionAlpha());
            if(next!=alpha||scaleX!=layer.getScaleX()||scaleY!=layer.getScaleY()){
                alpha=next;
                scaleX=layer.getScaleX();
                scaleY=layer.getScaleY();
                for(int i=0;i<layer.getChildCount();i++)layer.getChildAt(i).invalidate();
            }
            return true;
        }
    }

    void updateMirror(ViewGroup layer,float fraction,View notifications){
        clocks.diagnostics.shade(fraction);
        if(!enabled())return;
        Mirror state=returns.computeIfAbsent(layer,Mirror::new);
        state.expanded=fraction>0;
        if(state.notifications.get()!=notifications)state.notifications=new WeakReference<>(notifications);
        state.observe(layer.getViewTreeObserver());
    }

    private void drawReturningBadge(Canvas canvas,View frame,RectF icon,Badge badge){
        if(!(frame.getParent() instanceof ViewGroup layer))return;
        Mirror state=returns.get(layer);
        if(state!=null&&state.alpha==0)return;
        float sx=layer.getScaleX()*frame.getScaleX(),sy=layer.getScaleY()*frame.getScaleY();
        if(!(sx>0&&sy>0))return;
        int saved=canvas.save();
        try{
            // Follow the end of the digits but cancel the mirror's enlargement.
            Rect b=badge.copy.getBounds();
            TextView clock=badge.clock;
            float offset=(clock.getCompoundPaddingTop()-clock.getCompoundPaddingBottom())*.5f;
            canvas.translate(icon.left,icon.centerY()+offset*clock.getScaleY());
            canvas.scale(1f/sx,1f/sy);
            canvas.translate(-b.left,-b.exactCenterY());
            if(state!=null&&state.alpha<255)canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,state.alpha);
            if(!keyguard&&!BADGE.paused())badge.drawBadge(canvas,true);
        }finally{canvas.restoreToCount(saved);}
    }

    // ColorOS replays the clock frame in a scaled layer during shade expansion.
    // Clip that replay only. The clock and its child display list can be shared
    // with the real status bar, so never clear the drawable or change its alpha.
    void installClockMirror(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> frame=Match.owner(cl,"com.oplus.systemui.seamless.widget.StatusBarFakeFrame");
        Class<?> stat=Match.owner(cl,"com.oplus.systemui.statusbar.widget.StatClock");
        Method source=Match.instance(frame,true,"getMView",View.class);
        source.setAccessible(true);
        Method shift=Match.instance(stat,true,"getTransXForCoord",float.class);
        Method draw=Match.instance(frame,true,"dispatchDraw",void.class,Canvas.class);
        module.hook(draw).intercept(chain->{
            if(!enabled()||frameId==0)return chain.proceed();
            Canvas canvas=(Canvas)chain.getArg(0);
            int saved=0;
            try{
                View mirror=(View)chain.getThisObject();
                if(source.invoke(mirror) instanceof View root&&root.getId()==frameId
                        &&root.findViewById(clockId) instanceof TextView clock&&clock.getParent()==root
                        &&clock.getCompoundDrawablesRelative()[2] instanceof Badge badge){
                    float right=clock.getWidth()-clock.getPaddingRight()+(float)shift.invoke(clock);
                    float left=right-badge.copy.getBounds().width();
                    RectF icon=new RectF(left,0,right,clock.getHeight());
                    clock.getMatrix().mapRect(icon);
                    icon.offset(clock.getLeft()-root.getScrollX(),clock.getTop()-root.getScrollY());
                    drawReturningBadge(canvas,mirror,icon,badge);
                    saved=canvas.save();
                    canvas.clipOutRect(icon);
                }
            }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("时钟镜像",ignored);}
            try{return chain.proceed();}
            finally{if(saved!=0)canvas.restoreToCount(saved);}
        });
    }

    static String badgeDetails(TextView clock){
        if(!(clock.getCompoundDrawablesRelative()[2] instanceof Badge badge))return " 时钟后图标=无";
        long now=android.os.SystemClock.elapsedRealtime();
        return " 时钟后图标="+badge.symbol.title+" 原图上次提交="+age(now,badge.sourceDraw)+
            " 镜像上次提交="+age(now,badge.mirrorDraw);
    }
    private static String age(long now,long time){return time==0?"未观察到":(now-time)+"ms前";}

    // A private copy follows the clock tint. The real drawable stays on the right.
    private final class Badge extends Drawable {
        final WeakReference<Drawable> source;
        final int size;
        final Drawable copy;
        final TextView clock;
        int tint;
        final Protocol.Symbol symbol;
        private Drawable outgoing;
        private float progress=1f;
        private long sourceDraw,mirrorDraw;
        Badge(TextView clock,Protocol.Symbol symbol,Drawable source,int size,int width,int gap){
            this.symbol=symbol;
            this.clock=clock;this.source=new WeakReference<>(source);this.size=size;
            if(source==null)copy=ClockGlyph.badge(symbol);
            else{
                copy=source.getConstantState().newDrawable(clock.getResources()).mutate();
                copy.setState(source.getState());copy.setLevel(source.getLevel());copy.setAlpha(255);
            }
            // Reserve 2 dp before the icon without changing its size or trailing gap.
            setBounds(0,0,width+gap,size);
            copy.setBounds(gap,0,width+gap,size);
            copy.setTint(tint=clock.getCurrentTextColor());
        }
        void fade(Badge previous){
            outgoing=previous==null?null:previous.copy;
            progress=0;
            android.animation.ValueAnimator transition=android.animation.ValueAnimator.ofFloat(0,1);
            transition.setDuration(175);
            transition.addUpdateListener(a->{
                progress=a.getAnimatedFraction();
                if(progress>=1)outgoing=null;
                clock.invalidate();
            });
            transition.start();
        }
        @Override public void draw(Canvas canvas){
            // ColorOS can record the TextView while an ancestor is transparent.
            // The ancestor already hides the digits and badge together. Skipping
            // only the badge here caches an empty slot until the next text update.
            if(keyguard||BADGE.paused())return;
            int save=canvas.save();
            try{
                clocks.capsule.keepBadgeStill(canvas,clock,getBounds());
                drawBadge(canvas,false);
            }
            catch(RuntimeException|LinkageError e){BADGE.error("时钟图标绘制",e);}
            finally{canvas.restoreToCount(save);}
        }
        private void drawBadge(Canvas canvas,boolean mirror){
            int color=clock.getCurrentTextColor();
            if(Color.alpha(color)==0)return;
            if(tint!=color)copy.setTint(tint=color);
            if(outgoing!=null){
                outgoing.setBounds(copy.getBounds());outgoing.setTint(color);
                drawPart(canvas,outgoing,1-progress);
            }
            drawPart(canvas,copy,progress);
            if(progress>0){
                long now=android.os.SystemClock.elapsedRealtime();
                if(mirror)mirrorDraw=now;
                else sourceDraw=now;
            }
        }
        private void drawPart(Canvas canvas,Drawable icon,float fraction){
            if(fraction<=0)return;
            if(fraction>=1){icon.draw(canvas);return;}
            Rect b=icon.getBounds();
            int save=canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,Math.round(255*fraction));
            try{icon.draw(canvas);}finally{canvas.restoreToCount(save);}
        }
        @Override public void setAlpha(int alpha){copy.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){copy.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    private final Set<ViewGroup> appRows=Collections.newSetFromMap(new WeakHashMap<>());
    void installNotifications(XposedInterface module,ClassLoader cl)throws Exception{
        notifications=Class.forName(Protocol.SYSTEM+".statusbar.phone.NotificationIconContainer",false,cl);
        module.hook(Match.instance(notifications,true,"onDraw",void.class,Canvas.class)).intercept(chain->{
            // ColorOS can draw its own overflow marker even when the children are hidden.
            if(hideApps&&appRows.contains(chain.getThisObject()))return null;
            return chain.proceed();
        });
        module.hook(Match.instance(notifications,true,"onMeasure",void.class,int.class,int.class)).intercept(chain->{
            if(NOTIFICATIONS.paused())return chain.proceed();
            ViewGroup group=(ViewGroup)chain.getThisObject();
            ids(group);
            if(notificationId!=0&&group.getId()==notificationId&&clock(group)!=null){
                appRows.add(group);
                if(hideApps){
                    Object[] args=chain.getArgs().toArray();
                    args[0]=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.EXACTLY);
                    return chain.proceed(args);
                }
            }else appRows.remove(group);
            return chain.proceed();
        });
        Class<?> type=Class.forName(Protocol.SYSTEM+".statusbar.StatusBarIconView",false,cl).asSubclass(ImageView.class);
        iconScale=Match.instance(type,false,"getIconScale",float.class);
        visibleState=Match.instance(type,false,"getVisibleState",int.class);
        Method measure=Match.instance(type,true,"onMeasure",void.class,int.class,int.class);
        Method draw=Match.instance(type,true,"onDraw",void.class,Canvas.class);
        module.hook(measure).intercept(chain->{
            if(NOTIFICATIONS.paused())return chain.proceed();
            ImageView icon=(ImageView)chain.getThisObject();
            int spec=(int)chain.getArg(0);
            int width=View.MeasureSpec.getSize(spec);
            int needed=0;
            try{
                TextView clock=appClock(icon);
                if(clock!=null){
                    apps.add(icon);
                    if(sync&&!hideApps)needed=Math.round(notificationTarget(clock)+2*icon.getResources().getDisplayMetrics().density);
                }
            }catch(RuntimeException ignored){NOTIFICATIONS.error("通知图标测量",ignored);}
            if(needed<=width||View.MeasureSpec.getMode(spec)!=View.MeasureSpec.EXACTLY)return chain.proceed();
            Object[] args=chain.getArgs().toArray();
            args[0]=View.MeasureSpec.makeMeasureSpec(needed,View.MeasureSpec.EXACTLY);
            return chain.proceed(args);
        });
        module.hook(draw).intercept(chain->{
            ImageView icon=(ImageView)chain.getThisObject();
            if(hideApps&&appRows.contains(icon.getParent()))return null;
            if(drawStatusIcon(icon,(Canvas)chain.getArg(0)))return null;
            if(!sync)return chain.proceed();
            float scale=1;
            try{scale=scale(icon);}catch(Exception ignored){NOTIFICATIONS.error("通知图标缩放",ignored);}
            if(scale==1)return chain.proceed();
            Canvas canvas=(Canvas)chain.getArg(0);
            int saved=canvas.save();
            try{
                canvas.scale(scale,scale,icon.getWidth()*.5f,icon.getHeight()*.5f);
                return chain.proceed();
            }finally{canvas.restoreToCount(saved);}
        });
    }
    private float notificationTarget(TextView clock){
        return Protocol.notificationTarget(clock.getTextSize(),notificationPercent);
    }
    private TextView appClock(ImageView icon){
        if(!notifications.isInstance(icon.getParent()))return null;
        ids(icon);
        if(notificationId==0||((View)icon.getParent()).getId()!=notificationId)return null;
        return clock(icon);
    }
    private float scale(ImageView icon)throws Exception{
        TextView clock=appClock(icon);
        if(clock==null||icon.getDrawable()==null||(int)visibleState.invoke(icon)!=0)return 1;
        // Use the final drawable, image matrix and ROM scale. Do not override
        // icon substitution, padding, animation or tint from other modules.
        bounds.set(icon.getDrawable().getBounds());
        icon.getImageMatrix().mapRect(bounds);
        float rendered=Math.max(bounds.width(),bounds.height())*(float)iconScale.invoke(icon);
        float space=Math.min(icon.getWidth(),icon.getHeight())-2*icon.getResources().getDisplayMetrics().density;
        return Protocol.notificationScale(rendered,notificationTarget(clock),space);
    }
}
