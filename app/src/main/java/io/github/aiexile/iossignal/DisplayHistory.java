package io.github.aiexile.iossignal;

import android.graphics.Canvas;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.*;

/** Process-local transitions. Never retain a View or format a line on every frame. */
final class DisplayHistory {
    static final Ring location=new Ring(20,480), network=new Ring(20,112), labels=new Ring(64,152);
    private static volatile int generation;
    private record Entry(long time,String text){}
    static final class Ring {
        private final ArrayDeque<Entry> entries=new ArrayDeque<>();
        private final int capacity,limit;
        private int dropped;
        Ring(int capacity,int limit){this.capacity=capacity;this.limit=limit;}
        synchronized void add(String text){
            if(entries.size()==capacity){entries.removeFirst();dropped++;}
            entries.addLast(new Entry(System.currentTimeMillis(),Protocol.bounded(text,limit)));
        }
        synchronized void clear(){entries.clear();dropped=0;}
        synchronized void append(StringBuilder out,String title,SimpleDateFormat format){
            out.append(title).append(" · ").append(entries.size()).append(" 条，已覆盖 ").append(dropped).append(" 条\n");
            for(Entry e:entries)out.append(format.format(new Date(e.time))).append(' ').append(e.text).append('\n');
        }
    }
    static void clear(){location.clear();network.clear();labels.clear();generation++;}
    static String report(){
        var format=new SimpleDateFormat("HH:mm:ss.SSS",Locale.ROOT);
        var out=new StringBuilder("显示变化 · 本机时间，宽度单位 px，预留 - 表示未托管，提交仅表示调用了画布绘制\n");
        location.append(out,"时钟与定位",format);
        network.append(out,"网络与制式来源",format);
        labels.append(out,"大号制式",format);
        return Protocol.bounded(out.toString(),Protocol.DISPLAY_LIMIT);
    }

    // Pre-draw eligibility and actual draw callbacks can change independently.
    static final class Track {
        private final String name;
        private String reason,label;
        private int epoch,room,need,reserved;
        private long lastSeen,count;
        private boolean pending;
        Track(String stage,Object host){name=stage+"@"+Integer.toHexString(System.identityHashCode(host));}
        void reset(){pending=true;}
        boolean record(String why,String rat,int room,int need,int reserved){
            lastSeen=System.currentTimeMillis();
            this.room=room;this.need=need;this.reserved=reserved;
            if(!pending&&epoch==generation&&why.equals(reason)&&rat.equals(label)){
                count++;
                return false;
            }
            epoch=generation;pending=false;reason=why;label=rat;count=1;
            labels.add(line());
            return true;
        }
        private String line(){
            return name+" "+(label.isEmpty()?"无":label)+" "+reason+" 可用="+room+
                (need>0?" 需要="+need:"")+" 预留="+(reserved<0?"-":reserved);
        }
        void appendLatest(StringBuilder out,SimpleDateFormat format){
            out.append('\n');
            if(epoch!=generation||reason==null){out.append(name).append(" 暂无记录");return;}
            out.append(format.format(new Date(lastSeen))).append(' ').append(line()).append(" 连续=").append(count);
            if(pending)out.append("（预绘制状态已变，之后尚无绘制记录）");
        }
        void drawn(boolean submitted,Canvas canvas,View host,float left,float width,int color,
                   String rat,int room,int need,int reserved){
            try{
                String why=!submitted?"字形未绘制":(color>>>24)==0?"提交但颜色透明":
                    host.getAlpha()==0?"提交但宿主透明":
                    canvas.quickReject(left,0,left+width,host.getHeight())?"提交但画布区域被裁掉":"已提交";
                record(why,rat,room,need,reserved);
            }catch(RuntimeException|LinkageError e){record("画布状态未知",rat,room,need,reserved);}
        }
    }
}
