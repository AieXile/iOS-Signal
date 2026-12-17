package cn.aiexile.pui.networktext;
import android.app.Application;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.*;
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
    private static final String PKG = "com.android.systemui", TAG = "PuiSignal";
    private final AtomicBoolean ready=new AtomicBoolean(), textSeen=new AtomicBoolean(), wifiSeen=new AtomicBoolean();
    private volatile boolean hide=true, merge=true, wifi=false, vpn=false;
    private Handler ui;
    private SharedPreferences prefs;
    private final Set<View> wifiViews=Collections.newSetFromMap(new WeakHashMap<View,Boolean>());
    private final Set<View> vpnViews=Collections.newSetFromMap(new WeakHashMap<View,Boolean>());
    private final KeyMark badge=new KeyMark();
    private java.lang.reflect.Field decorColor;
    private Class<?> iconType;
    private final Map<View,java.lang.ref.WeakReference<ImageView>> signals=new WeakHashMap<>();
    private Object state;
    private Method readState,writeState,getSlot,visibleState,appliedTint;
    private int signalId;
    private long retryAfter;
    private final Tracker wifiTracker=new Tracker(false),vpnTracker=new Tracker(true);
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->ui.post(this::refresh);

    private void refresh(){
        try {
            hide=prefs.getBoolean("hide",true);
            merge=prefs.getBoolean("merge",true);
            if(state!=null)writeState.invoke(state,Boolean.valueOf(hide));
            for(View v:new ArrayList<>(vpnViews)){
                if(v!=null){v.requestLayout(); v.invalidate();if(v.getParent()!=null)v.getParent().requestLayout();}
            }
            redraw();
            Log.i(TAG,"settings hide="+hide+" merge="+merge);
        } catch(Throwable e){warn(e);}
    }
    private static void warn(Throwable e){Log.w(TAG,"Skipped: "+e.getClass().getSimpleName()+" "+e.getMessage());}
    private void redraw(){
        for(View v:new ArrayList<>(wifiViews)) if(v!=null){
            v.invalidate();
            v.postInvalidateOnAnimation();
            invalidateSignal(v);
        }
    }
    private void invalidateSignal(View host){
        java.lang.ref.WeakReference<ImageView> ref=signals.get(host);
        ImageView img=ref==null?null:ref.get();
        if(img!=null)img.postInvalidateOnAnimation();
    }
    private void setupText(ClassLoader cl)throws Exception{
        Class<?> owner=Class.forName(PKG+".statusbar.pipeline.shared.ui.composable.OplusStackedMobileIconLayoutStrategyKt",false,cl);
        try{
            Class<?> sk=Class.forName("androidx.compose.runtime.SnapshotStateKt",false,cl);
            Class<?> policy=Class.forName("androidx.compose.runtime.SnapshotMutationPolicy",false,cl);
            readState=Class.forName("androidx.compose.runtime.State",false,cl).getMethod("getValue");
            writeState=Class.forName("androidx.compose.runtime.MutableState",false,cl).getMethod("setValue",Object.class);
            state=sk.getMethod("mutableStateOf",Object.class,policy).invoke(null,Boolean.valueOf(hide),sk.getMethod("structuralEqualityPolicy").invoke(null));
        }catch(Throwable e){warn(e);}
        for(Method m:owner.getDeclaredMethods()){
            Class<?>[] p=m.getParameterTypes();
            if(!Modifier.isStatic(m.getModifiers()) || !m.getName().startsWith("NetworkTypeText-") || m.getReturnType()!=void.class
                || p.length!=13 || !p[1].getName().endsWith(".OplusNetworkTypeTextModel") || p[2]!=long.class
                || p[3].getName().equals("androidx.compose.ui.Modifier")==false || p[11]!=int.class)continue;
            hook(m).intercept(chain->{
                boolean blank=hide;
                if(state!=null)try{blank=Boolean.TRUE.equals(readState.invoke(state));}catch(Throwable ignored){}
                if(textSeen.compareAndSet(false,true)) Log.i(TAG,"Compose network text reached");
                Object[] args=chain.getArgs().toArray();
                // Supply transparent Color only to the RAT label, keeping its original semantics.
                if(blank)args[2]=Long.valueOf(0L);
                args[11]=Integer.valueOf(((Integer)args[11]&~(7<<7)) | (4<<7));
                return chain.proceed(args);
            });
            Log.i(TAG,"Compose text ready");
            return;
        }
        Log.w(TAG,"No matched text view");
    }
    // Android delivers existing matches upon registration. Keep a set for each
    // request, so overlapping VPN handoffs don't clear a newer connection.
    private final class Tracker extends ConnectivityManager.NetworkCallback {
        final boolean isTunnel;
        final Set<Network> active=new HashSet<>();
        boolean registered;
        Tracker(boolean tunnel){isTunnel=tunnel;}
        void start(ConnectivityManager manager){
            if(registered)return;
            NetworkRequest.Builder b=new NetworkRequest.Builder().clearCapabilities();
            if(isTunnel)b.addTransportType(NetworkCapabilities.TRANSPORT_VPN);
            else b.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                  .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
            manager.registerNetworkCallback(b.build(),this,ui);
            registered=true;
        }
        private void change(Network n,boolean available){
            if(available)active.add(n);else active.remove(n);
            boolean value=!active.isEmpty();
            if(isTunnel)vpn=value;else wifi=value;
            try{redraw();}catch(Throwable e){warn(e);}
        }
        @Override public void onAvailable(Network n){change(n,true);}
        @Override public void onLost(Network n){change(n,false);}
    }
    private void ensureNetwork(View view){
        if(wifiTracker.registered&&vpnTracker.registered)return;
        long now=SystemClock.elapsedRealtime();
        if(now<retryAfter)return;
        retryAfter=now+3000;
        ConnectivityManager cm=view.getContext().getSystemService(ConnectivityManager.class);
        if(cm==null)return;
        try{wifiTracker.start(cm);vpnTracker.start(cm);}catch(Throwable e){warn(e);}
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
        getSlot=icon.getMethod("getSlot");
        Method visible=icon.getDeclaredMethod("isIconVisible");
        hook(visible).intercept(chain->{
            Object result=chain.proceed();
            if(Boolean.TRUE.equals(result) && isVpn((View)chain.getThisObject()) && merge) return Boolean.FALSE;
            return result;
        });
        Class<?> stat=Class.forName("com.oplus.systemui.statusbar.widget.StatIconView",false,cl);
        hook(stat.getDeclaredMethod("onDraw",Canvas.class)).intercept(chain->{
            if(merge && isVpn((View)chain.getThisObject())) return null;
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
        if(appliedTint!=null)try{
            int actual=(Integer)appliedTint.invoke(host);
            if(Color.alpha(actual)>0)return actual;
        }catch(Throwable ignored){}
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
                if(!merge||!wifi||!vpn||!img.isShown()||img.getDrawable()==null||((Integer)visibleState.invoke(host))!=0)return;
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
        ensureNetwork(host);
        if(signalId==0)signalId=host.getResources().getIdentifier("wifi_signal","id",PKG);
        if(signalId==0)return;
        View child=host.findViewById(signalId);
        if(!(child instanceof ImageView)||child.getWidth()==0)return;
        java.lang.ref.WeakReference<ImageView> prev=signals.get(host);
        if(prev!=null&&prev.get()==child)return;
        ImageView img=(ImageView)child;
        Corner mark=new Corner(host,img);
        mark.setBounds(0,0,img.getWidth(),img.getHeight());
        img.getOverlay().add(mark);
        signals.put(host,new java.lang.ref.WeakReference<>(img));
        img.postInvalidateOnAnimation();
    }
    private void setupWifi(ClassLoader cl)throws Exception{
        Class<?> type=Class.forName("com.oplus.systemui.statusbar.phone.signal.widget.OplusModernStatusBarWifiView",false,cl);
        visibleState=type.getMethod("getVisibleState");
        try{appliedTint=type.getMethod("getLastAppliedTint");}catch(Throwable e){warn(e);}
        try{
            iconType=Class.forName(PKG+".statusbar.StatusBarIconView",false,cl);
            decorColor=iconType.getDeclaredField("mDecorColor");
            decorColor.setAccessible(true);
            hook(iconType.getDeclaredMethod("setDecorColor",int.class)).intercept(chain->{
                Object result=chain.proceed();
                ViewParent parent=((View)chain.getThisObject()).getParent();
                if(type.isInstance(parent))invalidateSignal((View)parent);
                return result;
            });
        }catch(Throwable e){warn(e);}
        try{
            Class<?> base=Class.forName(PKG+".statusbar.pipeline.shared.ui.view.ModernStatusBarView",false,cl);
            for(Method method:base.getDeclaredMethods()){
                if(!method.getName().equals("onDarkChangedWithContrast"))continue;
                hook(method).intercept(chain->{
                    Object result=chain.proceed();
                    if(type.isInstance(chain.getThisObject()))invalidateSignal((View)chain.getThisObject());
                    return result;
                });
            }
        }catch(Throwable e){warn(e);}
        hook(type.getDeclaredMethod("dispatchDraw",Canvas.class)).intercept(chain->{
            try{attach((ViewGroup)chain.getThisObject());}catch(Throwable ignored){}
            return chain.proceed();
        });
        Log.i(TAG,"Wi-Fi corner ready");
    }
    @Override public void onPackageReady(PackageReadyParam p){
        if(!PKG.equals(p.getPackageName()) || !PKG.equals(Application.getProcessName()) || Build.VERSION.SDK_INT!=37
                || !"PLZ110".equals(Build.MODEL) || !ready.compareAndSet(false,true))return;
        ui=new Handler(Looper.getMainLooper());
        try{prefs=getRemotePreferences("icons");prefs.registerOnSharedPreferenceChangeListener(listener);refresh();}catch(Throwable e){warn(e);}
        ClassLoader cl=p.getClassLoader();
        try{setupText(cl);}catch(Throwable e){warn(e);}
        try{setupWifi(cl);setupVpn(cl);}catch(Throwable e){warn(e);}
    }
}

