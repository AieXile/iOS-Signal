package io.github.aiexile.iossignal;

import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.*;

/** ColorOS 17 non-stacked signal. All mutable display state belongs to one host/SIM. */
final class PlainMobile {
    private final Tuning tuning;
    private final StatusFonts fonts;
    PlainMobile(Tuning tuning,StatusFonts fonts){this.tuning=tuning;this.fonts=fonts;}
    private final Map<ViewGroup,WeakReference<Row>> rows=new WeakHashMap<>();
    private final Map<TextView,String> models=new WeakHashMap<>();
    private final Set<ViewGroup> unsupported=Collections.newSetFromMap(new WeakHashMap<>());
    private boolean hide=true,arrows=true,large;
    private int ratWeight;
    private KeyMark.Generation painter;
    boolean typeSeen,roamSeen,arrowSeen,largeSeen;

    void settings(boolean hide,boolean arrows,boolean large,int ratWeight){
        this.ratWeight=ratWeight;
        this.hide=hide;this.arrows=arrows;this.large=large;
        for(WeakReference<Row> ref:new ArrayList<>(rows.values())){
            Row row=ref.get();
            if(row!=null&&row.host.isAttachedToWindow()){
                row.update();
                row.host.postInvalidateOnAnimation();
            }
        }
    }
    void model(TextView type,String label){
        models.put(type,label);
        ModuleLog.event("单排模型",label);
        type.invalidate();
    }
    String visibleNetwork(){
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.host.isShown())continue;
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
        Row row=row(host);
        if(row!=null||unsupported.contains(host))return row;
        View group=find(host,"mobile_group");
        if(!(group instanceof ViewGroup g)||g.getParent()!=host||!(find(g,"mobile_signal") instanceof ImageView)){
            unsupported.add(host);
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
        final ViewGroup host,group;
        final TextView text;
        final Mask type,icon,roaming,roamingLarge;
        final Mask[] activity;
        final boolean hasArrows;
        boolean compact;
        String label="";
        int reserved;
        private int base;
        boolean drawn;
        private int color;
        Row(ViewGroup host,ViewGroup group){
            this.host=host;this.group=group;
            text=find(group,"mobile_type_text") instanceof TextView t?t:null;
            type=new Mask(text);
            icon=new Mask(image(group,"mobile_type_image"));
            roaming=new Mask(find(group,"mobile_roaming_text") instanceof TextView t?t:null);
            roamingLarge=new Mask(image(group,"mobile_roaming_large"));
            activity=new Mask[]{new Mask(image(group,"data_inout")),new Mask(image(group,"mobile_in")),
                new Mask(image(group,"mobile_out")),new Mask(image(group,"mobile_inout"))};
            boolean found=false;
            for(Mask m:activity)found|=m.view!=null;
            hasArrows=found;
        }
        boolean hasType(){return text!=null||icon.view!=null;}
        boolean hasRoaming(){return roaming.view!=null||roamingLarge.view!=null;}
        boolean canReserve(){
            return text!=null&&group.getLayoutParams() instanceof FrameLayout.LayoutParams
                &&host.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR;
        }
        @Override public void onViewAttachedToWindow(View v){
            host.getViewTreeObserver().addOnPreDrawListener(this);
            mask(false);
            host.postInvalidateOnAnimation();
        }
        @Override public void onViewDetachedFromWindow(View v){
            ViewTreeObserver tree=host.getViewTreeObserver();
            if(tree.isAlive())tree.removeOnPreDrawListener(this);
            compact=drawn=false;
            type.apply(false);icon.apply(false);roaming.apply(false);roamingLarge.apply(false);
            for(Mask m:activity)m.apply(false);
            reserve(0);
        }
        private void mask(boolean replacing){
            type.apply(hide||replacing);icon.apply(hide||replacing);
            roaming.apply(hide);roamingLarge.apply(hide);
            for(Mask m:activity)m.apply(arrows);
        }
        private String current(){
            return large&&canReserve()?network():"";
        }
        private String network(){
            if(!group.isShown()||(!type.present()&&!icon.present()))return "";
            String model=models.get(text);
            if(model!=null&&!model.isEmpty())return model;
            return Protocol.visibleLabel(type.present()?text.getText():icon.view.getContentDescription());
        }
        private void reserve(int width){
            if(!(group.getLayoutParams() instanceof FrameLayout.LayoutParams lp))return;
            int end=lp.getMarginEnd();
            if(reserved==0||end!=base+reserved)base=end;
            reserved=width;
            if(end!=base+width){
                lp.setMarginEnd(base+width);
                group.setLayoutParams(lp);
            }
        }
        void update(){
            try{
                String next=current();
                int tint=text==null?0:text.getCurrentTextColor();
                int width=next.isEmpty()||compact?0:tuning.labelWidth(next,density());
                reserve(width);
                boolean ready=width>0&&host.getWidth()-group.getRight()>=width&&group.getWidth()>0;
                mask(ready);
                if(ready!=drawn||!next.equals(label)||color!=tint){
                    label=next;color=tint;drawn=ready;
                    ModuleLog.event("单排绘制","制式="+next+" 绘制="+ready+" 占位="+width+" 收窄="+compact);
                    host.invalidate();
                }
            }catch(Throwable ignored){ModuleLog.error("单排布局",ignored);mask(false);drawn=false;}
        }
        float density(){return host.getResources().getDisplayMetrics().density;}
        @Override public boolean onPreDraw(){update();return true;}
        void draw(Canvas canvas){
            if(!group.isShown()||group.getWidth()==0||group.getAlpha()==0)return;
            typeSeen|=type.present()||icon.present();
            roamSeen|=roaming.present()||roamingLarge.present();
            for(Mask m:activity)arrowSeen|=m.present()&&m.view.isShown()&&((ImageView)m.view).getDrawable()!=null;
            if(!drawn||reserved==0||compact||host.getWidth()-group.getRight()<reserved)return;
            if(painter==null)painter=new KeyMark.Generation();
            int inset=tuning.labelInset(density());
            painter.drawFitted(canvas,label,group.getRight()+inset,reserved-inset,host.getHeight()*.5f,density(),color,tuning.labelScale(),
                fonts.face(host,Protocol.AppleFont.RAT,ratWeight));
            largeSeen=true;
        }
    }
    int features(int stacked){
        int supported=0;
        boolean active=false;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.group.isShown()||row.group.getWidth()==0||row.group.getAlpha()==0)continue;
            active=true;
            if(row.hasType()&&row.hasRoaming())supported|=Match.TEXT;
            if(row.canReserve())supported|=Match.LARGE;
            if(row.hasArrows)supported|=Match.ARROWS;
        }
        if(!active)for(ViewGroup host:unsupported)if(host.isShown()&&host.getWidth()>0){active=true;break;}
        return active?(stacked&~(Match.TEXT|Match.LARGE|Match.ARROWS))|supported:stacked;
    }
    String paintReport(){return painter==null?"未绘制":painter.report();}
    String report(){
        int active=0,hiddenType=0,hiddenR=0,hiddenArrow=0;
        for(WeakReference<Row> ref:rows.values()){
            Row row=ref.get();
            if(row==null||!row.group.isShown()||row.group.getWidth()==0||row.group.getAlpha()==0)continue;
            active++;
            for(Mask m:new Mask[]{row.type,row.icon})if(m.present()&&m.view.getAlpha()==0)hiddenType++;
            for(Mask m:new Mask[]{row.roaming,row.roamingLarge})if(m.present()&&m.view.getAlpha()==0)hiddenR++;
            for(Mask m:row.activity)if(m.present()&&m.view.isShown()&&m.view.getAlpha()==0&&((ImageView)m.view).getDrawable()!=null)hiddenArrow++;
        }
        return "单排可见组件="+active+"  布局不兼容="+unsupported.size()
            +"\n单排绘制记录  制式="+typeSeen+"  漫游="+roamSeen+"  箭头="+arrowSeen+"  大字="+largeSeen
            +"\n单排当前透明控件  制式="+hiddenType+"  漫游="+hiddenR+"  箭头="+hiddenArrow;
    }
}
