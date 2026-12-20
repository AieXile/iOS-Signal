package io.github.aiexile.iossignal;

import android.app.Activity;
import android.os.Build;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class DeviceNames {
    private static volatile String market="",os="Android "+Build.VERSION.SDK_INT;
    private static final CompletableFuture<Void> lookup=CompletableFuture.runAsync(()->{
        for(String key:new String[]{"ro.vendor.oplus.market.name","ro.vendor.oplus.market.enname",
                "ro.oppo.market.name","ro.product.marketname","ro.product.vendor.marketname"}){
            String value=property(key);
            if(!value.equalsIgnoreCase(Build.MODEL)&&value.matches("[\\p{L}\\p{N} +()._-]{1,48}")){
                market=value;break;
            }
        }
        String version=property("ro.build.version.oplusrom.display");
        if(version.isEmpty())version=property("ro.build.version.oplusrom").replaceFirst("^[vV]","");
        if(version.matches("\\d{1,2}(\\.\\d{1,2}){0,2}"))os="ColorOS "+version;
        else if(Build.VERSION.RELEASE.matches("\\d{1,2}(\\.\\d{1,2}){0,2}"))os="Android "+Build.VERSION.RELEASE;
    });
    private static String property(String key){
        try{
            Process proc=new ProcessBuilder("/system/bin/getprop",key).start();
            try(var in=proc.getInputStream()){
                if(proc.waitFor(500,TimeUnit.MILLISECONDS)&&proc.exitValue()==0)
                    return new String(in.readNBytes(200),StandardCharsets.UTF_8).trim();
                proc.destroy();
            }
        }catch(Exception ignored){}
        return "";
    }
    static void prepare(){ /* initialize off the UI thread when the first page opens */ }
    static void whenReady(Activity page,Runnable action){
        lookup.thenRun(()->page.runOnUiThread(()->{if(!page.isDestroyed()&&!page.isFinishing())action.run();}));
    }
    static String current(){return display(Build.MODEL,market);}
    static String system(){return os;}
    static String display(String model,String hint){
        if("PLZ110".equalsIgnoreCase(model))return "一加 15T";
        if("PMX110".equalsIgnoreCase(model))return "OPPO Find X10 Pro Max";
        if(model.equalsIgnoreCase(Build.MODEL)&&!market.isEmpty())hint=market;
        if(hint!=null&&!hint.isBlank())return hint.replaceFirst("(?i)^OnePlus\\s+","一加 ");
        return model;
    }
}