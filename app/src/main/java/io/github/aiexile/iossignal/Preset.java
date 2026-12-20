package io.github.aiexile.iossignal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import io.github.aiexile.iossignal.Tuning.Option;

/** A preset can change only the named layout options. Missing options are preserved. */
final class Preset {
    static final int FILE_LIMIT=16384, CATALOG_LIMIT=256*1024;
    final String name,author,model,system;
    final int dpi;
    String market="";
    final EnumMap<Option,Integer> values=new EnumMap<>(Option.class);

    Preset(String name,String author,String model,String system,int dpi){
        this.name=name;this.author=author;this.model=model;this.system=system;this.dpi=dpi;
    }
    static Preset recommended(){
        Preset p=new Preset("左侧时钟","AieXile","PLZ110","ColorOS 17",560);
        p.market="一加 15T";
        p.values.put(Option.SIZE,150);p.values.put(Option.LEFT,80);
        return p;
    }
    boolean sameAs(Preset other){
        return dpi==other.dpi && name.equals(other.name) && author.equals(other.author)
            && model.equals(other.model) && market.equals(other.market)
            && system.equals(other.system) && values.equals(other.values);
    }
    boolean in(List<Preset> list){
        for(Preset other:list)if(sameAs(other))return true;
        return false;
    }
    // Older builds mixed saved layouts and stars. Never remove a possible manual copy.
    static List<Preset> legacyFavorites(List<Preset> mine,List<Preset> community,List<Preset> backups){
        List<Preset> found=new ArrayList<>();
        for(Preset p:mine)if((p.in(community)||p.in(backups))&&!p.in(found))found.add(p);
        return found;
    }
    Tuning merged(Tuning original){
        Tuning result=new Tuning();
        result.read(o->values.getOrDefault(o,original.get(o)));
        return result;
    }
    JSONObject json()throws JSONException{
        JSONObject fields=new JSONObject();
        for(Option o:values.keySet())fields.put(o.name(),values.get(o));
        return new JSONObject().putOpt("market",market.isEmpty()?null:market).put("schema",1).put("name",name).put("author",author)
            .put("model",model).put("system",system).put("dpi",dpi).put("values",fields);
    }
    static String read(InputStream in,int limit)throws IOException{
        byte[] bytes=in.readNBytes(limit+1);
        if(bytes.length>limit)throw new IOException("size");
        return new String(bytes,StandardCharsets.UTF_8);
    }
    private static String text(JSONObject data,String key,int limit)throws JSONException{
        Object raw=data.get(key);
        if(!(raw instanceof String s)||s.trim().isEmpty()||s.length()>limit||
                s.matches("(?s).*[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069].*"))throw new JSONException(key);
        return s.trim();
    }
    static Preset parse(JSONObject data)throws JSONException{
        if(!Integer.valueOf(1).equals(data.get("schema"))||data.length()!=(data.has("market")?8:7))
            throw new JSONException("schema");
        if(!(data.get("dpi") instanceof Integer dpi)||dpi<72||dpi>2000)throw new JSONException("dpi");
        Preset p=new Preset(text(data,"name",40),text(data,"author",32),
            text(data,"model",64),text(data,"system",128),dpi);
        if(data.has("market"))p.market=text(data,"market",64);
        JSONObject fields=data.getJSONObject("values");
        if(fields.length()==0)throw new JSONException("empty");
        for(Iterator<String> keys=fields.keys();keys.hasNext();){
            String key=keys.next();
            Option o;
            try{o=Option.valueOf(key);}catch(IllegalArgumentException e){throw new JSONException("option");}
            if(!(fields.get(key) instanceof Integer n)||n<o.min||n>o.max)throw new JSONException("range");
            if((o==Option.LEFT||o==Option.RIGHT||o==Option.TOP||o==Option.BOTTOM)&&n%10!=0)
                throw new JSONException("padding");
            p.values.put(o,n);
        }
        return p;
    }
    private static Object decode(String raw)throws JSONException{
        // Limit nesting before handing untrusted documents to Android's recursive parser.
        int depth=0;
        boolean quoted=false,escape=false;
        for(int i=0;i<raw.length();i++){
            char c=raw.charAt(i);
            if(quoted){
                if(escape)escape=false;
                else if(c=='\\')escape=true;
                else if(c=='"')quoted=false;
                continue;
            }
            if(c=='"'){quoted=true;continue;}
            if(c=='/'||c=='#'||c=='\'')throw new JSONException("syntax");
            if(c=='{'||c=='['){if(++depth>16)throw new JSONException("depth");}
            if((c=='}'||c==']')&&--depth<0)throw new JSONException("depth");
        }
        if(quoted||depth!=0)throw new JSONException("incomplete");
        JSONTokener tokens=new JSONTokener(raw);
        Object value=tokens.nextValue();
        if(tokens.nextClean()!=0)throw new JSONException("trailing content");
        return value;
    }
    static Preset file(String raw)throws JSONException{
        if(raw.getBytes(StandardCharsets.UTF_8).length>FILE_LIMIT)throw new JSONException("size");
        if(!(decode(raw) instanceof JSONObject data))throw new JSONException("file");
        return parse(data);
    }
    static List<Preset> catalog(String raw)throws JSONException{
        if(!(decode(raw) instanceof JSONArray list)||list.length()>100)throw new JSONException("catalog");
        List<Preset> result=new ArrayList<>();
        for(int i=0;i<list.length();i++)result.add(parse(list.getJSONObject(i)));
        return result;
    }
    static String encode(List<Preset> presets)throws JSONException{
        JSONArray out=new JSONArray();
        for(Preset p:presets)out.put(p.json());
        return out.toString();
    }
}
