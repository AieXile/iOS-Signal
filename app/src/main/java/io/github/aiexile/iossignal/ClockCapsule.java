package io.github.aiexile.iossignal;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import android.telecom.TelecomManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;
import java.util.Objects;
import io.github.aiexile.iossignal.Protocol.Activity;

/** Two deliberate taps on the same live call or navigation capsule. */
final class ClockCapsule {
    private static final int WINDOW_MS=2000;
    private final ReturnPolicy.Tap tap=new ReturnPolicy.Tap();
    private final Runnable expire=this::cancel;
    private final Matrix toLocal=new Matrix();
    private final float[] point=new float[2];
    private final Rect visible=new Rect();
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim=new Paint(Paint.ANTI_ALIAS_FLAG);
    Activity activity=Activity.NONE;
    private String target;
    private TextView clock;
    private int slop;
    private long first=-1;
    private ValueAnimator motion;
    private final Runnable longPress=()->release(false);
    private boolean pressed;
    private float downX,downY,dragX,dragY,pressure;
    private float scale=1,dx,dy,pivotX,pivotY;

    void update(Activity next,String key){
        if(activity!=next||!Objects.equals(target,key))cancel();
        activity=next;
        target=key;
    }
    boolean active(){return target!=null&&!Protection.Feature.CLOCK.paused();}
    void detach(TextView time){if(clock==time)cancel();}
    void cancel(){
        tap.cancel();
        if(clock==null)return;
        clock.removeCallbacks(expire);
        clock.removeCallbacks(longPress);
        stopMotion();
        clock.invalidate();
        clock=null;first=-1;pressed=false;
        pressure=dragX=dragY=0;
    }
    private void stopMotion(){
        ValueAnimator previous=motion;
        motion=null;
        if(previous!=null)previous.cancel();
    }
    private void animate(float to,int duration,android.animation.TimeInterpolator curve){
        motion=ValueAnimator.ofFloat(pressure,to);
        motion.setDuration(duration);
        motion.setInterpolator(curve);
        motion.addUpdateListener(a->{
            pressure=(float)a.getAnimatedValue();
            clock.invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator animation){
                if(motion!=animation)return;
                motion=null;
                if(!pressed&&first<0)clock=null;
            }
        });
        motion.start();
    }
    private void press(float x,float y){
        stopMotion();
        pressed=true;
        downX=x;downY=y;
        dragX=dragY=0;
        clock.postDelayed(longPress,ViewConfiguration.getLongPressTimeout());
        // Give even a very short tap a visible first frame.
        pressure=ValueAnimator.areAnimatorsEnabled()?Math.max(.45f,pressure):1f;
        clock.invalidate();
        if(pressure<1)animate(1f,85,new DecelerateInterpolator());
    }
    private void release(boolean armed){
        if(clock==null||!pressed)return;
        pressed=false;
        tap.cancel();
        clock.removeCallbacks(longPress);
        if(!armed){
            first=-1;
            clock.removeCallbacks(expire);
        }
        stopMotion();
        if(!ValueAnimator.areAnimatorsEnabled()){
            pressure=0;
            clock.invalidate();
            if(!armed)cancel();
            return;
        }
        animate(0f,245,new OvershootInterpolator(1.35f));
    }
    // Transform only the draw pass. Layout, hit testing and the ROM's own
    // control-center transforms all continue to use the original geometry.
    void draw(Canvas canvas,TextView time,RectF bounds,float shift){
        boolean local=time==clock;
        float radius=bounds.height()*.5f;
        if(local&&pressure!=0){
            scale=1-.10f*pressure;
            dx=dragX*pressure;
            dy=dragY*pressure;
            pivotX=bounds.centerX()-shift;
            pivotY=bounds.centerY();
            canvas.translate(dx,dy);
            canvas.scale(scale,scale,bounds.centerX(),pivotY);
        }
        fill.setColor(activity.color);
        canvas.drawRoundRect(bounds,radius,radius,fill);
        if(!local||first<0)return;
        float half=radius*.055f;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(half*2);
        rim.setColor(0x99ffffff);
        canvas.drawRoundRect(bounds.left+half,bounds.top+half,bounds.right-half,bounds.bottom-half,
            radius-half,radius-half,rim);
    }
    void finishDraw(){scale=1;}
    // TextView draws its end drawable inside onDraw. Undo our transform in
    // that drawable's local coordinates, leaving StatClock's translation intact.
    void keepBadgeStill(Canvas canvas,TextView time,Rect badge){
        if(time!=clock||scale==1)return;
        int left=time.getScrollX()+time.getWidth()-time.getPaddingRight()-badge.width();
        int top=time.getScrollY()+time.getCompoundPaddingTop()+
            (time.getHeight()-time.getCompoundPaddingTop()-time.getCompoundPaddingBottom()-badge.height())/2;
        canvas.scale(1/scale,1/scale,pivotX-left,pivotY-top);
        canvas.translate(-dx,-dy);
    }
    private boolean hit(TextView time,RectF bounds,float x,float y){
        if(bounds==null||bounds.isEmpty()||!time.getLocalVisibleRect(visible))return false;
        point[0]=x;point[1]=y;
        toLocal.reset();
        time.transformMatrixToLocal(toLocal);
        toLocal.mapPoints(point);
        if(!visible.contains((int)point[0],(int)point[1])||!bounds.contains(point[0],point[1]))return false;
        KeyguardManager lock=time.getContext().getSystemService(KeyguardManager.class);
        return lock!=null&&!lock.isKeyguardLocked();
    }
    void touch(View root,MotionEvent event,StatusClock clocks,ClockIcons icons){
        float x=event.getRawX(),y=event.getRawY();
        long now=event.getEventTime();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN -> {
                TextView time=icons.touchClock(root);
                if(time==null||!hit(time,clocks.pill(time),x,y)){cancel();return;}
                if(clock!=time||first<0||now<first||now-first>WINDOW_MS)cancel();
                clock=time;
                slop=ViewConfiguration.get(time.getContext()).getScaledTouchSlop();
                tap.down(x,y,now);
                press(x,y);
            }
            case MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                if(clock==null||!pressed)return;
                for(int i=0;i<event.getHistorySize();i++)
                    tap.move(event.getHistoricalX(i)+x-event.getX(),event.getHistoricalY(i)+y-event.getY(),slop);
                if(!tap.move(x,y,slop)){release(false);return;}
                if(event.getActionMasked()!=MotionEvent.ACTION_UP){
                    dragX=(x-downX)*.30f;
                    dragY=(y-downY)*.22f;
                    clock.invalidate();
                    return;
                }
                if(!tap.up(x,y,slop,now,ViewConfiguration.getLongPressTimeout())
                        ||clock!=icons.touchClock(root)||!hit(clock,clocks.pill(clock),x,y)){
                    release(false);return;
                }
                if(first<0){
                    first=now;
                    clock.postDelayed(expire,WINDOW_MS);
                    release(true);
                    return;
                }
                if(now-first>WINDOW_MS){release(false);return;}
                Context context=clock.getContext();
                release(false);
                StatusBarNotification item=icons.events.resolveTarget(activity,target);
                if(item!=null)open(context,item,activity);
            }
            default -> {if(pressed)release(false);else if(first>=0)cancel();}
        }
    }

    // This executes in SystemUI. Check its actual grant without requesting phone access in the module.
    @android.annotation.SuppressLint("MissingPermission")
    private static boolean showCall(Context context){
        if(context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)
            return false;
        try{
            TelecomManager telecom=context.getSystemService(TelecomManager.class);
            if(telecom==null||!telecom.isInManagedCall())return false;
            telecom.showInCallScreen(false);
            return true;
        }catch(RuntimeException e){ModuleLog.error("显示通话界面",e);return false;}
    }
    private static void open(Context context,StatusBarNotification item,Activity type){
        if(!Process.myUserHandle().equals(item.getUser()))return;
        if(type==Activity.CALL&&showCall(context))return;
        // Use the notification's activity, never answer/hang-up actions or a service.
        PendingIntent intent=item.getNotification().contentIntent;
        if(intent!=null&&intent.isActivity()&&intent.getCreatorUid()==item.getUid())try{
            ActivityOptions options=ActivityOptions.makeBasic();
            if(Build.VERSION.SDK_INT>=34)options.setPendingIntentBackgroundActivityStartMode(
                Build.VERSION.SDK_INT>=36?ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE:
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            intent.send(context,0,null,null,null,null,options.toBundle());
            return;
        }catch(PendingIntent.CanceledException|RuntimeException e){ModuleLog.error("打开胶囊通知",e);}
        if(type==Activity.NAVIGATION){
            Intent launch=context.getPackageManager().getLaunchIntentForPackage(item.getPackageName());
            if(launch!=null)context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }
}
