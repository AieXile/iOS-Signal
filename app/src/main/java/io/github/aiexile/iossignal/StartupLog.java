package io.github.aiexile.iossignal;

import java.text.SimpleDateFormat;
import java.util.*;

/** One bounded row per SystemUI start. The final update also contains the entry
 * so the two broadcasts may be delivered in either order. */
record StartupLog(long start,int pid,String entry,boolean sent,long end,String result,boolean resultSent) {
    static final String TAG="iOS27StatusBar";
    static final int LIMIT=5;
    private static final String EMPTY="暂无启动记录。请确认新版模块已加载，部分系统可能限制启动通知。\n";

    String encode(){
        return start+"\t"+pid+"\t"+entry+"\t"+sent+"\t"+end+"\t"+result+"\t"+resultSent;
    }
    static StartupLog parse(String row){
        if(row==null||row.length()>3072||row.contains("\n")||row.contains("\r"))return null;
        String[] fields=row.split("\t",-1);
        if(fields.length!=7||!fields[2].startsWith("SystemUI entry "))return null;
        try{
            return new StartupLog(Long.parseLong(fields[0]),Integer.parseInt(fields[1]),fields[2],
                Boolean.parseBoolean(fields[3]),Long.parseLong(fields[4]),fields[5],Boolean.parseBoolean(fields[6]));
        }catch(NumberFormatException ignored){return null;}
    }
    private static List<StartupLog> rows(String history){
        List<StartupLog> rows=new ArrayList<>();
        for(String line:history.split("\n")){
            StartupLog row=parse(line);
            if(row!=null)rows.add(row);
        }
        return rows;
    }
    String merge(String history){
        List<StartupLog> rows=rows(history);
        for(StartupLog row:rows)
            if(row.start==start&&row.pid==pid&&row.end!=0&&end==0)return history;
        rows.removeIf(r->r.start==start&&r.pid==pid);
        rows.add(this);
        rows.sort(Comparator.comparingLong(StartupLog::start).reversed());
        StringJoiner output=new StringJoiner("\n");
        for(int i=0;i<Math.min(LIMIT,rows.size());i++)output.add(rows.get(i).encode());
        return output.toString();
    }
    static String render(String history,boolean logs){
        SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.ROOT);
        StringBuilder out=new StringBuilder(logs?
            "本模块调用 LSPosed log 的消息副本 · 非框架原始日志 · 本地时间\n":
            "SystemUI 模块启动记录 · 本地时间 · 最新在前 · 缺少完成记录不能单独证明崩溃\n");
        List<StartupLog> rows=rows(history);
        if(rows.isEmpty())out.append(EMPTY);
        for(StartupLog r:rows){
            String prefix=date.format(r.start)+" pid="+r.pid+" ";
            if(logs){
                if(r.sent)out.append(prefix).append(TAG).append("  ").append(r.entry).append('\n');
                if(r.resultSent)out.append(date.format(r.end)).append(" pid=").append(r.pid)
                    .append(" ").append(TAG).append("  ").append(r.result).append('\n');
                if(!r.sent||(r.end!=0&&!r.resultSent))out.append(prefix).append("部分日志未能写入框架\n");
            }else{
                out.append(prefix).append(r.entry.replace("SystemUI entry ","模块版本 ")).append("\n  ");
                if(r.end==0)out.append("未收到完成记录");
                else{
                    if(r.end>=r.start)out.append("启动耗时 ").append(r.end-r.start).append(" ms · ");
                    out.append(r.result.replace("Ready · ","初始化完成 · "));
                }
                out.append('\n');
            }
        }
        return out.toString();
    }
}
