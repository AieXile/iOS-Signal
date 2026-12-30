package io.github.aiexile.iossignal;

import android.graphics.*;
import android.content.res.Resources;
import android.os.Looper;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.util.WeakHashMap;
import static io.github.aiexile.iossignal.Tuning.Option.*;
import static io.github.aiexile.iossignal.Protection.Feature.CLOCK;

/** The status bar Clock's padding and text size are in dp, including on ColorOS. */
final class StatusClock {
    final ClockDiagnostics diagnostics=new ClockDiagnostics();
    private final WeakHashMap<TextView,Original> clocks=new WeakHashMap<>();
    private Tuning tuning;
    private boolean restored;
    private Method refreshWidth,headerWidth;
    private Class<?> header,status;
    private Field statusEnd,headerEnd;
    private int sizeId,measureHits,notificationAreaId,clockFrameId;
    private Resources measuring;
    final ClockCapsule capsule=new ClockCapsule();
    private Class<?> statusWindow;
    private boolean canDrawCapsule;
    StatusReturn back;
    private final Paint digits=new Paint(Paint.ANTI_ALIAS_FLAG);
    void capsule(Protocol.Activity activity,String target){
        boolean repaint=activity!=capsule.activity;
        capsule.update(activity,target);
        if(!repaint)return;
        for(TextView clock:clocks.keySet())if(clock!=null&&supportsBadge(clock)){
            clocks.get(clock).pill.setEmpty();
            apply(clock);clock.invalidate();
        }
        if(back!=null)back.queueFit();
    }
    int inset(TextView clock){
        return !CLOCK.paused()&&canDrawCapsule&&capsule.activity.color!=0&&supportsBadge(clock)&&clock.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR
            ?Math.round(clock.getTextSize()*.34f):0;
    }
    RectF pill(TextView clock){
        Original saved=clocks.get(clock);
        return saved!=null&&inset(clock)>0?saved.pill:null;
    }
    Class<?> installTouch(XposedInterface module,ClassLoader loader,ClockIcons icons)throws Exception{
        if(statusWindow!=null)return statusWindow;
        Class<?> window=Match.owner(loader,Protocol.SYSTEM+".statusbar.window.StatusBarWindowView");
        Method dispatch=Match.instance(window,true,"dispatchTouchEvent",boolean.class,MotionEvent.class);
        module.hook(dispatch).intercept(chain->{
            // Both targets observe the original coordinates before ColorOS offsets the stream.
            View root=(View)chain.getThisObject();
            MotionEvent event=(MotionEvent)chain.getArg(0);
            if(back!=null)back.observe(root,event);
            if(capsule.active())try{capsule.touch(root,event,this,icons);}
            catch(RuntimeException|LinkageError e){capsule.cancel();ModuleLog.error("时钟胶囊点按",e);}
            return chain.proceed();
        });
        return statusWindow=window;
    }
    void installCapsule(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Match.owner(loader,"com.oplus.systemui.statusbar.widget.StatClock");
        Method shift=Match.instance(type,true,"getTransXForCoord",float.class);
        diagnostics.trackShift(shift);
        Method draw=Match.instance(type,true,"onDraw",void.class,Canvas.class);
        digits.setColor(Color.WHITE);
        digits.setBlendMode(BlendMode.SRC_ATOP);
        module.hook(draw).intercept(chain->{
            TextView clock=(TextView)chain.getThisObject();
            Original observed=clocks.get(clock);
            if(observed!=null){
                observed.lastDraw=android.os.SystemClock.elapsedRealtime();
                observed.pill.setEmpty();
            }
            int pad=inset(clock);
            if(pad<=0||clock.getLayout()==null)return chain.proceed();
            Canvas canvas=(Canvas)chain.getArg(0);
            float x;
            try{x=clock.getPaddingLeft()+(float)shift.invoke(clock);}
            catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("时钟胶囊绘制",ignored);return chain.proceed();}
            float end=x+clock.getPaint().measureText(clock.getText().toString());
            float h=Math.min(clock.getHeight(),clock.getTextSize()*1.32f);
            float cy=(clock.getHeight()+clock.getPaddingTop()-clock.getPaddingBottom())*.5f;
            cy=Math.max(h/2,Math.min(clock.getHeight()-h/2,cy));
            observed.pill.set(x-pad,cy-h/2,end+pad,cy+h/2);
            int save=canvas.save();
            try{
                capsule.draw(canvas,clock,observed.pill,x-clock.getPaddingLeft());
                // Tint the digits separately, inside the same press transform.
                canvas.saveLayer(null,null);
                Object result=chain.proceed();
                canvas.drawRect(x-pad,0,end+pad,clock.getHeight(),digits);
                return result;
            }finally{
                capsule.finishDraw();
                canvas.restoreToCount(save);
            }
        });
        canDrawCapsule=true;
    }
    StatusClock(Tuning tuning){this.tuning=tuning;}

    void installWeight(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Match.owner(loader,Protocol.SYSTEM+".statusbar.policy.Clock");
        Class<?> stat=Match.owner(loader,"com.oplus.systemui.statusbar.widget.StatClock").asSubclass(type);
        Method setter;
        try{setter=Match.instance(type,true,"setTypeface",void.class,Typeface.class);}
        catch(NoSuchMethodException inherited){
            // ColorOS 16 inherits TextView's setter. Reapply the face in onMeasure.
            Match.instance(stat,true,"onMeasure",void.class,int.class,int.class);
            return;
        }
        module.hook(setter).intercept(chain->{
            if(Looper.myLooper()==Looper.getMainLooper()&&stat.isInstance(chain.getThisObject())){
                Original saved=clocks.get(chain.getThisObject());
                if(!CLOCK.paused()&&saved!=null&&saved.weight>0&&chain.getArg(0)!=saved.weighted){
                    // Keep the latest ROM callback for when the slider returns to zero.
                    saved.face=(Typeface)chain.getArg(0);
                    return chain.proceed(new Object[]{saved.weighted});
                }
            }
            return chain.proceed();
        });
    }

    // The status bar's callback can supply a face with an existing wght axis.
    // Start from the system family and set the axis as SystemTypefaceHelper does.
    private static Typeface statusFace(int weight){
        Paint paint=new Paint();
        Typeface face=Typeface.create(Typeface.SANS_SERIF,weight,false);
        paint.setTypeface(face);
        try{
            boolean applied=paint.setFontVariationSettings("'wght' "+weight);
            ModuleLog.event("状态栏时钟","请求字重="+weight+" 可变字重轴="+applied);
            if(applied&&paint.getTypeface()!=null)return paint.getTypeface();
        }catch(RuntimeException e){ModuleLog.error("时钟可变字重",e);}
        return face;
    }

    // ColorOS writes stat_clock_size directly to TextPaint before measuring minutes.
    // Scope the override to the tagged clock, its Resources and this call stack.
    void installMeasure(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Class.forName("com.oplus.systemui.statusbar.widget.StatClock",false,loader)
            .asSubclass(TextView.class);
        Method measure=Match.instance(type,true,"onMeasure",void.class,int.class,int.class);
        refreshWidth=widthMethod(type);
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
        status=type;
        if(refreshWidth!=null)scoped(module,Match.instance(type,true,"reloadStatClockDimens",void.class));
    }
    private static Method widthMethod(Class<?> type){
        try{
            Method method=Match.instance(type,true,"refreshWidth",void.class);
            method.setAccessible(true);
            return method;
        }catch(NoSuchMethodException measuredInLayout){return null;}
    }
    void installHeader(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type=Match.owner(loader,"com.oplus.systemui.qs.widget.OplusQSClock").asSubclass(TextView.class);
        headerWidth=widthMethod(type.getSuperclass());
        headerEnd=paddingField(type,"mPaddingEnd");
        // QsClock and SimpleQsClock both measure minutes through this base method.
        if(headerWidth==null){
            scoped(module,Match.instance(type,true,"calculateSecondTextMaxWidth",float.class));
        }else{
            scoped(module,Match.instance(type,true,"calculateMinutesTextWidth",float.class));
            scoped(module,Match.instance(type,true,"reloadDimens",void.class));
        }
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
        }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("时钟间距接口",ignored);}
        return null;
    }
    private void scoped(XposedInterface module,Method method){scoped(module,method,false);}
    private void scoped(XposedInterface module,Method method,boolean measure){
        module.hook(method).intercept(chain->{
            TextView clock=(TextView)chain.getThisObject();
            if(Looper.myLooper()!=Looper.getMainLooper())return chain.proceed();
            if(CLOCK.paused())return chain.proceed();
            if(measure&&(tuning.customClock()||hasBadge(clock)||inset(clock)>0||back!=null&&back.owns(clock)))apply(clock);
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
    String details(){
        StringBuilder out=new StringBuilder("时钟现场 · px · 胶囊=").append(capsule.activity.color!=0);
        for(var entry:clocks.entrySet()){
            TextView clock=entry.getKey();
            Original saved=entry.getValue();
            if(clock==null||!clock.isAttachedToWindow())continue;
            try{
                out.append(diagnostics.snapshot(clock,saved.id,saved.badgeWidth,saved.lastDraw));
            }catch(RuntimeException e){diagnostics.error("现场",e);}
            if(out.length()>6000){out.append("\n其余时钟省略");break;}
        }
        return out.append('\n').append(diagnostics.report()).toString();
    }
    void watch(TextView clock){
        if(clock.getId()==View.NO_ID)return;
        String id=clock.getResources().getResourceEntryName(clock.getId());
        boolean qs=header!=null&&header.isInstance(clock);
        if(!"clock".equals(id)&&!(qs&&("qs_footer_clock".equals(id)||"oplus_qs_clock".equals(id))))return;
        if(clocks.containsKey(clock))return;
        Original saved=new Original("qs_footer_clock".equals(id));
        clocks.put(clock,saved);
        try{saved.id=diagnostics.observe(clock,!qs&&"clock".equals(id));}
        catch(RuntimeException e){diagnostics.error("监听",e);}
        // Let the StatClock subclass finish setting its own defaults first.
        clock.post(()->apply(clock));
        if(!qs)clock.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){if(back!=null)back.attach(clock);}
            public void onViewDetachedFromWindow(View v){
                saved.pill.setEmpty();
                capsule.detach(clock);
                if(back!=null&&back.owns(clock))back.detach();
            }
        });
    }
    void bindReturn(StatusReturn control){
        if(status==null)throw new IllegalStateException("StatClock");
        back=control;
        for(TextView clock:clocks.keySet())if(clock!=null)control.attach(clock);
    }
    void returnWidth(TextView clock,int width){
        Original saved=clocks.get(clock);
        if(saved==null||saved.returnWidth==width)return;
        saved.returnWidth=width;
        saved.moving=true;
        try{apply(clock);}finally{saved.moving=false;}
    }
    void refresh(){for(TextView clock:clocks.keySet())if(clock!=null)apply(clock);}
    boolean supportsBadge(TextView clock){
        return statusEnd!=null&&statusEnd.getDeclaringClass().isInstance(clock)&&clocks.containsKey(clock);
    }
    boolean hasBadge(TextView clock){
        Original saved=clocks.get(clock);
        return saved!=null&&saved.badgeWidth!=0;
    }
    void badgeWidth(TextView clock,int width){
        Original saved=clocks.get(clock);
        if(saved==null||saved.badgeWidth==width)return;
        saved.badgeChanges.changed(Protection.Feature.BADGE);
        saved.badgeWidth=width;
        apply(clock);
        if(back!=null&&back.owns(clock))back.queueFit();
        // The left side can already be measured when the right row changes.
        clock.post(clock::requestLayout);
    }
    int count(){return clocks.size();}
    private static final class Original {
        final RectF pill=new RectF();
        final Protection.Layout changes=new Protection.Layout(),badgeChanges=new Protection.Layout();
        float size;
        Typeface face,weighted;
        int weight;
        // ColorOS scales qs_footer_clock from its native size in both shade layouts.
        // Keep its text, minute measurement and padding on the same system dimensions.
        final boolean systemDimensions;
        Original(boolean systemDimensions){this.systemDimensions=systemDimensions;}
        int originalEnd,appliedEnd,badgeWidth,returnWidth;
        boolean moving;
        int id;
        long lastDraw;
        boolean endChanged;
        // StatClock adds paddingStart itself. The QS subclasses only add mPaddingEnd.
        boolean syncEnd(TextView view,Field field,boolean qs,boolean left,boolean right){
            if(field==null||(!endChanged&&!right&&!(qs&&left)&&badgeWidth==0))return false;
            try{
                int current=field.getInt(view);
                if(!endChanged||current!=appliedEnd)originalEnd=current;
                endChanged=right||(qs&&left)||badgeWidth!=0;
                appliedEnd=Protocol.clockEnd(originalEnd,view.getPaddingRight(),right,badgeWidth)
                    +(qs&&left?view.getPaddingLeft():0);
                if(current==appliedEnd)return false;
                field.setInt(view,appliedEnd);
                return true;
            }catch(IllegalAccessException ignored){ModuleLog.error("时钟间距",ignored);return false;}
        }
        final int[] edges=new int[4];
        final boolean[] changed=new boolean[4];
        final IconLayout.Translation notifications=new IconLayout.Translation();
        int edge(int i,int current,int value,float d){return edge(i,current,value,d,0);}
        int edge(int i,int current,int value,float d,int minimum){
            if(!changed[i])edges[i]=current;
            changed[i]=value!=0||minimum>0;
            return Math.max(minimum,value==0?edges[i]:Math.round(value*d/10f));
        }
    }
    float clockOffsetY(TextView clock){
        Original saved=clocks.get(clock);
        return saved==null?0:Tuning.clockCenterY(clock.getPaddingTop()-saved.edges[1],clock.getPaddingBottom()-saved.edges[3]);
    }
    private void alignNotifications(TextView clock,Original saved){
        // StatClock measures both horizontal paddings into its width. LinearLayout
        // already places the next child there, including the badge and trailing gap.
        float dy=clockOffsetY(clock);
        if(dy==0&&!saved.notifications.translated)return;
        if(notificationAreaId==0){
            Resources r=clock.getResources();
            clockFrameId=r.getIdentifier("clock_for_fake","id",Protocol.SYSTEM);
            notificationAreaId=r.getIdentifier("notification_icon_area","id",Protocol.SYSTEM);
        }
        if(clockFrameId==0||notificationAreaId==0||!(clock.getParent() instanceof View frame)
                ||frame.getId()!=clockFrameId||!(frame.getParent() instanceof View start))return;
        View area=start.findViewById(notificationAreaId);
        if(area!=null)saved.notifications.move(area,0,dy);
    }
    void apply(TextView clock){
        if(CLOCK.paused())return;
        try{applyStyle(clock);}
        catch(RuntimeException|LinkageError e){CLOCK.error("时钟样式调整",e);}
        if(CLOCK.paused()&&!restored){
            restored=true;
            tuning=new Tuning();
            Protection.Feature.BADGE.pause("依赖的时钟样式已暂停");
            clock.post(()->{
                for(TextView time:new java.util.ArrayList<>(clocks.keySet()))if(time!=null)try{
                    Original saved=clocks.get(time);
                    if(saved!=null){saved.badgeWidth=0;saved.returnWidth=0;}
                    applyStyle(time);
                }
                catch(RuntimeException|LinkageError e){ModuleLog.error("恢复时钟",e);}
            });
        }
    }
    private void applyStyle(TextView clock){
        Original saved=clocks.get(clock);
        if(saved==null)return;
        float d=clock.getResources().getDisplayMetrics().density;
        float oldSize=clock.getTextSize();
        boolean qs=header!=null&&header.isInstance(clock);
        Method width=qs?headerWidth:refreshWidth;
        boolean colorClock=qs||status!=null&&status.isInstance(clock);
        int weight=tuning.get(WEIGHT);
        boolean changed=weight!=saved.weight;
        if(weight!=saved.weight){
            if(saved.weight==0)saved.face=clock.getTypeface();
            saved.weighted=weight==0?saved.face:qs?Typeface.create(saved.face,weight,false):statusFace(weight);
            saved.weight=weight;
            clock.setTypeface(saved.weighted);
        }else if(weight>0&&clock.getTypeface()!=saved.weighted){
            clock.setTypeface(saved.weighted);
            changed=true;
        }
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
            int pad=inset(clock);
            int normal=saved.edge(0,clock.getPaddingLeft(),tuning.get(LEFT),d,pad);
            int l=ReturnPolicy.clockLeft(normal,saved.returnWidth,pad);
            // Keep the original system inset until the final animation frame restores it.
            if(saved.returnWidth!=0)saved.changed[0]=true;
            int t=saved.edge(1,clock.getPaddingTop(),tuning.get(TOP),d);
            int r=saved.edge(2,clock.getPaddingRight(),tuning.get(RIGHT),d,saved.badgeWidth==0?pad:0);
            int b=saved.edge(3,clock.getPaddingBottom(),tuning.get(BOTTOM),d);
            if(l!=clock.getPaddingLeft()||t!=clock.getPaddingTop()||r!=clock.getPaddingRight()||b!=clock.getPaddingBottom()){
                clock.setPadding(l,t,r,b);
                changed=true;
            }
            if(!qs)alignNotifications(clock,saved);
            if(colorClock){
                boolean ltr=clock.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR;
                changed|=saved.syncEnd(clock,qs?headerEnd:statusEnd,qs,ltr&&tuning.get(LEFT)!=0,
                    ltr&&(tuning.get(RIGHT)!=0||pad>0));
            }
        }
        if(changed||oldSize!=clock.getTextSize()){
            if(!CLOCK.paused()&&!saved.moving)saved.changes.changed(CLOCK);
            if(colorClock&&width!=null)try{width.invoke(clock);}catch(ReflectiveOperationException ignored){ModuleLog.error("时钟宽度",ignored);}
            clock.requestLayout();
            clock.invalidate();
        }
    }
}
