package io.github.aiexile.iossignal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager.LayoutParams;
import android.view.WindowMetrics;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import static io.github.aiexile.iossignal.Protection.Feature.NAV;

/** ColorOS builds the navigation window and the insets reported to apps separately. */
final class ImmersiveNavigation {
    private static final int GESTURAL=2;
    // Hidden LayoutParams sub-window types. Neither is a system overlay or an IME.
    private static final int TYPE_APPLICATION_MEDIA_OVERLAY=1004,TYPE_APPLICATION_ABOVE_SUB_PANEL=1005;
    private final Field mode,providers,bottom,radius,height;
    private static final int[] APP_WINDOWS={
        LayoutParams.TYPE_BASE_APPLICATION,LayoutParams.TYPE_APPLICATION,
        LayoutParams.TYPE_APPLICATION_STARTING,LayoutParams.TYPE_DRAWN_APPLICATION,
        LayoutParams.TYPE_APPLICATION_PANEL,LayoutParams.TYPE_APPLICATION_MEDIA,
        LayoutParams.TYPE_APPLICATION_SUB_PANEL,LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG,
        TYPE_APPLICATION_MEDIA_OVERLAY,TYPE_APPLICATION_ABOVE_SUB_PANEL
    };
    private final Method type,size,getOverrides,setOverrides;
    private final Constructor<?> override;
    private record Dimensions(int width,int height,int radius,int bottom){}
    private record OrientedDimensions(int width,float bottom,float radius){}
    private final WeakHashMap<View,Dimensions> handles=new WeakHashMap<>();
    private final WeakHashMap<View,OrientedDimensions> oriented=new WeakHashMap<>();
    private final Set<Object> bars=Collections.newSetFromMap(new WeakHashMap<>());
    private final Method reposition;
    private final Field frame;
    private Field barGestures,forcedButtons;
    private Field orientedWidth,orientedBottom,orientedRadius;
    private int lengthDp=Protocol.LENGTH_DEFAULT,bottomTenths=Protocol.BOTTOM_DEFAULT;
    private volatile boolean ready;
    private volatile String insetStatus="等待导航栏窗口",handleStatus="等待手势横条";
    private volatile String backgroundStatus="未匹配导航栏背景";

    private static Field field(Class<?> owner,String name,Class<?> expected)throws ReflectiveOperationException{
        Field f=owner.getDeclaredField(name);
        if(f.getType()!=expected||Modifier.isStatic(f.getModifiers()))throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    ImmersiveNavigation(Main module,ClassLoader cl)throws Exception{
        Class<?> bar=Match.owner(cl,"com.android.systemui.navigationbar.views.NavigationBar");
        Class<?> handle=Match.owner(cl,"com.oplus.systemui.navigationbar.gesture.sidegesture.OplusNavigationHandle").asSubclass(View.class);
        Method layout=Match.instance(bar,true,"getBarLayoutParamsForRotation",LayoutParams.class,int.class,WindowMetrics.class);
        Method attach=Match.instance(handle,true,"onAttachedToWindow",void.class);
        Method vertical=Match.instance(handle,true,"setVertical",void.class,boolean.class);
        mode=field(bar,"mNavBarMode",int.class);
        frame=bar.getDeclaredField("mFrame");
        frame.setAccessible(true);
        reposition=Match.instance(bar,true,"repositionNavigationBar",void.class,int.class);
        reposition.setAccessible(true);
        bottom=field(handle,"mHandleBottom",int.class);
        radius=field(handle,"mRadius",int.class);
        height=field(handle,"mHeight",int.class);
        Class<?> provider=Class.forName("android.view.InsetsFrameProvider",false,cl);
        providers=field(LayoutParams.class,"providedInsets",Array.newInstance(provider,0).getClass());
        type=Match.instance(provider,true,"getType",int.class);
        size=Match.instance(provider,true,"getInsetsSize",Insets.class);
        Class<?> item=Class.forName("android.view.InsetsFrameProvider$InsetsSizeOverride",false,cl);
        Class<?> items=Array.newInstance(item,0).getClass();
        override=item.getConstructor(int.class,Insets.class);
        getOverrides=Match.instance(provider,true,"getInsetsSizeOverrides",items);
        setOverrides=Match.instance(provider,true,"setInsetsSizeOverrides",provider,items);

        module.hook(layout).intercept(chain->{
            Object result=chain.proceed();
            if(result instanceof LayoutParams params)try{
                Object owner=chain.getThisObject();
                boolean active=ready&&!NAV.paused();
                if(active)bars.add(owner);
                insetStatus=adjustInsets(owner,params,active);
            }catch(Exception e){insetStatus="占位调整失败";NAV.error("导航栏占位",e);}
            return result;
        });
        module.hook(attach).intercept(chain->{
            Object result=chain.proceed();
            if(ready&&!NAV.paused())try{
                adjustHandle((View)chain.getThisObject(),false);
            }catch(Exception e){handleStatus="尺寸调整失败";NAV.error("手势横条",e);}
            return result;
        });
        module.hook(vertical).intercept(chain->{
            Object result=chain.proceed();
            if(ready&&!NAV.paused())try{
                adjustHandle((View)chain.getThisObject(),true);
            }catch(Exception e){handleStatus="尺寸调整失败";NAV.error("手势横条横屏",e);}
            return result;
        });
        installBackground(module,cl,bar);
        installOptionalHooks(module,cl);
        ready=true;
    }

    private void installBackground(Main module,ClassLoader cl,Class<?> bar){
        try{
            Class<?> edge=Match.owner(cl,Protocol.SYSTEM+".navigationbar.gestural.EdgeBackGestureHandler");
            forcedButtons=field(edge,"mIsButtonForcedVisible",boolean.class);
            barGestures=field(bar,"mEdgeBackGestureHandler",edge);
            Class<?> nav=Match.owner(cl,Protocol.SYSTEM+".navigationbar.views.NavigationBarView").asSubclass(View.class);
            Field navMode=field(nav,"mNavBarMode",int.class);
            Field gestures=field(nav,"mEdgeBackGestureHandler",edge);
            Class<?> background=Match.owner(cl,Protocol.SYSTEM+".shared.statusbar.phone.BarTransitions$BarBackgroundDrawable")
                .asSubclass(Drawable.class);
            Method draw=Match.instance(background,true,"draw",void.class,Canvas.class);
            module.hook(draw).intercept(chain->{
                // A cancelled edge swipe can reveal the transient bar in any orientation.
                // Clip its fill and gradient while SystemUI advances the transition.
                Canvas clip=null;
                if(ready&&!NAV.paused()&&chain.getThisObject() instanceof Drawable layer
                        &&layer.getCallback() instanceof View view&&nav.isInstance(view)
                        &&view.getBackground()==layer&&chain.getArg(0) instanceof Canvas canvas)try{
                    if(gestureBar(view,navMode,gestures)){
                        backgroundStatus="手势导航栏背景已隐藏";
                        clip=canvas;
                    }else backgroundStatus="使用系统背景";
                }catch(Exception e){NAV.error("手势导航栏背景",e);}
                if(clip==null)return chain.proceed();
                int saved=clip.save();
                try{
                    clip.clipRect(0,0,0,0);
                    return chain.proceed();
                }finally{clip.restoreToCount(saved);}
            });
            backgroundStatus="等待导航栏绘制";
        }catch(Exception|LinkageError e){ModuleLog.error("手势导航栏背景接口",e);}
    }

    private boolean gestureBar(Object owner,Field navMode,Field gestures)throws IllegalAccessException{
        if(gestures==null||navMode.getInt(owner)!=GESTURAL)return false;
        Object handler=gestures.get(owner);
        return handler!=null&&!forcedButtons.getBoolean(handler);
    }

    private void installOptionalHooks(Main module,ClassLoader cl){
        try{
            Class<?> navHandle=Match.owner(cl,"com.android.systemui.navigationbar.gestural.NavigationHandle").asSubclass(View.class);
            Class<?> secondary=Match.owner(cl,"com.android.systemui.navigationbar.gestural.QuickswitchOrientedNavHandle").asSubclass(navHandle);
            Method delta=Match.instance(secondary,true,"setDeltaRotation",void.class,int.class);
            orientedWidth=field(secondary,"mWidth",int.class);
            orientedBottom=field(navHandle,"mBottom",float.class);
            orientedRadius=field(navHandle,"mRadius",float.class);
            module.hook(delta).intercept(chain->{
                Object result=chain.proceed();
                if(ready&&!NAV.paused())try{
                    adjustOriented((View)chain.getThisObject());
                }catch(Exception e){NAV.error("横屏副横条",e);}
                return result;
            });
        }catch(ReflectiveOperationException|LinkageError e){ModuleLog.error("横屏副横条接口",e);}
        try{
            Class<?> follow=Match.owner(cl,"com.oplus.systemui.navigationbar.gesture.sidegesture.animator.OplusHandleFollowHandAnimator");
            Method followY=Match.instance(follow,true,"startFollowHandYAnimator",void.class,float.class);
            Field followContext=field(follow,"context",Context.class);
            // Adjust only the target of the existing spring. SystemUI owns the
            // reveal, gesture recognition, release and return animations.
            module.hook(followY).intercept(chain->{
                Object[] args=null;
                if(ready&&!NAV.paused()&&chain.getArg(0) instanceof Float dy)try{
                    Context ctx=(Context)followContext.get(chain.getThisObject());
                    if(ctx!=null)args=new Object[]{Protocol.handleFollowY(dy,ctx.getResources().getDisplayMetrics().density)};
                }catch(Exception e){NAV.error("手势横条上滑幅度",e);}
                return args==null?chain.proceed():chain.proceed(args);
            });
        }catch(ReflectiveOperationException|LinkageError e){ModuleLog.error("手势横条上滑接口",e);}
    }

    private String adjustInsets(Object bar,LayoutParams params,boolean active)throws ReflectiveOperationException{
        Object[] entries=(Object[])providers.get(params);
        if(entries!=null)for(Object entry:entries){
            if(entry==null||(int)type.invoke(entry)!=WindowInsets.Type.navigationBars())continue;
            Insets old=(Insets)size.invoke(entry);
            Insets app=old;
            if(active&&params.alpha!=0&&gestureBar(bar,mode,barGestures))
                app=appInsets(params.gravity,old);
            // WindowManager uses the original frame for gesture handling and animation
            // travel. It registers overrides by index when adding the window, so keep
            // the same slots for every rotation, including button mode and restore().
            Object[] existing=(Object[])getOverrides.invoke(entry);
            int count=existing==null?0:existing.length;
            Object[] items=(Object[])Array.newInstance(override.getDeclaringClass(),count+APP_WINDOWS.length);
            if(count>0)System.arraycopy(existing,0,items,0,count);
            for(int i=0;i<APP_WINDOWS.length;i++)items[count+i]=override.newInstance(APP_WINDOWS[i],app);
            setOverrides.invoke(entry,(Object)items);
            return app==old?"保留系统占位":"应用占位 1 px · 系统原生动画";
        }
        return "未找到导航栏占位";
    }

    private static Insets appInsets(int gravity,Insets old){
        if(gravity==Gravity.BOTTOM&&old!=null&&old.left==0&&old.top==0&&old.right==0&&old.bottom>1)
            return Insets.of(0,0,0,1);
        // Side providers can inherit the full window width via a null size.
        if(gravity==Gravity.LEFT&&(old==null||old.left>1&&old.top==0&&old.right==0&&old.bottom==0))
            return Insets.of(1,0,0,0);
        if(gravity==Gravity.RIGHT&&(old==null||old.right>1&&old.top==0&&old.left==0&&old.bottom==0))
            return Insets.of(0,0,1,0);
        return old;
    }

    void resize(int length,int gap){
        if(NAV.paused())return;
        length=Protocol.handleLength(length);
        gap=Protocol.handleBottom(gap);
        if(lengthDp==length&&bottomTenths==gap)return;
        lengthDp=length;
        bottomTenths=gap;
        for(View view:handles.keySet())if(view.isAttachedToWindow())try{
            applyDimensions(view);
        }catch(Exception e){handleStatus="尺寸调整失败";NAV.error("手势横条",e);}
        for(View view:oriented.keySet())if(view.isAttachedToWindow())try{
            applyOriented(view);
        }catch(Exception e){NAV.error("横屏副横条",e);}
    }

    private void adjustHandle(View view,boolean fromSetVertical)throws IllegalAccessException{
        ViewGroup.LayoutParams lp=view.getLayoutParams();
        if(lp==null||view.getId()==View.NO_ID
                ||!"home_handle".equals(view.getResources().getResourceEntryName(view.getId())))return;
        Dimensions saved=handles.get(view);
        if(saved==null){
            if(lp.width<=0)return;
            handles.put(view,new Dimensions(lp.width,height.getInt(view),radius.getInt(view),bottom.getInt(view)));
        }else if(fromSetVertical&&lp.width>0){
            // SystemUI just refreshed lp.width for the new orientation; keep it for restore().
            handles.put(view,new Dimensions(lp.width,saved.height(),saved.radius(),saved.bottom()));
        }
        applyDimensions(view);
    }

    private void adjustOriented(View view)throws IllegalAccessException{
        if(orientedWidth==null||orientedBottom==null||orientedRadius==null)return;
        if(!oriented.containsKey(view))
            oriented.put(view,new OrientedDimensions(orientedWidth.getInt(view),
                orientedBottom.getFloat(view),orientedRadius.getFloat(view)));
        applyOriented(view);
    }

    void restore(){
        if(!ready)return;
        ready=false;
        boolean restored=true;
        for(var entry:handles.entrySet())try{
            View view=entry.getKey();
            Dimensions original=entry.getValue();
            height.setInt(view,original.height());
            radius.setInt(view,original.radius());
            bottom.setInt(view,original.bottom());
            ViewGroup.LayoutParams lp=view.getLayoutParams();
            if(lp!=null&&lp.width!=original.width()){
                lp.width=original.width();
                view.setLayoutParams(lp);
            }
            view.invalidate();
        }catch(Exception|LinkageError e){restored=false;ModuleLog.error("恢复手势横条",e);}
        handles.clear();
        for(var entry:oriented.entrySet())try{
            View view=entry.getKey();
            OrientedDimensions original=entry.getValue();
            orientedWidth.setInt(view,original.width());
            orientedBottom.setFloat(view,original.bottom());
            orientedRadius.setFloat(view,original.radius());
            view.invalidate();
        }catch(Exception|LinkageError e){restored=false;ModuleLog.error("恢复横屏副横条",e);}
        oriented.clear();
        handleStatus=restored?"已恢复系统尺寸":"部分横条恢复失败";
        // Let SystemUI rebuild all rotation-specific providers with our hook dormant.
        insetStatus="已停止调整占位";
        backgroundStatus="使用系统背景";
        for(Object bar:bars)try{
            if(frame.get(bar) instanceof View v&&v.isAttachedToWindow()&&v.getDisplay()!=null)
                reposition.invoke(bar,v.getDisplay().getRotation());
        }catch(Exception|LinkageError e){insetStatus="恢复占位失败";ModuleLog.error("恢复导航栏占位",e);}
        bars.clear();
    }

    private void applyDimensions(View view)throws IllegalAccessException{
        ViewGroup.LayoutParams lp=view.getLayoutParams();
        float density=view.getResources().getDisplayMetrics().density;
        // Keep ColorOS drawing, dark/light sampling, burn-in protection and press animations.
        height.setInt(view,Math.max(1,(int)(4*density)));
        radius.setInt(view,Math.round(20*density));
        int gap=Math.round(bottomTenths/10f*density);
        bottom.setInt(view,gap);
        int width=Math.round(lengthDp*density);
        if(lp.width!=width){
            lp.width=width;
            view.setLayoutParams(lp);
        }
        view.invalidate();
        handleStatus="横条宽 "+width+" px · 距底部 "+gap+" px";
    }

    private void applyOriented(View view)throws IllegalAccessException{
        float density=view.getResources().getDisplayMetrics().density;
        orientedWidth.setInt(view,Math.round(lengthDp*density));
        orientedBottom.setFloat(view,bottomTenths/10f*density);
        orientedRadius.setFloat(view,Math.max(.5f,2f*density));
        view.invalidate();
    }

    String report(){return insetStatus+" · "+handleStatus+" · "+backgroundStatus;}
}
