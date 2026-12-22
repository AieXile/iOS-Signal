package io.github.aiexile.iossignal;

import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import io.github.aiexile.iossignal.Tuning.Option;

/** Only named layout and display options change. Missing options are preserved. */
final class Preset {
    static final int FILE_LIMIT=16384, CATALOG_LIMIT=256*1024;
    final String name,author,model,system;
    final int dpi;
    String market="";
    // Only trusted community responses and the private library carry these fields.
    long id,uses,stars;
    boolean featured,mine,listed=true,legacy;
    final EnumMap<Option,Integer> values=new EnumMap<>(Option.class);
    /** Published only when the service explicitly supports display settings. */
    final LinkedHashMap<String,Object> settings=new LinkedHashMap<>();

    private static final Set<String> BOOLEAN_SETTINGS=Set.of(
        "style","inside","hide","large","arrows","merge",Protocol.APPLE_RAT,
        Protocol.APPLE_BATTERY,Protocol.AppleFont.RAT.custom,Protocol.AppleFont.BATTERY.custom,
        Protocol.AUTO_LOCATION,Protocol.GLYPHS,Protocol.ANIMATE,Protocol.FOCUS,Protocol.CAPSULES,
        Protocol.HIDE_APPS,Protocol.NOTIFICATION_SIZE,Protocol.IMMERSIVE_NAV);
    private static final Map<String,int[]> INTEGER_SETTINGS=Map.ofEntries(
        Map.entry("clock_slots",new int[]{0,127}),
        Map.entry(Protocol.NOTIFICATION_PERCENT,new int[]{Protocol.NOTIFICATION_MIN,Protocol.NOTIFICATION_MAX}),
        Map.entry(Protocol.AppleFont.RAT.weight,new int[]{Protocol.WEIGHT_MIN,Protocol.WEIGHT_MAX}),
        Map.entry(Protocol.AppleFont.BATTERY.weight,new int[]{Protocol.WEIGHT_MIN,Protocol.WEIGHT_MAX}),
        Map.entry(Protocol.HANDLE_LENGTH,new int[]{Protocol.LENGTH_MIN,Protocol.LENGTH_MAX}),
        Map.entry(Protocol.HANDLE_BOTTOM,new int[]{Protocol.BOTTOM_MIN,Protocol.BOTTOM_MAX}));

    private static final Set<String> STRING_SETTINGS=Set.of(Protocol.CUSTOM);

    Preset(String name,String author,String model,String system,int dpi){
        this.name=name;this.author=author;this.model=model;this.system=system;this.dpi=dpi;
    }
    static boolean allowedName(String name){
        if(!name.matches("[\\p{L}\\p{N} +()·._-]{1,24}"))return false;
        String compact=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");
        return !compact.isEmpty()&&!compact.matches(".*(傻逼|傻比|煞笔|操你妈|草泥马|去你妈|妈的逼|狗日的|死全家|你妈死了|色情|裸聊|招嫖|博彩|赌博|代开发票|刷单返利|fuck|shit|nmsl|cnm).*");
    }
    JSONObject submission(boolean modern,boolean includeSettings,String title,String by)throws JSONException{
        String nickname=by.isEmpty()?"匿名":by;
        if(!allowedName(nickname)||!allowedName(title))throw new JSONException("name");
        JSONObject data=json().put("name",title).put("author",nickname);
        if(!includeSettings)data.put("schema",1).remove("settings");
        if(!modern&&!includeSettings){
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
            && system.equals(other.system) && values.equals(other.values) && settings.equals(other.settings);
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
        JSONObject data=new JSONObject().putOpt("market",market.isEmpty()?null:market)
            .put("schema",settings.isEmpty()?1:2).put("name",name).put("author",author)
            .put("model",model).put("system",system).put("dpi",dpi).put("values",fields);
        if(!settings.isEmpty()){
            JSONObject extra=new JSONObject();
            for(Map.Entry<String,Object> entry:settings.entrySet())extra.put(entry.getKey(),entry.getValue());
            data.put("settings",extra);
        }
        return data;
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
        Object rawSchema=data.get("schema");
        if(!(rawSchema instanceof Integer schema)||(schema<1||schema>2)||
            data.length()!=(data.has("market")?8:7)+(schema==2?1:0)||schema==1&&data.has("settings"))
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
        if(schema==2){
            JSONObject extra=data.getJSONObject("settings");
            if(extra.length()==0)throw new JSONException("empty settings");
            for(Iterator<String> keys=extra.keys();keys.hasNext();){
                String key=keys.next();
                if(BOOLEAN_SETTINGS.contains(key)){
                    Object value=extra.get(key);
                    if(!(value instanceof Boolean))throw new JSONException("setting");
                    p.settings.put(key,value);
                }else if(INTEGER_SETTINGS.containsKey(key)){
                    Object value=extra.get(key);int[] range=INTEGER_SETTINGS.get(key);
                    if(!(value instanceof Integer n)||n<range[0]||n>range[1])throw new JSONException("setting");
                    p.settings.put(key,n);
                }else if(STRING_SETTINGS.contains(key)){
                    Object value=extra.get(key);
                    if(!(value instanceof String s)||!Protocol.Symbol.custom(s).name().equals(s))throw new JSONException("setting");
                    p.settings.put(key,s);
                }else throw new JSONException("setting");
            }
        }
        return p;
    }

    static LinkedHashMap<String,Object> snapshotSettings(SharedPreferences prefs){
        LinkedHashMap<String,Object> out=new LinkedHashMap<>();
        putBoolean(out,"style",prefs.getBoolean("style",true));
        putBoolean(out,"inside",prefs.getBoolean("inside",false));
        putBoolean(out,"hide",prefs.getBoolean("hide",true));
        putBoolean(out,"large",prefs.getBoolean("large",true));
        putBoolean(out,"arrows",prefs.getBoolean("arrows",true));
        putBoolean(out,"merge",prefs.getBoolean("merge",true));
        putBoolean(out,Protocol.APPLE_RAT,prefs.getBoolean(Protocol.APPLE_RAT,false));
        putBoolean(out,Protocol.APPLE_BATTERY,prefs.getBoolean(Protocol.APPLE_BATTERY,false));
        putBoolean(out,Protocol.AppleFont.RAT.custom,prefs.getBoolean(Protocol.AppleFont.RAT.custom,false));
        putBoolean(out,Protocol.AppleFont.BATTERY.custom,prefs.getBoolean(Protocol.AppleFont.BATTERY.custom,false));
        putBoolean(out,Protocol.AUTO_LOCATION,prefs.getBoolean(Protocol.AUTO_LOCATION,true));
        putBoolean(out,Protocol.GLYPHS,prefs.getBoolean(Protocol.GLYPHS,true));
        putBoolean(out,Protocol.ANIMATE,prefs.getBoolean(Protocol.ANIMATE,true));
        putBoolean(out,Protocol.FOCUS,prefs.getBoolean(Protocol.FOCUS,false));
        putBoolean(out,Protocol.CAPSULES,prefs.getBoolean(Protocol.CAPSULES,false));
        putBoolean(out,Protocol.HIDE_APPS,prefs.getBoolean(Protocol.HIDE_APPS,false));
        putBoolean(out,Protocol.NOTIFICATION_SIZE,prefs.getBoolean(Protocol.NOTIFICATION_SIZE,false));
        putBoolean(out,Protocol.IMMERSIVE_NAV,prefs.getBoolean(Protocol.IMMERSIVE_NAV,false));
        putInt(out,"clock_slots",Protocol.ClockSlot.selection(prefs.getInt(Protocol.CLOCK_SLOTS,-1),prefs.getInt(Protocol.LEGACY_CLOCK_SLOTS,0)));
        putInt(out,Protocol.NOTIFICATION_PERCENT,Protocol.notificationPercent(prefs.getInt(Protocol.NOTIFICATION_PERCENT,Protocol.NOTIFICATION_DEFAULT)));
        putInt(out,Protocol.AppleFont.RAT.weight,Protocol.AppleFont.resolve(true,true,prefs.getInt(Protocol.AppleFont.RAT.weight,Protocol.REGULAR)));
        putInt(out,Protocol.AppleFont.BATTERY.weight,Protocol.AppleFont.resolve(true,true,prefs.getInt(Protocol.AppleFont.BATTERY.weight,Protocol.REGULAR)));
        putInt(out,Protocol.HANDLE_LENGTH,Protocol.handleLength(prefs.getInt(Protocol.HANDLE_LENGTH,Protocol.LENGTH_DEFAULT)));
        putInt(out,Protocol.HANDLE_BOTTOM,Protocol.handleBottom(prefs.getInt(Protocol.HANDLE_BOTTOM,Protocol.BOTTOM_DEFAULT)));
        out.put(Protocol.CUSTOM,Protocol.Symbol.custom(prefs.getString(Protocol.CUSTOM,"NONE")).name());
        return out;
    }
    private static void putBoolean(Map<String,Object> out,String key,boolean value){out.put(key,value);}
    private static void putInt(Map<String,Object> out,String key,int value){out.put(key,value);}
    static void writeSettings(SharedPreferences.Editor editor,Map<String,Object> values){
        for(Map.Entry<String,Object> entry:values.entrySet()){
            String key=entry.getKey();Object value=entry.getValue();
            if("clock_slots".equals(key))key=Protocol.CLOCK_SLOTS;
            if(value instanceof Boolean b)editor.putBoolean(key,b);
            else if(value instanceof Integer n)editor.putInt(key,n);
            else if(value instanceof String s)editor.putString(key,s);
        }
    }
    static String settingTitle(String key){
        return switch(key){
            case "style" -> "iOS 27 内置图标";
            case "inside" -> "电池内显示闪电";
            case "hide" -> "隐藏信号角标";
            case "large" -> "大号网络制式";
            case "arrows" -> "隐藏流量箭头";
            case "merge" -> "合并 VPN 标记";
            case Protocol.APPLE_RAT -> "4G / 5G 苹果字体";
            case Protocol.APPLE_BATTERY -> "电池苹果字体";
            case "apple_rat_custom_weight" -> "自定义 4G / 5G 字重";
            case "apple_battery_custom_weight" -> "自定义电量字重";
            case Protocol.AUTO_LOCATION -> "定位自动补位";
            case Protocol.GLYPHS -> "iOS 风格图标";
            case Protocol.ANIMATE -> "图标切换动画";
            case Protocol.FOCUS -> "专注模式联动";
            case Protocol.CAPSULES -> "彩色时钟胶囊";
            case Protocol.HIDE_APPS -> "隐藏左侧应用通知图标";
            case Protocol.NOTIFICATION_SIZE -> "通知图标跟随时钟大小";
            case Protocol.IMMERSIVE_NAV -> "沉浸式横条";
            case "clock_slots" -> "时钟后图标";
            case Protocol.NOTIFICATION_PERCENT -> "通知图标比例";
            case "apple_rat_weight" -> "4G / 5G 字重";
            case "apple_battery_weight" -> "电量字重";
            case Protocol.HANDLE_LENGTH -> "横条长度";
            case Protocol.HANDLE_BOTTOM -> "横条底部间距";
            case Protocol.CUSTOM -> "空闲时显示";
            default -> key;
        };
    }
    static String settingText(String key,Object value){
        if(value instanceof Boolean b)return b?"开启":"关闭";
        if(value instanceof Integer n){
            if("clock_slots".equals(key))return n==0?"关闭":"已选 "+Integer.bitCount(n)+" 项";
            if(Protocol.NOTIFICATION_PERCENT.equals(key))return n+"%";
            if(Protocol.HANDLE_BOTTOM.equals(key))return String.format(Locale.ROOT,"%.1f dp",n/10f);
            if(Protocol.HANDLE_LENGTH.equals(key))return n+" dp";
            return n.toString();
        }
        if(value instanceof String s)return Protocol.Symbol.custom(s).title;
        return "默认";
    }
    int settingCount(){return settings.size();}
    String settingSummary(){return settings.isEmpty()?"未保存显示设置":settings.size()+" 项显示设置";}
    String detailText(){
        StringBuilder out=new StringBuilder("布局参数\n");
        int count=0;
        for(Map.Entry<Option,Integer> entry:values.entrySet()){
            Option option=entry.getKey();
            if(entry.getValue()!=option.initial||values.size()<14){
                if(count++>0)out.append('\n');
                out.append("· ").append(option.title).append("  ").append(option.display(entry.getValue()));
            }
        }
        if(count==0)out.append("· 全部为默认值");
        out.append("\n\n显示设置\n");
        if(settings.isEmpty())out.append(legacy?"· 旧版预设未保存显示设置":"· 未保存显示设置");
        else {
            int index=0;
            for(Map.Entry<String,Object> entry:settings.entrySet()){
                if(index++>0)out.append('\n');
                out.append("· ").append(settingTitle(entry.getKey())).append("  ").append(settingText(entry.getKey(),entry.getValue()));
            }
        }
        return out.toString();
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
    record Feed(boolean modern,boolean admin,boolean rat,boolean settings,List<Preset> items){}
    static Feed feed(String raw)throws JSONException{
        Object data=decode(raw);
        if(data instanceof JSONArray legacy)return new Feed(false,false,false,false,catalog(legacy,false));
        if(!(data instanceof JSONObject obj)||!Integer.valueOf(2).equals(obj.get("format")))throw new JSONException("feed");
        // Existing format 2 servers have management but no explicit manage flag.
        boolean managed=!Boolean.FALSE.equals(obj.opt("manage"));
        JSONArray entries=obj.getJSONArray("items");
        boolean wrapped=entries.length()==0||entries.getJSONObject(0).has("preset");
        return new Feed(managed,managed&&Boolean.TRUE.equals(obj.opt("admin")),Boolean.TRUE.equals(obj.opt("rat")),
            Boolean.TRUE.equals(obj.opt("settings")),catalog(entries,wrapped));
    }
    private static List<Preset> catalog(JSONArray list,boolean modern)throws JSONException{
        if(list.length()>160)throw new JSONException("catalog");
        List<Preset> result=new ArrayList<>();
        Set<Long> ids=new HashSet<>();
        for(int i=0;i<list.length();i++){
            JSONObject item=list.getJSONObject(i);
            if(!modern&&!item.has("preset")){
                Preset p=parse(item);
                p.legacy=item.optInt("schema",1)<2;
                result.add(p);continue;
            }
            JSONObject source=item.getJSONObject("preset");
            Preset p=parse(source);
            p.legacy=source.optInt("schema",1)<2;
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
