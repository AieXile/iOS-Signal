package io.github.aiexile.iossignal;

import java.text.SimpleDateFormat;
import java.util.*;

/** One in-memory buffer per process. Only pass fixed labels and non-identifying state. */
final class ModuleLog {
    static final int EVENTS=160, ERRORS=10, TRACE=16000, ALL_TRACES=24000;
    private static final ModuleLog current=new ModuleLog();
    private final ArrayDeque<Event> history=new ArrayDeque<>();
    private final Map<String,String> last=new LinkedHashMap<>();
    private final LinkedHashMap<String,Failure> failures=new LinkedHashMap<>();
    private int dropped,discarded;
    private record Event(long time,String source,String state){}
    private static final class Failure {
        String trace;
        long time;
        int count;
    }

    static void event(String source,String state){
        current.record(System.currentTimeMillis(),source,state);
    }
    static void error(String stage,Throwable e){
        try{current.failure(System.currentTimeMillis(),stage,e);}
        catch(RuntimeException ignored){/* Diagnostics must not replace the original error. */}
    }
    static String report(){return current.snapshot();}
    static void clear(){current.reset();}

    synchronized void reset(){
        history.clear();last.clear();failures.clear();dropped=discarded=0;
    }
    synchronized void record(long time,String source,String state){
        state=Protocol.bounded(state,180);
        if(state.equals(last.get(source)))return;
        if(last.size()>=EVENTS&&!last.containsKey(source))last.remove(last.keySet().iterator().next());
        last.put(source,state);
        if(history.size()==EVENTS){history.removeFirst();dropped++;}
        history.addLast(new Event(time,source,state));
    }
    synchronized void failure(long time,String stage,Throwable e){
        String key=stage+" · "+e.getClass().getName();
        Failure f=failures.remove(key);
        if(f==null){
            f=new Failure();
            if(failures.size()==ERRORS){failures.remove(failures.keySet().iterator().next());discarded++;}
        }
        f.count++;
        // Repeated draw failures must not walk a stack every frame.
        if(f.trace==null||time-f.time>=5000||time<f.time){
            f.trace=trace(e);
            f.time=time;
            record(time,"异常 "+stage,e.getClass().getName());
        }
        failures.put(key,f);
    }
    static String trace(Throwable error){
        StringBuilder out=new StringBuilder();
        append(out,error,"",new IdentityHashMap<>());
        return Protocol.bounded(out.toString(),TRACE);
    }
    private static void append(StringBuilder out,Throwable e,String prefix,IdentityHashMap<Throwable,Boolean> seen){
        if(out.length()>TRACE)return;
        if(seen.size()>=32){out.append("\n（异常链已截断）");return;}
        if(seen.put(e,Boolean.TRUE)!=null){out.append("\n[循环引用]");return;}
        // Never include throwable messages, URLs, arguments, notification contents or remote responses.
        out.append('\n').append(prefix).append(e.getClass().getName());
        for(StackTraceElement frame:e.getStackTrace()){
            out.append("\n  at ").append(frame);
            if(out.length()>TRACE)return;
        }
        if(e.getCause()!=null)append(out,e.getCause(),"Caused by: ",seen);
        for(Throwable suppressed:e.getSuppressed())append(out,suppressed,"Suppressed: ",seen);
    }
    synchronized String snapshot(){
        SimpleDateFormat date=new SimpleDateFormat("MM-dd HH:mm:ss.SSS",Locale.ROOT);
        StringBuilder out=new StringBuilder("运行事件 · 本地时间 · 已淘汰 ").append(dropped);
        for(Event e:history)out.append('\n').append(date.format(e.time)).append(' ').append(e.source).append("  ").append(e.state);
        out.append("\n\n捕获异常 · 同位置同类型合并 · 已淘汰 ").append(discarded);
        if(failures.isEmpty())out.append("\n无");
        List<String> keys=new ArrayList<>(failures.keySet());
        int budget=ALL_TRACES;
        for(int i=keys.size()-1;i>=0;i--){
            Failure f=failures.get(keys.get(i));
            out.append('\n').append(keys.get(i)).append(" ×").append(f.count).append(" 样本 ").append(date.format(f.time));
            if(budget<128){out.append("（堆栈已省略）");continue;}
            String text=Protocol.bounded(f.trace,budget);
            out.append(text);
            budget-=text.length();
        }
        return out.toString();
    }
}
