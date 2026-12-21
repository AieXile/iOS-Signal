package io.github.aiexile.iossignal;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.Base64;

/** Random installation credential. Never exported in a preset, log or device backup. */
final class CommunityKey {
    private static String cached;
    static synchronized String get(Context context)throws IOException{
        if(cached!=null)return cached;
        Path file=context.getNoBackupFilesDir().toPath().resolve("community.key");
        if(!Files.exists(file)){
            byte[] bytes=new byte[32];
            new SecureRandom().nextBytes(bytes);
            Files.write(file,Base64.getUrlEncoder().withoutPadding().encode(bytes),StandardOpenOption.CREATE_NEW);
        }
        String value=new String(Files.readAllBytes(file),java.nio.charset.StandardCharsets.US_ASCII);
        if(!value.matches("[A-Za-z0-9_-]{43}"))throw new IOException("community key");
        return cached=value;
    }
}
