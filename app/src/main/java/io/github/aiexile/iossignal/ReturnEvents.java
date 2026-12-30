package io.github.aiexile.iossignal;

import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import static io.github.aiexile.iossignal.ReturnPolicy.*;

/** Keep only the routing signals, never the Intent, URI or notification contents. */
final class ReturnEvents {
    private final ReturnTasks tasks;
    private final Object manager,observer;
    private final Method register,unregister;
    private final Field extension,target,caller,first,multi,intent;
    private final Field referrer,windowMode;
    private final Deliveries deliveries=new Deliveries();
    private volatile boolean listening;
    private volatile String state="未注册";
    String report(){return state;}

    ReturnEvents(ReturnTasks tasks,ClassLoader loader)throws Exception{
        this.tasks=tasks;
        String name="com.oplus.app.OplusAppSwitchManager";
        Class<?> hub=Match.owner(loader,name),api=Match.owner(loader,name+"$OnAppSwitchObserver");
        Class<?> info=Match.owner(loader,"com.oplus.app.OplusAppEnterInfo");
        extension=info.getField("extension");
        target=info.getField("targetName");
        caller=info.getField("launchedFromPackage");
        first=info.getField("firstStart");
        multi=info.getField("multiApp");
        intent=info.getField("intent");
        Field mode=null;
        try{mode=info.getField("windowMode");}
        catch(ReflectiveOperationException|SecurityException ignored){}
        windowMode=mode;
        Field origin=null;
        try{origin=Match.owner(loader,"com.android.internal.content.ReferrerIntent").getField("mReferrer");}
        catch(ReflectiveOperationException|SecurityException|LinkageError ignored){}
        referrer=origin;
        manager=hub.getMethod("getInstance").invoke(null);
        register=hub.getMethod("registerAppSwitchObserver",Context.class,api,
            Match.owner(loader,"com.oplus.app.OplusAppSwitchConfig"));
        unregister=hub.getMethod("unregisterAppSwitchObserver",Context.class,api);
        observer=Proxy.newProxyInstance(loader,new Class<?>[]{api},(proxy,method,args)->{
            switch(method.getName()){
                case "equals":return proxy==args[0];
                case "hashCode":return System.identityHashCode(proxy);
                case "toString":return "StatusReturnEvents";
                case "onAppEnter":
                    if(listening)try{enter(args[0]);}
                    catch(Exception|LinkageError ignored){state="读取异常";}
                    break;
            }
            return null;
        });
    }
    void start(Context context)throws Exception{
        // SystemUI's own OplusAppSwitchDispatcher uses the same unfiltered app config.
        listening=Boolean.TRUE.equals(register.invoke(manager,context,observer,null));
        state=listening?"等待事件":"注册失败";
        if(!listening)throw new IllegalStateException("ColorOS app switch observer unavailable");
    }
    void stop(Context context){
        if(!listening)return;
        listening=false;
        deliveries.reset();
        try{unregister.invoke(manager,context,observer);}
        catch(Exception|LinkageError e){ModuleLog.error("返回场景监听释放",e);}
    }
    private void enter(Object info)throws Exception{
        long time=SystemClock.uptimeMillis();
        state="字段不全";
        Bundle extra=(Bundle)extension.get(info);
        if(extra==null||multi.getBoolean(info)||extra.getInt("displayid",-1)!=0
                ||extra.getInt("exitBaseUserId",0)!=0)return;
        int id=extra.getInt("taskId",-1),fromId=extra.getInt("exitTaskId",-1);
        String pkg=(String)target.get(info),from=extra.getString("exitActivityPkg");
        if(id<0||pkg==null||pkg.isEmpty())return;
        String source=extra.getString("launch_source_type","");
        boolean fresh=first.getBoolean(info);
        String originalCaller=(String)caller.get(info);
        int mode=windowMode==null?0:windowMode.getInt(info);
        if(floatingMode(mode,extra.getBoolean("isTaskEmbedded")||extra.getBoolean("outSideScreen"))
                ||sidebar(fresh?originalCaller:null,source)){
            state="已忽略小窗";
            tasks.windowed(id,time);
            return;
        }
        if(mode!=0&&mode!=1)return;
        Intent latest=null;
        if(!fresh)try{latest=extra.getParcelable("key_latest_intent",Intent.class);}
        catch(RuntimeException ignored){}
        // On this ROM completeResumeLocked retains mLastNewIntent even for a later task switch.
        // ReferrerIntent.hashCode includes the per-delivery binder token. Two opens of the
        // same link are distinct, while an old delivery repeated on resume is ignored.
        boolean delivered=latest!=null&&latest.getClass().getName().equals("com.android.internal.content.ReferrerIntent")
            &&deliveries.accept(latest.hashCode());
        Intent launch=fresh||latest==null?(Intent)intent.get(info):latest;
        String action=launch==null?null:launch.getAction();
        boolean settings=action!=null&&action.startsWith("android.settings.");
        boolean linkAction=settings||Intent.ACTION_VIEW.equals(action)
                ||launch!=null&&launch.hasCategory(Intent.CATEGORY_BROWSABLE);
        String latestCaller=!fresh&&delivered?linkCaller(latest):null;
        boolean newLink=fresh&&linkAction
                ||delivered&&(linkAction||latestCaller!=null&&!latestCaller.isEmpty()&&!"com.oplus.metis".equals(latestCaller));
        String by=!fresh&&delivered&&latestCaller!=null?latestCaller:originalCaller;
        if(delivered&&sidebar(latestCaller,"")){
            state="已忽略小窗";
            tasks.windowed(id,time);
            return;
        }
        boolean history=launch!=null&&(launch.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0;
        state="已收到";
        tasks.enter(id,pkg,task->new Launch(fromId,from,task,by,source,fresh,newLink,settings,history,time));
    }
    private String linkCaller(Intent latest){
        // launchedFromPackage belongs to the original activity, not necessarily this delivery.
        if(referrer!=null)try{return (String)referrer.get(latest);}
        catch(IllegalAccessException|RuntimeException ignored){}
        return null;
    }

    // These signals are independent of the optional Oplus observer. Keep the task listener
    // working even if the ROM changes any one of these method signatures.
    static void installSignals(ReturnTasks tasks,ClassLoader loader,XposedInterface module){
        try{
            Class<?> transitions=Match.owner(loader,"com.android.wm.shell.transition.Transitions");
            Class<?> request=Match.owner(loader,"android.window.TransitionRequestInfo");
            Method start=Match.instance(transitions,true,"requestStartTransition",void.class,IBinder.class,request);
            Method type=request.getMethod("getType"),trigger=request.getMethod("getTriggerTask");
            module.hook(start).intercept(chain->{
                if(tasks.active())try{
                    Object info=chain.getArg(1);
                    // TRANSIT_OPEN is a new activity. TO_FRONT alone also happens on ordinary switches.
                    if((int)type.invoke(info)==1&&trigger.invoke(info) instanceof ActivityManager.RunningTaskInfo task)
                        tasks.opened(task,SystemClock.uptimeMillis());
                }catch(Exception|LinkageError ignored){}
                return chain.proceed();
            });
        }catch(Exception|LinkageError e){ModuleLog.error("返回窗口启动识别",e);}
        try{
            Class<?> recents=Match.owner(loader,"com.android.wm.shell.recents.RecentsTransitionHandler");
            Class<?> app=Match.owner(loader,"android.app.IApplicationThread");
            Class<?> runner=Match.owner(loader,"com.android.wm.shell.recents.IRecentsAnimationRunner");
            Method start;
            try{
                start=Match.instance(recents,true,"startRecentsTransition",IBinder.class,
                    PendingIntent.class,Intent.class,Bundle.class,
                    Match.owner(loader,"android.window.WindowContainerTransaction"),app,runner);
            }catch(NoSuchMethodException older){
                // ColorOS 16 omits the transaction. Hook only one exact overload.
                start=Match.instance(recents,true,"startRecentsTransition",IBinder.class,
                    PendingIntent.class,Intent.class,Bundle.class,app,runner);
            }
            module.hook(start).intercept(chain->{
                if(tasks.active())tasks.recents(SystemClock.uptimeMillis());
                return chain.proceed();
            });
        }catch(Exception|LinkageError e){ModuleLog.error("返回多任务识别",e);}
        // The ColorOS full-screen banner bypasses the notification row. Both it and
        // the shade report clicks to NotificationClickNotifier, including reused tasks.
        try{
            Class<?> notifier=Match.owner(loader,Protocol.SYSTEM+".statusbar.NotificationClickNotifier");
            Method click=Match.instance(notifier,true,"onNotificationClick",void.class,String.class,
                Match.owner(loader,"com.android.internal.statusbar.NotificationVisibility"));
            module.hook(click).intercept(chain->{
                if(tasks.active())try{
                    tasks.notificationClick((String)chain.getArg(0),SystemClock.uptimeMillis());
                }catch(RuntimeException|LinkageError ignored){}
                return chain.proceed();
            });
        }catch(Exception|LinkageError e){ModuleLog.error("返回通知点击确认",e);}
        try{
            String base=Protocol.SYSTEM+".statusbar.";
            Class<?> entry=Match.owner(loader,base+"notification.collection.NotificationEntry");
            Method sbn=Match.instance(entry,false,"getSbn",StatusBarNotification.class);
            Method click=Match.instance(Match.owner(loader,base+"phone.StatusBarNotificationActivityStarter"),
                true,"onNotificationClicked",void.class,entry,
                Match.owner(loader,base+"notification.row.ExpandableNotificationRow"));
            module.hook(click).intercept(chain->{
                if(tasks.active())try{
                    var n=(StatusBarNotification)sbn.invoke(chain.getArg(0));
                    if(n!=null)tasks.clicked(n.getPackageName(),SystemClock.uptimeMillis());
                }catch(Exception|LinkageError ignored){}
                return chain.proceed();
            });
        }catch(Exception|LinkageError e){ModuleLog.error("返回通知点击辅助识别",e);}
    }
}
