package cn.aiexile.iossignal;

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
    private volatile boolean active;
    private volatile String error="";
    private record Entry(int local,String name){}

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

    private void prepare(Context context){
        try{
            if(active||!Protocol.SYSTEM.equals(context.getPackageName()))return;
            Resources host=context.getResources();
            try{
                icons=context.getPackageManager().getResourcesForApplication(module.getModuleApplicationInfo());
            }catch(Exception unavailable){
                icons=context.getPackageManager().getResourcesForApplication(Protocol.APP);
            }
            index(host,R.drawable.class,"drawable","stat_");
            index(host,R.dimen.class,"dimen","");
            index(host,R.string.class,"string","oplus_status_bar_wifi_");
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
        }catch(Throwable failure){error=Match.reason(failure);}
        finally{Log.i(TAG,summary());}
    }

    private void index(Resources host,Class<?> fields,String type,String prefix)throws Exception{
        for(Field field:fields.getFields()){
            String name=field.getName();
            if(field.getType()!=int.class||!name.startsWith(prefix))continue;
            total++;
            int id=host.getIdentifier(name,type,Protocol.SYSTEM);
            int local=field.getInt(null);
            String key=":"+type+"/"+name;
            if(id!=0&&(Protocol.APP+key).equals(icons.getResourceName(local)))
                entries.put(id,new Entry(local,Protocol.SYSTEM+key));
        }
    }

    private Object replacement(Resources host,int id,String method,int density){
        Entry e=entries.get(id);
        // RemoteViews from other apps can reuse exactly the same numeric IDs.
        if(e==null||host==icons||!e.name().equals(host.getResourceName(id)))return null;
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
        if(value!=null)hits.incrementAndGet();
        return value;
    }

    private void route(String method,Class<?>... params)throws Exception{
        module.hook(Resources.class.getMethod(method,params)).intercept(chain->{
            if(active)try{
                int density=method.equals("getDrawableForDensity")?(int)chain.getArg(1):0;
                Object value=replacement((Resources)chain.getThisObject(),(int)chain.getArg(0),method,density);
                if(value!=null)return value;
            }catch(Throwable failure){error=Match.reason(failure);}
            return chain.proceed();
        });
    }

    private void attribute(String method,Class<?>... params)throws Exception{
        module.hook(TypedArray.class.getMethod(method,params)).intercept(chain->{
            if(active)try{
                TypedArray a=(TypedArray)chain.getThisObject();
                int id=a.getResourceId((int)chain.getArg(0),0);
                if(id!=0){
                    Object value=replacement(a.getResources(),id,method,0);
                    if(value!=null)return value;
                }
            }catch(Throwable failure){error=Match.reason(failure);}
            return chain.proceed();
        });
    }

    boolean complete(){return active&&entries.size()==total&&error.isEmpty();}
    String summary(){
        if(!active)return error.isEmpty()?"等待系统界面初始化":"内置图标未加载 · "+error;
        return "图标资源匹配 "+entries.size()+"/"+total+(error.isEmpty()?"":" · 部分读取失败");
    }
    String report(){
        return summary()+"  替换次数="+hits.get()+(active&&!error.isEmpty()?"  "+error:"");
    }
}
