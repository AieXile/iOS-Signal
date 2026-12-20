package io.github.aiexile.iossignal;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import static io.github.aiexile.iossignal.Tuning.Option.*;
import io.github.aiexile.iossignal.Tuning.Option;

/** Keep edits local to the sheet until Apply. Each group resets independently. */
final class Adjustments {
    private final Panel p;
    private final Option[][] groups={{SIZE,WEIGHT,TOP,BOTTOM,LEFT,RIGHT},
        {ALL,SIGNAL,WIFI,BATTERY},{SIGNAL_WIFI,WIFI_BATTERY,SIGNAL_RAT,RAT_BATTERY}};
    private final String[] titles={"时钟自定义","图标大小","图标间距"};
    private final String[] hints={"字号和边距设为默认时跟随系统。字重 400 为常规，700 为粗体。上下边距控制时钟的垂直位置。",
        "整体比例与单项比例相乘。电量数字和充电闪电会随电池一起缩放。",
        "往左拖动缩小间距，往右拖动增大间距。负值会使相邻图标更靠近。"};
    private final String[] tips={"改完字号请统一重启一次系统界面。频繁重启可能触发 LSPosed 安全模式。",
        "轻触预览可切换 Wi-Fi 和 5G，检查不同场景下的图标比例。",
        "轻触预览切换 Wi-Fi 和 5G。调整制式间距时，预览会自动切换到 5G。"};
    private final TextView[] entries=new TextView[3];
    private final LinearLayout[] rows=new LinearLayout[3];
    private boolean enabled;

    Adjustments(Panel p,LinearLayout parent){
        this.p=p;
        LinearLayout box=p.stack(false);
        box.setBackground(p.round(p.card,21));
        p.add(parent,box,-1,12);
        for(int i=0;i<groups.length;i++){
            int index=i;
            if(i>0)p.divider(box,61);
            entries[i]=p.label("",13,p.sub,false);
            rows[i]=p.entry(box,i,titles[i],entries[i],()->edit(index));
        }
        p.divider(box,61);
        p.entry(box,3,"机型预设",p.label("浏览与分享",13,p.sub,false),
            ()->p.startActivity(new android.content.Intent(p,Presets.class)));
    }
    void refresh(boolean scoped){
        enabled=scoped;
        for(int i=0;i<groups.length;i++){
            int count=0;
            for(Option o:groups[i])if(p.tuning.get(o)!=o.initial)count++;
            entries[i].setText(count==0?"默认":count+" 项已调整");
            entries[i].setTextColor(count==0?p.sub:p.ink);
            rows[i].setEnabled(scoped);
            rows[i].setAlpha(scoped?1f:.55f);
        }
    }
    private TextView action(String title,Runnable click){
        TextView v=p.label(title,14,p.ink,true);
        v.setGravity(Gravity.CENTER);v.setBackground(p.round(p.accent,14));
        v.setOnClickListener(b->click.run());
        return v;
    }
    private void edit(int group){
        Dialog dialog=new Dialog(p);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        LinearLayout box=p.stack(false);
        box.setBackground(p.round(p.card,24));
        box.setPadding(p.dp(16),p.dp(16),p.dp(16),p.dp(14));
        LinearLayout head=p.stack(true);head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(p.label(titles[group],20,p.ink,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView help=p.pill("调节说明",13);
        help.setTextColor(p.blue);
        Runnable explain=()->p.prompt(titles[group]+" · 调节说明",hints[group],tips[group],"知道了",null);
        help.setOnClickListener(v->explain.run());
        head.addView(help);p.add(box,head,-1,0);
        Tuning draft=new Tuning();draft.read(p.tuning::get);
        Preview preview=new Preview(p,draft,null);
        preview.scene=group==0?1:p.preview.scene;
        if(group==2)preview.scene=1;
        preview.setBackground(p.round(p.bg,18));
        preview.setOnClickListener(v->{preview.scene=preview.scene==2?1:2;preview.invalidate();});
        p.add(box,preview,62,10);
        ScrollView scroll=new ScrollView(p);
        LinearLayout list=p.stack(false);
        scroll.addView(list);
        box.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        scroll.setVerticalScrollBarEnabled(false);
        Runnable rebuild=()->{
            list.removeAllViews();
            int n=0;
            for(Option o:groups[group]){
                if(n++>0)p.divider(list,0);
                slider(list,o,draft,preview);
            }
        };
        rebuild.run();
        LinearLayout buttons=p.stack(true);
        p.add(box,buttons,46,9);
        TextView reset=action("恢复默认",()->{
            for(Option o:groups[group])draft.set(o,o.initial);
            rebuild.run();preview.invalidate();
        });
        TextView apply=action("应用",()->{
            if(!enabled||p.prefs==null){p.toast("请检查 LSPosed 连接");return;}
            try{
                boolean sizeChanged=group==0&&p.tuning.get(SIZE)!=draft.get(SIZE);
                SharedPreferences.Editor e=p.prefs.edit();
                for(Option o:groups[group])if(p.tuning.get(o)!=draft.get(o))e.putInt(o.key,draft.get(o));
                e.apply();
                for(Option o:groups[group])p.tuning.set(o,draft.get(o));
                refresh(true);p.preview.invalidate();dialog.dismiss();
                if(sizeChanged)Toast.makeText(p,"字号已保存。若未刷新，全部调整完成后再重启一次系统界面。",Toast.LENGTH_LONG).show();
            }catch(RuntimeException error){p.toast("保存失败，请检查 LSPosed 连接");}
        });
        apply.setTextColor(Color.WHITE);apply.setBackground(p.round(0xff1764ed,14));
        for(TextView b:new TextView[]{reset,action("取消",dialog::dismiss),apply}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            if(b!=reset)lp.leftMargin=p.dp(8);
            buttons.addView(b,lp);
        }
        dialog.setContentView(box);
        dialog.show();
        android.graphics.Rect bounds=p.getWindowManager().getCurrentWindowMetrics().getBounds();
        window.setLayout(Math.min(p.dp(420),bounds.width()-p.dp(24)),
            Math.min(p.dp(group==0?614:477),Math.round(bounds.height()*.88f)));
        if(group==0){
            SharedPreferences guides=p.getSharedPreferences("guides",android.content.Context.MODE_PRIVATE);
            if(!guides.getBoolean("clockHelpShown",false)){
                explain.run();
                guides.edit().putBoolean("clockHelpShown",true).apply();
            }
        }
    }
    private void slider(LinearLayout parent,Option o,Tuning draft,Preview preview){
        LinearLayout heading=p.stack(true);heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(p.label(o.title,15,p.ink,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView title=p.pill("",13);
        heading.addView(title);p.add(parent,heading,-1,5);
        LinearLayout controls=p.stack(true);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        p.add(parent,controls,42,0);
        SeekBar bar=new SeekBar(p);
        int step=o==TOP||o==BOTTOM||o==LEFT||o==RIGHT?10:1;
        bar.setMax((o.max-o.min)/step);
        bar.setProgress((draft.get(o)-o.min)/step);
        bar.setContentDescription(o.title);
        bar.setProgressTintList(ColorStateList.valueOf(p.blue));
        bar.setThumbTintList(ColorStateList.valueOf(p.blue));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(p.night?0xff444850:0xffdfe3e9));
        Runnable show=()->{
            int value=draft.get(o);
            title.setText(o.display(value));
            bar.setStateDescription(o.display(value));
        };
        show.run();
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int n,boolean user){
                draft.set(o,o.min+n*step);
                if(o==SIGNAL_RAT||o==RAT_BATTERY)preview.scene=2;
                if(o==SIGNAL_WIFI||o==WIFI_BATTERY||o==WIFI)preview.scene=1;
                show.run();preview.invalidate();
            }
        });
        TextView less=action("−",()->bar.setProgress(bar.getProgress()-1));
        TextView more=action("＋",()->bar.setProgress(bar.getProgress()+1));
        for(TextView stepper:new TextView[]{less,more}){
            stepper.setTextSize(19);stepper.setBackground(p.round(p.bg,15));
        }
        less.setContentDescription("减小"+o.title);more.setContentDescription("增大"+o.title);
        controls.addView(less,p.dp(36),p.dp(34));
        controls.addView(bar,new LinearLayout.LayoutParams(0,-1,1));
        controls.addView(more,p.dp(36),p.dp(34));
    }
}
