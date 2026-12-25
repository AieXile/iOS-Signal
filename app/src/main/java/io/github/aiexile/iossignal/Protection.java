package io.github.aiexile.iossignal;

import java.util.HashMap;
import java.util.StringJoiner;
import java.util.function.Consumer;

/** Process-local only. A new SystemUI process always retries individual features. */
final class Protection {
    static final String NOTICE="protection", PID="systemUiPid", RESTART="restartElapsed", RESTART_PID="restartPid";
    static final long WINDOW=20_000;
    static final String BOOT="系统界面在 20 秒内连续崩溃或无响应 3 次，本次启动已暂停全部界面修改。";
    private static volatile String notice="";
    static volatile Consumer<String> alert;
    static String notice(){return notice;}
    static synchronized void publish(String message){
        notice=message;
        Consumer<String> listener=alert;
        if(listener!=null)listener.accept(message);
    }

    // Feed only the main process, newest first. Unknown exits break the streak.
    static final class Exits {
        private final long now,boot;
        private final int manualPid;
        private final long manualTime;
        private int count;
        private int lastPid;
        private boolean ended;
        Exits(long now,long elapsed,int pid,long restart){
            this.now=now;
            boot=now-elapsed;
            manualPid=restart>0&&restart<=elapsed&&elapsed-restart<=WINDOW?pid:0;
            manualTime=boot+restart;
        }
        boolean add(int pid,long timestamp,boolean fault){
            if(ended)return false;
            if(!fault||pid<=0||timestamp<boot||timestamp>now||now-timestamp>WINDOW
                    ||(manualPid>0&&pid==manualPid&&timestamp>=manualTime)){
                ended=true;
                return false;
            }
            if(lastPid==pid)return false;
            lastPid=pid;
            return ++count>=3;
        }
    }

    static final class Failures {
        private final HashMap<String,long[]> samples=new HashMap<>();
        boolean repeated(String site,String type,long now){
            long[] last=samples.computeIfAbsent(site+"/"+type,k->new long[]{-1,-1});
            boolean hit=last[0]>=0&&now-last[0]<=5000;
            last[0]=last[1];last[1]=now;
            return hit;
        }
    }

    // One counter per view, only for layout writes by this module. Never count draws.
    static final class Layout {
        private static volatile int settings;
        static void settingsChanged(){settings++;}
        private int revision;
        private long first,last;
        private int count;
        boolean looping(long now){
            if(revision!=settings||count==0||now-last>100||now<last){revision=settings;count=0;first=now;}
            if(count!=0&&now==last)return false;
            last=now;
            return ++count>=48&&now-first>=1500;
        }
        void changed(Feature feature){
            if(looping(android.os.SystemClock.uptimeMillis()))feature.pause("持续重复调整布局");
        }
    }

    enum Feature {
        LOCATION("左侧定位适配"), BADGE("时钟后图标"), CLOCK("时钟样式"),
        ICONS("图标大小与间距"), PLAIN("单排信号"), GAP("切网间距"),
        VPN("VPN 角标合并"), STACKED("双卡大号制式"), NOTIFICATIONS("通知图标调整"),
        BATTERY("电池布局"), STYLE("内置图标"), NAV("沉浸式横条"), RETURN("状态栏返回");
        final String title;
        private final Failures failures=new Failures();
        private volatile String reason;
        Feature(String title){this.title=title;}
        boolean paused(){return reason!=null;}
        void error(String site,Throwable e){
            if(paused())return;
            ModuleLog.error(site,e);
            Throwable failure=e instanceof java.lang.reflect.InvocationTargetException&&e.getCause()!=null?e.getCause():e;
            synchronized(failures){
                if(!failures.repeated(site,failure.getClass().getName(),android.os.SystemClock.uptimeMillis()))return;
            }
            pause(site+" 5 秒内发生 3 次 "+failure.getClass().getSimpleName());
        }
        void pause(String why){
            synchronized(Protection.class){
                if(paused())return;
                reason=why;
                ModuleLog.event("运行保护",title+" · "+why);
                StringJoiner lines=new StringJoiner("\n");
                for(Feature f:values())if(f.paused())lines.add(f.title+"已暂停 · "+f.reason);
                publish(lines.toString());
            }
        }
    }
}
