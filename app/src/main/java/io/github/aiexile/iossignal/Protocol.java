package io.github.aiexile.iossignal;

final class Protocol {
    static final String APP="io.github.aiexile.iossignal", SYSTEM="com.android.systemui",
        RESPONSE=APP+".DIAGNOSTIC", CHANNEL="assistant_status";
    static final String APPLE_RAT="apple_rat", APPLE_BATTERY="apple_battery", PREVIEW=APP+".PREVIEW", SESSION="preview_session";
    static final String IMMERSIVE_NAV="immersive_nav";
    static final String SWAP_WIFI_MOBILE="swap_wifi_mobile_16";
    static final String STACK_SIM="stack_sim_16";
    static final String HANDLE_LENGTH="handle_length_dp", HANDLE_BOTTOM="handle_bottom_tenths";
    static final int LENGTH_MIN=40, LENGTH_MAX=200, LENGTH_DEFAULT=92;
    static final int BOTTOM_MIN=0, BOTTOM_MAX=120, BOTTOM_DEFAULT=22;
    static int handleLength(int dp){return Math.max(LENGTH_MIN,Math.min(LENGTH_MAX,dp));}
    static int handleBottom(int tenths){return Math.max(BOTTOM_MIN,Math.min(BOTTOM_MAX,tenths));}
    // Keep the spring responsive on short swipes and ease into a 12 dp ceiling.
    static float handleFollowY(float dy,float density){
        if(dy==0f||density<=0f||!Float.isFinite(dy)||!Float.isFinite(density))return dy;
        float limit=12f*density,scaled=dy*.5f;
        return (limit*scaled)/(limit+Math.abs(scaled));
    }
    static final int WEIGHT_MIN=100, WEIGHT_MAX=900, REGULAR=400;
    static final int SUMMARY_LIMIT=12500, CLOCK_LIMIT=24000;
    static final int MODULE_LIMIT=96000, DISPLAY_LIMIT=26000;
    static String bounded(String text,int limit){
        if(text.length()<=limit)return text;
        String marker="\n（已截断）";
        int end=limit-marker.length();
        if(Character.isHighSurrogate(text.charAt(end-1)))end--;
        return text.substring(0,end)+marker;
    }
    enum AppleFont {
        RAT(APPLE_RAT), BATTERY(APPLE_BATTERY);
        final String enabled, custom, weight;
        AppleFont(String key){
            enabled=key;
            custom=key+"_custom_weight";
            weight=key+"_weight";
        }
        // Zero selects the original system drawing path.
        static int resolve(boolean apple,boolean custom,int value){
            if(!apple)return 0;
            return custom&&value>=WEIGHT_MIN&&value<=WEIGHT_MAX?value:REGULAR;
        }
    }
    static final String AUTO_LOCATION="clock_auto_location";
    static final String LEGACY_CLOCK_SLOTS="clock_slots", CLOCK_SLOTS="clock_slots_v2", NOTIFICATION_SIZE="notification_size";
    static final String NOTIFICATION_PERCENT="notification_percent";
    static final int NOTIFICATION_MIN=70, NOTIFICATION_MAX=130, NOTIFICATION_DEFAULT=100;
    static final String HIDE_APPS="clock_hide_apps", CUSTOM="clock_custom", GLYPHS="clock_glyphs",
        ANIMATE="clock_animate", CAPSULES="clock_capsules", FOCUS="clock_focus";
    enum Symbol {
        NONE("关闭"), HEART("爱心"), STAR("星星"), PERSON("个人"), WORK("工作"), BED("睡眠"),
        CAR("驾驶"), GAME("游戏"), PLANE("飞机"), MOON("勿扰"), BELL("静音"), ARROW("定位"),
        ALARM("闹钟"), HEADSET("耳机"), NFC("NFC"), BLUETOOTH("蓝牙"), VIBRATE("振动");
        final String title;
        Symbol(String title){this.title=title;}
        static Symbol custom(String value){
            for(Symbol s:values())if(s.ordinal()<=PLANE.ordinal()&&s.name().equals(value))return s;
            return NONE;
        }
    }
    enum Activity {
        NONE(0), NAVIGATION(0xff007aff), CALL(0xff21b75b), RECORD(0xffff3b30);
        final int color;
        Activity(int color){this.color=color;}
        static Activity choose(boolean recording,boolean call,boolean navigation){
            return recording?RECORD:call?CALL:navigation?NAVIGATION:NONE;
        }
        String target(String call,String navigation){
            return this==CALL?call:this==NAVIGATION?navigation:null;
        }
        static boolean recorder(int state,boolean notice){
            // ColorOS Recorder writes 2 on start/resume, 1 on pause, 3 on finish.
            return state==2||state==1||(state!=3&&notice);
        }
    }
    // Lower bits win. Only the chosen icon leaves the right side.
    enum ClockSlot {
        ZEN(1,Symbol.MOON), SILENT(2,Symbol.BELL), VIBRATE(4,Symbol.VIBRATE), ALARM(8,Symbol.ALARM),
        HEADSET(16,Symbol.HEADSET), NFC(32,Symbol.NFC), BLUETOOTH(64,Symbol.BLUETOOTH), LOCATION(128,Symbol.ARROW);
        final int bit;
        final Symbol glyph;
        ClockSlot(int bit,Symbol glyph){this.bit=bit;this.glyph=glyph;}
        // v1 bit 1 selected both ringer modes. Location has its own switch.
        static int selection(int saved,int legacy){
            if(saved>=0)return saved&(LOCATION.bit-1);
            return (legacy&1)|((legacy&2)==0?0:SILENT.bit|VIBRATE.bit)|((legacy&60)<<1);
        }
        static int bit(String slot,boolean vibrating){
            return switch(slot){
                case "zen" -> ZEN.bit;
                case "volume","mute" -> vibrating?VIBRATE.bit:SILENT.bit;
                case "alarm_clock" -> ALARM.bit;
                case "headset" -> HEADSET.bit;
                case "nfc" -> NFC.bit;
                case "bluetooth" -> BLUETOOTH.bit;
                case "location" -> LOCATION.bit;
                default -> 0;
            };
        }
        static boolean prefer(int mask,int current,int candidate){
            return (mask&candidate)!=0&&(current==0||candidate<current);
        }
        // setIconVisibility is a request, and can even be a no-op. Only use
        // it for ROMs that have no location slot in the main icon strip.
        static boolean locationVisible(Boolean model,Boolean request){
            return model!=null?model:Boolean.TRUE.equals(request);
        }
        // A badge can be drawn by the source clock or by its control-center mirror.
        static boolean replaceLeftLocation(int mask,boolean clockShown,boolean returningBadge,boolean hasBadge){
            return (mask&LOCATION.bit)!=0&&(clockShown||returningBadge)&&hasBadge;
        }
        static boolean onClockSide(int iconCenter,int barLeft,int barWidth){
            return barWidth>0&&iconCenter>=barLeft&&iconCenter<barLeft+barWidth/2;
        }
        // Both names can represent the same ringer indication. Remember only
        // additions owned by this call, including when layout nests updateStates.
        static String alias(String slot){
            return "volume".equals(slot)?"mute":"mute".equals(slot)?"volume":null;
        }
        static boolean matches(String moved,String slot){
            return moved!=null&&slot!=null&&(slot.equals(moved)||slot.equals(alias(moved)));
        }
        // ColorOS 16 uses ArrayList, 17 uses Set. A nested pass must never
        // insert a duplicate or take ownership of an existing system entry.
        private static boolean addSlot(java.util.Collection<String> ignored,String slot){
            return (ignored instanceof java.util.Set<?>||!ignored.contains(slot))&&ignored.add(slot);
        }
        static int exclude(java.util.Collection<String> ignored,String moved){
            if(moved==null||ignored==null)return 0;
            String other=alias(moved);
            return (addSlot(ignored,moved)?1:0)|(other!=null&&addSlot(ignored,other)?2:0);
        }
        static void restore(java.util.Collection<String> ignored,String moved,int added){
            if((added&1)!=0)ignored.remove(moved);
            if((added&2)!=0)ignored.remove(alias(moved));
        }
        private static final ClockSlot[] ORDER=values();
        static Symbol choose(int best,Symbol focus,Symbol custom){
            if(focus!=Symbol.NONE)return focus;
            if((best==0||best==LOCATION.bit)&&custom!=Symbol.NONE)return custom;
            return best==0?Symbol.NONE:ORDER[Integer.numberOfTrailingZeros(best)].glyph;
        }
    }
    // The clock parent already applies its opacity to the badge.
    static int badgeAlpha(float notifications,float clock){
        if(!(clock>0&&notifications>0))return 0;
        return Math.round(255f*Math.min(1f,notifications/clock));
    }
    static int notificationPercent(int value){
        return value>=NOTIFICATION_MIN&&value<=NOTIFICATION_MAX?value:NOTIFICATION_DEFAULT;
    }
    static float notificationTarget(float textSize,int percent){
        return textSize*(notificationPercent(percent)/100f);
    }
    static float notificationScale(float rendered,float target,float space){
        if(!(rendered>0&&target>0&&space>0)||!Float.isFinite(rendered))return 1;
        return Math.min(space,target)/rendered;
    }
    static int clockEnd(int nativeEnd,int paddingRight,boolean customRight,int badgeWidth){
        // StatClock normally reserves 6 dp after the text. With a compound
        // icon that space would sit between the last digit and the icon.
        // Keep real padding outside the icon and allow for truncated text width.
        if(badgeWidth>0)return paddingRight+badgeWidth+1;
        return customRight?paddingRight:nativeEnd;
    }
    static boolean badgeOverlap(int left,int right,int from,int to,int hysteresis){
        return right>left&&to>from&&left<to&&right+hysteresis>from;
    }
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
    // Only recognize cellular strength icons. -2 is no service, -1 is unknown.
    static int signalLevel(String name){
        if(name.endsWith("_os17"))name=name.substring(0,name.length()-5);
        if(name.endsWith("_fully"))name=name.substring(0,name.length()-6);
        if(name.equals("stat_sys_signal_null")||name.equals("stat_signal_signal_null_lte")||
            name.equals("stat_signal_noservice_lte")||name.equals("stat_signal_soft_noservice"))return -2;
        int n=name.length();
        if(n<3||name.charAt(n-2)!='_')return -1;
        int level=name.charAt(n-1)-'0';
        if(level<0||level>5)return -1;
        return switch(name.substring(0,n-2)){
            case "stat_signal_signal_lte_single","stat_signal_soft_signal","stat_signal_signal_novoice",
                "stat_signal_single_novoice","stat_sys_signal","stat_sys_signal_soft_signal" -> level<=4?level:-1;
            case "stat_sys_signal_5_bar","stat_sys_signal_soft_5_bar_signal" -> Math.round(level*4f/5f);
            default -> -1;
        };
    }
    // ColorOS 16 binds the network type as an Icon.Resource per SIM.
    static String imageLabel(String name){
        return switch(name){
            case "stat_signal_connected_4g_lte_big","stat_signal_connected_soft_4g_lte_big",
                 "stat_signal_connected_lte_big","stat_signal_connected_soft_lte_big",
                 "stat_signal_connected_big_4g","stat_signal_connected_4_5g_lte_big",
                 "stat_sys_data_fully_connected_tmo_4g_lte","stat_sys_data_fully_connected_sprint_lte" -> "4G";
            case "stat_signal_connected_4gp_lte_big","stat_signal_connected_soft_4gp_lte_big",
                 "stat_signal_connected_lte_plus_big","stat_signal_connected_soft_lte_plus_big",
                 "stat_signal_connected_big_4g_plus","stat_signal_connected_4_5g_plus",
                 "stat_sys_data_fully_connected_tmo_4g_plus_lte" -> "4G+";
            case "stat_signal_connected_5g","stat_signal_connected_soft_5g","stat_signal_connected_big_5g",
                 "stat_sys_data_fully_connected_5_dot_5g","stat_sys_data_fully_connected_5g_e",
                 "stat_sys_data_fully_connected_5g_uc","stat_sys_data_fully_connected_5g_uwb_global",
                 "stat_sys_data_fully_connected_sprint_5g","stat_sys_data_fully_connected_tmo_5g" -> "5G";
            case "stat_sys_data_fully_connected_5g_plus","stat_sys_data_fully_connected_5g_plus_plus" -> "5G+";
            case "stat_sys_data_fully_connected_5g_a" -> "5GA";
            default -> "";
        };
    }
    static String label(String name){
        return switch(name){
            case "FourGPlus","LTEPlus","FourDotFiveGPlus" -> "4G+";
            case "FiveGA" -> "5GA";
            case "FiveGPlus","FiveGPlusPlus" -> "5G+";
            case "FourG","LTE","FourDotFiveG" -> "4G";
            // ColorOS 17 gives NR5GPlus a "5G" prefix and an empty suffix.
            case "FiveG","FiveGBasic","FiveGSA","NR5G","NR5GPlus","FiveDotFiveG","FiveGUC","FiveGUWB",
                 "FiveGE","LTECA5GE","Tigo5GConnected","Tigo5GNotRestricted" -> "5G";
            default -> "";
        };
    }
}
