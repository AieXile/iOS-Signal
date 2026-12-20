package io.github.aiexile.iossignal;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import io.github.libxposed.service.*;
import static io.github.aiexile.iossignal.Tuning.Option.*;

public final class Panel extends Screen {
    Switch hide,merge,arrows,large,inside,style;
    TextView status,styleNote,update;
    Preview preview;
    final Tuning tuning=new Tuning();
    Adjustments adjustments;
    boolean loading;
    SharedPreferences prefs;
    private void bind(Switch control,int feature,String key,boolean scoped){
        boolean available=matched<0||(matched&feature)!=0;
        control.setEnabled(scoped&&available);
        boolean initial=feature!=Match.BATTERY;
        control.setChecked(available&&(prefs==null?initial:prefs.getBoolean(key,initial)));
        control.setAlpha(available?1f:.4f);
        control.setStateDescription(available?null:"当前系统接口未匹配");
    }
    private Switch row(LinearLayout host,String title,String detail,String key){
        LinearLayout l=stack(true);l.setGravity(Gravity.CENTER_VERTICAL);l.setPadding(dp(17),dp(13),dp(15),dp(13));
        if(host.getChildCount()>0)divider(host,17);
        LinearLayout text=stack(false);add(text,label(title,16,ink,true),-1,0);
        TextView note=label(detail,13,sub,false);note.setLineSpacing(dp(2),1);
        add(text,note,-1,6);l.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        Switch b=new Switch(this);b.setContentDescription(title);b.setShowText(false);
        b.setThumbTintList(ColorStateList.valueOf(Color.WHITE));b.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff2573ff,0xffbac7db}));
        l.addView(b);l.setOnClickListener(v->{if(b.isEnabled())b.toggle();});
        b.setOnCheckedChangeListener((v,on)->{
            if(loading||prefs==null)return;
            try{
                prefs.edit().putBoolean(key,on).apply();
                if(b==style)updateStyleNote();
                preview.invalidate();
            }
            catch(Throwable e){Toast.makeText(this,"未保存，请检查 LSPosed 连接",Toast.LENGTH_SHORT).show();load();}
        });
        add(host,l,-1,0);return b;
    }
    private void updateStyleNote(){
        boolean known=matched>=0&&prefs!=null;
        boolean pending=known&&style.isChecked()!=runningStyle;
        styleNote.setText(pending?"设置已保存，重启系统界面后生效。":
            known?styleStatus:"图标样式在重新加载系统界面后生效。");
        styleNote.setTextColor(pending?(night?0xffffc585:0xffa2550c):sub);
    }
    private void load(){
        if(status==null||isDestroyed())return;
        loading=true;
        try{
            XposedService s=service; prefs=s==null?null:s.getRemotePreferences("icons");
            boolean ok=prefs!=null;
            boolean scoped=ok&&s.getScope().contains("com.android.systemui");
            tuning.read(o->ok?prefs.getInt(o.key,o.initial):o.initial);
            adjustments.refresh(scoped);
            style.setEnabled(scoped);
            style.setChecked(!ok||prefs.getBoolean("style",true));
            updateStyleNote();
            bind(hide,Match.TEXT,"hide",scoped);
            bind(large,Match.LARGE,"large",scoped);
            bind(arrows,Match.ARROWS,"arrows",scoped);
            bind(merge,Match.VPN,"merge",scoped);
            bind(inside,Match.BATTERY,"inside",scoped);
            status.setText(!ok?"请在 LSPosed 启用本模块":scoped?"已连接 LSPosed  ·  系统界面":"请在 LSPosed 勾选「系统界面」");
            status.setTextColor(scoped?sub:night?0xffffc585:0xffa2550c);
            if(scoped&&matched>=0){
                status.setText(matched==Match.ALL?(textReached?Match.status(matched):"接口匹配 5/5 · 暂未检测到制式绘制"):
                    "接口匹配 "+Integer.bitCount(matched)+"/"+Match.COUNT+"  ·  查看未适配项");
                if(matched!=Match.ALL)status.setTextColor(night?0xffffc585:0xffa2550c);
            }
            preview.invalidate();
        }catch(Throwable t){status.setText("请检查 LSPosed 服务");}finally{loading=false;}
    }
    @Override void refreshPage(){load();}
    @Override protected void onResume(){
        super.onResume();
        refreshUpdate();
        checkRelease(false);
    }
    void refreshUpdate(){
        Releases release=Releases.cachedUpdate(local.getString("releaseUrl",null),Protocol.VERSION);
        update.setVisibility(release==null?View.GONE:View.VISIBLE);
        if(release!=null){
            update.setText("发现新版本 v"+release.version+"  ·  查看更新  ›");
            update.setOnClickListener(v->showRelease(release));
        }
    }
    @Override void onResult(boolean ok,String message){
        load();
        if(!ok&&matched<0){
            status.setText("系统界面仍在运行旧版本".equals(message)?"模块已更新，重启系统界面后生效":
                message.startsWith("系统界面未响应")?"系统界面未响应  ·  查看诊断":"检测到异常  ·  查看诊断");
            status.setTextColor(night?0xffffc585:0xffa2550c);
        }
    }
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        page(getString(getApplicationInfo().labelRes),false);
        tool("关于项目",1,()->open(false));
        tool("重启作用域",2,this::restart);
        LinearLayout l=body;
        update=pill("",15);update.setTextColor(blue);update.setMinHeight(dp(48));
        update.setBackground(new RippleDrawable(ColorStateList.valueOf(0x241764ed),round(card,16),null));
        update.setVisibility(View.GONE);add(l,update,-1,13);
        LinearLayout sheet=stack(false);sheet.setPadding(dp(18),dp(15),dp(18),dp(15));sheet.setBackground(round(card,22));
        String[] samples={"Wi-Fi + VPN","Wi-Fi","移动数据 · 5G","移动数据 · 4G","Wi-Fi + 移动数据","移动数据 · 4G+","移动数据 · 5G+","移动数据 · 5GA","无 SIM 卡 · Wi-Fi","无 SIM 卡 · 离线","无服务 · Wi-Fi","无服务 · 离线"};
        LinearLayout top=stack(true);top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(label("状态栏预览",15,ink,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView count=label("",12,sub,true);count.setBackground(round(bg,14));
        count.setPadding(dp(10),dp(4),dp(10),dp(4));top.addView(count);add(sheet,top,-1,0);
        preview=new Preview(this,tuning,null);add(sheet,preview,76,2);
        LinearLayout caption=stack(true);caption.setGravity(Gravity.CENTER_VERTICAL);
        TextView sample=label("",13,sub,true);
        caption.addView(sample,new LinearLayout.LayoutParams(0,-2,1));
        caption.addView(label("轻触切换场景",12,sub,false));add(sheet,caption,-1,0);
        Runnable show=()->{sample.setText(samples[preview.scene]);count.setText((preview.scene+1)+" / "+samples.length);preview.invalidate();};
        sheet.setOnClickListener(v->{preview.scene=(preview.scene+1)%samples.length;show.run();});
        show.run();add(l,sheet,-1,13);
        status=pill("",13);status.setBackground(round(card,16));status.setMinHeight(dp(39));status.setOnClickListener(v->open(true));add(l,status,-1,9);
        adjustments=new Adjustments(this,l);
        add(l,label("图标与显示",16,ink,true),-1,20);
        LinearLayout icons=stack(false);icons.setBackground(round(card,21));add(l,icons,-1,9);
        style=row(icons,"iOS 27 内置图标","信号、Wi-Fi、电池和充电闪电","style");
        styleNote=info(icons,"",0);
        inside=row(icons,"电池内显示闪电","需使用横向电池，并将百分比设为电池内显示","inside");
        hide=row(icons,"隐藏信号角标","隐藏单卡和双卡的制式小字及漫游 R","hide");
        large=row(icons,"大号网络制式","仅使用移动数据时显示 4G、5G 等制式","large");
        arrows=row(icons,"隐藏流量箭头","隐藏移动数据的收发指示","arrows");
        merge=row(icons,"合并 VPN 标记","只在连接 Wi-Fi 时显示钥匙角标","merge");
        info(l,"若已安装旧版 KSU 状态栏模块，请先停用，避免重复覆盖图标。",14);
        load();
    }
}
