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
    AccountsCard card = new AccountsCard(context, fragment);
    outer.addView(card, new FrameLayout.LayoutParams(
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
      card.reloadAccounts();
    }
  }

  public static void refreshAllActive() {
    DrgPluginManager.H.post(() -> {
      try {
        List<AccountsCard> copy = new ArrayList<>(ACTIVE_CARDS);
        for (AccountsCard card : copy) {
          if (card != null && card.isAttachedToWindow()) {
            card.reloadAccounts();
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

  private static final class AccountsCard extends LinearLayout {
    private WeakReference<BaseFragment> fragRef;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baseRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private SweepGradient grad;
    private float lastCx = -1f, lastCy = -1f;
    private boolean animScheduled = false;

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
    private final List<View> toggleViews = new ArrayList<>();
    private boolean isDragging = false;
    private View draggedRow = null;
    private float dragStartRawY = 0f;
    private float lastRawY = 0f;
    private final int touchSlop;

    AccountsCard(Context ctx, BaseFragment fragment) {
      super(ctx);
      this.fragRef = new WeakReference<>(fragment);
      this.expanded = isExpanded(ctx);
      this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();

      setOrientation(VERTICAL);
      setWillNotDraw(false);
      setClipChildren(false);
      setClipToPadding(false);

      fillPaint.setStyle(Paint.Style.FILL);
      baseRimPaint.setStyle(Paint.Style.STROKE);
      baseRimPaint.setStrokeWidth(AndroidUtilities.dpf2(0.8f));
      glowRimPaint.setStyle(Paint.Style.STROKE);
      glowRimPaint.setStrokeWidth(AndroidUtilities.dpf2(2.3f));

      // Header row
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
      headerRow.setBackground(Theme.createSelectorDrawable(
          Theme.isCurrentThemeDark() ? 0x1AFFFFFF : 0x10000000, 2));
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

      // Add Account bottom button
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
      addRow.setBackground(Theme.createSelectorDrawable(
          Theme.isCurrentThemeDark() ? 0x1AFFFFFF : 0x10000000, 2));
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
      reloadAccounts();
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
        reloadAccounts();
      }
      invalidate();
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
          postDelayed(this::reloadAccounts, 120L);
        }
      } catch (Throwable ignored) {}
    }

    private void applyThemeColors() {
      boolean dark = Theme.isCurrentThemeDark();
      fillPaint.setColor(dark ? 0xE60C1119 : 0xF5F6F8FC);
      baseRimPaint.setColor(dark ? 0x334080FF : 0x262563EB);
      titleView.setTextColor(dark ? 0xFFFFFFFF : 0xFF111827);
      titleView.setText(DrgLang.get("prof_accounts"));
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

    void reloadAccounts() {
      if (isDragging) return;
      try {
        applyThemeColors();
        List<Integer> accIds = DrgPluginManager.getSortedActiveAccounts();
        int sel = UserConfig.selectedAccount;

        rebuildHeaderAvatars(accIds);
        addLabel.setText(DrgPluginManager.formatAddAccountLabel(null));

        rowsContainer.removeAllViews();
        toggleViews.clear();

        boolean dark = Theme.isCurrentThemeDark();
        int rowH = AndroidUtilities.dp(ROW_HEIGHT_DP);
        boolean canScroll = accIds.size() > MAX_VISIBLE_ROWS;
        scrollView.setScrollbarFadingEnabled(!canScroll);
        scrollView.setAllowInterceptLock(canScroll);

        for (int i = 0; i < accIds.size(); i++) {
          final int accId = accIds.get(i);
          final boolean isSelected = (accId == sel);

          final FrameLayout row = buildAccountRow(accId, isSelected, dark, rowH);
          rowsContainer.addView(row, new LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, rowH));
        }

        if (expanded) {
          bodyContainer.setVisibility(VISIBLE);
        } else {
          bodyContainer.setVisibility(GONE);
        }
        invalidate();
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
        inner.setBackground(Theme.createSelectorDrawable(
            dark ? 0x16FFFFFF : 0x0E000000, 2));
      }

      // Avatar
      int avSize = AndroidUtilities.dp(32);
      BackupImageView biv = createAccountAvatarView(getContext(), accId, avSize);
      LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(avSize, avSize);
      blp.rightMargin = AndroidUtilities.dp(10);
      inner.addView(biv, blp);

      // Name + active checkmark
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
          for (View tv : toggleViews) {
            tv.invalidate();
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

      // Tap row to switch account
      inner.setClickable(true);
      inner.setOnClickListener(v -> {
        if (!isDragging) {
          switchToAccount(accId);
        }
      });

      // Drag from handle immediately
      handle.setOnTouchListener((v, ev) -> handleRowDragTouch(row, ev, true, rowH));

      // Long press on row to drag
      inner.setOnLongClickListener(v -> {
        if (rowsContainer.getChildCount() <= 1) return false;
        startDrag(row, lastRawY);
        return true;
      });
      inner.setOnTouchListener((v, ev) -> {
        if (isDragging && draggedRow == row) {
          return handleRowDragTouch(row, ev, false, rowH);
        }
        return false;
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
      if (rowsContainer.getChildCount() <= 1) return;
      isDragging = true;
      draggedRow = row;
      if (rawY >= 0f) {
        dragStartRawY = rawY;
      }
      row.setAlpha(0.88f);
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

    private boolean handleRowDragTouch(View row, MotionEvent ev, boolean fromHandle, int rowH) {
      int act = ev.getActionMasked();
      if (act == MotionEvent.ACTION_DOWN) {
        dragStartRawY = ev.getRawY();
        if (fromHandle && rowsContainer.getChildCount() > 1) {
          disallowParentIntercept(true);
          startDrag(row, ev.getRawY());
          return true;
        }
        return false;
      }
      // Long press should stay glued where finger currently is
      float curY = ev.getRawY();
      if (act == MotionEvent.ACTION_MOVE) {
        if (!isDragging && fromHandle && Math.abs(curY - dragStartRawY) > touchSlop) {
          startDrag(row, curY);
        }
        if (isDragging && draggedRow == row) {
          float dy = curY - dragStartRawY;
          row.setTranslationY(dy);

          int idx = rowsContainer.indexOfChild(row);
          int count = rowsContainer.getChildCount();
          if (idx > 0 && dy < -rowH * 0.5f) {
            rowsContainer.removeViewAt(idx);
            rowsContainer.addView(row, idx - 1);
            dragStartRawY -= rowH;
            row.setTranslationY(ev.getRawY() - dragStartRawY);
            row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          } else if (idx >= 0 && idx < count - 1 && dy > rowH * 0.5f) {
            rowsContainer.removeViewAt(idx);
            rowsContainer.addView(row, idx + 1);
            dragStartRawY += rowH;
            row.setTranslationY(ev.getRawY() - dragStartRawY);
            row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          }

          // Auto-scroll inside capped ScrollView when dragging near edges
          int[] svLoc = new int[2];
          scrollView.getLocationOnScreen(svLoc);
          float edge = AndroidUtilities.dp(24);
          if (ev.getRawY() < svLoc[1] + edge) {
            scrollView.scrollBy(0, -AndroidUtilities.dp(6));
          } else if (ev.getRawY() > svLoc[1] + scrollView.getHeight() - edge) {
            scrollView.scrollBy(0, AndroidUtilities.dp(6));
          }
          return true;
        }
      }
      if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
        if (isDragging && draggedRow == row) {
          finishDrag(row);
          return true;
        }
      }
      return false;
    }

    private void finishDrag(View row) {
      row.setTranslationY(0f);
      row.setAlpha(1f);
      row.setScaleX(1f);
      row.setScaleY(1f);
      if (Build.VERSION.SDK_INT >= 21) {
        row.setElevation(0f);
      }
      isDragging = false;
      draggedRow = null;
      disallowParentIntercept(false);

      List<Integer> newOrder = new ArrayList<>();
      for (int i = 0; i < rowsContainer.getChildCount(); i++) {
        Object tag = rowsContainer.getChildAt(i).getTag();
        if (tag instanceof Integer) {
          newOrder.add((Integer) tag);
        }
      }
      if (!newOrder.isEmpty()) {
        DrgPluginManager.saveAccountOrder(newOrder);
        rebuildHeaderAvatars(newOrder);
      }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
      int act = ev.getActionMasked();
      if (act == MotionEvent.ACTION_DOWN) {
        lastRawY = ev.getRawY();
      } else if (isDragging && draggedRow != null) {
        if (act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          handleRowDragTouch(draggedRow, ev, false, AndroidUtilities.dp(ROW_HEIGHT_DP));
          return true;
        }
      }
      return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      ACTIVE_CARDS.add(this);
      reloadAccounts();
      scheduleAnim();
    }

    @Override
    protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      ACTIVE_CARDS.remove(this);
      animScheduled = false;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
      super.onWindowVisibilityChanged(visibility);
      if (visibility == VISIBLE && isAttachedToWindow()) {
        reloadAccounts();
        scheduleAnim();
      }
    }

    private void scheduleAnim() {
      if (animScheduled || !isAttachedToWindow()) return;
      animScheduled = true;
      postDelayed(() -> {
        animScheduled = false;
        if (isAttachedToWindow() && getWindowVisibility() == VISIBLE && isShown()) {
          invalidate();
          scheduleAnim();
        }
      }, 32L);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
      float w = getWidth();
      float h = getHeight();
      if (w > 0 && h > 0) {
        float ins = AndroidUtilities.dpf2(1.4f);
        rf.set(ins, ins, w - ins, h - ins);
        float rad = AndroidUtilities.dpf2(CARD_RADIUS_DP);

        boolean dark = Theme.isCurrentThemeDark();
        fillPaint.setColor(dark ? 0xE60C1119 : 0xF5F6F8FC);
        canvas.drawRoundRect(rf, rad, rad, fillPaint);

        super.dispatchDraw(canvas);

        // Faint static rim so the dark part of the SweepGradient stays framed
        baseRimPaint.setColor(dark ? 0x383B82F6 : 0x262563EB);
        canvas.drawRoundRect(rf, rad, rad, baseRimPaint);

        // Shimmering SweepGradient border matching bottom chat input box (DrgEffects.DEEP_BLUE_COLORS)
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
        return;
      }
      super.dispatchDraw(canvas);
    }
  }

  private static final class CappedScrollView extends ScrollView {
    private final int maxHeightPx;
    private boolean allowInterceptLock = false;

    CappedScrollView(Context ctx, int maxHeightPx) {
      super(ctx);
      this.maxHeightPx = maxHeightPx;
    }

    void setAllowInterceptLock(boolean lock) {
      this.allowInterceptLock = lock;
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

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
      if (allowInterceptLock) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
          ViewParent p = getParent();
          while (p != null) {
            p.requestDisallowInterceptTouchEvent(true);
            p = p.getParent();
          }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          ViewParent p = getParent();
          while (p != null) {
            p.requestDisallowInterceptTouchEvent(false);
            p = p.getParent();
          }
        }
      }
      return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
      if (allowInterceptLock) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
          ViewParent p = getParent();
          while (p != null) {
            p.requestDisallowInterceptTouchEvent(true);
            p = p.getParent();
          }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
          ViewParent p = getParent();
          while (p != null) {
            p.requestDisallowInterceptTouchEvent(false);
            p = p.getParent();
          }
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
      // Outer circle
      float cx = ox + w * 0.46f, cy = oy + h * 0.5f;
      float r = Math.min(w, h) * 0.4f;
      c.drawCircle(cx, cy, r, p);
      // Head
      c.drawCircle(cx, cy - r * 0.22f, r * 0.28f, p);
      // Shoulders arc
      RectF sh = new RectF(cx - r * 0.52f, cy + r * 0.12f, cx + r * 0.52f, cy + r * 0.82f);
      c.drawArc(sh, 195f, 150f, false, p);
      // Small plus badge at bottom-right
      float px = ox + w * 0.80f, py = oy + h * 0.72f, pr = w * 0.13f;
      c.drawLine(px - pr, py, px + pr, py, p);
      c.drawLine(px, py - pr, px, py + pr, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }
}
