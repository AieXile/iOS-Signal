package io.github.aiexile.iossignal;

import java.util.*;
import java.util.zip.*;
import java.io.*;
import static io.github.aiexile.iossignal.Tuning.Option.*;

public class Check {
    public int getIcon(){return 1;}
    public static int staticIcon(){return 2;}
    public abstract static class Abstract {public abstract int getIcon();}
    private static void reject(Class<?> owner,String name,Class<?> result,Class<?>... args)throws Exception{
        try{Match.instance(owner,true,name,result,args);throw new AssertionError(name);}
        catch(NoSuchMethodException expected){}
    }
    private static void matching()throws Exception{
        Match.instance(Check.class,true,"getIcon",int.class);
        reject(Check.class,"getIcon",boolean.class);
        reject(Check.class,"getIcon",int.class,int.class);
        reject(Check.class,"staticIcon",int.class);
        reject(Abstract.class,"getIcon",int.class);
        reject(Check.class,"removed",int.class);
        for(int i=0;i<128;i++){
            int mask=Match.features((i&1)!=0,(i&2)!=0,(i&4)!=0,(i&8)!=0,(i&16)!=0,(i&32)!=0,(i&64)!=0);
            int expected=(i&1)|((i&7)==7?2:0)|((i&8)>>1)|((i&48)==48?8:0)|((i&64)>>2);
            if(mask!=expected)throw new AssertionError("feature combination "+i);
        }
        if(!Match.status(Match.ALL).endsWith("5/5"))throw new AssertionError("mask");
        for(float h:new float[]{14.8f,24,46,60})for(float digits:new float[]{.4f,.91f,1.38f}){
            float w=1.72f*h,tw=digits*h,th=.61f*h;
            for(float iconWidth:new float[]{.43125f*h,.747f*h}){
                float scale=Protocol.digitScale(w,h,tw,th,iconWidth);
                if(scale<=0||scale>1||scale*tw+iconWidth+h*.26f>w||scale*th>.60f*h)throw new AssertionError("inline size");
            }
        }
        if(Protocol.digitScale(0,0,2,3,1)!=0||Protocol.digitScale(12,10,5,6,15)!=0)throw new AssertionError("invalid bounds");
        System.out.println("128 feature combinations, 6 method checks and battery layouts passed");
    }
    private static void compose(String dex){
        int roam=dex.indexOf("RoamingText-");
        if(roam<0)throw new AssertionError("missing Compose roaming");
        int rStart=dex.indexOf('(',roam);
        String rName=dex.substring(roam,rStart);
        java.util.regex.Matcher rm=java.util.regex.Pattern.compile("L[^;]+;|J|I|Z").matcher(dex.substring(rStart+1,dex.indexOf(')',rStart)));
        List<String> rt=new ArrayList<>();
        while(rm.find()){
            String s=rm.group();
            rt.add(s.equals("Z")?"boolean":s.equals("J")?"long":s.equals("I")?"int":s.substring(1,s.length()-1).replace('/','.'));
        }
        String[] rp=rt.toArray(new String[0]);
        if(!Match.roamingShape(rName,rp)||Match.roamingShape("NetworkTypeText",rp))throw new AssertionError(rName+rt);
        for(int i=0;i<rp.length;i++){
            String[] changed=rp.clone();changed[i]="wrong";
            if(Match.roamingShape(rName,changed))throw new AssertionError("RoamingText parameter "+i);
        }
        System.out.println("Verified "+rName+" and all parameter positions");
        int index=dex.indexOf("NetworkTypeText-"),start=dex.indexOf('(',index),end=dex.indexOf(')',start);
        String name=dex.substring(index,start);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("L[^;]+;|J|I").matcher(dex.substring(start+1,end));
        List<String> types=new ArrayList<>();
        while(m.find()){
            String t=m.group();
            types.add(t.equals("J")?"long":t.equals("I")?"int":t.substring(1,t.length()-1).replace('/','.'));
        }
        String[] p=types.toArray(new String[0]);
        if(!Match.textShape(name,p)||!Match.textShape("NetworkTypeText-newHash",p)
                ||Match.textShape("Unrelated",p)||Match.textShape(name,Arrays.copyOf(p,12)))
            throw new AssertionError(name+types);
        for(int position:new int[]{0,1,2,3,10,11,12}){
            String[] modified=p.clone();modified[position]="incompatible";
            if(Match.textShape(name,modified))throw new AssertionError("parameter "+position);
        }
        System.out.println("Verified "+name+" and rejected incompatible shapes");
    }
    private static void tuning(){
        Tuning t=new Tuning();
        if(t.customClock()||t.customIcons()||t.labelInset(3.5f)!=0||t.scale(SIGNAL)!=1)throw new AssertionError("default layout");
        for(int all:new int[]{70,100,130})for(int signal:new int[]{70,100,130}){
            t.set(ALL,all);t.set(SIGNAL,signal);
            int prior=0;
            for(int size:new int[]{70,100,130}){
                t.set(RAT,size);
                if(Math.abs(t.scale(SIGNAL)*t.labelScale()-all*size/10000f)>.0001f)
                    throw new AssertionError("independent RAT scale");
                int width=t.labelWidth("5G+",3.5f);
                if(width<=prior||width<=t.labelWidth("4G",3.5f))throw new AssertionError("RAT width");
                prior=width;
            }
        }
        t.read(o->o.initial);
        if(t.labelWidth("4G+",3.5f)!=Protocol.labelWidth("4G+",3.5f))throw new AssertionError("default width");
        // PLZ110 at 560 dpi: two 42 px icons, 21 px apart, then a 31 px signal gap.
        int trim=t.signalStartTrim(3.5f);
        if(344-(312+trim)-1!=21)throw new AssertionError("signal start gap");
        for(int gap:new int[]{-30,0,15,100}){
            t.set(SIGNAL_WIFI,gap);t.set(WIFI_BATTERY,gap);
            if(t.signalStartTrim(3.5f)!=trim)throw new AssertionError("unrelated gap changed signal start");
        }
        t.read(o->o.initial);
        t.set(SIZE,150);t.set(LEFT,80);
        if(t.clockPixels(3.5f)!=53||t.clockPixels(3.3125f)!=50)throw new AssertionError("clock measurement");
        for(float density:new float[]{3.5f,3.3125f}){
            int top=Math.round(2.7f*density),bottom=Math.round(5.7f*density);
            if(Tuning.clockCenterY(top,0)!=top*.5f||Tuning.clockCenterY(0,bottom)!=-bottom*.5f||
                Tuning.clockCenterY(top,top)!=0||Tuning.clockCenterY(0,0)!=0||
                Tuning.clockCenterY(top-2,bottom-1)!=(top-bottom-1)*.5f)
                throw new AssertionError("notification alignment "+density);
        }
        for(float density:new float[]{3.5f,3.3125f})for(int size:new int[]{100,130,150,180,300}){
            t.set(SIZE,size);
            float status=t.clockPixels(density),footer=Math.round(13*density),ratio=status/footer;
            for(int i=0;i<=200;i++){
                float fraction=1f-Math.abs(100-i)/100f;
                float nativeScale=1f+1.8f*fraction;
                float a=status*Tuning.clockScale(nativeScale,fraction,ratio,true);
                float b=footer*Tuning.clockScale(nativeScale,fraction,ratio,false);
                float expected=status+(footer*2.8f-status)*fraction;
                if(Math.abs(a-b)>.001f||Math.abs(b-expected)>.001f)throw new AssertionError("clock handoff "+i);
            }
        }
        t.set(SIZE,150);
        if(!t.customClock()||t.dp(LEFT)!=8||t.dp(SIZE)!=15||t.customIcons())throw new AssertionError("clock preset");
        t.set(WEIGHT,901);t.set(ALL,0);t.set(SIGNAL_WIFI,101);
        if(t.get(WEIGHT)!=0||t.customIcons())throw new AssertionError("invalid preferences");
        t.set(ICON_TOP,27);t.set(ICON_LEFT,15);
        if(!t.customIcons()||t.customSlots()||t.iconsX()!=1.5f||t.iconsY()!=2.7f)throw new AssertionError("right group");
        t.set(ICON_BOTTOM,57);t.set(ICON_RIGHT,120);
        if(t.iconsX()!=-10.5f||t.iconsY()!=-3||t.dp(LEFT)!=8)throw new AssertionError("opposite margins");
        t.set(ICON_BOTTOM,27);t.set(ICON_RIGHT,15);
        if(t.customIcons())throw new AssertionError("balanced margins");
        t.set(WIFI_BATTERY,-20);t.set(RAT_BATTERY,10);
        if(t.afterBattery(true,true,3.5f)!=-7||t.afterBattery(false,true,3.5f)!=3.5f||
           t.afterBattery(false,false,3.5f)!=0)throw new AssertionError("wrong network gap");
        for(int overall:new int[]{70,100,130})for(int single:new int[]{70,100,130}){
            t.set(ALL,overall);t.set(SIGNAL,single);
            if(Math.abs(t.extra(SIGNAL,100)+100-overall*single/100f)>.001f)throw new AssertionError("scale");
            for(float d:new float[]{1,3.3125f,3.5f,4}){
                float start=6*d*t.scale(SIGNAL)-t.signalStartTrim(d);
                if(t.signalStartTrim(d)<0||Math.abs(start-3*d)>1)throw new AssertionError("scaled signal start");
                t.set(SIGNAL_RAT,20);
                if(Math.abs(t.labelInset(d)*t.scale(SIGNAL)-2*d)>1)throw new AssertionError("scaled label gap");
                t.set(SIGNAL_RAT,-30);
                if(Protocol.labelWidth("5G",d)+t.labelInset(d)<=0)throw new AssertionError("negative label");
            }
        }
        t.read(o->o.initial);
        if(t.customIcons()||t.get(SIZE)!=0||t.get(LEFT)!=0)throw new AssertionError("reset");
        System.out.println("Clock preset, defaults, bounds, scaling and network gaps passed");
    }
    private static void inlineCharge(){
        InlineCharge state=new InlineCharge();
        Object body=new Object(),replacement=new Object();
        for(int i=0;i<3;i++)if(!state.shouldHide(body,1))throw new AssertionError("rebind before draw");
        state.record(body,1,true);
        for(int frame=0;frame<120;frame++){
            if(!state.shouldHide(body,1))
                throw new AssertionError("external bolt exposed at frame "+frame);
        }
        for(int i=0;i<5;i++)if(!state.shouldHide(replacement,1))throw new AssertionError("skipped draw exposed external bolt");
        state.record(replacement,1,true);
        if(!state.shouldHide(replacement,2))throw new AssertionError("new charge type");
        state.record(replacement,2,false);
        if(state.shouldHide(replacement,2)||state.shouldHide(replacement,2))throw new AssertionError("failed draw");
        if(!state.shouldHide(body,2))throw new AssertionError("failure leaked to different drawable");
        state.record(body,2,false);
        if(!state.shouldHide(body,1))throw new AssertionError("failure leaked to different charge type");
        state.record(body,1,false);
        state.record(body,1,true);
        if(!state.shouldHide(body,1))throw new AssertionError("recovery");
        state.record(replacement,2,false);
        state.reset();
        if(!state.shouldHide(replacement,2))throw new AssertionError("reenable");
        System.out.println("Inline charge rebind, cached frames, replacement and fallback passed");
    }
    private static void clockIcons(){
        if(Protocol.badgeOverlap(28,220,220,600,0)||!Protocol.badgeOverlap(28,220,219,600,0)
                ||!Protocol.badgeOverlap(28,220,223,600,4)||Protocol.badgeOverlap(28,220,224,600,4)
                ||Protocol.badgeOverlap(28,220,0,28,4)||Protocol.badgeOverlap(28,220,150,150,4))
            throw new AssertionError("clock badge cloud boundary and restoration");
        for(int i=1;i<=100;i++){
            float alpha=i/100f;
            if(Protocol.badgeAlpha(alpha,alpha)!=255||Protocol.badgeAlpha(0,alpha)!=0
                    ||Protocol.badgeAlpha(alpha*.5f,alpha)!=128||Protocol.badgeAlpha(1,alpha)!=255)
                throw new AssertionError("notification opacity "+i);
        }
        if(Protocol.badgeAlpha(1,0)!=0||Protocol.badgeAlpha(Float.NaN,1)!=0)
            throw new AssertionError("invisible clock or invalid opacity");
        System.out.println("Notification mirror opacity passed");
        if(Protocol.clockEnd(21,0,false,60)!=61||Protocol.clockEnd(21,0,false,0)!=21||
           Protocol.clockEnd(21,14,true,60)!=75||Protocol.clockEnd(21,14,true,0)!=14)
            throw new AssertionError("clock icon spacing and padding restoration");
        String[] slots={"zen","volume","mute","alarm_clock","headset","nfc","bluetooth","location","wifi"};
        int[] bits={1,2,2,8,16,32,64,128,0};
        String[] targets={"location","volume","mute","zen"};
        if(!Protocol.ClockSlot.onClockSide(369,0,1272)||Protocol.ClockSlot.onClockSide(829,0,1272)
                ||Protocol.ClockSlot.onClockSide(0,70,1132)||Protocol.ClockSlot.onClockSide(636,70,1132)
                ||Protocol.ClockSlot.onClockSide(369,0,0))throw new AssertionError("native pin position");
        for(int mask:new int[]{0,2,128,130})for(boolean visible:new boolean[]{false,true})
            for(boolean returning:new boolean[]{false,true})for(boolean rendered:new boolean[]{false,true}){
                boolean replace=Protocol.ClockSlot.replaceLeftLocation(mask,visible,returning,rendered);
                if(replace!=(mask>=128&&(visible||returning)&&rendered))
                    throw new AssertionError("native pin during control center handoff");
            }
        for(Boolean request:new Boolean[]{null,false,true}){
            if(!Protocol.ClockSlot.locationVisible(true,request)
                    ||Protocol.ClockSlot.locationVisible(false,request)
                    ||Protocol.ClockSlot.locationVisible(null,request)!=Boolean.TRUE.equals(request))
                throw new AssertionError("location slot vs stale controller request "+request);
        }
        for(String moved:new String[]{null,"location","volume","mute","zen"}){
            // PLK110 stores a list. Preserve duplicates, ordering and aliases
            // when updateStates runs inside layout.
            List<String> saved=List.of("wifi","mute","wifi");
            List<String> list=new ArrayList<>(saved);
            int outer=Protocol.ClockSlot.exclude(list,moved);
            int inner=Protocol.ClockSlot.exclude(list,moved);
            if(inner!=0||Collections.frequency(list,"mute")!=1
                    ||moved!=null&&!list.contains(moved)
                    ||"mute".equals(moved)&&!list.contains("volume"))
                throw new AssertionError("nested list exclusion "+moved);
            Protocol.ClockSlot.restore(list,moved,inner);
            Protocol.ClockSlot.restore(list,moved,outer);
            if(!list.equals(saved))throw new AssertionError("changed system slot list "+list);
            for(int mask=0;mask<16;mask++){
                Set<String> ignored=new HashSet<>(Set.of("wifi"));
                for(int i=0;i<targets.length;i++)if((mask&(1<<i))!=0)ignored.add(targets[i]);
                Set<String> original=Set.copyOf(ignored);
                int added=Protocol.ClockSlot.exclude(ignored,moved);
                int nested=Protocol.ClockSlot.exclude(ignored,moved);
                Protocol.ClockSlot.restore(ignored,moved,nested);
                for(String slot:slots){
                    boolean omitted=slot.equals(moved)||slot.equals("mute")&&"volume".equals(moved)
                        ||slot.equals("volume")&&"mute".equals(moved);
                    if(Protocol.ClockSlot.matches(moved,slot)!=omitted||
                       ignored.contains(slot)!=(original.contains(slot)||omitted))
                        throw new AssertionError("clock duplicate "+moved+"/"+slot);
                }
                Protocol.ClockSlot.restore(ignored,moved,added);
                if(!original.equals(ignored))throw new AssertionError("lost system exclusions");
            }
        }
        for(int i=0;i<slots.length;i++){
            if(Protocol.ClockSlot.bit(slots[i],false)!=bits[i])throw new AssertionError(slots[i]);
            if(Protocol.ClockSlot.bit(slots[i],true)!=(bits[i]==2?4:bits[i]))throw new AssertionError("vibration "+slots[i]);
        }
        for(int legacy=0;legacy<128;legacy++){
            int migrated=Protocol.ClockSlot.selection(-1,legacy);
            if((migrated&6)!=((legacy&2)==0?0:6)||(migrated&1)!=(legacy&1)||(migrated>>3)!=((legacy&60)>>2))
                throw new AssertionError("legacy clock slots "+legacy);
            for(int saved=0;saved<128;saved++)if(Protocol.ClockSlot.selection(saved,legacy)!=saved)
                throw new AssertionError("new selection overridden "+saved);
        }
        if(Protocol.ClockSlot.choose(2,Protocol.Symbol.NONE,Protocol.Symbol.NONE)!=Protocol.Symbol.BELL||
           Protocol.ClockSlot.choose(4,Protocol.Symbol.NONE,Protocol.Symbol.NONE)!=Protocol.Symbol.VIBRATE)
            throw new AssertionError("sound symbols");
        for(int selected=0;selected<256;selected++)for(int shown=0;shown<256;shown++){
            int chosen=0;
            for(int candidate=128;candidate>0;candidate>>=1){
                if((candidate&shown)!=0&&Protocol.ClockSlot.prefer(selected,chosen,candidate))chosen=candidate;
            }
            if(chosen!=Integer.lowestOneBit(selected&shown))throw new AssertionError("priority "+selected+"/"+shown);
            Protocol.Symbol off=Protocol.Symbol.NONE,heart=Protocol.Symbol.HEART;
            if(Protocol.ClockSlot.choose(chosen,Protocol.Symbol.BED,heart)!=Protocol.Symbol.BED)
                throw new AssertionError("focus priority");
            Protocol.Symbol idle=Protocol.ClockSlot.choose(chosen,off,heart);
            if((idle==heart)!=((selected&shown&127)==0))throw new AssertionError("custom priority");
            if((Protocol.ClockSlot.choose(chosen,off,off)==Protocol.Symbol.ARROW)!=((selected&shown)==128))
                throw new AssertionError("location only when free");
        }
        for(int i=0;i<8;i++){
            Protocol.Activity expected=switch(i){
                case 0->Protocol.Activity.NONE; case 1->Protocol.Activity.NAVIGATION;
                case 2,3->Protocol.Activity.CALL; default->Protocol.Activity.RECORD;
            };
            if(Protocol.Activity.choose((i&4)!=0,(i&2)!=0,(i&1)!=0)!=expected)
                throw new AssertionError("capsule priority "+i);
            String target=expected.target((i&2)!=0?"phone":null,(i&1)!=0?"map":null);
            if(!Objects.equals(target,i==1?"map":i==2||i==3?"phone":null))
                throw new AssertionError("capsule tap target "+i);
        }
        for(float size:new float[]{30,46,53,70,105})for(float rendered:new float[]{32,56,80}){
            if(Protocol.notificationTarget(size,Protocol.NOTIFICATION_DEFAULT)!=size)
                throw new AssertionError("notification default changed");
            for(int percent=70;percent<=130;percent++){
                float target=Protocol.notificationTarget(size,percent);
                float scale=Protocol.notificationScale(rendered,target,88);
                if(Math.abs(scale*rendered-Math.min(size*percent/100f,88))>.01f)
                    throw new AssertionError("notification size "+percent+"%");
            }
        }
        for(int invalid:new int[]{-1,0,69,131,Integer.MAX_VALUE})
            if(Protocol.notificationTarget(52,invalid)!=52)throw new AssertionError("invalid notification percent");
        if(Protocol.notificationScale(0,52,56)!=1)throw new AssertionError("empty notification");
        for(boolean notice:new boolean[]{true,false}){
            if(!Protocol.Activity.recorder(2,notice)||!Protocol.Activity.recorder(1,notice)
                    ||Protocol.Activity.recorder(3,notice)||Protocol.Activity.recorder(-1,notice)!=notice)
                throw new AssertionError("ColorOS recorder start, pause, stop or fallback");
        }
        System.out.println("65536 one-icon selections, sound migration, focus, location, recorder, capsules and notification size passed");
    }
    private static void moduleDiagnostics()throws Exception{
        ModuleLog log=new ModuleLog();
        log.record(1,"网络","cell");
        log.record(2,"电池","charging");
        log.record(3,"网络","cell");
        log.record(4,"网络","wifi");
        String report=log.snapshot();
        if(report.indexOf("cell")!=report.lastIndexOf("cell")||report.indexOf("cell")<0
                ||report.indexOf("wifi")<report.indexOf("charging"))throw new AssertionError("event sequence");
        Exception cause=new IllegalStateException("PRIVATE_TOKEN");
        Exception outer=new IOException("PRIVATE_URL",cause);
        outer.addSuppressed(new SecurityException("PRIVATE_NOTIFICATION"));
        cause.initCause(outer);
        for(int i=0;i<100;i++)log.failure(10+i,"test",outer);
        report=log.snapshot();
        if(report.contains("PRIVATE")||!report.contains("Caused by: java.lang.IllegalStateException")
            ||!report.contains("Suppressed: java.lang.SecurityException")||!report.contains("循环引用")
            ||!report.contains("×100")||!report.contains("Check.moduleDiagnostics"))throw new AssertionError(report);
        StackTraceElement[] frames=new StackTraceElement[1200];
        Arrays.fill(frames,new StackTraceElement("Demo","method","Demo.java",12));
        Exception big=new Exception("PRIVATE");
        big.setStackTrace(frames);
        if(!ModuleLog.trace(big).contains("已截断")||ModuleLog.trace(big).length()>ModuleLog.TRACE)
            throw new AssertionError("stack limit");
        for(int i=0;i<20;i++)log.failure(i,"stage"+i,big);
        Thread[] writers=new Thread[4];
        for(int n=0;n<writers.length;n++){
            int index=n;
            writers[n]=new Thread(()->{
                for(int i=0;i<400;i++)log.record(i,"worker"+index,i+"x".repeat(400));
            });
            writers[n].start();
        }
        for(Thread t:writers)t.join();
        report=log.snapshot();
        if(report.lines().filter(s->s.contains("worker")).count()!=ModuleLog.EVENTS
            ||!report.contains("stage19")||report.contains("stage0 ·")||!report.contains("堆栈已省略")
            ||report.length()+30000>Protocol.MODULE_LIMIT)throw new AssertionError("diagnostic budgets "+report.length());
        log.reset();
        if(log.snapshot().contains("stage")||log.snapshot().contains("worker"))throw new AssertionError("clear");
        System.out.println("Module logs: ordering, concurrency, privacy, stacks, cause cycles, limits and clearing passed");
    }
    private static void displayHistory(){
        DisplayHistory.clear();
        Object host=new Object();
        var pre=new DisplayHistory.Track("堆叠预绘制",host);
        var draw=new DisplayHistory.Track("堆叠绘制",host);
        DisplayHistory.location.add("时钟后=静音 左定位=测试");
        DisplayHistory.network.add("Wi-Fi=false 移动数据=true");
        pre.record("就绪","5G",58,0,58);
        draw.record("已提交","5G",55,49,58);
        for(int i=0;i<5000;i++){
            if(pre.record("就绪","5G",58+i%2,0,58)||draw.record("已提交","5G",55,49,58))
                throw new AssertionError("frame spam");
        }
        var format=new java.text.SimpleDateFormat("HH:mm:ss.SSS",Locale.ROOT);
        var latest=new StringBuilder();
        pre.appendLatest(latest,format);
        if(!latest.toString().contains("可用=59 预留=58 连续=5001"))throw new AssertionError(latest);
        if(pre.record("内容隐藏","5G",58,0,58))draw.reset();
        if(pre.record("就绪","5G",58,0,58))draw.reset();
        draw.appendLatest(latest,format);
        if(!latest.toString().contains("之后尚无绘制记录"))throw new AssertionError(latest);
        if(!draw.record("已提交","5G",55,49,58))throw new AssertionError("missed resume");
        latest.setLength(0);
        draw.appendLatest(latest,format);
        if(latest.toString().contains("尚无")||!latest.toString().endsWith("连续=1"))throw new AssertionError(latest);
        draw.record("宽度不足","5G",36,49,58);
        draw.record("已提交","5G",55,49,58);
        draw.record("已提交","4G",55,49,58);
        String report=DisplayHistory.report();
        if(!report.contains("大号制式 · 8 条")||!report.contains("宽度不足 可用=36 需要=49")||
            report.lastIndexOf("5G 已提交")<report.indexOf("宽度不足")||!report.contains("4G 已提交"))
            throw new AssertionError(report);
        for(int i=0;i<100;i++)DisplayHistory.labels.add("row"+i+" "+"x".repeat(300));
        report=DisplayHistory.report();
        if(!report.contains("时钟后=静音")||!report.contains("移动数据=true")||!report.contains("大号制式 · 64 条，已覆盖 44 条")
            ||!report.contains("row99 ")||!report.contains("row36 ")||report.contains("row35 "))throw new AssertionError("independent histories");
        for(int i=0;i<25;i++){
            DisplayHistory.location.add("L".repeat(520));
            DisplayHistory.network.add("N".repeat(120));
        }
        report=DisplayHistory.report();
        if(report.length()>=Protocol.DISPLAY_LIMIT||!report.contains("row99 "))throw new AssertionError("display budget");
        DisplayHistory.clear();
        latest.setLength(0);
        draw.appendLatest(latest,format);
        if(!latest.toString().endsWith("暂无记录"))throw new AssertionError(latest);
        if(DisplayHistory.report().contains("row99 ")||!draw.record("已提交","4G",55,49,58))
            throw new AssertionError("clear did not reset state");
        DisplayHistory.clear();
        System.out.println("Display transitions, resume, deduplication, separate history limits and clear passed");
    }
    private static void clockHistory(){
        ClockHistory h=new ClockHistory();
        h.add(10,ClockHistory.Source.MODEL,"INVISIBLE");
        h.add(20,ClockHistory.Source.VIEW,"hidden");
        h.add(30,ClockHistory.Source.MODEL,"INVISIBLE");
        h.add(40,ClockHistory.Source.VIEW,"restored");
        String events=h.report(50);
        if(!events.contains("-40ms MODEL INVISIBLE")||events.contains("-20ms")||
            events.indexOf("hidden")<0||events.indexOf("hidden")>=events.indexOf("restored"))
            throw new AssertionError(events);
        for(int i=0;i<ClockHistory.LIMIT;i++)h.add(60+i,ClockHistory.Source.AREA,i+"x".repeat(500));
        events=h.report(500);
        if(!events.contains("已淘汰 3")||!events.contains("上次 MODEL")||!events.contains("上次 VIEW")
            ||events.contains("x".repeat(221))||events.length()+8000>Protocol.CLOCK_LIMIT)throw new AssertionError("history bound");
        ClockHistory simultaneous=new ClockHistory();
        simultaneous.add(10,ClockHistory.Source.MODEL,"decision");
        for(int i=0;i<ClockHistory.LIMIT;i++)simultaneous.add(10,ClockHistory.Source.AREA,"area"+i);
        if(!simultaneous.report(20).contains("上次 MODEL"))throw new AssertionError("same timestamp eviction");
        String limit=Protocol.bounded("a".repeat(13)+"😀"+"x".repeat(100),20);
        if(limit.length()>20||!limit.endsWith("（已截断）")||limit.contains("\ud83d")||
            !Protocol.bounded("ok",20).equals("ok"))throw new AssertionError("diagnostic truncation");
        System.out.println("Clock history ordering, deduplication, eviction and response limits passed");
    }
    private static void protection(){
        long now=100_000;
        for(int mask=0;mask<8;mask++){
            Protection.Exits recent=new Protection.Exits(now,60_000,0,0);
            for(int i=0;i<3;i++){
                if(recent.add(50-i,now-2000-i*9000,(mask&(1<<i))!=0)!=(i==2&&mask==7))
                    throw new AssertionError("only three consecutive faults in 20s");
            }
        }
        for(long oldest:new long[]{now-20_001,now+1}){
            Protection.Exits exits=new Protection.Exits(now,60_000,0,0);
            if(exits.add(3,now-1,true)||exits.add(2,now-2,true)||exits.add(1,oldest,true))
                throw new AssertionError("stale or invalid exit");
        }
        Protection.Exits previousBoot=new Protection.Exits(now,3000,0,0);
        if(previousBoot.add(3,now-1,true)||previousBoot.add(2,now-2,true)||previousBoot.add(1,now-3001,true))
            throw new AssertionError("previous boot");
        Protection.Exits manual=new Protection.Exits(now,60_000,25,56_000);
        if(manual.add(26,now-1000,true)||manual.add(25,now-3000,true)||manual.add(24,now-4000,true))
            throw new AssertionError("explicit restart must break streak");
        Protection.Exits repeated=new Protection.Exits(now,60_000,0,0);
        for(int i=0;i<10;i++)if(repeated.add(100-i,now-i*1000,false))
            throw new AssertionError("rapid manual restarts");
        Protection.Exits duplicate=new Protection.Exits(now,60_000,0,0);
        for(int i=0;i<3;i++)if(duplicate.add(12,now-1000,true))
            throw new AssertionError("same exit repeated");
        for(int age:new int[]{10_001,15_000,20_000}){
            Protection.Exits marked=new Protection.Exits(now,60_000,25,60_000-age);
            if(marked.add(27,now-1000,true)||marked.add(26,now-4000,true)||marked.add(25,now-age,true))
                throw new AssertionError("manual restart inside crash window "+age);
        }
        Protection.Exits expired=new Protection.Exits(now,60_000,25,39_999);
        if(expired.add(26,now-1000,true)||expired.add(25,now-3000,true)||!expired.add(24,now-4000,true))
            throw new AssertionError("restart marker must expire");
        Protection.Failures errors=new Protection.Failures();
        if(errors.repeated("draw","A",0)||errors.repeated("draw","B",1)||errors.repeated("measure","A",2)
                ||errors.repeated("draw","A",1000)||errors.repeated("draw","A",5001)
                ||!errors.repeated("draw","A",6000))throw new AssertionError("failure site, type and rolling window");
        for(int step:new int[]{7,16,33}){
            Protection.Layout layout=new Protection.Layout();
            for(int t=0;t<2000;t+=step){
                boolean expected=t>=1500&&t/step>=47;
                if(layout.looping(t)!=expected)throw new AssertionError("layout loop "+step+" "+t);
            }
            if(layout.looping(2200))throw new AssertionError("idle resets layout loop");
        }
        Protection.Layout changing=new Protection.Layout();
        for(int i=0;i<400;i++){
            if(i%40==0)Protection.Layout.settingsChanged();
            if(changing.looping(i*20)||changing.looping(i*20))throw new AssertionError("user edits or duplicate frame");
        }
        List<String> alerts=new ArrayList<>();
        Protection.alert=alerts::add;
        Protection.Feature.LOCATION.pause("持续重复调整布局");
        Protection.Feature.LOCATION.pause("重复通知");
        if(alerts.size()!=1||!Protection.notice().contains("左侧定位适配")||!Protection.notice().contains("持续重复调整布局")
                ||Protection.Feature.CLOCK.paused()||Protection.Feature.BATTERY.paused())
            throw new AssertionError("feature isolation or notice");
        Protection.Feature.ICONS.pause("图标容器布局");
        if(alerts.size()!=2||!alerts.get(1).contains("图标大小与间距")||!alerts.get(1).contains("左侧定位适配"))
            throw new AssertionError("multiple paused features");
        Protection.alert=null;
        System.out.println("Startup fault streaks, manual restarts, isolated failures, notices and layout loop limits passed");
    }
    private static Map<String,byte[]> archive(String history,List<String> apks,
            DiagnosticArchive.Attachment extra,String expected)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        String status=DiagnosticArchive.export(out,"报告",history,apks,extra);
        if(!status.contains(expected))throw new AssertionError(status);
        Map<String,byte[]> files=new HashMap<>();
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))){
            for(ZipEntry e;(e=zip.getNextEntry())!=null;)
                if(files.put(e.getName(),zip.readAllBytes())!=null)throw new AssertionError("duplicate ZIP entry");
        }
        if(!Arrays.equals(files.get("report.txt"),"报告".getBytes(java.nio.charset.StandardCharsets.UTF_8))
            ||!files.containsKey("startup.txt")||!files.containsKey("lsposed.txt"))
            throw new AssertionError("missing report or logs");
        return files;
    }
    private static void diagnosticArchive()throws Exception{
        String entry="SystemUI entry 5.0.35 / API 36";
        String history="";
        for(int i=1;i<=7;i++)history=new StartupLog(i,i,entry,true,0,"",false).merge(history);
        if(history.lines().count()!=5||!history.startsWith("7\t")||history.contains("\n2\t"))
            throw new AssertionError("startup retention");
        StartupLog finished=new StartupLog(7,7,entry,true,12,"Ready · 跳过 测试",true);
        history=finished.merge(history);
        if(!finished.equals(StartupLog.parse(finished.encode()))||
            !history.equals(new StartupLog(7,7,entry,true,0,"",false).merge(history))||
            StartupLog.parse(finished.encode()+"\nother")!=null||StartupLog.parse("a".repeat(4096))!=null)
            throw new AssertionError("invalid or reordered events");
        var logs=archive(history,List.of(),null,"已导出诊断包");
        if(logs.size()!=3||!new String(logs.get("lsposed.txt"),java.nio.charset.StandardCharsets.UTF_8).contains("Ready · 跳过 测试")
            ||!new String(logs.get("startup.txt"),java.nio.charset.StandardCharsets.UTF_8).contains("未收到完成记录"))
            throw new AssertionError("diagnostic ZIP");
        String unsent=new StartupLog(8,8,entry,false,10,"初始化异常",false).merge("");
        if(StartupLog.render(unsent,true).contains("初始化异常")||!StartupLog.render(unsent,false).contains("初始化异常")
            ||!StartupLog.render("",true).contains("暂无启动记录"))throw new AssertionError("missing framework logs");
        byte[] raw="raw log".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        File fixture=File.createTempFile("diagnostics-test-",".apk");
        fixture.deleteOnExit();
        byte[] apk={10,20,30};
        java.nio.file.Files.write(fixture.toPath(),apk);
        var full=archive("",List.of(fixture.getPath(),fixture.getPath()),()->new ByteArrayInputStream(raw),"已附原始日志");
        if(full.size()!=6||!Arrays.equals(apk,full.get("SystemUI.apk"))||!Arrays.equals(apk,full.get("SystemUI-split-1.apk"))
            ||!Arrays.equals(raw,full.get("lsposed-original.log")))throw new AssertionError("full ZIP");
        byte[] packed={80,75,3,4,1,2};
        if(!Arrays.equals(packed,archive("",List.of(),()->new ByteArrayInputStream(packed),"已附原始日志").get("lsposed-original.zip")))
            throw new AssertionError("nested log ZIP");
        var limit=archive("",List.of(),()->new ByteArrayInputStream(new byte[DiagnosticArchive.MAX_ATTACHMENT]),"已附原始日志");
        if(limit.get("lsposed-original.log").length!=DiagnosticArchive.MAX_ATTACHMENT)throw new AssertionError("size limit");
        for(DiagnosticArchive.Attachment bad:List.<DiagnosticArchive.Attachment>of(
            ()->{throw new SecurityException();},InputStream::nullInputStream,
            ()->new InputStream(){public int read()throws IOException{throw new IOException();}},
            ()->new ByteArrayInputStream(new byte[DiagnosticArchive.MAX_ATTACHMENT+1]))){
            if(archive(history,List.of(),bad,"已跳过").size()!=3)throw new AssertionError("partial log attached");
        }
        System.out.println("Startup retention, log mirrors, both ZIP formats and attachment fallback passed");
    }
    private static ReturnPolicy.Launch open(ReturnPolicy.Task from,ReturnPolicy.Task to,String source,long time){
        return new ReturnPolicy.Launch(from.id(),from.pkg(),to,from.pkg(),source,true,false,false,false,time);
    }
    private static void returnRaces(){
        var a=new ReturnPolicy.Task(1,"chat","微信");
        var b=new ReturnPolicy.Task(2,"web","浏览器");
        var c=new ReturnPolicy.Task(3,"shop","淘宝");
        var home=new ReturnPolicy.Task(4,"com.android.launcher","桌面");
        var live=Map.of(1,a.pkg(),2,b.pkg(),3,c.pkg());
        var errors=new ArrayList<String>();
        var rule=new ReturnPolicy();
        rule.observe(a,live,0);
        rule.enter(open(a,b,"",10));
        rule.observe(b,live,40);
        rule.enter(open(b,c,"",1030));
        rule.dismiss(); // The old timer fires before the 48 ms task query.
        rule.observe(c,live,1078);
        rule.observe(c,live,1250);
        if(rule.previous()!=b)errors.add("expiry lost next hop");

        rule.clear();
        rule.observe(a,live,1300);
        rule.enter(open(a,b,"",1320));
        rule.observe(b,live,1360);
        rule.enter(open(b,c,"launcherRecentSwitch",1400));
        rule.enter(open(c,b,"launcherRecentTask",1430));
        rule.observe(b,live,1448);
        if(rule.previous()!=null)errors.add("quick recents round trip kept old prompt");

        rule.clear();
        rule.enter(open(home,a,"launcherWorkspace",1500));
        rule.enter(open(a,b,"",1530));
        rule.observe(b,live,1548);
        if(rule.previous()!=a)errors.add("two confirmed enters before first sample");

        rule.clear();
        rule.observe(a,live,1600);
        rule.enter(open(a,b,"",1610));
        rule.observe(b,live,1658);
        rule.enter(open(b,c,"",1670));
        rule.observe(c,live,1718);
        rule.beginReturn(1800);
        rule.enter(open(c,b,"",1810));
        rule.enter(open(b,a,"launcherRecentSwitch",1820));
        rule.enter(open(a,b,"launcherRecentTask",1830));
        rule.observe(b,live,1848);
        if(rule.previous()!=null)errors.add("interrupted return confirmed the wrong transition");

        rule.clear();
        rule.observe(a,live,2000);
        rule.enter(open(a,b,"",2020));
        rule.observe(b,live,2068);
        rule.observe(c,live,2100); // Two task samples, neither has a launch callback.
        rule.observe(b,live,2150);
        if(rule.previous()!=null)errors.add("unclassified round trip revived old prompt");
        if(!errors.isEmpty())throw new AssertionError(errors);
    }
    private static void returnContinuity(){
        var a=new ReturnPolicy.Task(1,"chat","聊天");
        var b=new ReturnPolicy.Task(2,"web","浏览器");
        var login=new ReturnPolicy.Task(3,"auth","登录");
        var main=new ReturnPolicy.Task(4,"auth","登录");
        var live=Map.of(1,a.pkg(),2,b.pkg(),3,login.pkg(),4,main.pkg());
        var after=Map.of(1,a.pkg(),2,b.pkg(),4,main.pkg());
        var root=new ReturnPolicy.Page(10,1,false,false,false);
        var form=new ReturnPolicy.Page(20,2,false,false,false);
        var pages=Map.of(1,root,2,root,3,form,4,root);
        var errors=new ArrayList<String>();
        for(int mode=0;mode<4;mode++){
            var rule=new ReturnPolicy();
            rule.observe(a,live,pages,0);
            rule.enter(open(a,b,"",10));
            rule.observe(b,live,pages,60);
            rule.enter(open(b,login,"",100));
            rule.observe(login,live,pages,150);
            if(rule.previous()!=b)throw new AssertionError("Expected login prompt");
            // The login activity finishes. The old main activity may still carry its original
            // launcher source, or the app may finish its temporary task and reveal a sibling.
            var next=mode==0?login:main;
            var running=mode==0?live:after;
            var home=mode==0?Map.of(1,root,2,root,3,root,4,root):Map.of(1,root,2,root,4,root);
            if(mode!=2)rule.enter(new ReturnPolicy.Launch(login.id(),login.pkg(),next,next.pkg(),
                mode==3?"":"launcherWorkspace",false,false,false,true,2400));
            rule.observe(next,running,home,2450);
            rule.observe(next,running,home,2700);
            if(rule.previous()!=b||!ReturnPolicy.valid(rule.current(),b,next,running)){
                errors.add("login handoff "+mode);
                continue;
            }
            rule.beginReturn(2800);
            rule.enter(new ReturnPolicy.Launch(next.id(),next.pkg(),b,b.pkg(),"launcherWorkspace",
                false,false,false,true,2820));
            rule.observe(b,running,home,2850);
            if(rule.previous()!=a)errors.add("launcher metadata on restore "+mode);
        }
        // Back from a third app need not generate any fresh launch signal.
        for(int mode=0;mode<5;mode++){
            var rule=new ReturnPolicy();
            rule.observe(a,live,pages,0);
            rule.enter(open(a,b,"",10));
            rule.observe(b,live,pages,60);
            rule.enter(open(b,login,"",100));
            rule.observe(login,live,pages,150);
            if(mode==1)rule.enter(new ReturnPolicy.Launch(3,login.pkg(),b,b.pkg(),"",false,false,false,false,200));
            if(mode==2)rule.recents(190);
            if(mode==3)rule.enter(open(login,b,"launcherRecentTask",200));
            if(mode==4)rule.enter(open(login,b,"launcherWorkspace",200));
            rule.observe(b,after,pages,250);
            rule.observe(b,after,pages,450);
            if(rule.previous()!=(mode<2?a:null))errors.add("system Back or manual switch "+mode);
        }
        // Two task changes can fit into the wait for an independent app-enter callback.
        for(int callback=0;callback<4;callback++){
            var rule=new ReturnPolicy();
            rule.observe(a,live,pages,0);
            rule.opened(b.id(),10);
            rule.observe(b,live,pages,58);
            if((callback&1)!=0)rule.enter(open(a,b,"",65));
            rule.opened(login.id(),75);
            if((callback&2)!=0)rule.enter(open(b,login,"",80));
            rule.observe(login,live,pages,125);
            rule.observe(login,live,pages,320);
            if(rule.previous()!=b){errors.add("fast second hop "+callback);continue;}
            rule.beginReturn(400);
            rule.enter(new ReturnPolicy.Launch(3,login.pkg(),b,b.pkg(),"launcherRecentTask",
                false,false,false,true,405));
            rule.observe(b,live,pages,460);
            if(rule.previous()!=a)errors.add("fast first hop "+callback);
        }
        var warm=new ReturnPolicy();
        warm.observe(a,live,pages,0);
        warm.enter(open(a,b,"",10));
        warm.observe(b,live,pages,50);
        warm.enter(new ReturnPolicy.Launch(2,b.pkg(),login,b.pkg(),"launcherWorkspace",
            false,true,false,false,90));
        warm.observe(login,live,pages,150);
        if(warm.previous()!=b||warm.depth()!=2)errors.add("new link reused a workspace task");
        warm.beginReturn(200);
        warm.recents(210);
        warm.observe(b,live,pages,250);
        if(warm.previous()!=null)errors.add("actual recents interrupted restore");
        if(!errors.isEmpty())throw new AssertionError(errors);
        System.out.println("Login handoff, system Back, explicit switches and rapid multi-hop returns passed");
    }
    private static void returnFloating(){
        var a=new ReturnPolicy.Task(1,"one","聊天");
        var b=new ReturnPolicy.Task(2,"two","浏览器");
        var c=new ReturnPolicy.Task(3,"three","小窗");
        var live=Map.of(1,a.pkg(),2,b.pkg(),3,c.pkg());
        var root=new ReturnPolicy.Page(10,1,false,false,false);
        var initial=Map.of(1,root,2,root);
        var popup=Map.of(1,root,2,root,3,new ReturnPolicy.Page(30,2,true,false,false));
        if(!ReturnPolicy.floatingMode(100,false)||!ReturnPolicy.floatingMode(5,false)
                ||!ReturnPolicy.floatingMode(2,false)||!ReturnPolicy.floatingMode(1,true)
                ||ReturnPolicy.floatingMode(1,false)||!ReturnPolicy.sidebar("com.coloros.smartsidebar","")
                ||!ReturnPolicy.sidebar(null,"smartSideBar")||ReturnPolicy.sidebar("com.oplus.metis",""))
            throw new AssertionError("Window mode, caption or sidebar routing");
        for(int mode=0;mode<3;mode++)for(boolean chain:new boolean[]{true,false}){
            var rule=new ReturnPolicy();
            if(chain){
                rule.observe(a,live,initial,0);
                rule.enter(open(a,b,"",10));
            }
            rule.observe(b,live,initial,60);
            if(mode==0)rule.windowed(c.id(),80);
            rule.clicked(c.pkg(),85,true);
            rule.created(c.id(),90);
            rule.opened(c.id(),95);
            if(mode!=2)rule.enter(open(b,c,"",100));
            if(mode==2)rule.observe(c,live,popup,140); // Awaiting the independent window callback.
            if(mode!=0)rule.windowed(c.id(),150);
            rule.observe(c,live,popup,200); // TaskInfo still reports fullscreen.
            rule.observe(c,live,popup,400);
            rule.observe(c,live,popup,3000);
            rule.observe(c,live,popup,3200);
            if(rule.current()!=b)throw new AssertionError("Window veto expired while still on top");
            rule.enter(open(c,b,"",3410));
            rule.observe(b,live,initial,3460);
            if(rule.current()!=b||rule.previous()!=(chain?a:null)||rule.depth()!=(chain?1:0))
                throw new AssertionError("Small window changed the underlying path "+mode);
            rule.enter(open(b,c,"",3600));
            rule.observe(c,live,popup,3650);
            if(rule.previous()!=b)throw new AssertionError("Small window blocked a later fullscreen launch");
        }
        System.out.println("Floating window veto before and after task, transition and notification signals passed");
    }
    private static void returnDepthAndReuse(){
        var rule=new ReturnPolicy();
        var live=new HashMap<Integer,String>();
        var apps=new ReturnPolicy.Task[11];
        for(int i=0;i<apps.length;i++){
            apps[i]=new ReturnPolicy.Task(i,"app."+i,"App "+i);
            live.put(i,apps[i].pkg());
        }
        rule.observe(apps[0],live,0);
        for(int i=1;i<apps.length;i++){
            rule.enter(open(apps[i-1],apps[i],"",100*i));
            rule.observe(apps[i],live,100*i+50);
        }
        for(int i=9;i>=2;i--){
            if(rule.previous()!=apps[i])throw new AssertionError("Return depth at "+i);
            long time=3000-100*i;
            rule.beginReturn(time);
            rule.observe(apps[i],live,time+20);
            // A delayed enter callback for the confirmed restore must not create a reverse link.
            rule.enter(open(apps[i+1],apps[i],"",time+25));
            rule.observe(apps[i],live,time+50);
        }
        if(rule.previous()!=null)throw new AssertionError("Exceeded 8 hops");

        var deliveries=new ReturnPolicy.Deliveries();
        int step=0;
        for(int id:new int[]{0,8,0,9}){
            long time=4000+100*step++;
            boolean entered=deliveries.accept(id);
            boolean expected=step!=3;
            if(entered!=expected)throw new AssertionError("Repeated delivery was not suppressed");
            rule.enter(new ReturnPolicy.Launch(2,apps[2].pkg(),apps[3],apps[2].pkg(),"",false,
                entered,false,false,time));
            rule.observe(apps[3],live,time+20);
            if((rule.previous()!=null)!=entered)throw new AssertionError("Replayed warm link");
            rule.enter(open(apps[3],apps[2],"launcherRecentSwitch",time+40));
            rule.observe(apps[2],live,time+90);
        }
        if(deliveries.accept(8)||!deliveries.accept(10))throw new AssertionError("Delivery identity");
        deliveries.reset();
        if(!deliveries.accept(8))throw new AssertionError("Delivery reset");
        var wrong=new ReturnPolicy.Launch(2,apps[2].pkg(),apps[3],"other","",false,true,false,false,4400);
        if(wrong.scene(apps[2],false)!=ReturnPolicy.Scene.NONE)throw new AssertionError("Wrong referrer");
        rule.clicked(apps[3].pkg(),4395,true);
        rule.enter(new ReturnPolicy.Launch(2,apps[2].pkg(),apps[3],null,"",false,false,false,false,6400));
        rule.observe(apps[3],live,6420);
        if(rule.previous()!=null)throw new AssertionError("Expired notification click");
        rule.enter(open(apps[3],apps[4],"",6500));
        rule.observe(apps[4],live,6510);
        rule.enter(open(apps[4],apps[5],"",6520));
        rule.observe(apps[5],live,6530);
        rule.configure(apps[3].pkg(),"",true,true);
        if(rule.previous()!=apps[4])throw new AssertionError("Live block removed newer hops");
        rule.beginReturn(6540);
        rule.observe(apps[4],live,6580);
        if(rule.previous()!=null)throw new AssertionError("Blocked older hop resurfaced");
    }
    private static void returnNotification(){
        var source=new ReturnPolicy.Task(8756,"source","原应用");
        var qq=new ReturnPolicy.Task(9013,"com.tencent.mobileqq","QQ");
        var live=Map.of(source.id(),source.pkg(),qq.id(),qq.pkg());
        var page=new ReturnPolicy.Page(101,1,false,false,false);
        var pages=Map.of(source.id(),page,qq.id(),page);
        String key="0|com.tencent.mobileqq|42|example|10123";
        String target=ReturnPolicy.notificationPackage(key,0);
        if(!qq.pkg().equals(target)||ReturnPolicy.notificationPackage(key,10)!=null
                ||ReturnPolicy.notificationPackage("0||42",0)!=null
                ||ReturnPolicy.notificationPackage(null,0)!=null
                ||ReturnPolicy.notificationPackage("0|bad",0)!=null)
            throw new AssertionError("Notification key or user");
        // Existing QQ task, MAIN with no additional activity. The notification click
        // was reported 4-9 ms after the task moved to front on the device.
        for(int offset:new int[]{9,4,-30,90}){
            var rule=new ReturnPolicy();
            rule.observe(source,live,pages,0);
            if(offset<0)rule.clicked(target,100+offset,false);
            rule.enter(new ReturnPolicy.Launch(source.id(),source.pkg(),qq,qq.pkg(),"",false,false,false,false,100));
            if(offset>48)rule.observe(qq,live,pages,148);
            if(offset>=0)rule.clicked(target,100+offset,true);
            rule.observe(qq,live,pages,198);
            rule.observe(qq,live,pages,400);
            if(rule.previous()!=source)throw new AssertionError("Reused QQ notification task, offset "+offset);
            rule.beginReturn(450);
            rule.observe(source,live,pages,510);
            if(rule.previous()!=null)throw new AssertionError("Notification reversed");
        }
        // NotificationClickNotifier also reports banners that never visited the row handler.
        for(int mode=0;mode<7;mode++){
            var rule=new ReturnPolicy();
            rule.configure("","",true,mode!=1);
            rule.observe(source,live,pages,0);
            if(mode==0)rule.recents(10);
            rule.clicked(mode==2?"other":target,100,true);
            if(mode==3)rule.recents(110);
            if(mode==4)rule.clear();
            if(mode==5)rule.enter(open(source,qq,"launcherRecentSwitch",120));
            if(mode<2)rule.enter(new ReturnPolicy.Launch(source.id(),source.pkg(),qq,"old",
                "launcherWorkspace",false,false,false,true,95));
            rule.observe(qq,live,pages,148);
            rule.observe(qq,live,pages,350);
            if((rule.previous()==source)!=(mode==0||mode==6))
                throw new AssertionError("Notification fallback or veto, case "+mode);
            if(mode==6){
                rule.configure("","",true,false);
                if(rule.previous()!=null)throw new AssertionError("Notification opt-out was ignored");
            }
        }
        // ColorOS can identify the notification even when the exit activity has gone away.
        for(String kind:List.of("localnotification","opushnotification")){
            for(boolean enabled:new boolean[]{true,false})for(boolean fresh:new boolean[]{true,false}){
                var rule=new ReturnPolicy();
                rule.configure("","",true,enabled);
                rule.observe(source,live,fresh?Map.of(source.id(),page):pages,0);
                if(fresh)rule.created(qq.id(),85);
                rule.enter(new ReturnPolicy.Launch(-1,null,qq,qq.pkg(),kind,fresh,false,false,false,100));
                rule.observe(qq,live,pages,150);
                rule.observe(qq,live,pages,350);
                if(rule.previous()!=(enabled?source:null))
                    throw new AssertionError("Missing exit for "+kind+", fresh="+fresh+", enabled="+enabled);
            }
        }
        // The row click precedes a VIEW launch. Confirmation arrives after the first sample.
        for(boolean resolver:new boolean[]{false,true}){
            var rule=new ReturnPolicy();
            rule.configure("","",true,false);
            rule.observe(source,live,pages,0);
            rule.clicked(target,70,false);
            rule.enter(new ReturnPolicy.Launch(resolver?99:source.id(),resolver?"android":source.pkg(),
                qq,qq.pkg(),"",true,true,false,false,100));
            rule.observe(qq,live,pages,150);
            if(rule.previous()!=null)throw new AssertionError("VIEW bypassed notification opt-out");
            rule.clicked(target,180,true);
            rule.observe(qq,live,pages,350);
            if(rule.previous()!=null)throw new AssertionError("Delayed confirmation revived disabled prompt");
        }
        System.out.println("Previous task notification banner, shade, delayed click, reuse and opt-out passed");
    }
    private static void returnCloudLink(){
        // QQBrowserActivity -> Metis -> AppLinkActivity (VIEW, 0x10800000) ->
        // MainActivity -> FeedDetailActivityV8. The entry may finish within 28 ms.
        var qq=new ReturnPolicy.Task(9013,"com.tencent.mobileqq","QQ");
        var other=new ReturnPolicy.Task(8983,"com.coolapk.market","酷安");
        var post=new ReturnPolicy.Task(9068,other.pkg(),"酷安");
        var live=Map.of(qq.id(),qq.pkg(),other.id(),other.pkg(),post.id(),post.pkg());
        var before=Map.of(qq.id(),new ReturnPolicy.Page(101,2,false,false,false),
            other.id(),new ReturnPolicy.Page(102,2,false,false,false));
        var pages=new HashMap<>(before);
        pages.put(post.id(),new ReturnPolicy.Page(103,2,true,false,false));
        for(int i=0;i<5;i++){
            var rule=new ReturnPolicy();
            rule.configure("","",true,false);
            rule.observe(qq,Map.of(qq.id(),qq.pkg(),other.id(),other.pkg()),before,0);
            if(i==0)rule.enter(new ReturnPolicy.Launch(qq.id(),qq.pkg(),post,"com.oplus.metis","",true,true,false,false,14));
            if(i==1)rule.enter(new ReturnPolicy.Launch(-1,null,post,"com.oplus.metis","localnotification",true,true,false,false,14));
            if(i==2)rule.enter(new ReturnPolicy.Launch(qq.id(),qq.pkg(),post,post.pkg(),"",true,false,false,false,45));
            if(i==3)rule.created(post.id(),5);
            rule.observe(post,live,pages,48);
            rule.observe(post,live,pages,245);
            if(rule.previous()!=qq||!ReturnPolicy.valid(post,qq,post,live))
                throw new AssertionError("QQ via Fluid Cloud, case "+i);
            rule.beginReturn(300);
            rule.observe(qq,live,pages,350);
            if(rule.previous()!=null)throw new AssertionError("Returned to wrong Coolapk task");
            var reopened=new HashMap<>(pages);
            reopened.put(post.id(),new ReturnPolicy.Page(103,4,true,false,false));
            rule.observe(post,live,reopened,450);
            rule.observe(post,live,reopened,650);
            if(rule.previous()!=qq)throw new AssertionError("Same Coolapk task, second link");
            rule.beginReturn(700);
            rule.observe(qq,live,reopened,750);
            rule.enter(new ReturnPolicy.Launch(qq.id(),qq.pkg(),post,"com.oplus.metis","",false,false,false,false,800));
            rule.observe(post,live,reopened,848);
            rule.observe(post,live,reopened,1050);
            if(rule.previous()!=null)throw new AssertionError("Stale Metis caller on plain switch");
        }
        System.out.println("Previous task QQ -> Fluid Cloud -> Coolapk, first and repeated links passed");
    }
    private static void returnLinkFallback(){
        var rule=new ReturnPolicy();
        var a=new ReturnPolicy.Task(1,"one","聊天");
        var b=new ReturnPolicy.Task(2,"two","浏览器");
        var c=new ReturnPolicy.Task(3,"three","购物");
        var all=Map.of(1,a.pkg(),2,b.pkg(),3,c.pkg());
        var home=new ReturnPolicy.Page(100,1,false,false,false);
        var web=new ReturnPolicy.Page(101,2,false,false,false);
        var entry=new ReturnPolicy.Page(102,3,true,false,false);
        var initial=Map.of(1,home,2,web,3,home);
        var after=Map.of(1,home,2,entry,3,home);
        // VIEW entry creates the real page and finishes before the first 48 ms sample.
        // Oplus may omit the event entirely or report the target app as its own caller.
        for(int i=0;i<3;i++){
            rule.clear();
            rule.observe(a,all,initial,0);
            if(i==1)rule.enter(new ReturnPolicy.Launch(1,a.pkg(),b,b.pkg(),"",true,false,false,false,25));
            if(i==2)rule.enter(new ReturnPolicy.Launch(-1,null,b,null,"",false,false,false,false,25));
            rule.observe(b,all,after,48);
            rule.observe(b,all,after,240);
            if(rule.previous()!=a)throw new AssertionError("Missing return after a redirected link "+i);
            rule.opened(c.id(),300);
            rule.observe(c,all,after,348);
            rule.observe(c,all,after,540);
            if(rule.previous()!=b)throw new AssertionError("No callback on second hop");
            rule.beginReturn(550);
            rule.observe(b,all,after,610);
            if(rule.previous()!=a)throw new AssertionError("Lost fallback chain");
        }
        rule.clear();
        rule.observe(a,all,initial,700);
        rule.created(2,720);
        rule.observe(b,all,initial,748);
        rule.observe(b,all,initial,920);
        if(rule.previous()!=a)throw new AssertionError("Task-created callback ignored");
        rule.clear();
        rule.observe(a,all,initial,1000);
        rule.enter(new ReturnPolicy.Launch(1,a.pkg(),b,"resolver","",true,true,false,false,1010));
        rule.observe(b,all,initial,1060);
        if(rule.previous()!=a)throw new AssertionError("Forwarded VIEW entry");
        // The persisted base action alone is never evidence of a fresh launch.
        for(int i=0;i<5;i++){
            rule.clear();
            rule.observe(a,all,i==0?after:initial,1200);
            if(i==1){rule.opened(2,1210);rule.recents(1215);}
            if(i==2){rule.created(2,1210);rule.enter(open(a,b,"launcherRecentTask",1220));}
            if(i==3)rule.enter(new ReturnPolicy.Launch(1,a.pkg(),b,a.pkg(),"",true,true,false,true,1220));
            if(i==4){rule.configure("","",true,false);rule.clicked(b.pkg(),1220,false);}
            rule.observe(b,all,after,1260);
            rule.observe(b,all,after,1460);
            if(rule.previous()!=null)throw new AssertionError("Switch or disabled notice leaked through "+i);
        }
        rule.clear();
        rule.configure("","",false,true);
        rule.observe(a,all,initial,1600);
        var settings=Map.of(1,home,2,new ReturnPolicy.Page(111,4,false,true,false),3,home);
        rule.observe(b,all,settings,1650);
        rule.observe(b,all,settings,1860);
        if(rule.previous()!=null)throw new AssertionError("Settings fallback bypassed opt-out");
        rule.clicked(c.pkg(),1900,false);
        rule.observe(c,all,settings,1940);
        rule.observe(c,all,settings,2150);
        if(rule.previous()!=b)throw new AssertionError("Notification missing without Oplus");
        // Transient system chooser / permission dialogs between App A and App B.
        for(String dialog:new String[]{"com.android.intentresolver","android","com.oplus.securitypermission"}){
            if(!ReturnPolicy.isTransient(dialog))throw new AssertionError("Missing transient "+dialog);
            rule.clear();
            rule.observe(a,all,initial,2200);
            rule.enter(new ReturnPolicy.Launch(99,dialog,b,dialog,"",true,false,false,false,2220));
            rule.observe(b,all,initial,2260);
            if(rule.previous()!=a)throw new AssertionError("Transient cold hop lost for "+dialog);
            rule.clear();
            rule.observe(a,all,initial,2300);
            rule.enter(new ReturnPolicy.Launch(99,dialog,b,a.pkg(),"",false,true,false,false,2320));
            rule.observe(b,all,initial,2360);
            if(rule.previous()!=a)throw new AssertionError("Transient warm hop lost for "+dialog);
            rule.clear();
            rule.observe(a,all,initial,2400);
            rule.enter(new ReturnPolicy.Launch(99,dialog,b,b.pkg(),"",false,false,false,false,2420));
            rule.observe(b,all,initial,2460);
            rule.observe(b,all,initial,2660);
            if(rule.previous()!=null)throw new AssertionError("Plain resume after dialog leaked "+dialog);
        }
        // Aborted recents gesture must not veto a confirmed direct app-to-app launch.
        rule.clear();
        rule.observe(a,all,initial,3000);
        rule.recents(3100);
        rule.enter(open(a,b,"",3500));
        rule.observe(b,all,initial,3550);
        if(rule.previous()!=a)throw new AssertionError("Aborted recents vetoed direct launch");
        // A slow sample must not turn a recents switch into a launch via a later window signal.
        for(int firstSample:new int[]{1650,1870})for(boolean withEnter:new boolean[]{false,true})
                for(boolean created:new boolean[]{false,true}){
            rule.clear();
            rule.observe(a,all,initial,0);
            rule.recents(10);
            if(created)rule.created(b.id(),60);
            else rule.opened(b.id(),60);
            if(withEnter)rule.enter(open(a,b,"launcherRecentTask",100));
            rule.observe(b,all,initial,firstSample);
            // At 2040 ms the recents guard has expired, but a retained hint would still match.
            if(!rule.observe(b,all,initial,firstSample+170)||rule.previous()!=null)
                throw new AssertionError("Slow recents switch created a prompt at "+firstSample);
        }
        // The same window hint still works for a slow ordinary launch without a ColorOS callback.
        rule.clear();
        rule.observe(a,all,initial,0);
        rule.opened(b.id(),60);
        rule.observe(b,all,initial,1650);
        rule.observe(b,all,initial,1820);
        if(rule.previous()!=a)throw new AssertionError("Lost slow window fallback");
        // Same-app enter in pending before a target enter must still wait for delayed click confirmation.
        rule.clear();
        rule.observe(a,all,initial,4000);
        rule.enter(new ReturnPolicy.Launch(1,a.pkg(),a,a.pkg(),"",false,false,false,false,4020));
        rule.enter(new ReturnPolicy.Launch(1,a.pkg(),b,b.pkg(),"",false,false,false,false,4050));
        if(rule.observe(b,all,initial,4090))throw new AssertionError("Same-app pending skipped signal wait");
        rule.clicked(b.pkg(),4100,true);
        if(!rule.observe(b,all,initial,4140)||rule.previous()!=a)
            throw new AssertionError("Delayed click lost after same-app pending entry");
        // Slow task restore (>500 ms, within 1500 ms) must preserve the remaining chain.
        rule.clear();
        rule.observe(a,all,initial,5000);
        rule.enter(open(a,b,"",5020));
        rule.observe(b,all,initial,5060);
        rule.enter(open(b,c,"",5100));
        rule.observe(c,all,initial,5140);
        rule.beginReturn(5200);
        if(rule.observe(c,all,initial,6000))throw new AssertionError("Slow restore timed out too early");
        if(!rule.observe(b,all,initial,6150)||rule.previous()!=a)
            throw new AssertionError("Slow restore dropped remaining hop");
        System.out.println("Previous task fallback without Oplus, redirects, reused tasks and veto checks passed");
    }
    private static void returnBlocklist(){
        String longId="com.example."+"a".repeat(68);
        var titles=Map.of("com.one","相机","com.two","相机","com.web","浏览器",longId,"照片");
        String legacy=" 相机 \r\ncom.one\ncom.missing\n\n旧名称\n照片\n相机";
        var checked=ReturnPolicy.selectedApps(legacy,titles);
        if(!checked.equals(Set.of("com.one","com.two","com.missing","旧名称",longId)))
            throw new AssertionError("Ambiguous labels, duplicates or missing entries");
        checked.remove("com.one");
        String saved=String.join("\n",checked);
        if(!checked.equals(ReturnPolicy.selectedApps(saved,titles))
            ||!ReturnPolicy.selectedApps("",titles).isEmpty()
            ||!checked.equals(ReturnPolicy.selectedApps(saved,Map.of())))
            throw new AssertionError("Picker selection did not survive a reload");
        var rule=new ReturnPolicy();
        var camera=new ReturnPolicy.Task(1,"com.one","相机");
        var web=new ReturnPolicy.Task(2,"com.web","浏览器");
        var live=Map.of(1,camera.pkg(),2,web.pkg(),3,"com.two",4,longId);
        rule.configure(saved,"",true,true);
        rule.observe(camera,live,0);
        rule.enter(open(camera,web,"",20));
        rule.observe(web,live,60);
        if(rule.previous()!=camera)throw new AssertionError("Unchecked namesake was blocked");
        for(var blocked:List.of(new ReturnPolicy.Task(3,"com.two","新名称"),new ReturnPolicy.Task(4,longId,"照片"))){
            rule.enter(open(web,blocked,"",80));
            rule.observe(blocked,live,120);
            if(rule.current()!=null||rule.previous()!=null)throw new AssertionError("Blocked destination");
            rule.enter(open(blocked,web,"",140));
            rule.observe(web,live,180);
            if(rule.previous()!=null)throw new AssertionError("Blocked origin");
        }
        System.out.println("Previous task app picker, legacy names, missing apps and package filtering passed");
    }
    private static void statusReturn(){
        returnBlocklist();
        // PLZ110 at 560 dpi: the ROM starts the clock frame at x=77, although
        // the rounded screen permits placing the return arrow much farther left.
        int safe=ReturnPolicy.cornerEdge(160,160,160,100)+7;
        if(safe!=19||ReturnPolicy.cornerEdge(160,160,160,0)!=160
                ||ReturnPolicy.cornerEdge(160,160,160,165)!=0||ReturnPolicy.cornerEdge(0,0,0,70)!=0)
            throw new AssertionError("Rounded edge");
        for(int width:new int[]{0,34,58,90,260}){
            int end=ReturnPolicy.overlap(safe-77,width);
            if(end!=Math.max(0,19+width-77)||ReturnPolicy.clockLeft(10,end,0)!=Math.max(10,end))
                throw new AssertionError("Prompt outside clock frame");
        }
        if(ReturnPolicy.overlap(24,0)!=0||ReturnPolicy.overlap(24,80)!=104
                ||ReturnPolicy.promptWidth(320,190,-58,16)!=172)
            throw new AssertionError("Prompt fit and reset");
        // Reuse spare clock padding, including when a coloured capsule is active.
        for(int normal:new int[]{0,10,42,105})for(int capsule:new int[]{0,19}){
            int previous=Math.max(normal,capsule);
            for(int end=0;end<=160;end++){
                int left=ReturnPolicy.clockLeft(normal,end,capsule);
                if(left<normal||left<end+capsule||left-previous<0||left-previous>1
                        ||left!=normal&&left!=end+capsule)throw new AssertionError("Clock margin doubled");
                previous=left;
            }
            if(ReturnPolicy.clockLeft(normal,0,capsule)!=Math.max(normal,capsule))
                throw new AssertionError("Clock did not return to its own inset");
        }
        if(ReturnPolicy.clockLeft(105,80,0)!=105||ReturnPolicy.clockLeft(105,120,0)!=120
                ||ReturnPolicy.promptWidth(320,190,20,16)!=94||ReturnPolicy.promptWidth(100,190,0,0)!=0
                ||ReturnPolicy.Option.LEFT.initial!=0||ReturnPolicy.Option.LEFT.limit(999)!=300)
            throw new AssertionError("Independent prompt position");
        var rule=new ReturnPolicy();
        var a=new ReturnPolicy.Task(1,"one","浏览器");
        var b=new ReturnPolicy.Task(2,"two","微信");
        var both=Map.of(1,"one",2,"two");
        var c=new ReturnPolicy.Task(3,"shop","淘宝");
        var settings=new ReturnPolicy.Task(4,"com.android.settings","设置");
        var all=Map.of(1,"one",2,"two",3,"shop",4,settings.pkg());
        rule.configure("","浏览器=网页\none=Web\ntwo=聊天",true,true);
        rule.observe(a,both,0);
        if(rule.observe(b,both,15))throw new AssertionError("Early task sample");
        rule.enter(open(a,b,"",20));
        rule.observe(b,both,35);
        rule.observe(b,both,50);
        if(rule.previous()!=a||!rule.label(a).equals("Web")||!ReturnPolicy.valid(b,a,b,both)
                ||ReturnPolicy.valid(b,a,a,both)||ReturnPolicy.valid(b,a,b,Map.of(1,"other")))
            throw new AssertionError("Wrong return task");
        rule.dismiss();
        rule.observe(b,both,60);
        if(rule.previous()!=null)throw new AssertionError("Timeout reappeared");
        rule.enter(open(b,a,"",75));
        rule.observe(a,both,90);
        rule.observe(a,Map.of(1,"one"),100);
        if(rule.previous()!=null)throw new AssertionError("Removed task");
        rule.observe(null,Map.of(),120);
        rule.observe(b,both,140);
        if(rule.previous()!=null)throw new AssertionError("Home / lock reset");
        var shared=new ReturnPolicy.Task(2,"one","浏览器");
        rule.enter(open(b,shared,"",150));
        rule.observe(shared,Map.of(2,"one"),160);
        if(rule.previous()!=null)throw new AssertionError("Shared task");
        rule.configure("微信","",true,true);
        rule.observe(b,both,180);
        rule.enter(open(b,a,"",185));
        rule.observe(a,both,190);
        if(rule.previous()!=null)throw new AssertionError("Blocked app");
        rule.configure("one","",true,true);
        if(rule.current()!=null)throw new AssertionError("Live exclusion");
        rule.configure("","",true,true);
        rule.observe(b,all,200);
        rule.enter(open(b,a,"",205));
        rule.enter(open(a,c,"",220));
        rule.observe(c,all,250);
        if(rule.previous()!=a)throw new AssertionError("Coalesced chain");
        rule.beginReturn(300);
        if(rule.previous()!=null||rule.observe(c,all,320))throw new AssertionError("Double tap / early restore");
        rule.enter(open(c,a,"",330));
        rule.observe(a,all,340);
        if(rule.previous()!=b)throw new AssertionError("Second hop");
        rule.beginReturn(400);
        rule.observe(b,all,410);
        if(rule.previous()!=null)throw new AssertionError("Reverse loop");
        for(String source:List.of("launcherRecentTask","launcherRecentSwitch","launcherWorkspace")){
            rule.clicked(a.pkg(),420,false);
            rule.enter(open(b,a,source,430));
            rule.observe(a,all,440);
            if(rule.previous()!=null)throw new AssertionError(source);
            rule.clear();rule.observe(b,all,450);
        }
        rule.enter(new ReturnPolicy.Launch(2,"two",a,"two","",false,false,false,false,460));
        rule.observe(a,all,475);
        if(rule.previous()!=null)throw new AssertionError("Stale original caller");
        rule.enter(new ReturnPolicy.Launch(1,"one",b,"one","",false,true,false,false,490));
        rule.observe(b,all,510);
        if(rule.previous()!=a)throw new AssertionError("Warm link");
        rule.enter(open(b,settings,"",520));
        rule.observe(settings,all,540);
        if(rule.previous()!=b)throw new AssertionError("Settings");
        rule.configure("","",false,false);
        if(rule.previous()!=null)throw new AssertionError("Settings disabled live");
        rule.enter(open(settings,b,"opushnotification",560));
        rule.observe(b,all,575);
        if(rule.previous()!=null)throw new AssertionError("Notification opt-out");
        rule.enter(open(b,settings,"",580));
        rule.observe(settings,all,595);
        if(rule.previous()!=null)throw new AssertionError("Settings opt-out");
        rule.configure("","",true,true);
        rule.enter(new ReturnPolicy.Launch(4,settings.pkg(),c,null,"localnotification",false,false,false,false,600));
        rule.observe(c,all,615);
        if(rule.previous()!=settings)throw new AssertionError("Notification source");
        rule.clicked(a.pkg(),620,false);
        rule.enter(new ReturnPolicy.Launch(3,"shop",a,null,"",false,false,false,false,630));
        rule.observe(a,all,640);
        if(rule.previous()!=c)throw new AssertionError("Notification click");
        rule.beginReturn(650);
        rule.observe(a,all,1200);
        if(rule.previous()!=null)throw new AssertionError("Failed restore");
        rule.enter(open(a,b,"",1220));
        rule.observe(b,all,1240);
        rule.enter(open(b,c,"",1250));
        rule.observe(c,all,1270);
        rule.observe(c,Map.of(1,"one",2,"other",3,"shop"),1280);
        if(rule.previous()!=null)throw new AssertionError("Reused intermediate id");
        rule.observe(b,all,1300);
        if(!rule.observe(b,all,1500)||rule.previous()!=null)throw new AssertionError("Unknown switch");
        if(!ReturnPolicy.clean(" \u202eA\nB\t").equals("AB"))throw new AssertionError("Unsafe label");
        var tap=new ReturnPolicy.Tap();
        tap.down(20,10,0);
        if(!tap.up(22,11,8,100,500)||tap.up(22,11,8,120,500))throw new AssertionError("Single tap");
        tap.down(20,10,0);
        if(!tap.move(21,11,8)||tap.move(20,19,8)||tap.move(20,10,8)||tap.up(20,10,8,80,500))
            throw new AssertionError("Shade drag triggered a status bar tap");
        tap.down(20,10,0);tap.cancel();
        if(tap.up(20,10,8,80,500))throw new AssertionError("Cancel returned");
        tap.down(20,10,0);
        if(tap.up(20,10,8,500,500))throw new AssertionError("Long press returned");
        System.out.println("Previous task, chain, scenes, aliases, exclusion, reset, expiry and gesture checks passed");
    }
    private static void networkLayout(){
        if(!ColorOs.is16("16")||!ColorOs.is16("16.0.8.302")||ColorOs.is16(null)||
            ColorOs.is16("17.0")||ColorOs.is16("")||ColorOs.is16("160"))throw new AssertionError("ColorOS 16 gate");
        for(int i=0;i<=4;i++)for(String prefix:List.of("stat_signal_signal_lte_single_","stat_signal_soft_signal_",
                "stat_signal_signal_novoice_","stat_sys_signal_")){
            if(Protocol.signalLevel(prefix+i)!=i||Protocol.signalLevel(prefix+i+"_os17")!=i)
                throw new AssertionError("signal level "+prefix+i);
        }
        if(Protocol.signalLevel("stat_sys_signal_5_bar_5_fully")!=4||
            Protocol.signalLevel("stat_signal_noservice_lte")!=-2||
            Protocol.signalLevel("stat_signal_wifi_signal_3")!=-1||
            Protocol.signalLevel("stat_signal_signal_lte_single_5")!=-1||
            Protocol.signalLevel("")!=-1)throw new AssertionError("signal fallback");
        Tuning.NetworkLayout row=new Tuning.NetworkLayout();
        for(boolean swap:new boolean[]{false,true})for(boolean wifiFirst:new boolean[]{false,true})
        for(float span:new float[]{60,131})for(float scaled:new float[]{42,60,78})
        for(float wifiExtra:new float[]{-12,0,12})for(float gap:new float[]{-5,0,15})
        for(float primary:new float[]{60,span}){
            float signalEnd=wifiFirst?300:247,wifiEnd=wifiFirst?300-span-13:300;
            float primaryEnd=signalEnd-span+primary;
            row.set(swap,wifiFirst,wifiEnd,40,wifiExtra,signalEnd,span,primaryEnd,scaled,gap);
            float bars=primaryEnd-row.signal,wifi=wifiEnd-row.wifi;
            boolean left=wifiFirst!=swap;
            float interval=left?bars-scaled-wifi:wifi-40-wifiExtra-bars;
            if((left?bars:wifi)!=300||interval!=13+gap||row.total!=scaled-span+wifiExtra+gap)
                throw new AssertionError("network layout "+bars+" "+wifi+" "+interval);
        }
        row.set(false,false,0,0,0,234,130,164,60,0);
        if(row.signal!=-70||row.total!=-70)throw new AssertionError("dual SIM without Wi-Fi");
        System.out.println("ColorOS 16 signal levels, single/stacked SIM width, order and gap checks passed");
    }
    private static void colorOs(){
        String rom="ro.build.version.oplusrom",region="ro.vendor.oplus.regionmark";
        Map<String,String> props=new HashMap<>();
        java.util.function.Function<String,String> read=key->props.getOrDefault(key,"");
        if(!ColorOs.version("OPPO","PMX110","Android",read).isEmpty())throw new AssertionError("missing ROM");
        props.put(rom,"V17.0.0");
        if(!ColorOs.version("OPPO","PMX110","",read).equals("17.0.0"))throw new AssertionError("OPPO");
        props.put(rom+".display","16.0");
        if(!ColorOs.version("OnePlus","PLK110","",read).equals("16.0"))throw new AssertionError("OnePlus CN");
        for(String brand:List.of("realme","Google","Xiaomi","unknown"))
            if(!ColorOs.version(brand,"OTHER","",read).equals("16.0"))throw new AssertionError(brand);
        for(String display:List.of("LineageOS","AOSP","HyperOS","MIUI"))
            if(!ColorOs.version("OnePlus","PLZ110",display,read).isEmpty())throw new AssertionError(display);
        props.put(region,"IN");
        props.put("ro.build.display.full_id","CPH2747_16.0.2.401(EX01)");
        if(!ColorOs.identify("OnePlus","CPH2747","",read).system().equals("OxygenOS 16.0"))
            throw new AssertionError("OnePlus overseas build");
        if(!ColorOs.identify("OnePlus","CPH2747","ColorOS 16.0",read).system().equals("ColorOS 16.0"))
            throw new AssertionError("ColorOS port on OnePlus");
        props.put("ro.build.version.realmeui","V7.0");
        var realme=ColorOs.identify("realme","RMX1234","",read);
        if(!realme.system().equals("realme UI 7.0")||!ColorOs.is16(realme.version()))
            throw new AssertionError("realme UI and Oplus version");
        props.clear();
        for(String brand:List.of("OPPO","OnePlus","realme","Xiaomi","Google")){
            if(!ColorOs.version(brand,"OTHER","Android 16",read).isEmpty())throw new AssertionError("brand alone");
            if(!ColorOs.version(brand,"OTHER","ColorOS 16.0.8.302 port",read).equals("16.0.8.302"))
                throw new AssertionError("named port "+brand);
        }
        if(!ColorOs.identify("OnePlus","OTHER","Oxygen OS 16.0.2.401(EX01)",read).system().equals("OxygenOS 16.0.2.401"))
            throw new AssertionError("named OxygenOS");
        if(!ColorOs.identify("realme","OTHER","realme UI 7.0",read).system().equals("realme UI 7.0"))
            throw new AssertionError("named realme UI");
        props.put("ro.oxygen.version","OxygenOS 15.0");
        if(!ColorOs.version("OnePlus","OTHER","",read).equals("15.0"))throw new AssertionError("oxygen.version");
        props.clear();
        props.put(rom+".display","unknown");
        if(!ColorOs.version("OPPO","PMX110","",read).isEmpty())throw new AssertionError("bad ROM");
        props.put("ro.build.version.opporom","V16.0");
        if(!ColorOs.version("Xiaomi","OTHER","",read).equals("16.0"))throw new AssertionError("legacy port");
        System.out.println("ColorOS ports, OxygenOS, realme UI and unsupported firmware checks passed");
    }
    // Check the owners as well as the descriptors. A reference from a caller
    // in another DEX alone does not establish that the ROM ships the owner.
    private static void slotInterfaces(Survey.Dex dex,Set<String> members){
        Map<Integer,String> owners=new HashMap<>();
        for(int i=0;i<dex.u(96);i++){
            int id=dex.u(dex.classes+32*i);
            String type=dex.type(id);
            switch(type){
                case "Lcom/android/systemui/statusbar/phone/StatusIconContainer;",
                     "Lcom/android/systemui/statusbar/phone/StatusIconContainer$StatusIconState;",
                     "Lcom/android/systemui/statusbar/StatusIconDisplayable;",
                     "Lcom/android/systemui/statusbar/notification/stack/ViewState;",
                     "Lcom/android/wm/shell/recents/RecentsTransitionHandler;" ->
                    owners.put(id,type.substring(type.lastIndexOf('/')+1,type.length()-1));
            }
        }
        if(owners.isEmpty())return;
        for(int table:new int[]{80,88}){
            for(int i=0;i<dex.u(table);i++){
                int p=dex.u(table+4)+8*i;
                String owner=owners.get(dex.h(p));
                if(owner==null)continue;
                String name=owner+"."+dex.str(dex.u(p+4));
                if(table==80)members.add(name+":"+dex.type(dex.h(p+2)));
                else{
                    int proto=dex.protos+12*dex.h(p+2),params=dex.u(proto+8);
                    StringBuilder signature=new StringBuilder(name).append('(');
                    if(params!=0)for(int j=0;j<dex.u(params);j++)
                        signature.append(dex.type(dex.h(params+4+2*j)));
                    members.add(signature.append(')').append(dex.type(dex.u(proto+4))).toString());
                }
            }
        }
    }
    public static void main(String[] args)throws Exception{
        colorOs();
        networkLayout();
        returnRaces();
        returnContinuity();
        returnFloating();
        returnDepthAndReuse();
        returnNotification();
        returnCloudLink();
        returnLinkFallback();
        statusReturn();
        diagnosticArchive();
        protection();
        if(Protocol.handleLength(Protocol.LENGTH_DEFAULT)!=92||Protocol.handleBottom(Protocol.BOTTOM_DEFAULT)!=22
                ||Protocol.handleLength(Integer.MIN_VALUE)!=40||Protocol.handleLength(Integer.MAX_VALUE)!=200
                ||Protocol.handleBottom(-1)!=0||Protocol.handleBottom(Integer.MAX_VALUE)!=120
                ||Protocol.handleLength(133)!=133||Protocol.handleBottom(65)!=65)
            throw new AssertionError("Gesture handle defaults, bounds and custom values");
        moduleDiagnostics();
        displayHistory();
        clockHistory();
        clockIcons();
        inlineCharge();
        tuning();
        for(int weight:new int[]{-1,0,99,100,325,400,760,900,901,1000}){
            int expected=weight>=100&&weight<=900?weight:400;
            if(Protocol.AppleFont.resolve(false,true,weight)!=0
                    ||Protocol.AppleFont.resolve(false,false,weight)!=0
                    ||Protocol.AppleFont.resolve(true,false,weight)!=400
                    ||Protocol.AppleFont.resolve(true,true,weight)!=expected)
                throw new AssertionError("Apple font weight "+weight);
        }
        Set<String> keys=new HashSet<>();
        for(var font:Protocol.AppleFont.values()){
            keys.add(font.enabled);keys.add(font.custom);keys.add(font.weight);
        }
        if(keys.size()!=6)throw new AssertionError("Shared Apple font preferences");
        System.out.println("Independent Apple font switches, defaults and weight bounds passed");
        matching();
        for(String[] sample:new String[][]{
            {"stat_signal_connected_5g","5G"},{"stat_signal_connected_big_4g","4G"},
            {"stat_signal_connected_soft_lte_plus_big","4G+"},{"stat_signal_connected_4gp_lte_big","4G+"},
            {"stat_sys_data_fully_connected_5g_plus","5G+"},{"stat_sys_data_fully_connected_5g_a","5GA"},
            {"stat_signal_connected_3g_lte_big",""},{"stat_signal_vo5g",""},{"unknown",""}})
            if(!Protocol.imageLabel(sample[0]).equals(sample[1]))throw new AssertionError(sample[0]);
        for(String[] s:new String[][]{{"5G","5G"},{"5G +","5G+"},{"5G-A","5GA"},{"LTE+","4G+"},{"4G","4G"},
                {"5G R",""},{"R",""},{"Unknown",""},{"",""},{null,""}}){
            if(!s[1].equals(Protocol.visibleLabel(s[0])))throw new AssertionError("fallback "+s[0]);
        }
        for(int duration:new int[]{150}){
            float last=0;
            for(int ms=-50;ms<=duration+50;ms++){
                float t=Protocol.ease(ms,duration);
                if(t<last||t>1||(ms<=0&&t!=0)||(ms>=duration&&t!=1))throw new AssertionError("transition");
                last=t;
            }
        }
        // 1080-wide recording. Subtract four pixels of transparent vector edges.
        for(int gap:new int[]{17,24,23,21,20,19,18,17,16,14,12,11,10,9,9,9,17}){
            float shift=Protocol.signalShift(gap-4,3.15f);
            if(gap-shift!=17)throw new AssertionError("Wi-Fi gap "+gap);
        }
        if(Protocol.signalShift(62,3.15f)!=0||Protocol.signalShift(-24,3.15f)!=0||
                Protocol.signalShift(Float.NaN,3.15f)!=0)throw new AssertionError("unrelated icon");
        System.out.println("Wi-Fi gap sequence and out-of-range checks passed");
        for(float end:new float[]{172,163,163,163,163,163,172})
            if(end-Protocol.beforeWifiFade(172,end,3.5f)!=172)throw new AssertionError("pre-fade anchor");
        if(Protocol.beforeWifiFade(172,91,3.5f)!=0)throw new AssertionError("large translation");
        for(float d:new float[]{1,2,3.5f,4})for(int wifi:new int[]{Math.round(20*d),Math.round(23*d),Math.round(25*d)}){
            int shared=Protocol.sharedWidth(wifi,d);
            int connected=wifi+Protocol.allocation(true,false,false,false,shared,d);
            if(connected!=shared||shared!=Protocol.allocation(false,true,false,false,shared,d)||
               shared!=Protocol.allocation(false,false,true,false,shared,d))throw new AssertionError("slot drift");
            for(boolean waiting:new boolean[]{true,false})
                if(Protocol.allocation(false,true,waiting,true,shared,d)!=0||
                   Protocol.allocation(false,false,waiting,true,shared,d)!=0)throw new AssertionError("compact release");
            if(Protocol.allocation(false,false,false,false,shared,d)!=0)throw new AssertionError("no service");
            if(!Protocol.cloudOverlap(1004,68,shared,338,1004-68-shared+1,0))throw new AssertionError("cloud");
        }
        System.out.println("Wi-Fi, shared RAT, callback delay, compact release and no-service checks passed");
        for(String label:List.of("4G","5G","5GA","5G+","4G+")){
            int width=Protocol.labelWidth(label,3.5f);
            if(width!=(label.length()==3?105:81))throw new AssertionError(label);
            int edge=1004-68-width;
            for(int end:new int[]{878,920,980}){
                if(!Protocol.cloudOverlap(1004,68,width,338,end,0))throw new AssertionError("expanded "+label);
                if(!Protocol.cloudOverlap(1004,68,width,338,end,4))throw new AssertionError("compact "+label);
            }
            if(Protocol.cloudOverlap(1004,68,width,338,edge,0)||!Protocol.cloudOverlap(1004,68,width,338,edge,4)
               ||Protocol.cloudOverlap(1004,68,width,338,edge-5,4)||Protocol.cloudOverlap(1004,68,width,1005,1120,0)
               ||Protocol.cloudOverlap(1004,68,width,900,900,0))throw new AssertionError("restore "+label);
        }
        System.out.println("Cloud overlap, compact stability and restoration passed");
        for(String[] sample:new String[][]{{"FiveGA","5GA"},{"NR5GPlus","5G"},{"FiveGPlus","5G+"},
                {"FourGPlus","4G+"},{"LTEPlus","4G+"},{"LTE","4G"},{"NR5G","5G"},{"Unknown",""},{"ThreeG",""}}){
            if(!Protocol.label(sample[0]).equals(sample[1]))throw new AssertionError(sample[0]);
        }
        for(float d:new float[]{1f,2.5f,3.5f}){
            if(Protocol.handleFollowY(0f,d)!=0f)throw new AssertionError("zero follow");
            float prev=0f;
            for(float dp:new float[]{4f,12f,25f,60f,150f,300f}){
                float up=Protocol.handleFollowY(-dp*d,d);
                float down=Protocol.handleFollowY(dp*d,d);
                if(up>=prev||Math.abs(up)>=12f*d||Math.abs(up+down)>1e-4f)
                    throw new AssertionError("follow curve "+dp);
                prev=up;
            }
            if(Math.abs(Protocol.handleFollowY(-24f*d,d)+6f*d)>1e-4f
                    ||Math.abs(Protocol.handleFollowY(-120f*d,d)+10f*d)>1e-4f)
                throw new AssertionError("Short and long swipe amplitude");
        }
        if(Protocol.handleFollowY(-50f,0f)!=-50f||!Float.isNaN(Protocol.handleFollowY(Float.NaN,3f)))
            throw new AssertionError("follow guard");
        System.out.println("9 label checks and swipe-up follow-hand damping checks passed");
        if(args.length==0)return;
        Map<String,String> names=new TreeMap<>(); Set<String> models=new TreeSet<>();
        Set<String> members=new HashSet<>();
        int count=0;
        try(ZipFile z=new ZipFile(args[0])){
            for(ZipEntry e:Collections.list(z.entries())){
                if(!e.getName().matches("classes[0-9]*\\.dex"))continue;
                try(InputStream in=z.getInputStream(e)){
                    Survey.Dex dex=new Survey.Dex(in.readAllBytes());
                    dex.index(names,models);
                    slotInterfaces(dex,members);
                    count++;
                }
            }
        }
        String text=String.join("\n",names.values());
        boolean images=!text.contains("/OplusStatusBarMobileViewBinder$Os17Binding; extends");
        for(String signature:List.of(
                "StatusIconContainer.mIgnoredSlots:Ljava/util/"+(images?"ArrayList;":"Set;"),
                "StatusIconContainer$StatusIconState.visibleState:I",
                "StatusIconContainer$StatusIconState.allowIndependentAlphaAnimation:Z",
                "StatusIconDisplayable.isIconVisible()Z","StatusIconDisplayable.isIconBlocked()Z",
                "ViewState.setAlpha(F"+(images?"":"Ljava/lang/String;")+")V",
                "RecentsTransitionHandler.startRecentsTransition(Landroid/app/PendingIntent;Landroid/content/Intent;"+
                    "Landroid/os/Bundle;"+(images?"":"Landroid/window/WindowContainerTransaction;")+
                    "Landroid/app/IApplicationThread;Lcom/android/wm/shell/recents/IRecentsAnimationRunner;)Landroid/os/IBinder;"))
            if(!members.contains(signature))throw new AssertionError(signature);
        System.out.println("Verified clock exclusions, cloud state and recents ("+(images?5:6)+" parameters)");
        if(!images)compose(text);
        String[][] common={
            {"/shared/system/TaskStackChangeListeners; extends","getInstance()Lcom/android/systemui/shared/system/TaskStackChangeListeners;"},
            {"/shared/system/TaskStackChangeListeners; extends","registerTaskStackListener(Lcom/android/systemui/shared/system/TaskStackChangeListener;)V"},
            {"/shared/system/TaskStackChangeListeners; extends","unregisterTaskStackListener(Lcom/android/systemui/shared/system/TaskStackChangeListener;)V"},
            {"/shared/system/TaskStackChangeListener; extends","onTaskStackChanged()V"},
            {"/shared/system/TaskStackChangeListener; extends","onTaskMovedToFront(Landroid/app/ActivityManager$RunningTaskInfo;)V"},
            {"/statusbar/window/StatusBarWindowView; extends","dispatchTouchEvent(Landroid/view/MotionEvent;)Z"},
            {"/navigationbar/views/NavigationBar; extends","getBarLayoutParamsForRotation(ILandroid/view/WindowMetrics;)Landroid/view/WindowManager$LayoutParams;"},
            {"/navigationbar/views/NavigationBar; extends","repositionNavigationBar(I)V"},
            {"/navigationbar/views/NavigationBarView; extends","onMeasure(II)V"},
            {"/shared/statusbar/phone/BarTransitions$BarBackgroundDrawable; extends","draw(Landroid/graphics/Canvas;)V"},
            {"/gesture/sidegesture/OplusNavigationHandle; extends","onAttachedToWindow()V"},
            {"/gesture/sidegesture/OplusNavigationHandle; extends","setVertical(Z)V"},
            {"/gesture/sidegesture/OplusNavigationHandle; extends","onDraw(Landroid/graphics/Canvas;)V"},
            {"/navigationbar/gestural/QuickswitchOrientedNavHandle; extends","setDeltaRotation(I)V"},
            {"/gesture/sidegesture/animator/OplusHandleFollowHandAnimator; extends","startFollowHandYAnimator(F)V"},
            {"/HorizontalBatteryContentDrawable; extends","drawContent(Landroid/graphics/Canvas;Landroid/graphics/RectF;)V"},
            {"/statusbar/policy/Clock; extends","<init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V"},
            {"/statusbar/policy/Clock; extends","getSmallTime()Ljava/lang/CharSequence;"},
            {"/statusbar/policy/KeyguardStateControllerImpl; extends","notifyKeyguardState(ZZ)V"},
            {"/StatClock; extends","Lcom/android/systemui/statusbar/policy/Clock;"},
            {"/StatClock; extends","onMeasure(II)V"},
            {"/qs/widget/OplusQSClock; extends","Lcom/android/systemui/statusbar/policy/Clock;"},
            {"/qs/widget/OplusQSClock; extends","onMeasure(II)V"},
            {"/qs/widget/OplusQSClock; extends","onFinishInflate()V"},
            {"/qs/widget/OplusQSClock; extends","onConfigurationChanged(Landroid/content/res/Configuration;)V"},
            {"/qs/widget/SimpleQsClock; extends","Lcom/oplus/systemui/qs/widget/OplusQSClock;"},
            {"/qs/fake/view/QsClock; extends","Lcom/oplus/systemui/qs/widget/OplusQSClock;"},
            {"/seamless/widget/StatusBarFakeFrame; extends","bindRealView()V"},
            {"/seamless/widget/StatusBarFakeFrame; extends","dispatchDraw(Landroid/graphics/Canvas;)V"},
            {"/StatClock; extends","getTransXForCoord()F"},
            {"/StatClock; extends","onDraw(Landroid/graphics/Canvas;)V"},
            {"/phone/ui/StatusBarIconControllerImpl; extends","setIconVisibility(Ljava/lang/String;Z)V"},
            {"/statusbar/StatusBarIconView; extends","isIconVisible()Z"},
            {"/NotificationIconContainer; extends","onMeasure(II)V"},
            {"/NotificationIconContainer; extends","onDraw(Landroid/graphics/Canvas;)V"},
            {"/RecordingController; extends","updateState(Z)V"},
            {"/ZenModeControllerImpl; extends","fireConfigChanged(Landroid/service/notification/ZenModeConfig;)V"},
            {"/NotifCollection; extends","dispatchEvents()V"},
            {"/NotifCollection; extends","getAllNotifs()Ljava/util/Collection;"},
            {"/NotificationEntry; extends","getSbn()Landroid/service/notification/StatusBarNotification;"},
            {"/seamless/widget/StatusBarFakeFrame; extends","getMView()Landroid/view/View;"},
            {"/separate/OplusSimpleQSFakeController; extends","access$updateFakeToStatusBarTranslation(Lcom/oplus/systemui/separate/OplusSimpleQSFakeController;)V"},
            {"/separate/OplusSimpleQSFakeController; extends","updateQSClockScale(F)V"},
            {"/separate/OplusSimpleQSFakeController; extends","updateFakeClockScale(F)V"},
            {"/qs/fake/OplusQSFakeStatusController; extends","access$updateClockScale(Lcom/oplus/systemui/qs/fake/OplusQSFakeStatusController;F)V"},
            {"/qs/fake/OplusQSFakeStatusController; extends","updateElementTranslation()V"},
            {"/plugins/qs/seamless/SeparateQSFakeStatusController; extends","updateLeftAreaState(F)V"},
            {"/plugins/qs/seamless/SeparateQSFakeStatusController$qsPanelExpandFractionListener$1; extends","onFractionChanged(F)V"},
            {"/StatusIconContainer; extends","onLayout(ZIIII)V"},
            {"/StatusIconContainer; extends","updateStates()V"},
            {"/StatIconView; extends","onDraw(Landroid/graphics/Canvas;)V"},
            {"/StatusIconDisplayable; extends","getVisibleState()I"},
            {"/StatusIconDisplayable; extends","getSlot()Ljava/lang/String;"},
            {"/OplusModernStatusBarMobileView; extends","dispatchDraw(Landroid/graphics/Canvas;)V"},
        };
        String[][] layout=images?new String[][]{
            {"/common/ui/binder/IconViewBinder; extends","bind(Lcom/android/systemui/common/shared/model/Icon;Landroid/widget/ImageView;)V"},
            {"/common/shared/model/Icon$Resource; extends","getRes()I"},
            {"/HorizontalBatteryContentDrawable; extends","setFontTypeface(Landroid/graphics/Typeface;)V"},
            {"/StatClock; extends","setClockVisibleByModel(Z)V"},
            {"/StatClock; extends","onHiddenChanged(Ljava/util/ArrayList;Z)V"},
            {"/StatClock; extends","isHidden()Z"},
            {"/qs/widget/OplusQSClock; extends","calculateSecondTextMaxWidth()F"},
            {"/GameModeObserver; extends","onChange(Z)V"},
            {"/ILocationCalculatorKt; extends","getLocationByDefault(Landroid/view/View;)Lkotlin/Pair;"},
            {"/ILocationCalculatorKt; extends","getScaledAncestorViewOrNull(Landroid/view/View;)Lcom/oplus/systemui/statusbar/seeding/IScaledAncestorView;"},
            {"/ILocationCalculatorKt; extends","getLocationByScaledAncestorView(Landroid/view/View;Landroid/view/ViewGroup;FLcom/oplus/systemui/statusbar/seeding/DIRECTION;)Lkotlin/Pair;"},
            {"/IScaledAncestorView; extends","getScaledAncestorView()Landroid/view/ViewGroup;"},
            {"/IScaledAncestorView; extends","getScaleFraction(Z)F"},
            {"/IScaledAncestorView; extends","getPivotXDirection()Lcom/oplus/systemui/statusbar/seeding/DIRECTION;"}
        }:new String[][]{
            {"/HorizontalBatteryContentDrawable; extends","updatePercentInTextBounds()V"},
            {"/statusbar/policy/Clock; extends","setTypeface(Landroid/graphics/Typeface;)V"},
            {"/StatClock; extends","reloadStatClockDimens()V"},
            {"/StatClock; extends","refreshWidth()V"},
            {"/statusbar/policy/Clock; extends","refreshWidth()V"},
            {"/qs/widget/OplusQSClock; extends","calculateMinutesTextWidth()F"},
            {"/qs/widget/OplusQSClock; extends","reloadDimens()V"},
            {"/OplusHomeStatusBarViewModelImpl$isClockVisibleWithSeedling$1; extends","invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;"},
            {"/OplusHomeStatusBarViewModelImpl$seedlingIntersectsMinutesArea$1; extends","invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;"},
            {"/shared/ui/model/VisibilityModel; extends","getVisibility()I"},
            {"/StatClockSeedlingState; extends","getHiddenAreas()Ljava/util/ArrayList;"},
            {"/GameModeObserver; extends","updateGameModeState()V"},
            {"/OplusStatusBarMobileViewBinder$Os17Binding; extends","bindNetworkTypeText(Lcom/android/systemui/statusbar/pipeline/mobile/domain/model/OplusNetworkTypeTextModel;)V"},
            {"/OplusStatusBarMobileViewBinder$Os17Binding; extends","bindRoamingText(Z)V"},
            {"/ILocationCalculatorKt; extends","computeSeedlingHiddenLocation(Landroid/view/View;Z)Lkotlin/Pair;"}
        };
        for(String[][] group:List.of(common,layout))for(String[] shape:group){
            if(names.values().stream().noneMatch(s->s.contains(shape[0])&&s.contains(shape[1])))throw new AssertionError(Arrays.toString(shape));
        }
        System.out.println("Verified navigation bar, handle, control center, clock and "+(images?"image":"Compose/text")+" bindings");
        if(!images)for(String key:List.of("getActivityIndicatorIconResId()I","NetworkTypeText-"))
            if(!text.contains(key))throw new AssertionError(key);
        for(String key:new String[]{"isVpnEnabled()Z","getVisibleState()I",
                "calculateIconTranslations(Lcom/android/systemui/statusbar/phone/StatusBarLocation;Lcom/android/systemui/statusbar/phone/StatusIconContainer;Z)V",
                "getHiddenAreas(Lcom/android/systemui/statusbar/phone/StatusBarLocation;)Ljava/util/ArrayList;",
                "getLastShouldScale(Lcom/android/systemui/statusbar/phone/StatusBarLocation;)Z",
                "getXTranslation()F",
                "drawContent(Landroid/graphics/Canvas;Landroid/graphics/RectF;)V","setBatteryCharge(","setBatteryIcon(","getBatteryCharge(",
                "bind$updateChargingView(Landroid/widget/ImageView;Lcom/oplus/systemui/statusbar/pipeline/battery/ui/view/StatBatteryMeterView;Lcom/oplus/systemui/statusbar/pipeline/battery/ui/model/ChargeIcon;)V"}){
            if(!text.contains(key))throw new AssertionError(key);
        }
        if(!images)for(String name:List.of("FiveGA","NR5GPlus","FourGPlus"))if(!models.contains(name))throw new AssertionError(name);
        System.out.println(count+" dex files, "+models.size()+" models, "+names.size()+" candidate classes");
    }
}
