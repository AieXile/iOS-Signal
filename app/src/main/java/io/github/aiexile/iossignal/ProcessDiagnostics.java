package io.github.aiexile.iossignal;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Locale;

final class ProcessDiagnostics {
    private static volatile String exitInfo="进程退出记录尚未读取";
    static String lastExits(){return exitInfo;}

    // Only the settings application owns its handler. Do not replace SystemUI crash handling.
    static void app(SharedPreferences local){
        if(!Protocol.APP.equals(Application.getProcessName()))return;
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        if(previous==null)return;
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{
                if(!(error instanceof OutOfMemoryError))
                    local.edit().putString("appCrash","应用未捕获异常 "+BuildConfig.VERSION_NAME+" "+
                        new java.util.Date()+"\n"+ModuleLog.trace(error)).commit();
            }finally{previous.uncaughtException(thread,error);}
        });
    }
    static String appReport(Context app,SharedPreferences local){
        exits(app);
        String crash=local.getString("appCrash","");
        return exitInfo+(crash.isEmpty()?"":"\n"+crash);
    }

    // Worker thread only. The host may have a privileged UID. Filter to the exact
    // process and never request traces, descriptions or other packages' log data.
    static void exits(Context context){
        try{
            String name=Application.getProcessName();
            if(!name.equals(context.getPackageName()))return;
            ActivityManager am=context.getSystemService(ActivityManager.class);
            StringBuilder out=new StringBuilder(name+" 历史退出 · 系统记录");
            SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT);
            int count=0;
            for(ApplicationExitInfo info:am.getHistoricalProcessExitReasons(name,0,12)){
                if(!name.equals(info.getProcessName()))continue;
                String reason=switch(info.getReason()){
                    case ApplicationExitInfo.REASON_CRASH -> "Java 崩溃";
                    case ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生崩溃";
                    case ApplicationExitInfo.REASON_ANR -> "ANR";
                    case ApplicationExitInfo.REASON_LOW_MEMORY -> "内存不足";
                    case ApplicationExitInfo.REASON_SIGNALED -> "信号终止";
                    case ApplicationExitInfo.REASON_USER_REQUESTED -> "用户请求";
                    default -> "原因码 "+info.getReason();
                };
                out.append("\n").append(date.format(info.getTimestamp())).append("  ").append(reason)
                    .append(" 状态码=").append(info.getStatus());
                if(++count>=4)break;
            }
            exitInfo=out.append(count==0?" 无":"").toString();
        }catch(RuntimeException e){
            exitInfo="读取退出记录受限";
            ModuleLog.error("进程退出记录",e);
        }
    }
}
