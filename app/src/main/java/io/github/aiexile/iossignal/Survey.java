package io.github.aiexile.iossignal;

import android.content.*;
import android.content.pm.*;
import android.content.res.Resources;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Read-only inspection of the installed SystemUI, never load any of its code. */
final class Survey {
    private static final ExecutorService job=Executors.newSingleThreadExecutor();
    static void inspect(Context ctx,SharedPreferences local,String base,Runnable onReady){
        Context app=ctx.getApplicationContext();
        job.execute(()->{
            String result;
            try{result=collect(app);}
            catch(Exception e){ModuleLog.error("静态扫描",e);result="扫描受限  "+e.getClass().getSimpleName();}
            result=ProcessDiagnostics.appReport(app,local)+"\n应用 · "+ModuleLog.report()+"\n\n"+result;
            if(base.equals(local.getString("report",""))){
                local.edit().putString("survey",result).apply();
                onReady.run();
            }
        });
    }
    private static List<String> paths(Context ctx)throws Exception{
        ApplicationInfo info=ctx.getPackageManager().getApplicationInfo(Protocol.SYSTEM,0);
        if((info.flags&ApplicationInfo.FLAG_SYSTEM)==0)throw new SecurityException();
        List<String> paths=new ArrayList<>();paths.add(info.publicSourceDir);
        if(info.splitPublicSourceDirs!=null)Collections.addAll(paths,info.splitPublicSourceDirs);
        return paths;
    }
    static String size(Context ctx){
        try{
            long bytes=0;
            for(String file:paths(ctx))bytes+=new File(file).length();
            return String.format(Locale.ROOT,"约 %.1f MB",bytes/1048576.0);
        }catch(Exception e){ModuleLog.error("APK 大小",e);return "容量未知";}
    }
    static String archive(Context ctx,String report,OutputStream stream,boolean full,
                          DiagnosticArchive.Attachment attachment)throws Exception{
        return DiagnosticArchive.export(stream,report,StartupReceiver.history(ctx),
            full?paths(ctx):Collections.emptyList(),attachment);
    }
    private static String collect(Context ctx)throws Exception{
        StringBuilder log=new StringBuilder("系统界面静态扫描 · com.android.systemui\n");
        try{
            Resources r=ctx.getPackageManager().getResourcesForApplication(Protocol.SYSTEM);
            Set<String> filters=new TreeSet<>(LayoutReport.ids);
            Collections.addAll(filters,"icons","hover_system_icons_container","home_handle");
            for(String id:filters){
                int value=r.getIdentifier(id,"id",Protocol.SYSTEM);
                log.append(id).append(value==0?"  未找到":"  0x"+Integer.toHexString(value)).append('\n');
            }
        }catch(Exception e){ModuleLog.error("资源扫描",e);log.append("资源不可用  ").append(e.getClass().getSimpleName()).append('\n');}
        SortedMap<String,String> found=new TreeMap<>();
        Set<String> models=new TreeSet<>();
        int i=0;
        for(String path:paths(ctx)){
            try(ZipFile apk=new ZipFile(path)){
                log.append("\nAPK ").append(i++).append("  ").append(new File(path).length()).append(" bytes\n");
                Enumeration<? extends ZipEntry> all=apk.entries();
                while(all.hasMoreElements()){
                    ZipEntry e=all.nextElement();
                    if(!e.getName().matches("classes[0-9]*\\.dex"))continue;
                    log.append(e.getName()).append(" CRC32 ").append(Long.toHexString(e.getCrc())).append('\n');
                    long size=e.getSize();
                    if(size<112||size>32L*1024*1024||size>Runtime.getRuntime().maxMemory()/4){log.append("超出扫描限制\n");continue;}
                    try(DataInputStream in=new DataInputStream(apk.getInputStream(e))){
                        byte[] bytes=new byte[(int)size];in.readFully(bytes);
                        new Dex(bytes).index(found,models);
                    }catch(Exception ex){ModuleLog.error("DEX 扫描",ex);log.append("读取失败  ").append(ex.getClass().getSimpleName()).append('\n');}
                }
            }catch(IOException e){ModuleLog.error("APK 读取",e);log.append("无法读取系统 APK  ").append(e.getClass().getSimpleName()).append('\n');}
        }
        log.append("\n制式模型\n").append(models.isEmpty()?"无命名匹配":String.join(", ",models));
        log.append("\n\n候选类与方法 · DEX 签名\n");
        if(found.isEmpty())log.append("未匹配，可能已混淆或使用独立插件。可导出适配包进一步检查。");
        for(String line:found.values()){
            if(log.length()+line.length()>24576){log.append("已截断，更多细节见适配包。");break;}
            log.append(line);
        }
        return log.toString();
    }
    static final class Dex {
        final byte[] b;
        final int strings,types,protos,methods,classes;
        Dex(byte[] b)throws IOException{
            this.b=b;
            if(b.length<112||b[0]!='d'||b[1]!='e'||b[2]!='x'||b[3]!=10||u(40)!=0x12345678)throw new IOException();
            strings=u(60);types=u(68);protos=u(76);methods=u(92);classes=u(100);
        }
        int h(int p){return (b[p]&255)|((b[p+1]&255)<<8);}
        int u(int p){return h(p)|(h(p+2)<<16);}
        String str(int id){
            int start=u(strings+4*id);
            while(b[start++]<0){}
            int end=start;
            while(b[end]!=0&&end-start<320)end++;
            return new String(b,start,end-start,StandardCharsets.UTF_8);
        }
        String type(int n){return str(u(types+n*4));}
        int rank(String name){
            if(name.endsWith("/systemui/shared/system/TaskStackChangeListeners;")
                    ||name.endsWith("/systemui/shared/system/TaskStackChangeListener;")
                    ||name.endsWith("/systemui/statusbar/window/StatusBarWindowView;"))return 0;
            if(name.endsWith("/navigationbar/views/NavigationBar;")
                    ||name.endsWith("/navigationbar/views/NavigationBarView;")
                    ||name.endsWith("/shared/statusbar/phone/BarTransitions$BarBackgroundDrawable;")
                    ||name.endsWith("/gesture/sidegesture/OplusNavigationHandle;")
                    ||name.endsWith("/navigationbar/gestural/QuickswitchOrientedNavHandle;")
                    ||name.endsWith("/gesture/sidegesture/animator/OplusHandleFollowHandAnimator;"))return 0;
            if(name.endsWith("/OplusHomeStatusBarViewModelImpl$isClockVisibleWithSeedling$1;")
                    ||name.endsWith("/OplusHomeStatusBarViewModelImpl$seedlingIntersectsMinutesArea$1;")
                    ||name.endsWith("/shared/ui/model/VisibilityModel;")
                    ||name.endsWith("/StatClockSeedlingState;")
                    ||name.endsWith("/statusbar/policy/KeyguardStateControllerImpl;"))return 0;
            if(name.endsWith("/systemui/statusbar/policy/Clock;")||name.endsWith("/systemui/statusbar/widget/StatClock;")
                    ||name.endsWith("/systemui/qs/widget/OplusQSClock;")||name.endsWith("/systemui/qs/widget/SimpleQsClock;")
                    ||name.endsWith("/systemui/qs/fake/view/QsClock;")||name.endsWith("/systemui/seamless/widget/StatusBarFakeFrame;")
                    ||name.endsWith("/systemui/separate/OplusSimpleQSFakeController;")
                    ||name.endsWith("/systemui/qs/fake/OplusQSFakeStatusController;")
                    ||name.endsWith("/systemui/plugins/qs/seamless/SeparateQSFakeStatusController;")
                    ||name.endsWith("/systemui/plugins/qs/seamless/SeparateQSFakeStatusController$qsPanelExpandFractionListener$1;")
                    ||name.endsWith("/systemui/statusbar/StatusIconDisplayable;"))return 0;
            if(name.endsWith("/OplusStatusBarMobileViewBinder$Os17Binding;"))return 0;
            if(name.endsWith("/common/ui/binder/IconViewBinder;")||name.endsWith("/common/shared/model/Icon$Resource;")
                ||name.endsWith("/seeding/IScaledAncestorView;"))return 0;
            if(name.contains("$")||!name.contains("systemui"))return 9;
            String k=name.substring(name.lastIndexOf('/')+1);
            if(k.equals("OplusSeedlingCardController;")||k.equals("HiddenIconDispatcher;")
                ||k.equals("GameModeObserver;")||k.equals("RecordingController;")||k.equals("ZenModeControllerImpl;")
                ||k.equals("StatusBarIconControllerImpl;")
                ||k.equals("NotificationIconContainer;")||k.equals("NotifCollection;")||k.equals("NotificationEntry;")
                ||k.equals("ILocationCalculatorKt;")||k.equals("ViewState;"))return 0;
            if(k.equals("StatBatteryMeterView;")||k.equals("HorizontalBatteryContentDrawable;")||k.equals("ChargeIcon;")||k.equals("BatteryViewBinder;")
                ||k.equals("StatusBarIconView;")||k.equals("StatIconView;")||k.equals("SecurityControllerImpl;")
                ||k.equals("ModernStatusBarView;")||k.equals("OplusModernStatusBarWifiView;")||k.equals("OplusModernStatusBarMobileView;")
                ||k.equals("OplusStackedMobileIconLayoutStrategyKt;")||k.equals("OplusStackedMobileIconViewModelImpl;")
                ||k.equals("OplusSingleBindableStatusBarComposeIconView;")||k.equals("OplusNetworkTypeTextModel;"))return 0;
            if(k.contains("MobileIconLayout")||k.contains("MobileIconViewModel")||k.contains("NetworkTypeText")
                    ||k.contains("StatusBarWifi")||k.contains("StatusBarMobile")||k.contains("VpnIcon")
                    ||k.contains("StatusIconContainer")||k.contains("WifiIconView")||k.contains("StackedMobileIcon"))return 1;
            if(k.contains("SignalCluster")||k.contains("MobileSignal")||k.contains("WifiView")||k.contains("SecurityController")
                ||k.contains("MobileIcon")||k.contains("StatusBarSignal")||k.contains("VpnController"))return 2;
            return 9;
        }
        void index(Map<String,String> found,Set<String> models){
            Map<Integer,StringBuilder> candidates=new HashMap<>();
            Map<Integer,String> keys=new HashMap<>();
            for(int n=0;n<u(96);n++){
                int c=classes+32*n,idx=u(c);String name=type(idx);
                if(name.contains("/OplusNetworkTypeText$")&&models.size()<64)models.add(name.substring(name.lastIndexOf('$')+1,name.length()-1));
                int rank=rank(name);
                if(rank==9||candidates.size()>350)continue;
                keys.put(idx,rank+name);
                StringBuilder line=new StringBuilder(name).append(" extends ").append(u(c+8)==-1?"-":type(u(c+8))).append('\n');
                candidates.put(idx,line);
            }
            for(int n=0;n<u(88);n++){
                int m=methods+8*n;
                StringBuilder line=candidates.get(h(m));
                if(line==null||line.length()>3200)continue;
                String name=str(u(m+4));
                boolean clockCtor=name.equals("<init>")&&keys.get(h(m)).endsWith("/statusbar/policy/Clock;");
                boolean clockMotion=name.equals("access$updateFakeToStatusBarTranslation")||name.equals("updateElementTranslation")
                    ||name.equals("updateLeftAreaState")||name.equals("onFractionChanged")
                    ||name.equals("updateQSClockScale")||name.equals("updateFakeClockScale")||name.equals("access$updateClockScale");
                if((name.contains("$")&&!name.equals("bind$updateChargingView")&&!clockMotion)||name.startsWith("<")&&!clockCtor)continue;
                String k=name.toLowerCase(Locale.ROOT);
                if(!(clockCtor||k.equals("getsmalltime")||k.contains("networktype")||k.contains("roamingtext")||k.contains("activity")||k.contains("vpn")||k.contains("tint")
                    ||k.equals("bind")&&keys.get(h(m)).endsWith("/IconViewBinder;")||k.equals("getres")
                    ||k.equals("onchange")&&keys.get(h(m)).endsWith("/GameModeObserver;")
                    ||k.equals("getscaledancestorviewornull")||k.equals("getlocationbydefault")||k.equals("getlocationbyscaledancestorview")
                    ||k.equals("getscaledancestorview")||k.equals("getscalefraction")||k.equals("getpivotxdirection")
                    ||k.equals("calculatesecondtextmaxwidth")||k.equals("setfonttypeface")||k.equals("onhiddenchanged")||k.equals("ishidden")
                    ||k.equals("calculateminutestextwidth")||k.equals("reloaddimens")||k.equals("onconfigurationchanged")
                    ||k.equals("getbarlayoutparamsforrotation")||k.equals("repositionnavigationbar")
                    ||k.equals("draw")&&keys.get(h(m)).endsWith("/BarTransitions$BarBackgroundDrawable;")
                    ||k.equals("dispatchtouchevent")&&keys.get(h(m)).endsWith("/StatusBarWindowView;")
                    ||(k.equals("getinstance")||k.endsWith("registertaskstacklistener")||k.equals("ontaskstackchanged")
                        ||k.equals("ontaskmovedtofront")||k.equals("ontaskremoved"))&&keys.get(h(m)).contains("/TaskStackChangeListener")
                    ||(k.equals("onattachedtowindow")||k.equals("setvertical"))&&keys.get(h(m)).endsWith("/OplusNavigationHandle;")
                    ||k.equals("setdeltarotation")&&keys.get(h(m)).endsWith("/QuickswitchOrientedNavHandle;")
                    ||k.equals("startfollowhandyanimator")&&keys.get(h(m)).endsWith("/OplusHandleFollowHandAnimator;")
                    ||k.equals("onfinishinflate")||k.equals("bindrealview")||k.equals("getmview")||k.equals("updateminwidth")
                    ||clockMotion||k.equals("reloadstatclockdimens")||k.equals("refreshwidth")
                    ||k.equals("dispatchevents")||k.equals("getallnotifs")||k.equals("getsbn")
                    ||k.equals("updategamemodestate")||k.equals("fireconfigchanged")||k.equals("updatestate")
                    ||k.equals("seticonvisibility")||k.equals("invokesuspend")||k.equals("getvisibility")
                    ||k.equals("settypeface")||k.equals("updatestates")||k.equals("notifykeyguardstate")
                    ||k.equals("calculateicontranslations")||k.equals("gethiddenareas")||k.equals("getlastshouldscale")
                    ||k.equals("computeseedlinghiddenlocation")||k.equals("getxtranslation")
                    ||k.contains("signalicon")||k.contains("visible")||k.contains("iconres")||k.contains("arrow")
                    ||k.contains("inout")||k.contains("onmeasure")||k.contains("ondark")||k.contains("transx")
                    ||k.contains("batterycharge")||k.equals("bind$updatechargingview")||k.equals("updatepercentintextbounds")||k.equals("drawcontent")||k.equals("setbatteryicon")||k.equals("geticonid")
                    ||k.equals("firecallbacks")||k.equals("ondraw")||k.equals("dispatchdraw")||k.equals("getslot")
                    ||k.equals("setdecorcolor")||k.equals("onlayout")||k.equals("getname")||k.equals("getslotname")))continue;
                int proto=protos+12*h(m+2),params=u(proto+8);
                line.append("  ").append(name).append('(');
                if(params!=0)for(int j=0;j<Math.min(40,u(params));j++)line.append(type(h(params+4+2*j)));
                line.append(')').append(type(u(proto+4))).append('\n');
            }
            for(int idx:candidates.keySet())found.put(keys.get(idx),candidates.get(idx).toString());
        }
    }
}
