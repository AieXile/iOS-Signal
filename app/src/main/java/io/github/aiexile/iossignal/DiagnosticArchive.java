package io.github.aiexile.iossignal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.*;

final class DiagnosticArchive {
    static final int MAX_ATTACHMENT=8*1024*1024;
    interface Attachment { InputStream open() throws IOException; }

    private static void write(ZipOutputStream zip,String name,byte[] bytes)throws IOException{
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
    // Read the optional attachment before opening its ZIP entry so a read
    // failure or oversized file does not leave a partial log in the archive.
    static String export(OutputStream stream,String report,String history,List<String> apks,
                         Attachment attachment)throws IOException{
        String status="已导出"+(apks.isEmpty()?"诊断包":"完整适配包");
        try(ZipOutputStream zip=new ZipOutputStream(stream)){
            zip.setLevel(1);
            write(zip,"report.txt",report.getBytes(StandardCharsets.UTF_8));
            write(zip,"startup.txt",StartupLog.render(history,false).getBytes(StandardCharsets.UTF_8));
            write(zip,"lsposed.txt",StartupLog.render(history,true).getBytes(StandardCharsets.UTF_8));
            if(attachment!=null){
                byte[] bytes=null;
                try(InputStream in=attachment.open()){
                    bytes=in.readNBytes(MAX_ATTACHMENT+1);
                }catch(IOException|RuntimeException e){bytes=null;}
                if(bytes==null||bytes.length==0)status+="，原始日志无法读取，已跳过";
                else if(bytes.length>MAX_ATTACHMENT)status+="，原始日志超过 8 MiB，已跳过";
                else{
                    boolean packed=bytes.length>=4&&bytes[0]=='P'&&bytes[1]=='K'&&bytes[2]==3&&bytes[3]==4;
                    write(zip,packed?"lsposed-original.zip":"lsposed-original.log",bytes);
                    status+="，已附原始日志";
                }
            }
            byte[] buffer=new byte[65536];
            int index=0;
            for(String path:apks){
                try(FileInputStream in=new FileInputStream(path)){
                    zip.putNextEntry(new ZipEntry(index==0?"SystemUI.apk":"SystemUI-split-"+index+".apk"));
                    for(int n;(n=in.read(buffer))!=-1;)zip.write(buffer,0,n);
                    zip.closeEntry();index++;
                }
            }
        }
        return status;
    }
}
