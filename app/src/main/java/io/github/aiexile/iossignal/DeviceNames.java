package io.github.aiexile.iossignal;

import android.app.Activity;
import android.os.Build;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class DeviceNames {
    private static volatile String market="";
    private static final CompletableFuture<ColorOs.Firmware> rom=CompletableFuture.supplyAsync(()->
        ColorOs.identify(Build.BRAND,Build.MODEL,Build.DISPLAY,DeviceNames::property))
        .exceptionally(error->ColorOs.UNKNOWN);
    private static final CompletableFuture<Void> lookup=rom.thenAcceptAsync(firmware->{
        if(firmware.version().isEmpty())return;
        for(String key:new String[]{"ro.vendor.oplus.market.name","ro.vendor.oplus.market.enname",
                "ro.oppo.market.name","ro.product.marketname","ro.product.vendor.marketname"}){
            String value=property(key);
            if(!value.equalsIgnoreCase(Build.MODEL)&&value.matches("[\\p{L}\\p{N} +()._-]{1,48}")){
                market=value;break;
            }
        }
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
    static String romVersion(){
        ColorOs.Firmware firmware=rom.getNow(null);
        return firmware==null?null:firmware.version();
    }
    static void whenIdentified(Activity page,Runnable action){
        rom.thenRun(()->page.runOnUiThread(action));
    }
    static void whenReady(Activity page,Runnable action){
        lookup.thenRun(()->page.runOnUiThread(()->{if(!page.isDestroyed()&&!page.isFinishing())action.run();}));
    }
    static String current(){return display(Build.MODEL,market);}
    static String system(){return rom.getNow(ColorOs.UNKNOWN).system();}
    static String display(String model,String hint){
        if("PLZ110".equalsIgnoreCase(model))return "一加 15T";
        if("PMX110".equalsIgnoreCase(model))return "OPPO Find X10 Pro Max";
        if(model.equalsIgnoreCase(Build.MODEL)&&!market.isEmpty())hint=market;
        if(hint!=null&&!hint.isBlank())return hint.replaceFirst("(?i)^OnePlus\\s+","一加 ");
        return model;
    }
}
