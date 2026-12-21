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
        var checks=new Releases.CheckSchedule();
        check(checks.start(false,today)&&checks.running(),"cold start");
        check(!checks.start(false,today),"no duplicate during launch");
        check(!checks.start(true,today)&&checks.finish(),"manual request joins running check");
        check(!checks.running()&&!checks.start(false,today),"same process resume or rotation");
        check(checks.start(true,today)&&checks.finish(),"manual check on same day");
        check(!checks.start(false,today),"manual check does not reset automatic schedule");
        checks=new Releases.CheckSchedule();
        check(checks.start(false,today)&&!checks.finish(),"same-day cold restart");
        check(!checks.start(false,today),"warm resume after restart");
        LocalDate tomorrow=today.plusDays(1);
        check(checks.start(false,tomorrow)&&!checks.finish(),"first resume next local day");
        check(!checks.start(false,tomorrow),"once on day without cold start");
        check(checks.start(true,tomorrow)&&checks.finish(),"manual remains available");
        System.out.println("Cold starts, warm resumes, day rollover and manual checks passed");
        String web="https://github.com/AieXile/iOS-Signal/releases/";
        JSONObject data=new JSONObject().put("tag_name","v4.10");
        Releases release=Releases.parse(200,data.toString());
        check(release.newerThan("4.9.9")&&!release.newerThan("4.10.0")&&!release.newerThan("5.0"),"numeric comparison");
        check(!release.apk&&release.url.equals(web+"tag/v4.10"),"release without APK");
        check(release.notes.isEmpty(),"missing release body");
        for(Object body:new Object[]{JSONObject.NULL,42}){
            data.put("body",body);
            check(Releases.parse(200,data.toString()).notes.isEmpty(),"non-text release body");
        }
        String notes="## 更新日志\r\n\r\n- **振动** 图标\n- [详情](https://github.com/)\n";
        data.put("body",notes);
        release=Releases.parse(200,data.toString());
        check(notes.equals(release.notes),"keep Markdown verbatim");
        check(release.shouldPrompt("4.9","")&&release.shouldPrompt("4.9","4.9.1"),"new version prompt");
        check(!release.shouldPrompt("4.9","4.10")&&!release.shouldPrompt("4.10",""),"no duplicate or installed prompt");
        Releases cached=Releases.cachedUpdate(release.url,"4.9",release.notes);
        check(cached!=null&&!cached.apk&&cached.version.equals("4.10")&&notes.equals(cached.notes),"restore release page");
        check(Releases.cachedUpdate(null,"4.9","")==null,"no previous result");
        check(Releases.cachedUpdate(release.url,"4.10.0",notes)==null,"hide after upgrade");
        check(Releases.cachedUpdate(release.url,"5.0",notes)==null,"hide older release");
        check(Releases.cachedUpdate("https://example.org/tag/v6","4.9","")==null,"invalid cache host");
        check(Releases.cachedUpdate(web+"tag/v6-beta","4.9","")==null,"invalid cached tag");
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
        cached=Releases.cachedUpdate(escaped,"4.9",release.notes);
        check(cached!=null&&cached.apk&&cached.url.equals(escaped)&&notes.equals(cached.notes),"restore APK link and notes");
        check(Releases.cachedUpdate(escaped.replace("%2B","%2F"),"4.9","")==null,"invalid cached APK");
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
            String json=Files.readString(Path.of(args[0]));
            Releases actual=Releases.parse(200,json);
            check(actual.apk,"GitHub APK");
            check(actual.notes.equals(new JSONObject(json).optString("body","")),"GitHub release notes");
            System.out.println("GitHub v"+actual.version+" -> "+actual.url);
        }
        System.out.println("Release checks passed");
    }
}
