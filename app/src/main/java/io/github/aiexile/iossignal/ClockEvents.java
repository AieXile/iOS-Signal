package io.github.aiexile.iossignal;

import android.app.AutomaticZenRule;
import android.app.Notification;
import android.content.Context;
import android.database.ContentObserver;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import io.github.aiexile.iossignal.Protocol.Symbol;
import io.github.aiexile.iossignal.Protocol.Activity;

/** Keep only notification keys. Resolve the live entry again on a confirmed tap. */
final class ClockEvents {
    private final Runnable changed;
    private boolean capsules,modes,recording,game,recordNotice,driving;
    private String call,navigation;
    private Symbol zen=Symbol.NONE;
    private WeakReference<Object> collection=new WeakReference<>(null);
    private Method all,sbn;
    private Handler ui;
    ClockEvents(Runnable changed){this.changed=changed;}
    void configure(boolean capsules,boolean modes){
        this.capsules=capsules;this.modes=modes;
        readNotices();
    }
    private int recorderState=-1;
    private boolean observing;
    private boolean vibration;
    boolean vibrate(){return vibration;}
    void observeSettings(Context context){
        if(observing)return;
        observing=true;
        Context app=context.getApplicationContext();
        if(app==null)app=context;
        var resolver=app.getContentResolver();
        var audio=app.getSystemService(android.media.AudioManager.class);
        if(audio!=null)try{
            android.content.BroadcastReceiver sound=new android.content.BroadcastReceiver(){
                @Override public void onReceive(Context ctx,android.content.Intent intent){
                    try{
                        boolean value=audio.getRingerMode()==android.media.AudioManager.RINGER_MODE_VIBRATE;
                        if(vibration!=value){vibration=value;changed.run();}
                    }catch(RuntimeException ignored){ModuleLog.error("声音状态",ignored);}
                }
            };
            app.registerReceiver(sound,new android.content.IntentFilter(android.media.AudioManager.RINGER_MODE_CHANGED_ACTION),
                Context.RECEIVER_NOT_EXPORTED);
            sound.onReceive(app,null);
        }catch(RuntimeException ignored){ModuleLog.error("声音监听",ignored);}
        ContentObserver observer=new ContentObserver(new Handler(Looper.getMainLooper())){
            @Override public void onChange(boolean self){
                update(()->recorderState=Settings.System.getInt(resolver,"recorder_status",-1));
            }
        };
        try{
            resolver.registerContentObserver(Settings.System.getUriFor("recorder_status"),false,observer);
            observer.onChange(false);
        }catch(RuntimeException ignored){ModuleLog.error("录屏监听",ignored);}
    }
    Activity activity(){
        return capsules?Activity.choose(recording||Activity.recorder(recorderState,recordNotice),call!=null,navigation!=null):Activity.NONE;
    }
    String target(){return activity().target(call,navigation);}
    Symbol focus(){return driving?Symbol.CAR:game?Symbol.GAME:zen;}
    private void update(Runnable action){
        if(Looper.myLooper()!=Looper.getMainLooper()){
            new Handler(Looper.getMainLooper()).post(()->update(action));
            return;
        }
        try{
            Activity before=activity();
            String key=target();
            Symbol previous=focus();
            action.run();
            if(before!=activity()||!Objects.equals(key,target())||modes&&previous!=focus())changed.run();
        }catch(RuntimeException ignored){ModuleLog.error("录屏状态",ignored);}
    }

    void installRecording(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,Protocol.SYSTEM+".screenrecord.RecordingController");
        module.hook(Match.instance(type,true,"updateState",void.class,boolean.class)).intercept(chain->{
            Object result=chain.proceed();
            boolean on=(boolean)chain.getArg(0);
            update(()->recording=on);
            return result;
        });
    }
    void installGame(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,"com.oplus.systemui.statusbar.observer.GameModeObserver");
        Field flag=type.getDeclaredField("isInGameMode");
        flag.setAccessible(true);
        Method update;
        try{update=Match.instance(type,true,"updateGameModeState",void.class);}
        catch(NoSuchMethodException legacy){update=Match.instance(type,true,"onChange",void.class,boolean.class);}
        module.hook(update).intercept(chain->{
            Object result=chain.proceed();
            try{
                boolean on=flag.getBoolean(chain.getThisObject());
                update(()->game=on);
            }catch(IllegalAccessException|RuntimeException ignored){ModuleLog.error("游戏模式",ignored);}
            return result;
        });
    }
    void installZen(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,Protocol.SYSTEM+".statusbar.policy.ZenModeControllerImpl");
        Class<?> config=Match.owner(cl,"android.service.notification.ZenModeConfig");
        Class<?> rule=Match.owner(cl,config.getName()+"$ZenRule");
        Field rules=config.getField("automaticRules"),kind=rule.getField("type");
        Method active=activeMethod(rule);
        module.hook(Match.instance(type,true,"fireConfigChanged",void.class,config)).intercept(chain->{
            Object result=chain.proceed();
            try{
                Symbol next=Symbol.NONE;
                if(chain.getArg(0)!=null&&rules.get(chain.getArg(0)) instanceof Map<?,?> map){
                    for(Object item:map.values()){
                        if(item==null||!(boolean)active.invoke(item))continue;
                        int value=kind.getInt(item);
                        if(value==AutomaticZenRule.TYPE_DRIVING){next=Symbol.CAR;break;}
                        if(value==AutomaticZenRule.TYPE_BEDTIME)next=Symbol.BED;
                    }
                }
                Symbol current=next;
                update(()->zen=current);
            }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("专注模式",ignored);}
            return result;
        });
    }
    private static Method activeMethod(Class<?> rule)throws NoSuchMethodException{
        try{return rule.getMethod("isActive");}
        catch(NoSuchMethodException older){return rule.getMethod("isAutomaticActive");}
    }
    private final Runnable refresh=()->update(this::readNotices);
    void installNotices(XposedInterface module,ClassLoader cl)throws Exception{
        String prefix=Protocol.SYSTEM+".statusbar.notification.collection.";
        Class<?> type=Match.owner(cl,prefix+"NotifCollection");
        all=Match.instance(type,false,"getAllNotifs",Collection.class);
        sbn=Match.instance(Match.owner(cl,prefix+"NotificationEntry"),false,"getSbn",StatusBarNotification.class);
        ui=new Handler(Looper.getMainLooper());
        module.hook(Match.instance(type,true,"dispatchEvents",void.class)).intercept(chain->{
            Object result=chain.proceed();
            if(collection.get()!=chain.getThisObject())collection=new WeakReference<>(chain.getThisObject());
            if((capsules||modes)&&!ui.hasCallbacks(refresh))ui.post(refresh);
            return result;
        });
    }
    StatusBarNotification resolveTarget(Activity expected,String key){
        if(key==null||expected!=activity()||!key.equals(target()))return null;
        Symbol previous=focus();
        StatusBarNotification item=readNotices();
        boolean same=expected==activity()&&key.equals(target());
        if(!same||modes&&previous!=focus())changed.run();
        return same?item:null;
    }
    private StatusBarNotification readNotices(){
        boolean red=false,car=false;
        StatusBarNotification green=null,blue=null;
        Object model=collection.get();
        if((capsules||modes)&&model!=null)try{
            for(Object entry:(Collection<?>)all.invoke(model)){
                StatusBarNotification item=(StatusBarNotification)sbn.invoke(entry);
                if(item==null)continue;
                Notification n=item.getNotification();
                String pkg=item.getPackageName();
                if("com.oplus.ocar".equals(pkg)&&"smart_drive_channel".equals(n.getChannelId()))car=true;
                if(!item.isOngoing())continue;
                red|="com.oplus.screenrecorder".equals(pkg)||"com.coloros.screenrecorder".equals(pkg);
                if(capsules&&Notification.CATEGORY_CALL.equals(n.category)
                        &&(green==null||item.getPostTime()>green.getPostTime()))green=item;
                if(capsules&&Notification.CATEGORY_NAVIGATION.equals(n.category)
                        &&(blue==null||item.getPostTime()>blue.getPostTime()))blue=item;
                car|="com.oplus.smartdrive".equals(pkg)||"com.realme.smartdrive".equals(pkg)
                    ||"com.coloros.smartdrive".equals(pkg);
            }
        }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("通知状态",ignored);return null;}
        recordNotice=red;driving=car;
        call=green==null?null:green.getKey();
        navigation=blue==null?null:blue.getKey();
        return green!=null?green:blue;
    }
}
