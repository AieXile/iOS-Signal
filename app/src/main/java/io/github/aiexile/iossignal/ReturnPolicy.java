package io.github.aiexile.iossignal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Main-thread only. No history is persisted or included in diagnostics. */
final class ReturnPolicy {
    static final String ENABLED="return_enabled", APPLE="return_apple",
        SETTINGS="return_settings", NOTIFICATIONS="return_notifications",
        ALIASES="return_aliases", BLOCKED="return_blocked";
    enum Option {
        SIZE("size",8,16,10), WEIGHT("weight",100,900,500), ARROW("arrow",60,140,100),
        LEFT("left_tenths",0,300,0), GAP("gap",0,12,4), OFFSET("offset",-6,6,0), DURATION("duration",0,600,280),
        TIMEOUT("timeout",0,60,0);
        final String key;
        final int min,max,initial;
        Option(String key,int min,int max,int initial){
            this.key="return_"+key;this.min=min;this.max=max;this.initial=initial;
        }
        int limit(int n){return Math.max(min,Math.min(max,n));}
    }

    // Left edge of the visible screen at the top of the arrow, in physical pixels.
    static int cornerEdge(int cx,int cy,int radius,float y){
        if(radius<=0||y>=cy)return 0;
        double dy=Math.min(radius,cy-y);
        return Math.max(0,(int)Math.ceil(cx-Math.sqrt((double)radius*radius-dy*dy)));
    }
    // The prompt can begin outside the clock frame. Reserve only the overlapping part.
    static int overlap(int left,int width){
        return width<=0?0:Math.max(0,left+width);
    }
    static int clockLeft(int normal,int promptEnd,int capsule){
        return Math.max(normal,promptEnd+capsule);
    }
    static int promptWidth(int limit,int clockBody,int left,int capsule){
        return Math.max(0,limit-clockBody-left-capsule);
    }
    static boolean isTransient(String pkg){
        return pkg!=null&&(pkg.equals("android")||pkg.equals(Protocol.SYSTEM)
            ||pkg.endsWith(".permissioncontroller")||pkg.endsWith(".intentresolver")
            ||pkg.endsWith(".securitypermission"));
    }
    // ColorOS reports flexible tasks with a caption as mode 100 in app-enter
    // callbacks, even when RunningTaskInfo still says fullscreen (1).
    static boolean floatingMode(int mode,boolean caption){
        return mode==2||mode==5||mode==100||caption;
    }
    static boolean sidebar(String caller,String source){
        return "com.coloros.smartsidebar".equals(caller)||"com.oplus.smartsidebar".equals(caller)
            ||source.toLowerCase(java.util.Locale.ROOT).contains("sidebar");
    }

    record Task(int id,String pkg,String title){
        boolean matches(int other,String name){return id==other&&pkg.equals(name);}
    }
    private final Set<String> blocked=new HashSet<>();
    private final Map<String,String> aliases=new HashMap<>();
    enum Scene { NONE, APP, SETTINGS, NOTIFICATION }
    // A single task-stack sample. Never retain Android TaskInfo, Intents or URLs.
    record Page(int component,int depth,boolean link,boolean settings,boolean history){}
    private static Scene destination(Task task,boolean settings){
        return settings||task.pkg.equals("com.android.settings")||task.pkg.equals("com.oplus.wirelesssettings")
            ?Scene.SETTINGS:Scene.APP;
    }
    // The same last-delivered Intent can be reported on many resumes. Keep only bounded,
    // in-memory delivery identifiers. Callbacks may be dispatched on binder threads.
    static final class Deliveries {
        private final int[] recent=new int[32];
        private int size,head;
        synchronized boolean accept(int delivery){
            for(int i=0;i<size;i++)if(recent[i]==delivery)return false;
            recent[head]=delivery;
            head=(head+1)%recent.length;
            size=Math.min(size+1,recent.length);
            return true;
        }
        synchronized void reset(){size=head=0;}
    }
    // An activity's original caller and Intent can survive many unrelated task switches.
    record Launch(int fromId,String from,Task to,String caller,String source,boolean first,
                  boolean newLink,boolean settings,boolean fromHistory,long time){
        // launch_source_type is stored on the task. A resume can repeat its original
        // launcherWorkspace value even when only the login activity has finished.
        boolean fromHome(){return "com.android.launcher".equals(from);}
        boolean explicitSwitch(){return source.startsWith("launcherRecent")||fromHome();}
        boolean launcher(){
            // A fresh link delivered by the exiting app can reuse a task originally
            // started on the workspace. A plain resume has no such delivery.
            return fromHome()||source.startsWith("launcher")
                &&!(source.equals("launcherWorkspace")&&newLink&&from!=null&&from.equals(caller));
        }
        boolean interruptsResume(){return fromHome()||first&&launcher();}
        boolean notification(){return source.equals("localnotification")||source.equals("opushnotification");}
        // ColorOS's Fluid Cloud opens a VIEW on behalf of the foreground app. Its
        // caller can be Metis even when the exit activity has already disappeared.
        boolean cloudLink(){return newLink&&"com.oplus.metis".equals(caller);}
        Scene scene(Task origin,boolean clicked){
            if(origin==null||origin.id==to.id||origin.pkg.equals(to.pkg)
                    ||fromHistory||launcher())
                return Scene.NONE;
            if(cloudLink()&&!clicked)return destination(to,settings);
            // The notification source can survive the exit activity and its task ID.
            if(clicked||notification())return Scene.NOTIFICATION;
            boolean transientFrom=isTransient(from);
            if(!origin.matches(fromId,from)&&!transientFrom)return Scene.NONE;
            // A newly created VIEW entry can be forwarded by a browser or a resolver.
            if(!(first&&newLink)
                    &&((!origin.pkg.equals(caller)&&!(transientFrom&&(newLink||isTransient(caller))))
                        ||(!first&&!newLink)))
                return Scene.NONE;
            return destination(to,settings);
        }
    }
    private record Hop(Task task,Scene scene){}
    private static final int LIMIT=8;
    // Keep launch evidence and the signals that veto it for the same interval.
    private static final long SIGNAL_MS=2000;
    private final ArrayList<Hop> path=new ArrayList<>();
    private final ArrayList<Launch> pending=new ArrayList<>();
    private Task current,returning,waiting;
    private long deadline,clickTime;
    private String clickPackage;
    private boolean clickConfirmed;
    private Map<Integer,Page> lastPages=Map.of();
    private enum Window { OPEN, CREATED, FLOATING }
    private record Hint(Window window,long time){}
    private final Map<Integer,Hint> hints=new HashMap<>();
    private int overlay=-1;
    private long recentsUntil;
    private String detection="等待跳转";
    String detection(){return detection;}
    private boolean inRecents(long time){return recentsUntil>0&&time<=recentsUntil;}
    // A window hint received during recents must not become valid after the veto expires.
    private Window window(int id,long time){
        Hint hint=hints.get(id);
        return hint!=null&&time-hint.time<=SIGNAL_MS?hint.window:null;
    }
    boolean floating(int id,long time){return id>=0&&(overlay==id||window(id,time)==Window.FLOATING);}
    void opened(int id,long time){
        if(!inRecents(time)&&!floating(id,time))hints.put(id,new Hint(Window.OPEN,time));
    }
    void created(int id,long time){
        if(!inRecents(time)&&!floating(id,time))hints.put(id,new Hint(Window.CREATED,time));
    }
    void windowed(int id,long time){
        // A flexible window may keep reporting fullscreen in TaskInfo. Keep the veto
        // until another foreground task is observed, even after launch hints expire.
        overlay=id;
        hints.put(id,new Hint(Window.FLOATING,time));
        pending.removeIf(event->event.to.id==id||event.fromId==id);
        if(waiting!=null&&waiting.id==id)waiting=null;
        clickPackage=null;
        detection="已忽略小窗";
    }
    private void discardLaunchHints(){
        hints.values().removeIf(hint->hint.window!=Window.FLOATING);
    }
    void recents(long time){
        recentsUntil=time+SIGNAL_MS;
        discardLaunchHints();
        if(time>=clickTime)clickPackage=null;
    }
    private boolean showSettings=true,showNotifications=true;

    static String clean(String name){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<name.length()&&out.length()<64;){
            int cp=name.codePointAt(i);
            i+=Character.charCount(cp);
            if(!Character.isISOControl(cp)&&Character.getType(cp)!=Character.FORMAT
                    &&cp!=0x2028&&cp!=0x2029)out.appendCodePoint(cp);
        }
        return out.toString().trim();
    }
    private static String blockKey(String line){
        String key=line.trim();
        // The display label limit must not truncate a package ID.
        return key.length()>64&&key.matches("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)+")?key:clean(key);
    }
    // Only the settings picker resolves legacy labels. Keep unmatched rules removable.
    static Set<String> selectedApps(String saved,Map<String,String> titles){
        Set<String> keys=new HashSet<>();
        for(String line:saved.split("\n")){
            String key=blockKey(line);
            if(!key.isEmpty())keys.add(key);
        }
        Set<String> selected=new HashSet<>(keys);
        titles.forEach((pkg,title)->{
            if(keys.contains(title)&&!titles.containsKey(title)){
                selected.remove(title);
                selected.add(pkg);
            }
        });
        return selected;
    }
    void configure(String exclude,String names,boolean settings,boolean notifications){
        showSettings=settings;
        showNotifications=notifications;
        blocked.clear();
        aliases.clear();
        for(String line:exclude.split("\n")){
            String key=blockKey(line);
            if(!key.isEmpty())blocked.add(key);
        }
        for(String line:names.split("\n")){
            int split=line.indexOf('=');
            if(split<1)continue;
            String name=clean(line.substring(split+1));
            if(!name.isEmpty())aliases.put(clean(line.substring(0,split)),name);
        }
        if(excluded(current)||excluded(returning))clear();
        else prune(null);
    }
    String label(Task app){return aliases.getOrDefault(app.pkg,aliases.getOrDefault(app.title,app.title));}
    private boolean excluded(Task t){return t!=null&&(blocked.contains(t.pkg)||blocked.contains(t.title));}
    Task current(){return current;}
    Task previous(){return returning!=null||path.isEmpty()?null:path.get(path.size()-1).task;}
    int depth(){return path.size();}
    void clear(){
        current=returning=waiting=null;
        path.clear();pending.clear();clickPackage=null;
        lastPages=Map.of();hints.clear();overlay=-1;recentsUntil=0;
    }
    // The prompt's timer belongs only to the confirmed chain. A new launch can already be in flight.
    void dismiss(){path.clear();}
    // The notification key is user|package|id|tag|uid[|group]. Keep only the package.
    static String notificationPackage(String key,int owner){
        if(key==null)return null;
        int first=key.indexOf('|'),end=key.indexOf('|',first+1);
        if(first<1||end<=first+1||!Integer.toString(owner).equals(key.substring(0,first)))return null;
        return key.substring(first+1,end);
    }
    void clicked(String pkg,long time,boolean confirmed){
        if(current==null||returning!=null||pkg==null||current.pkg.equals(pkg))return;
        if(clickPackage!=null&&time<clickTime)return;
        clickConfirmed=confirmed||clickConfirmed&&pkg.equals(clickPackage)&&time-clickTime<=250;
        clickPackage=pkg;clickTime=time;
    }
    void enter(Launch launch){
        if(floating(launch.to.id,launch.time)||floating(launch.fromId,launch.time))return;
        if(pending.size()==LIMIT)pending.remove(0);
        pending.add(launch);
    }
    void beginReturn(long time){
        returning=previous();
        pending.clear();waiting=null;clickPackage=null;
        discardLaunchHints();recentsUntil=0;
        deadline=time+1500;
    }
    private boolean allowed(Scene scene){
        return scene==Scene.APP||scene==Scene.SETTINGS&&showSettings
            ||scene==Scene.NOTIFICATION&&showNotifications;
    }
    // Cut the chain at a broken edge. Never jump past a blocked or invalid task.
    private void prune(Map<Integer,String> running){
        for(int i=path.size()-1;i>=0;i--){
            Hop hop=path.get(i);
            if(!allowed(hop.scene)||excluded(hop.task)
                    ||running!=null&&!hop.task.pkg.equals(running.get(hop.task.id))){
                path.subList(0,i+1).clear();
                break;
            }
        }
    }
    private Scene classify(Task next,Launch launch,Page page,long time){
        long at=launch==null?time:launch.time;
        if(current==null||current.id==next.id||current.pkg.equals(next.pkg)
                ||launch!=null&&launch.explicitSwitch()){
            detection="普通切换";
            return Scene.NONE;
        }
        // Banner click confirmation can follow the task callback by a few frames.
        // Match only the next app, and never carry a click across an intervening switch.
        boolean clicked=next.pkg.equals(clickPackage)&&at>=clickTime-200&&at-clickTime<=SIGNAL_MS;
        if(clicked&&clickConfirmed){
            detection="通知点击";
            return Scene.NOTIFICATION;
        }
        if(launch!=null&&(launch.launcher()||launch.fromHistory)){
            detection="普通切换";
            return Scene.NONE;
        }
        Scene direct=launch==null?Scene.NONE:launch.scene(current,clicked);
        if(direct==Scene.APP||direct==Scene.SETTINGS){
            detection=launch.cloudLink()?"流体云链接":"应用回调";
            return direct;
        }
        if(inRecents(at)){
            detection="普通切换";
            return Scene.NONE;
        }
        if(clicked||direct==Scene.NOTIFICATION){
            detection="通知";
            return Scene.NOTIFICATION;
        }
        // The entry activity may have already finished by the time ColorOS reports the
        // destination. Detect the launch independently from the two adjacent task samples.
        Page old=lastPages.get(next.id);
        boolean grew=page!=null&&old!=null&&page.depth>old.depth;
        boolean changed=page!=null&&old!=null&&page.component!=old.component&&page.depth>=old.depth;
        boolean added=page!=null&&old==null&&!lastPages.isEmpty()&&!page.history&&(page.link||page.settings);
        Window hint=window(next.id,time);
        boolean newTask=hint==Window.CREATED,open=hint==Window.OPEN;
        if(!newTask&&!open&&!grew&&!changed&&!added){
            detection="未检测到新页面";
            return Scene.NONE;
        }
        detection=newTask?"任务创建":open?"窗口打开":"任务页面变化";
        return destination(next,launch!=null&&launch.settings||page!=null&&page.settings);
    }
    // No new launch is required when the same app changes tasks, or when finishing
    // the top activity reveals the exact previous task. Never infer a return by label.
    private boolean resume(Task next,Launch launch,Map<Integer,String> running,long time){
        if(current==null||path.isEmpty()||excluded(next)||!next.pkg.equals(running.get(next.id))
                ||inRecents(time)||launch!=null&&(launch.explicitSwitch()||launch.launcher()&&launch.first))
            return false;
        if(current.pkg.equals(next.pkg)){
            detection="应用内切换";
        }else if(previous().matches(next.id,next.pkg)&&!next.pkg.equals(clickPackage)
                &&(launch==null||!launch.notification()&&!launch.first&&!launch.newLink)){
            path.remove(path.size()-1);
            detection="逐级返回";
        }else return false;
        current=next;
        clickPackage=null;
        return true;
    }
    private void advance(Task next,Scene scene,Map<Integer,String> running){
        clickPackage=null;recentsUntil=0;
        if(!allowed(scene)||excluded(current)||excluded(next)||!next.pkg.equals(running.get(next.id))
                ||!current.pkg.equals(running.get(current.id))){
            path.clear();
        }else{
            for(int i=path.size()-1;i>=0;i--){
                if(path.get(i).task.id==next.id){
                    path.subList(i,path.size()).clear();
                    current=next;
                    return;
                }
            }
            if(path.size()==LIMIT)path.remove(0);
            path.add(new Hop(current,scene));
        }
        current=next;
    }
    private int lastEnter(Task task){
        for(int i=pending.size()-1;i>=0;i--)
            if(pending.get(i).to.matches(task.id,task.pkg))return i;
        return -1;
    }
    // The last callback can arrive before the notification click or task transition.
    // An intermediate task has already left the foreground, so never wait for it.
    private boolean replay(int end,Map<Integer,String> running,Map<Integer,Page> pages,long time,boolean wait){
        boolean moved=false;
        for(int i=0;i<=end;i++){
            Launch event=pending.get(i);
            Task next=event.to;
            if(current==null)current=next;
            else if(current.matches(next.id,next.pkg)){
                if(event.fromHome()||event.launcher()&&inRecents(event.time))path.clear();
            }else{
                if(!resume(next,event,running,time)){
                    Scene scene=classify(next,event,pages.get(next.id),time);
                    if(wait&&!moved&&i==end&&scene==Scene.NONE&&!event.launcher()&&!event.fromHistory
                            &&!pages.isEmpty()&&awaitSignals(next,time))return false;
                    advance(next,scene,running);
                }
                moved=true;
            }
            hints.remove(next.id);
        }
        pending.subList(0,end+1).clear();
        return true;
    }
    // Returns false while a task sample and ColorOS's independent enter callback are converging.
    boolean observe(Task now,Map<Integer,String> running,long time){
        return observe(now,running,Map.of(),time);
    }
    boolean observe(Task now,Map<Integer,String> running,Map<Integer,Page> pages,long time){
        if(now==null){clear();return true;}
        hints.values().removeIf(hint->time-hint.time>SIGNAL_MS);
        if(floating(now.id,time))return true;
        overlay=-1;
        if(excluded(now)){clear();return true;}
        pending.removeIf(event->time-event.time>SIGNAL_MS);
        if(time-clickTime>SIGNAL_MS)clickPackage=null;
        int end=lastEnter(now);
        // The next app may be on top before the previous 160 ms confirmation finishes.
        // Preserve a sampled intermediate task only if it is live and has launch evidence.
        if(waiting!=null&&current!=null&&!waiting.matches(now.id,now.pkg)){
            Task middle=waiting;
            waiting=null;
            if(current.matches(now.id,now.pkg)){
                if(!current.pkg.equals(middle.pkg))path.clear();
            }else if(middle.pkg.equals(running.get(middle.id))){
                int index=lastEnter(middle);
                if(index<0){
                    if(!resume(middle,null,running,time))
                        advance(middle,classify(middle,null,pages.get(middle.id),time),running);
                    hints.remove(middle.id);
                }else if(end<0)replay(index,running,pages,time,false);
            }
        }
        if(returning!=null){
            if(returning.matches(now.id,now.pkg)){
                // A matching top alone is insufficient after a detour through recents or another app.
                if(inRecents(time))path.clear();
                for(int i=0;i<=end;i++){
                    Launch event=pending.get(i);
                    if(event.interruptsResume()||!event.to.matches(now.id,now.pkg)){path.clear();break;}
                }
                if(end>=0)pending.subList(0,end+1).clear();
                if(!path.isEmpty())path.remove(path.size()-1);
                returning=null;
            }else if(current.matches(now.id,now.pkg)&&time<deadline)return false;
            else{
                clear();
                current=now;
                return true;
            }
        }else if(end>=0){
            // Replay confirmed transitions even when the final top equals the initial top,
            // or both app enters beat the first task sample after leaving HOME.
            if(!replay(end,running,pages,time,true))return false;
        }else if(current!=null&&!current.matches(now.id,now.pkg)){
            if(awaitSignals(now,time))return false;
            if(!resume(now,null,running,time))advance(now,classify(now,null,pages.get(now.id),time),running);
            pending.clear();
        }
        hints.remove(now.id);
        lastPages=pages;
        waiting=null;current=now;
        prune(running);
        return true;
    }
    private boolean awaitSignals(Task now,long time){
        if(waiting==null||!waiting.matches(now.id,now.pkg)){
            waiting=now;deadline=time+160;
        }
        return time<deadline;
    }
    static boolean valid(Task current,Task target,Task foreground,Map<Integer,String> running){
        return current!=null&&target!=null&&foreground!=null
            &&current.matches(foreground.id,foreground.pkg)&&target.pkg.equals(running.get(target.id))
            &&current.id!=target.id&&!current.pkg.equals(target.pkg);
    }

    /** Observe the system gesture passively. Leaving the slop area cancels for the entire stream. */
    static final class Tap {
        private float x,y;
        private long start;
        private boolean armed;
        void down(float x,float y,long time){this.x=x;this.y=y;start=time;armed=true;}
        void cancel(){armed=false;}
        boolean move(float x,float y,float slop){
            float dx=x-this.x,dy=y-this.y;
            if(dx*dx+dy*dy>slop*slop)cancel();
            return armed;
        }
        boolean up(float x,float y,float slop,long time,int limit){
            move(x,y,slop);
            boolean hit=armed&&time>=start&&time-start<limit;
            cancel();
            return hit;
        }
    }
}
