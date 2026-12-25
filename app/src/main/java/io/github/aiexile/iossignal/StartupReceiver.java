package io.github.aiexile.iossignal;

import android.content.*;

/** Explicit, permission-protected delivery to the module app, including before unlock.
 * Hooked processes only have read access to libxposed remote preferences. */
public final class StartupReceiver extends BroadcastReceiver {
    private static final String ACTION=Protocol.APP+".STARTUP";
    private static SharedPreferences store(Context app){
        return app.createDeviceProtectedStorageContext().getSharedPreferences("module_starts",Context.MODE_PRIVATE);
    }
    static void send(Context context,StartupLog row){
        if(context==null)return;
        try{
            context.sendBroadcast(new Intent(ACTION).setClassName(Protocol.APP,Protocol.APP+".StartupReceiver")
                .putExtra("row",row.encode()));
        }catch(RuntimeException e){ModuleLog.error("发送启动记录",e);}
    }
    @Override public void onReceive(Context context,Intent intent){
        if(!ACTION.equals(intent.getAction()))return;
        record(context,intent.getStringExtra("row"));
    }
    static void record(Context context,String encoded){
        try{
            StartupLog row=StartupLog.parse(encoded);
            if(row==null)return;
            SharedPreferences prefs=store(context);
            if(row.start()<=prefs.getLong("cleared",0))return;
            String before=prefs.getString("history","");
            String after=row.merge(before);
            if(!after.equals(before))prefs.edit().putString("history",after).apply();
        }catch(RuntimeException e){ModuleLog.error("保存启动记录",e);}
    }
    static String history(Context context){
        try{return store(context).getString("history","");}
        catch(RuntimeException e){ModuleLog.error("读取启动记录",e);return "";}
    }
    static void clear(Context context){
        store(context).edit().remove("history").putLong("cleared",System.currentTimeMillis()).apply();
    }
}
