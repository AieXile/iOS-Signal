package io.github.aiexile.iossignal;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import static io.github.aiexile.iossignal.Protocol.ClockSlot;

/** The native location pin can live outside the right-hand StatusIconContainer. */
final class ClockLocation {
    private final TextView clock;
    private final Method slot;
    private final int barId,contentsId,dynamicId,notificationAreaId,locationRes;
    private final int[] xy=new int[2];
    private final Rect empty=new Rect(),bounds=new Rect();
    private Rect originalClip;
    private final IconLayout.Translation translation=new IconLayout.Translation();
    private Field resource;
    private ImageView icon;
    private boolean clipped,inNotifications;

    ClockLocation(TextView clock,Method slot,int contentsId){
        this.clock=clock;
        this.slot=slot;
        this.contentsId=contentsId;
        var r=clock.getResources();
        barId=r.getIdentifier("status_bar","id",Protocol.SYSTEM);
        dynamicId=r.getIdentifier("dynamic_icon_content","id",Protocol.SYSTEM);
        notificationAreaId=r.getIdentifier("notification_icon_area","id",Protocol.SYSTEM);
        locationRes=r.getIdentifier("stat_sys_location","drawable",Protocol.SYSTEM);
        // Plain ImageViews populated by setImageResource have no slot.
        try{
            resource=ImageView.class.getDeclaredField("mResource");
            resource.setAccessible(true);
        }catch(ReflectiveOperationException|RuntimeException unavailable){resource=null;}
    }

    private boolean location(ImageView image){
        try{
            if(slot.getDeclaringClass().isInstance(image)&&"location".equals(slot.invoke(image)))return true;
            return locationRes!=0&&resource!=null&&resource.getInt(image)==locationRes;
        }catch(ReflectiveOperationException|RuntimeException error){
            Protection.Feature.LOCATION.error("识别左侧定位",error);
            return false;
        }
    }

    private ImageView find(View view,int left,int width){
        if(view.getVisibility()!=View.VISIBLE)return null;
        if(view instanceof ImageView image&&image.getDrawable()!=null&&image.getWidth()>0&&location(image)){
            image.getLocationOnScreen(xy);
            if(ClockSlot.onClockSide(xy[0]+image.getWidth()/2,left,width))return image;
        }
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            ImageView hit=find(group.getChildAt(i),left,width);
            if(hit!=null)return hit;
        }
        return null;
    }

    // Only inspect the current phone bar, never the shade, lock screen or privacy chip.
    ImageView locate(){
        if(clock.getLayoutDirection()!=View.LAYOUT_DIRECTION_LTR)return null;
        for(var p=clock.getParent();p instanceof View v;p=v.getParent()){
            if(v.getId()!=contentsId)continue;
            v.getLocationOnScreen(xy);
            int left=xy[0],width=v.getWidth();
            ImageView hit=find(v,left,width);
            if(hit!=null)return hit;
            if(dynamicId!=0&&barId!=0&&v.getParent() instanceof View bar&&bar.getId()==barId){
                View dynamic=bar.findViewById(dynamicId);
                if(dynamic!=null)return find(dynamic,left,width);
            }
            break;
        }
        return null;
    }

    void bind(ImageView next){
        if(icon==next)return;
        if(icon!=null)apply(false,0);
        icon=next;
        inNotifications=false;
        if(icon==null)return;
        for(var p=icon.getParent();p instanceof View v;p=v.getParent()){
            if(v.getId()==contentsId)break;
            if(notificationAreaId!=0&&v.getId()==notificationAreaId){inNotifications=true;break;}
        }
        ModuleLog.event("左侧定位",LayoutReport.key(icon));
    }

    // The ROM may fade a pin or reuse its ImageView without another layout.
    ImageView visiblePin(){
        if(icon==null||!icon.isShown()||icon.getDrawable()==null||!location(icon))return null;
        for(View v=icon;;){
            if(v.getAlpha()<=.001f||v.getScaleX()==0||v.getScaleY()==0)return null;
            if(v.getId()==contentsId||!(v.getParent() instanceof View parent))break;
            v=parent;
        }
        return icon;
    }

    // Preserve the ROM's visibility model and animations. Only undo our own clip.
    void apply(boolean replace,float dy){
        if(icon==null)return;
        boolean hasClip=icon.getClipBounds(bounds);
        if(clipped&&(!hasClip||!bounds.equals(empty)))clipped=false;
        if(replace&&!clipped&&(!hasClip||!bounds.isEmpty())){
            originalClip=hasClip?new Rect(bounds):null;
            icon.setClipBounds(empty);
            clipped=true;
        }else if(!replace&&clipped){
            icon.setClipBounds(originalClip);
            clipped=false;
        }
        translation.move(icon,0,replace||inNotifications?0:dy);
    }
}
