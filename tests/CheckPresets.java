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
        Preset sample=Preset.recommended();
        String json=sample.json().toString(2);
        if(!"一加 15T".equals(Preset.file(json).market))throw new AssertionError("market round trip");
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
        rejects(sample.json().put("schema",2).toString());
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
        System.out.println("Preset merge, backup, file limits, validation and catalog checks passed");
    }
}
