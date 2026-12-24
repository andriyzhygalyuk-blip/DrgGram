package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LoginActivity;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

public class DrgProfileAccounts {
  private static final String PREF_EXPANDED = "prof_acc_expanded";
  private static final int MAX_VISIBLE_ROWS = 3;
  private static final int ROW_HEIGHT_DP = 52;
  private static final int CARD_RADIUS_DP = 20;
  private static final int ACCENT_BLUE = 0xFF5B9BFF;
  private static final int ACCENT_BLUE_LIGHT = 0xFF2563EB;

  private static final Set<AccountsCard> ACTIVE_CARDS =
      Collections.newSetFromMap(new WeakHashMap<>());

  private static SharedPreferences gsp(Context ctx) {
    Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx;
    return app.getSharedPreferences("drg_global", Context.MODE_PRIVATE);
  }

  private static boolean isExpanded(Context ctx) {
    try {
      return gsp(ctx).getBoolean(PREF_EXPANDED, true);
    } catch (Throwable ignored) {
      return true;
    }
  }

  private static void setExpanded(Context ctx, boolean exp) {
    try {
      gsp(ctx).edit().putBoolean(PREF_EXPANDED, exp).apply();
    } catch (Throwable ignored) {}
  }

  public static View createCardView(Context context, BaseFragment fragment) {
    FrameLayout outer = new FrameLayout(context);
    outer.setLayoutParams(new ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ));
    outer.setPadding(
        AndroidUtilities.dp(14),
        AndroidUtilities.dp(8),
        AndroidUtilities.dp(14),
        AndroidUtilities.dp(6)
    );

    FrameLayout cardShell = new FrameLayout(context);
    cardShell.setClipChildren(false);
    cardShell.setClipToPadding(false);

    AccountsCard card = new AccountsCard(context, fragment);
    cardShell.addView(card, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ));

    // Lightweight separate overlay so border animation NEVER re-draws avatars/text/rows!
    BorderOverlayView borderOverlay = new BorderOverlayView(context);
    cardShell.addView(borderOverlay, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    ));

    outer.addView(cardShell, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ));
    outer.setTag(card);
    return outer;
  }

  public static void bindCardView(View itemView, BaseFragment fragment) {
    if (itemView == null) return;
    Object tag = itemView.getTag();
    if (tag instanceof AccountsCard) {
      AccountsCard card = (AccountsCard) tag;
      card.setFragment(fragment);
      card.reloadAccounts(false);
    }
  }

  public static void refreshAllActive() {
    DrgPluginManager.H.post(() -> {
      try {
        List<AccountsCard> copy = new ArrayList<>(ACTIVE_CARDS);
        for (AccountsCard card : copy) {
          if (card != null && card.isAttachedToWindow()) {
            card.reloadAccounts(false);
          }
        }
      } catch (Throwable ignored) {}
    });
  }

  private static LaunchActivity findLaunchActivity(Context ctx) {
    Context c = ctx;
    while (c instanceof ContextWrapper) {
      if (c instanceof LaunchActivity) return (LaunchActivity) c;
      c = ((ContextWrapper) c).getBaseContext();
    }
    return LaunchActivity.instance;
  }

  private static Activity findActivity(Context ctx) {
    Context c = ctx;
    while (c instanceof ContextWrapper) {
      if (c instanceof Activity) return (Activity) c;
      c = ((ContextWrapper) c).getBaseContext();
    }
    return LaunchActivity.instance;
  }

  // Lightweight animated shimmering border drawn independently from card content
  private static final class BorderOverlayView extends View {
    private final Paint baseRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Rect visRect = new Rect();
    private final Matrix mat = new Matrix();
    private SweepGradient grad;
    private float lastCx = -1f, lastCy = -1f;
    private boolean animScheduled = false;

    private final Runnable animTick = new Runnable() {
      @Override public void run() {
        animScheduled = false;
        if (shouldAnimate()) {
          invalidate();
          scheduleNext();
        }
      }
    };

    BorderOverlayView(Context ctx) {
      super(ctx);
      setClickable(false);
      setFocusable(false);
      setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
      baseRimPaint.setStyle(Paint.Style.STROKE);
      baseRimPaint.setStrokeWidth(AndroidUtilities.dpf2(0.8f));
      glowRimPaint.setStyle(Paint.Style.STROKE);
      glowRimPaint.setStrokeWidth(AndroidUtilities.dpf2(2.3f));
    }

    private boolean shouldAnimate() {
      return isAttachedToWindow()
          && getWindowVisibility() == VISIBLE
          && isShown()
          && hasWindowFocus()
          && getWidth() > 0
          && getHeight() > 0
          && getLocalVisibleRect(visRect);
    }

    private void scheduleNext() {
      if (animScheduled || !isAttachedToWindow()) return;
      animScheduled = true;
      // 48ms (~20fps) is silky smooth for a slow 4.8s sweep rotation and ultra-light on CPU/GPU
      postDelayed(animTick, 48L);
    }

    @Override
    protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      scheduleNext();
    }

    @Override
    protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      removeCallbacks(animTick);
      animScheduled = false;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
      super.onWindowVisibilityChanged(visibility);
      if (visibility == VISIBLE) {
        scheduleNext();
      } else {
        removeCallbacks(animTick);
        animScheduled = false;
      }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
      super.onWindowFocusChanged(hasWindowFocus);
      if (hasWindowFocus) {
        scheduleNext();
      } else {
        removeCallbacks(animTick);
        animScheduled = false;
      }
    }

    @Override
    protected void onDraw(Canvas canvas) {
      float w = getWidth();
      float h = getHeight();
      if (w <= 0 || h <= 0) return;
      float ins = AndroidUtilities.dpf2(1.4f);
      rf.set(ins, ins, w - ins, h - ins);
      float rad = AndroidUtilities.dpf2(CARD_RADIUS_DP);

      boolean dark = Theme.isCurrentThemeDark();
      baseRimPaint.setColor(dark ? 0x383B82F6 : 0x262563EB);
      canvas.drawRoundRect(rf, rad, rad, baseRimPaint);

      float cx = rf.centerX();
      float cy = rf.centerY();
      if (grad == null || Math.abs(cx - lastCx) > 4f || Math.abs(cy - lastCy) > 4f) {
        lastCx = cx;
        lastCy = cy;
        grad = new SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
      }
      long now = SystemClock.uptimeMillis();
      float deg = ((now % 4800L) / 4800f) * 360f;
      mat.setRotate(deg, cx, cy);
      grad.setLocalMatrix(mat);
      glowRimPaint.setShader(grad);
      glowRimPaint.setAlpha(dark ? 235 : 210);
      canvas.drawRoundRect(rf, rad, rad, glowRimPaint);

      if (!animScheduled && shouldAnimate()) {
        scheduleNext();
      }
    }
  }

  private static final class AccountsCard extends LinearLayout {
    private WeakReference<BaseFragment> fragRef;
    private final GradientDrawable cardBg = new GradientDrawable();

    private final LinearLayout headerRow;
    private final FrameLayout avatarStack;
    private final TextView titleView;
    private final ChevronView chevronView;
    private final LinearLayout bodyContainer;
    private final CappedScrollView scrollView;
    private final LinearLayout rowsContainer;
    private final View addDivider;
    private final LinearLayout addRow;
    private final TextView addLabel;
    private final View addIcon;

    private boolean expanded;
    private boolean lastDark = true;
    private int lastSelectedAcc = -999;
    private String lastTitleText = "";
    private final List<Integer> lastAccIds = new ArrayList<>();
    private final List<View> toggleViews = new ArrayList<>();

    // Safe translation-based drag state (NO removeViewAt/addView during drag!)
    private boolean isDragging = false;
    private View draggedRow = null;
    private final List<View> dragOrder = new ArrayList<>();
    private int draggedOrigIdx = -1;
    private int draggedCurIdx = -1;
    private float dragStartRawY = 0f;
    private float lastRawY = 0f;
    private int dragStartScrollY = 0;
    private final int touchSlop;

    AccountsCard(Context ctx, BaseFragment fragment) {
      super(ctx);
      this.fragRef = new WeakReference<>(fragment);
      this.expanded = isExpanded(ctx);
      this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();

      setOrientation(VERTICAL);
      setClipChildren(false);
      setClipToPadding(false);

      cardBg.setCornerRadius(AndroidUtilities.dpf2(CARD_RADIUS_DP));
      setBackground(cardBg);

      // Header row (no grey selector box on tap)
      headerRow = new LinearLayout(ctx);
      headerRow.setOrientation(HORIZONTAL);
      headerRow.setGravity(Gravity.CENTER_VERTICAL);
      headerRow.setMinimumHeight(AndroidUtilities.dp(50));
      headerRow.setPadding(
          AndroidUtilities.dp(14),
          AndroidUtilities.dp(8),
          AndroidUtilities.dp(14),
          AndroidUtilities.dp(8)
      );
      headerRow.setClickable(true);
      headerRow.setBackground(null);
      headerRow.setOnClickListener(v -> toggleExpanded());

      avatarStack = new FrameLayout(ctx);
      headerRow.addView(avatarStack, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT,
          AndroidUtilities.dp(30)
      ));

      titleView = new TextView(ctx);
      titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
      titleView.setTypeface(Typeface.DEFAULT_BOLD);
      titleView.setSingleLine(true);
      titleView.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      tlp.leftMargin = AndroidUtilities.dp(12);
      headerRow.addView(titleView, tlp);

      chevronView = new ChevronView(ctx);
      chevronView.setExpanded(expanded);
      headerRow.addView(chevronView, new LinearLayout.LayoutParams(
          AndroidUtilities.dp(24), AndroidUtilities.dp(24)));

      addView(headerRow, new LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
      ));

      // Expandable body
      bodyContainer = new LinearLayout(ctx);
      bodyContainer.setOrientation(VERTICAL);
      bodyContainer.setPadding(
          AndroidUtilities.dp(8),
          0,
          AndroidUtilities.dp(8),
          AndroidUtilities.dp(6)
      );

      rowsContainer = new LinearLayout(ctx);
      rowsContainer.setOrientation(VERTICAL);
      rowsContainer.setClipChildren(false);
      rowsContainer.setClipToPadding(false);

      scrollView = new CappedScrollView(ctx, AndroidUtilities.dp(MAX_VISIBLE_ROWS * ROW_HEIGHT_DP));
      scrollView.setVerticalScrollBarEnabled(true);
      scrollView.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
      scrollView.setFillViewport(false);
      scrollView.addView(rowsContainer, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
      ));
      bodyContainer.addView(scrollView, new LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
      ));

      addDivider = new View(ctx);
      LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, 1);
      dlp.leftMargin = AndroidUtilities.dp(10);
      dlp.rightMargin = AndroidUtilities.dp(10);
      dlp.topMargin = AndroidUtilities.dp(4);
      dlp.bottomMargin = AndroidUtilities.dp(2);
      bodyContainer.addView(addDivider, dlp);

      // Add Account bottom button (no grey selector box on tap)
      addRow = new LinearLayout(ctx);
      addRow.setOrientation(HORIZONTAL);
      addRow.setGravity(Gravity.CENTER_VERTICAL);
      addRow.setMinimumHeight(AndroidUtilities.dp(44));
      addRow.setPadding(
          AndroidUtilities.dp(10),
          AndroidUtilities.dp(6),
          AndroidUtilities.dp(10),
          AndroidUtilities.dp(6)
      );
      addRow.setClickable(true);
      addRow.setBackground(null);
      addRow.setOnClickListener(v -> onAddAccountClick());

      addIcon = new View(ctx);
      addIcon.setBackground(new AddAccountIconDrawable());
      LinearLayout.LayoutParams ailp = new LinearLayout.LayoutParams(
          AndroidUtilities.dp(24), AndroidUtilities.dp(24));
      ailp.rightMargin = AndroidUtilities.dp(12);
      addRow.addView(addIcon, ailp);

      addLabel = new TextView(ctx);
      addLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
      addLabel.setTypeface(Typeface.DEFAULT_BOLD);
      addLabel.setSingleLine(true);
      addLabel.setEllipsize(TextUtils.TruncateAt.END);
      addRow.addView(addLabel, new LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      bodyContainer.addView(addRow, new LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
      ));

      addView(bodyContainer, new LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
      ));

      bodyContainer.setVisibility(expanded ? VISIBLE : GONE);
      reloadAccounts(true);
    }

    void setFragment(BaseFragment fragment) {
      this.fragRef = new WeakReference<>(fragment);
    }

    private void toggleExpanded() {
      expanded = !expanded;
      setExpanded(getContext(), expanded);
      chevronView.setExpanded(expanded);
      bodyContainer.setVisibility(expanded ? VISIBLE : GONE);
      performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
      if (expanded) {
        reloadAccounts(false);
      }
    }

    private void onAddAccountClick() {
      try {
        int freeAccount = -1;
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
          if (!UserConfig.getInstance(a).isClientActivated()) {
            freeAccount = a;
            break;
          }
        }
        if (freeAccount < 0) return;
        BaseFragment f = fragRef != null ? fragRef.get() : null;
        if (f != null && f.getParentLayout() != null) {
          f.presentFragment(new LoginActivity(freeAccount));
          return;
        }
        LaunchActivity la = findLaunchActivity(getContext());
        if (la != null && la.getActionBarLayout() != null) {
          la.getActionBarLayout().presentFragment(new LoginActivity(freeAccount));
        }
      } catch (Throwable ignored) {}
    }

    private void switchToAccount(int accId) {
      try {
        if (accId == UserConfig.selectedAccount) return;
        LaunchActivity la = findLaunchActivity(getContext());
        if (la != null) {
          la.switchToAccount(accId, true);
          postDelayed(() -> reloadAccounts(false), 120L);
        }
      } catch (Throwable ignored) {}
    }

    private void applyThemeColors() {
      boolean dark = Theme.isCurrentThemeDark();
      cardBg.setColor(dark ? 0xE60C1119 : 0xF5F6F8FC);
      titleView.setTextColor(dark ? 0xFFFFFFFF : 0xFF111827);
      String title = DrgLang.get("prof_accounts");
      if (!title.equals(lastTitleText)) {
        lastTitleText = title;
        titleView.setText(title);
      }
      addDivider.setBackgroundColor(dark ? 0x1AFFFFFF : 0x14000000);
      addLabel.setTextColor(dark ? ACCENT_BLUE : ACCENT_BLUE_LIGHT);
      chevronView.invalidate();
      addIcon.invalidate();
    }

    private void rebuildHeaderAvatars(List<Integer> accIds) {
      avatarStack.removeAllViews();
      boolean dark = Theme.isCurrentThemeDark();
      int ringColor = dark ? 0xFF0C1119 : 0xFFF6F8FC;
      int showCount = Math.min(3, accIds.size());
      int size = AndroidUtilities.dp(28);
      int step = AndroidUtilities.dp(17);
      int totalW = showCount > 0 ? (size + (showCount - 1) * step) : 0;
      ViewGroup.LayoutParams slp = avatarStack.getLayoutParams();
      if (slp != null) {
        slp.width = totalW;
        slp.height = size;
        avatarStack.setLayoutParams(slp);
      }
      for (int i = 0; i < showCount; i++) {
        int accId = accIds.get(i);
        FrameLayout holder = new FrameLayout(getContext());
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(ringColor);
        holder.setBackground(ring);
        int pad = AndroidUtilities.dp(1.5f);
        holder.setPadding(pad, pad, pad, pad);

        BackupImageView biv = createAccountAvatarView(getContext(), accId, size - pad * 2);
        holder.addView(biv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(size, size);
        hlp.leftMargin = i * step;
        avatarStack.addView(holder, hlp);
      }
    }

    private BackupImageView createAccountAvatarView(Context ctx, int accId, int sizePx) {
      BackupImageView biv = new BackupImageView(ctx);
      biv.setRoundRadius(sizePx / 2);
      try {
        TLRPC.User user = UserConfig.getInstance(accId).getCurrentUser();
        AvatarDrawable ad = new AvatarDrawable();
        if (user != null) {
          ad.setInfo(accId, user);
          biv.getImageReceiver().setCurrentAccount(accId);
          ImageLocation loc = ImageLocation.getForUser(accId, user, ImageLocation.TYPE_SMALL);
          biv.setImage(loc, "50_50", ad, user);
        } else {
          biv.setImageDrawable(ad);
        }
      } catch (Throwable ignored) {}
      return biv;
    }

    void reloadAccounts(boolean force) {
      if (isDragging) return;
      try {
        boolean dark = Theme.isCurrentThemeDark();
        List<Integer> accIds = DrgPluginManager.getSortedActiveAccounts();
        int sel = UserConfig.selectedAccount;

        // Fast path: skip heavy avatar/row rebuild if nothing changed!
        if (!force && dark == lastDark && sel == lastSelectedAcc && accIds.equals(lastAccIds)) {
          String lbl = DrgPluginManager.formatAddAccountLabel(null);
          if (!TextUtils.equals(addLabel.getText(), lbl)) {
            addLabel.setText(lbl);
          }
          for (int i = 0; i < toggleViews.size(); i++) {
            toggleViews.get(i).invalidate();
          }
          bodyContainer.setVisibility(expanded ? VISIBLE : GONE);
          return;
        }

        lastDark = dark;
        lastSelectedAcc = sel;
        lastAccIds.clear();
        lastAccIds.addAll(accIds);

        applyThemeColors();
        rebuildHeaderAvatars(accIds);
        addLabel.setText(DrgPluginManager.formatAddAccountLabel(null));

        rowsContainer.removeAllViews();
        toggleViews.clear();

        int rowH = AndroidUtilities.dp(ROW_HEIGHT_DP);
        boolean canScroll = accIds.size() > MAX_VISIBLE_ROWS;
        scrollView.setScrollbarFadingEnabled(!canScroll);
        scrollView.setHasOverflow(canScroll);

        for (int i = 0; i < accIds.size(); i++) {
          final int accId = accIds.get(i);
          final boolean isSelected = (accId == sel);
          final FrameLayout row = buildAccountRow(accId, isSelected, dark, rowH);
          rowsContainer.addView(row, new LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, rowH));
        }

        bodyContainer.setVisibility(expanded ? VISIBLE : GONE);
      } catch (Throwable ignored) {}
    }

    private FrameLayout buildAccountRow(final int accId, final boolean isSelected, final boolean dark, final int rowH) {
      final FrameLayout row = new FrameLayout(getContext());
      row.setTag(Integer.valueOf(accId));
      row.setPadding(
          AndroidUtilities.dp(6),
          AndroidUtilities.dp(3),
          AndroidUtilities.dp(6),
          AndroidUtilities.dp(3)
      );

      final LinearLayout inner = new LinearLayout(getContext());
      inner.setOrientation(HORIZONTAL);
      inner.setGravity(Gravity.CENTER_VERTICAL);
      inner.setPadding(
          AndroidUtilities.dp(8),
          0,
          AndroidUtilities.dp(6),
          0
      );

      if (isSelected) {
        GradientDrawable selBg = new GradientDrawable();
        selBg.setCornerRadius(AndroidUtilities.dp(14));
        selBg.setColor(dark ? 0x223B82F6 : 0x1A2563EB);
        selBg.setStroke(Math.max(1, AndroidUtilities.dp(1.4f)), dark ? 0xCC5B9BFF : 0xCC2563EB);
        inner.setBackground(selBg);
      } else {
        // No grey highlight/ripple box when tapping an account to switch!
        inner.setBackground(null);
      }

      // Avatar
      int avSize = AndroidUtilities.dp(32);
      BackupImageView biv = createAccountAvatarView(getContext(), accId, avSize);
      LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(avSize, avSize);
      blp.rightMargin = AndroidUtilities.dp(10);
      inner.addView(biv, blp);

      // Name
      TextView nameTv = new TextView(getContext());
      nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
      nameTv.setTypeface(isSelected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
      nameTv.setTextColor(dark ? 0xFFFFFFFF : 0xFF111827);
      nameTv.setSingleLine(true);
      nameTv.setEllipsize(TextUtils.TruncateAt.END);
      nameTv.setText(getAccountDisplayName(accId));
      LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      nlp.rightMargin = AndroidUtilities.dp(4);
      inner.addView(nameTv, nlp);

      if (isSelected) {
        View check = new View(getContext());
        check.setBackground(new CheckIconDrawable(dark ? ACCENT_BLUE : ACCENT_BLUE_LIGHT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
            AndroidUtilities.dp(16), AndroidUtilities.dp(16));
        clp.rightMargin = AndroidUtilities.dp(6);
        inner.addView(check, clp);
      }

      // Online / Offline toggle (synced with DrgPluginManager!)
      final View tgl = new View(getContext());
      tgl.setTag("drg_bg_tgl");
      tgl.setClickable(true);
      tgl.setBackground(DrgPluginManager.createBgToggleDrawable(accId));
      tgl.setOnClickListener(v -> {
        Context dCtx = findActivity(v.getContext());
        if (dCtx == null) dCtx = v.getContext();
        boolean changed = DrgPluginManager.toggleAccountBg(dCtx, accId);
        if (changed) {
          v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          for (int i = 0; i < toggleViews.size(); i++) {
            toggleViews.get(i).invalidate();
          }
        } else {
          v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
      });
      toggleViews.add(tgl);
      LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
          AndroidUtilities.dp(40), AndroidUtilities.dp(24));
      tlp.rightMargin = AndroidUtilities.dp(6);
      inner.addView(tgl, tlp);

      // Drag handle (2x3 grip dots)
      final View handle = new View(getContext());
      handle.setBackground(new GripDotsDrawable(dark ? 0x99FFFFFF : 0x77000000));
      LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
          AndroidUtilities.dp(24), AndroidUtilities.dp(32));
      inner.addView(handle, hlp);

      // Tap row to switch account (no grey selector box)
      inner.setClickable(true);
      inner.setOnClickListener(v -> {
        if (!isDragging) {
          switchToAccount(accId);
        }
      });

      // Drag from handle immediately on touch down
      handle.setOnTouchListener((v, ev) -> {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
          if (rowsContainer.getChildCount() > 1) {
            startDrag(row, ev.getRawY());
            return true;
          }
        }
        return isDragging && draggedRow == row;
      });

      // Long press anywhere on row to drag
      inner.setOnLongClickListener(v -> {
        if (rowsContainer.getChildCount() <= 1) return false;
        startDrag(row, lastRawY);
        return true;
      });

      row.addView(inner, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT
      ));
      return row;
    }

    private String getAccountDisplayName(int accId) {
      try {
        TLRPC.User u = UserConfig.getInstance(accId).getCurrentUser();
        if (u != null) {
          String n = UserObject.getUserName(u);
          if (!TextUtils.isEmpty(n)) return n;
        }
      } catch (Throwable ignored) {}
      return "Account " + (accId + 1);
    }

    private void startDrag(View row, float rawY) {
      int count = rowsContainer.getChildCount();
      if (count <= 1 || isDragging) return;
      isDragging = true;
      draggedRow = row;
      dragStartRawY = rawY;
      dragStartScrollY = scrollView.getScrollY();

      dragOrder.clear();
      for (int i = 0; i < count; i++) {
        View ch = rowsContainer.getChildAt(i);
        ch.animate().cancel();
        ch.setTranslationY(0f);
        dragOrder.add(ch);
      }
      draggedOrigIdx = dragOrder.indexOf(row);
      draggedCurIdx = draggedOrigIdx;
      if (draggedOrigIdx < 0) {
        cancelDragCleanup();
        return;
      }

      row.setAlpha(0.92f);
      row.setScaleX(1.02f);
      row.setScaleY(1.02f);
      if (Build.VERSION.SDK_INT >= 21) {
        row.setElevation(AndroidUtilities.dp(8));
      }
      row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
      disallowParentIntercept(true);
    }

    private void disallowParentIntercept(boolean disallow) {
      ViewParent p = scrollView.getParent();
      while (p != null) {
        p.requestDisallowInterceptTouchEvent(disallow);
        p = p.getParent();
      }
      scrollView.requestDisallowInterceptTouchEvent(disallow);
    }

    private void updateDrag(float curRawY) {
      if (!isDragging || draggedRow == null || dragOrder.isEmpty()) return;
      int rowH = AndroidUtilities.dp(ROW_HEIGHT_DP);
      int count = dragOrder.size();

      // Auto-scroll smoothly when near top/bottom edge of capped ScrollView
      int[] svLoc = new int[2];
      scrollView.getLocationOnScreen(svLoc);
      float edge = AndroidUtilities.dp(22);
      if (curRawY < svLoc[1] + edge) {
        scrollView.scrollBy(0, -AndroidUtilities.dp(5));
      } else if (curRawY > svLoc[1] + scrollView.getHeight() - edge) {
        scrollView.scrollBy(0, AndroidUtilities.dp(5));
      }

      float scrollDelta = scrollView.getScrollY() - dragStartScrollY;
      float rawDelta = (curRawY - dragStartRawY) + scrollDelta;

      // Clamp dragged row inside container bounds so it never flies outside the card!
      float minDy = -draggedOrigIdx * rowH;
      float maxDy = (count - 1 - draggedOrigIdx) * rowH;
      float clampedDy = Math.max(minDy, Math.min(maxDy, rawDelta));
      draggedRow.setTranslationY(clampedDy);

      // Compute exact target visual slot index without mutating LinearLayout children!
      int newIdx = draggedOrigIdx + Math.round(clampedDy / rowH);
      if (newIdx < 0) newIdx = 0;
      if (newIdx >= count) newIdx = count - 1;

      if (newIdx != draggedCurIdx) {
        dragOrder.remove(draggedCurIdx);
        dragOrder.add(newIdx, draggedRow);
        draggedCurIdx = newIdx;
        draggedRow.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);

        // Smoothly translate all sibling rows to their new slots
        for (int visualIdx = 0; visualIdx < count; visualIdx++) {
          View ch = dragOrder.get(visualIdx);
          if (ch == draggedRow) continue;
          int origSlot = rowsContainer.indexOfChild(ch);
          float targetTy = (visualIdx - origSlot) * rowH;
          ch.animate().translationY(targetTy).setDuration(110L).start();
        }
      }
    }

    private void cancelDragCleanup() {
      for (int i = 0; i < rowsContainer.getChildCount(); i++) {
        View ch = rowsContainer.getChildAt(i);
        ch.animate().cancel();
        ch.setTranslationY(0f);
        ch.setAlpha(1f);
        ch.setScaleX(1f);
        ch.setScaleY(1f);
        if (Build.VERSION.SDK_INT >= 21) {
          ch.setElevation(0f);
        }
      }
      isDragging = false;
      draggedRow = null;
      dragOrder.clear();
      draggedOrigIdx = -1;
      draggedCurIdx = -1;
      disallowParentIntercept(false);
    }

    private void finishDrag() {
      if (!isDragging) return;
      List<Integer> newOrder = new ArrayList<>();
      for (int i = 0; i < dragOrder.size(); i++) {
        Object tag = dragOrder.get(i).getTag();
        if (tag instanceof Integer) {
          newOrder.add((Integer) tag);
        }
      }
      boolean orderChanged = (draggedCurIdx != draggedOrigIdx && !newOrder.isEmpty());
      cancelDragCleanup();
      if (orderChanged) {
        DrgPluginManager.saveAccountOrder(newOrder);
        reloadAccounts(true);
      }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
      int act = ev.getActionMasked();
      if (act == MotionEvent.ACTION_DOWN) {
        lastRawY = ev.getRawY();
      } else if (act == MotionEvent.ACTION_MOVE && !isDragging) {
        lastRawY = ev.getRawY();
      }
      if (isDragging && draggedRow != null) {
        if (act == MotionEvent.ACTION_MOVE) {
          updateDrag(ev.getRawY());
          return true;
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          finishDrag();
          return true;
        }
      }
      return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      ACTIVE_CARDS.add(this);
      reloadAccounts(false);
    }

    @Override
    protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      if (isDragging) {
        cancelDragCleanup();
      }
      ACTIVE_CARDS.remove(this);
    }
  }

  private static final class CappedScrollView extends ScrollView {
    private final int maxHeightPx;
    private boolean hasOverflow = false;
    private float downY = 0f;

    CappedScrollView(Context ctx, int maxHeightPx) {
      super(ctx);
      this.maxHeightPx = maxHeightPx;
    }

    void setHasOverflow(boolean overflow) {
      this.hasOverflow = overflow;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
      if (maxHeightPx > 0) {
        int capped = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST);
        int origMode = MeasureSpec.getMode(heightMeasureSpec);
        int origSize = MeasureSpec.getSize(heightMeasureSpec);
        if (origMode == MeasureSpec.UNSPECIFIED || origSize > maxHeightPx) {
          heightMeasureSpec = capped;
        }
      }
      super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void setParentDisallow(boolean disallow) {
      ViewParent p = getParent();
      while (p != null) {
        p.requestDisallowInterceptTouchEvent(disallow);
        p = p.getParent();
      }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
      if (hasOverflow) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
          downY = ev.getY();
        } else if (act == MotionEvent.ACTION_MOVE) {
          float dy = ev.getY() - downY;
          if (Math.abs(dy) > 4f) {
            int dir = dy < 0 ? 1 : -1;
            setParentDisallow(canScrollVertically(dir));
          }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          setParentDisallow(false);
        }
      }
      return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
      if (hasOverflow) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
          downY = ev.getY();
        } else if (act == MotionEvent.ACTION_MOVE) {
          float dy = ev.getY() - downY;
          if (Math.abs(dy) > 4f) {
            int dir = dy < 0 ? 1 : -1;
            setParentDisallow(canScrollVertically(dir));
          }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          setParentDisallow(false);
        }
      }
      return super.onTouchEvent(ev);
    }
  }

  private static final class ChevronView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean expanded = true;

    ChevronView(Context ctx) {
      super(ctx);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(AndroidUtilities.dpf2(2f));
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
    }

    void setExpanded(boolean exp) {
      this.expanded = exp;
      invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
      float w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      p.setColor(Theme.isCurrentThemeDark() ? 0xCCFFFFFF : 0x99000000);
      float cx = w * 0.5f, cy = h * 0.5f;
      float dx = AndroidUtilities.dpf2(5.5f);
      float dy = AndroidUtilities.dpf2(3.0f);
      path.reset();
      if (expanded) {
        path.moveTo(cx - dx, cy + dy);
        path.lineTo(cx, cy - dy);
        path.lineTo(cx + dx, cy + dy);
      } else {
        path.moveTo(cx - dx, cy - dy);
        path.lineTo(cx, cy + dy);
        path.lineTo(cx + dx, cy - dy);
      }
      c.drawPath(path, p);
    }
  }

  private static final class GripDotsDrawable extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    GripDotsDrawable(int color) {
      p.setStyle(Paint.Style.FILL);
      p.setColor(color);
    }

    @Override
    public void draw(Canvas c) {
      Rect b = getBounds();
      float cx = b.exactCenterX();
      float cy = b.exactCenterY();
      float r = AndroidUtilities.dpf2(1.65f);
      float dx = AndroidUtilities.dpf2(2.8f);
      float dy = AndroidUtilities.dpf2(4.6f);
      for (int ry = -1; ry <= 1; ry++) {
        c.drawCircle(cx - dx, cy + ry * dy, r, p);
        c.drawCircle(cx + dx, cy + ry * dy, r, p);
      }
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  private static final class CheckIconDrawable extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    CheckIconDrawable(int color) {
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(AndroidUtilities.dpf2(2f));
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
      p.setColor(color);
    }

    @Override
    public void draw(Canvas c) {
      Rect b = getBounds();
      float w = b.width(), h = b.height();
      float ox = b.left, oy = b.top;
      path.reset();
      path.moveTo(ox + w * 0.2f, oy + h * 0.52f);
      path.lineTo(ox + w * 0.42f, oy + h * 0.74f);
      path.lineTo(ox + w * 0.82f, oy + h * 0.28f);
      c.drawPath(path, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  private static final class AddAccountIconDrawable extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    AddAccountIconDrawable() {
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(AndroidUtilities.dpf2(1.75f));
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public void draw(Canvas c) {
      Rect b = getBounds();
      float w = b.width(), h = b.height();
      float ox = b.left, oy = b.top;
      p.setColor(Theme.isCurrentThemeDark() ? ACCENT_BLUE : ACCENT_BLUE_LIGHT);
      float cx = ox + w * 0.46f, cy = oy + h * 0.5f;
      float r = Math.min(w, h) * 0.4f;
      c.drawCircle(cx, cy, r, p);
      c.drawCircle(cx, cy - r * 0.22f, r * 0.28f, p);
      RectF sh = new RectF(cx - r * 0.52f, cy + r * 0.12f, cx + r * 0.52f, cy + r * 0.82f);
      c.drawArc(sh, 195f, 150f, false, p);
      float px = ox + w * 0.80f, py = oy + h * 0.72f, pr = w * 0.13f;
      c.drawLine(px - pr, py, px + pr, py, p);
      c.drawLine(px, py - pr, px, py + pr, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }
}
