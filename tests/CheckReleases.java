package cn.aiexile.iossignal;

import java.nio.file.*;
import org.json.*;

// For desktop tests, add org.json:json to the test classpath. Android provides it at runtime.
public class CheckReleases {
    static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
    }
    public static void main(String[] args)throws Exception{
        String web="https://github.com/AieXile/iOS-Signal/releases/";
        JSONObject data=new JSONObject().put("tag_name","v4.10");
        Releases release=Releases.parse(200,data.toString());
        check(release.newerThan("4.9.9")&&!release.newerThan("4.10.0")&&!release.newerThan("5.0"),"numeric comparison");
        check(!release.apk&&release.url.equals(web+"tag/v4.10"),"release without APK");
        String file="iOS-27-StatusBar-4.10.apk",url=web+"download/v4.10/"+file;
        JSONObject asset=new JSONObject().put("name",file).put("state","uploaded").put("browser_download_url",url);
        JSONArray assets=new JSONArray().put(asset);
        data.put("assets",assets);
        release=Releases.parse(200,data.toString());
        check(release.apk&&release.url.equals(url),"single APK");
        String signed=file.replace(".apk","+new-signature.apk");
        String escaped=web+"download/v4.10/"+signed.replace("+","%2B");
        asset.put("name",signed).put("browser_download_url",escaped);
        check(Releases.parse(200,data.toString()).url.equals(escaped),"encoded build suffix");
        asset.put("browser_download_url",escaped.replace("%2B","%2F"));
        check(!Releases.parse(200,data.toString()).apk,"encoded separator rejected");
        asset.put("name",file);
        asset.put("browser_download_url","https://example.org/"+file);
        check(!Releases.parse(200,data.toString()).apk,"external URL");
        asset.put("browser_download_url",url);
        assets.put(asset);
        check(!Releases.parse(200,data.toString()).apk,"multiple APKs");
        for(String flag:new String[]{"prerelease","draft"}){
            data.put(flag,true);
            check(Releases.parse(200,data.toString()).error!=null,flag);
            data.remove(flag);
        }
        for(String tag:new String[]{"v4.10-rc","../","v99999999999","v4."}){
            data.put("tag_name",tag);
            check(Releases.parse(200,data.toString()).error!=null,tag);
        }
        for(int code:new int[]{403,404,429,500}){
            check(Releases.parse(code,"").error!=null,"HTTP "+code);
        }
        if(args.length>0){
            Releases actual=Releases.parse(200,Files.readString(Path.of(args[0])));
            check(actual.apk,"GitHub APK");
            System.out.println("GitHub v"+actual.version+" -> "+actual.url);
        }
        System.out.println("Release checks passed");
    }
}
