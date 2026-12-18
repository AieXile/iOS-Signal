package cn.aiexile.pui.networktext;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class Details extends Screen {
    private boolean collect;
    private TextView frame,report,stamp,feedback,save,copy,clear,bundle;
    private boolean exportingZip;
    private String exporting;
    private LinearLayout box(){
        LinearLayout l=stack(false);l.setPadding(dp(17),dp(17),dp(17),dp(17));l.setBackground(round(card,22));
        add(body,l,-1,15);return l;
    }
    private TextView item(LinearLayout l,String title,String value){
        LinearLayout row=stack(true);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(title,14,sub,false),new LinearLayout.LayoutParams(dp(81),-2));
        TextView val=label(value,14,ink,true);val.setGravity(Gravity.END);val.setTextIsSelectable(true);
        row.addView(val,new LinearLayout.LayoutParams(0,-2,1));add(l,row,-1,14);return val;
    }
    private TextView button(String text,boolean primary,Runnable run){
        TextView b=label(text,15,primary?Color.WHITE:green,true);
        b.setGravity(Gravity.CENTER);b.setBackground(round(primary?0xff087457:accent,15));
        b.setOnClickListener(v->run.run());return b;
    }
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);collect=getIntent().getBooleanExtra("collect",false);
        if(collect)diagnostics();else about();
    }
    private void about(){
        page("关于项目",true);
        tool("检测更新",3,()->toast("暂未接入更新服务 · 当前版本 "+Protocol.VERSION));
        LinearLayout top=box();top.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView logo=new ImageView(this);
        logo.setImageResource(getResources().getIdentifier("mark","drawable",getPackageName()));
        top.addView(logo,new LinearLayout.LayoutParams(dp(68),dp(68)));
        TextView name=label(getString(getApplicationInfo().labelRes),22,ink,true);name.setGravity(Gravity.CENTER);add(top,name,-1,13);
        TextView version=label("v"+Protocol.VERSION+"   ·   LSPosed 模块",13,green,true);version.setGravity(Gravity.CENTER);
        add(top,version,-1,6);
        TextView intro=label("为双卡状态栏定制信号显示。可隐藏流量箭头，放大移动网络制式，或把 VPN 钥匙合并到 Wi-Fi 图标。",14,sub,false);
        intro.setLineSpacing(dp(4),1);add(top,intro,-1,17);
        LinearLayout env=box();add(env,label("运行环境",18,ink,true),-1,0);
        item(env,"当前机型",device());item(env,"系统版本",Build.DISPLAY);
        item(env,"Android",androidVersion());item(env,"系统界面",systemVersion());
        frame=item(env,"框架版本",framework().replace(" · API ","\nAPI "));
        add(body,button("收集适配信息",false,()->open(true)),48,14);
    }
    private void diagnostics(){
        page("收集信息",true);
        LinearLayout settings=box(),row=stack(true);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label("异常时自动收集",17,ink,true),new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this);sw.setContentDescription("异常时自动收集");sw.setChecked(autoEnabled());
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff16a27b,0xff858c95}));
        row.addView(sw);row.setOnClickListener(v->sw.toggle());add(settings,row,-1,0);
        TextView hint=label("打开助手时检查框架、作用域和系统界面。发现异常时自动保留最近一份报告。图标显示不对时，可手动收集当前状态。",13,sub,false);
        hint.setLineSpacing(dp(3),1);add(settings,hint,-1,9);
        add(settings,button("立即收集",true,()->probe(MANUAL)),46,16);
        feedback=label(autoEnabled()?"正在检查运行状态…":"已关闭自动检查",13,green,true);
        feedback.setGravity(Gravity.CENTER);add(settings,feedback,-1,12);
        sw.setOnCheckedChangeListener((v,on)->{
            local.edit().putBoolean("auto",on).apply();
            feedback.setText(on?"正在检查运行状态…":"已关闭自动检查");
            if(on)scheduleCheck();
        });
        LinearLayout result=box();
        add(result,label("本地报告",18,ink,true),-1,0);
        stamp=label("",12,sub,false);add(result,stamp,-1,6);
        LinearLayout buttons=stack(true);
        save=button("导出 TXT",false,this::save);
        copy=button("复制",false,()->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("适配报告",report.getText()));
            toast("已复制报告");
        });
        clear=button("清除",false,()->confirm("清除本地报告？","已导出的文件不受影响。","确认清除",()->{
            local.edit().remove("report").remove("stamp").remove("survey").remove("result").remove("last").apply();readReport();
        }));
        for(TextView v:new TextView[]{save,copy,clear}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(42),v==save?1.35f:1);
            if(v!=save)lp.leftMargin=dp(6);buttons.addView(v,lp);
        }
        add(result,buttons,-1,12);
        bundle=button("导出完整适配包 · ZIP",false,()->confirm("导出完整适配包？",
            "包含诊断报告及当前机型的系统界面 APK（"+Survey.size(this)+"）。仅在开发者需要排查混淆或布局差异时使用。请确认有权分享，文件不会自动发送。","选择保存位置",()->save(true)));
        add(result,bundle,44,9);
        TextView help=label("TXT 含候选接口、资源和运行布局。若信息不足，可另行导出带系统界面 APK 的 ZIP。",13,sub,false);
        add(result,help,-1,12);
        report=label("",13,ink,false);report.setTextIsSelectable(true);report.setLineSpacing(dp(3),1);
        add(result,report,-1,14);
        TextView note=label("仅保存在本机，不自动上传。包含设备和系统版本、框架、模块设置及网络状态，不含网络名称、IP、设备序列号或其他应用日志。",13,sub,false);
        note.setLineSpacing(dp(3),1);add(body,note,-1,16);
        readReport();
    }
    private void readReport(){
        String value=local.getString("report","");
        boolean busy=!value.isEmpty()&&!local.contains("survey");
        stamp.setText(value.isEmpty()?"尚无报告":local.getString("stamp","")+(busy?"  ·  扫描接口中…":""));
        report.setText(value.isEmpty()?"点击「立即收集」可生成并查看报告。":value+"\n\n"+local.getString("survey",""));
        for(View v:new View[]{save,copy,clear,bundle}){v.setEnabled(!value.isEmpty()&&(!busy||v==clear));v.setAlpha(v.isEnabled()?1:.44f);}
    }
    @Override void onCollecting(){if(collect)feedback.setText("正在读取系统界面状态…");}
    @Override void onResult(boolean ok,String result){
        if(!collect)return;
        feedback.setTextColor(ok?green:night?0xffefbd7d:0xff965000);
        feedback.setText(result);
        readReport();
    }
    @Override void refreshPage(){
        if(frame!=null)frame.setText(framework().replace(" · API ","\nAPI "));
        if(collect)readReport();
    }
    private void save(){save(false);}
    private void save(boolean zip){
        exportingZip=zip;
        exporting=report.getText().toString();
        if(exporting.isEmpty())return;
        try{
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(zip?"application/zip":"text/plain").putExtra(Intent.EXTRA_TITLE,"iOS-Signal-"+System.currentTimeMillis()+(zip?".zip":".txt")),7);
        }catch(ActivityNotFoundException e){toast("未找到文件选择器，请使用复制");}
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("export",exporting);state.putBoolean("zip",exportingZip);}
    @Override protected void onRestoreInstanceState(Bundle state){super.onRestoreInstanceState(state);exporting=state.getString("export");exportingZip=state.getBoolean("zip");}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req!=7||result!=RESULT_OK||data==null||data.getData()==null||exporting==null)return;
        String text=exporting;exporting=null;boolean pack=exportingZip;
        new Thread(()->{
            try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                if(pack)Survey.archive(this,text,out);
                else out.write(text.getBytes(StandardCharsets.UTF_8));
            }catch(Exception e){runOnUiThread(()->toast("导出失败，请检查系统文件权限或改用 TXT"));return;}
            runOnUiThread(()->toast("已导出报告"));
        },"ReportExport").start();
    }
}
