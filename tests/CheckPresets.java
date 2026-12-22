package io.github.aiexile.iossignal;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import static io.github.aiexile.iossignal.Tuning.Option.*;

public class CheckPresets {
    static void rejects(String json)throws Exception{
        try{Preset.file(json);throw new AssertionError("accepted invalid input");}
        catch(JSONException expected){}
    }
    public static void main(String[] args)throws Exception{
        Preset sample=new Preset("时钟测试","测试者","PLZ110","ColorOS 17",560);
        sample.market="一加 15T";
        sample.values.put(SIZE,150);sample.values.put(LEFT,80);
        String json=sample.json().toString(2);
        if(!"一加 15T".equals(Preset.file(json).market))throw new AssertionError("market round trip");
        sample.settings.put("style",true);
        sample.settings.put("clock_slots",9);
        sample.settings.put(Protocol.CUSTOM,"HEART");
        sample.settings.put("handle_bottom_tenths",22);
        String extended=sample.json().toString(2);
        Preset extendedCopy=Preset.file(extended);
        if(extendedCopy.settingCount()!=4||!"已选 2 项".equals(Preset.settingText("clock_slots",extendedCopy.settings.get("clock_slots")))
                ||!extendedCopy.settings.equals(sample.settings))throw new AssertionError("extended settings round trip");
        JSONObject publicCopy=sample.submission(true,true,"测试","星河");
        if(!publicCopy.has("settings")||publicCopy.getInt("schema")!=2)throw new AssertionError("community keeps settings");
        if(Preset.file(publicCopy.toString()).settingCount()!=4)throw new AssertionError("public settings missing");
        sample.settings.clear();
        JSONObject legacy=sample.json();
        legacy.remove("market");
        if(!Preset.file(legacy.toString()).market.isEmpty())throw new AssertionError("legacy");
        rejects(sample.json().put("market","bad\nname").toString());
        Tuning before=new Tuning();
        before.set(SIGNAL_WIFI,-12);before.set(BATTERY,113);before.set(WEIGHT,700);
        Tuning next=Preset.file(json).merged(before);
        if(next.get(SIZE)!=150||next.get(LEFT)!=80||next.get(WEIGHT)!=700||
            next.get(SIGNAL_WIFI)!=-12||next.get(BATTERY)!=113||before.get(SIZE)!=0)
            throw new AssertionError("partial merge");
        Preset backup=new Preset("测试","测试者","PLZ110","ColorOS 17",560);
        for(Tuning.Option o:Tuning.Option.values())backup.values.put(o,before.get(o));
        Tuning restored=Preset.catalog(Preset.encode(List.of(backup,sample))).get(0).merged(next);
        for(Tuning.Option o:Tuning.Option.values())if(restored.get(o)!=before.get(o))
            throw new AssertionError("rollback "+o);
        for(String key:List.of("SIZE","ROOT","hide","ALL","LEFT","SIGNAL_WIFI")){
            JSONObject data=sample.json();
            data.getJSONObject("values").put(key,key.equals("LEFT")?1:9999);
            rejects(data.toString());
        }
        rejects(sample.json().put("schema",2).put("settings",new JSONObject()).toString());
        rejects(sample.json().put("dpi",-1).toString());
        rejects(sample.json().put("values",new JSONObject()).toString());
        rejects(sample.json().put("author","x\ny").toString());
        Preset.file(sample.json().put("name","{ } [ ] \" / #").toString());
        rejects(" ".repeat(Preset.FILE_LIMIT)+json);
        rejects(json+"{}");rejects("[".repeat(2000));
        try{Preset.read(new ByteArrayInputStream(new byte[16385]),Preset.FILE_LIMIT);throw new AssertionError();}
        catch(IOException expected){}
        Preset copy=Preset.file(json);
        List<Preset> stars=Preset.legacyFavorites(List.of(copy,backup),List.of(sample),List.of());
        if(!sample.in(stars)||backup.in(stars)||stars.size()!=1)throw new AssertionError("legacy favorites");
        stars=Preset.catalog(Preset.encode(stars));
        if(!copy.in(stars)||!stars.removeIf(sample::sameAs)||sample.in(stars))throw new AssertionError("unstar");
        copy.values.put(LEFT,90);
        if(copy.sameAs(sample))throw new AssertionError("same title, different values");
        if(Preset.legacyFavorites(List.of(backup),List.of(),List.of(backup)).size()!=1)
            throw new AssertionError("legacy backup");
        String cached=Preset.encode(List.of(sample));
        try{cached=Preset.encode(Preset.catalog("[{}]"));throw new AssertionError();}
        catch(JSONException expected){}
        if(Preset.catalog(cached).size()!=1)throw new AssertionError("cache");
        Preset.catalog(Files.readString(Path.of("presets/index.json")));
        for(String word:List.of("傻_逼","Ｎ.ＭＳＬ","--","裸 聊","bad\nname"))
            if(Preset.allowedName(word))throw new AssertionError("filter");
        if(!Preset.allowedName("星河_23"))throw new AssertionError("nickname");
        if(backup.submission(false,false,"测试","").getJSONObject("values").length()!=14)throw new AssertionError("legacy upload");
        backup.values.put(RAT,121);
        JSONObject expanded=backup.submission(true,false,"测试","星河");
        if(expanded.getInt("schema")!=1)throw new AssertionError("modern layout schema");
        if(expanded.getJSONObject("values").length()!=19||Preset.file(expanded.toString()).merged(before).get(RAT)!=121)
            throw new AssertionError("community RAT round trip");
        try{backup.submission(false,false,"测试","");throw new AssertionError("legacy RAT loss");}
        catch(JSONException expected){}
        expanded.getJSONObject("values").put("RAT",131);
        rejects(expanded.toString());
        Tuning larger=new Tuning();larger.set(RAT,128);
        if(Preset.file(json).merged(larger).get(RAT)!=128)throw new AssertionError("missing RAT changed");
        backup.values.put(ICON_RIGHT,82);
        JSONObject post=backup.submission(true,false,"测试","星河_23");
        if(!"星河_23".equals(post.getString("author"))||Preset.file(post.toString()).merged(before).iconsX()!=-8.2f)
            throw new AssertionError("signed upload");
        try{backup.submission(false,false,"测试","");throw new AssertionError("legacy data loss");}
        catch(JSONException expected){}
        backup.id=4;backup.uses=9;backup.stars=2;backup.mine=true;backup.featured=true;
        rejects(backup.libraryEntry().toString());
        Preset saved=Preset.catalog(Preset.encode(List.of(backup))).get(0);
        if(saved.uses!=9||saved.stars!=2||!saved.featured||!saved.mine||saved.id!=4||saved.json().has("id"))
            throw new AssertionError("metadata");
        if(args.length==2){
            Preset.Feed old=Preset.feed(Files.readString(Path.of(args[0])));
            Preset.Feed fresh=Preset.feed(Files.readString(Path.of(args[1])));
            if(old.modern()||!fresh.modern()||fresh.admin()||fresh.items().size()<old.items().size())
                throw new AssertionError("public feed");
            for(Preset p:old.items())if(!p.in(fresh.items()))throw new AssertionError("lost preset");
            System.out.println("Verified "+old.items().size()+" migrated community presets");
        }
        System.out.println("Preset merge, backup, file limits, validation and catalog checks passed");
    }
}
