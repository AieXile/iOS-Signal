package io.github.aiexile.iossignal;

import android.graphics.Typeface;
import android.content.res.Resources;
import android.os.Looper;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import java.util.WeakHashMap;
import static io.github.aiexile.iossignal.Tuning.Option.*;

/** The status bar Clock's padding and text size are in dp, including on ColorOS. */
final class StatusClock {
    private final WeakHashMap<TextView,Original> clocks=new WeakHashMap<>();
    private final Tuning tuning;
    private Method refreshWidth,headerWidth;
    private Class<?> header;
    private Field statusEnd,headerEnd;
    private int sizeId,measureHits;
    private Resources measuring;
    StatusClock(Tuning tuning){this.tuning=tuning;}

    // ColorOS writes stat_clock_size directly to TextPaint before measuring minutes.
    // Scope the override to the tagged clock, its Resources and this call stack.
    void installMeasure(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Class.forName("com.oplus.systemui.statusbar.widget.StatClock",false,loader)
            .asSubclass(TextView.class);
        Method measure=Match.instance(type,true,"onMeasure",void.class,int.class,int.class);
        refreshWidth=Match.instance(type,true,"refreshWidth",void.class);
        refreshWidth.setAccessible(true);
        module.hook(Resources.class.getMethod("getDimensionPixelSize",int.class)).intercept(chain->{
            Resources active=measuring;
            if(active!=null&&active==chain.getThisObject()&&Looper.myLooper()==Looper.getMainLooper()
                    &&(int)chain.getArg(0)==sizeId&&tuning.get(SIZE)>0){
                measureHits++;
                return tuning.clockPixels(active.getDisplayMetrics().density);
            }
            return chain.proceed();
        });
        statusEnd=paddingField(type,"paddingEnd");
        scoped(module,measure,true);
        scoped(module,Match.instance(type,true,"reloadStatClockDimens",void.class));
    }
    void installHeader(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Match.owner(loader,"com.oplus.systemui.qs.widget.OplusQSClock").asSubclass(TextView.class);
        headerWidth=Match.instance(type.getSuperclass(),true,"refreshWidth",void.class);
        headerWidth.setAccessible(true);
        headerEnd=paddingField(type,"mPaddingEnd");
        // QsClock and SimpleQsClock both measure minutes through this base method.
        scoped(module,Match.instance(type,true,"calculateMinutesTextWidth",float.class));
        scoped(module,Match.instance(type,true,"reloadDimens",void.class));
        scoped(module,Match.instance(type,true,"onConfigurationChanged",void.class,Configuration.class));
        scoped(module,Match.instance(type,true,"onFinishInflate",void.class));
        scoped(module,Match.instance(type,true,"onMeasure",void.class,int.class,int.class),true);
        header=type;
    }
    private static Field paddingField(Class<?> type,String name){
        try{
            Field field=type.getDeclaredField(name);
            if(field.getType()==int.class&&!java.lang.reflect.Modifier.isStatic(field.getModifiers())){
                field.setAccessible(true);
                return field;
            }
        }catch(ReflectiveOperationException|RuntimeException ignored){}
        return null;
    }
    private void scoped(XposedInterface module,Method method){scoped(module,method,false);}
    private void scoped(XposedInterface module,Method method,boolean measure){
        module.hook(method).intercept(chain->{
            TextView clock=(TextView)chain.getThisObject();
            if(Looper.myLooper()!=Looper.getMainLooper())return chain.proceed();
            if(measure&&tuning.customClock())try{apply(clock);}catch(RuntimeException ignored){}
            if(tuning.get(SIZE)==0)return chain.proceed();
            Resources previous=measuring;
            try{
                measuring=null;
                Original saved=clocks.get(clock);
                if(saved!=null&&!saved.systemDimensions){
                    Resources res=clock.getResources();
                    if(sizeId==0)sizeId=res.getIdentifier("stat_clock_size","dimen",Protocol.SYSTEM);
                    if(sizeId!=0){
                        if(saved.size==0)saved.size=res.getDimensionPixelSize(sizeId);
                        measuring=res;
                    }
                }
                return chain.proceed();
            }finally{measuring=previous;}
        });
    }
    String report(){
        StringBuilder out=new StringBuilder("时钟字号资源命中=").append(measureHits);
        for(TextView v:clocks.keySet())if(v!=null&&v.isAttachedToWindow())
            out.append("  ").append(v.getClass().getSimpleName()).append("=").append(v.getTextSize()).append(" px  宽=").append(v.getWidth())
                .append(" px  可见=").append(v.isShown());
        return out.toString();
    }
    void watch(TextView clock){
        if(clock.getId()==View.NO_ID)return;
        String id=clock.getResources().getResourceEntryName(clock.getId());
        boolean qs=header!=null&&header.isInstance(clock);
        if(!"clock".equals(id)&&!(qs&&("qs_footer_clock".equals(id)||"oplus_qs_clock".equals(id))))return;
        if(clocks.containsKey(clock))return;
        clocks.put(clock,new Original("qs_footer_clock".equals(id)));
        // Let the StatClock subclass finish setting its own defaults first.
        clock.post(()->apply(clock));
    }
    void refresh(){for(TextView clock:clocks.keySet())if(clock!=null)apply(clock);}
    int count(){return clocks.size();}
    private static final class Original {
        float size;
        Typeface face,weighted;
        int weight;
        // ColorOS scales qs_footer_clock from its native size in both shade layouts.
        // Keep its text, minute measurement and padding on the same system dimensions.
        final boolean systemDimensions;
        Original(boolean systemDimensions){this.systemDimensions=systemDimensions;}
        int originalEnd,appliedEnd;
        boolean endChanged;
        // StatClock adds paddingStart itself. The QS subclasses only add mPaddingEnd.
        boolean syncEnd(TextView view,Field field,boolean qs,boolean left,boolean right){
            if(field==null||(!endChanged&&!right&&!(qs&&left)))return false;
            try{
                int current=field.getInt(view);
                if(!endChanged||current!=appliedEnd)originalEnd=current;
                endChanged=right||(qs&&left);
                appliedEnd=(right?view.getPaddingRight():originalEnd)+(qs&&left?view.getPaddingLeft():0);
                if(current==appliedEnd)return false;
                field.setInt(view,appliedEnd);
                return true;
            }catch(IllegalAccessException ignored){return false;}
        }
        final int[] edges=new int[4];
        final boolean[] changed=new boolean[4];
        int edge(int i,int current,int value,float d){
            if(!changed[i])edges[i]=current;
            changed[i]=value!=0;
            return changed[i]?Math.round(value*d/10f):edges[i];
        }
    }
    void apply(TextView clock){
        Original saved=clocks.get(clock);
        if(saved==null)return;
        float d=clock.getResources().getDisplayMetrics().density;
        float oldSize=clock.getTextSize();
        boolean qs=header!=null&&header.isInstance(clock);
        Method width=qs?headerWidth:refreshWidth;
        boolean colorClock=width!=null&&width.getDeclaringClass().isInstance(clock);
        int weight=tuning.get(WEIGHT);
        boolean changed=weight!=saved.weight;
        if(weight!=saved.weight){
            if(saved.weight==0)saved.face=clock.getTypeface();
            saved.weighted=weight==0?saved.face:Typeface.create(saved.face,weight,false);
            saved.weight=weight;
            clock.setTypeface(saved.weighted);
        }else if(weight>0&&clock.getTypeface()!=saved.weighted)clock.setTypeface(saved.weighted);
        if(!saved.systemDimensions){
            if(tuning.get(SIZE)!=0){
                if(saved.size==0)saved.size=clock.getTextSize();
                int pixels=tuning.clockPixels(d);
                if(clock.getTextSize()!=pixels)clock.setTextSize(TypedValue.COMPLEX_UNIT_PX,pixels);
            }else if(saved.size!=0){
                float original=saved.size;
                if(sizeId!=0&&colorClock)
                    original=clock.getResources().getDimensionPixelSize(sizeId);
                clock.setTextSize(TypedValue.COMPLEX_UNIT_PX,original);
                saved.size=0;
            }
            int l=saved.edge(0,clock.getPaddingLeft(),tuning.get(LEFT),d);
            int t=saved.edge(1,clock.getPaddingTop(),tuning.get(TOP),d);
            int r=saved.edge(2,clock.getPaddingRight(),tuning.get(RIGHT),d);
            int b=saved.edge(3,clock.getPaddingBottom(),tuning.get(BOTTOM),d);
            if(l!=clock.getPaddingLeft()||t!=clock.getPaddingTop()||r!=clock.getPaddingRight()||b!=clock.getPaddingBottom()){
                clock.setPadding(l,t,r,b);
                changed=true;
            }
            if(colorClock){
                boolean ltr=clock.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR;
                changed|=saved.syncEnd(clock,qs?headerEnd:statusEnd,qs,ltr&&tuning.get(LEFT)!=0,ltr&&tuning.get(RIGHT)!=0);
            }
        }
        if(changed||oldSize!=clock.getTextSize()){
            if(colorClock)try{width.invoke(clock);}catch(ReflectiveOperationException ignored){}
            clock.requestLayout();
            clock.invalidate();
        }
    }
}
