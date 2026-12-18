package cn.aiexile.iossignal;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import io.github.libxposed.service.*;

public final class Panel extends Screen {
    Switch hide,merge,arrows,large,inside,style;
    TextView status,styleNote;
    Preview preview;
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
        l.setBackground(round(card,21));
        LinearLayout text=stack(false);add(text,label(title,17,ink,true),-1,0);
        TextView note=label(detail,13,sub,false);note.setLineSpacing(dp(2),1);
        add(text,note,-1,6);l.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        Switch b=new Switch(this);b.setContentDescription(title);b.setShowText(false);
        b.setThumbTintList(ColorStateList.valueOf(Color.WHITE));b.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff16a27b,0xff858c95}));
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
        add(host,l,-1,9);return b;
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
            style.setEnabled(scoped);
            style.setChecked(!ok||prefs.getBoolean("style",true));
            updateStyleNote();
            bind(hide,Match.TEXT,"hide",scoped);
            bind(large,Match.LARGE,"large",scoped);
            bind(arrows,Match.ARROWS,"arrows",scoped);
            bind(merge,Match.VPN,"merge",scoped);
            bind(inside,Match.BATTERY,"inside",scoped);
            status.setText(!ok?"请在 LSPosed 启用本模块":scoped?"已连接 LSPosed  ·  系统界面":"请在 LSPosed 勾选「系统界面」");
            status.setTextColor(scoped?green:night?0xffffc585:0xffa2550c);
            if(scoped&&matched>=0){
                status.setText(matched==Match.ALL?(textReached?Match.status(matched):"接口匹配 5/5 · 暂未检测到制式绘制"):
                    "接口匹配 "+Integer.bitCount(matched)+"/"+Match.COUNT+"  ·  查看未适配项");
                if(matched!=Match.ALL)status.setTextColor(night?0xffffc585:0xffa2550c);
            }
            preview.invalidate();
        }catch(Throwable t){status.setText("请检查 LSPosed 服务");}finally{loading=false;}
    }
    @Override void refreshPage(){load();}
    @Override void onResult(boolean ok,String message){
        load();
        if(!ok&&matched<0){
            status.setText("检测到异常  ·  查看诊断");
            status.setTextColor(night?0xffffc585:0xffa2550c);
        }
    }
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        page(getString(getApplicationInfo().labelRes),false);
        tool("关于项目",1,()->open(false));
        tool("重启作用域",2,this::restart);
        LinearLayout l=body;
        status=label("",14,green,true);add(l,status,-1,6);status.setOnClickListener(v->open(true));
        LinearLayout sheet=stack(false);sheet.setPadding(dp(20),dp(18),dp(20),dp(12));sheet.setBackground(round(0xff102c26,25));
        String[] samples={"Wi-Fi + VPN","Wi-Fi","移动数据 · 5G","移动数据 · 4G","Wi-Fi + 移动数据","移动数据 · 4G+","移动数据 · 5G+","移动数据 · 5GA"};
        TextView sample=label("内置图标预览  ·  "+samples[0],13,0xffa9d5c6,false);
        add(sheet,sample,-1,0);
        preview=new Preview();add(sheet,preview,70,3);add(l,sheet,-1,17);
        TextView hint=label("轻触切换网络场景   1 / 8",12,0xffa9d5c6,false);
        hint.setGravity(Gravity.CENTER);add(sheet,hint,-1,0);
        sheet.setOnClickListener(v->{
            preview.scene=(preview.scene+1)%samples.length;
            sample.setText("内置图标预览  ·  "+samples[preview.scene]);
            hint.setText("轻触切换网络场景   "+(preview.scene+1)+" / "+samples.length);
            preview.invalidate();
        });
        style=row(l,"iOS 27 内置图标","替换信号、Wi-Fi、横向电池和充电闪电。切换后需重启系统界面。","style");
        styleNote=label("",13,sub,false);add(l,styleNote,-1,7);
        inside=row(l,"充电图标内置","横向电池内显示百分比时，开启后闪电移到数字右侧，关闭后回到电池外。","inside");
        hide=row(l,"隐藏信号角标","隐藏单排和双卡信号的 4G、5G 小字及漫游 R。","hide");
        large=row(l,"纯流量时显示大号制式","在信号右侧显示 4G、5G 和增强制式，自动收起小字。","large");
        arrows=row(l,"隐藏流量上下箭头","隐藏移动信号的收发指示。","arrows");
        merge=row(l,"VPN 合并到 Wi-Fi","钥匙随 Wi-Fi 图标变色。未连 Wi-Fi 时不显示 VPN 标记。","merge");
        TextView foot=label("无需另装 KSU 状态栏模块。若已安装，请停用旧模块，避免重复覆盖。建议在系统设置中选择横向电池和电池内百分比。",13,sub,false);foot.setLineSpacing(dp(3),1);
        add(l,foot,-1,20);
        load();
    }
    final class Preview extends View {
        int scene;
        final KeyMark.Generation generation=new KeyMark.Generation();
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); final KeyMark mark=new KeyMark();
        final ChargeMark bolt=new ChargeMark();
        final Drawable bars=icon(R.drawable.stat_signal_lte_signal_stacked_primary_4);
        final Drawable dots=icon(R.drawable.stat_signal_lte_signal_stacked_secondary_4);
        final Drawable wifi=icon(R.drawable.stat_signal_wifi_signal_4_os17);
        final Drawable body=icon(R.drawable.stat_battery_horizontal_bg);
        final Drawable glyph=icon(R.drawable.stat_charge_normal);
        private Drawable icon(int id){
            return ChargeMark.load(getResources(),id,null);
        }
        final RectF batteryRect=new RectF(0,-7.4f,29.4f,7.4f);
        private void battery(Canvas c,float left){
            int save=c.save();
            c.translate(left,0);
            body.setTint(0xff647a74);ChargeMark.draw(c,body,14.7f,0,16);
            int clip=c.save();c.clipRect(0,-8,18.2f,8);
            body.setTint(0xff32b956);ChargeMark.draw(c,body,14.7f,0,16);
            c.restoreToCount(clip);
            paint.setColor(Color.WHITE);paint.setTextSize(12.4f);paint.setTypeface(Typeface.DEFAULT_BOLD);
            if(!inside.isChecked()||!bolt.inline(c,batteryRect,"67",paint,glyph)){
                c.drawText("67",13.25f-paint.measureText("67")/2,4.4f,paint);
                if(glyph!=null)ChargeMark.draw(c,glyph,37,0,20);
            }
            c.restoreToCount(save);
        }
        Preview(){super(Panel.this);}
        protected void onDraw(Canvas c){
            if(hide==null||merge==null)return;
            boolean cell=scene==2||scene==3||scene>=5,big=cell&&large.isChecked();
            boolean h=hide.isChecked()||big,m=merge.isChecked(),demoVpn=scene==0;
            String gen=switch(scene){case 3->"4G";case 5->"4G+";case 6->"5G+";case 7->"5GA";default->"5G";};
            float k=Math.min(getWidth()/120f,getHeight()/29f);
            c.translate(getWidth()/2f,getHeight()/2f);c.scale(k,k);
            boolean separate=demoVpn&&!m;
            boolean showArrows=!arrows.isChecked()&&(cell||scene==4);
            float end=cell?(big?(gen.length()>2?58:48):22):49;
            c.translate(-(end+6+(inside.isChecked()?29.4f:41.5f)+(showArrows?6:0)+(separate?16:0)-(h?0:4))*.5f,0);
            if(separate){mark.draw(c,h?5:2,0,1.12f,Color.WHITE);c.translate(16,0);}
            paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.FILL);
            ChargeMark.draw(c,bars,11,0,18);
            ChargeMark.draw(c,dots,11,0,18);
            if(!h){
                paint.setTextSize(7.1f);paint.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
                paint.setTextScaleX(8.8f/paint.measureText(gen));
                c.drawText(gen,-4,-2.3f,paint);paint.setTextScaleX(1);
            }
            if(showArrows){
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(6f);c.drawText("↑↓",21.6f,6,paint);
                c.translate(6,0);
            }
            battery(c,end+6);
            if(cell){
                if(big){
                    generation.draw(c,gen,28,0,14.4f,Color.WHITE);
                }
                return;
            }
            c.translate(37.5f,0);
            ChargeMark.draw(c,wifi,1,0,17);
            if(m&&demoVpn)mark.draw(c,8,3.45f,1.15f,Color.WHITE);
        }
    }
}
