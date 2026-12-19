package cn.aiexile.iossignal;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import io.github.libxposed.service.*;
import java.util.*;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;

abstract class Screen extends Activity {
    static volatile XposedService service;
    static volatile int matched=-1;
    static volatile boolean runningStyle;
    static volatile boolean textReached;
    static volatile String styleStatus="";
    private static WeakReference<Screen> active=new WeakReference<>(null);
    private static boolean attached;
    private static final XposedServiceHelper.OnServiceListener sink=new XposedServiceHelper.OnServiceListener(){
        public void onServiceBind(XposedService s){service=s;notifyScreen();}
        public void onServiceDied(XposedService s){if(service==s){service=null;matched=-1;}notifyScreen();}
        private void notifyScreen(){
            Screen a=active.get();
            if(a!=null)a.main.post(()->{if(a.visible){a.refreshPage();a.scheduleCheck();}});
        }
    };
    final Handler main=new Handler(Looper.getMainLooper());
    boolean night,visible;
    int ink,sub,bg,card,blue,accent;
    SharedPreferences local;
    private String pending="";
    private int mode;
    static final int AUTO=0,MANUAL=1;
    private final Runnable auto=()->{
        if(!visible||mode==MANUAL)return;
        if(autoEnabled())probe(AUTO);
    };
    private final Runnable timeout=()->failed("系统界面未响应，请检查作用域和 LSPosed 安全模式，避免连续重启");
    private static volatile boolean rootBusy;
    private boolean restartBlocked(){
        if(rootBusy){toast("正在重启系统界面");return true;}
        long elapsed=SystemClock.elapsedRealtime()-local.getLong("restartAt",-120000L);
        if(elapsed>=0&&elapsed<120000L){
            toast("连续重启可能触发 LSPosed 安全模式，请等 "+((120999L-elapsed)/1000L)+" 秒");
            return true;
        }
        return false;
    }
    private void rootRestart(){
        if(restartBlocked())return;
        rootBusy=true;
        new Thread(()->{
            // Fixed command, no intent extras, user input or package arguments.
            String result="没有 Root 权限，请在 Root 管理器中授权后重试";
            try{
                java.lang.Process proc=new ProcessBuilder("su","-c",
                    "[ \"$(id -u)\" = 0 ] || exit 1; p=$(pidof com.android.systemui); case \"$p\" in ''|*[!0-9]*) exit 2;; esac; "+
                    "[ \"$p\" -gt 1 ] && [ \"$(tr -d '\\000' < /proc/$p/cmdline)\" = com.android.systemui ] "+
                    "&& [ \"$(getprop sys.boot_completed)\" = 1 ] && kill -TERM \"$p\" || exit 3; "+
                    "for i in 1 2 3 4 5 6 7 8; do sleep 1; n=$(pidof com.android.systemui); "+
                    "if [ -n \"$n\" ] && [ \"$n\" != \"$p\" ]; then exit 0; fi; done; exit 4").start();
                if(!proc.waitFor(35,java.util.concurrent.TimeUnit.SECONDS)){proc.destroy();result="Root 请求超时";}
                else if(proc.exitValue()==0||proc.exitValue()==4){
                    local.edit().putLong("restartAt",SystemClock.elapsedRealtime()).apply();
                    result=proc.exitValue()==0?"系统界面已重启":"未能确认系统界面已启动";
                }
                else if(proc.exitValue()==2||proc.exitValue()==3)result="未找到唯一的系统界面进程，已取消";
            }catch(Exception ignored){}
            String note=result;
            main.post(()->{rootBusy=false;if(visible){toast(note);scheduleCheck();}});
        },"ScopeRestart").start();
    }
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            try{
                if(pending.isEmpty()||!pending.equals(i.getStringExtra("probe")))return;
                String summary=i.getStringExtra("summary");
                if(summary==null||summary.length()>12500)return;
                pending="";main.removeCallbacks(timeout);
                boolean version=Protocol.VERSION.equals(i.getStringExtra("version"));
                matched=version?i.getIntExtra("features",0)&Match.ALL:-1;
                runningStyle=i.getBooleanExtra("style",false);
                textReached=version&&i.getBooleanExtra("textReached",false);
                styleStatus=version?i.getStringExtra("styleStatus"):"";
                boolean ok=matched==Match.ALL&&i.getBooleanExtra("ok",false);
                String result=version?Match.status(matched):"系统界面仍在运行旧版本";
                if(version&&!i.getBooleanExtra("styleOk",false))result+=" · "+styleStatus;
                finishProbe(ok,result,summary);
            }catch(Throwable error){failed("无法读取模块响应");}
        }
    };
    private void failed(String why){
        matched=-1;
        pending="";main.removeCallbacks(timeout);
        finishProbe(false,why,"");
    }
    boolean autoEnabled(){return local.getBoolean("auto",true);}
    void scheduleCheck(){
        main.removeCallbacks(auto);
        if(autoEnabled())main.postDelayed(auto,service==null?2200:450);
    }
    void probe(int purpose){
        if(!visible)return;
        main.removeCallbacks(auto);main.removeCallbacks(timeout);
        mode=purpose;pending="";
        if(purpose==MANUAL)onCollecting();
        try{
            XposedService s=service;
            if(s==null){failed("框架服务未连接，请确认模块已启用");return;}
            if(!s.getScope().contains(Protocol.SYSTEM)){failed("作用域缺少系统界面");return;}
            pending=UUID.randomUUID().toString();
            main.postDelayed(timeout,2700);
            s.getRemotePreferences(Protocol.CHANNEL).edit().putBoolean("manual",purpose==MANUAL).putString("probe",pending).apply();
        }catch(Throwable e){failed("框架通信失败 · "+e.getClass().getSimpleName());}
    }
    private void finishProbe(boolean ok,String result,String details){
        int task=mode;mode=AUTO;pending="";main.removeCallbacks(timeout);
        if(task==MANUAL||(!ok&&autoEnabled()&&(local.getString("report","").isEmpty()
                ||!result.equals(local.getString("result",""))||System.currentTimeMillis()-local.getLong("last",0)>120000))){
            String time=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA).format(new Date());
            String report=getString(R.string.title)+" "+Protocol.VERSION+" · "+(task==MANUAL?"手动收集":"自动诊断")+"\n"+time+
                "\n\n检查结果\n"+result+"\n\n运行环境\n"+environment()+"\n\n模块设置\n"+settings()+
                (details.isEmpty()?"":"\n\n系统界面反馈\n"+details);
            local.edit().putString("report",report).putString("stamp",time).putString("result",result)
                .putLong("last",System.currentTimeMillis()).remove("survey").apply();
            Survey.inspect(getApplicationContext(),local,report,()->main.post(()->{
                Screen current=active.get();
                if(current instanceof Details&&current.visible)current.refreshPage();
            }));
        }
        onResult(ok,result);
    }
    void onResult(boolean ok,String result){}
    void onCollecting(){}
    void refreshPage(){}
    String framework(){
        try{
            XposedService s=service;
            return s==null?"未连接":s.getFrameworkName()+" "+s.getFrameworkVersion()+" ("+s.getFrameworkVersionCode()+") · API "+s.getApiVersion();
        }catch(Throwable e){return "版本不可用";}
    }
    String systemVersion(){
        try{
            android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(Protocol.SYSTEM,0);
            return p.versionName+" ("+p.getLongVersionCode()+")";
        }catch(Exception e){return "无法读取";}
    }
    String device(){return DeviceNames.current();}
    String androidVersion(){return "Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT;}
    String environment(){
        return device()+"  "+Build.DEVICE+"\n"+androidVersion()+"\n系统版本  "+Build.DISPLAY+"\n系统界面  "+systemVersion()+
            "\n适配检查  "+(matched<0?"尚未取得接口匹配结果":Match.status(matched))+
            "\n框架  "+framework()+"\n安全补丁  "+Build.VERSION.SECURITY_PATCH+"\n显示密度  "+getResources().getDisplayMetrics().densityDpi+" dpi";
    }
    String settings(){
        try{
            XposedService s=service;if(s==null)return "框架未连接，无法读取";
            String scope=s.getScope().contains(Protocol.SYSTEM)?"已勾选":"未勾选";
            SharedPreferences p=s.getRemotePreferences("icons");
            Tuning tuning=new Tuning();
            tuning.read(o->p.getInt(o.key,o.initial));
            return "系统界面  "+scope+"\n内置图标="+p.getBoolean("style",true)+"\n小字隐藏="+p.getBoolean("hide",true)+"  制式大字="+p.getBoolean("large",true)
                +"\n箭头隐藏="+p.getBoolean("arrows",true)+"  VPN 合并="+p.getBoolean("merge",true)
                +"\n充电图标="+(p.getBoolean("inside",false)?"内置":"外置")+"\n布局  "+tuning.summary();
        }catch(Throwable e){return "读取失败 · "+e.getClass().getSimpleName();}
    }
    void confirm(String title,String message,String button,Runnable run){
        prompt(title,message,null,button,run);
    }
    void prompt(String title,String message,String extra,String button,Runnable run){
        Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.38f);
        LinearLayout content=stack(false);
        content.setPadding(dp(20),dp(21),dp(20),dp(17));
        content.setBackground(round(card,26));
        add(content,label(title,20,ink,true),-1,0);
        TextView note=label(message,15,sub,false);note.setLineSpacing(dp(4),1);
        add(content,note,-1,12);
        if(extra!=null)info(content,extra,14);
        LinearLayout actions=stack(true);add(content,actions,-1,21);
        if(run!=null){
            TextView cancel=label("取消",15,ink,true);
            cancel.setGravity(Gravity.CENTER);cancel.setBackground(round(bg,15));
            cancel.setOnClickListener(v->dialog.dismiss());
            actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(47),1));
        }
        TextView yes=label(button,15,Color.WHITE,true);
        yes.setGravity(Gravity.CENTER);yes.setBackground(round(0xff1764ed,15));
        yes.setFilterTouchesWhenObscured(true);
        yes.setOnClickListener(v->{dialog.dismiss();if(run!=null)run.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(47),1.6f);if(run!=null)lp.leftMargin=dp(9);actions.addView(yes,lp);
        dialog.setContentView(content);
        dialog.show();
        window.setLayout(Math.min(dp(370),getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp(40)),-2);
    }
    void restart(){
        if(restartBlocked())return;
        confirm("重启系统界面？","使用 Root 重启系统界面，状态栏、导航栏和锁屏会短暂刷新。频繁重启可能触发 LSPosed 安全模式，建议全部调整完成后再重启。应用内两次重启至少间隔 2 分钟。","重启系统界面",this::rootRestart);
    }
    void open(boolean collect){startActivity(new Intent(this,Details.class).putExtra("collect",collect));}
    private static boolean checkingRelease,manualRelease;
    void checkRelease(boolean manual){
        if(manual){
            manualRelease=true;
            toast("正在检查 GitHub 最新版本…");
        }else{
            long elapsed=System.currentTimeMillis()-local.getLong("releaseChecked",0);
            if(elapsed>=0&&elapsed<6*60*60*1000L)return;
        }
        if(checkingRelease)return;
        checkingRelease=true;
        new Thread(()->{
            Releases result=Releases.latest();
            // The user may move from the home screen to About during the request.
            new Handler(Looper.getMainLooper()).post(()->{
                boolean requested=manualRelease;
                checkingRelease=manualRelease=false;
                Screen page=active.get();
                if(page!=null&&page.visible&&!page.isFinishing()&&!page.isDestroyed())
                    page.showRelease(result,requested);
            });
        },"ReleaseCheck").start();
    }
    private void showRelease(Releases result,boolean manual){
        if(result.error!=null){
            if(manual)toast(result.error);
            return;
        }
        local.edit().putLong("releaseChecked",System.currentTimeMillis()).apply();
        if(!result.newerThan(Protocol.VERSION)){
            if(manual)toast("暂无新版本 · 当前版本 v"+Protocol.VERSION);
            return;
        }
        confirm("发现新版本 v"+result.version,
            "当前版本 v"+Protocol.VERSION+"。"+(result.apk?"将从 GitHub 下载 APK，安装后请重启系统界面。":"请前往 GitHub 查看发布详情和可用的安装包。"),
            result.apk?"下载 APK":"查看发布页",()->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(result.url)));}
                catch(ActivityNotFoundException|SecurityException e){toast("无法打开链接，请检查浏览器设置");}
            });
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        DeviceNames.prepare();
        local=getSharedPreferences("diagnostics",MODE_PRIVATE);
        night=(getResources().getConfiguration().uiMode&48)==32;
        ink=night?0xfff3f4f6:0xff1b2029;sub=night?0xffabb1bc:0xff666d79;
        bg=night?0xff101114:0xfff5f6f8;card=night?0xff1d1f23:Color.WHITE;blue=night?0xff90baff:0xff326bd6;
        accent=night?0xff292c32:0xffeff1f5;
        if(!attached){attached=true;XposedServiceHelper.registerListener(sink);}
    }
    @Override protected void onResume(){
        super.onResume();visible=true;active=new WeakReference<>(this);
        registerReceiver(receiver,new IntentFilter(Protocol.RESPONSE),Context.RECEIVER_EXPORTED);
        refreshPage();scheduleCheck();
        if(this instanceof Panel)checkRelease(false);
    }
    @Override protected void onPause(){
        visible=false;pending="";mode=AUTO;main.removeCallbacksAndMessages(null);
        unregisterReceiver(receiver);super.onPause();
    }
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable round(int c,int r){GradientDrawable b=new GradientDrawable();b.setCornerRadius(dp(r));b.setColor(c);return b;}
    LinearLayout stack(boolean row){LinearLayout l=new LinearLayout(this);l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);return l;}
    TextView label(String s,float size,int c,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(c);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setIncludeFontPadding(false);return t;
    }
    void add(LinearLayout parent,View child,int height,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?-2:dp(height));
        p.topMargin=dp(gap);parent.addView(child,p);
    }
    TextView pill(String value,int size){
        TextView v=label(value,size,ink,true);v.setGravity(Gravity.CENTER);
        v.setPadding(dp(11),dp(5),dp(11),dp(5));v.setBackground(round(accent,14));return v;
    }
    TextView info(LinearLayout host,String message,int gap){
        LinearLayout strip=stack(true);strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(13),dp(11),dp(13),dp(11));strip.setBackground(round(accent,16));
        strip.addView(symbol(4),dp(22),dp(22));
        TextView note=label(message,13,sub,false);
        note.setLineSpacing(dp(2),1);note.setPadding(dp(9),0,0,0);
        strip.addView(note,new LinearLayout.LayoutParams(0,-2,1));add(host,strip,-1,gap);return note;
    }
    void divider(LinearLayout host,int start){
        View line=new View(this);line.setBackgroundColor(night?0xff30333a:0xffebedf1);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(.5f)));
        lp.setMarginStart(dp(start));lp.setMarginEnd(dp(16));host.addView(line,lp);
    }
    View symbol(int type){
        return new View(this){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                float unit=getWidth()/(type==4?24f:34f);
                c.translate(getWidth()/2f,getHeight()/2f);c.scale(unit,unit);
                pen.setColor(type==4?sub:blue);pen.setStrokeWidth(1.85f);pen.setStyle(Paint.Style.STROKE);
                pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
                switch(type){
                    case 0 -> {c.drawCircle(0,0,9,pen);c.drawLine(0,-5,0,0,pen);c.drawLine(0,0,4,2,pen);}
                    case 1 -> {for(int i=0;i<4;i++){pen.setStrokeWidth(3.1f);c.drawLine(i*5-7.5f,7,i*5-7.5f,4-i*4,pen);}}
                    case 2 -> {for(int x:new int[]{-9,9})c.drawLine(x,-7,x,7,pen);
                        c.drawLine(-5,0,5,0,pen);for(int sign:new int[]{-1,1})for(int y:new int[]{-3,3})c.drawLine(sign*5,0,sign*2,y,pen);}
                    case 3 -> {for(int x:new int[]{-9,2})for(int y:new int[]{-9,2})c.drawRoundRect(x,y,x+7,y+7,2,2,pen);}
                    default -> {c.drawCircle(0,0,9,pen);c.drawLine(0,0,0,4,pen);c.drawPoint(0,-4,pen);}
                }
            }
        };
    }
    LinearLayout entry(LinearLayout host,int type,String title,TextView value,Runnable action){
        LinearLayout row=stack(true);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(15),dp(11),dp(16),dp(11));
        View icon=symbol(type);icon.setBackground(round(accent,11));row.addView(icon,dp(34),dp(34));
        TextView name=label(title,16,ink,true);name.setPadding(dp(12),0,0,0);
        row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(value!=null)row.addView(value);
        TextView arrow=label("›",23,sub,false);arrow.setPadding(dp(10),0,0,dp(2));row.addView(arrow);
        row.setOnClickListener(v->action.run());row.setBackground(new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x181764ed),null,round(card,18)));
        add(host,row,-1,0);return row;
    }
    LinearLayout body,header;
    void page(String title,boolean back){
        LinearLayout root=stack(false);root.setBackgroundColor(bg);
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        body=stack(false);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        root.setOnApplyWindowInsetsListener((v,i)->{
            Insets s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(17)+s.left,dp(13)+s.top,dp(17)+s.right,s.bottom);return i;
        });
        header=stack(true);header.setGravity(Gravity.CENTER_VERTICAL);
        if(back)tool("返回",0,this::finish);
        TextView t=label(title,back?23:25,ink,true);
        t.setAutoSizeTextTypeUniformWithConfiguration(16,back?23:25,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setMaxLines(1);t.setGravity(Gravity.CENTER_VERTICAL);t.setPadding(dp(back?7:1),0,0,0);
        header.addView(t,new LinearLayout.LayoutParams(0,dp(48),1));
        add(root,header,-1,0);
        body.setPadding(0,0,0,dp(22));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        int lightBars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night?0:lightBars,lightBars);
    }
    void tool(String name,int icon,Runnable action){
        View v=new View(this){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas){
                super.onDraw(canvas);
                canvas.translate(getWidth()/2f,getHeight()/2f);float d=getResources().getDisplayMetrics().density;
                canvas.scale(d,d);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.85f);paint.setColor(ink);
                paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
                if(icon==0){canvas.drawLine(3,-7,-4,0,paint);canvas.drawLine(-4,0,3,7,paint);}
                if(icon==1){
                    canvas.drawCircle(0,0,9,paint);canvas.drawLine(0,-1,0,5,paint);
                    canvas.drawLine(-1.6f,-1,0,-1,paint);canvas.drawLine(-1.8f,5,1.8f,5,paint);
                    paint.setStyle(Paint.Style.FILL);canvas.drawCircle(0,-4.5f,1.2f,paint);
                }
                if(icon==2){
                    canvas.drawArc(-8,-8,8,8,12,310,false,paint);
                    canvas.drawLine(6.3f,-4.9f,6.3f,-10.2f,paint);
                    canvas.drawLine(6.3f,-4.9f,1.1f,-4.9f,paint);
                }
                if(icon==3){
                    canvas.drawCircle(0,0,9,paint);canvas.drawLine(0,-5,0,4,paint);
                    canvas.drawLine(-4,0,0,4,paint);canvas.drawLine(4,0,0,4,paint);
                }
            }
        };
        v.setContentDescription(name);v.setTooltipText(name);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x241764ed),round(card,24),null));
        v.setOnClickListener(x->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));if(icon!=0)lp.leftMargin=dp(7);
        header.addView(v,lp);
    }
}
