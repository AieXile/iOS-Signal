package io.github.aiexile.iossignal;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.TaskInfo;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import static io.github.aiexile.iossignal.ReturnPolicy.Launch;
import static io.github.aiexile.iossignal.ReturnPolicy.Page;
import static io.github.aiexile.iossignal.ReturnPolicy.Task;
import static io.github.aiexile.iossignal.Protection.Feature.RETURN;

/** Use SystemUI's own task callbacks. Binder queries and app label lookups stay off the UI thread. */
final class ReturnTasks {
    record Snapshot(Task top,Map<Integer,String> running,Map<Integer,Page> pages,int floatingId){
        static Snapshot overlay(int id){return new Snapshot(null,Map.of(),Map.of(),id);}
    }
    // During an activity finish the task can briefly have no reported top.
    static final Snapshot INCOMPLETE=Snapshot.overlay(-1);
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Context context;
    private final ActivityManager manager;
    private final KeyguardManager lock;
    private final PowerManager power;
    private final Field user,display,oplusExtra;
    private final Method type,mode,register,unregister;
    private final int owner;
    private final Object listeners,listener;
    private final Consumer<Snapshot> update;
    private final ReturnPolicy history;
    private final ReturnEvents events;
    private final Runnable request=this::request;
    private volatile Handler worker;
    private volatile int generation;
    private boolean receiverAdded,registered;

    ReturnTasks(Context context,ClassLoader cl,ReturnPolicy history,Consumer<Snapshot> update)throws Exception{
        this.context=context;this.history=history;this.update=update;
        ReturnEvents optional=null;
        try{optional=new ReturnEvents(this,cl);}
        catch(Exception|LinkageError e){ModuleLog.error("返回来源接口",e);}
        events=optional;
        manager=context.getSystemService(ActivityManager.class);
        lock=context.getSystemService(KeyguardManager.class);
        power=context.getSystemService(PowerManager.class);
        user=TaskInfo.class.getField("userId");
        display=TaskInfo.class.getField("displayId");
        Field extra=null;
        try{extra=TaskInfo.class.getField("mOplusExtraBundle");}
        catch(ReflectiveOperationException|SecurityException ignored){}
        oplusExtra=extra;
        type=TaskInfo.class.getMethod("getActivityType");
        mode=TaskInfo.class.getMethod("getWindowingMode");
        owner=(int)Context.class.getMethod("getUserId").invoke(context);
        String prefix=Protocol.SYSTEM+".shared.system.TaskStackChangeListener";
        Class<?> api=Match.owner(cl,prefix),hub=Match.owner(cl,prefix+"s");
        listeners=hub.getMethod("getInstance").invoke(null);
        register=hub.getMethod("registerTaskStackListener",api);
        unregister=hub.getMethod("unregisterTaskStackListener",api);
        listener=Proxy.newProxyInstance(cl,new Class<?>[]{api},(proxy,method,args)->{
            switch(method.getName()){
                case "equals":return proxy==args[0];
                case "hashCode":return System.identityHashCode(proxy);
                case "toString":return "StatusReturn";
                case "onTaskCreated":
                    if(worker!=null&&args!=null&&args.length>0&&args[0] instanceof Integer id){
                        long time=SystemClock.uptimeMillis();
                        signal(()->history.created(id,time));
                    }
                    break;
                case "onTaskStackChanged":case "onTaskMovedToFront":case "onTaskRemoved":
                case "onLockTaskModeChanged":case "onTaskProfileLocked":
                    if(worker!=null)main.post(request);
                    break;
            }
            return method.getReturnType()==boolean.class?Boolean.FALSE:null;
        });
    }

    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(worker==null)return;
            invalidate();
            update.accept(null);
            if(Intent.ACTION_USER_PRESENT.equals(intent.getAction()))request();
        }
    };
    void start()throws Exception{
        if(worker!=null)return;
        HandlerThread thread=new HandlerThread("StatusReturn",android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        worker=new Handler(thread.getLooper());
        try{
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction("android.intent.action.USER_SWITCHED");
            context.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
            receiverAdded=true;
            register.invoke(listeners,listener);
            registered=true;
            if(events!=null)try{events.start(context);}
            catch(Exception|LinkageError e){ModuleLog.error("返回来源注册",e);}
            request();
        }catch(Exception|LinkageError e){stop();throw e;}
    }
    void stop(){
        Handler old=worker;
        worker=null;
        if(events!=null)events.stop(context);
        invalidate();
        cached=null;
        main.removeCallbacks(request);
        if(registered)try{unregister.invoke(listeners,listener);}
        catch(Exception e){ModuleLog.error("返回监听释放",e);}
        if(receiverAdded)try{context.unregisterReceiver(receiver);}
        catch(RuntimeException e){ModuleLog.error("返回广播释放",e);}
        registered=receiverAdded=false;
        if(old!=null)old.getLooper().quit();
    }
    void request(){
        if(worker!=null&&!main.hasCallbacks(sample))main.postDelayed(sample,48);
    }
    boolean active(){return worker!=null;}
    String report(){return (events==null?"不可用":events.report())+" · 上次判定="+history.detection();}
    private void signal(Runnable action){
        int token=generation;
        main.post(()->{
            if(worker==null||token!=generation)return;
            action.run();
            request();
        });
    }
    void clicked(String pkg,long time){signal(()->history.clicked(pkg,time,false));}
    void notificationClick(String key,long time){
        String pkg=ReturnPolicy.notificationPackage(key,owner);
        if(pkg!=null)signal(()->history.clicked(pkg,time,true));
    }
    void windowed(int id,long time){signal(()->history.windowed(id,time));}
    void opened(ActivityManager.RunningTaskInfo info,long time)throws ReflectiveOperationException{
        int id=info.taskId;
        if(id<0||display.getInt(info)!=0||user.getInt(info)!=owner)return;
        int winMode=(int)mode.invoke(info);
        if(floating(info,winMode))windowed(id,time);
        else if(winMode==1)signal(()->history.opened(id,time));
    }
    void recents(long time){signal(()->history.recents(time));}
    void enter(int id,String pkg,Function<Task,Launch> event){
        if(transientApp(pkg))return;
        int token=generation;
        Handler handler=worker;
        if(handler==null)return;
        handler.post(()->{
            if(token!=generation)return;
            try{
                Launch launch=event.apply(resolve(id,pkg));
                main.post(()->{
                    if(token!=generation)return;
                    history.enter(launch);
                    request();
                });
            }catch(Exception|LinkageError ignored){main.post(request);}
        });
    }
    void invalidate(){
        generation++;
        main.removeCallbacks(sample);
        Handler handler=worker;
        if(handler!=null)handler.post(()->cached=null);
    }
    private final Runnable sample=()->query(null,null);
    void restore(Task current,Task target){
        invalidate();
        query(current,target);
    }
    private void query(Task current,Task target){
        Handler handler=worker;
        if(handler==null)return;
        int token=generation;
        handler.post(()->{
            if(token!=generation)return;
            try{
                Snapshot state=read();
                if(token!=generation)return;
                if(target!=null){
                    boolean valid=state!=null&&ReturnPolicy.valid(current,target,state.top,state.running)&&available();
                    if(token!=generation)return;
                    boolean moved=valid&&moveToFront(target);
                    main.post(()->{
                        if(token!=generation)return;
                        if(!moved)update.accept(null);
                        request();
                    });
                }else main.post(()->{if(token==generation)update.accept(state);});
            }catch(Exception|LinkageError e){
                main.post(()->{
                    if(token!=generation)return;
                    RETURN.error("状态栏返回任务",e);
                    update.accept(null);
                });
            }
        });
    }
    // Lint checks the module manifest, but this call runs with SystemUI's own permissions.
    @android.annotation.SuppressLint("MissingPermission")
    private boolean moveToFront(Task target){
        if(context.checkSelfPermission(android.Manifest.permission.REORDER_TASKS)!=PackageManager.PERMISSION_GRANTED)
            return false;
        manager.moveTaskToFront(target.id(),0);
        return true;
    }
    private boolean available(){
        return power.isInteractive()&&!lock.isKeyguardLocked()
            &&manager.getLockTaskModeState()==ActivityManager.LOCK_TASK_MODE_NONE;
    }
    private volatile Task cached;
    private Task resolve(int id,String pkg)throws PackageManager.NameNotFoundException{
        Task task=cached;
        if(task!=null&&task.matches(id,pkg))return task;
        PackageManager pm=context.getPackageManager();
        String name=ReturnPolicy.clean(pm.getApplicationInfo(pkg,0).loadLabel(pm).toString());
        task=new Task(id,pkg,name.isEmpty()?pkg:name);
        Handler active=worker;
        if(active!=null&&active.getLooper()==Looper.myLooper())cached=task;
        return task;
    }
    private static boolean transientApp(String pkg){
        return ReturnPolicy.isTransient(pkg);
    }
    private boolean floating(TaskInfo info,int winMode){
        if(ReturnPolicy.floatingMode(winMode,false))return true;
        if(oplusExtra!=null)try{
            if(oplusExtra.get(info) instanceof Bundle extra)
                return extra.getBoolean("androidx.activity.HasCaption")
                    ||extra.containsKey("androidx.flexible.VisualBounds")
                    ||extra.containsKey("androidx.activity.zoomScaleRect");
        }catch(IllegalAccessException|RuntimeException ignored){}
        return false;
    }
    private static Page page(ActivityManager.RunningTaskInfo task){
        Intent base=task.baseIntent;
        String action=base==null?null:base.getAction();
        boolean link=Intent.ACTION_VIEW.equals(action)||base!=null&&base.hasCategory(Intent.CATEGORY_BROWSABLE);
        boolean settings=action!=null&&action.startsWith("android.settings.");
        boolean history=base!=null&&(base.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0;
        return new Page(task.topActivity.hashCode(),task.numActivities,link,settings,history);
    }
    @SuppressWarnings("deprecation")
    private Snapshot read()throws Exception{
        if(!available())return null;
        Map<Integer,String> running=new HashMap<>();
        Map<Integer,Page> pages=new HashMap<>();
        Task top=null;
        for(var info:manager.getRunningTasks(16)){
            if(display.getInt(info)!=0||!info.isRunning)continue;
            int winMode=(int)mode.invoke(info);
            if(winMode==2)continue; // PiP does not take focus.
            if(user.getInt(info)!=owner){
                if(top==null)return null;
                continue;
            }
            if(floating(info,winMode)){
                if(top==null)return Snapshot.overlay(info.taskId);
                continue;
            }
            int kind=(int)type.invoke(info);
            if(top==null){
                if(kind==2||kind==3)return null; // HOME and recents break the chain.
                if(kind!=1||winMode!=1||info.taskId<0)return null;
                if(info.topActivity==null)return INCOMPLETE;
                String pkg=info.topActivity.getPackageName();
                if(transientApp(pkg))return Snapshot.overlay(-1);
                top=resolve(info.taskId,pkg);
            }
            if(info.topActivity!=null&&kind==1&&winMode==1
                    &&!transientApp(info.topActivity.getPackageName())){
                running.put(info.taskId,info.topActivity.getPackageName());
                pages.put(info.taskId,page(info));
            }
        }
        return top==null?INCOMPLETE:new Snapshot(top,running,pages,-1);
    }
}
