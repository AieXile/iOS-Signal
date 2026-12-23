package io.github.aiexile.iossignal;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import static io.github.aiexile.iossignal.ClockHistory.Source.*;

/** Observe the ROM's decisions separately from what reaches the view hierarchy. */
final class ClockDiagnostics {
    private final ClockHistory history=new ClockHistory();
    private Method shift;
    private static final String MODEL_CLASS="com.oplus.systemui.statusbar.pipeline.shared.ui.viewmodel.OplusHomeStatusBarViewModelImpl";
    private int nextId;
    private int shade=-1;
    private void event(ClockHistory.Source source,String details){
        history.add(SystemClock.elapsedRealtime(),source,details);
    }
    void error(String stage,Throwable failure){
        ModuleLog.error("时钟 · "+stage,failure);
        event(ERROR,stage+" "+failure.getClass().getSimpleName());
    }
    void clear(){history.clear();}
    String report(){return history.report(SystemClock.elapsedRealtime());}
    void trackShift(Method method){shift=method;}
    private String drawShift(TextView view){
        if(shift==null||!shift.getDeclaringClass().isInstance(view))return "";
        try{return " 绘制偏移X="+shift.invoke(view);}
        catch(ReflectiveOperationException|RuntimeException e){return " 绘制偏移X=未知";}
    }

    // Optional, ROM-specific observers. Never alter arguments, results or suspension.
    private static Field field(Class<?> owner,String name)throws ReflectiveOperationException{
        Field f=owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    void installModel(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type;
        try{type=Match.owner(loader,MODEL_CLASS+"$isClockVisibleWithSeedling$1");}
        catch(ClassNotFoundException legacy){
            Class<?> clock=Match.owner(loader,"com.oplus.systemui.statusbar.widget.StatClock");
            module.hook(Match.instance(clock,true,"setClockVisibleByModel",void.class,boolean.class)).intercept(chain->{
                Object result=chain.proceed();
                event(MODEL,"模型可见="+chain.getArg(0));
                return result;
            });
            return;
        }
        Field base=field(type,"L$0"),overlap=field(type,"Z$0");
        Method visibility=Match.instance(Match.owner(loader,Protocol.SYSTEM+
            ".statusbar.pipeline.shared.ui.model.VisibilityModel"),true,"getVisibility",int.class);
        module.hook(Match.instance(type,true,"invokeSuspend",Object.class,Object.class)).intercept(chain->{
            Object result=chain.proceed();
            try{
                Object task=chain.getThisObject();
                event(MODEL,"系统基础="+vis((int)visibility.invoke(base.get(task)))+
                    " 流体云重叠="+overlap.getBoolean(task)+" 输出="+vis((int)visibility.invoke(result)));
            }catch(ReflectiveOperationException|RuntimeException e){error("显示决策",e);}
            return result;
        });
    }
    void installArea(XposedInterface module,ClassLoader loader)throws Exception{
        Class<?> type;
        try{type=Match.owner(loader,MODEL_CLASS+"$seedlingIntersectsMinutesArea$1");}
        catch(ClassNotFoundException legacy){
            Class<?> clock=Match.owner(loader,"com.oplus.systemui.statusbar.widget.StatClock");
            Method hidden=Match.instance(clock,true,"isHidden",boolean.class);
            module.hook(Match.instance(clock,true,"onHiddenChanged",void.class,java.util.ArrayList.class,boolean.class)).intercept(chain->{
                Object result=chain.proceed();
                try{
                    if(chain.getArg(0) instanceof List<?> areas)
                        event(AREA,"隐藏区="+areas.size()+" 缩放="+chain.getArg(1)+" 重叠="+hidden.invoke(chain.getThisObject()));
                }catch(ReflectiveOperationException|RuntimeException e){error("避让区域",e);}
                return result;
            });
            return;
        }
        Field state=field(type,"L$0"),minutes=field(type,"L$1");
        Method hidden=Match.owner(loader,"com.oplus.systemui.statusbar.pipeline.shared.domain.model.StatClockSeedlingState")
            .getMethod("getHiddenAreas");
        Class<?> pair=Class.forName("kotlin.Pair",false,loader);
        Method first=pair.getMethod("getFirst"),second=pair.getMethod("getSecond");
        module.hook(Match.instance(type,true,"invokeSuspend",Object.class,Object.class)).intercept(chain->{
            Object result=chain.proceed();
            try{
                Object task=chain.getThisObject(),range=minutes.get(task);
                if(result instanceof Boolean hit){
                    String span=range==null?"未布局":(Integer)first.invoke(range)+".."+(Integer)second.invoke(range);
                    StringBuilder line=new StringBuilder("时分X=").append(span).append(" 重叠=").append(hit);
                    if(hidden.invoke(state.get(task)) instanceof List<?> areas){
                        line.append(" 隐藏区=").append(areas.size());
                        for(int i=0;i<Math.min(areas.size(),4);i++)
                            if(areas.get(i) instanceof Rect r)line.append(' ').append(r.toShortString());
                    }else line.append(" 隐藏区未知");
                    event(AREA,line.toString());
                }
            }catch(ReflectiveOperationException|RuntimeException e){error("避让区域",e);}
            return result;
        });
    }

    void shade(float fraction){
        int phase=fraction<=0?0:fraction>=1?2:1;
        if(phase==shade)return;
        shade=phase;
        event(SHADE,phase==0?"收起":phase==2?"展开":"过渡中");
    }
    void badge(int width,boolean avoided){
        event(BADGE,"图标占宽="+width+"px 避让="+avoided);
    }
    private static String vis(int v){
        return v==View.VISIBLE?"VISIBLE":v==View.INVISIBLE?"INVISIBLE":v==View.GONE?"GONE":String.valueOf(v);
    }
    private static String geometry(View v){
        return vis(v.getVisibility())+" "+v.getWidth()+"x"+v.getHeight()+" α="+v.getAlpha()+
            " 缩放="+v.getScaleX()+","+v.getScaleY()+" 位移="+v.getTranslationX()+","+v.getTranslationY();
    }
    String snapshot(TextView v,int id,int badge,long draw){
        int[] xy=new int[2];
        v.getLocationOnScreen(xy);
        Rect bounds=new Rect();
        StringBuilder out=new StringBuilder("\n#").append(id).append(' ').append(v.getClass().getSimpleName())
            .append(' ').append(geometry(v)).append(" shown=").append(v.isShown())
            .append(" 窗口=").append(vis(v.getWindowVisibility()))
            .append(" 屏幕坐标=").append(xy[0]).append(',').append(xy[1])
            .append(" 全局可见范围=").append(v.getGlobalVisibleRect(bounds)?bounds.toShortString():"无")
            .append(" 实测=").append(v.getMeasuredWidth()).append('x').append(v.getMeasuredHeight())
            .append(" 字号=").append(v.getTextSize()).append(" 字符数=").append(v.length())
            .append(" 文字色=#").append(Integer.toHexString(v.getCurrentTextColor()))
            .append(" 文本布局宽=").append(v.getLayout()==null?"无":v.getLayout().getWidth())
            .append(" 内边距=").append(v.getPaddingLeft()).append(',').append(v.getPaddingTop())
            .append(',').append(v.getPaddingRight()).append(',').append(v.getPaddingBottom())
            .append(" 图标占宽=").append(badge).append(drawShift(v)).append(" 上次onDraw距今=")
            .append(draw==0?"未观察到":(SystemClock.elapsedRealtime()-draw)+"ms");
        if(badge>0)out.append(ClockIcons.badgeDetails(v));
        View p=v;
        for(int depth=0;depth<6&&p.getParent() instanceof View parent;depth++){
            out.append("\n  ↑ ").append(parent.getClass().getSimpleName()).append(' ').append(geometry(parent));
            p=parent;
        }
        return out.toString();
    }
    int observe(TextView clock,boolean main){
        int id=++nextId;
        if(main){
            Observer observer=new Observer(clock,id);
            clock.addOnAttachStateChangeListener(observer);
            if(clock.isAttachedToWindow())observer.onViewAttachedToWindow(clock);
        }
        return id;
    }
    // A pre-draw listener sees changes to parents too, without hooking View globally,
    // scheduling frames or formatting a log line for each animation frame.
    private final class Observer implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        final TextView clock;
        final int id;
        int previous=-1;
        Observer(TextView clock,int id){this.clock=clock;this.id=id;}
        @Override public void onViewAttachedToWindow(View v){
            previous=-1;
            v.getViewTreeObserver().addOnPreDrawListener(this);
        }
        @Override public void onViewDetachedFromWindow(View v){
            ViewTreeObserver tree=v.getViewTreeObserver();
            if(tree.isAlive())tree.removeOnPreDrawListener(this);
            event(VIEW,"#"+id+" 已移出窗口");
        }
        @Override public boolean onPreDraw(){
            try{
                View parent=clock.getParent() instanceof View p?p:clock;
                int flags=clock.getVisibility()|(parent.getVisibility()<<4)|(clock.getWindowVisibility()<<8);
                if(clock.isShown())flags|=1<<12;
                if(clock.length()==0)flags|=1<<13;
                if(clock.getWidth()<=clock.getCompoundPaddingLeft()+clock.getCompoundPaddingRight()
                        ||clock.getHeight()==0)flags|=1<<14;
                if((clock.getCurrentTextColor()>>>24)==0)flags|=1<<15;
                View v=clock;
                for(int depth=0;depth<=6;depth++){
                    if(v.getAlpha()<=0.001f||v.getScaleX()==0||v.getScaleY()==0){
                        flags|=(depth+1)<<16;
                        break;
                    }
                    if(!(v.getParent() instanceof View next))break;
                    v=next;
                }
                if(previous!=flags){
                    previous=flags;
                    event(VIEW,"#"+id+" "+geometry(clock)+drawShift(clock)+" 字符数="+clock.length()+" 文字α="+
                        (clock.getCurrentTextColor()>>>24)+" 可用宽="+
                        (clock.getWidth()-clock.getCompoundPaddingLeft()-clock.getCompoundPaddingRight())+
                        " shown="+clock.isShown()+" 窗口="+vis(clock.getWindowVisibility())+
                        (flags>>16==0?"":" 透明或零缩放层="+((flags>>16)-1))+" 父="+geometry(parent));
                }
            }catch(RuntimeException e){error("绘制前",e);}
            return true;
        }
    }
}
