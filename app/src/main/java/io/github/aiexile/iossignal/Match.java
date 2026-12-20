package io.github.aiexile.iossignal;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Structural checks only. Do not initialize ROM classes during discovery. */
final class Match {
    static final int TEXT=1, LARGE=2, ARROWS=4, VPN=8, BATTERY=16, ALL=TEXT|LARGE|ARROWS|VPN|BATTERY;
    static final int COUNT=Integer.bitCount(ALL);
    static String status(int mask){
        return mask==0?"未匹配到兼容接口":"系统界面已响应 · 接口匹配 "+Integer.bitCount(mask)+"/"+COUNT;
    }
    static int features(boolean text,boolean rat,boolean mobile,boolean arrows,boolean wifi,boolean vpn,boolean battery){
        return (text?TEXT:0) | (text&&rat&&mobile?LARGE:0) | (arrows?ARROWS:0) | (wifi&&vpn?VPN:0) | (battery?BATTERY:0);
    }
    static Class<?> owner(ClassLoader loader,String path)throws ClassNotFoundException{
        // ColorOS places some Oplus classes in the platform SystemUI namespace.
        try{return Class.forName(path,false,loader);}
        catch(ClassNotFoundException first){
            if(!path.contains(".Oplus")&&!path.endsWith(".StatIconView"))throw first;
            String alternate=path.startsWith("com.android.systemui.")?
                path.replace("com.android.systemui.","com.oplus.systemui."):
                path.replace("com.oplus.systemui.","com.android.systemui.");
            try{return Class.forName(alternate,false,loader);}
            catch(ClassNotFoundException ignored){throw first;}
        }
    }
    static Method instance(Class<?> owner,boolean declared,String name,Class<?> result,Class<?>... args)
            throws NoSuchMethodException {
        Method m=declared?owner.getDeclaredMethod(name,args):owner.getMethod(name,args);
        int flags=m.getModifiers();
        if(Modifier.isStatic(flags)||Modifier.isAbstract(flags)||m.getReturnType()!=result)
            throw new NoSuchMethodException(owner.getName()+"."+name+" requires "+result.getName());
        return m;
    }
    static boolean textShape(String name,String[] p){
        // The Color and first changed mask must stay at indices 2 and 11.
        return (name.equals("NetworkTypeText")||name.startsWith("NetworkTypeText-"))&&p.length==13
            &&p[0].endsWith(".StackedMobileIconViewModel")&&p[1].endsWith(".OplusNetworkTypeTextModel")
            &&"long".equals(p[2])&&"androidx.compose.ui.Modifier".equals(p[3])
            &&"androidx.compose.runtime.Composer".equals(p[10])&&"int".equals(p[11])&&"int".equals(p[12]);
    }
    static Method text(Class<?> owner)throws NoSuchMethodException{
        return compose(owner,false);
    }
    static boolean roamingShape(String name,String[] p){
        return (name.equals("RoamingText")||name.startsWith("RoamingText-"))&&p.length==10
            &&"boolean".equals(p[0])&&p[1].endsWith(".OplusStackedMobileIconViewModel")
            &&"long".equals(p[2])&&"androidx.compose.ui.Modifier".equals(p[3])
            &&p[4].endsWith(".FontFamily")&&p[5].endsWith(".FontWeight")&&p[6].endsWith(".OplusStackedMobileIconDimensions")
            &&"androidx.compose.runtime.Composer".equals(p[7])&&"int".equals(p[8])&&"int".equals(p[9]);
    }
    static Method compose(Class<?> owner,boolean roaming)throws NoSuchMethodException{
        String prefix=roaming?"RoamingText":"NetworkTypeText";
        Method found=null;
        for(Method m:owner.getDeclaredMethods()){
            if(!Modifier.isStatic(m.getModifiers())||m.getReturnType()!=void.class||!m.getName().startsWith(prefix))continue;
            Class<?>[] types=m.getParameterTypes();
            String[] names=new String[types.length];
            for(int i=0;i<names.length;i++)names[i]=types[i].getName();
            if(!(roaming?roamingShape(m.getName(),names):textShape(m.getName(),names)))continue;
            if(found!=null)throw new NoSuchMethodException("ambiguous "+prefix);
            found=m;
        }
        if(found==null)throw new NoSuchMethodException(owner.getName()+"."+prefix+" (Compose)");
        return found;
    }
    static String reason(Throwable e){
        String message=e.getMessage();
        String suffix=(e instanceof ReflectiveOperationException||e instanceof ClassCastException)&&message!=null
            ?" "+message.substring(0,Math.min(165,message.length())):"";
        return e.getClass().getSimpleName()+suffix;
    }
}
