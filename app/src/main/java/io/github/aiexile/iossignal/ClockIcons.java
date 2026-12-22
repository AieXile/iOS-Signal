package io.github.aiexile.iossignal;

import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import static io.github.aiexile.iossignal.Protocol.ClockSlot;

/** Only the two icon strips belonging to the main status clock participate. */
final class ClockIcons {
    private final StatusClock clocks;
    private int mask;
    private boolean sync,hideApps,glyphs,animate,focusEnabled;
    private Boolean locationActive;
    private boolean keyguard;
    void installKeyguard(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> type=Match.owner(cl,Protocol.SYSTEM+".statusbar.policy.KeyguardStateControllerImpl");
        Method method=Match.instance(type,true,"notifyKeyguardState",void.class,boolean.class,boolean.class);
        android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        module.hook(method).intercept(chain->{
            Object result=chain.proceed();
            boolean showing=(boolean)chain.getArg(0)&&!(boolean)chain.getArg(1);
            main.post(()->{
                if(keyguard==showing)return;
                keyguard=showing;
                for(ViewGroup row:rows.keySet()){
                    TextView time=clock(row);
                    if(time!=null)refreshVisibility(row,time);
                }
            });
            return result;
        });
    }
    void installLocation(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> controller=Match.owner(cl,Protocol.SYSTEM+".statusbar.phone.ui.StatusBarIconControllerImpl");
        Method method=Match.instance(controller,true,"setIconVisibility",void.class,String.class,boolean.class);
        android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        module.hook(method).intercept(chain->{
            Object result=chain.proceed();
            if("location".equals(chain.getArg(0))){
                boolean shown=(boolean)chain.getArg(1);
                main.post(()->{
                    if(locationActive!=null&&locationActive==shown)return;
                    locationActive=shown;
                    if((mask&ClockSlot.LOCATION.bit)!=0)changed();
                });
            }
            return result;
        });
    }
    private Protocol.Symbol custom=Protocol.Symbol.NONE,focus=Protocol.Symbol.NONE;
    private ClockGlyph arrow;
    private boolean loaded;
    private void loadGlyphs(XposedInterface module,View row){
        if(loaded)return;
        loaded=true;
        var packages=row.getContext().getPackageManager();
        try{
            ClockGlyph.load(packages.getResourcesForApplication(module.getModuleApplicationInfo()));
        }catch(Exception unavailable){
            try{ClockGlyph.load(packages.getResourcesForApplication(Protocol.APP));}
            catch(Exception ignored){ModuleLog.error("图标加载",ignored);return;}
        }
        if(ClockGlyph.available(Protocol.Symbol.ARROW))arrow=new ClockGlyph(Protocol.Symbol.ARROW);
    }
    final ClockEvents events=new ClockEvents(this::changed);
    private boolean enabled(){return mask!=0||focus!=Protocol.Symbol.NONE||custom!=Protocol.Symbol.NONE;}
    private void changed(){
        focus=focusEnabled?events.focus():Protocol.Symbol.NONE;
        clocks.capsule(events.activity().color);
        ModuleLog.event("时钟联动","胶囊="+(events.activity().color!=0)+" 专注图标="+(focus!=Protocol.Symbol.NONE)+" 定位指示="+locationActive);
        if(!enabled())returns.clear();
        for(ViewGroup row:rows.keySet()){
            row.requestLayout();
            for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).invalidate();
        }
    }
    private int notificationPercent=Protocol.NOTIFICATION_DEFAULT;
    private Method slot,visible,iconScale,visibleState;
    private Field ignored;
    private Class<?> notifications;
    private final RectF bounds=new RectF();
    private int contentsId,frameId,clockId,systemId,notificationId;
    // Visibility used for the last selection, which can differ from both
    // adjacent pre-draws if the ROM temporarily hides the clock in layout.
    private final Map<ViewGroup,Boolean> rows=new WeakHashMap<>();
    private final Set<ImageView> apps=Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<ViewGroup,Protocol.BadgeReturn> returns=new WeakHashMap<>();
    private final Map<ViewGroup,String> moved=new WeakHashMap<>();
    ClockIcons(StatusClock clocks){this.clocks=clocks;}

    void refresh(SharedPreferences prefs){
        mask=ClockSlot.selection(prefs.getInt(Protocol.CLOCK_SLOTS,-1),prefs.getInt(Protocol.LEGACY_CLOCK_SLOTS,0));
        if(prefs.getBoolean(Protocol.AUTO_LOCATION,true))mask|=ClockSlot.LOCATION.bit;
        focusEnabled=prefs.getBoolean(Protocol.FOCUS,false);
        custom=Protocol.Symbol.custom(prefs.getString(Protocol.CUSTOM,"NONE"));
        glyphs=prefs.getBoolean(Protocol.GLYPHS,true);
        animate=prefs.getBoolean(Protocol.ANIMATE,true);
        hideApps=prefs.getBoolean(Protocol.HIDE_APPS,false);
        sync=prefs.getBoolean(Protocol.NOTIFICATION_SIZE,false);
        notificationPercent=prefs.getInt(Protocol.NOTIFICATION_PERCENT,Protocol.NOTIFICATION_DEFAULT);
        events.configure(prefs.getBoolean(Protocol.CAPSULES,false),focusEnabled);
        changed();
        for(ImageView icon:apps){icon.requestLayout();icon.invalidate();}
        for(ViewGroup group:appRows){group.requestLayout();group.invalidate();}
    }

    private void ids(View v){
        if(contentsId!=0)return;
        var r=v.getResources();
        frameId=r.getIdentifier("clock_for_fake","id",Protocol.SYSTEM);
        clockId=r.getIdentifier("clock","id",Protocol.SYSTEM);
        systemId=r.getIdentifier("system_icons","id",Protocol.SYSTEM);
        notificationId=r.getIdentifier("notificationIcons","id",Protocol.SYSTEM);
        contentsId=r.getIdentifier("status_bar_contents","id",Protocol.SYSTEM);
    }
    private TextView clock(View child){
        if(contentsId==0||frameId==0||clockId==0)return null;
        for(ViewParent p=child.getParent();p instanceof View v;p=v.getParent()){
            if(v.getId()!=contentsId)continue;
            View frame=v.findViewById(frameId);
            return frame!=null&&frame.findViewById(clockId) instanceof TextView t?t:null;
        }
        return null;
    }

    private final Rect visibleBounds=new Rect();
    private boolean clockVisible(TextView time){
        if(keyguard||time.length()==0||Color.alpha(time.getCurrentTextColor())==0
                ||time.getWindowVisibility()!=View.VISIBLE||!time.isShown())return false;
        for(View v=time;;){
            if(v.getAlpha()<=.001f||v.getScaleX()==0||v.getScaleY()==0)return false;
            if(!(v.getParent() instanceof View parent))break;
            v=parent;
        }
        return !time.isLaidOut()||time.getGlobalVisibleRect(visibleBounds);
    }
    private void refreshVisibility(ViewGroup row,TextView time){
        row.requestLayout();
        time.invalidate();
        for(ViewGroup layer:returns.keySet())
            for(int i=0;i<layer.getChildCount();i++)layer.getChildAt(i).invalidate();
    }
    // Alpha and window changes need not run either strip's layout.
    private final class Visibility implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        final ViewGroup row;
        final TextView time;
        Visibility(ViewGroup row,TextView time){
            this.row=row;this.time=time;
            row.addOnAttachStateChangeListener(this);
            if(row.isAttachedToWindow())onViewAttachedToWindow(row);
        }
        @Override public void onViewAttachedToWindow(View v){
            v.getViewTreeObserver().addOnPreDrawListener(this);
        }
        @Override public void onViewDetachedFromWindow(View v){
            ViewTreeObserver tree=v.getViewTreeObserver();
            if(tree.isAlive())tree.removeOnPreDrawListener(this);
        }
        @Override public boolean onPreDraw(){
            if(!enabled())return true;
            boolean now=clockVisible(time);
            if(!Objects.equals(rows.get(row),now)){
                rows.put(row,now);
                refreshVisibility(row,time);
            }
            return true;
        }
    }

    void installStatus(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> strip=Class.forName(Protocol.SYSTEM+".statusbar.phone.StatusIconContainer",false,cl);
        Class<?> type=Class.forName(Protocol.SYSTEM+".statusbar.StatusBarIconView",false,cl).asSubclass(ImageView.class);
        slot=Match.instance(type,false,"getSlot",String.class);
        visible=Match.instance(type,true,"isIconVisible",boolean.class);
        ignored=strip.getDeclaredField("mIgnoredSlots");
        ignored.setAccessible(true);
        Method measure=Match.instance(strip,true,"onMeasure",void.class,int.class,int.class);
        Method layout=Match.instance(strip,true,"onLayout",void.class,boolean.class,int.class,int.class,int.class,int.class);
        // A blocked right-side view stays GONE across state changes. It may
        // not trigger a layout, but its clock counterpart still needs one.
        Method set=Match.instance(type,true,"set",boolean.class,
                Class.forName("com.android.internal.statusbar.StatusBarIcon",false,cl));
        module.hook(set).intercept(chain->{
            Object result=chain.proceed();
            if(mask!=0&&chain.getThisObject() instanceof ImageView icon
                    &&icon.getParent() instanceof ViewGroup row&&rows.containsKey(row)){
                try{
                    String name=(String)slot.invoke(icon);
                    if(name!=null&&(mask&ClockSlot.bit(name,events.vibrate()))!=0)row.requestLayout();
                }catch(ReflectiveOperationException ignored){ModuleLog.error("图标布局",ignored);}
            }
            return result;
        });
        // ColorOS also posts updateStates outside onLayout. Reuse the last
        // selection there without mutating the clock during an animation.
        Method update=Match.instance(strip,true,"updateStates",void.class);
        for(Method method:new Method[]{measure,layout,update})module.hook(method).intercept(chain->{
            ViewGroup row=(ViewGroup)chain.getThisObject();
            Set<String> exclusions=null;
            String key=null;
            int added=0;
            try{
                ids(row);
                if(method!=update&&systemId!=0&&row.getParent() instanceof View parent&&parent.getId()==systemId){
                    TextView clock=clock(row);
                    if(clock!=null&&clocks.supportsBadge(clock)){
                        boolean shown=clockVisible(clock);
                        if(rows.put(row,shown)==null){
                            new Visibility(row,clock);
                            row.post(()->events.observeSettings(row.getContext()));
                        }
                        if(glyphs)loadGlyphs(module,row);
                        if(enabled()||active.containsKey(row)||moved.containsKey(row))
                            move(row,select(row,clock,type,shown));
                    }
                }
                key=moved.get(row);
                if(key!=null){
                    exclusions=ignoredSlots(row);
                    added=ClockSlot.exclude(exclusions,key);
                }
            }catch(Exception error){
                clocks.diagnostics.error("时钟后图标",error);
                android.util.Log.w("iOS27StatusBar","Clock icon: "+Match.reason(error));
            }
            try{return chain.proceed();}
            finally{if(added!=0)ClockSlot.restore(exclusions,key,added);}
        });
        // StatIconView can render its foreground before calling the base onDraw.
        Class<?> stat=Match.owner(cl,"com.oplus.systemui.statusbar.widget.StatIconView").asSubclass(type);
        module.hook(Match.instance(stat,true,"onDraw",void.class,Canvas.class)).intercept(chain->{
            if(omit((ImageView)chain.getThisObject()))return null;
            return chain.proceed();
        });
    }
    private void move(ViewGroup row,String key){
        String previous=key==null?moved.remove(row):moved.put(row,key);
        if(!Objects.equals(previous,key))
            for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).invalidate();
    }
    private boolean omit(ImageView icon){
        String key=moved.get(icon.getParent());
        if(key==null)return false;
        try{return ClockSlot.matches(key,(String)slot.invoke(icon));}
        catch(ReflectiveOperationException|RuntimeException e){ModuleLog.error("时钟图标去重",e);return false;}
    }

    private static final class BadgeSpace {
        int width;
        boolean hidden;
    }
    private final Map<ViewGroup,BadgeSpace> active=new WeakHashMap<>();
    TextView cloudClock(ViewGroup row){
        return active.containsKey(row)?clock(row):null;
    }
    void avoidCloud(ViewGroup row,TextView clock,List<?> areas,int start,int end){
        BadgeSpace space=active.get(row);
        if(space==null)return;
        boolean hide=false;
        if(areas!=null&&!areas.isEmpty()&&clock.getWidth()>0&&end>start){
            // Match StatClock's text measurement even after removing the drawable.
            float scale=(end-start)/(float)clock.getWidth();
            int text=(int)clock.getPaint().measureText(clock.getText().toString());
            int full=clock.getPaddingStart()+text+Protocol.clockEnd(0,0,false,space.width);
            int right=start+Math.round(full*scale);
            int margin=space.hidden?Math.round(clock.getResources().getDisplayMetrics().density):0;
            for(Object area:areas)if(area instanceof Rect r&&!r.isEmpty()&&
                    Protocol.badgeOverlap(start,right,r.left,r.right,margin)){
                hide=true;break;
            }
        }
        if(space.hidden==hide)return;
        space.hidden=hide;
        // The ROM computes cloud positions inside the right strip's onLayout.
        row.post(row::requestLayout);
    }
    @SuppressWarnings("unchecked")
    private Set<String> ignoredSlots(ViewGroup row)throws IllegalAccessException{
        return (Set<String>)ignored.get(row);
    }
    // Clone only the small glyph, never the notification, title or icon view.
    private static Bitmap thumbnail(ImageView icon){
        try{
            Drawable d=icon.getDrawable();
            if(d==null||d.getConstantState()==null)return null;
            Drawable copy=d.getConstantState().newDrawable(icon.getResources()).mutate();
            copy.setState(d.getState());copy.setLevel(d.getLevel());
            Bitmap b=Bitmap.createBitmap(36,36,Bitmap.Config.ARGB_8888);
            copy.setBounds(0,0,36,36);
            copy.draw(new Canvas(b));
            return b;
        }catch(RuntimeException ignored){ModuleLog.error("图标缩略",ignored);return null;}
    }
    void preview(android.content.Intent message){
        message.putExtra("focus",events.focus().name()).putExtra("capsule",events.activity().color);
        for(ViewGroup row:rows.keySet()){
            if(!row.isShown())continue;
            TextView time=clock(row);
            if(time!=null&&time.isShown()&&time.length()>0&&time.length()<=24)
                message.putExtra("time",time.getText().toString());
            int bits=0,other=0;
            Boolean location=null;
            for(int i=0;i<row.getChildCount();i++){
                if(!(row.getChildAt(i) instanceof ImageView icon))continue;
                try{
                    String name=(String)slot.invoke(icon);
                    if(name==null||name.equals("vpn"))continue;
                    int bit=ClockSlot.bit(name,events.vibrate());
                    boolean on=(boolean)visible.invoke(icon);
                    if(bit==ClockSlot.LOCATION.bit)location=on;
                    if(!on)continue;
                    boolean shown=icon.isShown()&&icon.getAlpha()>0&&(int)visibleState.invoke(icon)==0;
                    if(!shown&&(bit&mask)==0)continue;
                    Bitmap image=thumbnail(icon);
                    if(bit!=0){
                        bits|=bit;
                        if(image!=null)message.putExtra("slot"+bit,image);
                    }else if(image!=null&&other<6)message.putExtra("other"+other++,image);
                }catch(Exception ignored){ModuleLog.error("状态预览",ignored);}
            }
            if(ClockSlot.locationVisible(location,locationActive))bits|=ClockSlot.LOCATION.bit;
            message.putExtra("slots",bits);
            break;
        }
        for(ViewGroup row:appRows){
            if(!row.isShown()||hideApps)continue;
            int count=0;
            for(int i=0;i<row.getChildCount()&&count<8;i++){
                if(!(row.getChildAt(i) instanceof ImageView v)||!v.isShown()||v.getAlpha()<=0)continue;
                try{
                    if((int)visibleState.invoke(v)!=0)continue;
                    Bitmap image=thumbnail(v);
                    if(image!=null)message.putExtra("app"+count++,image);
                }catch(Exception ignored){ModuleLog.error("图标预览",ignored);}
            }
            break;
        }
    }
    private String select(ViewGroup row,TextView clock,Class<?> type,boolean shown)throws Exception{
        Drawable[] drawables=clock.getCompoundDrawablesRelative();
        Badge old=drawables[2] instanceof Badge b?b:null;
        if(old==null&&drawables[2]!=null)return null;
        int best=0;
        String key=null;
        Drawable source=null;
        boolean eligible=enabled()&&clock.getLayoutDirection()==View.LAYOUT_DIRECTION_LTR&&shown;
        if(eligible){
            Boolean location=null;
            for(int i=0;i<row.getChildCount();i++){
                if(!(row.getChildAt(i) instanceof ImageView v)||!type.isInstance(v))continue;
                String name=(String)slot.invoke(v);
                if(name==null)continue;
                int bit=ClockSlot.bit(name,events.vibrate());
                // isIconVisible reads the model. isIconBlocked and ignored
                // slots only describe the user's right-hand strip.
                if(!ClockSlot.prefer(mask,best,bit))continue;
                boolean on=(boolean)visible.invoke(v);
                if(bit==ClockSlot.LOCATION.bit)location=on;
                if(!on)continue;
                Drawable d=v.getDrawable();
                if((!glyphs||!ClockGlyph.available(ClockSlot.choose(bit,Protocol.Symbol.NONE,Protocol.Symbol.NONE)))
                        &&(d==null||d.getConstantState()==null||d.getIntrinsicHeight()<=0||d.getIntrinsicWidth()<=0))continue;
                best=bit;source=d;key=name;
            }
            // Some ColorOS builds put the location view outside the standard strip.
            if(best==0&&glyphs&&arrow!=null&&(mask&ClockSlot.LOCATION.bit)!=0
                    &&ClockSlot.locationVisible(location,locationActive)){
                best=ClockSlot.LOCATION.bit;
                key="location";
            }
        }
        Protocol.Symbol symbol=eligible?ClockSlot.choose(best,focus,custom):Protocol.Symbol.NONE;
        if(focus!=Protocol.Symbol.NONE||best==0||best==ClockSlot.LOCATION.bit&&custom!=Protocol.Symbol.NONE){
            if(best!=ClockSlot.ZEN.bit)key=null;
            source=null;
        }else if(glyphs&&ClockGlyph.available(symbol))source=null;
        int size=Math.round(clock.getTextSize());
        if(symbol!=Protocol.Symbol.NONE&&size>0){
            BadgeSpace space=active.computeIfAbsent(row,ignored->new BadgeSpace());
            int width=source==null?size:Math.round(size*(float)source.getIntrinsicWidth()/source.getIntrinsicHeight());
            int gap=clocks.inset(clock)+Math.round(2f*clock.getResources().getDisplayMetrics().density);
            space.width=width+gap+clock.getCompoundDrawablePadding();
            if(space.hidden){
                key=null;
                if(old==null)return key;
                drawables[2]=null;
            }else{
                if(old!=null&&old.symbol==symbol&&old.source.get()==source&&old.size==size
                        &&old.getBounds().width()==width+gap)return key;
                Badge badge=new Badge(clock,symbol,source,size,width,gap);
                drawables[2]=badge;
                if(animate&&clock.isShown()&&android.animation.ValueAnimator.areAnimatorsEnabled()&&(old==null||old.symbol!=symbol))
                    badge.fade(old);
            }
        }else{
            active.remove(row);
            if(old==null)return null;
            drawables[2]=null;
            key=null;
        }
        clock.setCompoundDrawablesRelative(drawables[0],drawables[1],drawables[2],drawables[3]);
        int reserved=drawables[2]==null?0:drawables[2].getBounds().width()+clock.getCompoundDrawablePadding();
        clocks.diagnostics.badge(reserved,symbol!=Protocol.Symbol.NONE&&reserved==0);
        clocks.badgeWidth(clock,reserved);
        return key;
    }

    void updateMirror(ViewGroup layer,float fraction){
        clocks.diagnostics.shade(fraction);
        if(!enabled())return;
        Protocol.BadgeReturn state=returns.computeIfAbsent(layer,key->new Protocol.BadgeReturn());
        if(!state.update(fraction)||active.isEmpty())return;
        // Scaling the parent alone reuses the child's recorded canvas commands.
        for(int i=0;i<layer.getChildCount();i++)layer.getChildAt(i).invalidate();
    }

    private void drawReturningBadge(Canvas canvas,View frame,RectF icon,Badge badge){
        if(!(frame.getParent() instanceof ViewGroup layer))return;
        Protocol.BadgeReturn state=returns.get(layer);
        if(state==null||state.alpha()==0)return;
        float sx=layer.getScaleX()*frame.getScaleX(),sy=layer.getScaleY()*frame.getScaleY();
        if(!(sx>0&&sy>0))return;
        int saved=canvas.save();
        try{
            // Follow the end of the digits but cancel the mirror's enlargement.
            Rect b=badge.copy.getBounds();
            TextView clock=badge.clock;
            float offset=(clock.getCompoundPaddingTop()-clock.getCompoundPaddingBottom())*.5f;
            canvas.translate(icon.left,icon.centerY()+offset*clock.getScaleY());
            canvas.scale(1f/sx,1f/sy);
            canvas.translate(-b.left,-b.exactCenterY());
            if(state.alpha()<255)canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,state.alpha());
            badge.draw(canvas);
        }finally{canvas.restoreToCount(saved);}
    }

    // ColorOS replays the clock frame in a scaled layer during shade expansion.
    // Clip that replay only. The clock and its child display list can be shared
    // with the real status bar, so never clear the drawable or change its alpha.
    void installClockMirror(XposedInterface module,ClassLoader cl)throws Exception{
        Class<?> frame=Match.owner(cl,"com.oplus.systemui.seamless.widget.StatusBarFakeFrame");
        Class<?> stat=Match.owner(cl,"com.oplus.systemui.statusbar.widget.StatClock");
        Method source=Match.instance(frame,true,"getMView",View.class);
        source.setAccessible(true);
        Method shift=Match.instance(stat,true,"getTransXForCoord",float.class);
        Method draw=Match.instance(frame,true,"dispatchDraw",void.class,Canvas.class);
        module.hook(draw).intercept(chain->{
            if(!enabled()||frameId==0)return chain.proceed();
            Canvas canvas=(Canvas)chain.getArg(0);
            int saved=0;
            try{
                View mirror=(View)chain.getThisObject();
                if(source.invoke(mirror) instanceof View root&&root.getId()==frameId
                        &&root.findViewById(clockId) instanceof TextView clock&&clock.getParent()==root
                        &&clock.getCompoundDrawablesRelative()[2] instanceof Badge badge){
                    float right=clock.getWidth()-clock.getPaddingRight()+(float)shift.invoke(clock);
                    float left=right-badge.copy.getBounds().width();
                    RectF icon=new RectF(left,0,right,clock.getHeight());
                    clock.getMatrix().mapRect(icon);
                    icon.offset(clock.getLeft()-root.getScrollX(),clock.getTop()-root.getScrollY());
                    drawReturningBadge(canvas,mirror,icon,badge);
                    saved=canvas.save();
                    canvas.clipOutRect(icon);
                }
            }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("时钟镜像",ignored);}
            try{return chain.proceed();}
            finally{if(saved!=0)canvas.restoreToCount(saved);}
        });
    }

    // A private copy follows the clock tint. The real drawable stays on the right.
    private final class Badge extends Drawable {
        final WeakReference<Drawable> source;
        final int size;
        final Drawable copy;
        final TextView clock;
        int tint;
        final Protocol.Symbol symbol;
        private Drawable outgoing;
        private float progress=1f;
        Badge(TextView clock,Protocol.Symbol symbol,Drawable source,int size,int width,int gap){
            this.symbol=symbol;
            this.clock=clock;this.source=new WeakReference<>(source);this.size=size;
            if(source==null)copy=ClockGlyph.badge(symbol);
            else{
                copy=source.getConstantState().newDrawable(clock.getResources()).mutate();
                copy.setState(source.getState());copy.setLevel(source.getLevel());copy.setAlpha(255);
            }
            // Reserve 2 dp before the icon without changing its size or trailing gap.
            setBounds(0,0,width+gap,size);
            copy.setBounds(gap,0,width+gap,size);
            copy.setTint(tint=clock.getCurrentTextColor());
        }
        void fade(Badge previous){
            outgoing=previous==null?null:previous.copy;
            progress=0;
            android.animation.ValueAnimator transition=android.animation.ValueAnimator.ofFloat(0,1);
            transition.setDuration(175);
            transition.addUpdateListener(a->{
                progress=a.getAnimatedFraction();
                if(progress>=1)outgoing=null;
                clock.invalidate();
            });
            transition.start();
        }
        @Override public void draw(Canvas canvas){
            if(!clockVisible(clock))return;
            int color=clock.getCurrentTextColor();
            if(tint!=color)copy.setTint(tint=color);
            if(outgoing!=null){
                outgoing.setBounds(copy.getBounds());outgoing.setTint(color);
                drawPart(canvas,outgoing,1-progress);
            }
            drawPart(canvas,copy,progress);
        }
        private void drawPart(Canvas canvas,Drawable icon,float fraction){
            if(fraction<=0)return;
            if(fraction>=1){icon.draw(canvas);return;}
            Rect b=icon.getBounds();
            int save=canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,Math.round(255*fraction));
            try{icon.draw(canvas);}finally{canvas.restoreToCount(save);}
        }
        @Override public void setAlpha(int alpha){copy.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){copy.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    private final Set<ViewGroup> appRows=Collections.newSetFromMap(new WeakHashMap<>());
    void installNotifications(XposedInterface module,ClassLoader cl)throws Exception{
        notifications=Class.forName(Protocol.SYSTEM+".statusbar.phone.NotificationIconContainer",false,cl);
        module.hook(Match.instance(notifications,true,"onDraw",void.class,Canvas.class)).intercept(chain->{
            // ColorOS can draw its own overflow marker even when the children are hidden.
            if(hideApps&&appRows.contains(chain.getThisObject()))return null;
            return chain.proceed();
        });
        module.hook(Match.instance(notifications,true,"onMeasure",void.class,int.class,int.class)).intercept(chain->{
            ViewGroup group=(ViewGroup)chain.getThisObject();
            ids(group);
            if(notificationId!=0&&group.getId()==notificationId&&clock(group)!=null){
                appRows.add(group);
                if(hideApps){
                    Object[] args=chain.getArgs().toArray();
                    args[0]=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.EXACTLY);
                    return chain.proceed(args);
                }
            }else appRows.remove(group);
            return chain.proceed();
        });
        Class<?> type=Class.forName(Protocol.SYSTEM+".statusbar.StatusBarIconView",false,cl).asSubclass(ImageView.class);
        iconScale=Match.instance(type,false,"getIconScale",float.class);
        visibleState=Match.instance(type,false,"getVisibleState",int.class);
        Method measure=Match.instance(type,true,"onMeasure",void.class,int.class,int.class);
        Method draw=Match.instance(type,true,"onDraw",void.class,Canvas.class);
        module.hook(measure).intercept(chain->{
            ImageView icon=(ImageView)chain.getThisObject();
            int spec=(int)chain.getArg(0);
            int width=View.MeasureSpec.getSize(spec);
            int needed=0;
            try{
                TextView clock=appClock(icon);
                if(clock!=null){
                    apps.add(icon);
                    if(sync&&!hideApps)needed=Math.round(notificationTarget(clock)+2*icon.getResources().getDisplayMetrics().density);
                }
            }catch(RuntimeException ignored){ModuleLog.error("通知图标测量",ignored);}
            if(needed<=width||View.MeasureSpec.getMode(spec)!=View.MeasureSpec.EXACTLY)return chain.proceed();
            Object[] args=chain.getArgs().toArray();
            args[0]=View.MeasureSpec.makeMeasureSpec(needed,View.MeasureSpec.EXACTLY);
            return chain.proceed(args);
        });
        module.hook(draw).intercept(chain->{
            ImageView icon=(ImageView)chain.getThisObject();
            if(hideApps&&appRows.contains(icon.getParent()))return null;
            if(omit(icon))return null;
            if(glyphs&&arrow!=null&&icon.getParent() instanceof ViewGroup row&&rows.containsKey(row)){
                try{
                    if("location".equals(slot.invoke(icon))&&(int)visibleState.invoke(icon)==0){
                        TextView clock=clock(icon);
                        if(clock!=null&&clockVisible(clock)){
                            float size=Math.min(Math.min(icon.getWidth(),icon.getHeight()),clock.getTextSize());
                            if(size>0){
                                arrow.render((Canvas)chain.getArg(0),(icon.getWidth()-size)/2,(icon.getHeight()-size)/2,
                                    size,clock.getCurrentTextColor());
                                return null;
                            }
                        }
                    }
                }catch(ReflectiveOperationException|RuntimeException ignored){ModuleLog.error("通知图标绘制",ignored);}
            }
            if(!sync)return chain.proceed();
            float scale=1;
            try{scale=scale(icon);}catch(Exception ignored){ModuleLog.error("通知图标缩放",ignored);}
            if(scale==1)return chain.proceed();
            Canvas canvas=(Canvas)chain.getArg(0);
            int saved=canvas.save();
            try{
                canvas.scale(scale,scale,icon.getWidth()*.5f,icon.getHeight()*.5f);
                return chain.proceed();
            }finally{canvas.restoreToCount(saved);}
        });
    }
    private float notificationTarget(TextView clock){
        return Protocol.notificationTarget(clock.getTextSize(),notificationPercent);
    }
    private TextView appClock(ImageView icon){
        if(!notifications.isInstance(icon.getParent()))return null;
        ids(icon);
        if(notificationId==0||((View)icon.getParent()).getId()!=notificationId)return null;
        return clock(icon);
    }
    private float scale(ImageView icon)throws Exception{
        TextView clock=appClock(icon);
        if(clock==null||icon.getDrawable()==null||(int)visibleState.invoke(icon)!=0)return 1;
        // Use the final drawable, image matrix and ROM scale. Do not override
        // icon substitution, padding, animation or tint from other modules.
        bounds.set(icon.getDrawable().getBounds());
        icon.getImageMatrix().mapRect(bounds);
        float rendered=Math.max(bounds.width(),bounds.height())*(float)iconScale.invoke(icon);
        float space=Math.min(icon.getWidth(),icon.getHeight())-2*icon.getResources().getDisplayMetrics().density;
        return Protocol.notificationScale(rendered,notificationTarget(clock),space);
    }
}
