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
    // Only trusted community responses and the private library carry these fields.
    long id,uses,stars;
    boolean featured,mine,listed=true;
    final EnumMap<Option,Integer> values=new EnumMap<>(Option.class);

    Preset(String name,String author,String model,String system,int dpi){
        this.name=name;this.author=author;this.model=model;this.system=system;this.dpi=dpi;
    }
    static boolean allowedName(String name){
        if(!name.matches("[\\p{L}\\p{N} +()·._-]{1,24}"))return false;
        String compact=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");
        return !compact.isEmpty()&&!compact.matches(".*(傻逼|傻比|煞笔|操你妈|草泥马|去你妈|妈的逼|狗日的|死全家|你妈死了|色情|裸聊|招嫖|博彩|赌博|代开发票|刷单返利|fuck|shit|nmsl|cnm).*");
    }
    JSONObject submission(boolean modern,String title,String by)throws JSONException{
        String nickname=by.isEmpty()?"匿名":by;
        if(!allowedName(nickname)||!allowedName(title))throw new JSONException("name");
        JSONObject data=json().put("name",title).put("author",nickname);
        if(!modern){
            if(values.getOrDefault(Option.RAT,100)!=100)throw new JSONException("legacy");
            data.getJSONObject("values").remove(Option.RAT.name());
            if(!nickname.equals("匿名"))throw new JSONException("legacy");
            for(Option o:Option.values())if(o.isIconMargin()){
                if(values.getOrDefault(o,0)!=0)throw new JSONException("legacy");
                data.getJSONObject("values").remove(o.name());
            }
        }
        return data;
    }
    boolean sameAs(Preset other){
        if(id>0&&other.id>0)return id==other.id;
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
        if(!(decode(raw) instanceof JSONArray list))throw new JSONException("catalog");
        return catalog(list,false);
    }
    record Feed(boolean modern,boolean admin,boolean rat,List<Preset> items){}
    static Feed feed(String raw)throws JSONException{
        Object data=decode(raw);
        if(data instanceof JSONArray legacy)return new Feed(false,false,false,catalog(legacy,false));
        if(!(data instanceof JSONObject obj)||!Integer.valueOf(2).equals(obj.get("format")))throw new JSONException("feed");
        return new Feed(true,Boolean.TRUE.equals(obj.opt("admin")),Boolean.TRUE.equals(obj.opt("rat")),catalog(obj.getJSONArray("items"),true));
    }
    private static List<Preset> catalog(JSONArray list,boolean modern)throws JSONException{
        if(list.length()>160)throw new JSONException("catalog");
        List<Preset> result=new ArrayList<>();
        Set<Long> ids=new HashSet<>();
        for(int i=0;i<list.length();i++){
            JSONObject item=list.getJSONObject(i);
            if(!modern&&!item.has("preset")){result.add(parse(item));continue;}
            Preset p=parse(item.getJSONObject("preset"));
            p.id=number(item,"id");p.uses=number(item,"uses");
            if(p.id==0||!ids.add(p.id)||!(item.get("featured") instanceof Boolean flag))throw new JSONException("metadata");
            p.featured=flag;
            p.mine=Boolean.TRUE.equals(item.opt("mine"));
            p.listed=item.optBoolean("listed",true);
            p.stars=number(item,"stars");
            result.add(p);
        }
        return result;
    }
    static long number(JSONObject item,String key)throws JSONException{
        Object value=item.get(key);
        if(!(value instanceof Integer||value instanceof Long)||((Number)value).longValue()<0)throw new JSONException(key);
        return ((Number)value).longValue();
    }
    JSONObject libraryEntry()throws JSONException{
        return id==0?json():new JSONObject().put("preset",json()).put("id",id).put("uses",uses)
            .put("featured",featured).put("stars",stars).put("mine",mine).put("listed",listed);
    }
    static String encode(List<Preset> presets)throws JSONException{
        JSONArray out=new JSONArray();
        for(Preset p:presets)out.put(p.libraryEntry());
        return out.toString();
    }
}
