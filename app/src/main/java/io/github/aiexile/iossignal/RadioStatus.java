package io.github.aiexile.iossignal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.telephony.*;
import java.util.ArrayList;

/** Read only levels and network class. SIM identifiers stay in this process. */
final class RadioStatus {
    @SuppressLint("MissingPermission")
    static void read(Context context,Bundle data){
        try{
            if(Settings.Global.getInt(context.getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)!=0){
                data.putBoolean("flight",true);
                return;
            }
            TelephonyManager phone=context.getSystemService(TelephonyManager.class);
            if(phone==null||phone.getActiveModemCount()==0)return;
            boolean canRead=context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
                ==android.content.pm.PackageManager.PERMISSION_GRANTED;
            ArrayList<TelephonyManager> sims=new ArrayList<>();
            if(canRead)try{
                SubscriptionManager subs=context.getSystemService(SubscriptionManager.class);
                var list=subs.getActiveSubscriptionInfoList();
                if(list!=null)for(SubscriptionInfo sim:list){
                    var tm=phone.createForSubscriptionId(sim.getSubscriptionId());
                    if(sim.getSubscriptionId()==SubscriptionManager.getActiveDataSubscriptionId())sims.add(0,tm);
                    else sims.add(tm);
                }
            }catch(RuntimeException ignored){ModuleLog.error("卡槽读取",ignored);}
            if(sims.isEmpty()){
                if(phone.getSimState()==TelephonyManager.SIM_STATE_ABSENT&&phone.getSimState(0)==TelephonyManager.SIM_STATE_ABSENT
                        &&(phone.getActiveModemCount()==1||phone.getSimState(1)==TelephonyManager.SIM_STATE_ABSENT)){
                    data.putInt("level0",-2);
                    return;
                }
                sims.add(phone);
            }
            for(int i=0;i<Math.min(2,sims.size());i++){
                TelephonyManager sim=sims.get(i);
                try{
                    SignalStrength strength=sim.getSignalStrength();
                    if(strength!=null)data.putInt("level"+i,strength.getLevel());
                }catch(RuntimeException ignored){ModuleLog.error("信号等级",ignored);}
                if(canRead)try{
                    ServiceState state=sim.getServiceState();
                    if(state!=null&&state.getState()!=ServiceState.STATE_IN_SERVICE&&sim.getDataState()!=TelephonyManager.DATA_CONNECTED)
                        data.putInt("level"+i,-2);
                }catch(RuntimeException ignored){ModuleLog.error("服务状态",ignored);}
            }
            TelephonyManager primary=sims.get(0);
            try{data.putBoolean("roaming",primary.isNetworkRoaming());}catch(RuntimeException ignored){ModuleLog.error("漫游采样",ignored);}
            try{data.putInt("traffic",primary.getDataActivity());}catch(RuntimeException ignored){ModuleLog.error("数据活动",ignored);}
            if(canRead)try{
                String label=switch(primary.getDataNetworkType()){
                    case TelephonyManager.NETWORK_TYPE_LTE -> "4G";
                    case TelephonyManager.NETWORK_TYPE_NR -> "5G";
                    default -> "";
                };
                if(!label.isEmpty())data.putString("network",label);
            }catch(RuntimeException ignored){ModuleLog.error("制式采样",ignored);}
        }catch(RuntimeException ignored){ModuleLog.error("无线状态",ignored);}
    }
}
