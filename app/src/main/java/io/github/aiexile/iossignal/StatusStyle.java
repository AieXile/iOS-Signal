package io.github.aiexile.iossignal;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.util.Log;
import android.util.SparseArray;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

/** Resolve only named SystemUI resources. The host and module have separate ID spaces. */
final class StatusStyle {
    private final XposedInterface module;
    private static final String TAG="iOS27StatusBar";
    private final SparseArray<Entry> entries=new SparseArray<>();
    private final AtomicInteger hits=new AtomicInteger();
    private Resources icons;
    private int total;
    private boolean imageTypes;
    private volatile boolean active;
    private volatile String error="";
    private record Entry(int local,String name,AtomicInteger replacements){
        Entry(int local,String name){this(local,name,new AtomicInteger());}
    }

    StatusStyle(XposedInterface module){this.module=module;}

    void start()throws Exception{
        // PackageReady normally precedes Application.attach. Install before UI inflation.
        try{
            Application app=(Application)Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication").invoke(null);
            if(app!=null){prepare(app);return;}
        }catch(ReflectiveOperationException|SecurityException ignored){}
        try{
            module.hook(Application.class.getDeclaredMethod("attach",Context.class)).intercept(chain->{
                prepare((Context)chain.getArg(0));
                return chain.proceed();
            });
        }catch(Throwable unavailable){
            module.hook(Instrumentation.class.getMethod("callApplicationOnCreate",Application.class)).intercept(chain->{
                prepare((Application)chain.getArg(0));
                return chain.proceed();
            });
        }
    }

    void prepare(Context context){
        try{
            if(active||!Protocol.SYSTEM.equals(context.getPackageName()))return;
            Resources host=context.getResources();
            try{
                icons=context.getPackageManager().getResourcesForApplication(module.getModuleApplicationInfo());
            }catch(Exception unavailable){
                icons=context.getPackageManager().getResourcesForApplication(Protocol.APP);
            }
            imageTypes=host.getIdentifier("mobile_type","id",Protocol.SYSTEM)!=0
                &&host.getIdentifier("mobile_roaming","id",Protocol.SYSTEM)!=0
                &&host.getIdentifier("mobile_type_text","id",Protocol.SYSTEM)==0;
            index(host,R.drawable.class,"drawable","stat_");
            index(host,R.dimen.class,"dimen","");
            index(host,R.string.class,"string","oplus_status_bar_wifi_");
            indexFallbacks(host);
            if(entries.size()==0){error="未找到同名资源";return;}
            // Keep all callbacks dormant until the complete set is registered.
            route("getDrawable",int.class,Resources.Theme.class);
            route("getDrawableForDensity",int.class,int.class,Resources.Theme.class);
            route("getXml",int.class); // Compose vectorResource
            route("getDimension",int.class);
            route("getDimensionPixelSize",int.class);
            route("getDimensionPixelOffset",int.class);
            route("getText",int.class);
            route("getString",int.class);
            // XML layouts obtain dimensions and src drawables via TypedArray.
            attribute("getDrawable",int.class);
            attribute("getDimension",int.class,float.class);
            attribute("getDimensionPixelSize",int.class,int.class);
            attribute("getDimensionPixelOffset",int.class,int.class);
            attribute("getLayoutDimension",int.class,int.class);
            attribute("getLayoutDimension",int.class,String.class);
            active=true;
        }catch(Throwable failure){ModuleLog.error("图标资源初始化",failure);error=Match.reason(failure);}
        finally{ModuleLog.event("内置图标",summary());Log.i(TAG,summary());}
    }

    private void index(Resources host,Class<?> fields,String type,String prefix)throws Exception{
        for(Field field:fields.getFields()){
            String name=field.getName();
            if(field.getType()!=int.class||!name.startsWith(prefix))continue;
            String target=name;
            if(imageTypes){
                // Keep the real type and roaming drawables. PlainMobile masks them
                // reversibly, even when the user toggles small text without restarting.
                if(name.startsWith("stat_signal_connected_")||name.startsWith("stat_sys_data_fully_connected_")
                    ||name.equals("stat_signal_roma_lte")||name.equals("stat_signal_soft_roma_lte"))continue;
                // This layout has image badges and independent SIMs, no stacked slots.
                if(name.contains("_signal_stacked_")||name.equals("stat_signal_wifi_double_os17")
                    ||name.startsWith("oplus_status_bar_wifi_")||name.equals("status_bar_wifi_left_text_margin_end"))continue;
                if(name.endsWith("_os17"))target=name.substring(0,name.length()-5);
            }
            total++;
            int id=host.getIdentifier(target,type,Protocol.SYSTEM);
            int local=field.getInt(null);
            String key=":"+type+"/"+name;
            if(id!=0&&(Protocol.APP+key).equals(icons.getResourceName(local)))
                entries.put(id,new Entry(local,Protocol.SYSTEM+":"+type+"/"+target));
        }
    }

    // Additional ColorOS names vary by ROM. An absent alternative is not a failed match.
    private void alias(Resources host,String name,int local){
        int id=host.getIdentifier(name,"drawable",Protocol.SYSTEM);
        if(id==0||entries.get(id)!=null)return;
        entries.put(id,new Entry(local,Protocol.SYSTEM+":drawable/"+name));
        total++;
    }
    private void indexFallbacks(Resources host){
        for(String name:new String[]{"stat_sys_signal_null","stat_signal_noservice_lte",
            "stat_signal_noservice_lte_os17","stat_signal_soft_noservice","stat_signal_soft_noservice_os17"})
            alias(host,name,R.drawable.stat_signal_signal_null_lte);
        alias(host,"stat_signal_soft_signal_stacked_primary_noservice",R.drawable.stat_signal_lte_signal_stacked_primary_noservice);
        int[] single={R.drawable.stat_signal_signal_lte_single_0_os17,R.drawable.stat_signal_signal_lte_single_1_os17,R.drawable.stat_signal_signal_lte_single_2_os17,R.drawable.stat_signal_signal_lte_single_3_os17,R.drawable.stat_signal_signal_lte_single_4_os17};
        int[] top={R.drawable.stat_signal_lte_signal_stacked_primary_0,R.drawable.stat_signal_lte_signal_stacked_primary_1,R.drawable.stat_signal_lte_signal_stacked_primary_2,R.drawable.stat_signal_lte_signal_stacked_primary_3,R.drawable.stat_signal_lte_signal_stacked_primary_4};
        int[] bottom={R.drawable.stat_signal_lte_signal_stacked_secondary_0,R.drawable.stat_signal_lte_signal_stacked_secondary_1,R.drawable.stat_signal_lte_signal_stacked_secondary_2,R.drawable.stat_signal_lte_signal_stacked_secondary_3,R.drawable.stat_signal_lte_signal_stacked_secondary_4};
        int[] wifi={R.drawable.stat_signal_wifi_signal_0_os17,R.drawable.stat_signal_wifi_signal_1_os17,R.drawable.stat_signal_wifi_signal_2_os17,R.drawable.stat_signal_wifi_signal_3_os17,R.drawable.stat_signal_wifi_signal_4_os17};
        for(int n=0;n<=4;n++){
            alias(host,"stat_signal_signal_lte_single_"+n,single[n]);
            alias(host,"stat_signal_wifi_signal_"+n,wifi[n]);
            alias(host,"stat_signal_soft_signal_stacked_primary_"+n,top[n]);
            alias(host,"stat_signal_"+(n==0?"single":"signal")+"_stacked_novoice_"+n,top[n]);
            alias(host,"stat_signal_single_stacked_novoice_secondary_"+n,bottom[n]);
            for(String suffix:new String[]{"","_os17"}){
                alias(host,"stat_signal_soft_signal_"+n+suffix,single[n]);
                alias(host,"stat_signal_"+(n==0?"single":"signal")+"_novoice_"+n+suffix,single[n]);
            }
            for(String suffix:new String[]{"","_fully"}){
                alias(host,"stat_sys_signal_"+n+suffix,single[n]);
                alias(host,"stat_sys_signal_soft_signal_"+n+suffix,single[n]);
            }
        }
        for(int n=0;n<=5;n++){
            int local=single[Math.round(n*4f/5f)];
            alias(host,"stat_sys_signal_5_bar_"+n,local);
            alias(host,"stat_sys_signal_5_bar_"+n+"_fully",local);
            alias(host,"stat_sys_signal_soft_5_bar_signal_"+n,local);
        }
    }

    private Object replacement(Resources host,int id,String method,int density){
        Entry e=entries.get(id);
        // RemoteViews from other apps can reuse exactly the same numeric IDs.
        if(e==null||host==icons)return null;
        try{if(!e.name().equals(host.getResourceName(id)))return null;}
        catch(Resources.NotFoundException foreignResources){return null;}
        int local=e.local();
        Object value=switch(method){
            case "getDrawable","getDrawableForDensity" -> icons.getDrawableForDensity(local,density,null);
            case "getXml" -> icons.getXml(local);
            case "getDimension" -> icons.getDimension(local);
            case "getDimensionPixelOffset" -> icons.getDimensionPixelOffset(local);
            case "getDimensionPixelSize","getLayoutDimension" -> icons.getDimensionPixelSize(local);
            case "getText","getString" -> icons.getString(local);
            default -> null;
        };
        if(value!=null){
            e.replacements().incrementAndGet();
            if(hits.incrementAndGet()==1)ModuleLog.event("资源替换","首次命中 "+method);
        }
        return value;
    }

    private void route(String method,Class<?>... params)throws Exception{
        module.hook(Resources.class.getMethod(method,params)).intercept(chain->{
            if(active&&!Protection.Feature.STYLE.paused())try{
                int density=method.equals("getDrawableForDensity")?(int)chain.getArg(1):0;
                Object value=replacement((Resources)chain.getThisObject(),(int)chain.getArg(0),method,density);
                if(value!=null)return value;
            }catch(Throwable failure){Protection.Feature.STYLE.error("资源替换",failure);error=Match.reason(failure);}
            return chain.proceed();
        });
    }

    private void attribute(String method,Class<?>... params)throws Exception{
        module.hook(TypedArray.class.getMethod(method,params)).intercept(chain->{
            if(active&&!Protection.Feature.STYLE.paused())try{
                TypedArray a=(TypedArray)chain.getThisObject();
                int id=a.getResourceId((int)chain.getArg(0),0);
                if(id!=0){
                    Object value=replacement(a.getResources(),id,method,0);
                    if(value!=null)return value;
                }
            }catch(Throwable failure){Protection.Feature.STYLE.error("布局资源替换",failure);error=Match.reason(failure);}
            return chain.proceed();
        });
    }

    boolean complete(){return active&&!Protection.Feature.STYLE.paused()&&entries.size()==total&&error.isEmpty();}
    String summary(){
        if(!active)return error.isEmpty()?"等待系统界面初始化":"内置图标未加载 · "+error;
        return "图标资源匹配 "+entries.size()+"/"+total+(error.isEmpty()?"":" · 部分读取失败");
    }
    String usage(){
        if(!active)return summary();
        StringBuilder out=new StringBuilder("资源替换次数 · 当前进程累计，仅列已命中");
        for(int i=0;i<entries.size();i++){
            Entry entry=entries.valueAt(i);
            int count=entry.replacements().get();
            if(count!=0)out.append('\n').append(entry.name().substring(Protocol.SYSTEM.length()+1)).append(" ×").append(count);
        }
        return out.toString();
    }
    String report(){
        return summary()+(imageTypes?"  图片制式布局":"")+"  替换次数="+hits.get()+(active&&!error.isEmpty()?"  "+error:"");
    }
}
