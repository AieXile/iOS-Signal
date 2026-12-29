package io.github.aiexile.iossignal;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Shared by the settings app and SystemUI. Brand and region only help name the ROM. */
final class ColorOs {
    // A realme UI release number can differ from the underlying Oplus version.
    record Firmware(String version,String system){}
    static final Firmware UNKNOWN=new Firmware("","");
    private static final String NUMBER="\\d{1,2}(?:\\.\\d{1,3}){0,3}";
    private static final Pattern VALUE=Pattern.compile("(?i)V?("+NUMBER+")");
    private static final Pattern NAMED=Pattern.compile(
        "(?i)(Color\\s*OS|Oxygen\\s*OS|realme\\s*UI)[ _-]*V?("+NUMBER+")(?![\\d.a-z])");

    static boolean is16(String version){
        return "16".equals(version)||version!=null&&version.startsWith("16.");
    }
    private static String number(String value){
        var numeric=VALUE.matcher(value.trim());
        if(numeric.matches())return numeric.group(1);
        var named=NAMED.matcher(value);
        return named.find()?named.group(2):"";
    }
    static String version(String brand,String model,String display,Function<String,String> property){
        return identify(brand,model,display,property).version();
    }
    static Firmware identify(String brand,String model,String display,Function<String,String> property){
        String shown=property.apply("ro.build.version.oplusrom.display").trim();
        String base=number(shown);
        boolean realmeDisplay=shown.regionMatches(true,0,"realme",0,6);
        String raw="";
        if(base.isEmpty()||realmeDisplay){
            raw=property.apply("ro.build.version.oplusrom");
            if(number(raw).isEmpty())raw=property.apply("ro.build.version.opporom");
            base=number(raw);
        }
        String build=(display+" "+property.apply("ro.build.display.full_id")+" "+shown+" "+raw).toUpperCase(Locale.ROOT);
        if(build.contains("LINEAGE")||build.contains("AOSP")||build.contains("HYPEROS")||build.contains("MIUI"))
            return UNKNOWN;

        // Ported ROMs often keep the original device brand, model and region.
        String realme=number(property.apply("ro.build.version.realmeui"));
        String oxygen=number(property.apply("ro.build.version.oxygenos"));
        if(oxygen.isEmpty())oxygen=number(property.apply("ro.oxygen.version"));
        var named=NAMED.matcher(build);
        String family="";
        if(named.find()){
            family=named.group(1);
            if(family.startsWith("REALME"))realme=named.group(2);
            else if(family.startsWith("OXYGEN"))oxygen=named.group(2);
            else if(base.isEmpty())base=named.group(2);
        }
        if(base.isEmpty()&&realme.isEmpty()&&oxygen.isEmpty())return UNKNOWN;

        if(!realme.isEmpty())return new Firmware(base.isEmpty()?realme:base,"realme UI "+realme);
        if(!oxygen.isEmpty())return new Firmware(base.isEmpty()?oxygen:base,"OxygenOS "+oxygen);
        if(family.isEmpty()&&!build.contains("COLOROS")){
            if(build.contains("OXYGEN"))return new Firmware(base,"OxygenOS "+base);
            if("realme".equalsIgnoreCase(brand)||build.contains("REALME UI"))return new Firmware(base,"realme UI");
            if("OnePlus".equalsIgnoreCase(brand)&&!build.contains("CN01")){
                String region=property.apply("ro.vendor.oplus.regionmark");
                boolean overseas=region.isEmpty()?model.startsWith("CPH"):!"CN".equalsIgnoreCase(region);
                if(build.contains("EX01")||overseas)return new Firmware(base,"OxygenOS "+base);
            }
        }
        return new Firmware(base,"ColorOS "+base);
    }
}
