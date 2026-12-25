package io.github.aiexile.iossignal;

import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.util.Log;
import java.util.function.Supplier;
import android.view.View;
import static io.github.aiexile.iossignal.Protocol.AppleFont;

/** Shared by the views in one process. Keep only the last instance of each variable font. */
final class StatusFonts {
    private final Entry network=new Entry(R.font.network_marks), digits=new Entry(R.font.battery_digits);
    private final Entry latin=new Entry(R.font.return_latin);
    private Resources resources;
    private final Supplier<ApplicationInfo> module;

    StatusFonts(Supplier<ApplicationInfo> module){this.module=module;}

    private Resources resources(View host)throws Exception{
        if(resources==null){
            if(module==null)return host.getResources();
            var packages=host.getContext().getPackageManager();
            try{resources=packages.getResourcesForApplication(module.get());}
            catch(Exception unavailable){resources=packages.getResourcesForApplication(Protocol.APP);}
        }
        return resources;
    }

    Typeface face(View host,AppleFont which,int weight){
        if(weight==0)return null;
        return load(host,which==AppleFont.RAT?network:digits,which.name(),weight);
    }
    Typeface returnFace(View host,int weight,boolean apple){
        Typeface face=apple?load(host,latin,"RETURN",weight):null;
        return face!=null?face:Typeface.create(Typeface.SANS_SERIF,weight,false);
    }
    private Typeface load(View host,Entry entry,String which,int weight){
        if(entry.weight!=weight){
            try{
                if(entry.base==null)entry.base=new Font.Builder(resources(host),entry.id).build();
                Font instance=new Font.Builder(entry.base).setFontVariationSettings("'wght' "+weight)
                    .setWeight(weight).build();
                entry.face=new Typeface.CustomFallbackBuilder(new FontFamily.Builder(instance).build())
                    .setStyle(instance.getStyle()).build();
                ModuleLog.event("字体 "+which,"加载成功 请求="+weight+" 实际="+entry.face.getWeight());
            }catch(Exception error){ModuleLog.error("字体加载",error);
                entry.face=null;
                ModuleLog.event("字体 "+which,"加载失败，回退至系统绘制 请求="+weight);
                Log.w("iOS27StatusBar","Failed to load "+which+" weight "+weight,error);
            }
            entry.weight=weight;
        }
        return entry.face;
    }
    String report(int rat,int battery){
        return "制式 "+network.state(rat)+"\n电量 "+digits.state(battery);
    }
    private static final class Entry {
        final int id;
        int weight;
        Font base;
        Typeface face;
        Entry(int id){this.id=id;}
        String state(int requested){
            if(requested==0)return "系统绘制";
            if(requested!=weight)return "请求字重="+requested+" 等待加载";
            return "请求字重="+requested+" "+(face==null?"加载失败，回退系统":LayoutReport.face(face));
        }
    }
}
