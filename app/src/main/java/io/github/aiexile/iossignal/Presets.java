package io.github.aiexile.iossignal;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONException;
import io.github.aiexile.iossignal.Tuning.Option;

public final class Presets extends Screen {
    private static final String FEED=BuildConfig.PRESET_ENDPOINT;
    private static final String MINE="mine",FAVORITES="favorites",HISTORY="history",COMMUNITY="community."+FEED;
    private static final int OPEN=21,SAVE=22;
    private final Tuning current=new Tuning();
    private SharedPreferences library,settings;
    private int tab;
    private boolean fetching,uploading,loaded;
    private String pendingFile;
    private String feedError="";
    private LinearLayout list;
    private List<Preset> favorites=Collections.emptyList();
    private final TextView[] tabs=new TextView[3];

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        library=getSharedPreferences("presets",MODE_PRIVATE);
        page("机型预设",true);
        if(state!=null){tab=state.getInt("tab");pendingFile=state.getString("export");}
        TextView device=pill(device()+"  ·  "+dpi()+" dpi",14);
        device.setMinHeight(dp(40));device.setBackground(round(card,15));add(body,device,-1,9);

        LinearLayout nav=stack(true);
        add(body,nav,46,15);
        String[] titles={"推荐","社区","我的"};
        for(int i=0;i<tabs.length;i++){
            int index=i;
            tabs[i]=button(titles[i],()->{tab=index;if(tab==1&&!loaded)sync();else render();});
            column(nav,tabs[i]);
        }
        list=stack(false);add(body,list,-1,4);
        if(tab==1)sync();
        DeviceNames.whenReady(this,()->{device.setText(device()+"  ·  "+dpi()+" dpi");render();});
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putInt("tab",tab);state.putString("export",pendingFile);
    }
    private int dpi(){return getResources().getDisplayMetrics().densityDpi;}
    private boolean readSettings(){
        settings=null;
        try{
            var s=service;
            if(s!=null&&s.getScope().contains(Protocol.SYSTEM)){
                SharedPreferences prefs=s.getRemotePreferences("icons");
                current.read(o->prefs.getInt(o.key,o.initial));
                settings=prefs;
            }
        }catch(RuntimeException ignored){}
        if(settings==null)current.read(o->o.initial);
        return settings!=null;
    }
    @Override void refreshPage(){readSettings();render();}
    private TextView button(String name,Runnable click){
        TextView view=label(name,14,blue,true);
        view.setGravity(Gravity.CENTER);view.setBackground(round(accent,15));
        view.setOnClickListener(v->click.run());
        return view;
    }
    private void column(LinearLayout row,TextView view){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
        if(row.getChildCount()>0)lp.setMarginStart(dp(7));
        row.addView(view,lp);
    }
    private void note(String text){info(list,text,12);}
    private List<Preset> items(String key)throws JSONException{
        return Preset.catalog(library.getString(key,"[]"));
    }
    private boolean save(String key,List<Preset> values)throws JSONException{
        return library.edit().putString(key,Preset.encode(values)).commit();
    }
    private List<Preset> favorites()throws JSONException{
        if(library.contains(FAVORITES))return items(FAVORITES);
        List<Preset> mine=items(MINE);
        List<Preset> found=Preset.legacyFavorites(mine,items(COMMUNITY),items(HISTORY));
        if(mine.isEmpty()||library.contains(COMMUNITY)||!found.isEmpty())save(FAVORITES,found);
        return found;
    }
    private void toggleFavorite(Preset p){
        try{
            List<Preset> next=favorites();
            boolean wasFavorite=next.removeIf(p::sameAs);
            if(!wasFavorite){
                if(next.size()>=30){toast("已收藏 30 个预设，请先取消不需要的收藏");return;}
                next.add(0,p);
            }
            if(!save(FAVORITES,next)){toast("未能更新收藏");return;}
            render();
            toast(wasFavorite?"已取消收藏":"已收藏到「我的」");
        }catch(JSONException e){toast("无法读取收藏");}
    }
    private void render(){
        if(list==null||isDestroyed())return;
        for(int i=0;i<tabs.length;i++){
            tabs[i].setBackground(round(i==tab?card:Color.TRANSPARENT,15));
            tabs[i].setTextColor(i==tab?blue:sub);
            tabs[i].setSelected(i==tab);
        }
        list.removeAllViews();
        if(settings==null)note("未连接系统界面。可以浏览预设，应用前请检查 LSPosed 作用域。");
        try{
            favorites=favorites();
            if(tab==0){
                note("轻触预览切换 Wi-Fi 和 5G。应用前会自动备份当前布局。");
                card(Preset.recommended(),null);
            }else if(tab==1){
                LinearLayout tools=stack(true);add(list,tools,46,12);
                TextView submit=button(uploading?"正在上传…":"上传当前预设",this::submit);
                submit.setTextColor(Color.WHITE);submit.setBackground(round(0xff1764ed,15));
                submit.setEnabled(!uploading&&!fetching);
                tools.addView(submit,new LinearLayout.LayoutParams(0,-1,2));
                TextView sync=button(fetching?"刷新中…":"刷新",this::sync);
                sync.setEnabled(!fetching&&!uploading);column(tools,sync);
                List<Preset> feed=items(COMMUNITY);
                if(fetching)note("正在获取社区预设…");
                else if(!feedError.isEmpty()){
                    note(feedError+(feed.isEmpty()?"\n可在「我的」中保存并分享预设文件。":"\n以下为上次更新的预设。"));
                }else if(feed.isEmpty())note("还没有公开预设。欢迎分享你的布局。");
                else note("优先展示同机型方案。应用前请核对系统版本和显示密度。");
                feed.sort(Comparator.comparing(p->!same(p)));
                for(Preset p:feed)card(p,COMMUNITY);
            }else{
                LinearLayout row=stack(true);add(list,row,46,12);
                column(row,button("保存当前布局",this::namePreset));
                column(row,button("导入预设",this::importOptions));
                note("预设只包含时钟、图标大小和间距。保存和导入都不会自动上传。");
                List<Preset> mine=items(MINE);
                mine.removeIf(p->p.in(favorites));
                if(!favorites.isEmpty()){
                    add(list,label("我的收藏 · "+favorites.size(),16,ink,true),-1,22);
                    for(Preset p:favorites)card(p,FAVORITES);
                }
                if(mine.isEmpty()&&favorites.isEmpty())note("还没有保存或收藏的预设。");
                if(!mine.isEmpty())add(list,label("本地保存",16,ink,true),-1,22);
                for(Preset p:mine)card(p,MINE);
                List<Preset> history=items(HISTORY);
                if(!history.isEmpty())add(list,label("应用前备份 · 最近 5 次",16,ink,true),-1,22);
                for(Preset p:history)card(p,HISTORY);
            }
        }catch(JSONException e){note("此列表暂时无法读取。");}
    }
    private boolean same(Preset p){return Build.MODEL.equalsIgnoreCase(p.model);}
    private void card(Preset p,String source){
        LinearLayout box=stack(false);
        box.setPadding(dp(15),dp(16),dp(15),dp(14));
        box.setBackground(round(card,21));add(list,box,-1,13);
        boolean starred=source!=null&&p.in(favorites);
        LinearLayout heading=stack(true);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        String title=p.name.equals(p.model+" 布局")?DeviceNames.display(p.model,p.market)+" 布局":p.name;
        heading.addView(label(title,17,ink,true),new LinearLayout.LayoutParams(0,-2,1));
        if(starred){
            TextView badge=pill("★  已收藏",12);
            badge.setTextColor(blue);
            badge.setBackground(round(night?0xff233550:0xffeaf2ff,12));
            heading.addView(badge);
        }
        add(box,heading,-1,0);
        add(box,label(DeviceNames.display(p.model,p.market)+"  ·  "+p.dpi+" dpi"+(same(p)?"  ·  同机型":""),13,sub,true),-1,7);
        add(box,label(p.system+"  ·  "+p.author,12,sub,false),-1,5);
        Preview preview=new Preview(this,p.merged(current),settings);
        preview.scene=1;preview.setBackground(round(bg,16));
        preview.setOnClickListener(v->{preview.scene=preview.scene==1?2:1;preview.invalidate();});
        preview.setContentDescription("切换 Wi-Fi 或 5G 预览");add(box,preview,68,13);
        StringBuilder info=new StringBuilder();
        for(Option o:p.values.keySet()){
            int value=p.values.get(o);
            if(value!=o.initial||p.values.size()<Option.values().length){
                if(info.length()>0)info.append("    ");
                info.append(o.title).append(" ").append(o.display(value));
            }
        }
        add(box,label(info.length()==0?"全部默认":info.toString(),13,sub,false),-1,10);
        LinearLayout row=stack(true);add(box,row,44,13);
        if(MINE.equals(source)){
            column(row,button("删除",()->confirm("删除预设？",p.name,"删除",()->remove(p))));
            column(row,button("分享",()->share(p)));
        }else if(source!=null){
            TextView star=button(starred?"取消收藏":"☆  收藏",()->toggleFavorite(p));
            star.setSelected(starred);
            star.setContentDescription((starred?"取消收藏":"收藏")+title);
            if(starred)star.setTextColor(sub);
            column(row,star);
            if(FAVORITES.equals(source))column(row,button("分享",()->share(p)));
        }
        column(row,button(HISTORY.equals(source)?"恢复":"应用",()->review(p)));
    }
    private Preset snapshot(String name,String author){
        Preset p=new Preset(name,author,Build.MODEL,DeviceNames.system(),dpi());
        p.market=device();
        for(Option o:Option.values())p.values.put(o,current.get(o));
        return p;
    }
    private void review(Preset p){
        if(!readSettings()){toast("请检查 LSPosed 连接和系统界面作用域");return;}
        StringBuilder changes=new StringBuilder();
        if(!same(p)||p.dpi!=dpi())changes.append("机型或显示密度与当前设备不同，效果可能有差异。\n\n");
        int count=0;
        for(Option o:p.values.keySet()){
            int next=p.values.get(o);
            if(current.get(o)==next)continue;
            count++;
            changes.append(o.title).append("  ").append(o.display(current.get(o))).append(" → ").append(o.display(next)).append('\n');
        }
        if(count==0){toast("当前布局与预设一致");return;}
        changes.append("\n自动备份当前布局，可在「我的」恢复。");
        new AlertDialog.Builder(this).setTitle("应用「"+p.name+"」？").setMessage(changes)
            .setNegativeButton("取消",null).setPositiveButton("应用",(dialog,which)->applyPreset(p)).show();
    }
    private void applyPreset(Preset p){
        if(!readSettings()){toast("未连接 LSPosed");return;}
        try{
            List<Preset> history=items(HISTORY);
            history.add(0,snapshot(new SimpleDateFormat("MM-dd HH:mm:ss",Locale.CHINA).format(new Date()),"自动备份"));
            if(!save(HISTORY,history.subList(0,Math.min(5,history.size())))){toast("备份失败，未应用预设");return;}
            SharedPreferences.Editor editor=settings.edit();
            for(Option o:p.values.keySet())if(current.get(o)!=p.values.get(o))editor.putInt(o.key,p.values.get(o));
            boolean size=p.values.containsKey(Option.SIZE)&&current.get(Option.SIZE)!=p.values.get(Option.SIZE);
            editor.apply();
            refreshPage();
            toast(size?"已应用。若字号未刷新，请完成所有调整后再重启一次系统界面。":"已应用，原布局已备份");
        }catch(JSONException|RuntimeException e){toast("未能应用预设，请检查备份和 LSPosed 连接");}
    }
    private void namePreset(){
        if(!readSettings()){toast("请先连接 LSPosed");return;}
        LinearLayout box=stack(false);
        box.setPadding(dp(22),dp(8),dp(22),dp(6));
        EditText name=new EditText(this),author=new EditText(this);
        name.setHint("方案名称");author.setHint("作者昵称（可选）");
        name.setSingleLine();author.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        author.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        add(box,name,-1,0);add(box,author,-1,8);
        new AlertDialog.Builder(this).setTitle("保存当前布局").setView(box).setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,w)->{
                String title=name.getText().toString().trim(),by=author.getText().toString().trim();
                store(snapshot(title.isEmpty()?device()+" 布局":title,by.isEmpty()?"匿名":by));
            }).show();
    }
    private void store(Preset p){
        try{
            List<Preset> mine=items(MINE);
            if(mine.size()>=30){toast("已保存 30 个预设，请先删除不需要的方案");return;}
            String json=p.json().toString();
            if(p.in(mine)){toast("该预设已保存");return;}
            mine.add(0,Preset.file(json));
            if(!save(MINE,mine)){toast("保存失败");return;}
            tab=2;render();toast("已保存至「我的」");
        }catch(JSONException e){toast("请检查预设名称、作者或参数");}
    }
    private void remove(Preset p){
        try{
            List<Preset> mine=items(MINE);
            mine.removeIf(p::sameAs);
            if(save(MINE,mine))render();else toast("删除失败");
        }catch(JSONException e){toast("删除失败");}
    }
    private void share(Preset p){
        new AlertDialog.Builder(this).setTitle("分享预设")
            .setItems(new String[]{"导出 JSON 文件","分享 JSON 文本"},(dialog,which)->{
                if(which==0){export(p);return;}
                try{
                    Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT,p.json().toString());
                    startActivity(Intent.createChooser(send,"分享预设"));
                }catch(JSONException|ActivityNotFoundException e){toast("无法分享预设");}
            }).show();
    }
    private void importOptions(){
        new AlertDialog.Builder(this).setTitle("导入预设")
            .setItems(new String[]{"选择 JSON 文件","粘贴 JSON 文本"},(dialog,which)->{
                if(which==0){open();return;}
                EditText input=new EditText(this);
                input.setHint("在这里粘贴预设");input.setMaxLines(6);
                input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Preset.FILE_LIMIT+1)});
                new AlertDialog.Builder(this).setTitle("粘贴预设").setView(input)
                    .setNegativeButton("取消",null).setPositiveButton("导入",(d,w)->{
                        try{store(Preset.file(input.getText().toString()));}
                        catch(JSONException e){toast("预设内容无效，未导入");}
                    }).show();
            }).show();
    }
    private void open(){
        try{
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*"),OPEN);
        }catch(ActivityNotFoundException e){toast("未找到文件选择器");}
    }
    private void export(Preset p){
        try{
            pendingFile=p.json().toString(2);
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE,"statusbar-"+p.model.replaceAll("[^A-Za-z0-9_-]","_")+".json"),SAVE);
        }catch(JSONException|ActivityNotFoundException e){toast("无法导出预设");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||(request!=OPEN&&request!=SAVE))return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){toast("请选择文档文件");return;}
        String file=pendingFile;pendingFile=null;
        new Thread(()->{
            try{
                if(request==OPEN){
                    try(InputStream in=getContentResolver().openInputStream(uri)){
                        Preset p=Preset.file(Preset.read(in,Preset.FILE_LIMIT));
                        runOnUiThread(()->{if(!isDestroyed())store(p);});
                    }
                }else if(file!=null){
                    try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                        out.write(file.getBytes(StandardCharsets.UTF_8));
                    }
                    runOnUiThread(()->toast("已导出 JSON 文件，可分享给其他用户"));
                }
            }catch(IOException|JSONException|RuntimeException e){
                runOnUiThread(()->toast(request==OPEN?"无法导入，请选择有效的预设 JSON 文件":"导出失败"));
            }
        },"PresetFile").start();
    }
    private void submit(){
        if(uploading||fetching)return;
        if(!readSettings()){toast("请先连接 LSPosed 并勾选系统界面");return;}
        Preset preset=snapshot("日常布局","匿名");
        LinearLayout box=stack(false);box.setPadding(dp(20),0,dp(20),0);
        Preview preview=new Preview(this,preset.merged(current),settings);
        preview.setBackground(round(bg,16));add(box,preview,68,10);
        EditText name=new EditText(this);
        name.setSingleLine();name.setHint("方案名称（可选）");
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        add(box,name,-1,10);
        info(box,preset.market+" · "+preset.system+"\n"+preset.dpi+" dpi · 14 项布局参数\n将匿名公开以上信息及机型代号。校验通过后立即展示。",9);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("分享到社区").setView(box)
            .setNegativeButton("取消",null).setPositiveButton("确认上传",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String title=name.getText().toString().trim();
            if(!title.isEmpty()&&!title.matches("[\\p{L}\\p{N} +()·._-]{1,24}")){
                name.setError("请使用文字、数字或常用分隔符");return;
            }
            try{
                String json=preset.json().put("name",title.isEmpty()?preset.name:title).toString();
                dialog.dismiss();upload(json);
            }catch(JSONException e){toast("无法生成预设");}
        });
    }
    private void upload(String json){
        uploading=true;render();
        new Thread(()->{
            HttpURLConnection c=null;
            String message;boolean ok=false;
            try{
                c=(HttpURLConnection)new URL(FEED).openConnection();
                c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                byte[] bytes=json.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
                int status=c.getResponseCode();
                if(status==200||status==201){
                    try(InputStream in=c.getInputStream()){
                        org.json.JSONObject result=new org.json.JSONObject(Preset.read(in,1024));
                        ok=result.optBoolean("saved")||result.optBoolean("duplicate");
                        if(!ok)throw new IOException();
                        message=result.optBoolean("duplicate")?"该预设已在社区中":"已分享到社区";
                    }
                }else message=status==403?"当前网络无法访问社区（403）":status==429?"投稿较多，请稍后再试":status==400?"机型或参数格式不符合要求":"上传失败，请稍后再试";
            }catch(Exception e){message="未能确认上传结果，请刷新社区查看";}
            finally{if(c!=null)c.disconnect();}
            String result=message;boolean success=ok;
            runOnUiThread(()->{if(isDestroyed())return;uploading=false;toast(result);if(success)sync();else render();});
        },"UploadPreset").start();
    }
    private void sync(){
        if(fetching||uploading)return;
        loaded=true;fetching=true;feedError="";render();
        new Thread(()->{
            HttpURLConnection connection=null;
            String failure="";
            try{
                connection=(HttpURLConnection)new URL(FEED).openConnection();
                connection.setConnectTimeout(6000);connection.setReadTimeout(8000);
                connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);
                int status=connection.getResponseCode();
                if(status==429)failure="刷新太频繁，请稍后再试。";
                else if(status==403)failure="当前网络无法访问社区（403）。";
                else if(status!=200)failure="社区暂时不可用（"+status+"），请稍后刷新。";
                else try(InputStream in=connection.getInputStream()){
                    List<Preset> feed=Preset.catalog(Preset.read(in,Preset.CATALOG_LIMIT));
                    if(!save(COMMUNITY,feed))failure="预设缓存保存失败。";
                }
            }catch(JSONException e){
                failure="无法识别社区返回的预设。";
            }catch(IOException|RuntimeException e){
                failure="无法连接社区，请检查网络后刷新。";
            }finally{if(connection!=null)connection.disconnect();}
            String result=failure;
            runOnUiThread(()->{
                if(isDestroyed())return;
                fetching=false;feedError=result;loaded=result.isEmpty();render();
            });
        },"PresetCatalog").start();
    }
}
