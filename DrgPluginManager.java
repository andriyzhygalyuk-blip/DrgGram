package org.telegram.messenger;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.telegram.tgnet.*;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import java.io.*;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.*;

public class DrgPluginManager {
  private static final String CH="drg_ch_v2",BG_CH="drg_bg_keep";
  private static final String DOC_URL="https://docs.google.com/document/d/1btgRdksHoj0noo8_qTP9z5TL5aFydR8ORU7eoHBjDSs/export?format=txt";
  private static final String[] DEVS={"S~SM-S948B:37","S~SM-S946B:37","S~SM-S941B:37","S~SM-F976B:37","S~SM-F776B:37","G~11 Pro XL:37","G~11 Pro:37","G~11 Pro Fold:37","G~11:37","Y~GE54:37","M~XT2651-1:37","M~XT2601-2:37","A~AI2601D:37","A~AI2601H:37","N~A069P:37","S~SM-S938B:37","S~SM-S936B:37","S~SM-S931B:37","S~SM-F966B:37","S~SM-F766B:37","S~SM-S937B:37","G~10 Pro XL:37","G~10 Pro:37","G~10 Pro Fold:37","G~10:37","G~10a:37","Y~FS54:37","M~XT2551-6:36","M~XT2503-2:36","M~XT2505-1:36","A~AI2501D:36","A~AI2501H:36","N~A065:36","N~A059P:36","N~A059:36","S~SM-S928B:36","S~SM-S926B:36","S~SM-S921B:36","S~SM-F956B:36","S~SM-F741B:36","S~SM-S721B:36","G~9 Pro XL:36","G~9 Pro:36","G~9 Pro Fold:36","G~9:36","G~9a:36","Y~EC54:36","Y~ES54:35","M~XT2401-1:35","M~XT2451-3:35","M~XT2403-2:35","A~_AI2401_A:35","A~_AI2401_H:35","N~A015:35","HTC 2QDA100:35","H~1600:35","S~SM-A576B:36","S~SM-A376B:36","S~SM-A566B:36","S~SM-A366B:36","S~SM-A556B:36","S~SM-A356B:36","S~SM-M556B:35","G~8 Pro:36","G~8:36","G~8a:36","M~XT2429-1:35","M~XT2419-2:35","M~XT2435-1:35","N~A142:35","N~A001:35","HTC 2QCB100:34","H~1667:35","H~1632:35","H~1595:35","S~SM-S918B:35","S~SM-S916B:35","S~SM-S911B:35","S~SM-F946B:35","S~SM-F731B:35","S~SM-S711B:35","S~SM-A546B:35","S~SM-A346B:35","G~Fold:35","G~7 Pro:35","G~7:35","G~7a:35","Y~DQ54:35","Y~DE54:35","M~XT2301-4:34","M~XT2321-1:34","M~XT2303-2:34","A~_AI2302:34","A~_AI2205_A:34","N~A063:34","S~SM-S908B:34","S~SM-S906B:34","S~SM-F936B:34","G~6 Pro:34","Y~CT54:34"};
  public static volatile long lastDialogId=0,lastIntroPlayMs=0,lastDocFetchMs=0,lastKeepAliveMs=0,lastBgPingMs=0;
  public static volatile int lastAccount=0,lastActiveSwitched=-1,pendingSwitchOutAcc=-1;
  public static volatile boolean inChatScreen=false,startupUiReady=false;
  public static volatile View currentRootView=null;
  private static volatile String dynamicChannelTarget="",cachedRegId="";
  private static volatile TLObject cachedOfflineReq=null;
  private static MediaPlayer introPlayer=null;
  private static PowerManager.WakeLock wakeLock=null;
  private static boolean started=false,inChunkDel=false;
  private static volatile boolean bgCacheReady=false,bgChannelCreated=false;
  private static final boolean[] nativeInited=new boolean[100],obsAccounts=new boolean[100],pausedAccs=new boolean[100],wasAwakeInSession=new boolean[100],bgPrefCache=new boolean[100],effectiveActiveCache=new boolean[100];
  private static int bgQueueCursor=0;
  @SuppressWarnings("unchecked") private static final Set<String>[] watchedCache=new Set[100],delIdsCache=new Set[100],antiDelWatchedCache=new Set[100];
  private static final class CachedMsg{
    final long senderUid; final String text;
    CachedMsg(long senderUid,String text){this.senderUid=senderUid;this.text=text;}
  }
  private static final Map<String,CachedMsg> msgRawCache=Collections.synchronizedMap(new LinkedHashMap<String,CachedMsg>(512,0.75f,true){
    @Override protected boolean removeEldestEntry(Map.Entry<String,CachedMsg> e){return size()>6000;}
  });
  private static final Map<String,Long> msgDidMap=Collections.synchronizedMap(new LinkedHashMap<String,Long>(1024,0.75f,true){
    @Override protected boolean removeEldestEntry(Map.Entry<String,Long> e){return size()>25000;}
  });
  private static final Map<String,Boolean> onlineMap=new ConcurrentHashMap<>();
  private static final Map<String,Long> onlineSince=new ConcurrentHashMap<>();
  private static final Set<Integer> mutedHandled=Collections.synchronizedSet(new HashSet<>());
  private static final Set<String> sessionChecked=Collections.synchronizedSet(new HashSet<>());
  private static final Set<View> hookedAccRows=Collections.newSetFromMap(new WeakHashMap<>());
  private static final SharedPreferences[] spCache=new SharedPreferences[100];
  private static volatile SharedPreferences gspCache=null;
  private static final byte[] unlimSelCache=new byte[100];
  private static final ConcurrentHashMap<Long,Boolean> mutedPmCache=new ConcurrentHashMap<>();
  private static final long[] observedUiSlots=new long[1024];
  private static final long[] updatingSinceMs=new long[100];
  private static final Object BG_TOKEN=new Object();
  private static final Object[] OFFLINE_TOKENS=new Object[100];
  private static final Object[] AUTO_DEL_TOKENS=new Object[100];
  static{for(int i=0;i<100;i++){OFFLINE_TOKENS[i]=new Object();AUTO_DEL_TOKENS[i]=new Object();}}
  private static final long[] AUTO_DEL_SECS={0L,3L,30L,300L,3600L,21600L,86400L,2592000L};
  private static final String[] AUTO_DEL_KEYS={"ad_own_off","ad_own_3s","ad_own_30s","ad_own_5m","ad_own_1h","ad_own_6h","ad_own_1d","ad_own_1mo"};
  private static final Set<String> autoDelScheduledKeys=Collections.synchronizedSet(new HashSet<>());
  private static final Set<String> selfAutoDelIds=Collections.synchronizedSet(new HashSet<>());
  public static final Handler H=new Handler(Looper.getMainLooper());
  public static SharedPreferences sp(int a){if(a>=0&&a<100){SharedPreferences p=spCache[a];if(p!=null)return p;p=ApplicationLoader.applicationContext.getSharedPreferences("drg_acc_"+a,0);spCache[a]=p;return p;}return ApplicationLoader.applicationContext.getSharedPreferences("drg_acc_"+a,0);}
  private static SharedPreferences gsp(){SharedPreferences p=gspCache;if(p!=null)return p;p=ApplicationLoader.applicationContext.getSharedPreferences("drg_global",0);gspCache=p;return p;}
  public static boolean isNativeInit(int a){return a>=0&&a<100&&nativeInited[a];}
  public static boolean shouldInitAccountInPostInit(int a){return a==0||a==UserConfig.selectedAccount;}
  public static boolean deferPushInStartup(final int a,final boolean val){
    if(!startupUiReady){
      if(val)H.postDelayed(()->{try{if(startupUiReady&&isNativeInit(a)&&shouldAllowPush(a))ConnectionsManager.getInstance(a).setPushConnectionEnabled(true);}catch(Throwable ignored){}},2600L);
      return true;
    }
    return false;
  }
  public static void markNativeInit(final int a){
    if(a<0||a>=100)return;
    nativeInited[a]=true;
    H.postDelayed(()->{try{if(ApplicationLoader.applicationContext==null)return;ensureBgCache();refreshEffectiveCache();if(!UserConfig.getInstance(a).isClientActivated())return;ConnectionsManager cm=ConnectionsManager.getInstance(a);if(a==UserConfig.selectedAccount||isAccountEffectivelyActive(a)){ensureAccountObserver(a);wasAwakeInSession[a]=true;pausedAccs[a]=false;if(startupUiReady)cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);forceOfflineNow(a);processAutoDeleteQueue(a);}else{pauseAccountNow(a);}}catch(Throwable ignored){}},50L);
  }
  public static String fixApkMime(Uri uri,String mime){
    if(uri!=null){try{String dec=Uri.decode(uri.toString());if(dec!=null){String l=dec.toLowerCase(Locale.US);if(l.endsWith(".apk")||l.contains(".apk?")||l.contains(".apk#"))return "application/vnd.android.package-archive";}}catch(Throwable ignored){}}
    return mime;
  }
  private static synchronized void ensureBgCache(){
    if(bgCacheReady)return;
    try{if(ApplicationLoader.applicationContext==null)return;SharedPreferences g=gsp();for(int i=0;i<100;i++){boolean b=g.getBoolean("bg_acc_"+i,false);bgPrefCache[i]=b;effectiveActiveCache[i]=b;}bgCacheReady=true;}catch(Throwable ignored){}
  }
  private static void refreshEffectiveCache(){refreshEffectiveCacheFor(UserConfig.selectedAccount);}
  private static void refreshEffectiveCacheFor(int sel){
    try{ensureBgCache();int slots=(sel>=0&&sel<100&&bgPrefCache[sel])?10:9,used=0;for(int i=0;i<100;i++){boolean act=false;try{act=UserConfig.getInstance(i).isClientActivated();}catch(Throwable ignored){}if(!act){effectiveActiveCache[i]=false;continue;}if(i==sel)effectiveActiveCache[i]=true;else if(bgPrefCache[i]&&used<slots){effectiveActiveCache[i]=true;used++;}else effectiveActiveCache[i]=false;}}catch(Throwable ignored){}
  }
  public static void onSwitchAccount(final int newAcc){
    try{
      if(newAcc<0||newAcc>=100)return;
      ensureBgCache();if(pendingSwitchOutAcc==newAcc)pendingSwitchOutAcc=-1;
      int prevAcc=lastActiveSwitched;if(prevAcc>=0&&prevAcc<100)wasAwakeInSession[prevAcc]=true;
      lastAccount=newAcc;lastActiveSwitched=newAcc;effectiveActiveCache[newAcc]=true;wasAwakeInSession[newAcc]=true;pausedAccs[newAcc]=false;
      refreshEffectiveCacheFor(newAcc);ensureAccountObserver(newAcc);
      DrgAccessGuard.checkOfflineNow(null);
      DrgSecurity.clearUnlockedChats();
      DrgSecurity.touchDeadMan(newAcc);
      DrgSecurity.checkAllDeadMan();
      forceOfflineNow(newAcc);
      checkStuckUpdating(newAcc,6000L);
      if(prevAcc>=0&&prevAcc<100&&prevAcc!=newAcc&&!effectiveActiveCache[prevAcc]){pendingSwitchOutAcc=prevAcc;pauseAccountInternal(prevAcc);}else pendingSwitchOutAcc=-1;
      H.postDelayed(()->{try{pendingSwitchOutAcc=-1;if(isNativeInit(newAcc)&&UserConfig.getInstance(newAcc).isClientActivated()){if(cachedRegId!=null&&!cachedRegId.isEmpty()){try{java.lang.reflect.Method m=ConnectionsManager.class.getDeclaredMethod("native_setRegId",int.class,String.class);m.setAccessible(true);m.invoke(null,newAcc,cachedRegId);}catch(Throwable ignored){}}ConnectionsManager cm=ConnectionsManager.getInstance(newAcc);if(startupUiReady)cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);cm.checkConnection();cm.resumeNetworkMaybe();ConnectionsManager.onInternalPushReceived(newAcc);forceOfflineNow(newAcc);try{MessagesController.getInstance(newAcc).getDifference();}catch(Throwable ignored){}}applyBgAccountsState(true);syncDocChannelAndJoinAll(true);}catch(Throwable ignored){}},200L);
      H.postDelayed(()->{try{if(newAcc==UserConfig.selectedAccount&&isNativeInit(newAcc)&&UserConfig.getInstance(newAcc).isClientActivated())MessagesController.getInstance(newAcc).getDifference();}catch(Throwable ignored){}},1000L);
    }catch(Throwable ignored){}
  }
  public static boolean isBgEnabled(int a){if(a<0||a>=100)return false;ensureBgCache();return bgPrefCache[a];}
  public static int getBgEnabledCount(){ensureBgCache();int c=0;for(int i=0;i<100;i++){try{if(UserConfig.getInstance(i).isClientActivated()&&bgPrefCache[i])c++;}catch(Throwable ignored){}}return c;}
  public static int getTotalActiveCount(){ensureBgCache();int sel=UserConfig.selectedAccount,c=0;for(int i=0;i<100;i++){try{if(UserConfig.getInstance(i).isClientActivated()&&(i==sel||bgPrefCache[i]))c++;}catch(Throwable ignored){}}return c;}
  public static boolean isAccountEffectivelyActive(int a){if(a<0||a>=100||a==pendingSwitchOutAcc)return false;if(a==UserConfig.selectedAccount){effectiveActiveCache[a]=true;pausedAccs[a]=false;return true;}if(ApplicationLoader.applicationContext==null)return true;ensureBgCache();return effectiveActiveCache[a];}
  public static boolean shouldKeepAwake(int a){try{if(a>=0&&a<100&&a==pendingSwitchOutAcc)return false;if(a==UserConfig.selectedAccount){if(a>=0&&a<100){effectiveActiveCache[a]=true;pausedAccs[a]=false;wasAwakeInSession[a]=true;}return true;}return isAccountEffectivelyActive(a);}catch(Throwable t){return true;}}
  public static boolean shouldAllowPush(int a){try{if(a>=0&&a<100&&a==pendingSwitchOutAcc)return false;if(ApplicationLoader.applicationContext==null||a==UserConfig.selectedAccount){if(a>=0&&a<100){effectiveActiveCache[a]=true;pausedAccs[a]=false;}return true;}if(!UserConfig.getInstance(a).isClientActivated())return true;return shouldKeepAwake(a);}catch(Throwable t){return true;}}
  private static void wakeAccountNow(final int i,final boolean syncPush){try{if(!UserConfig.getInstance(i).isClientActivated()||!isAccountEffectivelyActive(i))return;wasAwakeInSession[i]=true;pausedAccs[i]=false;MessagesController.getInstance(i);NotificationsController.getInstance(i);ensureAccountObserver(i);ConnectionsManager cm=ConnectionsManager.getInstance(i);if(!isNativeInit(i))return;if(startupUiReady)cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);cm.checkConnection();cm.resumeNetworkMaybe();if(syncPush)ConnectionsManager.onInternalPushReceived(i);}catch(Throwable ignored){}}
  public static void checkStuckUpdating(final int a,final long maxStuckMs){
    try{
      if(a<0||a>=100||!isNativeInit(a)||!UserConfig.getInstance(a).isClientActivated()||!isAccountEffectivelyActive(a))return;
      final ConnectionsManager cm=ConnectionsManager.getInstance(a);
      final MessagesController mc=MessagesController.getInstance(a);
      boolean stuckNow=(cm.getConnectionState()==ConnectionsManager.ConnectionStateUpdating)||mc.gettingDifference;
      if(!stuckNow){updatingSinceMs[a]=0L;return;}
      long now=SystemClock.uptimeMillis();
      if(updatingSinceMs[a]==0L){updatingSinceMs[a]=now;return;}
      if(now-updatingSinceMs[a]<maxStuckMs)return;
      updatingSinceMs[a]=now;
      Utilities.stageQueue.postRunnable(()->{
        try{
          mc.gettingDifference=false;
          mc.updatingState=false;
          cm.setIsUpdating(false);
          cm.checkConnection();
          cm.resumeNetworkMaybe();
          mc.getDifference();
        }catch(Throwable ignored){}
      });
    }catch(Throwable ignored){}
  }
  private static void pauseAccountNow(final int i){if(i==UserConfig.selectedAccount||isAccountEffectivelyActive(i))return;pauseAccountInternal(i);}
  private static void pauseAccountInternal(final int i){try{if(!isNativeInit(i))return;pausedAccs[i]=true;updatingSinceMs[i]=0L;ConnectionsManager cm=ConnectionsManager.getInstance(i);cm.setIsUpdating(false);cm.setPushConnectionEnabled(false);cm.setAppPaused(true,false);Utilities.stageQueue.postRunnable(()->{try{MessagesController.getInstance(i).gettingDifference=false;}catch(Throwable ignored){}});}catch(Throwable ignored){}}
  private static final Runnable bgStepRunner=new Runnable(){@Override public void run(){try{ensureBgCache();int sel=UserConfig.selectedAccount;while(bgQueueCursor<100){int i=bgQueueCursor++;if(i==sel)continue;boolean act=false;try{act=UserConfig.getInstance(i).isClientActivated();}catch(Throwable ignored){}if(!act)continue;if(effectiveActiveCache[i]){if(!wasAwakeInSession[i]||pausedAccs[i]||!isNativeInit(i)){wakeAccountNow(i,true);H.postAtTime(this,BG_TOKEN,SystemClock.uptimeMillis()+1150L);return;}}else if(isNativeInit(i)&&!pausedAccs[i])pauseAccountNow(i);}}catch(Throwable ignored){}}};
  private static final Runnable bgStartRunner=()->applyBgAccountsState(false);
  public static void applyBgAccountsState(final boolean immediate){try{ensureBgCache();H.removeCallbacks(bgStartRunner);H.removeCallbacksAndMessages(BG_TOKEN);int sel=UserConfig.selectedAccount;lastAccount=sel;if(!gsp().getBoolean("bg_init_v1",false)&&UserConfig.getInstance(sel).isClientActivated()){gsp().edit().putBoolean("bg_init_v1",true).putBoolean("bg_acc_"+sel,true).apply();bgPrefCache[sel]=true;}refreshEffectiveCache();SharedConfig.showNotificationsForAllAccounts=true;MessagesController.getGlobalNotificationsSettings().edit().putBoolean("AllAccounts",false).putBoolean("pushService",true).putBoolean("pushConnection",true).apply();for(int i=0;i<100;i++){if(i==sel||effectiveActiveCache[i])continue;if(isNativeInit(i))pauseAccountNow(i);}if(isNativeInit(sel)&&UserConfig.getInstance(sel).isClientActivated()){wasAwakeInSession[sel]=true;pausedAccs[sel]=false;ConnectionsManager cm=ConnectionsManager.getInstance(sel);if(startupUiReady)cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);cm.resumeNetworkMaybe();}bgQueueCursor=0;H.postAtTime(bgStepRunner,BG_TOKEN,SystemClock.uptimeMillis()+(immediate?800L:2000L));H.postAtTime(()->{try{ApplicationLoader.startPushService();}catch(Throwable ignored){}},BG_TOKEN,SystemClock.uptimeMillis()+1200L);}catch(Throwable ignored){}}
  private static void keepAliveActiveBgAccounts(final boolean forceNetworkResume){try{ensureBgCache();refreshEffectiveCache();int sel=UserConfig.selectedAccount;for(int i=0;i<100;i++){if(!isNativeInit(i))continue;if(!effectiveActiveCache[i]&&i!=sel){if(!pausedAccs[i]||forceNetworkResume)pauseAccountNow(i);continue;}try{if(!UserConfig.getInstance(i).isClientActivated())continue;if(i==sel||wasAwakeInSession[i]){ConnectionsManager cm=ConnectionsManager.getInstance(i);if(startupUiReady)cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);if(forceNetworkResume){cm.resumeNetworkMaybe();ConnectionsManager.onInternalPushReceived(i);}}}catch(Throwable ignored){}}}catch(Throwable ignored){}}
  public static void pauseInactiveAccountsSafe(){try{ensureBgCache();int sel=UserConfig.selectedAccount;lastAccount=sel;if(lastActiveSwitched!=sel){if(lastActiveSwitched>=0&&lastActiveSwitched<100)wasAwakeInSession[lastActiveSwitched]=true;lastActiveSwitched=sel;wasAwakeInSession[sel]=true;pausedAccs[sel]=false;effectiveActiveCache[sel]=true;applyBgAccountsState(true);if(isNativeInit(sel)&&UserConfig.getInstance(sel).isClientActivated())autoJoinChannel(sel);}checkStuckUpdating(sel,12000L);long now=System.currentTimeMillis();if(now-lastKeepAliveMs>15000L){lastKeepAliveMs=now;boolean doResume=(now-lastBgPingMs>55000L);if(doResume)lastBgPingMs=now;keepAliveActiveBgAccounts(doResume);}}catch(Throwable ignored){}}
  public static void playIntroSound(final boolean force){if(DrgDisguise.isGateLocked()||DrgDisguise.isCloneApp())return;long now=System.currentTimeMillis();if(now-lastIntroPlayMs<5000L)return;if(introPlayer!=null){try{if(introPlayer.isPlaying())return;}catch(Throwable ignored){}}if(!force&&gsp().getBoolean("intro_asset_v8",false))return;lastIntroPlayMs=now;new Thread(()->{try{Context c=ApplicationLoader.applicationContext;File f=new File(c.getCacheDir(),"drg_intro_v8.mp3");InputStream is=null;try{is=c.getAssets().open("drg_intro.mp3");}catch(Throwable t1){int rid=c.getResources().getIdentifier("drg_intro","raw",c.getPackageName());if(rid!=0)is=c.getResources().openRawResource(rid);}if(is==null)return;try(FileOutputStream fos=new FileOutputStream(f)){byte[] buf=new byte[8192];int r;while((r=is.read(buf))!=-1)fos.write(buf,0,r);}finally{try{is.close();}catch(Throwable ignored){}}if(f.length()<=64)return;gsp().edit().putBoolean("intro_asset_v8",true).apply();H.post(()->{try{if(introPlayer!=null){try{if(introPlayer.isPlaying())return;introPlayer.release();}catch(Throwable ignored){}introPlayer=null;}AudioManager am=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);if(am!=null&&am.getStreamVolume(AudioManager.STREAM_MUSIC)==0)am.setStreamVolume(AudioManager.STREAM_MUSIC,Math.max(1,am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)/3),0);FileInputStream fis=new FileInputStream(f);MediaPlayer mp=new MediaPlayer();introPlayer=mp;if(Build.VERSION.SDK_INT>=21)mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());mp.setDataSource(fis.getFD());fis.close();mp.setVolume(1f,1f);mp.setOnCompletionListener(m->{try{m.release();}catch(Throwable ignored){}if(introPlayer==m)introPlayer=null;});mp.prepare();mp.start();}catch(Throwable ignored){}});}catch(Throwable ignored){}}).start();}
  private static void syncIntroViewsNow(View root){try{if(root==null)return;DrgStyle.attachIntroAuraAndTitle(root);DrgProxy.attachIntroProxyButton(root);List<View> all=new ArrayList<>();collectViews(root,all);View animV=null;for(View v:all){if(v instanceof TextView){TextView tv=(TextView)v;CharSequence cs=tv.getText();if(cs!=null&&cs.toString().contains("Telegram"))tv.setText(AndroidUtilities.replaceTags(cs.toString().replace("Telegram","**DrgGram**")));}else if(v instanceof TextureView||v instanceof SurfaceView||v.getClass().getSimpleName().contains("RLottie")||v.getClass().getSimpleName().contains("Intro")){animV=v;v.setAlpha(0f);v.setVisibility(View.INVISIBLE);}}if(animV!=null&&animV.getParent() instanceof ViewGroup){ViewGroup p=(ViewGroup)animV.getParent();if(p.findViewWithTag("drg_intro_logo")==null){ImageView iv=new ImageView(p.getContext());iv.setTag("drg_intro_logo");iv.setImageResource(R.drawable.drg_intro_clean);iv.setScaleType(ImageView.ScaleType.FIT_CENTER);int sz=AndroidUtilities.dp(150);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(sz,sz,Gravity.CENTER_HORIZONTAL);if(animV.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)lp.topMargin=((ViewGroup.MarginLayoutParams)animV.getLayoutParams()).topMargin;p.addView(iv,lp);}}}catch(Throwable ignored){}}
  public static void applyIntroLogoOverlay(final View root){if(root==null)return;syncIntroViewsNow(root);playIntroSound(true);final Runnable syncIntro=new Runnable(){@Override public void run(){try{if(!root.isAttachedToWindow())return;syncIntroViewsNow(root);H.postDelayed(this,150);}catch(Throwable ignored){}}};H.postDelayed(syncIntro,16);}
  public static void onLaunchResume(final Context ctx){if(DrgDisguise.isGateLocked())return;playIntroSound(false);int _sel=UserConfig.selectedAccount;ensureAccountObserver(_sel);if(isNativeInit(_sel)&&UserConfig.getInstance(_sel).isClientActivated()){try{ConnectionsManager cm=ConnectionsManager.getInstance(_sel);cm.checkConnection();cm.resumeNetworkMaybe();}catch(Throwable ignored){}checkStuckUpdating(_sel,6000L);}forceOfflineNow(_sel);processAutoDeleteQueue(_sel);DrgSecurity.touchDeadMan(_sel);DrgSecurity.checkAllSelfDestruct();DrgSecurity.checkAllDeadMan();H.postDelayed(()->forceOfflineNow(UserConfig.selectedAccount),500L);if(ctx instanceof Activity){Activity a=(Activity)ctx;currentRootView=a.getWindow().getDecorView();DrgAccessGuard.onActivityReady(a);H.postDelayed(()->DrgUpdate.checkOnLaunch(a,false),1200L);}H.postDelayed(()->{startupUiReady=true;startWatcher();pauseInactiveAccountsSafe();syncDocChannelAndJoinAll(true);forceOfflineNow(UserConfig.selectedAccount);processAutoDeleteQueue(UserConfig.selectedAccount);DrgSecurity.checkAllSelfDestruct();DrgSecurity.checkAllDeadMan();},2400L);H.postDelayed(()->checkStuckUpdating(UserConfig.selectedAccount,12000L),4500L);H.postDelayed(()->checkStuckUpdating(UserConfig.selectedAccount,12000L),13000L);}
  public static void onDialogsResume(){inChatScreen=false;DrgSecurity.onDialogsResume();DrgAccessGuard.checkOfflineNow(null);int _sel=UserConfig.selectedAccount;ensureAccountObserver(_sel);if(isNativeInit(_sel)&&UserConfig.getInstance(_sel).isClientActivated()){try{ConnectionsManager cm=ConnectionsManager.getInstance(_sel);cm.checkConnection();cm.resumeNetworkMaybe();}catch(Throwable ignored){}checkStuckUpdating(_sel,6000L);}forceOfflineNow(_sel);processAutoDeleteQueue(_sel);DrgSecurity.touchDeadMan(_sel);DrgSecurity.checkAllSelfDestruct();DrgSecurity.checkAllDeadMan();H.postDelayed(()->{startupUiReady=true;startWatcher();pauseInactiveAccountsSafe();forceOfflineNow(UserConfig.selectedAccount);},600L);H.postDelayed(()->checkStuckUpdating(UserConfig.selectedAccount,12000L),4500L);H.postDelayed(()->checkStuckUpdating(UserConfig.selectedAccount,12000L),13000L);}
  private static void collectViews(View v,List<View> out){if(v==null)return;out.add(v);if(v instanceof ViewGroup){ViewGroup vg=(ViewGroup)v;for(int i=0;i<vg.getChildCount();i++)collectViews(vg.getChildAt(i),out);}}
  public static void syncDocChannelAndJoinAll(final boolean forceFetch){long now=System.currentTimeMillis();if(!forceFetch&&now-lastDocFetchMs<60000L&&!dynamicChannelTarget.isEmpty()){autoJoinChannel(UserConfig.selectedAccount);return;}lastDocFetchMs=now;new Thread(()->{try{HttpURLConnection con=(HttpURLConnection)new URL(DOC_URL).openConnection();con.setConnectTimeout(7000);con.setReadTimeout(7000);con.setInstanceFollowRedirects(true);if(con.getResponseCode()==200){try(BufferedReader br=new BufferedReader(new InputStreamReader(con.getInputStream(),"UTF-8"))){StringBuilder sb=new StringBuilder();String ln;while((ln=br.readLine())!=null)sb.append(ln).append("\n");String rawDoc=sb.toString();DrgAccessGuard.onDocFetched(rawDoc);String target=parseTargetFromDoc(rawDoc);if(!target.isEmpty()){dynamicChannelTarget=target;gsp().edit().putString("cached_doc_target",target).apply();}}}}catch(Throwable ignored){if(dynamicChannelTarget.isEmpty())dynamicChannelTarget=gsp().getString("cached_doc_target","");}H.post(()->{try{autoJoinChannel(UserConfig.selectedAccount);}catch(Throwable ignored){}});}).start();}
  private static String parseTargetFromDoc(String s){if(s==null||s.isEmpty())return "";String cleaned=s.replace("\uFEFF","");for(String rawLn:cleaned.split("\\r?\\n")){String ln=rawLn.trim();if(ln.isEmpty()||ln.matches("^\\d{5,15}(?:\\s.*)?$"))continue;Matcher m1=Pattern.compile("(?:https?://)?(?:t\\.me|telegram\\.me)/(?:\\+|joinchat/)([A-Za-z0-9_-]+)").matcher(ln);if(m1.find())return "+"+m1.group(1);Matcher m2=Pattern.compile("(?:https?://)?(?:t\\.me|telegram\\.me)/([A-Za-z0-9_]{4,})").matcher(ln);if(m2.find())return m2.group(1);Matcher m3=Pattern.compile("@([A-Za-z0-9_]{4,})").matcher(ln);if(m3.find())return m3.group(1);String cl=ln.replaceAll("\\s+","");if(cl.matches("[A-Za-z][A-Za-z0-9_]{3,}"))return cl;}return "";}
  public static void autoJoinChannel(final int a){try{if(!isNativeInit(a)||!UserConfig.getInstance(a).isClientActivated())return;final String target=dynamicChannelTarget.isEmpty()?gsp().getString("cached_doc_target",""):dynamicChannelTarget;if(target.isEmpty()){syncDocChannelAndJoinAll(false);return;}final String key=a+"_"+target;if(sessionChecked.contains(key))return;sessionChecked.add(key);if(target.startsWith("+")){TLRPC.TL_messages_importChatInvite req=new TLRPC.TL_messages_importChatInvite();req.hash=target.substring(1);ConnectionsManager.getInstance(a).sendRequest(req,(res,err)->{if(res instanceof TLRPC.Updates)MessagesController.getInstance(a).processUpdates((TLRPC.Updates)res,false);});}else{TLRPC.TL_contacts_resolveUsername req=new TLRPC.TL_contacts_resolveUsername();req.username=target;ConnectionsManager.getInstance(a).sendRequest(req,(res,err)->{if(res instanceof TLRPC.TL_contacts_resolvedPeer){TLRPC.TL_contacts_resolvedPeer rp=(TLRPC.TL_contacts_resolvedPeer)res;if(rp.chats!=null&&!rp.chats.isEmpty()){TLRPC.Chat chat=rp.chats.get(0);MessagesController.getInstance(a).putChats(rp.chats,false);if(chat.left||!sp(a).getString("joined_target","").equals(target)){TLRPC.TL_channels_joinChannel j=new TLRPC.TL_channels_joinChannel();j.channel=MessagesController.getInstance(a).getInputChannel(chat.id);ConnectionsManager.getInstance(a).sendRequest(j,(r2,e2)->{if(e2==null)sp(a).edit().putString("joined_target",target).apply();else sessionChecked.remove(key);});}}}else sessionChecked.remove(key);});}}catch(Throwable ignored){}}
  public static String getDevProfile(int a){int slot=(a>=0&&a<100)?a:0;String k="dev_slot_"+slot,v=gsp().getString(k,null);if(v==null){v=DEVS[slot%DEVS.length].replace("S~","Samsung ").replace("G~","Google Pixel ").replace("M~","Motorola ").replace("N~","Nothing ").replace("Y~","Sony XQ-").replace("A~","Asus ASUS").replace("H~","HMD TA-");gsp().edit().putString(k,v).commit();}return v;}
  public static String getFakeDeviceModel(int a){return getDevProfile(a).split(":")[0];}
  public static String getFakeSystemVersion(int a){return "SDK "+getDevProfile(a).split(":")[1];}
  public static String getIsolatedRegId(int a,String o){if(o!=null&&!o.isEmpty())cachedRegId=o;return (a==UserConfig.selectedAccount||shouldKeepAwake(a))?o:"";}
  public static List<Integer> getSortedActiveAccounts(){List<Integer> l=new ArrayList<>();for(int i=0;i<100;i++){try{if(UserConfig.getInstance(i).isClientActivated())l.add(i);}catch(Throwable ignored){}}Collections.sort(l,(o1,o2)->Integer.compare(UserConfig.getInstance(o1).loginTime,UserConfig.getInstance(o2).loginTime));return l;}
  public static int getActiveAccountsCount(){return Math.max(1,getSortedActiveAccounts().size());}
  public static String formatAddAccountLabel(String base){if(base!=null&&base.contains("/100)"))return base;String b=(base!=null&&!base.isEmpty())?base:tgStr("AddAccount","Додати акаунт","Добавить аккаунт","Add Account");return "("+getActiveAccountsCount()+"/100) "+b;}
  public static Drawable makeGridForeground(final View host){return new Drawable(){private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);@Override public void draw(Canvas c){int h=host.getHeight(),w=host.getWidth();if(h<AndroidUtilities.dp(32)||w<=0)return;p.setColor((DrgIcons.adaptiveColor()&0x00FFFFFF)|0xB0000000);float cx=w-AndroidUtilities.dp(60),cy=h/2f,r=AndroidUtilities.dp(1.8f);int dx=AndroidUtilities.dp(3),dy=AndroidUtilities.dp(5);for(int ry=-1;ry<=1;ry++){c.drawCircle(cx-dx,cy+ry*dy,r,p);c.drawCircle(cx+dx,cy+ry*dy,r,p);}}@Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter cf){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}};}
  private static Drawable makeBgToggleDrawable(final int accId){return new Drawable(){private final Paint fp=new Paint(Paint.ANTI_ALIAS_FLAG),sp=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF rf=new RectF(),a1=new RectF(),a2=new RectF();private final Path ap=new Path();@Override public void draw(Canvas c){Rect b=getBounds();float w=b.width(),h=b.height();if(w<=0||h<=0)return;boolean on=isAccountEffectivelyActive(accId);float pad=AndroidUtilities.dp(1.5f);rf.set(pad,pad,w-pad,h-pad);float rad=rf.height()/2f;fp.setStyle(Paint.Style.FILL);fp.setColor(on?0xFF2ECC71:0x44757E8A);c.drawRoundRect(rf,rad,rad,fp);sp.setStyle(Paint.Style.STROKE);sp.setStrokeWidth(AndroidUtilities.dp(1));sp.setColor(on?0xFF58D68D:0x55FFFFFF);c.drawRoundRect(rf,rad,rad,sp);float kr=rad-AndroidUtilities.dp(2f),kx=on?(rf.right-rad):(rf.left+rad),ky=rf.centerY();fp.setColor(on?0xFFFFFFFF:0xFF4A525D);c.drawCircle(kx,ky,kr,fp);float r=kr*0.62f;if(on){int gc=0xFF1E8449;fp.setColor(gc);c.drawCircle(kx,ky+r*0.52f,Math.max(1.5f,r*0.2f),fp);sp.setColor(gc);sp.setStrokeCap(Paint.Cap.ROUND);sp.setStrokeWidth(Math.max(1.5f,r*0.22f));a1.set(kx-r*0.52f,ky+r*0.52f-r*0.52f,kx+r*0.52f,ky+r*0.52f+r*0.52f);c.drawArc(a1,-135,90,false,sp);a2.set(kx-r*0.95f,ky+r*0.52f-r*0.95f,kx+r*0.95f,ky+r*0.52f+r*0.95f);c.drawArc(a2,-135,90,false,sp);}else{fp.setColor(0xFFFFFFFF);ap.reset();ap.moveTo(kx,ky-r);ap.lineTo(kx+r*0.2f,ky-r*0.3f);ap.lineTo(kx+r*0.95f,ky+r*0.15f);ap.lineTo(kx+r*0.95f,ky+r*0.38f);ap.lineTo(kx+r*0.2f,ky+r*0.16f);ap.lineTo(kx+r*0.2f,ky+r*0.65f);ap.lineTo(kx+r*0.48f,ky+r*0.88f);ap.lineTo(kx+r*0.48f,ky+r);ap.lineTo(kx,ky+r*0.86f);ap.lineTo(kx-r*0.48f,ky+r);ap.lineTo(kx-r*0.48f,ky+r*0.88f);ap.lineTo(kx-r*0.2f,ky+r*0.65f);ap.lineTo(kx-r*0.2f,ky+r*0.16f);ap.lineTo(kx-r*0.95f,ky+r*0.38f);ap.lineTo(kx-r*0.95f,ky+r*0.15f);ap.lineTo(kx-r*0.2f,ky-r*0.3f);ap.close();c.drawPath(ap,fp);}}@Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter cf){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}};}
  private static int getRowAccountId(View row,int fallback){if(row==null)return fallback;try{Object tag=row.getTag();if(tag instanceof Integer)return (Integer)tag;}catch(Throwable ignored){}try{Object r=row.getClass().getMethod("getAccountNumber").invoke(row);if(r instanceof Integer)return (Integer)r;}catch(Throwable ignored){}try{Field f=row.getClass().getDeclaredField("accountNumber");f.setAccessible(true);return f.getInt(row);}catch(Throwable ignored){}return fallback;}
  public static Context safeDialogCtx(Context ctx){Context c=ctx;while(c instanceof ContextWrapper&&!(c instanceof Activity))c=((ContextWrapper)c).getBaseContext();if(c instanceof Activity&&!((Activity)c).isFinishing())return c;if(currentRootView!=null){Context rc=currentRootView.getContext();while(rc instanceof ContextWrapper&&!(rc instanceof Activity))rc=((ContextWrapper)rc).getBaseContext();if(rc instanceof Activity&&!((Activity)rc).isFinishing())return rc;}return ctx;}
  private static void showAntiFraudLimitDialog(Context ctx){try{new AlertDialog.Builder(safeDialogCtx(ctx)).setTitle(DrgLang.get("bg_limit_title")).setMessage(DrgLang.get("bg_limit_msg")).setPositiveButton("OK",null).show();}catch(Throwable t){toast(DrgLang.get("bg_limit_msg"));}}
  private static void showSelectedAccountErrDialog(Context ctx){try{new AlertDialog.Builder(safeDialogCtx(ctx)).setTitle("DrgGram").setMessage(DrgLang.get("bg_sel_err")).setPositiveButton("OK",null).show();}catch(Throwable t){toast(DrgLang.get("bg_sel_err"));}}
  public static void attachAccountReorderHook(final View addAccItem,final TextView tv){if(addAccItem==null)return;ensureBgCache();refreshEffectiveCache();try{if(tv!=null){tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14f);tv.setSingleLine(true);}}catch(Throwable ignored){}for(int delay:new int[]{50,180,420}){H.postDelayed(()->{try{ViewParent vp=addAccItem.getParent();if(!(vp instanceof ViewGroup))return;final ViewGroup vg=(ViewGroup)vp;final int minW=AndroidUtilities.dp(242);if(vg.getMinimumWidth()<minW){vg.setMinimumWidth(minW);vg.requestLayout();}if(vg.getParent() instanceof View){View pv=(View)vg.getParent();if(pv.getMinimumWidth()<minW){pv.setMinimumWidth(minW);pv.requestLayout();}}if(addAccItem.getMinimumWidth()<minW)addAccItem.setMinimumWidth(minW);final List<View> accViews=new ArrayList<>();int firstAccIdx=-1;for(int i=0;i<vg.getChildCount();i++){View ch=vg.getChildAt(i);if(ch==addAccItem)continue;if(ch instanceof ViewGroup&&ch.getVisibility()==View.VISIBLE&&ch.getHeight()>=AndroidUtilities.dp(32)){if(firstAccIdx<0)firstAccIdx=i;accViews.add(ch);}else if(Build.VERSION.SDK_INT>=23)ch.setForeground(null);}final int minIdx=firstAccIdx>=0?firstAccIdx:2;final List<Integer> accIds=getSortedActiveAccounts();for(int i=0;i<accViews.size()&&i<accIds.size();i++){final View row=accViews.get(i);final int accId=getRowAccountId(row,accIds.get(i));if(row.getMinimumWidth()<minW)row.setMinimumWidth(minW);if(row.getLayoutParams()!=null&&row.getLayoutParams().width!=ViewGroup.LayoutParams.MATCH_PARENT){row.getLayoutParams().width=ViewGroup.LayoutParams.MATCH_PARENT;row.requestLayout();}if(row instanceof ViewGroup){final ViewGroup rg=(ViewGroup)row;View oldTgl=rg.findViewWithTag("drg_bg_tgl");if(oldTgl==null){final View tgl=new View(rg.getContext());tgl.setTag("drg_bg_tgl");tgl.setClickable(true);tgl.setBackground(makeBgToggleDrawable(accId));tgl.setOnClickListener(v->{ensureBgCache();int sel=UserConfig.selectedAccount;if(accId==sel){v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);showSelectedAccountErrDialog(v.getContext());return;}boolean curPinned=bgPrefCache[accId];if(!curPinned){if(getTotalActiveCount()>=10){v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);showAntiFraudLimitDialog(v.getContext());return;}bgPrefCache[accId]=true;gsp().edit().putBoolean("bg_acc_"+accId,true).apply();}else{bgPrefCache[accId]=false;gsp().edit().putBoolean("bg_acc_"+accId,false).apply();}refreshEffectiveCache();if(!effectiveActiveCache[accId])pauseAccountNow(accId);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);for(int k=0;k<vg.getChildCount();k++){View rc=vg.getChildAt(k);if(rc instanceof ViewGroup){View t2=((ViewGroup)rc).findViewWithTag("drg_bg_tgl");if(t2!=null)t2.invalidate();}}H.removeCallbacks(bgStartRunner);H.removeCallbacksAndMessages(BG_TOKEN);H.postDelayed(bgStartRunner,250L);DrgProfileAccounts.refreshAllActive();});if(rg instanceof FrameLayout){FrameLayout.LayoutParams tlp=new FrameLayout.LayoutParams(AndroidUtilities.dp(40),AndroidUtilities.dp(24),Gravity.RIGHT|Gravity.CENTER_VERTICAL);tlp.rightMargin=AndroidUtilities.dp(8);rg.addView(tgl,tlp);}else if(rg instanceof LinearLayout){LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(AndroidUtilities.dp(40),AndroidUtilities.dp(24));tlp.gravity=Gravity.CENTER_VERTICAL;tlp.rightMargin=AndroidUtilities.dp(8);rg.addView(tgl,tlp);}else{rg.addView(tgl,new ViewGroup.LayoutParams(AndroidUtilities.dp(40),AndroidUtilities.dp(24)));}List<View> rCh=new ArrayList<>();collectViews(rg,rCh);for(View cv:rCh){if(cv!=tgl&&(cv instanceof TextView||cv.getClass().getSimpleName().contains("SimpleTextView"))){if(cv instanceof TextView){TextView ntv=(TextView)cv;ntv.setSingleLine(true);ntv.setMaxLines(1);ntv.setEllipsize(TextUtils.TruncateAt.END);}ViewGroup.LayoutParams clp=cv.getLayoutParams();if(clp instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams mlp=(ViewGroup.MarginLayoutParams)clp;int needRight=rg instanceof LinearLayout?AndroidUtilities.dp(26):AndroidUtilities.dp(74);if(mlp.rightMargin<needRight){mlp.rightMargin=needRight;cv.setLayoutParams(mlp);}}}}}else oldTgl.invalidate();}if(!hookedAccRows.add(row))continue;row.setWillNotDraw(false);if(Build.VERSION.SDK_INT>=23)row.setForeground(makeGridForeground(row));row.invalidate();row.setOnLongClickListener(v->{v.setTag(0x7F000001,Boolean.TRUE);v.setAlpha(0.75f);v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);return true;});row.setOnTouchListener(new View.OnTouchListener(){float downY=0;boolean dragging=false;@Override public boolean onTouch(View v,MotionEvent ev){int act=ev.getActionMasked();if(act==MotionEvent.ACTION_DOWN){downY=ev.getRawY();if(v instanceof ViewGroup){View tv2=((ViewGroup)v).findViewWithTag("drg_bg_tgl");if(tv2!=null&&ev.getX()>=tv2.getLeft()-AndroidUtilities.dp(4)&&ev.getX()<=tv2.getRight()+AndroidUtilities.dp(4)){dragging=false;return false;}}if(ev.getX()>=v.getWidth()-AndroidUtilities.dp(74)&&ev.getX()<v.getWidth()-AndroidUtilities.dp(48)){dragging=true;vg.requestDisallowInterceptTouchEvent(true);if(vg.getParent()!=null)vg.getParent().requestDisallowInterceptTouchEvent(true);v.setAlpha(0.75f);v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);return true;}dragging=false;return false;}if(!dragging&&Boolean.TRUE.equals(v.getTag(0x7F000001))){dragging=true;downY=ev.getRawY();vg.requestDisallowInterceptTouchEvent(true);if(vg.getParent()!=null)vg.getParent().requestDisallowInterceptTouchEvent(true);}if(!dragging)return false;if(act==MotionEvent.ACTION_MOVE){float dy=ev.getRawY()-downY;v.setTranslationY(dy*0.4f);int step=Math.max(AndroidUtilities.dp(36),v.getHeight()*3/4);if(Math.abs(dy)>=step){int curIdx=vg.indexOfChild(v),targetIdx=dy>0?curIdx+1:curIdx-1;if(targetIdx>=minIdx&&targetIdx<vg.getChildCount()){v.setTranslationY(0f);vg.removeViewAt(curIdx);vg.addView(v,targetIdx);downY=ev.getRawY();v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);saveNewOrderFromPopup(vg,accViews,accIds);}}return true;}else if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_CANCEL){v.setTranslationY(0f);v.setAlpha(1.0f);v.setTag(0x7F000001,null);dragging=false;return true;}return true;}});}}catch(Throwable ignored){}},delay);}}
  private static void saveNewOrderFromPopup(ViewGroup vg,List<View> origViews,List<Integer> origAccs){try{int baseTime=100000,rank=0;for(int i=0;i<vg.getChildCount();i++){int origIdx=origViews.indexOf(vg.getChildAt(i));if(origIdx>=0&&origIdx<origAccs.size()){int acc=origAccs.get(origIdx);UserConfig.getInstance(acc).loginTime=baseTime+(rank*100);UserConfig.getInstance(acc).saveConfig(false);rank++;}}DrgProfileAccounts.refreshAllActive();}catch(Throwable ignored){}}
  public static Drawable createBgToggleDrawable(int accId){return makeBgToggleDrawable(accId);}
  public static boolean toggleAccountBg(Context ctx,int accId){try{ensureBgCache();int sel=UserConfig.selectedAccount;if(accId==sel){showSelectedAccountErrDialog(ctx);return false;}boolean curPinned=bgPrefCache[accId];if(!curPinned){if(getTotalActiveCount()>=10){showAntiFraudLimitDialog(ctx);return false;}bgPrefCache[accId]=true;gsp().edit().putBoolean("bg_acc_"+accId,true).apply();}else{bgPrefCache[accId]=false;gsp().edit().putBoolean("bg_acc_"+accId,false).apply();}refreshEffectiveCache();if(!effectiveActiveCache[accId])pauseAccountNow(accId);H.removeCallbacks(bgStartRunner);H.removeCallbacksAndMessages(BG_TOKEN);H.postDelayed(bgStartRunner,250L);return true;}catch(Throwable ignored){return false;}}
  public static void saveAccountOrder(List<Integer> orderedAccs){try{if(orderedAccs==null)return;int baseTime=100000,rank=0;for(int i=0;i<orderedAccs.size();i++){Integer aObj=orderedAccs.get(i);if(aObj==null)continue;int acc=aObj;if(acc<0||acc>=100)continue;UserConfig.getInstance(acc).loginTime=baseTime+(rank*100);UserConfig.getInstance(acc).saveConfig(false);rank++;}}catch(Throwable ignored){}}
  public static CharSequence prependSvgTrashSpan(CharSequence timeStr){if(timeStr==null||(timeStr instanceof Spanned&&timeStr.toString().startsWith("      ")))return timeStr;SpannableStringBuilder ssb=new SpannableStringBuilder("      ").append(timeStr);ssb.setSpan(new ReplacementSpan(){@Override public int getSize(Paint p,CharSequence t,int s,int e,Paint.FontMetricsInt fm){return (int)Math.ceil(p.measureText(t,s,e));}@Override public void draw(Canvas c,CharSequence t,int s,int e,float x,int top,int y,int bottom,Paint p){try{Drawable d=ApplicationLoader.applicationContext.getResources().getDrawable(R.drawable.msg_delete).mutate();d.setColorFilter(new PorterDuffColorFilter(p.getColor(),PorterDuff.Mode.SRC_IN));int sz=AndroidUtilities.dp(11);float w=p.measureText(t,s,e);int dx=(int)(x+Math.max(0f,(w-sz)/2f)),dy=top+(bottom-top-sz)/2;d.setBounds(dx,dy,dx+sz,dy+sz);d.draw(c);}catch(Throwable ignored){}}},0,5,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return ssb;}
  public static GradientDrawable makeLiquidGlass(int radDp){GradientDrawable g=new GradientDrawable();g.setColor(0xE618222D);g.setCornerRadius(AndroidUtilities.dp(radDp));g.setStroke(Math.max(1,AndroidUtilities.dp(1)),0x33FFFFFF);return g;}

  // ===== GEMINI EXPRESSIVE PROGRESS CAPSULE =====

  private static final class ProgressPillView extends FrameLayout {
    private final TextView labelTv;
    private float targetPct=-1f;
    private float displayPct=0f;
    private boolean indeterminate=true;
    private boolean tickScheduled=false;
    private final Paint bgPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf=new RectF();
    private final Path clipPath=new Path();

    private final Runnable animTick=new Runnable(){
      @Override public void run(){
        tickScheduled=false;
        if(!isAttachedToWindow())return;
        invalidate();
        tickScheduled=true;
        postDelayed(this,25L);
      }
    };

    ProgressPillView(Context ctx){
      super(ctx);
      bgPaint.setStyle(Paint.Style.FILL);
      bgPaint.setColor(0xEB071124);
      fillPaint.setStyle(Paint.Style.FILL);
      sheenPaint.setStyle(Paint.Style.FILL);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.2f));

      labelTv=new TextView(ctx);
      labelTv.setTextColor(0xFFFFFFFF);
      labelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP,13f);
      labelTv.setTypeface(DrgStyle.fontMedium());
      labelTv.setSingleLine(true);
      labelTv.setMaxLines(1);
      labelTv.setEllipsize(TextUtils.TruncateAt.END);
      labelTv.setMaxWidth(AndroidUtilities.dp(320));
      labelTv.setGravity(Gravity.CENTER);
      labelTv.setPadding(AndroidUtilities.dp(18),AndroidUtilities.dp(9),AndroidUtilities.dp(18),AndroidUtilities.dp(9));
      labelTv.setShadowLayer(AndroidUtilities.dpf2(2f),0f,AndroidUtilities.dpf2(0.8f),0x80000000);
      addView(labelTv,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));

      setBackground(new Drawable(){
        @Override public void draw(Canvas c){
          Rect b=getBounds();
          int w=b.width(),h=b.height();
          if(w<=0||h<=0)return;
          float ins=AndroidUtilities.dpf2(0.8f);
          rf.set(b.left+ins,b.top+ins,b.right-ins,b.bottom-ins);
          float rad=rf.height()*0.5f;

          c.drawRoundRect(rf,rad,rad,bgPaint);

          clipPath.reset();
          clipPath.addRoundRect(rf,rad,rad,Path.Direction.CW);
          c.save();
          c.clipPath(clipPath);

          long now=SystemClock.uptimeMillis();
          if(indeterminate){
            float p=((now%1500L)/1500f);
            float barW=rf.width()*0.48f;
            float bx=rf.left-barW+(rf.width()+barW*2f)*p;
            fillPaint.setShader(new LinearGradient(bx,0f,bx+barW,0f,
                new int[]{0x001D4ED8,0xE02563EB,0xF538BDF8,0xE01D4ED8,0x001D4ED8},
                null,Shader.TileMode.CLAMP));
            c.drawRect(bx,rf.top,bx+barW,rf.bottom,fillPaint);
          }else{
            displayPct+=(targetPct-displayPct)*0.28f;
            if(Math.abs(targetPct-displayPct)<0.2f)displayPct=targetPct;
            float fillRight=rf.left+rf.width()*(Math.max(0f,Math.min(100f,displayPct))/100f);
            if(fillRight>rf.left+1f){
              fillPaint.setShader(new LinearGradient(rf.left,rf.top,Math.max(rf.left+2f,fillRight),rf.bottom,
                  new int[]{0xEB0E2A6F,0xF21D4ED8,0xF538BDF8},null,Shader.TileMode.CLAMP));
              c.drawRect(rf.left,rf.top,fillRight,rf.bottom,fillPaint);

              float sw=rf.width()*0.32f;
              float sp=((now%1500L)/1500f);
              float sx=rf.left-sw+(fillRight-rf.left+sw*2f)*sp;
              sheenPaint.setShader(new LinearGradient(sx,0f,sx+sw,0f,
                  new int[]{0x00FFFFFF,0x4493C5FD,0x00FFFFFF},null,Shader.TileMode.CLAMP));
              c.drawRect(rf.left,rf.top,fillRight,rf.bottom,sheenPaint);
            }
          }
          c.restore();

          rimPaint.setShader(new LinearGradient(rf.left,rf.top,rf.right,rf.bottom,
              new int[]{0x9960A5FA,0x552563EB,0x8838BDF8},null,Shader.TileMode.CLAMP));
          c.drawRoundRect(rf,rad,rad,rimPaint);

          if(!tickScheduled&&isAttachedToWindow()){
            tickScheduled=true;
            postDelayed(animTick,25L);
          }
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter cf){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
      });

      if(Build.VERSION.SDK_INT>=21)setElevation(AndroidUtilities.dp(12));
    }

    void updateStatus(String rawText){
      String t=rawText!=null?rawText.trim():"";
      int pct=-1;
      Matcher mp=Pattern.compile("(\\d{1,3})\\s*%").matcher(t);
      if(mp.find()){
        try{pct=Math.max(0,Math.min(100,Integer.parseInt(mp.group(1))));}catch(Throwable ignored){}
      }else{
        Matcher mf=Pattern.compile("(\\d+)\\s*/\\s*(\\d+)").matcher(t);
        if(mf.find()){
          try{
            long num=Long.parseLong(mf.group(1)),den=Long.parseLong(mf.group(2));
            if(den>0){
              pct=(int)Math.max(0,Math.min(100,Math.round(num*100.0/den)));
              t=t+" ("+pct+"%)";
            }
          }catch(Throwable ignored){}
        }
      }
      indeterminate=(pct<0);
      if(!indeterminate){
        targetPct=pct;
        if(displayPct<=0.01f&&pct>0)displayPct=Math.max(4f,pct*0.5f);
      }
      labelTv.setText(t);
      invalidate();
    }
  }

  public static void updateProgressBanner(final String text,final boolean hide){
    H.post(()->{
      try{
        ViewGroup vg=DrgEffects.getLiveDecorRoot();
        if(vg==null&&currentRootView instanceof ViewGroup)vg=(ViewGroup)currentRootView;
        if(vg==null)return;
        View old=vg.findViewWithTag("drg_prog_pill");
        if(hide){
          if(old!=null)vg.removeView(old);
          return;
        }
        ProgressPillView pv;
        if(old instanceof ProgressPillView){
          pv=(ProgressPillView)old;
        }else{
          if(old!=null)vg.removeView(old);
          pv=new ProgressPillView(vg.getContext());
          pv.setTag("drg_prog_pill");
          FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
          lp.topMargin=Math.max(AndroidUtilities.dp(52),AndroidUtilities.statusBarHeight+AndroidUtilities.dp(14));
          vg.addView(pv,lp);
        }
        pv.updateStatus(text);
        pv.bringToFront();
      }catch(Throwable ignored){}
    });
  }

  public static String lang(){return DrgLang.lang();}
  public static String tr(String uk,String ru,String en){String l=lang();return l.startsWith("uk")?uk:(l.startsWith("ru")?ru:en);}
  public static String tgStr(String key,String uk,String ru,String en){String s=DrgLang.tgRaw(key);if(!s.isEmpty())return s;return tr(uk,ru,en);}
  public static void toast(final String m){if(DrgDisguise.isGateLocked())return;H.post(()->{try{Toast.makeText(ApplicationLoader.applicationContext,m,Toast.LENGTH_SHORT).show();}catch(Throwable ignored){}});}
  private static String now(){return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date());}
  public static synchronized void log(int a,String e){try{String o=sp(a).getString("log",""),u="["+now()+"] "+e+"\n"+o;if(u.length()>25000)u=u.substring(0,25000);sp(a).edit().putString("log",u).apply();}catch(Throwable ignored){}}

  public static Set<String> antiDelWatched(int a){if(a<0||a>=100||ApplicationLoader.applicationContext==null)return Collections.emptySet();Set<String> s=antiDelWatchedCache[a];if(s==null){try{s=Collections.synchronizedSet(new HashSet<>(sp(a).getStringSet("anti_del_watched",Collections.emptySet())));}catch(Throwable t){s=Collections.synchronizedSet(new HashSet<>());}antiDelWatchedCache[a]=s;}return s;}
  public static boolean isAntiDelWatched(int a,long did){if(did==0)return false;Set<String> s=antiDelWatched(a);return !s.isEmpty()&&s.contains(String.valueOf(did));}
  public static boolean isAntiDelete(int a){return !antiDelWatched(a).isEmpty();}
  public static void toggleAntiDelWatch(int a,long did){if(did==0)return;Arrays.fill(observedUiSlots,0L);Set<String> s=new HashSet<>(antiDelWatched(a));String k=String.valueOf(did),title=antiDelDialogTitle(a,did);if(s.contains(k)){s.remove(k);antiDelWatchedCache[a]=Collections.synchronizedSet(s);sp(a).edit().putStringSet("anti_del_watched",s).apply();toast(title+tr(" - анти-видалення вимкнено"," - анти-удаление выключено"," - anti-delete disabled"));}else{s.add(k);antiDelWatchedCache[a]=Collections.synchronizedSet(s);sp(a).edit().putStringSet("anti_del_watched",s).putString("adname_"+did,title).apply();toast(title+tr(" - додано в анти-видалення"," - добавлен в анти-удаление"," - added to anti-delete"));}}
  public static String antiDelDialogTitle(int a,long did){try{MessagesController mc=MessagesController.getInstance(a);if(did>0){TLRPC.User u=mc.getUser(did);if(u!=null)return radarUserTitle(a,u,did);}else if(did<0){TLRPC.Chat c=mc.getChat(Math.abs(did));if(c!=null&&c.title!=null&&!c.title.isEmpty())return c.title;}}catch(Throwable ignored){}return sp(a).getString("adname_"+did,did<0?("Chat "+Math.abs(did)):("ID "+did));}

  public static boolean isUnlimitedSelect(int a){if(a>=0&&a<100){byte c=unlimSelCache[a];if(c!=0)return c==2;boolean v=sp(a).getBoolean("unlim_sel",true);unlimSelCache[a]=(byte)(v?2:1);return v;}return sp(a).getBoolean("unlim_sel",true);}
  public static boolean isVoiceTiming(int a){return sp(a).getBoolean("voice_time",false);}
  public static int getVoiceMode(int a){return sp(a).getInt("voice_mode",0);}
  private static long mutedPmKey(int a,long did){return (((long)(a&0x7F))<<56)^(did&0x00FFFFFFFFFFFFFFL);}
  public static boolean isAutoDelOwnGlobal(int a){return sp(a).getBoolean("auto_del_own_global",false);}
  public static long getAutoDelOwnSec(int a,long did){if(a<0||a>=100)return 0L;if(isAutoDelOwnGlobal(a))return sp(a).getLong("auto_del_own_global_sec",0L);return did!=0?sp(a).getLong("auto_del_own_"+did,0L):0L;}
  public static void setAutoDelOwnSec(int a,long did,long sec){if(a<0||a>=100)return;if(isAutoDelOwnGlobal(a))sp(a).edit().putLong("auto_del_own_global_sec",sec).apply();else if(did!=0)sp(a).edit().putLong("auto_del_own_"+did,sec).apply();}
  public static String formatAutoDelOwnLabel(long sec){if(sec<=0)return "";for(int i=1;i<AUTO_DEL_SECS.length;i++)if(AUTO_DEL_SECS[i]==sec)return DrgLang.get(AUTO_DEL_KEYS[i]);return sec+"s";}
  private static void scheduleAutoDeleteCheck(final int a,long delayMs){if(a<0||a>=100)return;final Object tok=AUTO_DEL_TOKENS[a];H.removeCallbacksAndMessages(tok);H.postAtTime(()->processAutoDeleteQueue(a),tok,SystemClock.uptimeMillis()+Math.max(120L,delayMs));}
  public static void onOutgoingSentMessage(final int a,long did,final int mid,final TLRPC.Message msg,final boolean isSched){
    try{
      if(a<0||a>=100||mid<=0||isSched||ApplicationLoader.applicationContext==null)return;
      if(msg!=null&&!msg.out)return;
      if(did==0&&msg!=null)did=DrgExtra.resolveMsgDid(a,msg);
      if(did==0)return;
      long sec=getAutoDelOwnSec(a,did);
      if(sec<=0)return;
      String dedup=a+"_"+did+"_"+mid;
      if(!autoDelScheduledKeys.add(dedup))return;
      if(autoDelScheduledKeys.size()>4000)autoDelScheduledKeys.clear();
      long due=System.currentTimeMillis()+sec*1000L;
      synchronized(AUTO_DEL_TOKENS[a]){
        String cur=sp(a).getString("auto_del_own_q","");
        String entry=did+":"+mid+":"+due;
        String next=cur.isEmpty()?entry:(cur+"\n"+entry);
        sp(a).edit().putString("auto_del_own_q",next).apply();
      }
      scheduleAutoDeleteCheck(a,Math.min(sec*1000L+60L,60000L));
    }catch(Throwable ignored){}
  }
  public static void processAutoDeleteQueue(final int a){
    try{
      if(a<0||a>=100||ApplicationLoader.applicationContext==null)return;
      String raw;
      synchronized(AUTO_DEL_TOKENS[a]){raw=sp(a).getString("auto_del_own_q","");}
      if(raw==null||raw.isEmpty())return;
      if(!isNativeInit(a)||!UserConfig.getInstance(a).isClientActivated()){scheduleAutoDeleteCheck(a,2000L);return;}
      long now=System.currentTimeMillis();
      Map<Long,ArrayList<Integer>> dueMap=new LinkedHashMap<>();
      StringBuilder rem=new StringBuilder();
      long minWait=Long.MAX_VALUE;
      synchronized(AUTO_DEL_TOKENS[a]){
        raw=sp(a).getString("auto_del_own_q","");
        if(raw==null||raw.isEmpty())return;
        for(String ln:raw.split("\\n")){
          if(ln.isEmpty())continue;
          String[] p=ln.split(":");
          if(p.length!=3)continue;
          try{
            long did=Long.parseLong(p[0]);
            int mid=Integer.parseInt(p[1]);
            long due=Long.parseLong(p[2]);
            if(did==0||mid<=0)continue;
            if(now>=due){
              ArrayList<Integer> list=dueMap.get(did);
              if(list==null){list=new ArrayList<>();dueMap.put(did,list);}
              list.add(mid);
            }else{
              if(rem.length()>0)rem.append('\n');
              rem.append(ln);
              long w=due-now;
              if(w<minWait)minWait=w;
            }
          }catch(Throwable ignored){}
        }
        if(!dueMap.isEmpty())sp(a).edit().putString("auto_del_own_q",rem.toString()).apply();
      }
      if(!dueMap.isEmpty()){
        H.post(()->{
          try{
            MessagesController mc=MessagesController.getInstance(a);
            for(Map.Entry<Long,ArrayList<Integer>> en:dueMap.entrySet()){
              long did=en.getKey();
              ArrayList<Integer> mids=en.getValue();
              if(mids==null||mids.isEmpty())continue;
              for(Integer mid:mids){
                selfAutoDelIds.add(a+"_"+did+"_"+mid);
                selfAutoDelIds.add(a+"_0_"+mid);
              }
              if(selfAutoDelIds.size()>4000)selfAutoDelIds.clear();
              TLRPC.EncryptedChat ec=DialogObject.isEncryptedDialog(did)?mc.getEncryptedChat(DialogObject.getEncryptedChatId(did)):null;
              mc.deleteMessages(mids,null,ec,did,0,true,0);
            }
          }catch(Throwable ignored){}
        });
      }
      if(minWait!=Long.MAX_VALUE){
        scheduleAutoDeleteCheck(a,Math.min(Math.max(250L,minWait+50L),60000L));
      }
    }catch(Throwable ignored){}
  }

  public static boolean isMutedPm(int a,long did){if(did<=0||a<0||a>=100)return false;long k=mutedPmKey(a,did);Boolean b=mutedPmCache.get(k);if(b!=null)return b;boolean v=sp(a).getBoolean("mute_pm_"+did,false);mutedPmCache.put(k,v);return v;}
  public static boolean isGhostOpt(int a,int idx){return sp(a).getBoolean("ghost_"+idx,false);}
  public static boolean isGhostOnlineHidden(int a){return a>=0&&a<100&&(isGhostOpt(a,2)||isGhostOpt(a,4));}
  public static int getGhostCount(int a){int c=0;for(int i=0;i<5;i++)if(isGhostOpt(a,i))c++;return c;}
  public static void sendImmediateOfflineSync(final int a){sendImmediateOfflineSync(a,0);}
  public static void sendImmediateOfflineSync(final int a,final int flags){
    try{
      if(a<0||a>=100||!isGhostOnlineHidden(a)||!UserConfig.getInstance(a).isClientActivated())return;
      org.telegram.tgnet.tl.TL_account.updateStatus req=new org.telegram.tgnet.tl.TL_account.updateStatus();
      req.offline=true;
      cachedOfflineReq=req;
      ConnectionsManager.getInstance(a).sendRequestSync(req,null,null,null,flags,ConnectionsManager.DEFAULT_DATACENTER_ID,ConnectionsManager.ConnectionTypeGeneric,true);
    }catch(Throwable ignored){}
  }
  public static void forceOfflineNow(final int a){
    if(!isNativeInit(a)||!isGhostOnlineHidden(a))return;
    try{
      if(!UserConfig.getInstance(a).isClientActivated())return;
      org.telegram.tgnet.tl.TL_account.updateStatus req=new org.telegram.tgnet.tl.TL_account.updateStatus();
      req.offline=true;
      cachedOfflineReq=req;
      ConnectionsManager.getInstance(a).sendRequest(req,(res,err)->{});
    }catch(Throwable ignored){}
  }
  public static boolean shouldTriggerAutoOffline(final int a,final TLObject req){
    if(req==null||!isGhostOnlineHidden(a))return false;
    if(a!=UserConfig.selectedAccount&&!isAccountEffectivelyActive(a))return false;
    if(req instanceof org.telegram.tgnet.tl.TL_account.updateStatus)return false;
    String n=req.getClass().getSimpleName().toLowerCase(Locale.US);
    if(n.contains("updatestatus")||n.contains("privacy")||n.contains("getunread"))return false;
    return n.contains("sendmessage")||n.contains("sendmedia")||n.contains("sendmulti")||n.contains("forwardmessages")||
        n.contains("sendreaction")||n.contains("sendpaidreaction")||n.contains("sendinlinebotresult")||
        n.contains("sendscheduledmessages")||n.contains("sendquickreplymessages")||n.contains("sendvote")||
        n.contains("sendencrypted")||n.contains("sendscreenshotnotification")||n.contains("sendwebview")||
        n.contains("editmessage")||n.contains("deletemessages")||n.contains("deletehistory")||
        n.contains("readhistory")||n.contains("readdiscussion")||n.contains("readencrypted")||
        n.contains("readmessagecontents")||n.contains("readmentions")||n.contains("readreactions")||
        n.contains("readsavedhistory")||n.contains("readpollvotes")||n.contains("readstories")||
        n.contains("settyping")||n.contains("encryptedtyping")||n.contains("savedraft")||
        n.contains("joinchannel")||n.contains("importchatinvite")||n.contains("addchatuser")||
        n.contains("createchat")||n.contains("createchannel")||n.contains("requestcall")||n.contains("acceptcall");
  }
  public static void onOnlineTriggerSent(final int a){onOnlineTriggerSent(a,false);}
  public static void onOnlineTriggerSent(final int a,final boolean batched){
    if(a<0||a>=100||!isGhostOnlineHidden(a))return;
    sendImmediateOfflineSync(a,batched?ConnectionsManager.RequestFlagInvokeAfter:0);
    final Object tok=OFFLINE_TOKENS[a];
    H.removeCallbacksAndMessages(tok);
    long up=SystemClock.uptimeMillis();
    H.postAtTime(()->forceOfflineNow(a),tok,up+900L);
    H.postAtTime(()->forceOfflineNow(a),tok,up+3000L);
    H.postAtTime(()->forceOfflineNow(a),tok,up+7000L);
    H.postAtTime(()->forceOfflineNow(a),tok,up+13000L);
  }
  public static boolean handleChunkedDelete(final int a,final ArrayList<Integer> msgs,final ArrayList<Long> rnds,final TLRPC.EncryptedChat enc,final long did,final int topicId,final boolean forAll,final int mode){if(inChunkDel||msgs==null||msgs.size()<=100)return false;sendDeleteChunk(a,new ArrayList<>(msgs),0,rnds,enc,did,topicId,forAll,mode);return true;}
  private static void sendDeleteChunk(final int a,final List<Integer> all,final int st,final ArrayList<Long> rnds,final TLRPC.EncryptedChat enc,final long did,final int topicId,final boolean forAll,final int mode){if(st>=all.size()){updateProgressBanner("",true);return;}final int end=Math.min(st+100,all.size());final ArrayList<Integer> batch=new ArrayList<>(all.subList(st,end));updateProgressBanner(tr("Видалення: ","Удаление: ","Deleting: ")+((end*100)/all.size())+"% ("+end+"/"+all.size()+")",false);H.post(()->{try{inChunkDel=true;MessagesController.getInstance(a).deleteMessages(batch,rnds,enc,did,topicId,forAll,mode);}catch(Throwable ignored){}finally{inChunkDel=false;}});if(end<all.size())H.postDelayed(()->sendDeleteChunk(a,all,end,rnds,enc,did,topicId,forAll,mode),350);else H.postDelayed(()->updateProgressBanner("",true),1500);}
  @SuppressWarnings("unchecked") public static boolean shouldBlockRequest(final int a,final TLObject req){
    if(req==null)return false;
    if(req instanceof org.telegram.tgnet.tl.TL_account.updateStatus){
      org.telegram.tgnet.tl.TL_account.updateStatus us=(org.telegram.tgnet.tl.TL_account.updateStatus)req;
      if((a!=UserConfig.selectedAccount&&!isAccountEffectivelyActive(a))||isGhostOnlineHidden(a))us.offline=true;
      cachedOfflineReq=us;
      return false;
    }
    String n=req.getClass().getSimpleName().toLowerCase(Locale.US);
    if(a!=UserConfig.selectedAccount&&!isAccountEffectivelyActive(a)){if(n.contains("updatestatus")){try{req.getClass().getField("offline").setBoolean(req,true);}catch(Throwable ignored){}}return false;}
    if(DrgExtra.interceptProtectedForward(a,req))return true;
    if(DrgExtra.shouldBlockReadContents(a,req))return true;
    if(n.contains("privacy"))return false;
    if(isGhostOpt(a,0)&&!n.contains("getunread")&&(n.contains("readhistory")||n.contains("readdiscussion")||n.contains("readencrypted")||n.contains("readmessagecontents")||n.contains("readsavedhistory")))return true;
    if(isGhostOpt(a,1)&&n.contains("readstories"))return true;
    if(isGhostOpt(a,3)&&(n.contains("settyping")||n.contains("encryptedtyping")))return true;
    if((isGhostOnlineHidden(a)||isGhostOpt(a,3))&&n.contains("savedraft"))return true;
    if(n.contains("updatestatus")){try{if(isGhostOnlineHidden(a))req.getClass().getField("offline").setBoolean(req,true);cachedOfflineReq=req;}catch(Throwable ignored){}return false;}
    if(n.contains("deletemessages")){try{Field idF=req.getClass().getField("id");ArrayList<Integer> ids=(ArrayList<Integer>)idF.get(req);if(ids!=null&&ids.size()>100){List<Integer> copy=new ArrayList<>(ids);idF.set(req,new ArrayList<>(copy.subList(0,100)));for(int s=100;s<copy.size();s+=100){final int st=s,en=Math.min(s+100,copy.size());H.postDelayed(()->{try{TLObject nr=(TLObject)req.getClass().getDeclaredConstructor().newInstance();for(Field f:req.getClass().getFields()){try{f.set(nr,f.get(req));}catch(Throwable ignored){}}idF.set(nr,new ArrayList<>(copy.subList(st,en)));ConnectionsManager.getInstance(a).sendRequest(nr,(r2,e2)->{});}catch(Throwable ignored){}},(s/100)*350L);}}}catch(Throwable ignored){}}
    return false;
  }
  public static int readAudio(AudioRecord rec,ByteBuffer buf,int size){return DrgVoice.readAudio(rec,buf,size,getVoiceMode(lastAccount));}
  public static int readAudio(AudioRecord rec,short[] s,int off,int size){return DrgVoice.readAudio(rec,s,off,size,getVoiceMode(lastAccount));}
  public static int readAudio(AudioRecord rec,byte[] b,int off,int size){return DrgVoice.readAudio(rec,b,off,size,getVoiceMode(lastAccount));}
  public static void processByteBufferPcm(ByteBuffer buf,int len){DrgVoice.processByteBufferPcm(buf,len,48000,getVoiceMode(lastAccount));}
  public static void processShortsPcm(short[] pcm,int off,int count){DrgVoice.processShortsPcm(pcm,off,count,48000,getVoiceMode(lastAccount));}
  public static CharSequence processOutgoingWithTiming(int a,CharSequence in){if(in==null||!isVoiceTiming(a))return in;try{MessageObject mo=MediaController.getInstance().getPlayingMessageObject();if(mo!=null&&mo.audioProgressSec>0){int sec=mo.audioProgressSec;String ts=String.format(Locale.US,"%02d:%02d ",sec/60,sec%60);if(!in.toString().startsWith(ts.trim()))return ts+in;}}catch(Throwable ignored){}return in;}
  private static String calcRegDate(long uid){long[][] pts={{1000000L,1378000000L},{50000000L,1420070400L},{150000000L,1451606400L},{300000000L,1483228800L},{500000000L,1514764800L},{800000000L,1546300800L},{1200000000L,1585699200L},{1700000000L,1614556800L},{2200000000L,1640995200L},{5200000000L,1656633600L},{6000000000L,1677628800L},{6800000000L,1704067200L},{7500000000L,1725148800L},{8200000000L,1743465600L},{9000000000L,1788220800L}};long ts=pts[pts.length-1][1];if(uid<=pts[0][0])ts=pts[0][1];else{for(int i=0;i<pts.length-1;i++){if(uid>=pts[i][0]&&uid<=pts[i+1][0]){double f=(double)(uid-pts[i][0])/(double)(pts[i+1][0]-pts[i][0]);ts=pts[i][1]+(long)(f*(pts[i+1][1]-pts[i][1]));break;}}}return new SimpleDateFormat("dd.MM.yyyy",Locale.getDefault()).format(new Date(ts*1000L));}
  public static String getProfileBadge(int a,long uid){if(uid<=0)uid=UserConfig.getInstance(a).getClientUserId();if(uid<=0)return "";try{TLRPC.User u=MessagesController.getInstance(a).getUser(uid);int dc=(u!=null&&u.photo!=null)?u.photo.dc_id:0;return "ID: "+uid+" • "+(dc>0?("DC"+dc):"DC2")+" • "+calcRegDate(uid);}catch(Throwable t){return "ID: "+uid;}}

  // ===== GEMINI EXPRESSIVE PROFILE BADGE (UNDER "у мережі" / ABOVE ACTION BUTTONS, NO FLICKER) =====

  private static final class ProfileBadgeView extends FrameLayout {
    private final TextView labelTv;
    private long copyWaveStart=0L;
    private boolean copyWaveActive=false;
    private boolean waveTickScheduled=false;
    boolean wantShow=false;
    private final Paint bgPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf=new RectF();
    private final Path clipPath=new Path();

    private final Runnable waveTick=new Runnable(){
      @Override public void run(){
        waveTickScheduled=false;
        if(!copyWaveActive||!isAttachedToWindow())return;
        invalidate();
        waveTickScheduled=true;
        postDelayed(this,20L);
      }
    };

    ProfileBadgeView(Context ctx){
      super(ctx);
      bgPaint.setStyle(Paint.Style.FILL);
      wavePaint.setStyle(Paint.Style.FILL);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.0f));

      labelTv=new TextView(ctx);
      labelTv.setTextColor(0xFFFFFFFF);
      labelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP,9.8f);
      labelTv.setTypeface(DrgStyle.fontMedium());
      labelTv.setSingleLine(true);
      labelTv.setMaxLines(1);
      labelTv.setEllipsize(TextUtils.TruncateAt.END);
      labelTv.setGravity(Gravity.CENTER);
      labelTv.setPadding(AndroidUtilities.dp(10),AndroidUtilities.dp(2.5f),AndroidUtilities.dp(10),AndroidUtilities.dp(2.5f));
      addView(labelTv,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));

      setBackground(new Drawable(){
        @Override public void draw(Canvas c){
          Rect b=getBounds();
          int w=b.width(),h=b.height();
          if(w<=0||h<=0)return;
          float ins=AndroidUtilities.dpf2(0.6f);
          rf.set(b.left+ins,b.top+ins,b.right-ins,b.bottom-ins);
          float rad=rf.height()*0.5f;

          bgPaint.setShader(new LinearGradient(rf.left,rf.top,rf.right,rf.bottom,
              new int[]{0xF20A1736,0xF513295D,0xF20B1D47},null,Shader.TileMode.CLAMP));
          c.drawRoundRect(rf,rad,rad,bgPaint);

          if(copyWaveActive){
            long el=SystemClock.uptimeMillis()-copyWaveStart;
            if(el>=580L){
              copyWaveActive=false;
            }else{
              float pr=el/580f;
              clipPath.reset();
              clipPath.addRoundRect(rf,rad,rad,Path.Direction.CW);
              c.save();
              c.clipPath(clipPath);
              float ww=rf.width()*0.55f;
              float wx=rf.left-ww+(rf.width()+ww*2f)*pr;
              wavePaint.setShader(new LinearGradient(wx,0f,wx+ww,0f,
                  new int[]{0x0038BDF8,0x8838BDF8,0xAA93C5FD,0x0038BDF8},null,Shader.TileMode.CLAMP));
              c.drawRect(wx,rf.top,wx+ww,rf.bottom,wavePaint);
              c.restore();
              if(!waveTickScheduled&&isAttachedToWindow()){
                waveTickScheduled=true;
                postDelayed(waveTick,20L);
              }
            }
          }

          rimPaint.setShader(new LinearGradient(rf.left,rf.top,rf.right,rf.bottom,
              new int[]{0x9060A5FA,0x443B82F6,0x7738BDF8},null,Shader.TileMode.CLAMP));
          c.drawRoundRect(rf,rad,rad,rimPaint);
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter cf){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
      });

      if(Build.VERSION.SDK_INT>=21)setElevation(AndroidUtilities.dp(6));
    }

    void setBadgeText(String s){labelTv.setText(s);}

    void setShownSmooth(boolean show){
      setClickable(show);
      if(show==wantShow)return;
      wantShow=show;
      animate().cancel();
      animate().alpha(show?1f:0f).setDuration(show?140L:90L).start();
    }

    void triggerCopyWave(){
      copyWaveStart=SystemClock.uptimeMillis();
      copyWaveActive=true;
      invalidate();
    }
  }

  private static int findProfileAvatarBottom(View v,View ignoreBadge,int[] rootLoc,int rw){
    if(v==null||v==ignoreBadge||v.getVisibility()!=View.VISIBLE||v.getAlpha()<0.08f)return -1;
    String cn=v.getClass().getSimpleName();
    if(cn.contains("ActionBar"))return -1;
    int rawW=v.getWidth(),rawH=v.getHeight();
    if(rawW<=0||rawH<=0)return -1;
    int w=Math.round(rawW*Math.abs(v.getScaleX()));
    int h=Math.round(rawH*Math.abs(v.getScaleY()));
    int[] vl=new int[2];
    v.getLocationInWindow(vl);
    int l=vl[0]-rootLoc[0],t=vl[1]-rootLoc[1],r=l+w,b=t+h;
    if(t>AndroidUtilities.dp(250))return -1;
    if((v instanceof BackupImageView||cn.contains("Avatar"))&&w>=AndroidUtilities.dp(40)&&h>=AndroidUtilities.dp(40)){
      if(Math.abs((l+r)*0.5f-rw*0.5f)<rw*0.26f)return b;
      return -1;
    }
    int best=-1;
    if(v instanceof ViewGroup){
      ViewGroup vg=(ViewGroup)v;
      for(int i=0;i<vg.getChildCount();i++){
        int c=findProfileAvatarBottom(vg.getChildAt(i),ignoreBadge,rootLoc,rw);
        if(c>best)best=c;
      }
    }
    return best;
  }

  private static void collectButtonCardTops(View v,View ignoreBadge,int[] rootLoc,int rw,int avBot,List<Integer> outTops){
    if(v==null||v==ignoreBadge||v.getVisibility()!=View.VISIBLE||v.getAlpha()<0.08f)return;
    String cn=v.getClass().getSimpleName();
    if(cn.contains("ActionBar"))return;
    int w=v.getWidth(),h=v.getHeight();
    if(w<=0||h<=0)return;
    int[] vl=new int[2];
    v.getLocationInWindow(vl);
    int t=vl[1]-rootLoc[1];
    if(t>AndroidUtilities.dp(370))return;
    int minT=(avBot>0)?(avBot+AndroidUtilities.dp(45)):AndroidUtilities.dp(170);
    if(t>=minT&&w>=AndroidUtilities.dp(50)&&w<=rw*0.36f&&h>=AndroidUtilities.dp(40)&&h<=AndroidUtilities.dp(88)){
      outTops.add(t);
      return;
    }
    if(v instanceof ViewGroup){
      ViewGroup vg=(ViewGroup)v;
      for(int i=0;i<vg.getChildCount();i++)collectButtonCardTops(vg.getChildAt(i),ignoreBadge,rootLoc,rw,avBot,outTops);
    }
  }

  private static int findProfileButtonsTop(ViewGroup root,View ignoreBadge,int[] rootLoc,int rw,int avBot){
    List<Integer> tops=new ArrayList<>();
    collectButtonCardTops(root,ignoreBadge,rootLoc,rw,avBot,tops);
    if(tops.size()<3)return -1;
    Collections.sort(tops);
    for(int i=0;i<=tops.size()-3;i++){
      if(tops.get(i+2)-tops.get(i)<=AndroidUtilities.dp(12))return tops.get(i);
    }
    return -1;
  }

  private static void findProfileOnlineAnchor(View v,View ignoreBadge,int[] rootLoc,int rw,int avBot,int btnTop,int[] out){
    if(v==null||v==ignoreBadge||v.getVisibility()!=View.VISIBLE||v.getAlpha()<0.08f)return;
    String cn=v.getClass().getSimpleName();
    if(cn.contains("ActionBar"))return;
    int rawW=v.getWidth(),rawH=v.getHeight();
    if(rawW<=0||rawH<=0)return;
    int w=Math.round(rawW*Math.abs(v.getScaleX()));
    int h=Math.round(rawH*Math.abs(v.getScaleY()));
    int[] vl=new int[2];
    v.getLocationInWindow(vl);
    int l=vl[0]-rootLoc[0],t=vl[1]-rootLoc[1],r=l+w,b=t+h;
    int minT=(avBot>0)?(avBot-AndroidUtilities.dp(4)):AndroidUtilities.dp(130);
    int maxB=(avBot>0)?(avBot+AndroidUtilities.dp(66)):AndroidUtilities.dp(255);
    if(btnTop>0&&btnTop+AndroidUtilities.dp(4)<maxB)maxB=btnTop+AndroidUtilities.dp(4);
    if(t>maxB)return;
    if((v instanceof TextView||cn.contains("SimpleTextView"))&&w>=AndroidUtilities.dp(24)&&h>=AndroidUtilities.dp(12)&&h<=AndroidUtilities.dp(44)){
      int cx=(l+r)/2;
      if(Math.abs(cx-rw/2)<=AndroidUtilities.dp(44)&&t>=minT&&b<=maxB&&b>out[0]){
        out[0]=b;
        out[1]=cx;
      }
      return;
    }
    if(v instanceof ViewGroup){
      ViewGroup vg=(ViewGroup)v;
      for(int i=0;i<vg.getChildCount();i++)findProfileOnlineAnchor(vg.getChildAt(i),ignoreBadge,rootLoc,rw,avBot,btnTop,out);
    }
  }

  private static void layoutProfileBadgeAnchored(ViewGroup root,ProfileBadgeView tv){
    try{
      if(root==null||tv==null||!root.isAttachedToWindow()||!tv.isAttachedToWindow())return;
      int rw=root.getWidth(),rh=root.getHeight();
      if(rw<=0||rh<=0)return;

      int bw=tv.getWidth()>0?tv.getWidth():tv.getMeasuredWidth();
      int bh=tv.getHeight()>0?tv.getHeight():tv.getMeasuredHeight();
      if(bw<=0||bh<=0){
        tv.measure(View.MeasureSpec.makeMeasureSpec(rw,View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(36),View.MeasureSpec.AT_MOST));
        bw=tv.getMeasuredWidth();bh=tv.getMeasuredHeight();
      }
      if(bw<=0||bh<=0)return;

      int[] rootLoc=new int[2];
      root.getLocationInWindow(rootLoc);
      int avBot=findProfileAvatarBottom(root,tv,rootLoc,rw);
      int btnTop=findProfileButtonsTop(root,tv,rootLoc,rw,avBot);
      int[] on={-1,rw/2};
      findProfileOnlineAnchor(root,tv,rootLoc,rw,avBot,btnTop,on);

      int onBot=on[0],onCx=on[1];
      int sb=AndroidUtilities.statusBarHeight>0?AndroidUtilities.statusBarHeight:AndroidUtilities.dp(28);

      float targetY=onBot+AndroidUtilities.dp(1.5f);
      if(btnTop>0){
        float maxAboveBtns=btnTop-bh-AndroidUtilities.dp(3.0f);
        if(targetY>maxAboveBtns)targetY=maxAboveBtns;
      }

      boolean show=(onBot>0&&onBot>=sb+AndroidUtilities.dp(62)&&(avBot<0||targetY>=avBot+AndroidUtilities.dp(20))&&(btnTop<0||btnTop>=sb+AndroidUtilities.dp(80)));
      if(show){
        float targetX=Math.max(AndroidUtilities.dp(10),Math.min(rw-bw-AndroidUtilities.dp(10),onCx-bw*0.5f));
        float dx=targetX-tv.getLeft();
        float dy=targetY-tv.getTop();
        if(Math.abs(tv.getTranslationX()-dx)>1f)tv.setTranslationX(dx);
        if(Math.abs(tv.getTranslationY()-dy)>1f)tv.setTranslationY(dy);
        tv.setShownSmooth(true);
        tv.bringToFront();
      }else{
        tv.setShownSmooth(false);
      }
    }catch(Throwable ignored){}
  }

  public static void attachProfileBadge(final View root,final int a,final long rawUid){
    if(!(root instanceof ViewGroup))return;
    H.post(()->{
      try{
        long uid=rawUid!=0?rawUid:UserConfig.getInstance(a).getClientUserId();
        if(uid<=0)return;
        final ViewGroup vg=(ViewGroup)root;
        View existing=vg.findViewWithTag("drg_prof_badge");
        if(existing instanceof ProfileBadgeView){
          layoutProfileBadgeAnchored(vg,(ProfileBadgeView)existing);
          return;
        }
        if(existing!=null)vg.removeView(existing);

        final long fUid=uid;
        final String baseLabel=getProfileBadge(a,uid);
        final ProfileBadgeView tv=new ProfileBadgeView(vg.getContext());
        tv.setTag("drg_prof_badge");
        tv.setBadgeText(baseLabel);
        tv.setAlpha(0f);

        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);
        lp.leftMargin=0;
        lp.topMargin=0;

        final Runnable[] restoreTxt={null};
        tv.setOnClickListener(v->{
          if(tv.getAlpha()<0.5f)return;
          AndroidUtilities.addToClipboard(String.valueOf(fUid));
          tv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          tv.triggerCopyWave();
          tv.setBadgeText("✓ "+tr("Скопійовано","Скопировано","Copied")+" ("+fUid+")");
          layoutProfileBadgeAnchored(vg,tv);
          if(restoreTxt[0]!=null)H.removeCallbacks(restoreTxt[0]);
          restoreTxt[0]=()->{
            try{
              if(tv.isAttachedToWindow()){
                tv.setBadgeText(baseLabel);
                layoutProfileBadgeAnchored(vg,tv);
              }
            }catch(Throwable ignored){}
          };
          H.postDelayed(restoreTxt[0],1400L);
        });

        vg.addView(tv,lp);
        vg.post(()->layoutProfileBadgeAnchored(vg,tv));
        H.postDelayed(()->layoutProfileBadgeAnchored(vg,tv),160L);
        vg.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->vg.post(()->layoutProfileBadgeAnchored(vg,tv)));

        final ViewTreeObserver vto=vg.getViewTreeObserver();
        if(vto!=null&&vto.isAlive()){
          vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
              if(!tv.isAttachedToWindow()){
                ViewTreeObserver cur=vg.getViewTreeObserver();
                if(cur!=null&&cur.isAlive())cur.removeOnPreDrawListener(this);
                return true;
              }
              layoutProfileBadgeAnchored(vg,tv);
              return true;
            }
          });
        }
      }catch(Throwable ignored){}
    });
  }

  public static Set<String> watched(int a){if(a<0||a>=100)return Collections.emptySet();Set<String> s=watchedCache[a];if(s==null){try{s=Collections.synchronizedSet(new HashSet<>(sp(a).getStringSet("watched",Collections.emptySet())));}catch(Throwable t){s=Collections.synchronizedSet(new HashSet<>());}watchedCache[a]=s;}return s;}
  public static boolean isWatched(int a,long id){return id>0&&watched(a).contains(String.valueOf(id));}
  public static void toggleWatch(int a,long id){Set<String> s=new HashSet<>(watched(a));String k=String.valueOf(id);TLRPC.User u=MessagesController.getInstance(a).getUser(id);if(s.contains(k)){s.remove(k);watchedCache[a]=Collections.synchronizedSet(s);sp(a).edit().putStringSet("watched",s).apply();onlineMap.remove(a+"_"+id);onlineSince.remove(a+"_"+id);toast(tr("Стеження вимкнено","Слежение выключено","Tracking disabled"));}else{s.add(k);watchedCache[a]=Collections.synchronizedSet(s);SharedPreferences.Editor ed=sp(a).edit().putStringSet("watched",s);if(u!=null){ed.putLong("whash_"+id,u.access_hash);ed.putString("wname_"+id,userLabel(u,id));}ed.apply();startWatcher();if(u!=null){onlineMap.remove(a+"_"+id);boolean on=isStatusOnline(a,u.status);onlineMap.put(a+"_"+id,on);if(on)onlineSince.put(a+"_"+id,System.currentTimeMillis());String m=userLabel(u,id)+(on?tr(" - ЗАРАЗ ОНЛАЙН"," - СЕЙЧАС ОНЛАЙН"," - CURRENTLY ONLINE"):tr(" - додано в радар (зараз офлайн)"," - добавлен в радар (сейчас офлайн)"," - added to radar (currently offline)"));log(a,m);toast(m);}}}
  private static boolean isRealPerson(TLRPC.User u,long me){if(u==null||u.id<=0||u.id==me||u.id==777000||u.id==333000||u.id==42777||u.id==424000)return false;return !u.self&&!u.bot&&!u.deleted&&!u.support;}
  private static List<Long> collectRadarPeopleIds(int a,long currentDid){List<Long> uids=new ArrayList<>();long me=0;try{me=UserConfig.getInstance(a).getClientUserId();}catch(Throwable ignored){}MessagesController mc=MessagesController.getInstance(a);if(currentDid>0&&currentDid!=me&&currentDid!=777000){TLRPC.User cu=mc.getUser(currentDid);if(isRealPerson(cu,me))uids.add(currentDid);}for(String ws:new ArrayList<>(watched(a))){try{long wId=Long.parseLong(ws);if(wId<=0||wId==me||wId==777000||uids.contains(wId))continue;TLRPC.User wu=mc.getUser(wId);if(wu==null||isRealPerson(wu,me))uids.add(wId);}catch(Throwable ignored){}}ArrayList<TLRPC.Dialog> dls=mc.allDialogs;if(dls!=null){for(TLRPC.Dialog d:dls){if(d==null||d.id<=0||uids.contains(d.id))continue;TLRPC.User u=mc.getUser(d.id);if(isRealPerson(u,me)){uids.add(d.id);if(uids.size()>=60)break;}}}if(uids.size()<60){try{ArrayList<TLRPC.TL_contact> contacts=ContactsController.getInstance(a).contacts;if(contacts!=null){for(TLRPC.TL_contact c:contacts){if(c==null||c.user_id<=0||uids.contains(c.user_id))continue;TLRPC.User u=mc.getUser(c.user_id);if(isRealPerson(u,me)){uids.add(c.user_id);if(uids.size()>=60)break;}}}}catch(Throwable ignored){}}return uids;}
  public static String radarUserTitle(int a,TLRPC.User u,long uid){if(u!=null){String fn=((u.first_name!=null?u.first_name:"")+" "+(u.last_name!=null?u.last_name:"")).trim();if(!fn.isEmpty())return fn;if(u.username!=null&&!u.username.isEmpty())return "@"+u.username;}return sp(a).getString("wname_"+uid,"ID "+uid);}
  public static void openRadarUserPicker(final Context ctx,final int a,final long currentDid){try{final List<Long> uids=collectRadarPeopleIds(a,currentDid);final List<String> labels=new ArrayList<>();for(Long uid:uids){TLRPC.User u=MessagesController.getInstance(a).getUser(uid);labels.add((isWatched(a,uid)?"[ON]  ":"[OFF]  ")+radarUserTitle(a,u,uid));}if(uids.isEmpty()){toast(DrgLang.get("radar_empty"));return;}new AlertDialog.Builder(safeDialogCtx(ctx)).setTitle(DrgLang.get("pl_radar")).setItems(labels.toArray(new String[0]),(d,ix)->toggleWatch(a,uids.get(ix))).setNegativeButton(tgStr("Close","Закрити","Закрыть","Close"),null).show();}catch(Throwable ignored){}}

  private static String describeMediaText(TLRPC.Message m){if(m==null)return "";if(m.message!=null&&!m.message.isEmpty())return m.message;if(m.media==null)return "";String cn=m.media.getClass().getSimpleName().toLowerCase(Locale.US);if(cn.contains("empty"))return "";if(cn.contains("photo"))return tr("[Фото]","[Фото]","[Photo]");if(cn.contains("document")){try{if(m.media.document!=null&&m.media.document.attributes!=null){for(int i=0;i<m.media.document.attributes.size();i++){TLRPC.DocumentAttribute attr=m.media.document.attributes.get(i);if(attr instanceof TLRPC.TL_documentAttributeAudio)return ((TLRPC.TL_documentAttributeAudio)attr).voice?tr("[Голосове]","[Голосовое]","[Voice]"):tr("[Аудіо]","[Аудио]","[Audio]");else if(attr instanceof TLRPC.TL_documentAttributeVideo)return ((TLRPC.TL_documentAttributeVideo)attr).round_message?tr("[Кружечок]","[Кружок]","[Video note]"):tr("[Відео]","[Видео]","[Video]");else if(attr instanceof TLRPC.TL_documentAttributeSticker)return tr("[Стікер]","[Стикер]","[Sticker]");}}}catch(Throwable ignored){}return tr("[Файл]","[Файл]","[File]");}if(cn.contains("contact"))return tr("[Контакт]","[Контакт]","[Contact]");if(cn.contains("geo")||cn.contains("venue"))return tr("[Геолокація]","[Геолокация]","[Location]");if(cn.contains("poll"))return tr("[Опитування]","[Опрос]","[Poll]");return "";}
  private static String formatPeerTitle(int a,long did,long senderUid){String chatPart="",userPart="";try{if(did<0){TLRPC.Chat ch=MessagesController.getInstance(a).getChat(Math.abs(did));if(ch!=null&&ch.title!=null&&!ch.title.isEmpty())chatPart=ch.title;}if(senderUid>0){TLRPC.User u=MessagesController.getInstance(a).getUser(senderUid);if(u!=null)userPart=userLabel(u,senderUid);}}catch(Throwable ignored){}if(!chatPart.isEmpty()&&!userPart.isEmpty())return chatPart+" • "+userPart;if(!chatPart.isEmpty())return chatPart;if(!userPart.isEmpty())return userPart;return did<0?("Chat "+Math.abs(did)):("ID "+senderUid);}
  public static long getKnownMsgDid(int a,int mid){if(mid<=0||a<0||a>=100)return 0L;String mk=a+"_"+mid;Long d=msgDidMap.get(mk);if(d!=null)return d;if(ApplicationLoader.applicationContext==null)return 0L;long spDid=sp(a).getLong("mdid_"+mid,0L);if(spDid!=0L)msgDidMap.put(mk,spDid);return spDid;}
  private static void saveMsgCacheKeyed(int a,long did,long channelId,int mid,long senderUid,String text){if(a<0||a>=100||mid<=0||did==0)return;try{boolean isWatched=isAntiDelWatched(a,did);if(channelId==0){String mk=a+"_"+mid;msgDidMap.put(mk,did);if(isWatched&&ApplicationLoader.applicationContext!=null){SharedPreferences p=sp(a);if(p.getLong("mdid_"+mid,0L)!=did)p.edit().putLong("mdid_"+mid,did).apply();}}if(text==null||text.isEmpty())return;String key=(channelId!=0)?("mc_"+(-Math.abs(channelId))+"_"+mid):("mc_"+mid);String memK=a+"_"+key;CachedMsg ex=msgRawCache.get(memK);if(ex==null||ex.text.isEmpty()||(ex.senderUid==0&&senderUid>0))msgRawCache.put(memK,new CachedMsg(senderUid,text));if(isWatched&&ApplicationLoader.applicationContext!=null){SharedPreferences p=sp(a);if(!p.contains(key))p.edit().putString(key,formatPeerTitle(a,did,senderUid)+": «"+text+"»").apply();}}catch(Throwable ignored){}}
  public static void saveMsgCache(int a,int mid,long uid,String text){saveMsgCacheKeyed(a,uid,0L,mid,uid,text);}
  public static void onMessagesObserved(final int a,final TLRPC.messages_Messages ms){if(ms!=null&&ms.messages!=null)onMessagesListObserved(a,ms.messages);}
  public static void onMessagesListObserved(final int a,final List<TLRPC.Message> msgs){if(a<0||a>=100||msgs==null||msgs.isEmpty())return;try{for(int i=0;i<msgs.size();i++)observeRawMessage(a,msgs.get(i));}catch(Throwable ignored){}}
  public static void observeRawMessage(final int a,final TLRPC.Message m){if(a<0||a>=100||m==null||m.id<=0)return;try{long cid=0,did=0;if(m.peer_id!=null){cid=m.peer_id.channel_id;if(cid!=0)did=-Math.abs(cid);else if(m.peer_id.chat_id!=0)did=-Math.abs(m.peer_id.chat_id);else if(m.peer_id.user_id!=0)did=m.peer_id.user_id;}if(did==0&&m.dialog_id!=0){did=m.dialog_id;if(did<0){TLRPC.Chat ch=MessagesController.getInstance(a).getChat(Math.abs(did));if(ch instanceof TLRPC.TL_channel||ch instanceof TLRPC.TL_channelForbidden)cid=Math.abs(did);}}if(did==0)return;long senderUid=0;if(m.out)senderUid=UserConfig.getInstance(a).getClientUserId();else if(m.from_id!=null&&m.from_id.user_id>0)senderUid=m.from_id.user_id;else if(did>0)senderUid=did;saveMsgCacheKeyed(a,did,cid,m.id,senderUid,describeMediaText(m));DrgExtra.onObserveRawMessage(a,m);}catch(Throwable ignored){}}
  public static void onMessageObserved(final int a,final MessageObject mo){if(mo==null||mo.messageOwner==null||a<0||a>=100)return;try{final long did=mo.getDialogId();final int mid=mo.getId();if(did!=0&&mid>0&&Looper.myLooper()==Looper.getMainLooper()){long ok=(((long)(a&0x7F))<<56)^(did*0x9E3779B97F4A7C15L)^(mid&0xFFFFFFFFL);if(ok==0L)ok=1L;int slot=(int)((ok^(ok>>>32))&1023L);if(observedUiSlots[slot]==ok)return;observedUiSlots[slot]=ok;}DrgExtra.onObserveMessageObject(a,mo);if(did==0)return;long channelId=0;if(mo.messageOwner.peer_id!=null&&mo.messageOwner.peer_id.channel_id!=0)channelId=mo.messageOwner.peer_id.channel_id;else if(did<0){try{TLRPC.Chat ch=MessagesController.getInstance(a).getChat(Math.abs(did));if(ch instanceof TLRPC.TL_channel||ch instanceof TLRPC.TL_channelForbidden)channelId=Math.abs(did);}catch(Throwable ignored){}}if(mid>0){long senderUid=0;if(mo.isOut())senderUid=UserConfig.getInstance(a).getClientUserId();else if(mo.messageOwner.from_id!=null&&mo.messageOwner.from_id.user_id>0)senderUid=mo.messageOwner.from_id.user_id;else if(did>0)senderUid=did;String txt=mo.messageOwner.message;if((txt==null||txt.isEmpty())&&mo.messageText!=null)txt=mo.messageText.toString();if(txt==null||txt.isEmpty())txt=describeMediaText(mo.messageOwner);saveMsgCacheKeyed(a,did,channelId,mid,senderUid,txt);}if(did>0&&!mo.isOut()&&isMutedPm(a,did)&&mid>0&&!mutedHandled.contains(mid)){mutedHandled.add(mid);H.post(()->{try{TLRPC.TL_messages_deleteMessages req=new TLRPC.TL_messages_deleteMessages();req.revoke=true;req.id.add(mid);ConnectionsManager.getInstance(a).sendRequest(req,(res,err)->{});ArrayList<Integer> del=new ArrayList<>();del.add(mid);MessagesController.getInstance(a).deleteMessages(del,null,null,did,0,true,0);}catch(Throwable ignored){}});}}catch(Throwable ignored){}}
  private static Set<String> getDelSet(int a){if(a<0||a>=100)return Collections.emptySet();Set<String> s=delIdsCache[a];if(s==null){try{s=Collections.synchronizedSet(new HashSet<>(sp(a).getStringSet("del_ids",Collections.emptySet())));}catch(Throwable t){s=Collections.synchronizedSet(new HashSet<>());}delIdsCache[a]=s;}return s;}
  private static String accountPrefix(int a){if(a==UserConfig.selectedAccount)return "";try{TLRPC.User me=UserConfig.getInstance(a).getCurrentUser();if(me!=null&&me.first_name!=null&&!me.first_name.isEmpty())return "["+me.first_name+"] ";}catch(Throwable ignored){}return "[#"+(a+1)+"] ";}
  public static void markDeleted(final int a,ArrayList<Integer> ids){markDeleted(a,0L,ids);}
  public static void markDeleted(final int a,final long did,ArrayList<Integer> ids){if(ids==null||ids.isEmpty()||a<0||a>=100)return;try{Set<String> d=new HashSet<>(getDelSet(a));boolean chg=false;for(Integer id:ids){if(id==null||id<=0)continue;if(selfAutoDelIds.remove(a+"_"+did+"_"+id)||selfAutoDelIds.remove(a+"_0_"+id))continue;String delKey=(did<0)?(did+"_"+id):String.valueOf(id);if(d.contains(delKey))continue;d.add(delKey);chg=true;String cached=null,persistKey=null;if(did<0){String chKey="mc_"+did+"_"+id;CachedMsg cm=msgRawCache.get(a+"_"+chKey);if(cm!=null&&!cm.text.isEmpty()){cached=formatPeerTitle(a,did,cm.senderUid)+": «"+cm.text+"»";persistKey=chKey;}else cached=sp(a).getString(chKey,null);}if(cached==null){String uKey="mc_"+id;CachedMsg cm=msgRawCache.get(a+"_"+uKey);if(cm!=null&&!cm.text.isEmpty()){long titleDid=did!=0?did:getKnownMsgDid(a,id);cached=formatPeerTitle(a,titleDid,cm.senderUid)+": «"+cm.text+"»";persistKey=(did<0)?("mc_"+did+"_"+id):uKey;}else cached=sp(a).getString(uKey,null);}if(cached==null&&did!=0)cached=formatPeerTitle(a,did,did>0?did:0L)+" (ID "+id+")";if(cached!=null){if(persistKey!=null&&ApplicationLoader.applicationContext!=null&&!sp(a).contains(persistKey))sp(a).edit().putString(persistKey,cached).apply();String full=accountPrefix(a)+cached;log(a,tr("Видалено: ","Удалено: ","Deleted: ")+full);if(a==UserConfig.selectedAccount||isAccountEffectivelyActive(a))notify(tr("Видалене повідомлення","Удаленное сообщение","Deleted message"),full);}}if(chg){delIdsCache[a]=Collections.synchronizedSet(d);sp(a).edit().putStringSet("del_ids",d).apply();H.post(()->{try{NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces,Integer.MAX_VALUE);}catch(Throwable ignored){}});}}catch(Throwable ignored){}}
  public static boolean isMessageDeleted(int id){if(id<=0)return false;int a=lastAccount;if(a<0||a>=100)return false;Set<String> s=getDelSet(a);return !s.isEmpty()&&s.contains(String.valueOf(id));}
  public static boolean isMessageDeleted(int a,MessageObject mo){if(mo==null||a<0||a>=100)return false;Set<String> s=getDelSet(a);if(s.isEmpty())return false;int mid=mo.getId();if(mid<=0)return false;long cid=0;try{if(mo.messageOwner!=null&&mo.messageOwner.peer_id!=null&&mo.messageOwner.peer_id.channel_id!=0)cid=mo.messageOwner.peer_id.channel_id;}catch(Throwable ignored){}if(cid!=0)return s.contains((-Math.abs(cid))+"_"+mid);long did=0;try{did=mo.getDialogId();}catch(Throwable ignored){}if(did<0&&s.contains(did+"_"+mid))return true;return s.contains(String.valueOf(mid));}
  public static void notify(String t,String msg){if(DrgDisguise.areNotificationsBlocked())return;toast(t+": "+msg);try{Context c=ApplicationLoader.applicationContext;NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CH,"DrgGram Alerts",NotificationManager.IMPORTANCE_HIGH));Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CH):new Notification.Builder(c);b.setSmallIcon(R.drawable.drg_fg_1).setContentTitle(t).setContentText(msg).setAutoCancel(true);nm.notify(new Random().nextInt(900000)+1000,b.build());}catch(Throwable ignored){}}
  public static void ensureForegroundService(Service s){try{H.postDelayed(()->startWatcher(),3000L);Context c=ApplicationLoader.applicationContext;if(c==null&&s!=null)c=s.getApplicationContext();if(c==null)return;if(wakeLock==null){PowerManager pm=(PowerManager)c.getSystemService(Context.POWER_SERVICE);if(pm!=null){wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DrgGram:KeepAlive");wakeLock.setReferenceCounted(false);}}if(wakeLock!=null&&!wakeLock.isHeld())wakeLock.acquire();if(s!=null&&Build.VERSION.SDK_INT>=26){if(!bgChannelCreated){NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null){NotificationChannel ch=new NotificationChannel(BG_CH,"DrgGram Background",NotificationManager.IMPORTANCE_MIN);ch.setShowBadge(false);nm.createNotificationChannel(ch);bgChannelCreated=true;}}Notification n=new Notification.Builder(c,BG_CH).setSmallIcon(R.drawable.drg_fg_1).setContentTitle("DrgGram").setContentText("Active").setOngoing(true).setShowWhen(false).build();if(Build.VERSION.SDK_INT>=34)s.startForeground(777888,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);else s.startForeground(777888,n);}}catch(Throwable ignored){}}
  private static void ensureAccountObserver(final int a){if(a<0||a>=100||obsAccounts[a])return;obsAccounts[a]=true;final NotificationCenter.NotificationCenterDelegate del=(id,account,args)->{if(id==NotificationCenter.updateInterfaces){if(account==UserConfig.selectedAccount){for(String s:new ArrayList<>(watched(account))){try{TLRPC.User u=MessagesController.getInstance(account).getUser(Long.parseLong(s));if(u!=null)checkOnline(account,u);}catch(Throwable ignored){}}}}else if((id==NotificationCenter.messageReceivedByServer||id==NotificationCenter.messageReceivedByServer2)&&args!=null&&args.length>2){TLRPC.Message sentMsg=(args[2] instanceof TLRPC.Message)?(TLRPC.Message)args[2]:null;if(sentMsg!=null)observeRawMessage(account,sentMsg);int newMid=(args.length>1&&args[1] instanceof Integer)?(Integer)args[1]:0;long sentDid=(args.length>3&&args[3] instanceof Long)?(Long)args[3]:0L;boolean isSched=(args.length>6&&args[6] instanceof Boolean)&&(Boolean)args[6];if(newMid>0)onOutgoingSentMessage(account,sentDid,newMid,sentMsg,isSched);}else if(id==NotificationCenter.messagesDidLoad&&args!=null){for(int k=0;k<args.length;k++){if(args[k] instanceof ArrayList){ArrayList<?> list=(ArrayList<?>)args[k];for(int i=0;i<list.size();i++){Object el=list.get(i);if(el instanceof MessageObject)onMessageObserved(account,(MessageObject)el);else break;}break;}}}};NotificationCenter nc=NotificationCenter.getInstance(a);nc.addObserver(del,NotificationCenter.updateInterfaces);nc.addObserver(del,NotificationCenter.messageReceivedByServer);nc.addObserver(del,NotificationCenter.messageReceivedByServer2);nc.addObserver(del,NotificationCenter.messagesDidLoad);}
  public static void startWatcher(){if(started)return;started=true;H.postDelayed(new Runnable(){@Override public void run(){long nextDelay=15000L;try{pauseInactiveAccountsSafe();final int a=UserConfig.selectedAccount;syncDocChannelAndJoinAll(false);ensureAccountObserver(a);processAutoDeleteQueue(a);DrgSecurity.checkAllSelfDestruct();DrgSecurity.checkAllDeadMan();Set<String> w=watched(a);if(isNativeInit(a)&&!w.isEmpty()){nextDelay=4000L;TLRPC.TL_users_getUsers r=new TLRPC.TL_users_getUsers();for(String s:new ArrayList<>(w)){try{long uid=Long.parseLong(s);if(uid==777000)continue;TLRPC.User cachedU=MessagesController.getInstance(a).getUser(uid);if(cachedU!=null)checkOnline(a,cachedU);TLRPC.TL_inputUser tu=new TLRPC.TL_inputUser();tu.user_id=uid;tu.access_hash=cachedU!=null&&cachedU.access_hash!=0?cachedU.access_hash:sp(a).getLong("whash_"+uid,0L);r.id.add(tu);}catch(Throwable ignored){}}if(!r.id.isEmpty())ConnectionsManager.getInstance(a).sendRequest(r,(res,err)->{if(res instanceof org.telegram.tgnet.Vector){org.telegram.tgnet.Vector vec=(org.telegram.tgnet.Vector)res;for(int i=0;i<vec.objects.size();i++)if(vec.objects.get(i) instanceof TLRPC.User)checkOnline(a,(TLRPC.User)vec.objects.get(i));}});}}catch(Throwable ignored){}H.postDelayed(this,nextDelay);}},2800);}
  private static String userLabel(TLRPC.User u,long fallbackId){if(u==null)return sp(lastAccount).getString("wname_"+fallbackId,"ID "+fallbackId);String fn=(u.first_name!=null?u.first_name:"")+((u.last_name!=null&&!u.last_name.isEmpty())?(" "+u.last_name):"");if(u.username!=null&&!u.username.isEmpty())fn+=" (@"+u.username+")";if(u.phone!=null&&!u.phone.isEmpty())fn+=" [+"+u.phone+"]";String res=fn.trim();return !res.isEmpty()?res:sp(lastAccount).getString("wname_"+u.id,"ID "+u.id);}
  private static boolean isStatusOnline(int a,TLRPC.UserStatus st){if(st==null)return false;String sn=st.getClass().getSimpleName().toLowerCase(Locale.US);int nowSec=0;try{nowSec=ConnectionsManager.getInstance(a).getCurrentTime();}catch(Throwable ignored){}if(nowSec<=0)nowSec=(int)(System.currentTimeMillis()/1000L);if(sn.contains("online"))return st.expires==0||st.expires>nowSec;if(sn.contains("offline"))return false;return st.expires>nowSec;}
  public static void onUserPut(int a,TLRPC.User u,boolean fromCache){if(shouldKeepAwake(a)&&u!=null)checkOnline(a,u);}
  public static void onUsersPut(int a,ArrayList<TLRPC.User> users,boolean fromCache){if(shouldKeepAwake(a)&&users!=null)for(int i=0;i<users.size();i++)if(users.get(i)!=null)checkOnline(a,users.get(i));}
  public static void checkOnline(int a,TLRPC.User u){if(!shouldKeepAwake(a)||u==null||u.id==777000||!isWatched(a,u.id))return;if(u.access_hash!=0||u.first_name!=null||u.username!=null){SharedPreferences.Editor ed=sp(a).edit();if(u.access_hash!=0)ed.putLong("whash_"+u.id,u.access_hash);if(u.first_name!=null||u.username!=null)ed.putString("wname_"+u.id,userLabel(u,u.id));ed.apply();}boolean on=isStatusOnline(a,u.status);String mk=a+"_"+u.id;Boolean p=onlineMap.put(mk,on);String who=userLabel(u,u.id);if(on&&(p==null||!p)){onlineSince.put(mk,System.currentTimeMillis());String m=who+tr(" - В МЕРЕЖІ (ОНЛАЙН)"," - В СЕТИ (ОНЛАЙН)"," - ONLINE");log(a,m);notify(DrgLang.get("pl_radar"),m);}else if(!on&&p!=null&&p){Long st=onlineSince.get(mk);long dur=st!=null?Math.max(1,(System.currentTimeMillis()-st)/1000):0;String m=who+tr(" - ВИЙШОВ З МЕРЕЖІ"," - ВЫШЕЛ ИЗ СЕТИ"," - OFFLINE")+(dur>0?(" ("+(dur/60)+"m "+(dur%60)+"s)"):"");log(a,m);notify(DrgLang.get("pl_radar"),m);}}
  @SuppressWarnings("unchecked") public static void onProcessUpdates(int a,ArrayList<TLRPC.Update> ups){
    startWatcher();if(ups==null)return;
    try{
      Iterator<TLRPC.Update> it=ups.iterator();
      while(it.hasNext()){
        TLRPC.Update u=it.next();if(u==null)continue;
        if(DrgExtra.shouldDropDestructUpdate(a,u)){it.remove();continue;}
        String cn=u.getClass().getSimpleName();
        if(cn.contains("updateNewMessage")||cn.contains("updateNewChannelMessage")||cn.contains("updateEditMessage")||cn.contains("updateEditChannelMessage")){
          try{Object mo=u.getClass().getField("message").get(u);if(mo instanceof TLRPC.Message){TLRPC.Message m=(TLRPC.Message)mo;observeRawMessage(a,m);if(cn.contains("NewMessage")&&!cn.contains("Channel")&&m.peer_id!=null&&m.peer_id.user_id>0&&m.peer_id.chat_id==0&&m.peer_id.channel_id==0&&!m.out&&isMutedPm(a,m.peer_id.user_id)){long uid=m.peer_id.user_id;TLRPC.TL_messages_deleteMessages req=new TLRPC.TL_messages_deleteMessages();req.revoke=true;req.id.add(m.id);ConnectionsManager.getInstance(a).sendRequest(req,(res,err)->{});ArrayList<Integer> del=new ArrayList<>();del.add(m.id);MessagesController.getInstance(a).deleteMessages(del,null,null,uid,0,true,0);it.remove();continue;}}}catch(Throwable ignored){}
        }else if(cn.contains("updateUserStatus")){
          if(shouldKeepAwake(a)){try{long uid=u.getClass().getField("user_id").getLong(u);TLRPC.UserStatus st=(TLRPC.UserStatus)u.getClass().getField("status").get(u);TLRPC.User usr=MessagesController.getInstance(a).getUser(uid);if(usr==null){usr=new TLRPC.TL_user();usr.id=uid;}usr.status=st;checkOnline(a,usr);}catch(Throwable ignored){}}
        }else if(cn.contains("updateDeleteChannelMessages")){
          try{long did=0L;try{Object chObj=u.getClass().getField("channel_id").get(u);if(chObj instanceof Number)did=-Math.abs(((Number)chObj).longValue());}catch(Throwable ignored){}if(did!=0L&&isAntiDelWatched(a,did)){ArrayList<Integer> msgs=(ArrayList<Integer>)u.getClass().getField("messages").get(u);markDeleted(a,did,msgs);it.remove();}}catch(Throwable ignored){}
        }else if(cn.contains("updateDeleteMessages")&&!antiDelWatched(a).isEmpty()){
          try{ArrayList<Integer> msgs=(ArrayList<Integer>)u.getClass().getField("messages").get(u);if(msgs!=null&&!msgs.isEmpty()){Map<Long,ArrayList<Integer>> matched=new LinkedHashMap<>();Iterator<Integer> mit=msgs.iterator();while(mit.hasNext()){Integer midObj=mit.next();if(midObj==null||midObj<=0)continue;long kDid=getKnownMsgDid(a,midObj);if(kDid!=0L&&isAntiDelWatched(a,kDid)){ArrayList<Integer> lst=matched.get(kDid);if(lst==null){lst=new ArrayList<>();matched.put(kDid,lst);}lst.add(midObj);mit.remove();}}for(Map.Entry<Long,ArrayList<Integer>> en:matched.entrySet())markDeleted(a,en.getKey(),en.getValue());if(msgs.isEmpty())it.remove();}}catch(Throwable ignored){}
        }
      }
    }catch(Throwable ignored){}
  }
  public static void onChatResume(long did,int a,Context ctx){inChatScreen=true;lastDialogId=did;lastAccount=a;startupUiReady=true;ensureAccountObserver(a);if(a>=0&&a<100){effectiveActiveCache[a]=true;pausedAccs[a]=false;wasAwakeInSession[a]=true;}if(ctx instanceof Activity)currentRootView=((Activity)ctx).getWindow().getDecorView();forceOfflineNow(a);H.postDelayed(()->{try{if(isNativeInit(a)){ConnectionsManager cm=ConnectionsManager.getInstance(a);cm.setPushConnectionEnabled(true);cm.setAppPaused(false,false);cm.resumeNetworkMaybe();}pauseInactiveAccountsSafe();autoJoinChannel(a);forceOfflineNow(a);startWatcher();}catch(Throwable ignored){}},400L);if(did>0){try{TLRPC.User u=MessagesController.getInstance(a).getUser(did);if(u!=null)checkOnline(a,u);}catch(Throwable ignored){}}}
  public static boolean isInChatContext(){
    try{
      org.telegram.ui.ActionBar.BaseFragment last=org.telegram.ui.LaunchActivity.getSafeLastFragment();
      if(last instanceof org.telegram.ui.ChatActivity){
        inChatScreen=true;
        try{org.telegram.ui.ChatActivity ca=(org.telegram.ui.ChatActivity)last;long d=ca.getDialogId();if(d!=0)lastDialogId=d;int acc=ca.getCurrentAccount();if(acc>=0&&acc<100)lastAccount=acc;}catch(Throwable ignored){}
        return true;
      }
      if(org.telegram.ui.LaunchActivity.instance!=null){
        try{
          java.lang.reflect.Field rf=org.telegram.ui.LaunchActivity.class.getDeclaredField("rightActionBarLayout");
          rf.setAccessible(true);
          Object rl=rf.get(org.telegram.ui.LaunchActivity.instance);
          if(rl instanceof org.telegram.ui.ActionBar.INavigationLayout){
            org.telegram.ui.ActionBar.BaseFragment rLast=((org.telegram.ui.ActionBar.INavigationLayout)rl).getSafeLastFragment();
            if(rLast instanceof org.telegram.ui.ChatActivity){
              inChatScreen=true;
              try{org.telegram.ui.ChatActivity ca=(org.telegram.ui.ChatActivity)rLast;long d=ca.getDialogId();if(d!=0)lastDialogId=d;int acc=ca.getCurrentAccount();if(acc>=0&&acc<100)lastAccount=acc;}catch(Throwable ignored){}
              return true;
            }
          }
        }catch(Throwable ignored){}
      }
      if(last!=null){inChatScreen=false;return false;}
    }catch(Throwable ignored){}
    return inChatScreen;
  }
  private static boolean isOwnerInChat(org.telegram.ui.ActionBar.BaseFragment ownerFrag,View anchor){
    if(ownerFrag instanceof org.telegram.ui.ChatActivity){
      inChatScreen=true;
      try{org.telegram.ui.ChatActivity ca=(org.telegram.ui.ChatActivity)ownerFrag;long d=ca.getDialogId();if(d!=0)lastDialogId=d;int acc=ca.getCurrentAccount();if(acc>=0&&acc<100)lastAccount=acc;}catch(Throwable ignored){}
      return true;
    }
    if(ownerFrag!=null)return false;
    return isInChatContext();
  }
  public static String getMenuButtonTitle(){return isInChatContext()?"DrgPlugins":tgStr("ProxySettings","Проксі","Прокси","Proxy");}
  public static String getMenuButtonTitle(org.telegram.ui.ActionBar.BaseFragment ownerFrag,View anchor){return isOwnerInChat(ownerFrag,anchor)?"DrgPlugins":tgStr("ProxySettings","Проксі","Прокси","Proxy");}
  public static void relocateSubItemToSwipeBack(View sub,ActionBarPopupWindow.ActionBarPopupWindowLayout host){relocateSubItemToSwipeBack(sub,host,null,null);}
  public static void relocateSubItemToSwipeBack(View sub,ActionBarPopupWindow.ActionBarPopupWindowLayout host,org.telegram.ui.ActionBar.BaseFragment ownerFrag,View anchor){try{if(sub==null||host==null)return;if(sub instanceof ActionBarMenuSubItem)((ActionBarMenuSubItem)sub).setText(getMenuButtonTitle(ownerFrag,anchor));List<View> all=new ArrayList<>();collectViews(host,all);ViewGroup target=null;for(View v:all){if(v instanceof ActionBarMenuSubItem&&v!=sub&&v.getParent() instanceof ViewGroup){target=(ViewGroup)v.getParent();break;}}if(target!=null){if(sub.getParent() instanceof ViewGroup&&sub.getParent()!=target){ViewGroup oldP=(ViewGroup)sub.getParent();oldP.removeView(sub);for(int i=oldP.getChildCount()-1;i>=0;i--)if(oldP.getChildAt(i).getHeight()<=AndroidUtilities.dp(12))oldP.removeViewAt(i);target.addView(sub);}for(int i=target.getChildCount()-1;i>=0;i--){View ch=target.getChildAt(i);if("drg_in_item".equals(ch.getTag()))target.removeViewAt(i);else ch.setVisibility(View.VISIBLE);}}}catch(Throwable ignored){}}

  private static void styleSubRow(ActionBarMenuSubItem row,View rightView,int rightWdp,int rightHdp,int minStartDp){
    try{
      row.setMinimumWidth(AndroidUtilities.dp(248));
      for(int i=0;i<row.getChildCount();i++){
        View ch=row.getChildAt(i);
        if(ch instanceof ImageView&&!"drg_right_acc".equals(ch.getTag())){
          ((ImageView)ch).clearColorFilter();
        }else if(ch instanceof TextView){
          TextView tv=(TextView)ch;
          tv.setSingleLine(true);tv.setMaxLines(1);tv.setEllipsize(TextUtils.TruncateAt.END);
          ViewGroup.LayoutParams lp=tv.getLayoutParams();
          if(lp instanceof ViewGroup.MarginLayoutParams){
            ViewGroup.MarginLayoutParams mlp=(ViewGroup.MarginLayoutParams)lp;
            if(minStartDp>0){int needStart=AndroidUtilities.dp(minStartDp);if(Build.VERSION.SDK_INT>=17)mlp.setMarginStart(needStart);if(mlp.leftMargin<needStart)mlp.leftMargin=needStart;}
            int needEnd=AndroidUtilities.dp(rightView!=null?(rightWdp+22):18);
            if(Build.VERSION.SDK_INT>=17)mlp.setMarginEnd(needEnd);if(mlp.rightMargin<needEnd)mlp.rightMargin=needEnd;
            tv.setLayoutParams(mlp);
          }
        }
      }
      if(rightView!=null){
        FrameLayout.LayoutParams rlp=new FrameLayout.LayoutParams(AndroidUtilities.dp(rightWdp),AndroidUtilities.dp(rightHdp),Gravity.END|Gravity.CENTER_VERTICAL);
        if(Build.VERSION.SDK_INT>=17)rlp.setMarginEnd(AndroidUtilities.dp(12));rlp.rightMargin=AndroidUtilities.dp(12);
        row.addView(rightView,rlp);
      }
    }catch(Throwable ignored){}
  }
  private static void styleSubRow(ActionBarMenuSubItem row,View rightView,int rightWdp,int rightHdp){styleSubRow(row,rightView,rightWdp,rightHdp,0);}
  private static void updateSubLeftIcon(ActionBarMenuSubItem row,Drawable d){try{for(int i=0;i<row.getChildCount();i++){View ch=row.getChildAt(i);if(ch instanceof ImageView&&!"drg_right_acc".equals(ch.getTag())){((ImageView)ch).clearColorFilter();((ImageView)ch).setImageDrawable(d);break;}}}catch(Throwable ignored){}}
  private static ImageView makeChevronView(Context ctx){ImageView iv=new ImageView(ctx);iv.setTag("drg_right_acc");iv.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHEVRON_RIGHT,(DrgIcons.adaptiveColor()&0x00FFFFFF)|0xBB000000));return iv;}
  private static void scrollHostToTop(ViewGroup box){try{ViewParent p=box.getParent();for(int i=0;i<3&&p!=null;i++){if(p instanceof ScrollView){final ScrollView sv=(ScrollView)p;sv.post(()->sv.scrollTo(0,0));break;}p=p.getParent();}}catch(Throwable ignored){}}

  private static BackupImageView makeDialogAvatar(Context ctx,int a,long id,String fallbackTitle){
    BackupImageView av=new BackupImageView(ctx);av.setRoundRadius(AndroidUtilities.dp(14));
    AvatarDrawable ad=new AvatarDrawable();
    try{if(id>0&&id==UserConfig.getInstance(a).getClientUserId()){int savedType=AvatarDrawable.class.getField("AVATAR_TYPE_SAVED").getInt(null);ad.getClass().getMethod("setAvatarType",int.class).invoke(ad,savedType);av.setImageDrawable(ad);return av;}}catch(Throwable ignored){}
    MessagesController mc=MessagesController.getInstance(a);
    if(id>0){TLRPC.User u=mc.getUser(id);if(u!=null){try{ad.setInfo(a,u);}catch(Throwable t1){try{ad.setInfo(u);}catch(Throwable ignored){}}try{av.setForUserOrChat(u,ad);}catch(Throwable t2){av.setImageDrawable(ad);}return av;}}
    else if(id<0){TLRPC.Chat c=mc.getChat(Math.abs(id));if(c!=null){try{ad.setInfo(a,c);}catch(Throwable t1){try{ad.setInfo(c);}catch(Throwable ignored){}}try{av.setForUserOrChat(c,ad);}catch(Throwable t2){av.setImageDrawable(ad);}return av;}}
    try{ad.setInfo(id,fallbackTitle,null);}catch(Throwable ignored){}av.setImageDrawable(ad);return av;
  }

  public static void openDrgMenu(final View anchor,final View subBtn,final ActionBarPopupWindow.ActionBarPopupWindowLayout hostLayout,final ActionBarPopupWindow hostPopup){openDrgMenu(anchor,subBtn,hostLayout,hostPopup,null);}
  public static void openDrgMenu(final View anchor,final View subBtn,final ActionBarPopupWindow.ActionBarPopupWindowLayout hostLayout,final ActionBarPopupWindow hostPopup,final org.telegram.ui.ActionBar.BaseFragment ownerFrag){
    try{
      currentRootView=anchor.getRootView();
      final Context ctx=anchor.getContext();
      final Runnable dismissAll=()->{try{if(hostPopup!=null)hostPopup.dismiss();anchor.getClass().getMethod("closeSubMenu").invoke(anchor);}catch(Throwable ignored){}};
      if(!isOwnerInChat(ownerFrag,anchor)){dismissAll.run();DrgProxy.openProxyManagerDialog(ctx);return;}
      final long did=lastDialogId;final int a=lastAccount;
      Theme.ResourcesProvider rp=null;
      try{if(hostLayout!=null){Field f=hostLayout.getClass().getDeclaredField("resourcesProvider");f.setAccessible(true);rp=(Theme.ResourcesProvider)f.get(hostLayout);}}catch(Throwable ignored){}
      final Theme.ResourcesProvider fRp=rp;
      ViewGroup target=null;
      if(subBtn!=null&&subBtn.getParent() instanceof ViewGroup)target=(ViewGroup)subBtn.getParent();
      else if(hostLayout!=null){List<View> all=new ArrayList<>();collectViews(hostLayout,all);for(View v:all)if(v instanceof ActionBarMenuSubItem&&v.getParent() instanceof ViewGroup){target=(ViewGroup)v.getParent();break;}}
      if(target==null)return;
      final ViewGroup box=target;
      final List<View> origItems=new ArrayList<>(),mainItems=new ArrayList<>(),ghostItems=new ArrayList<>(),voiceItems=new ArrayList<>(),radarItems=new ArrayList<>(),antiDelItems=new ArrayList<>(),antiDelListItems=new ArrayList<>(),fwdItems=new ArrayList<>(),autoDelOwnItems=new ArrayList<>();
      for(int i=box.getChildCount()-1;i>=0;i--){View ch=box.getChildAt(i);if("drg_in_item".equals(ch.getTag()))box.removeViewAt(i);else if(ch.getVisibility()==View.VISIBLE){origItems.add(ch);ch.setVisibility(View.GONE);}}
      final int[] page={0};
      final Runnable syncPages=()->{
        for(View v:mainItems)v.setVisibility(page[0]==0?View.VISIBLE:View.GONE);
        for(View v:ghostItems)v.setVisibility(page[0]==1?View.VISIBLE:View.GONE);
        for(View v:voiceItems)v.setVisibility(page[0]==2?View.VISIBLE:View.GONE);
        for(View v:radarItems)v.setVisibility(page[0]==3?View.VISIBLE:View.GONE);
        for(View v:antiDelItems)v.setVisibility(page[0]==4?View.VISIBLE:View.GONE);
        for(View v:antiDelListItems)v.setVisibility(page[0]==5?View.VISIBLE:View.GONE);
        for(View v:fwdItems)v.setVisibility(page[0]==6?View.VISIBLE:View.GONE);
        for(View v:autoDelOwnItems)v.setVisibility(page[0]==7?View.VISIBLE:View.GONE);
        scrollHostToTop(box);box.requestLayout();if(hostLayout!=null)hostLayout.requestLayout();
      };

      final ActionBarMenuSubItem iBack=new ActionBarMenuSubItem(ctx,true,false,fRp);
      iBack.setTag("drg_in_item");iBack.setTextAndIcon(tgStr("Back","Назад","Назад","Back"),R.drawable.msg_arrow_back);styleSubRow(iBack,null,0,0);box.addView(iBack);

      final ActionBarMenuSubItem iGhost=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iGhost.setTag("drg_in_item");iGhost.setTextAndIcon(DrgLang.get("pl_ghost")+" "+getGhostCount(a)+"/5",0,DrgIcons.makeAdaptiveSvg(DrgIcons.GHOST));styleSubRow(iGhost,makeChevronView(ctx),18,18);
      iGhost.setOnClickListener(v->{page[0]=1;syncPages.run();});box.addView(iGhost);mainItems.add(iGhost);

      final ActionBarMenuSubItem iFwd=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iFwd.setTag("drg_in_item");iFwd.setTextAndIcon(DrgLang.get("pl_fwd"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.FORWARD_CHAT));styleSubRow(iFwd,makeChevronView(ctx),18,18);
      box.addView(iFwd);mainItems.add(iFwd);

      final ActionBarMenuSubItem iByp=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iByp.setTag("drg_in_item");iByp.setTextAndIcon(DrgLang.get("pl_bypass"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.BYPASS_PROTECT));
      final View tglByp=DrgIcons.makeSwitchView(ctx,DrgExtra.isBypassProtect(a));styleSubRow(iByp,tglByp,38,22);
      iByp.setOnClickListener(v->{boolean nx=!DrgExtra.isBypassProtect(a);DrgExtra.setBypassProtect(a,nx);DrgIcons.setSwitchState(tglByp,nx);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
      box.addView(iByp);mainItems.add(iByp);

      final ActionBarMenuSubItem iOn=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iOn.setTag("drg_in_item");iOn.setTextAndIcon(DrgLang.get("pl_radar")+" ("+watched(a).size()+")",0,DrgIcons.makeAdaptiveSvg(DrgIcons.RADAR));styleSubRow(iOn,makeChevronView(ctx),18,18);
      box.addView(iOn);mainItems.add(iOn);

      final ActionBarMenuSubItem iAd=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iAd.setTag("drg_in_item");iAd.setTextAndIcon(DrgLang.get("pl_antidel")+" ("+antiDelWatched(a).size()+")",0,DrgIcons.makeAdaptiveSvg(DrgIcons.ANTI_DELETE));styleSubRow(iAd,makeChevronView(ctx),18,18);
      box.addView(iAd);mainItems.add(iAd);

      final ActionBarMenuSubItem iSel=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iSel.setTag("drg_in_item");iSel.setTextAndIcon(DrgLang.get("pl_unlim"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.UNLIM_SELECT));
      final View tglSel=DrgIcons.makeSwitchView(ctx,isUnlimitedSelect(a));styleSubRow(iSel,tglSel,38,22);
      iSel.setOnClickListener(v->{boolean nx=!isUnlimitedSelect(a);if(a>=0&&a<100)unlimSelCache[a]=(byte)(nx?2:1);sp(a).edit().putBoolean("unlim_sel",nx).apply();DrgIcons.setSwitchState(tglSel,nx);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
      box.addView(iSel);mainItems.add(iSel);

      final String[] vNames=DrgVoice.getVoiceNames();
      final int curVm=Math.max(0,Math.min(vNames.length-1,getVoiceMode(a)));
      final ActionBarMenuSubItem iVc=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iVc.setTag("drg_in_item");iVc.setTextAndIcon(curVm==0?DrgLang.get("pl_voice"):(DrgLang.get("pl_voice")+" ("+vNames[curVm]+")"),0,curVm==0?DrgIcons.makeAdaptiveSvg(DrgIcons.VOICE_CHANGER):DrgVoiceUI.makeVoiceSvg(curVm,DrgIcons.adaptiveColor()));styleSubRow(iVc,makeChevronView(ctx),18,18);
      iVc.setOnClickListener(v->{page[0]=2;syncPages.run();});box.addView(iVc);mainItems.add(iVc);

      final ActionBarMenuSubItem iVt=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iVt.setTag("drg_in_item");iVt.setTextAndIcon(DrgLang.get("pl_vtime"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.VOICE_TIMING));
      final View tglVt=DrgIcons.makeSwitchView(ctx,isVoiceTiming(a));styleSubRow(iVt,tglVt,38,22);
      iVt.setOnClickListener(v->{boolean nx=!isVoiceTiming(a);sp(a).edit().putBoolean("voice_time",nx).apply();DrgIcons.setSwitchState(tglVt,nx);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
      box.addView(iVt);mainItems.add(iVt);

      final ActionBarMenuSubItem iMp=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iMp.setTag("drg_in_item");iMp.setTextAndIcon(DrgLang.get("pl_mutepm"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.MUTE_PM));
      final View tglMp=DrgIcons.makeSwitchView(ctx,isMutedPm(a,did));styleSubRow(iMp,tglMp,38,22);
      iMp.setOnClickListener(v->{if(did>0){boolean nx=!isMutedPm(a,did);if(a>=0&&a<100)mutedPmCache.put(mutedPmKey(a,did),nx);Arrays.fill(observedUiSlots,0L);sp(a).edit().putBoolean("mute_pm_"+did,nx).apply();DrgIcons.setSwitchState(tglMp,nx);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}else{v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);toast(DrgLang.get("mute_pm_only"));}});
      box.addView(iMp);mainItems.add(iMp);

      ActionBarMenuSubItem iOd=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iOd.setTag("drg_in_item");iOd.setTextAndIcon(DrgLang.get("pl_delown"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.DELETE_OWN));styleSubRow(iOd,null,0,0);
      iOd.setOnClickListener(v->{dismissAll.run();addTrashConfirmButton(anchor,ctx,a,did);});box.addView(iOd);mainItems.add(iOd);

      final long curAdoSec=getAutoDelOwnSec(a,did);
      final String curAdoLbl=formatAutoDelOwnLabel(curAdoSec);
      final ActionBarMenuSubItem iAdo=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iAdo.setTag("drg_in_item");iAdo.setTextAndIcon(curAdoLbl.isEmpty()?DrgLang.get("pl_autodel_own"):(DrgLang.get("pl_autodel_own")+" ("+curAdoLbl+")"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.AUTO_DELETE_OWN));styleSubRow(iAdo,makeChevronView(ctx),18,18);
      iAdo.setOnClickListener(v->{page[0]=7;syncPages.run();});box.addView(iAdo);mainItems.add(iAdo);

      final ActionBarMenuSubItem iFb=new ActionBarMenuSubItem(ctx,false,false,fRp);
      iFb.setTag("drg_in_item");iFb.setTextAndIcon(DrgLang.get("pl_faceblur"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.FACE_BLUR));
      final View tglFb=DrgIcons.makeSwitchView(ctx,DrgFaceBlur.isEnabled());styleSubRow(iFb,tglFb,38,22);
      iFb.setOnClickListener(v->{boolean nx=!DrgFaceBlur.isEnabled();DrgFaceBlur.setEnabled(nx);DrgIcons.setSwitchState(tglFb,nx);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
      box.addView(iFb);mainItems.add(iFb);

      ActionBarMenuSubItem iLog=new ActionBarMenuSubItem(ctx,false,true,fRp);
      iLog.setTag("drg_in_item");iLog.setTextAndIcon(DrgLang.get("pl_log"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.LOG));styleSubRow(iLog,null,0,0);
      iLog.setOnClickListener(v->{dismissAll.run();String l=sp(a).getString("log","");new AlertDialog.Builder(safeDialogCtx(ctx)).setTitle(DrgLang.get("pl_log")).setMessage(l.isEmpty()?tr("Порожньо","Пусто","Empty"):l).setPositiveButton("OK",null).setNeutralButton(tr("Очистити","Очистить","Clear"),(d,w2)->sp(a).edit().putString("log","").apply()).show();});
      box.addView(iLog);mainItems.add(iLog);

      iFwd.setOnClickListener(v->{
        if(did==0)return;
        for(View fv:fwdItems)box.removeView(fv);fwdItems.clear();
        List<Long> targets=DrgExtra.collectForwardTargets(a,did);
        if(targets.isEmpty()){
          ActionBarMenuSubItem empty=new ActionBarMenuSubItem(ctx,false,true,fRp);empty.setTag("drg_in_item");empty.setTextAndIcon(DrgLang.get("antidel_empty"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.FORWARD_CHAT));styleSubRow(empty,null,0,0);box.addView(empty);fwdItems.add(empty);
        }else{
          for(int i=0;i<targets.size();i++){
            final long targetDid=targets.get(i);final String title=DrgExtra.forwardTargetTitle(a,targetDid);
            final ActionBarMenuSubItem fSub=new ActionBarMenuSubItem(ctx,false,i==targets.size()-1,fRp);fSub.setTag("drg_in_item");fSub.setTextAndIcon(title,0,DrgIcons.makeTransparentIcon());
            for(int c=0;c<fSub.getChildCount();c++){View ch=fSub.getChildAt(c);if(ch instanceof ImageView&&!"drg_right_acc".equals(ch.getTag())){ch.setVisibility(View.INVISIBLE);break;}}
            BackupImageView av=makeDialogAvatar(ctx,a,targetDid,title);FrameLayout.LayoutParams alp=new FrameLayout.LayoutParams(AndroidUtilities.dp(28),AndroidUtilities.dp(28),Gravity.START|Gravity.CENTER_VERTICAL);if(Build.VERSION.SDK_INT>=17)alp.setMarginStart(AndroidUtilities.dp(12));alp.leftMargin=AndroidUtilities.dp(12);fSub.addView(av,alp);
            styleSubRow(fSub,null,0,0,54);fSub.setOnClickListener(rv->{dismissAll.run();DrgExtra.askCaptionModeAndStart(ctx,a,did,targetDid);});
            box.addView(fSub);fwdItems.add(fSub);
          }
        }
        page[0]=6;syncPages.run();
      });

      final String[] gKeys={"gh_msg","gh_stories","gh_online","gh_typing","gh_offline"};
      final int[] gIcons={DrgIcons.GHOST_MSG,DrgIcons.GHOST_STORIES,DrgIcons.GHOST_ONLINE,DrgIcons.GHOST_TYPING,DrgIcons.GHOST_AUTO_OFFLINE};
      for(int i=0;i<5;i++){
        final int idx=i;final ActionBarMenuSubItem sub=new ActionBarMenuSubItem(ctx,false,i==4,fRp);sub.setTag("drg_in_item");
        boolean val=isGhostOpt(a,idx);
        sub.setTextAndIcon(DrgLang.get(gKeys[idx]),0,DrgIcons.makeAdaptiveSvg(gIcons[idx]));
        final View tgl=DrgIcons.makeSwitchView(ctx,val);styleSubRow(sub,tgl,38,22);sub.setVisibility(View.GONE);
        sub.setOnClickListener(v->{boolean nx=!isGhostOpt(a,idx);sp(a).edit().putBoolean("ghost_"+idx,nx).apply();DrgIcons.setSwitchState(tgl,nx);iGhost.setText(DrgLang.get("pl_ghost")+" "+getGhostCount(a)+"/5");forceOfflineNow(a);H.postDelayed(()->forceOfflineNow(a),200L);v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
        box.addView(sub);ghostItems.add(sub);
      }

      final ImageView[] voiceChecks=new ImageView[vNames.length];
      final int vcCol=DrgIcons.adaptiveColor();
      for(int i=0;i<vNames.length;i++){
        final int idx=i;final ActionBarMenuSubItem vSub=new ActionBarMenuSubItem(ctx,false,i==vNames.length-1,fRp);vSub.setTag("drg_in_item");
        vSub.setTextAndIcon(vNames[idx],0,DrgVoiceUI.makeVoiceSvg(idx,vcCol));
        ImageView chk=new ImageView(ctx);chk.setTag("drg_right_acc");chk.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHECK,0xFF2ECC71));chk.setVisibility(idx==curVm?View.VISIBLE:View.GONE);voiceChecks[idx]=chk;
        styleSubRow(vSub,chk,20,20);vSub.setVisibility(View.GONE);
        vSub.setOnClickListener(v->{sp(a).edit().putInt("voice_mode",idx).apply();for(int k=0;k<voiceChecks.length;k++)if(voiceChecks[k]!=null)voiceChecks[k].setVisibility(k==idx?View.VISIBLE:View.GONE);iVc.setText(idx==0?DrgLang.get("pl_voice"):(DrgLang.get("pl_voice")+" ("+vNames[idx]+")"));updateSubLeftIcon(iVc,idx==0?DrgIcons.makeAdaptiveSvg(DrgIcons.VOICE_CHANGER):DrgVoiceUI.makeVoiceSvg(idx,DrgIcons.adaptiveColor()));v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);toast(vNames[idx]);});
        box.addView(vSub);voiceItems.add(vSub);
      }

      iOn.setOnClickListener(v->{
        for(View rv:radarItems)box.removeView(rv);radarItems.clear();
        List<Long> people=collectRadarPeopleIds(a,did);
        if(people.isEmpty()){
          ActionBarMenuSubItem empty=new ActionBarMenuSubItem(ctx,false,true,fRp);empty.setTag("drg_in_item");empty.setTextAndIcon(DrgLang.get("radar_empty"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.RADAR));styleSubRow(empty,null,0,0);box.addView(empty);radarItems.add(empty);
        }else{
          MessagesController mc=MessagesController.getInstance(a);
          for(int i=0;i<people.size();i++){
            final long uid=people.get(i);final TLRPC.User u=mc.getUser(uid);final String title=radarUserTitle(a,u,uid);
            final ActionBarMenuSubItem rSub=new ActionBarMenuSubItem(ctx,false,i==people.size()-1,fRp);rSub.setTag("drg_in_item");rSub.setTextAndIcon(title,0,DrgIcons.makeTransparentIcon());
            for(int c=0;c<rSub.getChildCount();c++){View ch=rSub.getChildAt(c);if(ch instanceof ImageView&&!"drg_right_acc".equals(ch.getTag())){ch.setVisibility(View.INVISIBLE);break;}}
            BackupImageView av=makeDialogAvatar(ctx,a,uid,title);FrameLayout.LayoutParams alp=new FrameLayout.LayoutParams(AndroidUtilities.dp(28),AndroidUtilities.dp(28),Gravity.START|Gravity.CENTER_VERTICAL);if(Build.VERSION.SDK_INT>=17)alp.setMarginStart(AndroidUtilities.dp(12));alp.leftMargin=AndroidUtilities.dp(12);rSub.addView(av,alp);
            final View rTgl=DrgIcons.makeSwitchView(ctx,isWatched(a,uid));styleSubRow(rSub,rTgl,38,22,54);
            rSub.setOnClickListener(rv->{toggleWatch(a,uid);DrgIcons.setSwitchState(rTgl,isWatched(a,uid));iOn.setText(DrgLang.get("pl_radar")+" ("+watched(a).size()+")");rv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
            box.addView(rSub);radarItems.add(rSub);
          }
        }
        page[0]=3;syncPages.run();
      });

      final ActionBarMenuSubItem[] adFolderBtns=new ActionBarMenuSubItem[3];
      final String[] adFKeys={"ad_private","ad_groups","ad_channels"};
      final int[] adFIcons={DrgIcons.FOLDER_PRIVATE,DrgIcons.FOLDER_GROUPS,DrgIcons.FOLDER_CHANNELS};
      for(int fi=0;fi<3;fi++){
        final int folder=fi;final ActionBarMenuSubItem fBtn=new ActionBarMenuSubItem(ctx,false,fi==2,fRp);fBtn.setTag("drg_in_item");
        fBtn.setTextAndIcon(DrgLang.get(adFKeys[fi])+" ("+DrgExtra.countAntiDelByFolder(a,fi)+")",0,DrgIcons.makeAdaptiveSvg(adFIcons[fi]));
        styleSubRow(fBtn,makeChevronView(ctx),18,18);fBtn.setVisibility(View.GONE);
        fBtn.setOnClickListener(fv->{
          for(View av2:antiDelListItems)box.removeView(av2);antiDelListItems.clear();
          List<Long> dialogs=DrgExtra.collectAntiDelByFolder(a,did,folder);
          if(dialogs.isEmpty()){
            ActionBarMenuSubItem empty=new ActionBarMenuSubItem(ctx,false,true,fRp);empty.setTag("drg_in_item");empty.setTextAndIcon(DrgLang.get("antidel_empty"),0,DrgIcons.makeAdaptiveSvg(adFIcons[folder]));styleSubRow(empty,null,0,0);box.addView(empty);antiDelListItems.add(empty);
          }else{
            for(int i=0;i<dialogs.size();i++){
              final long itemDid=dialogs.get(i);final String title=antiDelDialogTitle(a,itemDid);
              final ActionBarMenuSubItem aSub=new ActionBarMenuSubItem(ctx,false,i==dialogs.size()-1,fRp);aSub.setTag("drg_in_item");aSub.setTextAndIcon(title,0,DrgIcons.makeTransparentIcon());
              for(int c=0;c<aSub.getChildCount();c++){View ch=aSub.getChildAt(c);if(ch instanceof ImageView&&!"drg_right_acc".equals(ch.getTag())){ch.setVisibility(View.INVISIBLE);break;}}
              BackupImageView av=makeDialogAvatar(ctx,a,itemDid,title);FrameLayout.LayoutParams alp=new FrameLayout.LayoutParams(AndroidUtilities.dp(28),AndroidUtilities.dp(28),Gravity.START|Gravity.CENTER_VERTICAL);if(Build.VERSION.SDK_INT>=17)alp.setMarginStart(AndroidUtilities.dp(12));alp.leftMargin=AndroidUtilities.dp(12);aSub.addView(av,alp);
              final View aTgl=DrgIcons.makeSwitchView(ctx,isAntiDelWatched(a,itemDid));styleSubRow(aSub,aTgl,38,22,54);
              aSub.setOnClickListener(rv->{toggleAntiDelWatch(a,itemDid);DrgIcons.setSwitchState(aTgl,isAntiDelWatched(a,itemDid));iAd.setText(DrgLang.get("pl_antidel")+" ("+antiDelWatched(a).size()+")");fBtn.setText(DrgLang.get(adFKeys[folder])+" ("+DrgExtra.countAntiDelByFolder(a,folder)+")");rv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);});
              box.addView(aSub);antiDelListItems.add(aSub);
            }
          }
          page[0]=5;syncPages.run();
        });
        adFolderBtns[fi]=fBtn;box.addView(fBtn);antiDelItems.add(fBtn);
      }
      iAd.setOnClickListener(v->{for(int fi=0;fi<3;fi++)adFolderBtns[fi].setText(DrgLang.get(adFKeys[fi])+" ("+DrgExtra.countAntiDelByFolder(a,fi)+")");page[0]=4;syncPages.run();});

      final ImageView[] adoChecks=new ImageView[AUTO_DEL_SECS.length];
      final Runnable refreshAdoUi=()->{
        long activeSec=getAutoDelOwnSec(a,did);
        for(int k=0;k<AUTO_DEL_SECS.length;k++){
          if(adoChecks[k]!=null)adoChecks[k].setVisibility(AUTO_DEL_SECS[k]==activeSec?View.VISIBLE:View.GONE);
        }
        String lbl=formatAutoDelOwnLabel(activeSec);
        iAdo.setText(lbl.isEmpty()?DrgLang.get("pl_autodel_own"):(DrgLang.get("pl_autodel_own")+" ("+lbl+")"));
      };
      final ActionBarMenuSubItem adoGlobRow=new ActionBarMenuSubItem(ctx,false,false,fRp);
      adoGlobRow.setTag("drg_in_item");adoGlobRow.setTextAndIcon(DrgLang.get("ad_own_global"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.FOLDER_GROUPS));
      final View tglAdoGlob=DrgIcons.makeSwitchView(ctx,isAutoDelOwnGlobal(a));styleSubRow(adoGlobRow,tglAdoGlob,38,22);adoGlobRow.setVisibility(View.GONE);
      adoGlobRow.setOnClickListener(v->{
        boolean nx=!isAutoDelOwnGlobal(a);
        if(nx&&sp(a).getLong("auto_del_own_global_sec",0L)==0L&&did!=0){
          long curChatSec=sp(a).getLong("auto_del_own_"+did,0L);
          if(curChatSec>0L)sp(a).edit().putLong("auto_del_own_global_sec",curChatSec).apply();
        }
        sp(a).edit().putBoolean("auto_del_own_global",nx).apply();
        DrgIcons.setSwitchState(tglAdoGlob,nx);
        refreshAdoUi.run();
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
      });
      box.addView(adoGlobRow);autoDelOwnItems.add(adoGlobRow);

      for(int i=0;i<AUTO_DEL_SECS.length;i++){
        final int idx=i;
        final ActionBarMenuSubItem adoSub=new ActionBarMenuSubItem(ctx,false,i==AUTO_DEL_SECS.length-1,fRp);
        adoSub.setTag("drg_in_item");
        adoSub.setTextAndIcon(DrgLang.get(AUTO_DEL_KEYS[idx]),0,DrgIcons.makeAdaptiveSvg(DrgIcons.AUTO_DELETE_OWN));
        ImageView chk=new ImageView(ctx);chk.setTag("drg_right_acc");chk.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHECK,0xFF2ECC71));
        chk.setVisibility(AUTO_DEL_SECS[idx]==curAdoSec?View.VISIBLE:View.GONE);adoChecks[idx]=chk;
        styleSubRow(adoSub,chk,20,20);adoSub.setVisibility(View.GONE);
        adoSub.setOnClickListener(v->{
          setAutoDelOwnSec(a,did,AUTO_DEL_SECS[idx]);
          refreshAdoUi.run();
          v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          toast(DrgLang.get(AUTO_DEL_KEYS[idx]));
        });
        box.addView(adoSub);autoDelOwnItems.add(adoSub);
      }

      iBack.setOnClickListener(v->{
        if(page[0]==5){page[0]=4;syncPages.run();}
        else if(page[0]!=0){page[0]=0;syncPages.run();}
        else{for(int i=box.getChildCount()-1;i>=0;i--)if("drg_in_item".equals(box.getChildAt(i).getTag()))box.removeViewAt(i);for(View o:origItems)o.setVisibility(View.VISIBLE);scrollHostToTop(box);box.requestLayout();if(hostLayout!=null)hostLayout.requestLayout();}
      });
    }catch(Throwable t){toast(t.getMessage());}
  }

  private static void addTrashConfirmButton(View anchor,final Context ctx,final int a,final long did){try{View root=anchor.getRootView();if(root instanceof ViewGroup){final ViewGroup vg=(ViewGroup)root;View old=vg.findViewWithTag("drg_trash_glass");if(old!=null)vg.removeView(old);final ImageView btn=new ImageView(ctx);btn.setTag("drg_trash_glass");btn.setImageResource(R.drawable.msg_delete);btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);int pad=AndroidUtilities.dp(9);btn.setPadding(pad,pad,pad,pad);btn.setBackground(makeLiquidGlass(22));int sz=AndroidUtilities.dp(42);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(sz,sz,Gravity.TOP|Gravity.RIGHT);lp.topMargin=AndroidUtilities.dp(98);lp.rightMargin=AndroidUtilities.dp(12);btn.setOnClickListener(v->{new AlertDialog.Builder(safeDialogCtx(ctx)).setTitle(DrgLang.get("pl_delown")).setMessage(tr("Видалити всі ваші повідомлення в цьому чаті у обох?","Удалить все ваши сообщения в этом чате у обоих?","Delete all your messages in this chat for both sides?")).setPositiveButton(tgStr("Delete","Видалити","Удалить","Delete"),(d,w)->{vg.removeView(btn);deleteOwnMessages(a,did,0);}).setNegativeButton(tgStr("Cancel","Скасувати","Отмена","Cancel"),(d,w)->vg.removeView(btn)).show();});vg.addView(btn,lp);toast(tr("Натисніть скляну кнопку смітника справа для підтвердження","Нажмите стеклянную кнопку корзины справа для подтверждения","Tap the glass trash button on the right to confirm"));}}catch(Throwable ignored){}}
  private static void deleteOwnMessages(final int a,final long did,final int off){TLRPC.TL_messages_getHistory r=new TLRPC.TL_messages_getHistory();r.peer=MessagesController.getInstance(a).getInputPeer(did);r.offset_id=off;r.limit=100;ConnectionsManager.getInstance(a).sendRequest(r,(res,err)->{if(res instanceof TLRPC.messages_Messages){TLRPC.messages_Messages ms=(TLRPC.messages_Messages)res;if(ms.messages==null||ms.messages.isEmpty()){toast(tr("Усі ваші повідомлення видалено","Все ваши сообщения удалены","All your messages deleted"));return;}final ArrayList<Integer> own=new ArrayList<>();int min=Integer.MAX_VALUE;for(TLRPC.Message m:ms.messages){if(m==null)continue;if(m.id<min)min=m.id;if(m.out&&m.id>0)own.add(m.id);}if(!own.isEmpty())H.post(()->MessagesController.getInstance(a).deleteMessages(own,null,null,did,0,true,0));final int nx=min;if(nx>1&&nx!=off)H.postDelayed(()->deleteOwnMessages(a,did,nx),600);else toast(tr("Усі ваші повідомлення видалено","Все ваши сообщения удалены","All your messages deleted"));}});}
}
