package io.github.aiexile.iossignal;

final class Protocol {
    static final String APP="io.github.aiexile.iossignal", SYSTEM="com.android.systemui",
        RESPONSE=APP+".DIAGNOSTIC", CHANNEL="assistant_status", VERSION="5.0.3";
    static float ease(long elapsed,long duration){
        float t=Math.max(0f,Math.min(1f,(float)elapsed/duration));
        return t*t*(3f-2f*t);
    }
    // Independent allocations with a common visual width. A compact mobile
    // row contributes no extra pixels, even during a network handover.
    static int sharedWidth(int wifiWidth,float density){
        int gap=Math.round(1.5f*density);
        if(wifiWidth<18*density||wifiWidth>28*density)wifiWidth=Math.round(23*density);
        return wifiWidth+gap;
    }
    static int allocation(boolean wifiSlot,boolean mobileLabel,boolean waiting,boolean compact,int shared,float density){
        if(wifiSlot)return Math.round(1.5f*density);
        return !compact&&(mobileLabel||waiting)?shared:0;
    }
    static float beforeWifiFade(float oldEnd,float end,float d){
        float delta=end-oldEnd;
        return Math.abs(delta)<=Math.round(4f*d)?Math.round(delta):0;
    }
    // The two vectors already include about 1.2 dp of transparent edge.
    static float signalShift(float distance,float density){
        if(!Float.isFinite(distance)||density<=0)return 0;
        float delta=distance-Math.round(4f*density);
        // Never bridge a different icon or pull a disappearing slot back onscreen.
        return Math.abs(delta)<=Math.round(4f*density)?Math.round(delta):0;
    }
    static int labelWidth(String label,float density){
        return Math.round((label.length()==3?30f:23f)*density);
    }
    // Always test the *expanded* width. Measuring only the current compact
    // slot would restore the label immediately and restart the hide animation.
    static boolean cloudOverlap(int right,int nativeWidth,int labelWidth,int from,int to,int hysteresis){
        return nativeWidth>0&&labelWidth>0&&to>from&&right>from
            &&right-nativeWidth-labelWidth<to+hysteresis;
    }
    static float digitScale(float w,float h,float tw,float th,float iconWidth){
        if(!(w>h&&h>0&&tw>0&&th>0&&iconWidth>0))return 0;
        return Math.max(0,Math.min(1f,Math.min((w-h*.27f-iconWidth)/tw,h*.59f/th)));
    }
    static String visibleLabel(CharSequence text){
        if(text==null||text.length()>16)return "";
        String s=text.toString().trim().replace(" ","").replace("\u200b","").toUpperCase(java.util.Locale.ROOT);
        return switch(s){
            case "4G","4G+","5G","5G+","5GA" -> s;
            case "LTE" -> "4G";
            case "LTE+" -> "4G+";
            case "5G-A" -> "5GA";
            case "5G++" -> "5G+";
            default -> "";
        };
    }
    static String label(String name){
        return switch(name){
            case "FourGPlus","LTEPlus","FourDotFiveGPlus" -> "4G+";
            case "FiveGA" -> "5GA";
            case "NR5GPlus","FiveGPlus","FiveGPlusPlus" -> "5G+";
            case "FourG","LTE","FourDotFiveG" -> "4G";
            case "FiveG","FiveGBasic","FiveGSA","NR5G","FiveDotFiveG","FiveGUC","FiveGUWB",
                 "FiveGE","LTECA5GE","Tigo5GConnected","Tigo5GNotRestricted" -> "5G";
            default -> "";
        };
    }
}
