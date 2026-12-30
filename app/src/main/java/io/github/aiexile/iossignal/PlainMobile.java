package io.github.aiexile.iossignal;

import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.*;
import static io.github.aiexile.iossignal.Protection.Feature.PLAIN;

/** Non-stacked signal. All mutable display state belongs to one host/SIM. */
final class PlainMobile {
    private final Tuning tuning;
    private final StatusFonts fonts;
    PlainMobile(Tuning tuning,StatusFonts fonts){this.tuning=tuning;this.fonts=fonts;}
    private final Map<ViewGroup,WeakReference<Row>> rows=new WeakHashMap<>();
    private final Map<View,String> models=new WeakHashMap<>();
    boolean imageBinding;
    private final Set<ViewGroup> unsupported=Collections.newSetFromMap(new WeakHashMap<>());
    private boolean hide=true,arrows=true;
    private String disabled="等待设置";
    private int ratWeight;
    private KeyMark.Generation painter;
    boolean typeSeen,roamSeen,arrowSeen,largeSeen;

    void settings(boolean hide,boolean arrows,boolean large,boolean cell,boolean wifi,int ratWeight){
        this.ratWeight=ratWeight;
        this.hide=hide;this.arrows=arrows;
        disabled=!large?"设置关闭":!cell?"未检测到移动数据":wifi?"检测到Wi-Fi":null;
        for(WeakReference<Row> ref:new ArrayList<>(rows.values())){
            Row row=ref.get();
            if(row!=null&&row.host.isAttachedToWindow()){
                row.update();
                row.host.postInvalidateOnAnimation();
            }
        }
    }
    void model(View type,String label){
        if(!label.equals(models.put(type,label)))DisplayHistory.network.add("单排模型@"+
            Integer.toHexString(System.identityHashCode(type))+" → "+(label.isEmpty()?"无":label));
        ModuleLog.event("单排模型",label);
        type.invalidate();
    }
    String visibleNetwork(){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||row.secondary||!row.host.isShown())continue;
            String label=row.network();
            if(!label.isEmpty())return label;
        }
        return "";
    }
    Row row(ViewGroup host){
        WeakReference<Row> ref=rows.get(host);
        return ref==null?null:ref.get();
    }
    Row attach(ViewGroup host){
        if(PLAIN.paused())return null;
        Row row=row(host);
        if(row!=null||unsupported.contains(host))return row;
        View group=find(host,"mobile_group");
        if(!(group instanceof ViewGroup g)||g.getParent()!=host||!(find(g,"mobile_signal") instanceof ImageView)){
            unsupported.add(host);
            DisplayHistory.labels.add("单排布局缺少 mobile_group 或 mobile_signal");
            ModuleLog.event("单排布局","缺少 mobile_group 或 mobile_signal");
            return null;
        }
        row=new Row(host,g);
        rows.put(host,new WeakReference<>(row));
        host.addOnAttachStateChangeListener(row);
        if(host.isAttachedToWindow())row.onViewAttachedToWindow(host);
        return row;
    }
    private static View find(ViewGroup parent,String name){
        int id=parent.getResources().getIdentifier(name,"id",Protocol.SYSTEM);
        return id==0?null:parent.findViewById(id);
    }
    private static ImageView image(ViewGroup parent,String name){
        return find(parent,name) instanceof ImageView v?v:null;
    }
    // Preserve visibility, text, drawables and accessibility. Restore only alpha we changed.
    static final class Mask {
        final View view;
        float saved=Float.NaN;
        Mask(View view){this.view=view;}
        boolean present(){return view!=null&&view.getVisibility()==View.VISIBLE;}
        void apply(boolean blank){
            if(view==null)return;
            float alpha=view.getAlpha();
            if(blank){
                if(alpha!=0){saved=alpha;view.setAlpha(0);}
            }else if(!Float.isNaN(saved)){
                if(alpha==0)view.setAlpha(saved);
                saved=Float.NaN;
            }
        }
    }
    final class Row implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        final DisplayHistory.Track pre,drawTrace;
        final ViewGroup host,group;
        final ImageView signal;
        final Mask secondaryMask;
        boolean secondary;
        final TextView text;
        final Mask type,icon,alone,roaming,roamingLarge;
        final Mask[] activity;
        final boolean hasArrows;
        boolean compact;
        String label="";
        int reserved;
        private int base;
        private final Protection.Layout changes=new Protection.Layout();
        boolean drawn;
        private int color;
        Row(ViewGroup host,ViewGroup group){
            pre=new DisplayHistory.Track("单排预绘制",host);
            drawTrace=new DisplayHistory.Track("单排绘制",host);
            this.host=host;this.group=group;
            signal=image(group,"mobile_signal");
            secondaryMask=new Mask(group);
            text=find(group,"mobile_type_text") instanceof TextView t?t:null;
            type=new Mask(text);
            ImageView typeImage=image(group,"mobile_type_image");
            icon=new Mask(typeImage!=null?typeImage:image(group,"mobile_type"));
            alone=new Mask(image(group,"mobile_type_alone"));
            roaming=new Mask(find(group,"mobile_roaming_text") instanceof TextView t?t:image(group,"mobile_roaming"));
            roamingLarge=new Mask(image(group,"mobile_roaming_large"));
            activity=new Mask[]{new Mask(image(group,"data_inout")),new Mask(image(group,"mobile_in")),
                new Mask(image(group,"mobile_out")),new Mask(image(group,"mobile_inout")),
                new Mask(image(group,"data_inout_alone"))};
            boolean found=false;
            for(Mask m:activity)found|=m.view!=null;
            hasArrows=found;
        }
        boolean hasType(){return text!=null||icon.view!=null||alone.view!=null;}
        boolean hasRoaming(){return roaming.view!=null||roamingLarge.view!=null;}
        boolean canReserve(){
            return (text!=null||imageBinding&&hasType())&&group.getLayoutParams() instanceof FrameLayout.LayoutParams
                &&host.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR;
        }
        @Override public void onViewAttachedToWindow(View v){
            if(PLAIN.paused())return;
            host.getViewTreeObserver().addOnPreDrawListener(this);
            mask(false);
            host.postInvalidateOnAnimation();
        }
        @Override public void onViewDetachedFromWindow(View v){
            ViewTreeObserver tree=host.getViewTreeObserver();
            if(tree.isAlive())tree.removeOnPreDrawListener(this);
            compact=drawn=false;
            secondary=false;
            secondaryMask.apply(false);
            pre.record(PLAIN.paused()?"保护暂停":"宿主移除",label,0,0,0);
            drawTrace.record("停止绘制",label,0,0,0);
            type.apply(false);icon.apply(false);alone.apply(false);roaming.apply(false);roamingLarge.apply(false);
            for(Mask m:activity)m.apply(false);
            reserve(0);
        }
        void secondary(boolean hidden){
            secondaryMask.apply(hidden);
            if(secondary==hidden)return;
            secondary=hidden;
            update();
            host.invalidate();
        }
        private void mask(boolean replacing){
            type.apply(hide||replacing);icon.apply(hide||replacing);alone.apply(hide||replacing);
            roaming.apply(hide);roamingLarge.apply(hide);
            for(Mask m:activity)m.apply(arrows);
        }
        private ImageView activeImage(){
            if(icon.present()&&icon.view.isShown()&&((ImageView)icon.view).getDrawable()!=null)return (ImageView)icon.view;
            return alone.present()&&alone.view.isShown()&&((ImageView)alone.view).getDrawable()!=null?(ImageView)alone.view:null;
        }
        boolean hasNetwork(){return type.present()||activeImage()!=null;}
        private String network(){
            ImageView image=activeImage();
            if(!group.isShown()||(!type.present()&&image==null))return "";
            String model=models.get(text!=null?text:image);
            if(model!=null&&!model.isEmpty())return model;
            return Protocol.visibleLabel(type.present()?text.getText():image.getContentDescription());
        }
        private int tint(){
            if(text!=null)return text.getCurrentTextColor();
            ImageView image=activeImage();
            if(image==null)return 0;
            var colors=image.getImageTintList();
            return colors==null?android.graphics.Color.WHITE:colors.getColorForState(image.getDrawableState(),colors.getDefaultColor());
        }
        private void reserve(int width){
            if(!(group.getLayoutParams() instanceof FrameLayout.LayoutParams lp))return;
            int end=lp.getMarginEnd();
            if(reserved==0||end!=base+reserved)base=end;
            reserved=width;
            if(end!=base+width){
                changes.changed(PLAIN);
                lp.setMarginEnd(base+width);
                group.setLayoutParams(lp);
            }
        }
        void update(){
            try{
                if(PLAIN.paused()){
                    onViewDetachedFromWindow(host);
                    return;
                }
                String reason=secondary?"堆叠副卡":disabled;
                if(reason==null&&!canReserve())reason="布局或接口不匹配";
                String next=reason==null?network():"";
                int tint=next.isEmpty()?0:tint();
                int width=next.isEmpty()||compact?0:tuning.labelWidth(next,density());
                reserve(width);
                int room=host.getWidth()-group.getRight();
                boolean ready=width>0&&room>=width&&group.getWidth()>0;
                mask(ready);
                if(reason==null)reason=!group.isShown()?"内容隐藏":next.isEmpty()?
                    (!type.present()&&activeImage()==null?"原制式不可见":"制式为空或不支持"):
                    compact?"流体云收窄":group.getWidth()==0?"信号宽度为零":!ready?"宽度不足":
                    group.getAlpha()==0||host.getAlpha()==0?"就绪但透明":"就绪";
                if(pre.record(reason,next,room,width,reserved))drawTrace.reset();
                if(ready!=drawn||!next.equals(label)||color!=tint){
                    label=next;color=tint;drawn=ready;
                    ModuleLog.event("单排绘制","制式="+next+" 预绘制条件="+ready+" 占位="+width+" 收窄="+compact);
                    host.invalidate();
                }
            }catch(Throwable ignored){
                PLAIN.error("单排布局",ignored);
                drawn=false;
                try{
                    if(PLAIN.paused())onViewDetachedFromWindow(host);
                    else {mask(false);reserve(0);}
                }catch(RuntimeException e){ModuleLog.error("恢复单排布局",e);}
            }
        }
        float density(){return host.getResources().getDisplayMetrics().density;}
        @Override public boolean onPreDraw(){update();return true;}
        void draw(Canvas canvas){
            int room=host.getWidth()-group.getRight();
            String reason=PLAIN.paused()?"保护暂停":!group.isShown()?"内容隐藏":
                group.getWidth()==0?"信号宽度为零":group.getAlpha()==0?"信号透明":null;
            if(reason!=null){drawTrace.record(reason,label,room,reserved,reserved);return;}
            typeSeen|=type.present()||icon.present()||alone.present();
            roamSeen|=roaming.present()||roamingLarge.present();
            for(Mask m:activity)arrowSeen|=m.present()&&m.view.isShown()&&((ImageView)m.view).getDrawable()!=null;
            reason=compact?"流体云收窄":room<reserved?"宽度不足":!drawn?"预绘制未就绪":reserved==0?"未预留":null;
            if(reason!=null){drawTrace.record(reason,label,room,reserved,reserved);return;}
            if(painter==null)painter=new KeyMark.Generation();
            int inset=tuning.labelInset(density());
            boolean submitted=painter.drawFitted(canvas,label,group.getRight()+inset,reserved-inset,host.getHeight()*.5f,density(),color,tuning.labelScale(),
                fonts.face(host,Protocol.AppleFont.RAT,ratWeight));
            drawTrace.drawn(submitted,canvas,host,group.getRight()+inset,reserved-inset,color,label,room,reserved,reserved);
            largeSeen|=submitted;
        }
    }
    int features(int stacked,boolean colorOs16){
        int supported=0;
        boolean active=false;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null)continue;
            // A masked SIM or a transient cloud animation can hide a valid image layout.
            if(colorOs16){
                if(!row.group.isAttachedToWindow()||row.group.getParent()!=row.host)continue;
            }else if(!row.group.isShown()||row.group.getWidth()==0||row.group.getAlpha()==0)continue;
            active=true;
            if(row.hasType()&&row.hasRoaming())supported|=Match.TEXT;
            if(row.canReserve())supported|=Match.LARGE;
            if(row.hasArrows)supported|=Match.ARROWS;
        }
        if(!active)for(ViewGroup host:unsupported)if(host.isShown()&&host.getWidth()>0){active=true;break;}
        return active?(stacked&~(Match.TEXT|Match.LARGE|Match.ARROWS))|supported:stacked;
    }
    String paintReport(){return painter==null?"未绘制":painter.report();}
    void appendLatest(StringBuilder out,java.text.SimpleDateFormat format){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.host.isAttachedToWindow())continue;
            row.pre.appendLatest(out,format);
            row.drawTrace.appendLatest(out,format);
        }
    }
    String report(){
        int active=0,hiddenType=0,hiddenR=0,hiddenArrow=0;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.group.isShown()||row.group.getWidth()==0||row.group.getAlpha()==0)continue;
            active++;
            for(Mask m:new Mask[]{row.type,row.icon,row.alone})if(m.present()&&m.view.getAlpha()==0)hiddenType++;
            for(Mask m:new Mask[]{row.roaming,row.roamingLarge})if(m.present()&&m.view.getAlpha()==0)hiddenR++;
            for(Mask m:row.activity)if(m.present()&&m.view.isShown()&&m.view.getAlpha()==0&&((ImageView)m.view).getDrawable()!=null)hiddenArrow++;
        }
        return "单排可见组件="+active+"  布局不兼容="+unsupported.size()
            +"\n单排绘制记录  制式="+typeSeen+"  漫游="+roamSeen+"  箭头="+arrowSeen+"  大字="+largeSeen
            +"\n单排当前透明控件  制式="+hiddenType+"  漫游="+hiddenR+"  箭头="+hiddenArrow;
    }
}
