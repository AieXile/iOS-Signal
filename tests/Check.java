package cn.aiexile.iossignal;

import java.util.*;
import java.util.zip.*;
import java.io.*;

public class Check {
    public int getIcon(){return 1;}
    public static int staticIcon(){return 2;}
    public abstract static class Abstract {public abstract int getIcon();}
    private static void reject(Class<?> owner,String name,Class<?> result,Class<?>... args)throws Exception{
        try{Match.instance(owner,true,name,result,args);throw new AssertionError(name);}
        catch(NoSuchMethodException expected){}
    }
    private static void matching()throws Exception{
        Match.instance(Check.class,true,"getIcon",int.class);
        reject(Check.class,"getIcon",boolean.class);
        reject(Check.class,"getIcon",int.class,int.class);
        reject(Check.class,"staticIcon",int.class);
        reject(Abstract.class,"getIcon",int.class);
        reject(Check.class,"removed",int.class);
        for(int i=0;i<64;i++){
            int mask=Match.features((i&1)!=0,(i&2)!=0,(i&4)!=0,(i&8)!=0,(i&16)!=0,(i&32)!=0);
            int expected=(i&1)|((i&7)==7?2:0)|((i&8)>>1)|((i&48)==48?8:0);
            if(mask!=expected)throw new AssertionError("feature combination "+i);
        }
        System.out.println("64 feature combinations and 6 method checks passed");
    }
    private static void compose(String dex){
        int index=dex.indexOf("NetworkTypeText-"),start=dex.indexOf('(',index),end=dex.indexOf(')',start);
        String name=dex.substring(index,start);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("L[^;]+;|J|I").matcher(dex.substring(start+1,end));
        List<String> types=new ArrayList<>();
        while(m.find()){
            String t=m.group();
            types.add(t.equals("J")?"long":t.equals("I")?"int":t.substring(1,t.length()-1).replace('/','.'));
        }
        String[] p=types.toArray(new String[0]);
        if(!Match.textShape(name,p)||!Match.textShape("NetworkTypeText-newHash",p)
                ||Match.textShape("Unrelated",p)||Match.textShape(name,Arrays.copyOf(p,12)))
            throw new AssertionError(name+types);
        for(int position:new int[]{0,1,2,3,10,11,12}){
            String[] modified=p.clone();modified[position]="incompatible";
            if(Match.textShape(name,modified))throw new AssertionError("parameter "+position);
        }
        System.out.println("Verified "+name+" and rejected incompatible shapes");
    }
    public static void main(String[] args)throws Exception{
        matching();
        for(String[] sample:new String[][]{{"FiveGA","5GA"},{"NR5GPlus","5G+"},{"FiveGPlus","5G+"},
                {"FourGPlus","4G+"},{"LTEPlus","4G+"},{"LTE","4G"},{"NR5G","5G"},{"Unknown",""},{"ThreeG",""}}){
            if(!Protocol.label(sample[0]).equals(sample[1]))throw new AssertionError(sample[0]);
        }
        System.out.println("9 label checks passed");
        if(args.length==0)return;
        Map<String,String> names=new TreeMap<>(); Set<String> models=new TreeSet<>();
        int count=0;
        try(ZipFile z=new ZipFile(args[0])){
            for(ZipEntry e:Collections.list(z.entries())){
                if(!e.getName().matches("classes[0-9]*\\.dex"))continue;
                try(InputStream in=z.getInputStream(e)){new Survey.Dex(in.readAllBytes()).index(names,models);count++;}
            }
        }
        String text=String.join("\n",names.values());
        compose(text);
        for(String key:new String[]{"getActivityIndicatorIconResId()I","NetworkTypeText-","isVpnEnabled()Z","getVisibleState()I"}){
            if(!text.contains(key))throw new AssertionError(key);
        }
        for(String name:List.of("FiveGA","NR5GPlus","FourGPlus"))if(!models.contains(name))throw new AssertionError(name);
        System.out.println(count+" dex files, "+models.size()+" models, "+names.size()+" candidate classes");
    }
}
