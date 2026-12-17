package cn.aiexile.pui.networktext;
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
    private static final String PKG = "com.android.systemui", TAG = "PuiSignal";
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
    private final Paint labelPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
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
            if(arrowState!=null)writeState.invoke(arrowState,Boolean.valueOf(arrows));
            updateMobiles();
            watch.signal();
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
    private void setupText(ClassLoader cl)throws Exception{
        Class<?> owner=Class.forName(PKG+".statusbar.pipeline.shared.ui.composable.OplusStackedMobileIconLayoutStrategyKt",false,cl);
        try{
            Class<?> sk=Class.forName("androidx.compose.runtime.SnapshotStateKt",false,cl);
            Class<?> policy=Class.forName("androidx.compose.runtime.SnapshotMutationPolicy",false,cl);
            readState=Class.forName("androidx.compose.runtime.State",false,cl).getMethod("getValue");
            writeState=Class.forName("androidx.compose.runtime.MutableState",false,cl).getMethod("setValue",Object.class);
            arrowState=sk.getMethod("mutableStateOf",Object.class,policy).invoke(null,Boolean.valueOf(arrows),sk.getMethod("structuralEqualityPolicy").invoke(null));
            state=sk.getMethod("mutableStateOf",Object.class,policy).invoke(null,Boolean.valueOf(hide),sk.getMethod("structuralEqualityPolicy").invoke(null));
        }catch(Throwable e){warn(e);}
        for(Method m:owner.getDeclaredMethods()){
            Class<?>[] p=m.getParameterTypes();
            if(!Modifier.isStatic(m.getModifiers()) || !m.getName().startsWith("NetworkTypeText-") || m.getReturnType()!=void.class
                || p.length!=13 || !p[1].getName().endsWith(".OplusNetworkTypeTextModel") || p[2]!=long.class
                || p[3].getName().equals("androidx.compose.ui.Modifier")==false || p[11]!=int.class)continue;
            try{getRat=p[1].getMethod("getNetworkTypeText");getRat.setAccessible(true);}catch(Throwable ignored){}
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
            Log.i(TAG,"Compose text ready");
            return;
        }
        Log.w(TAG,"No matched text view");
    }
    private boolean showLarge(){return large&&cell&&!wifi&&!rat.isEmpty();}
    private void observeRat(Object model){
        if(getRat==null||model==null)return;
        try{
            Object type=getRat.invoke(model);
            if(type==null)return;
            String full=type.getClass().getName();
            String name=full.substring(full.lastIndexOf('$')+1);
            lastType=name;
            String next=name.startsWith("Five")||name.startsWith("NR")||name.startsWith("Tigo5G")?"5G":
                name.startsWith("Four")||name.startsWith("LTE")?"4G":"";
            if(!rat.equals(next)){
                rat=next;
                ui.removeCallbacks(updateMobile);ui.post(updateMobile);
            }
        }catch(Throwable error){lastType=error.getClass().getSimpleName();}
    }
    private void setupArrows(ClassLoader cl)throws Exception{
        Class<?> model=Class.forName("com.oplus.systemui.statusbar.pipeline.ui.viewmodel.OplusStackedMobileIconViewModelImpl",false,cl);
        // The ROM uses resource 0 for the "no activity painter" branch.
        hook(model.getDeclaredMethod("getActivityIndicatorIconResId")).intercept(chain->{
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
        int reserve=showLarge()?Math.round(23f*d):wifi?Math.round(1.5f*d):0;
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
            if(!wifi||host.getVisibility()!=View.VISIBLE||!host.isShown()||host.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR)return 0;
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
        Class<?> type=Class.forName("com.oplus.systemui.statusbar.pipeline.shared.ui.view.OplusSingleBindableStatusBarComposeIconView",false,cl);
        mobileSlot=type.getMethod("getSlot");
        try{mobileOffset=type.getMethod("getTransXForCoord");}catch(Throwable ignored){}
        try{
            hook(type.getDeclaredMethod("dump",java.io.PrintWriter.class,String[].class)).intercept(chain->{
                Object result=chain.proceed();
                try{
                    java.io.PrintWriter out=(java.io.PrintWriter)chain.getArg(0);
                    out.println("      PuiSignal wifi="+wifi+" cell="+cell+" vpn="+vpn+" merge="+merge+" large="+large+
                        " arrows="+arrows+" rat="+rat+" model="+lastType+" show="+showLarge()+
                        " security="+watch.usingController+" gapFixPx="+maxCorrection);
                }catch(Throwable ignored){}
                return result;
            });
        }catch(Throwable ignored){}
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT,500,false));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        hook(type.getDeclaredMethod("dispatchDraw",Canvas.class)).intercept(chain->{
            Object result=chain.proceed();
            try{
                ViewGroup host=(ViewGroup)chain.getThisObject();
                if(!"stacked_mobile".equals(mobileSlot.invoke(host)))return result;
                watch.start(host.getContext());
                if(mobileViews.add(host)){
                    host.post(updateMobile);
                    View inner=compose(host);
                    if(inner!=null&&mobileOffset!=null&&wifiOffset!=null)new Gap(host,inner);
                }
                if(!showLarge()||((Integer)visibleState.invoke(host))!=0)return result;
                View content=compose(host);
                if(content==null||!content.isShown())return result;
                float d=host.getResources().getDisplayMetrics().density;
                float start=content.getRight();
                if(host.getWidth()-start<20*d)return result;
                labelPaint.setTextSize(13.1f*d);
                labelPaint.setColor(tint(host,null));
                float x=start+13f*d;
                float y=host.getHeight()*.5f-(labelPaint.ascent()+labelPaint.descent())*.5f;
                ((Canvas)chain.getArg(0)).drawText(rat,x,y,labelPaint);
            }catch(Throwable ignored){}
            return result;
        });
    }
    private void setupSecurity(ClassLoader cl)throws Exception{
        Class<?> controller=Class.forName(PKG+".statusbar.policy.SecurityControllerImpl",false,cl);
        Method enabled=controller.getDeclaredMethod("isVpnEnabled");
        enabled.setAccessible(true);
        hook(controller.getDeclaredMethod("fireCallbacks")).intercept(chain->{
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
        watch.start(host.getContext());
        if(signalId==0)signalId=host.getResources().getIdentifier("wifi_signal","id",PKG);
        if(signalId==0)return;
        View child=host.findViewById(signalId);
        if(!(child instanceof ImageView)||child.getWidth()==0)return;
        WeakReference<Corner> ref=signals.get(host);
        Corner old=ref==null?null:ref.get();
        boolean wanted=merge&&wifi&&vpn;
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
        Class<?> type=Class.forName("com.oplus.systemui.statusbar.phone.signal.widget.OplusModernStatusBarWifiView",false,cl);
        visibleState=type.getMethod("getVisibleState");
        try{wifiOffset=type.getMethod("getTransXForCoord");}catch(Throwable ignored){}
        try{appliedTint=type.getMethod("getLastAppliedTint");}catch(Throwable e){warn(e);}
        try{
            iconType=Class.forName(PKG+".statusbar.StatusBarIconView",false,cl);
            decorColor=iconType.getDeclaredField("mDecorColor");
            decorColor.setAccessible(true);
            hook(iconType.getDeclaredMethod("setDecorColor",int.class)).intercept(chain->{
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
        watch=new NetworkWatch(ui,this::networkChanged);
        try{prefs=getRemotePreferences("icons");prefs.registerOnSharedPreferenceChangeListener(listener);refresh();}catch(Throwable e){warn(e);}
        ClassLoader cl=p.getClassLoader();
        try{setupText(cl);}catch(Throwable e){warn(e);}
        try{setupArrows(cl);}catch(Throwable e){warn(e);}
        try{setupSecurity(cl);}catch(Throwable e){warn(e);}
        try{setupWifi(cl);setupVpn(cl);}catch(Throwable e){warn(e);}
        try{setupMobile(cl);}catch(Throwable e){warn(e);}
    }
}

