package io.github.aiexile.iossignal;

/** Integer preferences. Distances and text sizes are stored in tenths of a dp. */
final class Tuning {
    enum Option {
        SIZE("时钟大小",0,300,0), WEIGHT("字体粗细",0,900,0),
        TOP("上边距",0,300,0), BOTTOM("下边距",0,300,0),
        LEFT("左边距",0,300,0), RIGHT("右边距",0,300,0),
        ALL("整体大小",70,130,100), SIGNAL("信号",70,130,100),
        RAT("4G / 5G",70,130,100), WIFI("Wi-Fi",70,130,100), BATTERY("电池",70,130,100),
        SIGNAL_WIFI("信号与 Wi-Fi",-30,100,0), WIFI_BATTERY("Wi-Fi 与电池",-30,100,0),
        SIGNAL_RAT("信号与大号制式",-30,100,0), RAT_BATTERY("大号制式与电池",-30,100,0),
        ICON_TOP("图标上边距",0,100,0), ICON_BOTTOM("图标下边距",0,100,0),
        ICON_LEFT("图标左边距",0,100,0), ICON_RIGHT("图标右边距",0,300,0);

        final String title,key;
        final int min,max,initial;
        Option(String title,int min,int max,int initial){
            this.title=title;this.min=min;this.max=max;this.initial=initial;
            key="tune_"+name();
        }
        int valid(int value){
            if(value<min||value>max)return initial;
            return value;
        }
        boolean isIconMargin(){return this==ICON_LEFT||this==ICON_RIGHT||this==ICON_TOP||this==ICON_BOTTOM;}
        String display(int value){
            if(initial==100)return value+"%";
            if(value==0)return "默认";
            if(this==WEIGHT)return Integer.toString(value);
            return String.format(java.util.Locale.ROOT,"%.1f dp",value/10f);
        }
    }
    private final int[] values=new int[Option.values().length];
    Tuning(){for(Option o:Option.values())set(o,o.initial);}
    void read(java.util.function.ToIntFunction<Option> source){
        for(Option o:Option.values())set(o,source.applyAsInt(o));
    }
    String summary(){
        StringBuilder s=new StringBuilder();
        for(Option o:Option.values())if(get(o)!=o.initial)
            s.append(o.title).append(" ").append(o.display(get(o))).append("  ");
        return s.length()==0?"全部默认":s.toString().trim();
    }
    boolean customClock(){
        return get(Option.SIZE)!=0||get(Option.WEIGHT)!=0||get(Option.LEFT)!=0||
            get(Option.RIGHT)!=0||get(Option.TOP)!=0||get(Option.BOTTOM)!=0;
    }
    // A vertically centered clock moves by half the change in padding imbalance.
    static float clockCenterY(float top,float bottom){return (top-bottom)*.5f;}
    float iconsX(){return (get(Option.ICON_LEFT)-get(Option.ICON_RIGHT))/10f;}
    float iconsY(){return (get(Option.ICON_TOP)-get(Option.ICON_BOTTOM))/10f;}
    boolean customIcons(){return iconsX()!=0||iconsY()!=0||customSlots();}
    boolean customSlots(){
        return scale(Option.RAT)!=1||scale(Option.SIGNAL)!=1||scale(Option.WIFI)!=1||scale(Option.BATTERY)!=1||
            get(Option.SIGNAL_WIFI)!=0||get(Option.WIFI_BATTERY)!=0||
            get(Option.SIGNAL_RAT)!=0||get(Option.RAT_BATTERY)!=0;
    }
    int get(Option o){return values[o.ordinal()];}
    void set(Option o,int value){values[o.ordinal()]=o.valid(value);}
    float dp(Option o){return get(o)/10f;}
    int clockPixels(float density){return get(Option.SIZE)==0?0:Math.max(1,Math.round(dp(Option.SIZE)*density));}
    // Both layers start at the status size and end at the native expanded size.
    // Retain ColorOS's own interpolation, including its font scale and display cap.
    static float clockScale(float nativeScale,float fraction,float ratio,boolean mirror){
        float scale=nativeScale+(ratio-1f)*(1f-Math.max(0f,Math.min(1f,fraction)));
        return mirror?scale/ratio:scale;
    }
    float scale(Option o){return get(Option.ALL)*get(o)/10000f;}
    // The signal host is already scaled, including its label slot.
    float labelScale(){return (float)get(Option.RAT)/get(Option.SIGNAL);}
    int labelSlot(int width,float density){
        return Math.round(4.1f*density+(width-4.1f*density)*labelScale())+labelInset(density);
    }
    int labelWidth(String label,float density){
        return labelSlot(Protocol.labelWidth(label,density),density);
    }
    int labelInset(float density){
        // The original label starts 4.1 dp into the slot. Don't draw over the bars.
        return Math.round(Math.max(-3.6f,dp(Option.SIGNAL_RAT)/scale(Option.SIGNAL))*density);
    }
    // Work from the right edge. Every preceding icon inherits the change in occupied width.
    float extra(Option o,int width){return (scale(o)-1f)*width;}
    // All offsets are leftward from the ROM positions. Keep the right edge
    // anchored, including when the active SIM is the left of two native slots.
    static final class NetworkLayout {
        float wifi,signal,between,total;
        void set(boolean swap,boolean wifiFirst,float wifiEnd,float wifiWidth,float wifiExtra,
                 float signalEnd,float signalWidth,float primaryEnd,float scaledSignalWidth,float gap){
            float signalExtra=scaledSignalWidth-signalWidth;
            total=signalExtra+wifiExtra+gap;
            float right=signalEnd;
            if(swap&&wifiFirst){
                wifi=wifiEnd-signalEnd;
                between=wifiWidth+wifiExtra-signalWidth;
                right=wifiEnd-wifiWidth+signalWidth-wifiExtra-gap;
            }else if(swap){
                right=wifiEnd;
                between=scaledSignalWidth-wifiWidth;
                wifi=wifiEnd-(signalEnd-signalWidth+wifiWidth)+signalExtra+gap;
            }else if(wifiFirst){
                between=signalExtra;
                wifi=signalExtra+gap;
            }else{
                wifi=0;
                between=wifiExtra;
                right-=wifiExtra+gap;
            }
            signal=primaryEnd-right;
        }
    }
    // ColorOS reserves about 6 dp before the bars when the small network
    // label is hidden. Match the 3 dp inset of a normal system icon slot.
    int signalStartTrim(float density){
        return Math.max(0,Math.round(6f*density*scale(Option.SIGNAL))-Math.round(3f*density));
    }
    float afterBattery(boolean wifi,boolean label,float density){
        return density*(wifi?dp(Option.WIFI_BATTERY):label?dp(Option.RAT_BATTERY):0);
    }
}
