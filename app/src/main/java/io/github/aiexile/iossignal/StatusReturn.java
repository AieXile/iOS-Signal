package io.github.aiexile.iossignal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface;
import java.util.List;
import static io.github.aiexile.iossignal.ReturnPolicy.*;
import static io.github.aiexile.iossignal.Protection.Feature.RETURN;

/** Optional, scoped to the main ColorOS clock and its owning status bar window. */
final class StatusReturn {
    private final StatusClock clocks;
    private final ClockIcons icons;
    private final StatusFonts fonts;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ReturnPolicy history=new ReturnPolicy();
    private final ReturnMark mark=new ReturnMark();
    private final Tap tap=new Tap();
    private final int[] options=new int[Option.values().length],pos=new int[2];
    private final Runnable expire=()->{history.dismiss();render(false);};
    private final Runnable refit=()->render(false);
    private final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,or,ob)->{
        if(l!=ol||r!=or||t!=ot||b!=ob)queueFit();
    };
    private ReturnTasks tasks;
    private Class<?> window;
    private TextView clock;
    private View startSide,bar;
    private final PromptLayer prompt=new PromptLayer();
    private boolean active,apple,locked,transientWindow;
    private long incompleteSince;
    private ValueAnimator motion;
    private int lead,reserved,goal,cloudEdge=Integer.MAX_VALUE,slop;
    private float opacity;
    private String text="";
    private boolean drawn;
    StatusReturn(StatusClock clocks,ClockIcons icons,StatusFonts fonts){
        this.clocks=clocks;this.icons=icons;this.fonts=fonts;
    }

    void install(Context context,ClassLoader loader,XposedInterface module)throws Exception{
        window=clocks.installTouch(module,loader,icons);
        tasks=new ReturnTasks(context,loader,history,this::changed);
        ReturnEvents.installSignals(tasks,loader,module);
    }
    void observe(View root,MotionEvent event){
        if(!enabled()||clock==null||clock.getRootView()!=root)return;
        try{touch(event);}
        catch(RuntimeException|LinkageError e){tap.cancel();RETURN.error("返回触摸",e);}
    }
    boolean enabled(){return active&&!RETURN.paused()&&!Protection.Feature.CLOCK.paused();}
    boolean owns(TextView time){return enabled()&&time==clock;}
    String report(){
        return !enabled()?"未启用":clock==null?"等待状态栏时钟":
            "已监听 · 可返回="+(!transientWindow&&history.previous()!=null)+" · 层数="+history.depth()+" · 左侧="+prompt.screenX+
            " px · 占位="+overlap(lead,reserved)+" px · 来源回调="+tasks.report();
    }
    void configure(SharedPreferences prefs){
        try{
            if(!prefs.getBoolean(ENABLED,false)||RETURN.paused()||Protection.Feature.CLOCK.paused()){
                stop();return;
            }
            for(Option opt:Option.values())options[opt.ordinal()]=opt.limit(prefs.getInt(opt.key,opt.initial));
            apple=prefs.getBoolean(APPLE,true);
            history.configure(prefs.getString(BLOCKED,""),prefs.getString(ALIASES,""),
                prefs.getBoolean(SETTINGS,true),prefs.getBoolean(NOTIFICATIONS,true));
            if(!active){
                active=true;
                clocks.bindReturn(this);
                tasks.start();
            }
            render(true);
        }catch(Exception|LinkageError e){
            stop();
            ModuleLog.error("状态栏返回启动",e);
            RETURN.pause("系统接口不可用");
        }
    }
    void stop(){
        active=false;
        if(tasks!=null)tasks.stop();
        main.removeCallbacks(expire);
        history.clear();
        locked=transientWindow=false;
        incompleteSince=0;
        detach();
        if(clocks.back==this)clocks.back=null;
    }
    void keyguard(boolean showing){
        locked=showing;
        if(showing){tasks.invalidate();changed(null);}
        else tasks.request();
    }
    private void changed(ReturnTasks.Snapshot state){
        if(!enabled())return;
        Task prior=history.previous();
        boolean before=transientWindow;
        long now=SystemClock.uptimeMillis();
        if(!locked&&state==ReturnTasks.INCOMPLETE){
            if(incompleteSince==0)incompleteSince=now;
            if(now-incompleteSince<300)tasks.request();
            else state=null;
        }else incompleteSince=0;
        if(state!=null&&state.floatingId()>=0)history.windowed(state.floatingId(),now);
        transientWindow=state!=null&&(state.top()==null||history.floating(state.top().id(),now));
        if(locked||state==null)history.clear();
        else if(!transientWindow&&!history.observe(state.top(),state.running(),state.pages(),now)){
            transientWindow=true;
            tasks.request();
        }
        if(prior!=history.previous()||before!=transientWindow||locked||state==null){
            tap.cancel();
            render(prior!=history.previous());
        }
    }

    void attach(TextView time){
        if(!enabled()||clock==time||!clocks.supportsBadge(time)||!time.isAttachedToWindow()
                ||time.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR)return;
        try{
            View root=time.getRootView();
            if(!window.isInstance(root)||time.getDisplay()==null||time.getDisplay().getDisplayId()!=0)return;
            int id=time.getResources().getIdentifier("clock_for_fake","id",Protocol.SYSTEM);
            if(id==0||!(time.getParent() instanceof View frame)||frame.getId()!=id
                    ||!(frame.getParent() instanceof View side))return;
            int contents=time.getResources().getIdentifier("status_bar_contents","id",Protocol.SYSTEM);
            View host=side;
            while(host.getId()!=contents&&host.getParent() instanceof View parent)host=parent;
            if(contents==0||host.getId()!=contents)return;
            detach();
            clock=time;startSide=side;bar=host;
            slop=ViewConfiguration.get(time.getContext()).getScaledTouchSlop();
            side.addOnLayoutChangeListener(layout);
            bar.addOnLayoutChangeListener(layout);
            queueFit();
        }catch(RuntimeException|LinkageError e){RETURN.error("返回时钟挂载",e);}
    }
    void detach(){
        tap.cancel();
        main.removeCallbacks(refit);
        if(motion!=null)motion.cancel();
        motion=null;
        if(clock!=null){
            prompt.hide();
            bar.removeOnLayoutChangeListener(layout);
            startSide.removeOnLayoutChangeListener(layout);
            clocks.returnWidth(clock,0);
        }
        clock=null;startSide=null;bar=null;drawn=false;
        text="";opacity=0;goal=reserved=0;cloudEdge=Integer.MAX_VALUE;
    }
    void queueFit(){
        if(enabled()&&clock!=null&&!main.hasCallbacks(refit))main.post(refit);
    }
    void cloud(TextView time,List<?> areas,int left,int right){
        if(time!=clock)return;
        int edge=Integer.MAX_VALUE;
        if(areas!=null&&!areas.isEmpty()){
            if(right<=left||time.getWidth()==0)edge=0;
            else for(Object area:areas)if(area instanceof Rect r&&!r.isEmpty()&&r.right>left)
                edge=Math.min(edge,Math.round((r.left-left)*(float)time.getWidth()/(right-left)));
        }
        if(edge!=cloudEdge){cloudEdge=edge;if(history.previous()!=null)queueFit();}
    }
    private float clockCenter(){
        return (clock.getHeight()+clock.getPaddingTop()-clock.getPaddingBottom())*.5f;
    }
    private int measure(String name){
        if(!clock.isLaidOut()||bar.getWidth()==0)return 0;
        clock.getLocationOnScreen(pos);
        int x=pos[0];
        float center=pos[1]+clockCenter();
        float d=clock.getResources().getDisplayMetrics().density;
        mark.style(clock,fonts,apple,options);
        bar.getLocationOnScreen(pos);
        int edge=Math.max(0,pos[0]);
        int end=clock.getRootView().getWidth()/2;
        WindowInsets insets=clock.getRootWindowInsets();
        if(insets!=null){
            RoundedCorner corner=insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
            if(corner!=null){
                var c=corner.getCenter();
                edge=Math.max(edge,mark.cornerInset(c.x,c.y,corner.getRadius(),center,clock.getTextSize()));
            }else edge=Math.max(edge,Math.round(4*d));
            DisplayCutout cutout=insets.getDisplayCutout();
            if(cutout!=null){
                edge=Math.max(edge,Math.max(cutout.getSafeInsetLeft(),cutout.getWaterfallInsets().left));
                Rect hole=cutout.getBoundingRectTop();
                if(!hole.isEmpty()){
                    if(hole.left<=x)edge=Math.max(edge,hole.right);
                    else end=Math.min(end,hole.left);
                }
            }
        }
        int left=edge+Math.round((2+options[Option.LEFT.ordinal()]/10f)*d)-x;
        int base=clock.getPaddingRight()
            +(int)Math.ceil(clock.getPaint().measureText(clock.getText().toString()));
        int body=Math.max(base,clock.getWidth()-clock.getPaddingLeft());
        int limit=Math.min(end-x,cloudEdge)-Math.round(6*d);
        int room=promptWidth(limit,body,left,clocks.inset(clock));
        int width=mark.measure(name,room,d,options[Option.GAP.ordinal()]);
        if(width>0)lead=left;
        return width;
    }
    private void render(boolean restartTimer){
        try{
            Task app=history.previous();
            if(restartTimer){
                main.removeCallbacks(expire);
                int seconds=options[Option.TIMEOUT.ordinal()];
                if(app!=null&&seconds>0)main.postDelayed(expire,seconds*1000L);
            }
            if(clock==null||!enabled())return;
            String name=app==null||locked||transientWindow?"":history.label(app);
            int target=name.isEmpty()?0:measure(name);
            boolean replace=target>0&&!name.equals(text);
            if(target>0){text=name;prompt.show();}
            if(locked||transientWindow||(!name.isEmpty()&&target==0)){
                if(motion!=null)motion.cancel();
                motion=null;goal=0;frame(0,0);
                return;
            }
            if(goal==target&&!replace){
                if(target>0)frame(reserved,opacity);
                return;
            }
            if(motion!=null)motion.cancel();
            goal=target;
            int from=reserved;
            float alpha=replace?0:opacity,to=target==0?0:1;
            int duration=options[Option.DURATION.ordinal()];
            if(duration==0||!ValueAnimator.areAnimatorsEnabled()){
                frame(target,to);motion=null;return;
            }
            motion=ValueAnimator.ofFloat(0,1);
            motion.setDuration(duration);
            motion.setInterpolator(new PathInterpolator(.22f,.75f,.24f,1f));
            motion.addUpdateListener(a->{
                float t=(float)a.getAnimatedValue();
                frame(Math.round(from+(target-from)*t),alpha+(to-alpha)*t);
            });
            motion.start();
        }catch(RuntimeException|LinkageError e){RETURN.error("返回布局",e);}
    }
    private void frame(int width,float alpha){
        if(clock==null)return;
        reserved=width;opacity=alpha;
        if(width==0){drawn=false;tap.cancel();if(goal==0)prompt.hide();}
        clocks.returnWidth(clock,overlap(lead,width));
        prompt.invalidateSelf();
    }

    // StatClock and clock_for_fake clip at the ROM's inset. Paint on their full-width
    // ancestor instead, without changing any SystemUI container padding or clipping.
    private final class PromptLayer extends Drawable implements ViewTreeObserver.OnPreDrawListener {
        private int screenX,color;
        private float left,center,alpha;
        private boolean attached;
        void show(){
            setBounds(0,0,bar.getWidth(),bar.getHeight());
            if(attached)return;
            bar.getOverlay().add(this);
            bar.getViewTreeObserver().addOnPreDrawListener(this);
            attached=true;
        }
        void hide(){
            if(!attached)return;
            attached=false;drawn=false;alpha=0;
            bar.getViewTreeObserver().removeOnPreDrawListener(this);
            bar.getOverlay().remove(this);
        }
        @Override public boolean onPreDraw(){
            if(!attached)return true;
            try{
                float a=enabled()&&!locked&&icons.clockVisible(clock)?1:0;
                for(View v=clock;a>0&&v!=bar;){
                    a*=v.getAlpha();
                    if(!(v.getParent() instanceof View parent)){a=0;break;}
                    v=parent;
                }
                clock.getLocationOnScreen(pos);
                screenX=pos[0]+lead;
                float y=pos[1]+clockCenter();
                bar.getLocationOnScreen(pos);
                float dx=screenX-pos[0],dy=y-pos[1];
                int ink=clock.getCurrentTextColor();
                if(dx!=left||dy!=center||ink!=color||a!=alpha){
                    left=dx;center=dy;color=ink;alpha=a;
                    invalidateSelf();
                }
            }catch(RuntimeException|LinkageError e){alpha=0;drawn=false;RETURN.error("返回位置",e);}
            return true;
        }
        @Override public void draw(Canvas canvas){
            drawn=false;
            if(!attached||!enabled()||locked||alpha<=0||opacity<=0||reserved<=0)return;
            try{
                mark.draw(canvas,left,center,clock.getTextSize(),color,reserved,opacity*alpha);
                drawn=true;
            }catch(RuntimeException|LinkageError e){RETURN.error("返回绘制",e);}
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter filter){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private boolean touchable(){
        return drawn&&!locked&&!transientWindow&&goal>0&&opacity>=.8f&&history.previous()!=null
            &&icons.clockVisible(clock)&&bar!=null&&bar.getHeight()>0
            &&clock.getRootView().getHeight()<=bar.getHeight()*3;
    }
    private boolean inside(float x,float y){
        if(!touchable())return false;
        clock.getLocationOnScreen(pos);
        int clockBottom=pos[1]+clock.getHeight();
        bar.getLocationOnScreen(pos);
        int barBottom=pos[1]+bar.getHeight();
        return x>=0&&x<prompt.screenX+Math.min(reserved,goal)
            &&y>=0&&y<Math.max(clockBottom,barBottom);
    }
    private void touch(MotionEvent event){
        float x=event.getRawX(),y=event.getRawY();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN -> {
                tap.cancel();
                if(inside(x,y))tap.down(x,y,event.getEventTime());
            }
            case MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                for(int i=0;i<event.getHistorySize();i++)
                    tap.move(event.getHistoricalX(i)+x-event.getX(),event.getHistoricalY(i)+y-event.getY(),slop);
                tap.move(x,y,slop);
                if(event.getActionMasked()==MotionEvent.ACTION_UP
                    &&tap.up(x,y,slop,event.getEventTime(),ViewConfiguration.getLongPressTimeout())&&touchable()){
                    Task current=history.current(),target=history.previous();
                    history.beginReturn(SystemClock.uptimeMillis());
                    render(true);
                    tasks.restore(current,target);
                }
            }
            default -> tap.cancel();
        }
    }
}
