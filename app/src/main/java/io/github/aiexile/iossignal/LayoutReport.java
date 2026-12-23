package io.github.aiexile.iossignal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Collect only on request. Do not read labels, content descriptions, tags or image data. */
final class LayoutReport {
    private static final int LIMIT=22000, MAX_VIEWS=2000;
    static final Set<String> ids=Set.of("status_bar","status_bar_contents","clock_for_fake","clock",
        "oplus_qs_clock","qs_footer_clock","notificationIcons","statusIcons","system_icons","quick_qs_status_icons",
        "status_bar_end_side_container_for_fake","status_bar_start_side_content","status_bar_dot","compose_view",
        "notification_icon_area","status_bar_end_side_content","dynamic_icon_group","dynamic_icon_content",
        "system_prompt_view","prompt_view_group","status_bar_start_side_content_for_fake",
        "wifi_group","wifi_combo","wifi_signal","wifi_in","wifi_out","wifi_inout","mobile_combo","mobile_signal",
        "mobile_group","mobile_in","mobile_out","mobile_inout","mobile_type","mobile_type_text","mobile_type_image",
        "mobile_roaming_text","mobile_roaming_large","mobile_roaming","mobile_roaming_updated","mobile_roaming_space",
        "data_inout","data_inout_alone","mobile_type_alone","mobile_type_container","inout_container","battery","batteryRemainingIcon",
        "battery_content","battery_icon_view","battery_charge_icon","battery_percentage_view","battery_charge_reverse");
    static String name(View v){
        if(v.getId()!=View.NO_ID)try{return v.getResources().getResourceEntryName(v.getId());}
        catch(android.content.res.Resources.NotFoundException ignored){}
        return "-";
    }
    static String key(View v){return v.getClass().getSimpleName()+"#"+name(v)+"@"+Integer.toHexString(System.identityHashCode(v));}
    static String face(Typeface f){
        if(f==null)return "默认(null)";
        return (f==Typeface.DEFAULT?"默认":"Typeface")+"@"+Integer.toHexString(System.identityHashCode(f))+
            " 字重="+f.getWeight()+" 斜体="+f.isItalic();
    }
    static String paint(Paint p){
        return face(p.getTypeface())+" 字号="+p.getTextSize()+" 横缩放="+p.getTextScaleX()+
            " 字距="+p.getLetterSpacing()+" 仿粗="+p.isFakeBoldText()+" 颜色=#"+Integer.toHexString(p.getColor());
    }
    private static void describe(View v,StringBuilder out,int[] xy,Rect r){
        v.getLocationOnScreen(xy);
        out.append('\n').append(key(v)).append(" 父=").append(v.getParent() instanceof View parent?key(parent):"-")
            .append(" vis=").append(v.getVisibility()).append(" shown=").append(v.isShown()).append(" α=").append(v.getAlpha())
            .append(" 屏幕=").append(xy[0]).append(',').append(xy[1])
            .append(" 布局=").append(v.getLeft()).append(',').append(v.getTop()).append(' ').append(v.getWidth()).append('x').append(v.getHeight())
            .append(" 测量=").append(v.getMeasuredWidth()).append('x').append(v.getMeasuredHeight())
            .append(" 位移=").append(v.getTranslationX()).append(',').append(v.getTranslationY())
            .append(" 缩放=").append(v.getScaleX()).append(',').append(v.getScaleY())
            .append(" 轴心=").append(v.getPivotX()).append(',').append(v.getPivotY())
            .append(" 内边距=").append(v.getPaddingLeft()).append(',').append(v.getPaddingTop()).append(',').append(v.getPaddingRight()).append(',').append(v.getPaddingBottom())
            .append(" 可见范围=").append(v.getGlobalVisibleRect(r)?r.toShortString():"无");
        ViewGroup.LayoutParams lp=v.getLayoutParams();
        if(lp!=null)out.append(" 参数=").append(lp.width).append('x').append(lp.height);
        if(lp instanceof ViewGroup.MarginLayoutParams m)
            out.append(" 外边距=").append(m.leftMargin).append(',').append(m.topMargin).append(',').append(m.rightMargin).append(',').append(m.bottomMargin);
        if(v instanceof TextView text)out.append(" 字符数=").append(text.length()).append(' ').append(paint(text.getPaint()))
            .append(" 文字色=#").append(Integer.toHexString(text.getCurrentTextColor())).append(" 基线=").append(text.getBaseline());
        if(v instanceof ImageView image){
            Drawable d=image.getDrawable();
            if(d!=null)out.append(" 图像=").append(d.getClass().getSimpleName()).append(' ').append(d.getBounds().toShortString())
                .append(" α=").append(d.getAlpha()).append(" 级别=").append(d.getLevel()).append(" 缩放模式=").append(image.getScaleType());
        }
    }
    static String collect(){
        StringBuilder out=new StringBuilder("状态栏布局 · px · vis 0 显示 / 4 隐藏占位 / 8 隐藏不占位");
        try{
            Class<?> window=Class.forName("android.view.WindowManagerGlobal");
            Object manager=window.getMethod("getInstance").invoke(null);
            Object roots=window.getMethod("getWindowViews").invoke(manager);
            ArrayDeque<View> queue=new ArrayDeque<>();
            if(roots instanceof List<?> list)for(Object obj:list)if(obj instanceof View v)queue.add(v);
            List<View> visible=new ArrayList<>(),other=new ArrayList<>(),icons=new ArrayList<>();
            int budget=MAX_VIEWS;
            while(!queue.isEmpty()&&budget-->0){
                View v=queue.remove();
                String type=v.getClass().getSimpleName();
                if(type.contains("NotificationRow")||type.contains("NotificationStack")||type.contains("RemoteViews"))continue;
                if(type.equals("StatIconView")||type.equals("StatusBarIconView")||type.equals("OplusStatusBarIconView")){
                    if(v.isShown())icons.add(v);
                    else other.add(v);
                }
                else if(ids.contains(name(v))||type.contains("StatusBarWifi")||type.contains("StatusBarMobile")
                        ||type.contains("StatusIconContainer")||type.contains("BatteryMeterView")||type.contains("BindableStatusBar")
                        ||type.contains("NotificationIconContainer")||type.contains("VpnIcon"))
                    (v.isShown()?visible:other).add(v);
                if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount()&&queue.size()<MAX_VIEWS;i++)queue.add(group.getChildAt(i));
            }
            int[] xy=new int[2];Rect r=new Rect();
            out.append(" · 可见控件=").append(visible.size()).append(" 隐藏=").append(other.size()).append(" 可见图标=").append(icons.size());
            if(!queue.isEmpty())out.append("（遍历达到上限）");
            for(List<View> group:List.of(visible,icons,other))for(View v:group){
                if(out.length()>=LIMIT)return out+"\n（布局已截断）";
                try{describe(v,out,xy,r);}catch(RuntimeException e){ModuleLog.error("读取控件",e);}
            }
        }catch(ReflectiveOperationException|RuntimeException e){
            ModuleLog.error("遍历布局",e);
            out.append("\n运行布局不可用 ").append(e.getClass().getSimpleName());
        }
        return out.toString();
    }
}
