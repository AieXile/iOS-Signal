package io.github.aiexile.iossignal;

import java.lang.ref.WeakReference;

/** Only a failed inline draw warrants falling back to the external icon. */
final class InlineCharge {
    private WeakReference<Object> failedBody;
    private int failedIcon;

    // A clipped or cached child can skip drawContent even on its first frame.
    boolean shouldHide(Object body,int id){
        if(failedBody==null)return true;
        if(failedIcon==id&&failedBody.get()==body)return false;
        reset();
        return true;
    }

    void record(Object body,int id,boolean success){
        if(success){reset();return;}
        if(failedBody==null||failedBody.get()!=body)failedBody=new WeakReference<>(body);
        failedIcon=id;
    }

    void reset(){failedBody=null;}
}
