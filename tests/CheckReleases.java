package io.github.aiexile.iossignal;

import java.nio.file.*;
import java.time.LocalDate;
import org.json.*;

// For desktop tests, add org.json:json to the test classpath. Android provides it at runtime.
public class CheckReleases {
    static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
    }
    public static void main(String[] args)throws Exception{
        LocalDate today=LocalDate.of(2026,12,31);
        check(Releases.shouldCheck(false,"",today),"first visit");
        check(!Releases.shouldCheck(false,today.toString(),today),"same day");
        check(Releases.shouldCheck(true,today.toString(),today),"manual check on same day");
        check(Releases.shouldCheck(false,today.toString(),today.plusDays(1)),"next local day");
        String web="https://github.com/AieXile/iOS-Signal/releases/";
        JSONObject data=new JSONObject().put("tag_name","v4.10");
        Releases release=Releases.parse(200,data.toString());
        check(release.newerThan("4.9.9")&&!release.newerThan("4.10.0")&&!release.newerThan("5.0"),"numeric comparison");
        check(!release.apk&&release.url.equals(web+"tag/v4.10"),"release without APK");
        Releases cached=Releases.cachedUpdate(release.url,"4.9");
        check(cached!=null&&!cached.apk&&cached.version.equals("4.10"),"restore release page");
        check(Releases.cachedUpdate(null,"4.9")==null,"no previous result");
        check(Releases.cachedUpdate(release.url,"4.10.0")==null,"hide after upgrade");
        check(Releases.cachedUpdate(release.url,"5.0")==null,"hide older release");
        check(Releases.cachedUpdate("https://example.org/tag/v6","4.9")==null,"invalid cache host");
        check(Releases.cachedUpdate(web+"tag/v6-beta","4.9")==null,"invalid cached tag");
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
        cached=Releases.cachedUpdate(escaped,"4.9");
        check(cached!=null&&cached.apk&&cached.url.equals(escaped),"restore APK link");
        check(Releases.cachedUpdate(escaped.replace("%2B","%2F"),"4.9")==null,"invalid cached APK");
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
