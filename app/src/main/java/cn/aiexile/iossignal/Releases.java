package cn.aiexile.iossignal;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class Releases {
    private static final String REPO="AieXile/iOS-Signal";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final String WEB="https://github.com/"+REPO+"/releases/";
    final String version,url,error;
    final boolean apk;

    private Releases(String version,String url,boolean apk,String error){
        this.version=version;this.url=url;this.apk=apk;this.error=error;
    }
    private static Releases failure(String message){
        return new Releases(null,null,false,message);
    }
    boolean newerThan(String installed){
        if(version==null)return false;
        String[] a=version.split("\\."),b=installed.split("\\.");
        for(int i=0;i<Math.max(a.length,b.length);i++){
            int latest=i<a.length?Integer.parseInt(a[i]):0;
            int local=i<b.length?Integer.parseInt(b[i]):0;
            if(latest!=local)return latest>local;
        }
        return false;
    }
    static Releases parse(int status,String json)throws JSONException{
        if(status==404)return failure("暂时无法获取公开版本，仓库可能尚未公开或尚无正式版");
        if(status==403||status==429)return failure("GitHub 暂时限制了访问，请稍后再试");
        if(status!=200)return failure("GitHub 暂时不可用，请稍后再试");
        JSONObject data=new JSONObject(json);
        String tag=data.optString("tag_name","");
        if(data.optBoolean("draft")||data.optBoolean("prerelease")||
            !tag.matches("[vV]?[0-9]{1,9}(\\.[0-9]{1,9}){0,3}"))
            return failure("未找到可识别的正式版");
        String version=tag.replaceFirst("^[vV]","");
        JSONArray assets=data.optJSONArray("assets");
        String apkUrl=null;
        for(int i=0;assets!=null&&i<assets.length();i++){
            JSONObject asset=assets.getJSONObject(i);
            String name=asset.optString("name","");
            if(!"uploaded".equals(asset.optString("state"))||!name.matches("[A-Za-z0-9_+-][A-Za-z0-9._+-]*\\.apk"))continue;
            String url=WEB+"download/"+tag+"/"+name;
            // GitHub encodes the '+' in a build suffix as %2B in its asset URL.
            String published=asset.optString("browser_download_url");
            if(!url.equals(published)&&!url.replace("+","%2B").equals(published))continue;
            // Let the user choose on GitHub when there are multiple builds.
            if(apkUrl!=null){apkUrl=null;break;}
            apkUrl=published;
        }
        return new Releases(version,apkUrl!=null?apkUrl:WEB+"tag/"+tag,apkUrl!=null,null);
    }
    static Releases latest(){
        HttpURLConnection connection=null;
        try{
            connection=(HttpURLConnection)new URL(API).openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept","application/vnd.github+json");
            connection.setRequestProperty("User-Agent","iOS-Signal");
            int status=connection.getResponseCode();
            if(status!=200)return parse(status,"");
            try(InputStream in=connection.getInputStream()){
                byte[] bytes=in.readNBytes(512*1024+1);
                if(bytes.length>512*1024)return failure("版本信息过大，请稍后再试");
                return parse(status,new String(bytes,StandardCharsets.UTF_8));
            }
        }catch(JSONException e){
            return failure("无法解析 GitHub 版本信息");
        }catch(IOException|SecurityException e){
            return failure("无法连接 GitHub，请检查网络后重试");
        }finally{
            if(connection!=null)connection.disconnect();
        }
    }
}
