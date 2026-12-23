package io.github.aiexile.iossignal;

import android.graphics.Insets;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager.LayoutParams;
import android.view.WindowMetrics;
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
    private final Field mode,providers,bottom,radius,height;
    private final Method type,size,setSize;
    private record Dimensions(int width,int height,int radius,int bottom){}
    private final WeakHashMap<View,Dimensions> handles=new WeakHashMap<>();
    private final Set<Object> bars=Collections.newSetFromMap(new WeakHashMap<>());
    private final Method reposition;
    private final Field frame;
    private int lengthDp=Protocol.LENGTH_DEFAULT,bottomTenths=Protocol.BOTTOM_DEFAULT;
    private volatile boolean ready;
    private volatile String insetStatus="等待导航栏窗口",handleStatus="等待手势横条";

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
        mode=field(bar,"mNavBarMode",int.class);
        frame=bar.getDeclaredField("mFrame");
        frame.setAccessible(true);
        reposition=Match.instance(bar,true,"repositionNavigationBar",void.class,int.class);
        reposition.setAccessible(true);
        bottom=field(handle,"mHandleBottom",int.class);
        radius=field(handle,"mRadius",int.class);
        height=field(handle,"mHeight",int.class);
        Class<?> provider=Class.forName("android.view.InsetsFrameProvider",false,cl);
        providers=field(LayoutParams.class,"providedInsets",java.lang.reflect.Array.newInstance(provider,0).getClass());
        type=Match.instance(provider,true,"getType",int.class);
        size=Match.instance(provider,true,"getInsetsSize",Insets.class);
        setSize=Match.instance(provider,true,"setInsetsSize",provider,Insets.class);

        module.hook(layout).intercept(chain->{
            Object result=chain.proceed();
            if(ready&&!NAV.paused()&&result instanceof LayoutParams params)try{
                bars.add(chain.getThisObject());
                insetStatus=adjustInsets(mode.getInt(chain.getThisObject()),params);
            }catch(Exception e){insetStatus="占位调整失败";NAV.error("导航栏占位",e);}
            return result;
        });
        module.hook(attach).intercept(chain->{
            Object result=chain.proceed();
            if(ready&&!NAV.paused())try{
                adjustHandle((View)chain.getThisObject());
            }catch(Exception e){handleStatus="尺寸调整失败";NAV.error("手势横条",e);}
            return result;
        });
        ready=true;
    }

    private String adjustInsets(int navMode,LayoutParams params)throws ReflectiveOperationException{
        if(navMode!=GESTURAL)return "非手势模式";
        if(params.alpha==0||params.gravity!=Gravity.BOTTOM)return "隐藏或侧边导航栏";
        Object[] entries=(Object[])providers.get(params);
        if(entries!=null)for(Object entry:entries){
            if(entry==null||(int)type.invoke(entry)!=WindowInsets.Type.navigationBars())continue;
            // Forced buttons use a null size. Leave that branch, the window frame and
            // mandatorySystemGestures/systemGestures providers under system control.
            Insets old=(Insets)size.invoke(entry);
            if(old==null||old.left!=0||old.top!=0||old.right!=0||old.bottom<=1)return "保留系统占位";
            // Android rounds the reference overlay's non-zero 0.001px up to 1px.
            setSize.invoke(entry,Insets.of(0,0,0,1));
            return "底部占位 "+old.bottom+" → 1 px";
        }
        return "未找到导航栏占位";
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
    }

    private void adjustHandle(View view)throws IllegalAccessException{
        ViewGroup.LayoutParams lp=view.getLayoutParams();
        if(lp==null||lp.width<=0||view.getId()==View.NO_ID||
                !"home_handle".equals(view.getResources().getResourceEntryName(view.getId())))return;
        if(!handles.containsKey(view))
            handles.put(view,new Dimensions(lp.width,height.getInt(view),radius.getInt(view),bottom.getInt(view)));
        applyDimensions(view);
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
        handleStatus=restored?"已恢复系统尺寸":"部分横条恢复失败";
        // Let SystemUI rebuild all rotation-specific providers with our hook dormant.
        insetStatus="已停止调整占位";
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

    String report(){return insetStatus+" · "+handleStatus;}
}
