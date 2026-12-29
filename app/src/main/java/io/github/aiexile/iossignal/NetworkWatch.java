package io.github.aiexile.iossignal;

import android.annotation.SuppressLint;
import android.content.*;
import android.net.*;
import android.os.*;
import java.util.*;

/** One observer per SystemUI process. Network callbacks run on a private handler. */
@SuppressLint("MissingPermission") // Connectivity calls use the host SystemUI process and permissions.
final class NetworkWatch {
    interface Listener { void changed(boolean wifi,boolean cell,boolean vpn); }
    private final Handler main;
    private final Listener listener;
    private final Runnable sampleSim;
    private volatile Handler worker;
    private ConnectivityManager cm;
    private PowerManager power;
    private Context context;
    private int sampledNetwork=-1;
    private record Sample(String description,long elapsed){}
    private volatile Sample latest;
    String lastSample(){
        Sample value=latest;
        return value==null?"尚未复查":value.description+"（"+(SystemClock.elapsedRealtime()-value.elapsed)+" ms 前）";
    }
    private volatile java.util.concurrent.Callable<Boolean> security;
    private Boolean secured;
    volatile boolean usingController;
    private int last=-1;
    private static final int WIFI=1, CELL=2, VPN=4;
    private final Map<Network,Integer> matches=new HashMap<>();
    private final Runnable verify=this::sample;
    private final Runnable repeat=()->{
        if(power!=null&&!power.isInteractive())return;
        sample();
        schedule();
    };
    private void schedule(){
        worker.removeCallbacks(repeat);
        worker.postDelayed(repeat,12000);
    }
    NetworkWatch(Handler main,Listener listener,Runnable sampleSim){
        this.main=main;this.listener=listener;this.sampleSim=sampleSim;
    }
    void securityChanged(java.util.concurrent.Callable<Boolean> state){
        security=state;
        Handler h=worker;
        if(h!=null){
            h.removeCallbacks(checkSecurity);
            h.post(checkSecurity);
            signal();
        }
    }
    private final Runnable checkSecurity=()->{readSecurity();publish("VPN回调");};
    private void readSecurity(){
        try{
            java.util.concurrent.Callable<Boolean> state=security;
            secured=state==null?null:state.call();
        }catch(Throwable ignored){ModuleLog.error("VPN 控制器",ignored);secured=null;}
        if(usingController!=(secured!=null))ModuleLog.event("VPN 来源",secured!=null?"系统控制器":"网络回调");
        usingController=secured!=null;
    }
    void start(Context context){
        if(worker!=null)return;
        Context app=context.getApplicationContext();
        if(app==null)return;
        this.context=app;
        cm=app.getSystemService(ConnectivityManager.class);
        if(cm==null)return;
        power=app.getSystemService(PowerManager.class);
        HandlerThread thread=new HandlerThread("iOS27StatusBar-net",android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        worker=new Handler(thread.getLooper());
        worker.post(()->{
            ProcessDiagnostics.exits(app);
            try{
                NetworkRequest request=new NetworkRequest.Builder().clearCapabilities()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN).build();
                cm.registerNetworkCallback(request,changes,worker);
            }catch(RuntimeException ignored){ModuleLog.error("网络回调注册",ignored);}
            try{
                IntentFilter events=new IntentFilter(Intent.ACTION_SCREEN_ON);
                events.addAction(Intent.ACTION_USER_PRESENT);
                events.addAction(Intent.ACTION_SCREEN_OFF);
                events.addAction(Intent.ACTION_BATTERY_CHANGED);
                app.registerReceiver(new BroadcastReceiver(){
                    public void onReceive(Context ctx,Intent intent){
                        if(Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())){
                            int level=intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
                            int scale=intent.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                            ModuleLog.event("电池","电量="+(scale>0&&level>=0?level*100/scale:"未知")+
                                " 状态码="+intent.getIntExtra(BatteryManager.EXTRA_STATUS,-1)+
                                " 供电类型="+intent.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1));
                            return;
                        }
                        ModuleLog.event("屏幕",Intent.ACTION_SCREEN_OFF.equals(intent.getAction())?"熄屏":
                            Intent.ACTION_USER_PRESENT.equals(intent.getAction())?"解锁":"亮屏");
                        if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()))worker.removeCallbacks(repeat);
                        else {
                            // Sample on the worker now, then verify after callbacks settle.
                            sample();
                            signal();
                            schedule();
                        }
                    }
                },events,null,worker,Context.RECEIVER_NOT_EXPORTED);
            }catch(RuntimeException ignored){ModuleLog.error("屏幕监听",ignored);}
            sample();schedule();
        });
    }
    // Coalesce SystemUI security changes and re-read after network handover.
    void preview(Context context,Intent message,Runnable deliver){
        Handler h=worker;
        if(h==null){deliver.run();return;}
        h.post(()->{
            Bundle radio=new Bundle();
            RadioStatus.read(context,radio);
            radioEvent(radio);
            message.putExtras(radio);
            main.post(deliver);
        });
    }
    void signal(){
        Handler h=worker;
        if(h==null)return;
        h.removeCallbacks(verify);
        h.postDelayed(verify,180);
    }
    private int flags(NetworkCapabilities c){
        if(c==null)return 0;
        // A VPN can advertise all its underlying transports as well.
        if(c.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return VPN;
        if(!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))return 0;
        if(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                &&c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED))return WIFI;
        // IMS, MMS and emergency networks must not enable the large label.
        if(c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                &&c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return CELL;
        return 0;
    }
    private static void radioEvent(Bundle radio){
        ModuleLog.event("无线采样","飞行="+radio.getBoolean("flight")+" 主卡="+radio.getInt("level0",-1)
            +" 副卡="+radio.getInt("level1",-1)+" 制式="+radio.getString("network","未知")
            +" 漫游="+(radio.containsKey("roaming")?radio.getBoolean("roaming"):"未知"));
    }
    private void publish(String source){
        int bits=0;
        for(int v:matches.values())bits|=v;
        // SystemUI knows which user profiles have a VPN. A lingering network
        // handle during teardown cannot override an explicit controller result.
        if(secured!=null)bits=secured?(bits|VPN):(bits&~VPN);
        if(last==bits)return;
        DisplayHistory.network.add(source+" Wi-Fi="+((bits&WIFI)!=0)+" 移动数据="+((bits&CELL)!=0)+" VPN="+((bits&VPN)!=0));
        last=bits;
        int result=bits;
        main.post(()->listener.changed((result&WIFI)!=0,(result&CELL)!=0,(result&VPN)!=0));
    }
    private final ConnectivityManager.NetworkCallback changes=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){signal();}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c){
            int value=flags(c);
            Integer old=matches.put(n,value);
            if(old==null||old!=value){
                if(value==WIFI)DisplayHistory.network.add("Wi-Fi回调 互联网能力="+c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    +" 已验证="+c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
                publish("能力回调");signal();
            }
        }
        @Override public void onLost(Network n){matches.remove(n);publish("网络丢失");signal();}
    };
    @SuppressWarnings("deprecation")
    private void sample(){
        if(sampleSim!=null)sampleSim.run();
        // Never make synchronous network queries from a NetworkCallback.
        try{
            Map<Network,Integer> now=new HashMap<>();
            Network active=null;
            String route="未知";
            try{
                active=cm.getActiveNetwork();
                if(active==null)route="无";
            }catch(RuntimeException ignored){/* Missing route information must not affect the display decision. */}
            int wifiState=0;
            for(Network n:cm.getAllNetworks()){
                NetworkCapabilities c=cm.getNetworkCapabilities(n);
                if(c==null)continue;
                if(n.equals(active))route=c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)?"VPN":
                    c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":
                    c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"移动数据":"其他";
                int value=flags(c);
                now.put(n,value);
                if(value==WIFI){
                    wifiState|=1;
                    if(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))wifiState|=2;
                    if(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))wifiState|=4;
                }
            }
            String description="默认网络="+route+" 检测到Wi-Fi="+(wifiState!=0)+
                (wifiState==0?"":" Wi-Fi互联网能力="+((wifiState&2)!=0)+" 已验证="+((wifiState&4)!=0));
            Sample previous=latest;
            latest=new Sample(description,SystemClock.elapsedRealtime());
            if(previous==null||!description.equals(previous.description))DisplayHistory.network.add("复查 "+description);
            matches.clear();matches.putAll(now);readSecurity();publish("网络复查");
            if(sampledNetwork!=last){
                sampledNetwork=last;
                Bundle radio=new Bundle();
                RadioStatus.read(context,radio);
                radioEvent(radio);
            }
        }catch(RuntimeException ignored){ModuleLog.error("网络采样",ignored);}
    }
}
