package cn.aiexile.pui.networktext;

import java.util.*;
import java.util.zip.*;
import java.io.*;

public class Check {
    public static void main(String[] args)throws Exception{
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
        for(String key:new String[]{"getActivityIndicatorIconResId()I","NetworkTypeText-","isVpnEnabled()Z","getVisibleState()I"}){
            if(!text.contains(key))throw new AssertionError(key);
        }
        for(String name:List.of("FiveGA","NR5GPlus","FourGPlus"))if(!models.contains(name))throw new AssertionError(name);
        System.out.println(count+" dex files, "+models.size()+" models, "+names.size()+" candidate classes");
    }
}
