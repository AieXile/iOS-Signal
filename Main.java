package cn.aiexile.iossignal;
import android.app.Application;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import java.lang.ref.WeakReference;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Main extends XposedModule {
    private static final String PKG = Protocol.SYSTEM, TAG = "iOSSignal";
    private final Map<String,String> hooks=new LinkedHashMap<>();
    private volatile boolean arrowsSeen;
    private boolean initialized, textHook, arrowHook, wifiHook, vpnHook, mobileHook;
    private boolean mobileLayout, wifiLayout, mobileMismatch, wifiMismatch;
    private Method mobileVisible,mobileTint;
    private int features(){
        return Match.features(textHook,getRat!=null,mobileHook&&!mobileMismatch,
            arrowHook,wifiHook&&!wifiMismatch,vpnHook);
    }
    private boolean merging(){return merge&&wifiHook&&vpnHook&&wifiLayout&&!wifiMismatch;}
    private void refreshVpn(){
        for(View v:new ArrayList<>(vpnViews)){
            if(v!=null){v.requestLayout();v.invalidate();if(v.getParent()!=null)v.getParent().requestLayout();}
        }
    }
    private String lastProbe="";
    private SharedPreferences channel;
    private final SharedPreferences.OnSharedPreferenceChangeListener commands=(p,k)->this.ui.post(this::command);
    private String layout(){
        StringBuilder out=new StringBuilder("\n\n状态栏布局 · px\n");
        try{
            Class<?> window=Class.forName("android.view.WindowManagerGlobal");
            Object manager=window.getMethod("getInstance").invoke(null);
            Object roots=window.getMethod("getWindowViews").invoke(manager);
            Set<String> seen=new LinkedHashSet<>();
            ArrayDeque<View> queue=new ArrayDeque<>();
            if(roots instanceof List<?>)for(Object obj:(List<?>)roots)if(obj instanceof View)queue.add((View)obj);
            int budget=1800;
            while(!queue.isEmpty()&&--budget>0&&out.length()<4200){
                View v=queue.remove();
                String type=v.getClass().getName(),id="";
                if(v.getId()>0)try{id=v.getResources().getResourceEntryName(v.getId());}catch(Exception ignored){}
                String token=(id+" "+type.substring(type.lastIndexOf('.')+1)).toLowerCase(Locale.ROOT);
                if(token.contains("notificationrow")||token.contains("notificationstack")||token.contains("remoteviews"))continue;
                if((token.contains("wifi")||token.contains("mobile")||token.contains("signal")||
                    token.contains("statusiconcontainer")||token.contains("bindablestatusbar")||token.contains("vpn"))
                    &&seen.add(type+"#"+id)){
                    out.append(type).append(" #").append(id).append(" ").append(v.getWidth()).append("x")
                        .append(v.getHeight()).append(" x=").append(Math.round(v.getX())).append(" visible=").append(v.isShown());
                    if(v.getParent() instanceof View)out.append(" parent=").append(v.getParent().getClass().getSimpleName());
                    out.append('\n');
                }
                if(v instanceof ViewGroup g)for(int n=0;n<g.getChildCount();n++)queue.add(g.getChildAt(n));
            }
            if(seen.isEmpty())out.append("未找到匹配视图");
        }catch(Throwable e){out.append("运行布局不可用  ").append(e.getClass().getSimpleName());}
        return out.toString();
    }
    private void command(){
        try{
            if(!initialized)return;
            String nonce=channel.getString("probe","");
            if(nonce.length()!=36||nonce.equals(lastProbe))return;
            Application app=(Application)Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            if(app==null)return;
            StringBuilder lines=new StringBuilder();
            int mask=features();
            boolean ok=mask==Match.ALL&&prefs!=null;
            lines.append("接口匹配  ").append(Integer.bitCount(mask)).append("/4\n");
            String[] labels={"隐藏小字","大号制式","隐藏箭头","VPN 合并"};
            for(int n=0;n<labels.length;n++)lines.append(labels[n]).append((mask&(1<<n))!=0?"  匹配\n":"  跳过\n");
            if(mobileMismatch)lines.append("大号制式跳过  compose_view 缺失或布局不兼容\n");
            if(wifiMismatch)lines.append("VPN 合并跳过  wifi_signal 缺失或类型不兼容\n");
            lines.append("布局已确认  双卡=").append(mobileLayout).append("  Wi-Fi=").append(wifiLayout).append('\n');
            for(Map.Entry<String,String> item:hooks.entrySet()){
                lines.append(item.getKey()).append("  ").append(item.getValue()).append('\n');
            }
            lines.append("模块版本  ").append(Protocol.VERSION)
                .append("\n设置通道  ").append(prefs!=null?"可用":"未连接")
                .append("\n绘制记录  制式=").append(textSeen.get()).append("  箭头=").append(arrowsSeen)
                .append("  Wi-Fi=").append(wifiSeen.get()).append("  双卡组件=").append(mobileViews.size())
                .append("\n网络状态  Wi-Fi=").append(wifi).append("  数据=").append(cell).append("  VPN=").append(vpn)
                .append("\nVPN 系统接口  ").append(watch!=null&&watch.usingController)
                .append("\n制式模型  ").append(lastType).append("  →  ").append(rat.isEmpty()?"无":rat)
                .append("\n显示大字  ").append(showLarge()).append("  间距修正峰值 ").append(maxCorrection).append(" px")
                .append("\n生效设置  hide=").append(hide).append(" large=").append(large)
                .append(" arrows=").append(arrows).append(" merge=").append(merge);
            if(!ok||channel.getBoolean("manual",false))lines.append(layout());
            app.sendBroadcast(new Intent(Protocol.RESPONSE).setPackage(Protocol.APP)
                .putExtra("probe",nonce).putExtra("ok",ok)
                .putExtra("version",Protocol.VERSION).putExtra("features",mask)
                .putExtra("summary",lines.toString()));
            lastProbe=nonce;
        }catch(Throwable e){warn(e);}
    }
    private interface Installer {void install(ClassLoader cl)throws Exception;}
    private boolean install(String feature,ClassLoader cl,Installer installer){
        try{installer.install(cl);hooks.put(feature,"就绪");return true;}
        catch(Throwable e){hooks.put(feature,"跳过 · "+Match.reason(e));warn(e);return false;}
    }
    private final AtomicBoolean ready=new AtomicBoolean(), textSeen=new AtomicBoolean(), wifiSeen=new AtomicBoolean();
    private volatile boolean hide=true, merge=true, wifi=false, vpn=false, cell=false, arrows=true, large=true;
    private NetworkWatch watch;
    private Object arrowState;
    private volatile String rat="";
    private Method getRat,mobileSlot;
    private Method wifiOffset,mobileOffset;
    private int maxCorrection;
    private volatile String lastType="initial";
    private final Set<ViewGroup> mobileViews=Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<View,Integer> originalMargins=new WeakHashMap<>();
    private KeyMark.Generation labelPaint;
    private int composeId;
    private final Runnable updateMobile=this::updateMobiles;
    private Handler ui;
    private SharedPreferences prefs;
    private final Set<View> wifiViews=Collections.newSetFromMap(new WeakHashMap<View,Boolean>());
    private final Set<View> vpnViews=Collections.newSetFromMap(new WeakHashMap<View,Boolean>());
    private final KeyMark badge=new KeyMark();
    private java.lang.reflect.Field decorColor;
    private Class<?> iconType;
    private final Map<View,WeakReference<Corner>> signals=new WeakHashMap<>();
    private Object state;
    private Method readState,writeState,getSlot,visibleState,appliedTint;
    private int signalId;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->ui.post(this::refresh);

    private void refresh(){
        try {
            hide=prefs.getBoolean("hide",true);
            merge=prefs.getBoolean("merge",true);
            arrows=prefs.getBoolean("arrows",true);
            large=prefs.getBoolean("large",true);
            if(arrowState!=null)try{writeState.invoke(arrowState,Boolean.valueOf(arrows));}catch(Throwable e){warn(e);}
            updateMobiles();
            watch.signal();
            refreshVpn();
            redraw();
            Log.i(TAG,"settings hide="+hide+" merge="+merge);
        } catch(Throwable e){warn(e);}
    }
    private static void warn(Throwable e){Log.w(TAG,"Skipped: "+e.getClass().getSimpleName()+" "+e.getMessage());}
    private void redraw(){
        for(View v:new ArrayList<>(wifiViews)) if(v!=null){
            if(v instanceof ViewGroup)attach((ViewGroup)v);
            v.invalidate();
            v.postInvalidateOnAnimation();
            invalidateSignal(v);
        }
    }
    private void invalidateSignal(View host){
        WeakReference<Corner> ref=signals.get(host);
        Corner mark=ref==null?null:ref.get();
        if(mark!=null){mark.invalidateSelf();mark.img.postInvalidateOnAnimation();}
    }
    private void networkChanged(boolean w,boolean c,boolean v){
        wifi=w;cell=c;vpn=v;
        try{
            redraw();
            updateMobiles();
        }catch(Throwable e){warn(e);}
    }
    private void setupState(ClassLoader cl)throws Exception{
            Class<?> sk=Class.forName("androidx.compose.runtime.SnapshotStateKt",false,cl);
            Class<?> policy=Class.forName("androidx.compose.runtime.SnapshotMutationPolicy",false,cl);
            readState=Class.forName("androidx.compose.runtime.State",false,cl).getMethod("getValue");
            writeState=Class.forName("androidx.compose.runtime.MutableState",false,cl).getMethod("setValue",Object.class);
            arrowState=sk.getMethod("mutableStateOf",Object.class,policy).invoke(null,Boolean.valueOf(arrows),sk.getMethod("structuralEqualityPolicy").invoke(null));
            state=sk.getMethod("mutableStateOf",Object.class,policy).invoke(null,Boolean.valueOf(hide),sk.getMethod("structuralEqualityPolicy").invoke(null));
    }
    private void setupText(ClassLoader cl)throws Exception{
        Class<?> owner=Match.owner(cl,PKG+".statusbar.pipeline.shared.ui.composable.OplusStackedMobileIconLayoutStrategyKt");
        Method m=Match.text(owner);
        hooks.put("制式入口",owner.getName()+"."+m.getName());
        try{
            Method getter=m.getParameterTypes()[1].getMethod("getNetworkTypeText");
            if(Modifier.isStatic(getter.getModifiers())||!getter.getReturnType().getName().endsWith(".OplusNetworkTypeText"))
                throw new NoSuchMethodException("getNetworkTypeText → OplusNetworkTypeText");
            getter.setAccessible(true);getRat=getter;
        }catch(Throwable e){hooks.put("大号制式","跳过 · "+Match.reason(e));}
            hook(m).intercept(chain->{
                observeRat(chain.getArg(1));
                boolean blank=hide||showLarge();
                if(state!=null)try{blank=Boolean.TRUE.equals(readState.invoke(state));}catch(Throwable ignored){}
                if(textSeen.compareAndSet(false,true)) Log.i(TAG,"Compose network text reached");
                Object[] args=chain.getArgs().toArray();
                // Supply transparent Color only to the RAT label, keeping its original semantics.
                if(blank)args[2]=Long.valueOf(0L);
                args[11]=Integer.valueOf(((Integer)args[11]&~(7<<7)) | (4<<7));
                return chain.proceed(args);
            });
    }
    private boolean showLarge(){return large&&mobileLayout&&(features()&Match.LARGE)!=0&&cell&&!wifi&&!rat.isEmpty();}
    private void observeRat(Object model){
        if(getRat==null)return;
        try{
            Object type=model==null?null:getRat.invoke(model);
            String full=type==null?"":type.getClass().getName();
            String name=full.substring(full.lastIndexOf('$')+1);
            lastType=name;
            String next=Protocol.label(name);
            if(!rat.equals(next)){
                rat=next;
                ui.removeCallbacks(updateMobile);ui.post(updateMobile);
            }
        }catch(Throwable error){
            lastType=error.getClass().getSimpleName();
            if(!rat.isEmpty()){rat="";ui.post(updateMobile);}
        }
    }
    private void setupArrows(ClassLoader cl)throws Exception{
        Class<?> model=Match.owner(cl,"com.oplus.systemui.statusbar.pipeline.ui.viewmodel.OplusStackedMobileIconViewModelImpl");
        // The ROM uses resource 0 for the "no activity painter" branch.
        hook(Match.instance(model,true,"getActivityIndicatorIconResId",int.class)).intercept(chain->{
            arrowsSeen=true;
            Object result=chain.proceed();
            boolean blank=arrows;
            if(arrowState!=null)try{blank=Boolean.TRUE.equals(readState.invoke(arrowState));}catch(Throwable ignored){}
            if(blank)return Integer.valueOf(0);
            return result;
        });
    }
    private void updateMobiles(){
        try{if(state!=null)writeState.invoke(state,Boolean.valueOf(hide||showLarge()));}catch(Throwable ignored){}
        for(ViewGroup host:new ArrayList<>(mobileViews)){
            if(host!=null)try{applySpace(host);host.postInvalidateOnAnimation();}catch(Throwable ignored){}
        }
    }
    private View compose(ViewGroup host){
        if(composeId==0)composeId=host.getResources().getIdentifier("compose_view","id",PKG);
        return composeId==0?null:host.findViewById(composeId);
    }
    private void applySpace(ViewGroup host){
        View content=compose(host);
        if(content==null||content.getParent()!=host||!(content.getLayoutParams() instanceof FrameLayout.LayoutParams))return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)content.getLayoutParams();
        int base=originalMargins.computeIfAbsent(content,k->lp.getMarginEnd());
        float d=host.getResources().getDisplayMetrics().density;
        // Keep the intrinsic width of the signal drawable. The host measures the
        // label or the inter-icon gap as part of its own slot before positioning.
        int reserve=showLarge()?Math.round((rat.length()==3?30f:23f)*d):wifi&&wifiHook&&wifiLayout?Math.round(1.5f*d):0;
        if(lp.getMarginEnd()!=base+reserve){
            lp.setMarginEnd(base+reserve);
            content.setLayoutParams(lp);
        }
    }
    // The parent animates the two slots independently. For the few frames
    // where the reserved gap is compressed, shift just the signal content.
    private final class Gap implements ViewTreeObserver.OnPreDrawListener,View.OnAttachStateChangeListener {
        final ViewGroup host;
        final View content;
        View peer;
        float applied;
        final float gap,limit;
        Gap(ViewGroup host,View content){
            this.host=host;this.content=content;
            float d=host.getResources().getDisplayMetrics().density;
            gap=Math.round(1.5f*d);limit=Math.round(3.5f*d);
            host.addOnAttachStateChangeListener(this);
            if(host.isAttachedToWindow())onViewAttachedToWindow(host);
        }
        @Override public void onViewAttachedToWindow(View v){
            host.getViewTreeObserver().addOnPreDrawListener(this);
            host.post(updateMobile);
        }
        @Override public void onViewDetachedFromWindow(View v){
            ViewTreeObserver tree=host.getViewTreeObserver();
            if(tree.isAlive())tree.removeOnPreDrawListener(this);
            shift(0);peer=null;
        }
        void shift(float next){
            if(applied==next)return;
            content.setTranslationX(content.getTranslationX()-applied+next);
            applied=next;
            maxCorrection=Math.max(maxCorrection,Math.round(-next));
        }
        float correction()throws Exception{
            if(!wifiHook||!wifiLayout||!wifi||host.getVisibility()!=View.VISIBLE||!host.isShown()||host.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR)return 0;
            if(peer==null||peer.getParent()!=host.getParent()){
                peer=null;
                for(View v:wifiViews)if(v!=null&&v.getParent()==host.getParent()){peer=v;break;}
            }
            if(peer==null||peer.getVisibility()!=View.VISIBLE||peer.getAlpha()<.1f||peer.getWidth()==0)return 0;
            float left=peer.getX()+(Float)wifiOffset.invoke(peer);
            float right=host.getX()+(Float)mobileOffset.invoke(host)+content.getRight();
            if(left<=host.getX()||left-right>=gap)return 0;
            return Math.max(-limit,Math.round(left-right-gap));
        }
        @Override public boolean onPreDraw(){
            try{shift(correction());}catch(Throwable ignored){shift(0);}
            return true;
        }
    }
    private void setupMobile(ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,"com.oplus.systemui.statusbar.pipeline.shared.ui.view.OplusSingleBindableStatusBarComposeIconView").asSubclass(ViewGroup.class);
        mobileSlot=Match.instance(type,false,"getSlot",String.class);
        mobileVisible=Match.instance(type,false,"getVisibleState",int.class);
        try{mobileTint=Match.instance(type,false,"getLastAppliedTint",int.class);}catch(Exception ignored){}
        try{mobileOffset=Match.instance(type,false,"getTransXForCoord",float.class);}catch(Exception ignored){}
        Method draw=Match.instance(type,true,"dispatchDraw",void.class,Canvas.class);
        try{
            hook(Match.instance(type,true,"dump",void.class,java.io.PrintWriter.class,String[].class)).intercept(chain->{
                Object result=chain.proceed();
                try{
                    java.io.PrintWriter out=(java.io.PrintWriter)chain.getArg(0);
                    out.println("      iOSSignal wifi="+wifi+" features="+features()+" hide="+hide+" cell="+cell+" vpn="+vpn+" merge="+merge+" large="+large+
                        " arrows="+arrows+" rat="+rat+" model="+lastType+" show="+showLarge()+
                        " security="+watch.usingController+" gapFixPx="+maxCorrection+
                        " layout="+mobileLayout+"/"+wifiLayout+" text="+textSeen.get()+" arrowsSeen="+arrowsSeen);
                }catch(Throwable ignored){}
                return result;
            });
        }catch(Throwable ignored){}
        hook(draw).intercept(chain->{
            Object result=chain.proceed();
            try{
                ViewGroup host=(ViewGroup)chain.getThisObject();
                if(!"stacked_mobile".equals(mobileSlot.invoke(host)))return result;
                watch.start(host.getContext());
                View content=compose(host);
                if(content==null||content.getParent()!=host||!(content.getLayoutParams() instanceof FrameLayout.LayoutParams)){
                    mobileMismatch=!mobileLayout;return result;
                }
                mobileLayout=true;mobileMismatch=false;
                if(mobileViews.add(host)){
                    host.post(updateMobile);
                    if(mobileOffset!=null&&wifiOffset!=null&&wifiHook)new Gap(host,content);
                }
                if(!showLarge()||((Integer)mobileVisible.invoke(host))!=0||!content.isShown())return result;
                float d=host.getResources().getDisplayMetrics().density;
                float start=content.getRight();
                if(host.getWidth()-start<(rat.length()==3?28f:20f)*d)return result;
                if(labelPaint==null)labelPaint=new KeyMark.Generation();
                labelPaint.draw((Canvas)chain.getArg(0),rat,start+4.2f*d,host.getHeight()*.5f,13.1f*d,tint(host,null));
            }catch(Throwable ignored){}
            return result;
        });
    }
    private void setupSecurity(ClassLoader cl)throws Exception{
        Class<?> controller=Class.forName(PKG+".statusbar.policy.SecurityControllerImpl",false,cl);
        Method enabled=Match.instance(controller,true,"isVpnEnabled",boolean.class);
        enabled.setAccessible(true);
        hook(Match.instance(controller,true,"fireCallbacks",void.class)).intercept(chain->{
            Object result=chain.proceed();
            try{
                Object owner=chain.getThisObject();
                watch.securityChanged(()->(Boolean)enabled.invoke(owner));
            }catch(Throwable ignored){}
            return result;
        });
    }
    private boolean isVpn(View icon){
        try{
            if(!"vpn".equals(getSlot.invoke(icon)))return false;
            vpnViews.add(icon);
            return true;
        }catch(Throwable ignored){return false;}
    }
    private void setupVpn(ClassLoader cl)throws Exception{
        Class<?> icon=Class.forName(PKG+".statusbar.StatusBarIconView",false,cl);
        icon.asSubclass(View.class);
        getSlot=Match.instance(icon,false,"getSlot",String.class);
        Method visible=Match.instance(icon,true,"isIconVisible",boolean.class);
        Class<?> stat=Match.owner(cl,"com.oplus.systemui.statusbar.widget.StatIconView").asSubclass(icon);
        Method draw=Match.instance(stat,true,"onDraw",void.class,Canvas.class);
        // Both interceptors remain inert unless the pair installed successfully.
        hook(visible).intercept(chain->{
            Object result=chain.proceed();
            if(Boolean.TRUE.equals(result) && isVpn((View)chain.getThisObject()) && merging()) return Boolean.FALSE;
            return result;
        });
        hook(draw).intercept(chain->{
            if(merging() && isVpn((View)chain.getThisObject())) return null;
            return chain.proceed();
        });
        Log.i(TAG,"VPN slot ready");
    }
    private int tint(ViewGroup host,ImageView img){
        if(decorColor!=null)try{
            for(int i=0;i<host.getChildCount();i++){
                View dot=host.getChildAt(i);
                if(!iconType.isInstance(dot))continue;
                int color=decorColor.getInt(dot);
                if(Color.alpha(color)!=0)return color;
            }
        }catch(Throwable ignored){}
        Method tintMethod=img==null?mobileTint:appliedTint;
        if(tintMethod!=null)try{
            int actual=(Integer)tintMethod.invoke(host);
            if(Color.alpha(actual)>0)return actual;
        }catch(Throwable ignored){}
        if(img==null)return Color.WHITE;
        ColorStateList t=img.getImageTintList();
        if(t!=null)return t.getColorForState(img.getDrawableState(),t.getDefaultColor());
        ColorFilter f=img.getColorFilter();
        if(f instanceof PorterDuffColorFilter)try{return (Integer)f.getClass().getMethod("getColor").invoke(f);}catch(Throwable ignored){}
        if(f instanceof BlendModeColorFilter)return ((BlendModeColorFilter)f).getColor();
        if(img.getDrawable()!=null){
            f=img.getDrawable().getColorFilter();
            if(f instanceof PorterDuffColorFilter)try{return (Integer)f.getClass().getMethod("getColor").invoke(f);}catch(Throwable ignored){}
            if(f instanceof BlendModeColorFilter)return ((BlendModeColorFilter)f).getColor();
        }
        return Color.WHITE;
    }
    private final class Corner extends android.graphics.drawable.Drawable {
        private final ViewGroup host;
        private final ImageView img;
        Corner(ViewGroup host,ImageView img){this.host=host;this.img=img;}
        @Override public void draw(Canvas canvas){
            try{
                if(!merging()||!wifi||!vpn||!img.isShown()||img.getDrawable()==null||((Integer)visibleState.invoke(host))!=0)return;
                float d=Math.min(img.getResources().getDisplayMetrics().density,Math.min(img.getWidth()/19f,img.getHeight()/14f));
                // Keep the rotated teeth inside the Wi-Fi ImageView's clipping bounds.
                if(d>0)badge.draw(canvas,img.getWidth()-4.1f*d,img.getHeight()-4.8f*d,d,tint(host,img));
            }catch(Throwable ignored){}
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private void attach(ViewGroup host){
        wifiViews.add(host);
        if(wifiSeen.compareAndSet(false,true)) Log.i(TAG,"Wi-Fi view reached");
        watch.start(host.getContext());
        if(signalId==0)signalId=host.getResources().getIdentifier("wifi_signal","id",PKG);
        View child=signalId==0?null:host.findViewById(signalId);
        if(!(child instanceof ImageView)){wifiMismatch=!wifiLayout;return;}
        if(child.getWidth()==0)return;
        if(!wifiLayout){
            wifiLayout=true;wifiMismatch=false;
            ui.post(()->{refreshVpn();updateMobiles();});
        }
        WeakReference<Corner> ref=signals.get(host);
        Corner old=ref==null?null:ref.get();
        boolean wanted=merging()&&wifi&&vpn;
        if(old!=null&&(!wanted||old.img!=child)){
            old.img.getOverlay().remove(old);
            old.img.invalidate();
            signals.remove(host);
            old=null;
        }
        if(!wanted)return;
        ImageView img=(ImageView)child;
        if(old!=null&&old.getCallback()!=null){
            old.setBounds(0,0,img.getWidth(),img.getHeight());
            return;
        }
        Corner mark=new Corner(host,img);
        mark.setBounds(0,0,img.getWidth(),img.getHeight());
        img.getOverlay().add(mark);
        signals.put(host,new WeakReference<>(mark));
        img.postInvalidateOnAnimation();
    }
    private void setupWifi(ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,"com.oplus.systemui.statusbar.phone.signal.widget.OplusModernStatusBarWifiView").asSubclass(ViewGroup.class);
        visibleState=Match.instance(type,false,"getVisibleState",int.class);
        Method draw=Match.instance(type,true,"dispatchDraw",void.class,Canvas.class);
        try{wifiOffset=Match.instance(type,false,"getTransXForCoord",float.class);}catch(Throwable ignored){}
        try{appliedTint=Match.instance(type,false,"getLastAppliedTint",int.class);}catch(Throwable e){warn(e);}
        try{
            iconType=Class.forName(PKG+".statusbar.StatusBarIconView",false,cl);
            decorColor=iconType.getDeclaredField("mDecorColor");
            decorColor.setAccessible(true);
            hook(Match.instance(iconType.asSubclass(View.class),true,"setDecorColor",void.class,int.class)).intercept(chain->{
                Object result=chain.proceed();
                ViewParent parent=((View)chain.getThisObject()).getParent();
                if(type.isInstance(parent))invalidateSignal((View)parent);
                else if(parent instanceof ViewGroup&&mobileViews.contains(parent))((View)parent).postInvalidateOnAnimation();
                return result;
            });
        }catch(Throwable e){warn(e);}
        try{
            Class<?> base=Class.forName(PKG+".statusbar.pipeline.shared.ui.view.ModernStatusBarView",false,cl);
            for(Method method:base.getDeclaredMethods()){
                if(!method.getName().equals("onDarkChangedWithContrast")||Modifier.isStatic(method.getModifiers())
                        ||method.getReturnType()!=void.class||!Arrays.equals(method.getParameterTypes(),new Class<?>[]{ArrayList.class,int.class,int.class}))continue;
                hook(method).intercept(chain->{
                    Object result=chain.proceed();
                    if(type.isInstance(chain.getThisObject()))invalidateSignal((View)chain.getThisObject());
                    return result;
                });
            }
        }catch(Throwable e){warn(e);}
        hook(draw).intercept(chain->{
            try{attach((ViewGroup)chain.getThisObject());}catch(Throwable ignored){}
            return chain.proceed();
        });
        Log.i(TAG,"Wi-Fi corner ready");
    }
    @Override public void onPackageReady(PackageReadyParam p){
        if(!PKG.equals(p.getPackageName()) || !PKG.equals(Application.getProcessName()) || !ready.compareAndSet(false,true))return;
        ui=new Handler(Looper.getMainLooper());
        try{log(Log.INFO,TAG,"SystemUI entry "+Protocol.VERSION+" / API "+Build.VERSION.SDK_INT);}catch(Throwable ignored){}
        try{
            channel=getRemotePreferences(Protocol.CHANNEL);
            lastProbe=channel.getString("probe","");
            channel.registerOnSharedPreferenceChangeListener(commands);
        }catch(Throwable e){warn(e);}
        ClassLoader cl=p.getClassLoader();
        watch=new NetworkWatch(ui,this::networkChanged);
        try{prefs=getRemotePreferences("icons");prefs.registerOnSharedPreferenceChangeListener(listener);refresh();}
        catch(Throwable e){prefs=null;hooks.put("设置通道",Match.reason(e));warn(e);}
        if(prefs!=null){
            install("Compose 动态开关",cl,this::setupState);
            textHook=install("制式文字",cl,this::setupText);
            arrowHook=install("流量箭头",cl,this::setupArrows);
            wifiHook=install("Wi-Fi 角标",cl,this::setupWifi);
            if(wifiHook){
                vpnHook=install("VPN 图标",cl,this::setupVpn);
                if(vpnHook&&!install("VPN 状态",cl,this::setupSecurity))
                    hooks.put("VPN 状态来源","使用网络回调");
            }else hooks.put("VPN 合并","跳过 · 缺少 Wi-Fi 组件");
            if((textHook&&getRat!=null)||wifiHook)mobileHook=install("双卡信号",cl,this::setupMobile);
            else hooks.put("双卡信号","跳过 · 无制式模型或 Wi-Fi 组件");
        }
        initialized=true;
        try{log(Log.INFO,TAG,"Ready "+hooks.toString());}catch(Throwable ignored){}
    }
}

