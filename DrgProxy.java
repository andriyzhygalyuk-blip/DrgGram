package org.telegram.messenger;
import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.ProxyListActivity;
import java.io.*;
import java.lang.reflect.*;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.*;
import java.util.regex.*;

public class DrgProxy {
  private static final Map<String,String> countryCache=Collections.synchronizedMap(new HashMap<>());
  private static final Set<View> attachedRoots=Collections.newSetFromMap(new WeakHashMap<>());
  private static final Map<Object,Runnable> recheckMap=Collections.synchronizedMap(new WeakHashMap<>());

  public static void regRecheck(Object frag,Runnable r){
    if(frag!=null&&r!=null)recheckMap.put(frag,r);
  }

  public static Drawable makeSvg(final int type,final int color){
    if(type==0)return DrgIcons.makeSvg(DrgIcons.SHIELD,color);
    return new Drawable(){
      private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
      {p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(AndroidUtilities.dp(1.8f));p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
      @Override public void draw(Canvas c){
        Rect b=getBounds();float cx=b.exactCenterX(),cy=b.exactCenterY(),r=Math.min(b.width(),b.height())*0.38f;
        Path path=new Path();
        if(type==1){// Refresh SVG
          RectF rf=new RectF(cx-r*0.85f,cy-r*0.85f,cx+r*0.85f,cy+r*0.85f);
          c.drawArc(rf,30,290,false,p);
          path.moveTo(cx+r*0.35f,cy-r*0.95f);path.lineTo(cx+r*0.85f,cy-r*0.45f);path.lineTo(cx+r*0.25f,cy-r*0.35f);c.drawPath(path,p);
        }else if(type==2){// Trash SVG
          c.drawLine(cx-r*0.8f,cy-r*0.5f,cx+r*0.8f,cy-r*0.5f,p);
          c.drawLine(cx-r*0.3f,cy-r*0.8f,cx+r*0.3f,cy-r*0.8f,p);
          RectF rf=new RectF(cx-r*0.6f,cy-r*0.5f,cx+r*0.6f,cy+r*0.85f);c.drawRoundRect(rf,AndroidUtilities.dp(2),AndroidUtilities.dp(2),p);
        }
      }
      @Override public void setAlpha(int a){p.setAlpha(a);}
      @Override public void setColorFilter(ColorFilter cf){p.setColorFilter(cf);}
      @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
      @Override public int getIntrinsicWidth(){return AndroidUtilities.dp(22);}
      @Override public int getIntrinsicHeight(){return AndroidUtilities.dp(22);}
    };
  }

  private static void clearSubItemIconFilter(ActionBarMenuSubItem item){
    if(item==null)return;
    try{
      for(int i=0;i<item.getChildCount();i++){
        View ch=item.getChildAt(i);
        if(ch instanceof ImageView){
          ((ImageView)ch).clearColorFilter();
        }
      }
    }catch(Throwable ignored){}
  }

  private static int blendColor(int c1,int c2,float ratio){
    float inv=1f-ratio;
    int a=Math.round(Color.alpha(c1)*inv+Color.alpha(c2)*ratio);
    int r=Math.round(Color.red(c1)*inv+Color.red(c2)*ratio);
    int g=Math.round(Color.green(c1)*inv+Color.green(c2)*ratio);
    int b=Math.round(Color.blue(c1)*inv+Color.blue(c2)*ratio);
    return Color.argb(a,r,g,b);
  }

  private static boolean isDarkSurface(int c){
    if(Theme.isCurrentThemeDark())return true;
    float lum=(0.299f*Color.red(c)+0.587f*Color.green(c)+0.114f*Color.blue(c))/255f;
    return lum<0.5f;
  }

  private static int adaptiveShieldColor(){
    return DrgIcons.adaptiveColor();
  }

  private static int getRealStatusBarHeight(View v){
    int h=AndroidUtilities.statusBarHeight;
    if(h<=0&&v!=null){
      try{
        int rid=v.getResources().getIdentifier("status_bar_height","dimen","android");
        if(rid>0)h=v.getResources().getDimensionPixelSize(rid);
      }catch(Throwable ignored){}
    }
    if(h<=0)h=AndroidUtilities.dp(28);
    return h;
  }

  private static FrameLayout findOverlayFrame(View root){
    if(root==null)return null;
    if(root instanceof FrameLayout&&!(root instanceof ScrollView)&&!(root instanceof HorizontalScrollView)){
      return (FrameLayout)root;
    }
    ViewParent p=root.getParent();
    if(p instanceof FrameLayout&&!(p instanceof ScrollView)&&!(p instanceof HorizontalScrollView)){
      return (FrameLayout)p;
    }
    if(root instanceof ViewGroup){
      ViewGroup vg=(ViewGroup)root;
      for(int i=0;i<vg.getChildCount();i++){
        View ch=vg.getChildAt(i);
        if(ch instanceof FrameLayout&&!(ch instanceof ScrollView)&&!(ch instanceof HorizontalScrollView)){
          return (FrameLayout)ch;
        }
      }
    }
    return null;
  }

  private static View findTopCornerRef(ViewGroup searchRoot,FrameLayout host,View ignore,boolean rightSide){
    if(searchRoot==null||host==null||host.getWidth()<=0)return null;
    int hw=host.getWidth();
    int maxY=AndroidUtilities.dp(150);
    int maxSz=AndroidUtilities.dp(72);
    int minSz=AndroidUtilities.dp(16);
    List<View> all=new ArrayList<>();
    collect(searchRoot,all);
    int[] hostLoc=new int[2],vLoc=new int[2];
    host.getLocationInWindow(hostLoc);
    View best=null;
    int bestEdge=Integer.MAX_VALUE;
    for(View v:all){
      if(v==null||v==host||v==ignore||v.getVisibility()!=View.VISIBLE)continue;
      if(!(v instanceof ImageView))continue;
      int vw=v.getWidth(),vh=v.getHeight();
      if(vw<minSz||vh<minSz||vw>maxSz||vh>maxSz)continue;
      v.getLocationInWindow(vLoc);
      int relX=vLoc[0]-hostLoc[0];
      int relY=vLoc[1]-hostLoc[1];
      if(relY<AndroidUtilities.dp(4)||relY>maxY)continue;
      if(rightSide){
        if(relX<hw/2)continue;
        int edge=hw-(relX+vw);
        if(edge>=0&&edge<bestEdge){bestEdge=edge;best=v;}
      }else{
        if(relX>hw/2)continue;
        if(relX>=0&&relX<bestEdge){bestEdge=relX;best=v;}
      }
    }
    return best;
  }

  private static void alignShieldToRef(FrameLayout host,View btn,View ref,boolean btnOnRight,int sz){
    try{
      if(host==null||btn==null||ref==null||ref.getWidth()<=0||ref.getHeight()<=0||host.getWidth()<=0)return;
      if(!(btn.getLayoutParams() instanceof FrameLayout.LayoutParams))return;
      int[] hLoc=new int[2],rLoc=new int[2];
      host.getLocationInWindow(hLoc);
      ref.getLocationInWindow(rLoc);
      int refRelY=rLoc[1]-hLoc[1];
      int refRelX=rLoc[0]-hLoc[0];
      int refCenterY=refRelY+ref.getHeight()/2;
      int newTop=Math.max(AndroidUtilities.dp(4),refCenterY-sz/2);
      int refDistFromEdge=btnOnRight?(refRelX+ref.getWidth()/2):(host.getWidth()-(refRelX+ref.getWidth()/2));
      int newSide=Math.max(AndroidUtilities.dp(4),refDistFromEdge-sz/2);

      FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)btn.getLayoutParams();
      boolean changed=false;
      if(Math.abs(lp.topMargin-newTop)>1){lp.topMargin=newTop;changed=true;}
      if(btnOnRight){
        if(Math.abs(lp.rightMargin-newSide)>1){lp.rightMargin=newSide;changed=true;}
      }else{
        if(Math.abs(lp.leftMargin-newSide)>1){lp.leftMargin=newSide;changed=true;}
      }
      if(changed){
        btn.setLayoutParams(lp);
      }
    }catch(Throwable ignored){}
  }

  // ===== TDATA BLUE PILL BUTTON (Screen-size-independent positioning on Intro & Login) =====

  private static boolean isLoginOnPhoneStep(BaseFragment bf){
    if(bf==null)return true;
    try{
      Field f=findField(bf.getClass(),"currentViewNum");
      if(f!=null){
        int cur=f.getInt(bf);
        if(cur!=0)return false;
      }
    }catch(Throwable ignored){}
    return true;
  }

  private static LinearLayout makeTdataBluePillButton(Context ctx){
    LinearLayout btn=new LinearLayout(ctx);
    btn.setOrientation(LinearLayout.HORIZONTAL);
    btn.setGravity(Gravity.CENTER_VERTICAL);
    btn.setClickable(true);
    btn.setFocusable(true);
    btn.setPadding(AndroidUtilities.dp(11),AndroidUtilities.dp(7),AndroidUtilities.dp(13),AndroidUtilities.dp(7));
    btn.setMinimumHeight(AndroidUtilities.dp(40));

    int blue=Theme.getColor(Theme.key_chats_actionBackground);
    if(blue==0||Color.alpha(blue)<180)blue=0xFF2FA4E7;
    GradientDrawable gd=new GradientDrawable();
    gd.setColor(blue);
    gd.setCornerRadius(AndroidUtilities.dp(20));
    if(Build.VERSION.SDK_INT>=21){
      btn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),gd,gd));
      btn.setElevation(AndroidUtilities.dp(6));
    }else{
      btn.setBackground(gd);
    }

    ImageView iv=new ImageView(ctx);
    iv.setImageDrawable(DrgIcons.makeSvg(DrgIcons.TDATA_IMPORT,Color.WHITE));
    LinearLayout.LayoutParams ilp=new LinearLayout.LayoutParams(AndroidUtilities.dp(18),AndroidUtilities.dp(18));
    ilp.setMarginEnd(AndroidUtilities.dp(6));
    btn.addView(iv,ilp);

    TextView tv=new TextView(ctx);
    tv.setTag("drg_td_lbl");
    tv.setText(DrgLang.get("td_login"));
    tv.setTextColor(Color.WHITE);
    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP,13.5f);
    tv.setSingleLine(true);
    tv.setEllipsize(TextUtils.TruncateAt.END);
    tv.setTypeface(DrgStyle.fontMedium());
    btn.addView(tv,new LinearLayout.LayoutParams(-2,-2));

    btn.setOnClickListener(v->DrgTdata.openImportDialog(v.getContext()));
    return btn;
  }

  private static boolean isDescendant(ViewGroup parent,View target){
    if(parent==null||target==null)return false;
    ViewParent p=target.getParent();
    while(p!=null){
      if(p==parent)return true;
      p=p.getParent();
    }
    return false;
  }

  private static boolean isValidFabCandidate(View v,FrameLayout host,View ignoreBtn){
    if(v==null||v==host||v==ignoreBtn||!v.isAttachedToWindow())return false;
    if(v.getVisibility()!=View.VISIBLE||!v.isShown()||v.getAlpha()<0.5f||v.getScaleX()<0.5f)return false;
    if("drg_login_proxy_btn".equals(v.getTag())||"drg_login_tdata_btn".equals(v.getTag()))return false;
    if(v.getWidth()<=0||v.getHeight()<=0)return false;
    return isDescendant(host,v);
  }

  private static View findLoginBlueFab(BaseFragment bf,FrameLayout host,View ignoreBtn){
    if(host==null||host.getWidth()<=0||host.getHeight()<=0)return null;
    // 1. Exact LoginActivity.floatingButton field inside this fragment's host
    if(bf!=null){
      try{
        Field ff=findField(bf.getClass(),"floatingButton");
        if(ff!=null){
          Object obj=ff.get(bf);
          if(obj instanceof View){
            View fv=(View)obj;
            if(isValidFabCandidate(fv,host,ignoreBtn))return fv;
          }
        }
      }catch(Throwable ignored){}
    }
    int hw=host.getWidth(),hh=host.getHeight();
    List<View> all=new ArrayList<>();
    collect(host,all);
    // 2. Exact FragmentFloatingButton class strictly inside host (never parent/other Fold pane)
    for(View v:all){
      if(!isValidFabCandidate(v,host,ignoreBtn))continue;
      if(v.getClass().getName().endsWith("FragmentFloatingButton")){
        return v;
      }
    }
    // 3. Conservative fallback strictly inside host in lower-right area
    int minSz=AndroidUtilities.dp(44),maxSz=AndroidUtilities.dp(76);
    int[] hLoc=new int[2],vLoc=new int[2];
    host.getLocationInWindow(hLoc);
    View best=null;
    int bestRightEdge=Integer.MAX_VALUE;
    for(View v:all){
      if(!isValidFabCandidate(v,host,ignoreBtn))continue;
      int vw=v.getWidth(),vh=v.getHeight();
      if(vw<minSz||vh<minSz||vw>maxSz||vh>maxSz)continue;
      if(Math.abs(vw-vh)>AndroidUtilities.dp(10))continue;
      if(!v.isClickable()&&!(v instanceof FrameLayout))continue;
      v.getLocationInWindow(vLoc);
      int relX=vLoc[0]-hLoc[0];
      int relY=vLoc[1]-hLoc[1];
      if(relX<hw*0.65f)continue;
      if(relY<hh*0.42f||relY>hh*0.96f)continue;
      int rightEdge=hw-(relX+vw);
      if(rightEdge>=0&&rightEdge<bestRightEdge){
        bestRightEdge=rightEdge;
        best=v;
      }
    }
    return best;
  }

  private static boolean alignTdataNextToFab(FrameLayout host,View btn,View fab){
    try{
      if(host==null||btn==null||fab==null||!fab.isAttachedToWindow())return false;
      int hw=host.getWidth(),hh=host.getHeight();
      int fw=fab.getWidth(),fh=fab.getHeight();
      if(hw<=0||hh<=0||fw<=0||fh<=0)return false;
      // Compute exact coordinates in host space (includes translationX/Y from VerticalPositionAutoAnimator!)
      float fabRelX=0f,fabRelY=0f;
      View cur=fab;
      while(cur!=null&&cur!=host){
        fabRelX+=cur.getLeft()+cur.getTranslationX();
        fabRelY+=cur.getTop()+cur.getTranslationY();
        ViewParent p=cur.getParent();
        if(!(p instanceof View)){
          return false;
        }
        cur=(View)p;
      }
      if(cur!=host)return false;
      // Reject unlaid-out / top-area positions so the button never jumps to the top on Fold
      if(fabRelX<hw*0.45f||fabRelY<hh*0.28f||fabRelY>hh-AndroidUtilities.dp(8))return false;

      int btnW=btn.getWidth();
      int btnH=btn.getHeight();
      if(btnW<=0||btnH<=0){
        btn.measure(View.MeasureSpec.makeMeasureSpec(hw,View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(hh,View.MeasureSpec.AT_MOST));
        btnW=btn.getMeasuredWidth();
        btnH=btn.getMeasuredHeight();
      }
      if(btnH<=0)btnH=AndroidUtilities.dp(40);
      // FragmentFloatingButton has ~6dp transparent shadow padding inside its bounds on the left
      float gap=AndroidUtilities.dp(4);
      float targetX=Math.max(AndroidUtilities.dp(8),fabRelX-gap-btnW);
      float targetY=fabRelY+(fh-btnH)*0.5f;

      if(Math.abs(btn.getTranslationX()-targetX)>0.5f){
        btn.setTranslationX(targetX);
      }
      if(Math.abs(btn.getTranslationY()-targetY)>0.5f){
        btn.setTranslationY(targetY);
      }
      if(host.indexOfChild(btn)!=host.getChildCount()-1){
        btn.bringToFront();
      }
      return true;
    }catch(Throwable ignored){
      return false;
    }
  }

  private static void syncLoginTdataState(BaseFragment bf,FrameLayout host,View btn){
    try{
      if(host==null||btn==null)return;
      if(!isLoginOnPhoneStep(bf)){
        if(btn.getVisibility()!=View.GONE)btn.setVisibility(View.GONE);
        return;
      }
      View fab=findLoginBlueFab(bf,host,btn);
      if(fab==null){
        if(btn.getVisibility()!=View.GONE)btn.setVisibility(View.GONE);
        return;
      }
      boolean positioned=alignTdataNextToFab(host,btn,fab);
      if(!positioned){
        if(btn.getVisibility()!=View.GONE)btn.setVisibility(View.GONE);
        return;
      }
      if(btn.getVisibility()!=View.VISIBLE){
        btn.setVisibility(View.VISIBLE);
      }
    }catch(Throwable ignored){}
  }

  private static void alignIntroTdataButton(FrameLayout host,View btn){
    try{
      if(host==null||btn==null||host.getHeight()<=0)return;
      if(!(btn.getLayoutParams() instanceof FrameLayout.LayoutParams))return;
      int hh=host.getHeight();
      int btnH=btn.getHeight()>0?btn.getHeight():AndroidUtilities.dp(48);
      List<View> all=new ArrayList<>();
      collect(host,all);
      int[] hLoc=new int[2],vLoc=new int[2];
      host.getLocationInWindow(hLoc);
      int minAnchorY=Integer.MAX_VALUE;
      for(View v:all){
        if(v==null||v==host||v==btn||v.getVisibility()!=View.VISIBLE)continue;
        if(!(v instanceof TextView))continue;
        if("drg_td_lbl".equals(v.getTag()))continue;
        if(v.getHeight()<AndroidUtilities.dp(16))continue;
        v.getLocationInWindow(vLoc);
        int relY=vLoc[1]-hLoc[1];
        if(relY>hh*0.62f&&relY<hh*0.95f&&relY<minAnchorY){
          minAnchorY=relY;
        }
      }
      int targetTop;
      if(minAnchorY<Integer.MAX_VALUE){
        targetTop=Math.max((int)(hh*0.58f),minAnchorY-btnH-AndroidUtilities.dp(20));
      }else{
        targetTop=(int)(hh*0.66f);
      }
      FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)btn.getLayoutParams();
      if(lp.gravity!=(Gravity.TOP|Gravity.CENTER_HORIZONTAL)||Math.abs(lp.topMargin-targetTop)>2){
        lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin=0;
        lp.topMargin=targetTop;
        btn.setLayoutParams(lp);
      }
      btn.bringToFront();
    }catch(Throwable ignored){}
  }

  private static void attachIntroTdataButton(final FrameLayout host){
    try{
      if(host==null)return;
      View existing=host.findViewWithTag("drg_intro_tdata_btn");
      if(existing!=null){
        View lbl=existing.findViewWithTag("drg_td_lbl");
        if(lbl instanceof TextView){
          String txt=DrgLang.get("td_login");
          if(!txt.equals(((TextView)lbl).getText().toString()))((TextView)lbl).setText(txt);
        }
        alignIntroTdataButton(host,existing);
        existing.setVisibility(View.VISIBLE);
        existing.bringToFront();
        return;
      }
      final LinearLayout btn=makeTdataBluePillButton(host.getContext());
      btn.setTag("drg_intro_tdata_btn");
      FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
      lp.topMargin=host.getHeight()>0?(int)(host.getHeight()*0.66f):AndroidUtilities.dp(460);
      host.addView(btn,lp);
      btn.bringToFront();
      host.post(()->alignIntroTdataButton(host,btn));
      host.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->host.post(()->alignIntroTdataButton(host,btn)));
    }catch(Throwable ignored){}
  }

  private static void ensureLoginTdataPreDraw(final BaseFragment bf,final FrameLayout host,final View btn){
    if(host==null||btn==null)return;
    if(Boolean.TRUE.equals(btn.getTag(0x7F000012)))return;
    btn.setTag(0x7F000012,Boolean.TRUE);
    final ViewTreeObserver.OnPreDrawListener pdl=new ViewTreeObserver.OnPreDrawListener(){
      @Override public boolean onPreDraw(){
        if(!btn.isAttachedToWindow()||!host.isAttachedToWindow()){
          return true;
        }
        syncLoginTdataState(bf,host,btn);
        return true;
      }
    };
    host.getViewTreeObserver().addOnPreDrawListener(pdl);
    btn.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
      @Override public void onViewAttachedToWindow(View v){
        syncLoginTdataState(bf,host,btn);
      }
      @Override public void onViewDetachedFromWindow(View v){
        try{
          host.getViewTreeObserver().removeOnPreDrawListener(pdl);
        }catch(Throwable ignored){}
        btn.setTag(0x7F000012,null);
        btn.removeOnAttachStateChangeListener(this);
      }
    });
  }

  private static void placeLoginTdataButton(final BaseFragment bf,final FrameLayout host){
    try{
      if(host==null)return;
      View existing=host.findViewWithTag("drg_login_tdata_btn");
      if(existing!=null){
        View lbl=existing.findViewWithTag("drg_td_lbl");
        if(lbl instanceof TextView)((TextView)lbl).setText(DrgLang.get("td_login"));
        ensureLoginTdataPreDraw(bf,host,existing);
        syncLoginTdataState(bf,host,existing);
        return;
      }
      final LinearLayout btn=makeTdataBluePillButton(host.getContext());
      btn.setTag("drg_login_tdata_btn");
      btn.setVisibility(View.GONE);
      FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);
      lp.topMargin=0;
      lp.leftMargin=0;
      host.addView(btn,lp);

      final Runnable syncRun=()->syncLoginTdataState(bf,host,btn);
      host.post(syncRun);
      host.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->syncRun.run());
      ensureLoginTdataPreDraw(bf,host,btn);
    }catch(Throwable ignored){}
  }

  // ===== PRE-LOGIN PROXY BUTTONS (IntroActivity top-left & LoginActivity top-right) =====

  public static void attachIntroProxyButton(final View root){
    try{
      final FrameLayout host=findOverlayFrame(root);
      if(host==null)return;
      attachIntroTdataButton(host);
      final int icCol=adaptiveShieldColor();
      final int sz=AndroidUtilities.dp(44);
      View existing=host.findViewWithTag("drg_intro_proxy_btn");
      if(existing instanceof ImageView){
        Object prevCol=existing.getTag(0x7F000011);
        if(!(prevCol instanceof Integer)||((Integer)prevCol)!=icCol){
          ((ImageView)existing).setImageDrawable(DrgIcons.makeSvg(DrgIcons.SHIELD,icCol));
          existing.setTag(0x7F000011,icCol);
        }
        ViewGroup sr=(host.getParent() instanceof ViewGroup)?(ViewGroup)host.getParent():host;
        View moon=findTopCornerRef(sr,host,existing,true);
        if(moon!=null)alignShieldToRef(host,existing,moon,false,sz);
        existing.setVisibility(View.VISIBLE);
        existing.bringToFront();
        return;
      }
      final ImageView btn=new ImageView(host.getContext());
      btn.setTag("drg_intro_proxy_btn");
      btn.setTag(0x7F000011,icCol);
      btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
      int pad=AndroidUtilities.dp(10);
      btn.setPadding(pad,pad,pad,pad);
      btn.setImageDrawable(DrgIcons.makeSvg(DrgIcons.SHIELD,icCol));
      btn.setContentDescription(tgStr("ProxySettings","Проксі","Прокси","Proxy"));
      try{btn.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector),1));}catch(Throwable ignored){}
      if(Build.VERSION.SDK_INT>=21)btn.setElevation(AndroidUtilities.dp(8));
      btn.setOnClickListener(v->openPreLoginProxyDialog(v.getContext(),null));

      int sbH=getRealStatusBarHeight(host);
      int topM=Math.max(AndroidUtilities.dp(12),sbH-host.getPaddingTop()+AndroidUtilities.dp(10));
      FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(sz,sz,Gravity.TOP|Gravity.LEFT);
      lp.topMargin=topM;
      lp.leftMargin=AndroidUtilities.dp(10);
      host.addView(btn,lp);
      btn.bringToFront();
      host.post(()->{
        ViewGroup sr=(host.getParent() instanceof ViewGroup)?(ViewGroup)host.getParent():host;
        View moon=findTopCornerRef(sr,host,btn,true);
        if(moon!=null)alignShieldToRef(host,btn,moon,false,sz);
      });
    }catch(Throwable ignored){}
  }

  private static void placeLoginShield(final BaseFragment bf,final View root){
    try{
      View vRoot=(root!=null)?root:(bf!=null?bf.getFragmentView():null);
      final FrameLayout host=findOverlayFrame(vRoot);
      final int icCol=adaptiveShieldColor();
      final int sz=AndroidUtilities.dp(44);
      if(host!=null){
        placeLoginTdataButton(bf,host);
        ViewGroup sr=(host.getParent() instanceof ViewGroup)?(ViewGroup)host.getParent():host;
        View ex=host.findViewWithTag("drg_login_proxy_btn");
        if(ex instanceof ImageView){
          Object prevCol=ex.getTag(0x7F000011);
          if(!(prevCol instanceof Integer)||((Integer)prevCol)!=icCol){
            ((ImageView)ex).setImageDrawable(DrgIcons.makeSvg(DrgIcons.SHIELD,icCol));
            ex.setTag(0x7F000011,icCol);
          }
          View backRef=findTopCornerRef(sr,host,ex,false);
          if(backRef!=null)alignShieldToRef(host,ex,backRef,true,sz);
          ex.setVisibility(View.VISIBLE);
          ex.bringToFront();
          return;
        }
        final ImageView btn=new ImageView(host.getContext());
        btn.setTag("drg_login_proxy_btn");
        btn.setTag(0x7F000011,icCol);
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad=AndroidUtilities.dp(10);
        btn.setPadding(pad,pad,pad,pad);
        btn.setImageDrawable(DrgIcons.makeSvg(DrgIcons.SHIELD,icCol));
        btn.setContentDescription(tgStr("ProxySettings","Проксі","Прокси","Proxy"));
        try{btn.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector),1));}catch(Throwable ignored){}
        if(Build.VERSION.SDK_INT>=21)btn.setElevation(AndroidUtilities.dp(8));
        btn.setOnClickListener(v->openPreLoginProxyDialog(v.getContext(),bf));

        int sbH=getRealStatusBarHeight(host);
        int topM=Math.max(AndroidUtilities.dp(10),sbH-host.getPaddingTop()+AndroidUtilities.dp(10));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(sz,sz,Gravity.TOP|Gravity.RIGHT);
        lp.topMargin=topM;
        lp.rightMargin=AndroidUtilities.dp(10);
        host.addView(btn,lp);
        btn.bringToFront();
        host.post(()->{
          ViewGroup sr2=(host.getParent() instanceof ViewGroup)?(ViewGroup)host.getParent():host;
          View backRef=findTopCornerRef(sr2,host,btn,false);
          if(backRef!=null)alignShieldToRef(host,btn,backRef,true,sz);
        });
        return;
      }
      if(bf!=null){
        ActionBar ab=bf.getActionBar();
        if(ab!=null&&ab.getParent()!=null&&ab.getVisibility()==View.VISIBLE){
          ActionBarMenu menu=ab.createMenu();
          if(menu!=null){
            View ex=menu.findViewWithTag("drg_login_proxy_btn");
            if(ex instanceof ActionBarMenuItem){
              tintMenuItem((ActionBarMenuItem)ex,icCol);
              ex.setVisibility(View.VISIBLE);
              return;
            }
            ActionBarMenuItem item=menu.addItem(991099,DrgIcons.makeSvg(DrgIcons.SHIELD,Color.WHITE));
            if(item!=null){
              item.setTag("drg_login_proxy_btn");
              tintMenuItem(item,icCol);
              item.setContentDescription(tgStr("ProxySettings","Проксі","Прокси","Proxy"));
              item.setOnClickListener(v->openPreLoginProxyDialog(v.getContext(),bf));
            }
          }
        }
      }
    }catch(Throwable ignored){}
  }

  public static void attachLoginProxyButton(final Object frag,final View root){
    if(!(frag instanceof BaseFragment))return;
    final BaseFragment bf=(BaseFragment)frag;
    placeLoginShield(bf,root);
    DrgPluginManager.H.postDelayed(()->placeLoginShield(bf,bf.getFragmentView()!=null?bf.getFragmentView():root),180L);
    DrgPluginManager.H.postDelayed(()->placeLoginShield(bf,bf.getFragmentView()!=null?bf.getFragmentView():root),450L);
  }

  public static void openPreLoginProxyDialog(final Context ctx,final BaseFragment bf){
    if(bf!=null){
      try{
        final ProxyListActivity pla=new ProxyListActivity();
        bf.presentFragment(pla);
        DrgPluginManager.H.postDelayed(()->{
          try{if(pla.getFragmentView()!=null)attachToNativeProxyList(pla,pla.getFragmentView());}catch(Throwable ignored){}
        },120);
        return;
      }catch(Throwable ignored){}
    }
    try{
      BaseFragment last=LaunchActivity.getLastFragment();
      if(last!=null){
        final ProxyListActivity pla=new ProxyListActivity();
        last.presentFragment(pla);
        DrgPluginManager.H.postDelayed(()->{
          try{if(pla.getFragmentView()!=null)attachToNativeProxyList(pla,pla.getFragmentView());}catch(Throwable ignored){}
        },120);
        return;
      }
    }catch(Throwable ignored){}
    try{
      Context act=DrgPluginManager.safeDialogCtx(ctx);
      if(act instanceof LaunchActivity){
        final ProxyListActivity pla=new ProxyListActivity();
        ((LaunchActivity)act).presentFragment(pla);
        DrgPluginManager.H.postDelayed(()->{
          try{if(pla.getFragmentView()!=null)attachToNativeProxyList(pla,pla.getFragmentView());}catch(Throwable ignored){}
        },120);
        return;
      }
    }catch(Throwable ignored){}
    showQuickProxyDialog(ctx);
  }

  private static String proxyHost(Object p){return pStr(p,"address","host","ip","server");}
  private static int proxyPort(Object p){return pInt(p,"port");}
  private static String proxySecret(Object p){return pStr(p,"secret");}
  private static String proxyUser(Object p){return pStr(p,"username","user");}
  private static String proxyPass(Object p){return pStr(p,"password","pass");}

  private static void showQuickProxyDialog(final Context rawCtx){
    try{
      final Context ctx=DrgPluginManager.safeDialogCtx(rawCtx);
      SharedConfig.loadProxyList();
      final List<SharedConfig.ProxyInfo> list=new ArrayList<>(SharedConfig.proxyList);
      final boolean enabled=SharedConfig.isProxyEnabled();
      final List<String> labels=new ArrayList<>();
      for(SharedConfig.ProxyInfo p:list){
        boolean active=enabled&&p==SharedConfig.currentProxy;
        String sec=proxySecret(p);
        String kind=(sec!=null&&!sec.isEmpty())?"MTProto":"SOCKS5";
        labels.add((active?"✓ ":"")+proxyHost(p)+":"+proxyPort(p)+" ("+kind+")");
      }
      String title=tgStr("ProxySettings","Проксі","Прокси","Proxy");
      String addTxt=tgStr("AddProxy","Додати проксі","Добавить прокси","Add Proxy");
      String offTxt=DrgPluginManager.tr("Вимкнути проксі","Отключить прокси","Disable Proxy");
      String closeTxt=tgStr("Close","Закрити","Закрыть","Close");

      AlertDialog.Builder b=new AlertDialog.Builder(ctx);
      b.setTitle(title+(enabled?" (ON)":""));
      if(list.isEmpty()){
        b.setMessage(DrgPluginManager.tr("Немає збережених проксі. Натисніть «Додати проксі», щоб вставити посилання t.me/proxy або ввести сервер.","Нет сохранённых прокси. Нажмите «Добавить прокси», чтобы вставить ссылку t.me/proxy или ввести сервер.","No saved proxies. Tap \"Add Proxy\" to paste a t.me/proxy link or enter server details."));
      }else{
        b.setItems(labels.toArray(new String[0]),(d,ix)->{
          SharedConfig.ProxyInfo chosen=list.get(ix);
          applyProxyConfig(chosen,true);
          DrgPluginManager.toast(DrgPluginManager.tr("Проксі увімкнено: ","Прокси включён: ","Proxy enabled: ")+proxyHost(chosen)+":"+proxyPort(chosen));
        });
      }
      b.setPositiveButton(addTxt,(d,w)->showAddQuickProxyDialog(ctx));
      if(enabled){
        b.setNeutralButton(offTxt,(d,w)->{
          applyProxyConfig(SharedConfig.currentProxy,false);
          DrgPluginManager.toast(DrgPluginManager.tr("Проксі вимкнено","Прокси отключён","Proxy disabled"));
        });
      }
      b.setNegativeButton(closeTxt,null);
      b.show();
    }catch(Throwable t){
      DrgPluginManager.toast("Proxy: "+t.getMessage());
    }
  }

  private static void showAddQuickProxyDialog(final Context ctx){
    try{
      LinearLayout box=new LinearLayout(ctx);
      box.setOrientation(LinearLayout.VERTICAL);
      int pad=AndroidUtilities.dp(20);
      box.setPadding(pad,AndroidUtilities.dp(8),pad,AndroidUtilities.dp(4));

      int txtCol=Theme.getColor(Theme.key_dialogTextBlack);
      if(txtCol==0)txtCol=Color.WHITE;
      int hintCol=Theme.getColor(Theme.key_dialogTextGray3);
      if(hintCol==0)hintCol=0xFF8899AA;

      final EditText etLink=new EditText(ctx);
      etLink.setHint(DrgPluginManager.tr("Посилання t.me/proxy?... або сервер:порт[:секрет]","Ссылка t.me/proxy?... или сервер:порт[:секрет]","Link t.me/proxy?... or host:port[:secret]"));
      etLink.setTextColor(txtCol);
      etLink.setHintTextColor(hintCol);
      etLink.setSingleLine(true);
      box.addView(etLink,new LinearLayout.LayoutParams(-1,-2));

      final EditText etUser=new EditText(ctx);
      etUser.setHint(DrgPluginManager.tr("Логін SOCKS5 (необов'язково)","Логин SOCKS5 (необязательно)","SOCKS5 username (optional)"));
      etUser.setTextColor(txtCol);
      etUser.setHintTextColor(hintCol);
      etUser.setSingleLine(true);
      box.addView(etUser,new LinearLayout.LayoutParams(-1,-2));

      final EditText etPass=new EditText(ctx);
      etPass.setHint(DrgPluginManager.tr("Пароль SOCKS5 (необов'язково)","Пароль SOCKS5 (необязательно)","SOCKS5 password (optional)"));
      etPass.setTextColor(txtCol);
      etPass.setHintTextColor(hintCol);
      etPass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
      etPass.setSingleLine(true);
      box.addView(etPass,new LinearLayout.LayoutParams(-1,-2));

      AlertDialog.Builder b=new AlertDialog.Builder(ctx);
      b.setTitle(tgStr("AddProxy","Додати проксі","Добавить прокси","Add Proxy"));
      b.setView(box);
      b.setPositiveButton(DrgPluginManager.tgStr("Done","Готово","Готово","Done"),(d,w)->{
        String raw=etLink.getText()!=null?etLink.getText().toString().trim():"";
        String uIn=etUser.getText()!=null?etUser.getText().toString().trim():"";
        String pIn=etPass.getText()!=null?etPass.getText().toString().trim():"";
        SharedConfig.ProxyInfo pi=parseProxyInput(raw,uIn,pIn);
        if(pi==null){
          DrgPluginManager.toast(DrgPluginManager.tr("Невірний формат проксі","Неверный формат прокси","Invalid proxy format"));
          return;
        }
        addAndEnableProxy(pi);
        DrgPluginManager.toast(DrgPluginManager.tr("Проксі підключено: ","Прокси подключён: ","Proxy connected: ")+proxyHost(pi)+":"+proxyPort(pi));
      });
      b.setNegativeButton(tgStr("Cancel","Скасувати","Отмена","Cancel"),null);
      b.show();
    }catch(Throwable ignored){}
  }

  private static SharedConfig.ProxyInfo parseProxyInput(String raw,String uIn,String pIn){
    if(raw==null||raw.isEmpty())return null;
    String addr="",user=uIn!=null?uIn:"",pass=pIn!=null?pIn:"",secret="";
    int port=0;
    try{
      if(raw.contains("://")||raw.contains("server=")){
        String normalized=raw.contains("://")?raw:("https://"+raw);
        Uri uri=Uri.parse(normalized);
        String s=uri.getQueryParameter("server");
        String pt=uri.getQueryParameter("port");
        String sc=uri.getQueryParameter("secret");
        String us=uri.getQueryParameter("user");
        String pw=uri.getQueryParameter("pass");
        if(s!=null)addr=s.trim();
        if(pt!=null)port=Integer.parseInt(pt.trim());
        if(sc!=null)secret=sc.trim();
        if(us!=null&&!us.isEmpty())user=us.trim();
        if(pw!=null&&!pw.isEmpty())pass=pw.trim();
      }else{
        String[] parts=raw.split(":");
        if(parts.length>=2){
          addr=parts[0].trim();
          port=Integer.parseInt(parts[1].trim());
          if(parts.length==3)secret=parts[2].trim();
          else if(parts.length>=4){
            if(user.isEmpty())user=parts[2].trim();
            if(pass.isEmpty())pass=parts[3].trim();
          }
        }
      }
      if(addr.isEmpty()||port<=0||port>65535)return null;
      return createProxyInfo(addr,port,user,pass,secret);
    }catch(Throwable ignored){
      return null;
    }
  }

  private static Object buildProxySettingsObj(Class<?> psCls,String addr,int port,String user,String pass,String secret){
    if(psCls==null)return null;
    String u=user!=null?user:"",pw=pass!=null?pass:"",sc=secret!=null?secret:"";
    for(Constructor<?> c:psCls.getDeclaredConstructors()){
      try{
        c.setAccessible(true);
        Class<?>[] pt=c.getParameterTypes();
        if(pt.length==5&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class&&pt[4]==String.class){
          return c.newInstance(addr,port,u,pw,sc);
        }
      }catch(Throwable ignored){}
    }
    boolean isMt=!sc.isEmpty();
    for(Method m:psCls.getDeclaredMethods()){
      if(!Modifier.isStatic(m.getModifiers())||!psCls.isAssignableFrom(m.getReturnType()))continue;
      String mn=m.getName().toLowerCase(Locale.US);
      Class<?>[] pt=m.getParameterTypes();
      try{
        m.setAccessible(true);
        if(pt.length==5&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class&&pt[4]==String.class){
          return m.invoke(null,addr,port,u,pw,sc);
        }
        if(isMt&&pt.length==3&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&(mn.contains("mtproto")||mn.contains("secret")||mn.contains("create")||mn.contains("of"))){
          return m.invoke(null,addr,port,sc);
        }
        if(!isMt&&pt.length==4&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class&&(mn.contains("socks")||mn.contains("create")||mn.contains("of"))){
          return m.invoke(null,addr,port,u,pw);
        }
      }catch(Throwable ignored){}
    }
    for(Class<?> sub:psCls.getDeclaredClasses()){
      if(!psCls.isAssignableFrom(sub))continue;
      String sn=sub.getSimpleName().toLowerCase(Locale.US);
      for(Constructor<?> c:sub.getDeclaredConstructors()){
        try{
          c.setAccessible(true);
          Class<?>[] pt=c.getParameterTypes();
          if(isMt&&sn.contains("mtproto")&&pt.length==3&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class){
            return c.newInstance(addr,port,sc);
          }
          if(!isMt&&sn.contains("socks")&&pt.length==4&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class){
            return c.newInstance(addr,port,u,pw);
          }
        }catch(Throwable ignored){}
      }
    }
    for(Constructor<?> c:psCls.getDeclaredConstructors()){
      try{
        c.setAccessible(true);
        Class<?>[] pt=c.getParameterTypes();
        if(isMt&&pt.length==3&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class){
          return c.newInstance(addr,port,sc);
        }
        if(!isMt&&pt.length==4&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class){
          return c.newInstance(addr,port,u,pw);
        }
      }catch(Throwable ignored){}
    }
    return null;
  }

  private static SharedConfig.ProxyInfo createProxyInfo(String addr,int port,String user,String pass,String secret){
    String u=user!=null?user:"",pw=pass!=null?pass:"",sc=secret!=null?secret:"";
    for(Constructor<?> c:SharedConfig.ProxyInfo.class.getDeclaredConstructors()){
      try{
        c.setAccessible(true);
        Class<?>[] pt=c.getParameterTypes();
        if(pt.length==5&&pt[0]==String.class&&pt[1]==int.class&&pt[2]==String.class&&pt[3]==String.class&&pt[4]==String.class){
          return (SharedConfig.ProxyInfo)c.newInstance(addr,port,u,pw,sc);
        }
      }catch(Throwable ignored){}
    }
    for(Constructor<?> c:SharedConfig.ProxyInfo.class.getDeclaredConstructors()){
      try{
        c.setAccessible(true);
        Class<?>[] pt=c.getParameterTypes();
        if(pt.length==1&&pt[0].getSimpleName().contains("ProxySettings")){
          Object ps=buildProxySettingsObj(pt[0],addr,port,u,pw,sc);
          if(ps!=null)return (SharedConfig.ProxyInfo)c.newInstance(ps);
        }
      }catch(Throwable ignored){}
    }
    for(Method m:SharedConfig.ProxyInfo.class.getDeclaredMethods()){
      if(!Modifier.isStatic(m.getModifiers())||m.getReturnType()!=SharedConfig.ProxyInfo.class)continue;
      try{
        m.setAccessible(true);
        Class<?>[] pt=m.getParameterTypes();
        if(pt.length==5&&pt[0]==String.class&&pt[1]==int.class){
          return (SharedConfig.ProxyInfo)m.invoke(null,addr,port,u,pw,sc);
        }
      }catch(Throwable ignored){}
    }
    return null;
  }

  private static void addAndEnableProxy(SharedConfig.ProxyInfo pi){
    if(pi==null)return;
    try{
      SharedConfig.ProxyInfo added=pi;
      try{
        Method m=SharedConfig.class.getMethod("addProxy",SharedConfig.ProxyInfo.class);
        Object r=m.invoke(null,pi);
        if(r instanceof SharedConfig.ProxyInfo)added=(SharedConfig.ProxyInfo)r;
      }catch(Throwable t1){
        SharedConfig.proxyList.add(pi);
      }
      applyProxyConfig(added,true);
    }catch(Throwable ignored){}
  }

  private static void applyProxyConfig(SharedConfig.ProxyInfo p,boolean enable){
    try{
      if(p!=null)SharedConfig.currentProxy=p;
      try{
        Method m=SharedConfig.class.getMethod("saveProxyList");
        m.invoke(null);
      }catch(Throwable ignored){}

      String addr=(p!=null)?proxyHost(p):"";
      int port=(p!=null&&proxyPort(p)>0)?proxyPort(p):1080;
      String user=(p!=null)?proxyUser(p):"";
      String pass=(p!=null)?proxyPass(p):"";
      String sec=(p!=null)?proxySecret(p):"";

      SharedPreferences.Editor ed=MessagesController.getGlobalMainSettings().edit();
      ed.putBoolean("proxy_enabled",enable);
      if(p!=null){
        ed.putString("proxy_ip",addr);
        ed.putInt("proxy_port",port);
        ed.putString("proxy_user",user);
        ed.putString("proxy_pass",pass);
        ed.putString("proxy_secret",sec);
      }
      ed.apply();

      try{
        Method m=SharedConfig.class.getMethod("setProxyEnable",boolean.class);
        m.invoke(null,enable);
      }catch(Throwable ignored){}

      Object settingsObj=(enable&&p!=null)?getSettingsObj(p):null;
      for(Method m:ConnectionsManager.class.getDeclaredMethods()){
        if(!"setProxySettings".equals(m.getName()))continue;
        Class<?>[] pt=m.getParameterTypes();
        try{
          m.setAccessible(true);
          if(pt.length==2&&pt[0]==boolean.class){
            Object arg=(settingsObj!=null&&pt[1].isInstance(settingsObj))?settingsObj:null;
            m.invoke(null,enable,arg);
            break;
          }else if(pt.length==6&&pt[0]==boolean.class&&pt[1]==String.class&&pt[2]==int.class){
            m.invoke(null,enable,enable?addr:"",enable?port:1080,enable?user:"",enable?pass:"",enable?sec:"");
            break;
          }
        }catch(Throwable ignored){}
      }
      NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }catch(Throwable ignored){}
  }

  private static Drawable makeAdaptivePill(int rippleTint,boolean dark){
    int cardBg=Theme.getColor(Theme.key_windowBackgroundWhite);
    int fill;
    if(dark){
      float lum=(0.299f*Color.red(cardBg)+0.587f*Color.green(cardBg)+0.114f*Color.blue(cardBg))/255f;
      fill=blendColor(cardBg,0xFFFFFFFF,lum<0.08f?0.10f:0.12f);
    }else{
      fill=0xFFFFFFFF;
    }
    GradientDrawable gd=new GradientDrawable();
    gd.setColor(fill);
    if(!dark){
      gd.setStroke(Math.max(1,AndroidUtilities.dp(0.8f)),0x14000000);
    }
    gd.setCornerRadius(AndroidUtilities.dp(14));
    if(Build.VERSION.SDK_INT>=21){
      int rpl=(rippleTint&0x00FFFFFF)|(dark?0x38000000:0x22000000);
      return new RippleDrawable(ColorStateList.valueOf(rpl),gd,gd);
    }
    return gd;
  }

  public static void onPopupShown(final ActionBarPopupWindow pw){
    if(pw==null)return;
    DrgPluginManager.H.postDelayed(()->{
      try{
        View cv=pw.getContentView();if(!(cv instanceof ViewGroup))return;
        List<View> all=new ArrayList<>();collect(cv,all);
        ViewGroup target=null;
        String proxyLbl=tgStr("ProxySettings","Проксі","Прокси","Proxy").toLowerCase(Locale.ROOT);
        boolean isDialogsMenu=false,hasNativeProxy=false,hasProxySub=false,hasTdataSub=false,hasDisguiseSub=false,hasSdSub=false,hasDmsSub=false;
        for(View v:all){
          if("drg_proxy_sub".equals(v.getTag()))hasProxySub=true;
          if("drg_tdata_exp_sub".equals(v.getTag()))hasTdataSub=true;
          if("drg_disguise_sub".equals(v.getTag()))hasDisguiseSub=true;
          if("drg_sd_sub".equals(v.getTag()))hasSdSub=true;
          if("drg_dms_sub".equals(v.getTag()))hasDmsSub=true;
          if(v instanceof ActionBarMenuSubItem&&v.getVisibility()==View.VISIBLE){
            ActionBarMenuSubItem si=(ActionBarMenuSubItem)v;
            if(si.getParent() instanceof ViewGroup)target=(ViewGroup)si.getParent();
            String t=si.getTextView()!=null&&si.getTextView().getText()!=null?si.getTextView().getText().toString().trim():"";
            String tl=t.toLowerCase(Locale.ROOT);
            if(DrgLang.isExcludedMenuLabel(tl))return;
            if(tl.contains("проксі")||tl.contains("прокси")||tl.contains("proxy")||(!proxyLbl.isEmpty()&&tl.contains(proxyLbl)))hasNativeProxy=true;
            if(DrgLang.isDialogsMenuLabel(tl))isDialogsMenu=true;
          }
        }
        if(target==null||!isDialogsMenu)return;
        Context ctx=target.getContext();
        if(!hasNativeProxy&&!hasProxySub){
          ActionBarMenuSubItem item=new ActionBarMenuSubItem(ctx,false,false);
          item.setTag("drg_proxy_sub");
          item.setTextAndIcon(tgStr("ProxySettings","Проксі","Прокси","Proxy"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.SHIELD));
          clearSubItemIconFilter(item);
          item.setOnClickListener(v->{try{pw.dismiss();}catch(Throwable ignored){}openProxyManagerDialog(ctx);});
          target.addView(item);
        }
        if(!hasTdataSub){
          ActionBarMenuSubItem tdItem=new ActionBarMenuSubItem(ctx,false,false);
          tdItem.setTag("drg_tdata_exp_sub");
          tdItem.setTextAndIcon(DrgLang.get("td_export"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.TDATA_EXPORT));
          clearSubItemIconFilter(tdItem);
          tdItem.setOnClickListener(v->{try{pw.dismiss();}catch(Throwable ignored){}DrgTdata.openExportDialog(ctx);});
          target.addView(tdItem);
        }
        if(!hasDisguiseSub){
          boolean dgOn=DrgDisguise.isEnabled();
          ActionBarMenuSubItem dgItem=new ActionBarMenuSubItem(ctx,false,false);
          dgItem.setTag("drg_disguise_sub");
          if(dgOn){
            dgItem.setTextColor(0xFF38BDF8);
            dgItem.setTextAndIcon(DrgLang.get("pl_disguise")+" •",0,DrgIcons.makeSvg(DrgIcons.DISGUISE,0xFF38BDF8));
          }else{
            dgItem.setTextAndIcon(DrgLang.get("pl_disguise"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.DISGUISE));
          }
          clearSubItemIconFilter(dgItem);
          dgItem.setOnClickListener(v->{try{pw.dismiss();}catch(Throwable ignored){}DrgDisguise.openDisguiseMenu(ctx);});
          target.addView(dgItem);
        }
        if(!hasSdSub){
          int acc=UserConfig.selectedAccount;
          boolean sdOn=DrgSecurity.getSelfDestructRemainingSec(acc)>0L;
          ActionBarMenuSubItem sdItem=new ActionBarMenuSubItem(ctx,false,false);
          sdItem.setTag("drg_sd_sub");
          if(sdOn){
            sdItem.setTextColor(0xFFE74C3C);
            sdItem.setTextAndIcon(DrgLang.get("pl_self_destruct"),0,DrgIcons.makeSvg(DrgIcons.SELF_DESTRUCT,0xFFE74C3C));
          }else{
            sdItem.setTextAndIcon(DrgLang.get("pl_self_destruct"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.SELF_DESTRUCT));
          }
          clearSubItemIconFilter(sdItem);
          sdItem.setOnClickListener(v->{try{pw.dismiss();}catch(Throwable ignored){}DrgSecurity.openSelfDestructSheet(ctx,UserConfig.selectedAccount);});
          target.addView(sdItem);
        }
        if(!hasDmsSub){
          int acc=UserConfig.selectedAccount;
          boolean dmsOn=DrgSecurity.getDeadManRemainingSec(acc)>0L;
          ActionBarMenuSubItem dmsItem=new ActionBarMenuSubItem(ctx,false,true);
          dmsItem.setTag("drg_dms_sub");
          if(dmsOn){
            dmsItem.setTextColor(0xFFF59E0B);
            dmsItem.setTextAndIcon(DrgLang.get("pl_dead_man"),0,DrgIcons.makeSvg(DrgIcons.DEAD_MAN,0xFFF59E0B));
          }else{
            dmsItem.setTextAndIcon(DrgLang.get("pl_dead_man"),0,DrgIcons.makeAdaptiveSvg(DrgIcons.DEAD_MAN));
          }
          clearSubItemIconFilter(dmsItem);
          dmsItem.setOnClickListener(v->{try{pw.dismiss();}catch(Throwable ignored){}DrgSecurity.openDeadManSheet(ctx,UserConfig.selectedAccount);});
          target.addView(dmsItem);
        }
      }catch(Throwable ignored){}
    },40);
  }

  private static String getViewText(View v){
    if(v==null)return "";
    if(v instanceof TextView){
      CharSequence cs=((TextView)v).getText();
      return cs!=null?cs.toString().trim():"";
    }
    try{
      Method m=v.getClass().getMethod("getText");
      Object r=m.invoke(v);
      return r!=null?r.toString().trim():"";
    }catch(Throwable ignored){}
    return "";
  }

  private static String normTxt(String s){
    return s==null?"":s.replace('’','\'').replace('ʼ','\'').trim();
  }

  private static boolean isSecretLabel(String s,String secKey1){
    if(s==null||s.isEmpty())return false;
    return s.equalsIgnoreCase(secKey1)||s.equalsIgnoreCase("Секрет")||s.equalsIgnoreCase("Secret")||s.equalsIgnoreCase("Ключ")||s.equalsIgnoreCase("Key")||s.equalsIgnoreCase("Schlüssel")||s.equalsIgnoreCase("Clave")||s.equalsIgnoreCase("Clé")||s.equalsIgnoreCase("Klucz")||s.equalsIgnoreCase("Chave")||s.equalsIgnoreCase("Chiave")||s.equalsIgnoreCase("Anahtar")||s.equalsIgnoreCase("مفتاح")||s.equalsIgnoreCase("کلید")||s.equalsIgnoreCase("密钥");
  }

  private static boolean looksLikeMtSecret(String val){
    if(val==null)return false;
    String c=val.replaceAll("\\s+","");
    if(c.length()<32)return false;
    return c.matches("^(?:dd|ee)?[0-9a-fA-F]{32,}$")||c.matches("^[A-Za-z0-9_-]{32,}$");
  }

  public static void onBottomSheetShown(final BottomSheet bs){
    if(bs==null)return;
    for(int delay:new int[]{40,140,320}){
      DrgPluginManager.H.postDelayed(()->{
        try{
          if(bs.getWindow()==null)return;
          View decor=bs.getWindow().getDecorView();if(!(decor instanceof ViewGroup))return;
          List<View> all=new ArrayList<>();collect(decor,all);
          for(View v:all)if("drg_bs_country".equals(v.getTag()))return;

          View srvLabelView=null;
          ViewGroup table=null,srvRow=null;
          String srvAddress="",secVal="";
          boolean hasHexSecret=false;
          String srvKey1=tgStr("UseProxyAddress","Сервер","Сервер","Server");
          String secKey1=tgStr("UseProxySecret","Секрет","Секрет","Secret");

          for(View v:all){
            String s=getViewText(v);
            if(s.isEmpty())continue;
            if(looksLikeMtSecret(s))hasHexSecret=true;
            if(srvLabelView==null&&(s.equalsIgnoreCase(srvKey1)||s.equalsIgnoreCase("Сервер")||s.equalsIgnoreCase("Server")||s.equalsIgnoreCase("Адрас")||s.equalsIgnoreCase("Адрес")||s.equalsIgnoreCase("Адреса"))){
              srvLabelView=v;
              View p=v;
              while(p.getParent() instanceof ViewGroup){
                ViewGroup pg=(ViewGroup)p.getParent();
                if(pg.getClass().getSimpleName().contains("TableView")||pg.getChildCount()>=3){
                  table=pg;srvRow=(ViewGroup)p;break;
                }
                p=pg;
              }
              if(srvRow!=null){
                List<View> rvs=new ArrayList<>();collect(srvRow,rvs);
                for(View rv:rvs){
                  if(rv!=v){
                    String rt=getViewText(rv);
                    if(!rt.isEmpty()&&!rt.equalsIgnoreCase(s)){srvAddress=rt;break;}
                  }
                }
              }
            }else if(isSecretLabel(s,secKey1)){
              if(v.getParent() instanceof ViewGroup){
                List<View> rvs=new ArrayList<>();collect((ViewGroup)v.getParent(),rvs);
                for(View rv:rvs){
                  if(rv!=v){
                    String rt=getViewText(rv);
                    if(!rt.isEmpty()&&!rt.equalsIgnoreCase(s)){secVal=rt;break;}
                  }
                }
              }
            }
          }
          if(table==null||srvRow==null||srvAddress.isEmpty())return;
          boolean isMt=!secVal.isEmpty()||hasHexSecret;
          String typeTitle=DrgLang.get("type");
          String typeVal=isMt?DrgLang.get("mtproto"):"SOCKS5";
          String countryTitle=DrgLang.tg("Country","country");

          View addedType=addNativeTableRow(table,srvRow,typeTitle,typeVal,null);
          TextView[] countryOut={null};
          View addedCountry=addNativeTableRow(table,srvRow,countryTitle,"...",countryOut);
          if(addedType!=null){
            addedType.setTag("drg_bs_country");
            int idx=table.indexOfChild(srvRow);if(idx<0)idx=0;
            if(addedCountry!=null&&addedCountry.getParent()==table){
              table.removeView(addedCountry);
              table.addView(addedCountry,idx);
            }
            if(addedType.getParent()==table){
              table.removeView(addedType);
              table.addView(addedType,idx);
            }
          }
          if(countryOut[0]!=null)fetchCountryAsync(srvAddress,countryOut[0]);
        }catch(Throwable ignored){}
      },delay);
    }
  }

  private static View addNativeTableRow(ViewGroup table,ViewGroup sampleRow,String key,String val,TextView[] outTv){
    try{
      for(Method m:table.getClass().getDeclaredMethods()){
        if("addRow".equals(m.getName())){
          m.setAccessible(true);
          Class<?>[] pt=m.getParameterTypes();
          if(pt.length==3&&pt[0]==CharSequence.class&&pt[1]==CharSequence.class){
            Object rowObj=m.invoke(table,key,val,null);
            if(rowObj instanceof View){
              View rv=(View)rowObj;
              List<View> ch=new ArrayList<>();collect(rv,ch);
              TextView firstKey=null,lastVal=null;
              for(View cv:ch){
                if(cv instanceof TextView){
                  if(firstKey==null)firstKey=(TextView)cv;
                  lastVal=(TextView)cv;
                }
              }
              if(firstKey!=null){
                firstKey.setSingleLine(true);
                firstKey.setEllipsize(TextUtils.TruncateAt.END);
              }
              if(outTv!=null&&lastVal!=null)outTv[0]=lastVal;
              return rv;
            }
          }
        }
      }
    }catch(Throwable ignored){}
    Context ctx=table.getContext();
    LinearLayout r=new LinearLayout(ctx);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
    int kCol=0xFF8A94A3,vCol=Color.WHITE,kW=AndroidUtilities.dp(96),pL=AndroidUtilities.dp(14),pT=AndroidUtilities.dp(11);
    try{
      List<View> sc=new ArrayList<>();collect(sampleRow,sc);
      TextView firstTv=null,secondTv=null;
      for(View v:sc){
        if(v instanceof TextView){
          if(firstTv==null)firstTv=(TextView)v;
          else{secondTv=(TextView)v;break;}
        }
      }
      if(firstTv!=null){
        kCol=firstTv.getCurrentTextColor();
        if(firstTv.getWidth()>0)kW=Math.max(firstTv.getWidth(),AndroidUtilities.dp(96));
        if(firstTv.getPaddingLeft()>0)pL=firstTv.getPaddingLeft();
        if(firstTv.getPaddingTop()>0)pT=firstTv.getPaddingTop();
      }
      if(secondTv!=null)vCol=secondTv.getCurrentTextColor();
    }catch(Throwable ignored){}
    TextView k=new TextView(ctx);k.setText(key);k.setTextColor(kCol);k.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14);
    k.setSingleLine(true);k.setEllipsize(TextUtils.TruncateAt.END);
    k.setPadding(pL,pT,pL,pT);
    r.addView(k,new LinearLayout.LayoutParams(kW,-2));
    View vLine=new View(ctx);vLine.setBackgroundColor(0x22FFFFFF);
    r.addView(vLine,new LinearLayout.LayoutParams(1,-1));
    TextView v=new TextView(ctx);v.setText(val);v.setTextColor(vCol);v.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14);
    v.setPadding(pL,pT,pL,pT);
    if(outTv!=null)outTv[0]=v;
    r.addView(v,new LinearLayout.LayoutParams(0,-2,1f));
    table.addView(r);
    return r;
  }

  public static void openProxyManagerDialog(final Context ctx){
    try{
      BaseFragment f=LaunchActivity.getLastFragment();
      if(f!=null){
        final ProxyListActivity pla=new ProxyListActivity();
        f.presentFragment(pla);
        DrgPluginManager.H.postDelayed(()->{
          try{if(pla.getFragmentView()!=null)attachToNativeProxyList(pla,pla.getFragmentView());}catch(Throwable ignored){}
        },120);
        return;
      }
    }catch(Throwable ignored){}
    showQuickProxyDialog(ctx);
  }

  private static void doRefreshProxies(BaseFragment bf){
    SharedConfig.loadProxyList();
    long expired=SystemClock.elapsedRealtime()-300000L;
    for(SharedConfig.ProxyInfo p:SharedConfig.proxyList){
      p.checking=false;
      p.availableCheckTime=expired;
    }
    refreshNativeProxyList(bf,true);
    DrgPluginManager.toast(DrgLang.get("refreshing"));
  }

  private static void doDeleteUnavailableProxies(BaseFragment bf){
    SharedConfig.loadProxyList();
    int removed=0;
    for(int i=SharedConfig.proxyList.size()-1;i>=0;i--){
      SharedConfig.ProxyInfo p=SharedConfig.proxyList.get(i);
      if(p==SharedConfig.currentProxy&&SharedConfig.isProxyEnabled())continue;
      if(!p.checking&&!p.available){
        SharedConfig.deleteProxy(p);
        removed++;
      }
    }
    refreshNativeProxyList(bf,false);
    DrgPluginManager.toast(removed>0?(DrgLang.get("removed_n")+removed):DrgLang.get("no_unavail"));
  }

  private static void tintMenuItem(ActionBarMenuItem item,int color){
    if(item==null)return;
    try{
      Method m=item.getClass().getMethod("setIconColor",int.class);
      m.invoke(item,color);
      return;
    }catch(Throwable ignored){}
    try{
      Method m=item.getClass().getMethod("getIconView");
      Object iv=m.invoke(item);
      if(iv instanceof ImageView){
        ((ImageView)iv).setColorFilter(new PorterDuffColorFilter(color,PorterDuff.Mode.MULTIPLY));
        return;
      }
    }catch(Throwable ignored){}
    try{
      Field f=item.getClass().getDeclaredField("iconView");
      f.setAccessible(true);
      Object iv=f.get(item);
      if(iv instanceof ImageView){
        ((ImageView)iv).setColorFilter(new PorterDuffColorFilter(color,PorterDuff.Mode.MULTIPLY));
      }
    }catch(Throwable ignored){}
  }

  public static void attachToNativeProxyList(final Object frag,final View root){
    if(!(frag instanceof BaseFragment)||!(root instanceof ViewGroup))return;
    final BaseFragment bf=(BaseFragment)frag;
    final ViewGroup vg=(ViewGroup)root;
    final Context ctx=vg.getContext();

    try{
      ActionBar ab=bf.getActionBar();
      if(ab!=null){
        ActionBarMenu menu=ab.createMenu();
        if(menu!=null&&menu.findViewWithTag("drg_ab_proxy_btns")==null){
          int icCol=Theme.getColor(Theme.key_actionBarDefaultIcon);
          ActionBarMenuItem refItem=menu.addItem(991001,makeSvg(1,Color.WHITE));
          if(refItem!=null){
            refItem.setTag("drg_ab_proxy_btns");
            tintMenuItem(refItem,icCol);
            refItem.setContentDescription(DrgLang.tg("Refresh","refresh"));
            refItem.setOnClickListener(v->doRefreshProxies(bf));
          }
          ActionBarMenuItem delItem=menu.addItem(991002,makeSvg(2,Color.WHITE));
          if(delItem!=null){
            delItem.setTag("drg_ab_proxy_del");
            tintMenuItem(delItem,0xFFE56555);
            delItem.setContentDescription(tgStr("Delete","Видалити","Удалить","Delete"));
            delItem.setOnClickListener(v->doDeleteUnavailableProxies(bf));
          }
        }
      }
    }catch(Throwable ignored){}

    if(!attachedRoots.add(vg))return;
    final int[] waitTries={0};
    final boolean[] wasAttached={false};
    DrgPluginManager.H.postDelayed(new Runnable(){
      @Override public void run(){
        try{
          if(!vg.isAttachedToWindow()){
            if(!wasAttached[0]&&waitTries[0]++<40){
              DrgPluginManager.H.postDelayed(this,100);
            }else{
              attachedRoots.remove(vg);
            }
            return;
          }
          wasAttached[0]=true;
          List<View> all=new ArrayList<>();collect(vg,all);
          String connTitle=normTxt(tgStr("ProxyConnections","З'єднання","Подключения","Connections"));
          ViewGroup targetHc=null;
          List<ViewGroup> headerCells=new ArrayList<>();
          for(View v:all){
            if(v instanceof ViewGroup&&v.getClass().getSimpleName().contains("HeaderCell")&&v.getVisibility()==View.VISIBLE){
              headerCells.add((ViewGroup)v);
            }
            String s=normTxt(getViewText(v));
            if(s.isEmpty())continue;
            if((s.equalsIgnoreCase(connTitle)||s.equalsIgnoreCase("З'єднання")||s.equalsIgnoreCase("Подключения")||s.equalsIgnoreCase("Соединения")||s.equalsIgnoreCase("Connections"))&&v.getParent() instanceof ViewGroup){
              targetHc=(ViewGroup)v.getParent();
              break;
            }
          }
          if(targetHc==null&&!headerCells.isEmpty()){
            targetHc=headerCells.get(headerCells.size()-1);
          }
          if(targetHc!=null&&targetHc.findViewWithTag("drg_hdr_bar")==null){
            final ViewGroup hc=targetHc;
            try{
              Method sh=hc.getClass().getMethod("setHeight",int.class);
              sh.invoke(hc,60);
            }catch(Throwable ignored){}
            boolean rtl=LocaleController.isRTL;
            int cardBg=Theme.getColor(Theme.key_windowBackgroundWhite);
            boolean dark=isDarkSurface(cardBg);

            final LinearLayout bar=new LinearLayout(ctx);
            bar.setTag("drg_hdr_bar");
            bar.setOrientation(LinearLayout.VERTICAL);
            bar.setGravity(rtl?Gravity.LEFT:Gravity.RIGHT);
            bar.setClipToPadding(false);
            bar.setClipChildren(false);

            int blueCol=Theme.getColor(Theme.key_windowBackgroundWhiteBlueText2);
            if(blueCol==0)blueCol=0xFF3390EC;
            int redCol=0xFFE56555;
            Typeface tf=DrgStyle.fontMedium();

            TextView tvRef=new TextView(ctx);
            tvRef.setText(DrgLang.tg("Refresh","refresh"));
            tvRef.setTextColor(blueCol);
            tvRef.setTextSize(TypedValue.COMPLEX_UNIT_DIP,11.5f);
            tvRef.setIncludeFontPadding(false);
            if(tf!=null)tvRef.setTypeface(tf);
            tvRef.setPadding(AndroidUtilities.dp(10),AndroidUtilities.dp(3.5f),AndroidUtilities.dp(10),AndroidUtilities.dp(3.5f));
            tvRef.setBackground(makeAdaptivePill(blueCol,dark));
            if(!dark&&Build.VERSION.SDK_INT>=21)tvRef.setElevation(AndroidUtilities.dp(1.5f));
            tvRef.setOnClickListener(clk->doRefreshProxies(bf));
            LinearLayout.LayoutParams refLp=new LinearLayout.LayoutParams(-2,-2);
            refLp.bottomMargin=AndroidUtilities.dp(3);
            bar.addView(tvRef,refLp);

            TextView tvDel=new TextView(ctx);
            tvDel.setText(tgStr("Delete","Видалити","Удалить","Delete")+" ("+DrgLang.tg("Unavailable","unavailable")+")");
            tvDel.setTextColor(redCol);
            tvDel.setTextSize(TypedValue.COMPLEX_UNIT_DIP,11.5f);
            tvDel.setIncludeFontPadding(false);
            if(tf!=null)tvDel.setTypeface(tf);
            tvDel.setPadding(AndroidUtilities.dp(10),AndroidUtilities.dp(3.5f),AndroidUtilities.dp(10),AndroidUtilities.dp(3.5f));
            tvDel.setBackground(makeAdaptivePill(redCol,dark));
            if(!dark&&Build.VERSION.SDK_INT>=21)tvDel.setElevation(AndroidUtilities.dp(1.5f));
            tvDel.setOnClickListener(clk->doDeleteUnavailableProxies(bf));
            bar.addView(tvDel,new LinearLayout.LayoutParams(-2,-2));

            if(hc instanceof FrameLayout){
              FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,(rtl?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);
              if(rtl)lp.leftMargin=AndroidUtilities.dp(12);
              else lp.rightMargin=AndroidUtilities.dp(12);
              hc.addView(bar,lp);
            }else{
              hc.addView(bar);
            }
          }
          DrgPluginManager.H.postDelayed(this,450);
        }catch(Throwable ignored){attachedRoots.remove(vg);}
      }
    },60);
  }

  private static void refreshNativeProxyList(BaseFragment bf,boolean recheck){
    try{
      if(recheck){
        Runnable r=recheckMap.get(bf);
        if(r!=null){
          r.run();
        }else{
          try{
            Method m=bf.getClass().getDeclaredMethod("checkProxyList");
            m.setAccessible(true);
            m.invoke(bf);
          }catch(Throwable ignored){}
        }
      }
      boolean updated=false;
      try{
        Method m=bf.getClass().getDeclaredMethod("updateRows",boolean.class);
        m.setAccessible(true);
        m.invoke(bf,Boolean.TRUE);
        updated=true;
      }catch(Throwable ignored){}
      if(!updated){
        try{
          Method m=bf.getClass().getDeclaredMethod("updateRows");
          m.setAccessible(true);
          m.invoke(bf);
        }catch(Throwable ignored){}
      }
      NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }catch(Throwable ignored){}
  }

  private static void collect(View v,List<View> out){if(v==null)return;out.add(v);if(v instanceof ViewGroup){ViewGroup vg=(ViewGroup)v;for(int i=0;i<vg.getChildCount();i++)collect(vg.getChildAt(i),out);}}
  private static Object getSettingsObj(Object p){if(p==null)return null;try{for(Field f:p.getClass().getDeclaredFields()){if(f.getType().getSimpleName().contains("ProxySettings")){f.setAccessible(true);Object v=f.get(p);if(v!=null)return v;}}}catch(Throwable ignored){}return p;}
  private static Field findField(Class<?> cls,String n){while(cls!=null&&cls!=Object.class){try{Field f=cls.getDeclaredField(n);f.setAccessible(true);return f;}catch(Throwable ignored){}cls=cls.getSuperclass();}return null;}
  private static String pStr(Object p,String... nms){if(p==null)return "";for(Object t:new Object[]{p,getSettingsObj(p)}){if(t==null)continue;for(String n:nms){try{Field f=findField(t.getClass(),n);if(f!=null){Object v=f.get(t);if(v instanceof String)return (String)v;}}catch(Throwable ignored){}}}return "";}
  private static int pInt(Object p,String... nms){if(p==null)return 0;for(Object t:new Object[]{p,getSettingsObj(p)}){if(t==null)continue;for(String n:nms){try{Field f=findField(t.getClass(),n);if(f!=null)return f.getInt(t);}catch(Throwable ignored){}}}return 0;}
  private static long pLong(Object p,String... nms){if(p==null)return 0L;for(Object t:new Object[]{p,getSettingsObj(p)}){if(t==null)continue;for(String n:nms){try{Field f=findField(t.getClass(),n);if(f!=null)return f.getLong(t);}catch(Throwable ignored){}}}return 0L;}
  private static boolean pBool(Object p,String... nms){if(p==null)return false;for(Object t:new Object[]{p,getSettingsObj(p)}){if(t==null)continue;for(String n:nms){try{Field f=findField(t.getClass(),n);if(f!=null)return f.getBoolean(t);}catch(Throwable ignored){}}}return false;}
  private static void pSet(Object p,Object val,String... nms){if(p==null)return;for(Object t:new Object[]{p,getSettingsObj(p)}){if(t==null)continue;for(String n:nms){try{Field f=findField(t.getClass(),n);if(f!=null){f.set(t,val);return;}}catch(Throwable ignored){}}}}

  private static String tgStr(String k,String uk,String ru,String en){
    String s=DrgLang.tgRaw(k);
    if(!s.isEmpty())return s;
    return DrgPluginManager.tgStr(k,uk,ru,en);
  }

  private static String readHttps(String urlStr){
    try{
      HttpURLConnection con=(HttpURLConnection)new URL(urlStr).openConnection();
      con.setConnectTimeout(3500);con.setReadTimeout(3500);
      try(BufferedReader br=new BufferedReader(new InputStreamReader(con.getInputStream(),"UTF-8"))){
        StringBuilder sb=new StringBuilder();String ln;
        while((ln=br.readLine())!=null)sb.append(ln);
        return sb.toString();
      }
    }catch(Throwable ignored){return "";}
  }

  private static void fetchCountryAsync(final String addr,final TextView tv){
    if(addr==null||addr.isEmpty()||tv==null)return;
    String cached=countryCache.get(addr);
    if(cached!=null){tv.setText(cached);return;}
    new Thread(()->{
      String cName="-";
      try{
        String ip=addr.trim();
        try{InetAddress ia=InetAddress.getByName(ip);if(ia!=null&&ia.getHostAddress()!=null)ip=ia.getHostAddress();}catch(Throwable ignored){}
        String iso="";
        String r1=readHttps("https://api.country.is/"+Uri.encode(ip));
        Matcher m1=Pattern.compile("\"country\"\\s*:\\s*\"([A-Z]{2})\"").matcher(r1);
        if(m1.find())iso=m1.group(1);
        if(iso.isEmpty()){
          String r2=readHttps("https://ipwho.is/"+Uri.encode(ip)+"?lang="+DrgLang.lang());
          Matcher m2=Pattern.compile("\"country_code\"\\s*:\\s*\"([A-Z]{2})\"").matcher(r2);
          if(m2.find())iso=m2.group(1);
          Matcher m2c=Pattern.compile("\"country\"\\s*:\\s*\"([^\"]+)\"").matcher(r2);
          if(m2c.find()&&!m2c.group(1).isEmpty())cName=m2c.group(1);
        }
        if(iso.isEmpty()){
          String r3=readHttps("https://ipinfo.io/"+Uri.encode(ip)+"/country");
          if(r3!=null&&r3.trim().matches("[A-Z]{2}"))iso=r3.trim();
        }
        if(!iso.isEmpty()){
          Locale userLoc=new Locale(DrgLang.lang());
          String disp=new Locale("",iso).getDisplayCountry(userLoc);
          if(disp!=null&&!disp.isEmpty()&&!disp.equalsIgnoreCase(iso))cName=disp;
        }
      }catch(Throwable ignored){}
      final String fc=cName;
      if(!"-".equals(fc))countryCache.put(addr,fc);
      DrgPluginManager.H.post(()->{try{tv.setText(fc);}catch(Throwable ignored){}});
    }).start();}
}
