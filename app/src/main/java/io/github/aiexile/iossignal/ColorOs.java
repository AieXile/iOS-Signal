package io.github.aiexile.iossignal;

import java.util.Locale;
import java.util.function.Function;

/** Shared by the settings app and SystemUI. An empty version means unsupported. */
final class ColorOs {
    static String version(String brand,String model,String display,Function<String,String> property){
        boolean onePlus="OnePlus".equalsIgnoreCase(brand);
        if(!onePlus&&!"OPPO".equalsIgnoreCase(brand))return "";
        String value=property.apply("ro.build.version.oplusrom.display");
        if(value.isEmpty())value=property.apply("ro.build.version.oplusrom");
        if(value.isEmpty())value=property.apply("ro.build.version.opporom");
        String version=value.replaceFirst("(?i)^(?:ColorOS\\s*)?V?","");
        if(!version.matches("\\d{1,2}(\\.\\d{1,3}){0,3}"))return "";

        // OxygenOS also exposes numeric Oplus ROM versions. Require evidence of
        // a Chinese build on OnePlus, and reject explicit conflicting markers.
        String build=(display+" "+value).toUpperCase(Locale.ROOT);
        if(onePlus)build+=" "+property.apply("ro.build.display.full_id").toUpperCase(Locale.ROOT);
        if(build.contains("OXYGEN")||build.contains("REALME")||build.contains("LINEAGE")
                ||build.contains("AOSP"))return "";
        if(onePlus){
            String region=property.apply("ro.vendor.oplus.regionmark");
            if(build.contains("EX01")||(!region.isEmpty()&&!"CN".equalsIgnoreCase(region)))return "";
            if(!build.contains("COLOROS")&&!build.contains("CN01")&&region.isEmpty()
                    &&!model.matches("P[A-Z]{2}110"))return "";
        }
        return version;
    }
}
