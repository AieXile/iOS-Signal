package cn.aiexile.pui.networktext;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import io.github.libxposed.service.*;

public final class Panel extends Activity {
    private static volatile XposedService service;
    private static java.lang.ref.WeakReference<Panel> active=new java.lang.ref.WeakReference<>(null);
    private static final XposedServiceHelper.OnServiceListener sink=new XposedServiceHelper.OnServiceListener(){
        public void onServiceBind(XposedService s){service=s;update();}
        public void onServiceDied(XposedService s){if(service==s)service=null;update();}
        private void update(){Panel a=active.get();if(a!=null)a.runOnUiThread(()->a.load());}
    };
    private static boolean attached;
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    boolean night;
    int ink,sub,bg,card,green;
    Switch hide,merge,arrows,large;
    TextView status;
    Preview preview;
    boolean loading;
    SharedPreferences prefs;
    private GradientDrawable round(int c,int r){GradientDrawable b=new GradientDrawable();b.setCornerRadius(dp(r));b.setColor(c);return b;}
    private LinearLayout stack(boolean row){
        LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);return l;
    }
    private TextView label(String s,float size,int c,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(c);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setIncludeFontPadding(false);return t;
    }
    private void add(LinearLayout parent,View child,int height,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?-2:dp(height));
        p.topMargin=dp(gap);parent.addView(child,p);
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
            try{prefs.edit().putBoolean(key,on).apply();preview.invalidate();}
            catch(Throwable e){Toast.makeText(this,"未保存，请检查 LSPosed 连接",Toast.LENGTH_SHORT).show();load();}
        });
        add(host,l,-1,9);return b;
    }
    private void load(){
        if(status==null||isDestroyed())return;
        loading=true;
        try{
            XposedService s=service; prefs=s==null?null:s.getRemotePreferences("icons");
            boolean ok=prefs!=null;
            hide.setEnabled(ok);merge.setEnabled(ok);arrows.setEnabled(ok);large.setEnabled(ok);
            arrows.setChecked(!ok||prefs.getBoolean("arrows",true));
            large.setChecked(!ok||prefs.getBoolean("large",true));
            hide.setChecked(!ok||prefs.getBoolean("hide",true));merge.setChecked(!ok||prefs.getBoolean("merge",true));
            boolean scoped=ok&&s.getScope().contains("com.android.systemui");
            status.setText(!ok?"请在 LSPosed 启用本模块":scoped?"已连接 LSPosed  ·  系统界面":"请在 LSPosed 勾选「系统界面」");
            status.setTextColor(scoped?green:night?0xffffc585:0xffa2550c);
            preview.invalidate();
        }catch(Throwable t){status.setText("请检查 LSPosed 服务");}finally{loading=false;}
    }
    @Override protected void onResume(){super.onResume();load();}
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);active=new java.lang.ref.WeakReference<>(this);
        night=(getResources().getConfiguration().uiMode&48)==32;
        ink=night?0xfff1f3f3:0xff17231f;sub=night?0xffa4afae:0xff616c68;
        bg=night?0xff101413:0xfff0f4f2;card=night?0xff1c2220:Color.WHITE;green=night?0xff72d9b6:0xff077657;
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(bg);
        LinearLayout l=stack(false);scroll.addView(l,new ScrollView.LayoutParams(-1,-2));
        l.setOnApplyWindowInsetsListener((v,i)->{Insets s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(20)+s.left,dp(20)+s.top,dp(20)+s.right,dp(20)+s.bottom);return i;});
        add(l,label("PUI 信号助手",30,ink,true),-1,8);
        status=label("",14,green,true);add(l,status,-1,9);
        LinearLayout sheet=stack(false);sheet.setPadding(dp(20),dp(18),dp(20),dp(12));sheet.setBackground(round(0xff102c26,25));
        String[] samples={"Wi-Fi + VPN","Wi-Fi","移动数据 · 5G","移动数据 · 4G","Wi-Fi + 移动数据"};
        TextView sample=label("模拟预览  ·  "+samples[0],13,0xffa9d5c6,false);
        add(sheet,sample,-1,0);
        preview=new Preview();add(sheet,preview,70,3);add(l,sheet,-1,17);
        TextView hint=label("轻触切换网络场景   1 / 5",12,0xffa9d5c6,false);
        hint.setGravity(Gravity.CENTER);add(sheet,hint,-1,0);
        sheet.setOnClickListener(v->{
            preview.scene=(preview.scene+1)%samples.length;
            sample.setText("模拟预览  ·  "+samples[preview.scene]);
            hint.setText("轻触切换网络场景   "+(preview.scene+1)+" / 5");
            preview.invalidate();
        });
        hide=row(l,"隐藏左上角小字","隐藏信号格左上角的 4G / 5G。","hide");
        large=row(l,"纯流量时显示大号制式","仅用移动数据时，在信号右侧显示 4G 或 5G，自动收起小字。","large");
        arrows=row(l,"隐藏流量上下箭头","隐藏移动信号的收发指示。","arrows");
        merge=row(l,"VPN 合并到 Wi-Fi","钥匙随 Wi-Fi 图标变色。未连 Wi-Fi 时不显示 VPN 标记。","merge");
        TextView foot=label("首次启用后需重新加载系统界面。开关只改变图标显示，不会连接或断开网络。",13,sub,false);foot.setLineSpacing(dp(3),1);
        add(l,foot,-1,20);
        setContentView(scroll);
        getWindow().getInsetsController().setSystemBarsAppearance(night?0:8,8);
        if(!attached){attached=true;XposedServiceHelper.registerListener(sink);}
        load();
    }
    final class Preview extends View {
        int scene;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); final KeyMark mark=new KeyMark();
        Preview(){super(Panel.this);}
        protected void onDraw(Canvas c){
            if(hide==null||merge==null)return;
            boolean cell=scene==2||scene==3,big=cell&&large.isChecked();
            boolean h=hide.isChecked()||big,m=merge.isChecked(),demoVpn=scene==0;
            String gen=scene==3?"4G":"5G";
            float k=Math.min(getWidth()/108f,getHeight()/29f);
            c.translate(getWidth()/2f,getHeight()/2f);c.scale(k,k);
            boolean separate=demoVpn&&!m;
            c.translate(-((cell?(big?48:22):49)+(separate?16:0)-(h?0:4))*.5f,0);
            if(separate){mark.draw(c,h?5:2,0,1.12f,Color.WHITE);c.translate(16,0);}
            paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<4;i++){float x=i*5.9f; c.drawRoundRect(x,-3.4f-1.35f*i,x+3.85f,1.6f,2,2,paint);c.drawCircle(x+1.925f,5.55f,1.925f,paint);}
            if(!h){
                paint.setTextSize(7.1f);paint.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
                paint.setTextScaleX(8.8f/paint.measureText(gen));
                c.drawText(gen,-4,-2.3f,paint);paint.setTextScaleX(1);
            }
            if(!arrows.isChecked()&&(cell||scene==4)){
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(6f);c.drawText("↑↓",21.6f,6,paint);
                c.translate(6,0);
            }
            if(cell){
                if(big){
                    paint.setTypeface(Typeface.create(Typeface.DEFAULT,500,false));paint.setTextSize(14.4f);
                    c.drawText(gen,28,-(paint.ascent()+paint.descent())*.5f,paint);
                }
                return;
            }
            c.translate(37.5f,0);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.65f);paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(-12.5f,-6.4f,12.5f,18.6f,226,88,false,paint);c.drawArc(-7.35f,-1.25f,7.35f,13.45f,226,88,false,paint);
            paint.setStyle(Paint.Style.FILL); c.drawArc(-3.35f,3,3.35f,9.7f,222,96,true,paint);
            if(m&&demoVpn)mark.draw(c,8,3.45f,1.15f,Color.WHITE);
        }
    }
}
