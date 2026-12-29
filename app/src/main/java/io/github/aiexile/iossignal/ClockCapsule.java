package io.github.aiexile.iossignal;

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
    private float pulse;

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
        if(motion!=null)motion.cancel();
        if(first>=0)clock.invalidate();
        motion=null;clock=null;first=-1;pulse=0;
    }
    private void highlight(long time){
        first=time;
        clock.postDelayed(expire,WINDOW_MS);
        clock.invalidate();
        if(!ValueAnimator.areAnimatorsEnabled())return;
        motion=ValueAnimator.ofFloat(0,1,0,.18f,0);
        motion.setDuration(340);
        motion.setInterpolator(null);
        motion.addUpdateListener(a->{
            pulse=(float)a.getAnimatedValue();
            clock.invalidate();
        });
        motion.start();
    }
    void draw(Canvas canvas,TextView time,RectF bounds){
        // Only animate the background. The time, adjacent icon and touch bounds stay put.
        boolean lit=time==clock&&first>=0;
        float radius=bounds.height()*.5f;
        float dx=lit?radius*.22f*pulse:0,dy=lit?radius*.12f*pulse:0;
        fill.setColor(activity.color);
        canvas.drawRoundRect(bounds.left+dx,bounds.top+dy,bounds.right-dx,bounds.bottom-dy,
            radius-dy,radius-dy,fill);
        if(!lit)return;
        float half=radius*.055f;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(half*2);
        rim.setColor(0x99ffffff);
        canvas.drawRoundRect(bounds.left+dx+half,bounds.top+dy+half,bounds.right-dx-half,bounds.bottom-dy-half,
            radius-dy-half,radius-dy-half,rim);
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
                if(clock!=time||now<first||now-first>WINDOW_MS)cancel();
                clock=time;
                slop=ViewConfiguration.get(time.getContext()).getScaledTouchSlop();
                tap.down(x,y,now);
            }
            case MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                if(clock==null)return;
                for(int i=0;i<event.getHistorySize();i++)
                    tap.move(event.getHistoricalX(i)+x-event.getX(),event.getHistoricalY(i)+y-event.getY(),slop);
                if(!tap.move(x,y,slop)){cancel();return;}
                if(event.getActionMasked()!=MotionEvent.ACTION_UP)return;
                if(!tap.up(x,y,slop,now,ViewConfiguration.getLongPressTimeout())
                        ||clock!=icons.touchClock(root)||!hit(clock,clocks.pill(clock),x,y)){
                    cancel();return;
                }
                if(first<0){highlight(now);return;}
                if(now-first>WINDOW_MS){cancel();return;}
                Context context=clock.getContext();
                cancel();
                StatusBarNotification item=icons.events.resolveTarget(activity,target);
                if(item!=null)open(context,item,activity);
            }
            default -> cancel();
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
