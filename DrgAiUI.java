package org.telegram.messenger;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.LaunchActivity;
import java.util.ArrayList;
import java.util.Locale;

public class DrgAiUI {
  private static final String TAG_OVERLAY = "drg_ai_cloud_overlay";
  private static final int REQ_AUDIO_PERM = 9188;

  private static ViewGroup activeHost = null;
  private static FrameLayout activeRoot = null;
  private static TextView statusTv = null;
  private static TextView subTv = null;
  private static EditText inputEt = null;
  private static LinearLayout inputRow = null;
  private static LinearLayout displayRow = null;
  private static ImageView modeBtn = null;
  private static ImageView closeBtn = null;
  private static SpeechRecognizer speech = null;
  private static boolean typingMode = false;
  private static boolean listening = false;
  private static int dlPct = -1;
  private static int currentState = 0; // 0=idle/listen, 1=thinking/acting, 2=download, 3=done
  private static float voiceLevel = 0f;

  private static Activity getActivity(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return (Activity) ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) return LaunchActivity.instance;
    return null;
  }

  private static String speechLocaleTag() {
    String l = DrgLang.lang();
    if (l.startsWith("uk") || l.startsWith("ua")) return "uk-UA";
    if (l.startsWith("ru")) return "ru-RU";
    if (l.startsWith("de")) return "de-DE";
    if (l.startsWith("fr")) return "fr-FR";
    if (l.startsWith("es")) return "es-ES";
    if (l.startsWith("pl")) return "pl-PL";
    if (l.startsWith("tr")) return "tr-TR";
    if (l.startsWith("it")) return "it-IT";
    if (l.startsWith("pt")) return "pt-BR";
    return "en-US";
  }

  public static void onAiButtonClicked(final Context ctx) {
    if (DrgAiEngine.isDownloading()) {
      ensureOverlay(ctx);
      currentState = 2;
      setCloudText(DrgLang.get("ai_downloading"), DrgAiEngine.getDeviceProfileSummary(ctx));
      return;
    }
    if (!DrgAiEngine.isModelDownloaded(ctx)) {
      startModelDownloadFlow(ctx);
      return;
    }
    openVoiceFirst(ctx);
  }

  public static void openManageDialog(final Context ctx) {
    final Activity act = getActivity(ctx);
    if (act == null) return;
    boolean ready = DrgAiEngine.isModelDownloaded(act);
    String prof = DrgAiEngine.getDeviceProfileSummary(act);
    AlertDialog.Builder b = new AlertDialog.Builder(act);
    b.setTitle(DrgLang.get("pl_ai"));
    b.setMessage("Qwen3-4B-Instruct-2507 (Q4_K_M, ~2.33 GB)\n" + prof);
    if (ready) {
      b.setPositiveButton(DrgLang.get("ai_launch"), (d, w) -> openVoiceFirst(act));
      b.setNeutralButton(DrgLang.get("ai_delete_model"), (d, w) -> {
        DrgAiEngine.deleteModel(act);
        DrgPluginManager.toast(DrgLang.get("ai_deleted"));
      });
    } else {
      b.setPositiveButton(DrgLang.get("ai_download_btn"), (d, w) -> startModelDownloadFlow(act));
    }
    b.setNegativeButton(DrgPluginManager.tgStr("Close", "Закрити", "Закрыть", "Close"), null);
    b.show();
  }

  private static void startModelDownloadFlow(final Context ctx) {
    ensureOverlay(ctx);
    currentState = 2;
    dlPct = 0;
    setTypingMode(false);
    setCloudText(DrgLang.get("ai_downloading") + " 0%", "Qwen3-4B-Instruct-2507 • 2.33 GB");
    DrgAiEngine.startDownload(ctx, new DrgAiEngine.DownloadListener() {
      @Override
      public void onProgress(int percent, long downloadedBytes, long totalBytes, double mbPerSec) {
        dlPct = percent;
        double dGb = downloadedBytes / (1024.0 * 1024.0 * 1024.0);
        double tGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
        String title = DrgLang.get("ai_downloading") + " " + percent + "%";
        String sub = String.format(Locale.US, "%.2f / %.2f GB • %.1f MB/s", dGb, tGb, mbPerSec);
        setCloudText(title, sub);
      }

      @Override
      public void onDone(java.io.File modelFile) {
        dlPct = -1;
        DrgPluginManager.toast(DrgLang.get("ai_dl_done"));
        openVoiceFirst(ctx);
      }

      @Override
      public void onError(String message) {
        dlPct = -1;
        currentState = 3;
        setCloudText(DrgLang.get("ai_dl_err"), message != null ? message : "");
      }

      @Override
      public void onCancelled() {
        dlPct = -1;
        dismissOverlay();
      }
    });
  }

  public static void openVoiceFirst(final Context ctx) {
    Activity act = getActivity(ctx);
    if (act == null) return;
    ensureOverlay(act);
    setTypingMode(false);
    currentState = 0;
    setCloudText(DrgLang.get("ai_listening"), DrgLang.get("ai_voice_hint"));

    if (Build.VERSION.SDK_INT >= 23 && act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      try {
        act.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
      } catch (Throwable ignored) {}
      setCloudText(DrgLang.get("ai_need_mic"), "");
      return;
    }
    startListening(act);
  }

  public static void onRequestPermissionsResult(Activity act, int requestCode, int[] grantResults) {
    if (requestCode == REQ_AUDIO_PERM && grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
      if (activeRoot != null) startListening(act);
    }
  }

  private static void stopListening() {
    listening = false;
    voiceLevel = 0f;
    try {
      if (speech != null) {
        speech.cancel();
        speech.destroy();
        speech = null;
      }
    } catch (Throwable ignored) {}
  }

  private static void startListening(final Activity act) {
    stopListening();
    if (!SpeechRecognizer.isRecognitionAvailable(act)) {
      setTypingMode(true);
      setCloudText(DrgLang.get("ai_no_stt"), "");
      return;
    }
    try {
      speech = SpeechRecognizer.createSpeechRecognizer(act);
      speech.setRecognitionListener(new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {
          listening = true;
          currentState = 0;
          setCloudText(DrgLang.get("ai_listening"), "");
        }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsdB) {
          voiceLevel = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 10f));
        }
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {
          listening = false;
          voiceLevel = 0f;
        }
        @Override public void onError(int error) {
          listening = false;
          voiceLevel = 0f;
          if (!typingMode && !DrgAiAgent.isRunning() && activeRoot != null) {
            setCloudText(DrgLang.get("ai_tap_mic_retry"), "");
          }
        }
        @Override public void onResults(Bundle results) {
          listening = false;
          voiceLevel = 0f;
          ArrayList<String> matches = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
          String cmd = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
          if (!cmd.trim().isEmpty()) {
            submitCommand(act, cmd.trim());
          }
        }
        @Override public void onPartialResults(Bundle partialResults) {
          ArrayList<String> matches = partialResults != null ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
          if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).isEmpty()) {
            setCloudText(matches.get(0), DrgLang.get("ai_listening"));
          }
        }
        @Override public void onEvent(int eventType, Bundle params) {}
      });
      Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
      it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
      it.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
      it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocaleTag());
      it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
      speech.startListening(it);
    } catch (Throwable t) {
      setTypingMode(true);
    }
  }

  private static void submitCommand(final Context ctx, final String cmd) {
    stopListening();
    setTypingMode(false);
    currentState = 1;
    setCloudText(DrgLang.get("ai_thinking"), cmd);

    DrgAiAgent.runCommand(ctx, UserConfig.selectedAccount, cmd, new DrgAiAgent.AgentListener() {
      @Override public void onThoughtStream(String thought) {
        currentState = 1;
        setCloudText(thought, DrgLang.get("ai_thinking"));
      }
      @Override public void onStatus(String status) {
        currentState = 1;
        setCloudText(status, cmd);
      }
      @Override public void onClarify(String question) {
        currentState = 0;
        setCloudText(question, DrgLang.get("ai_voice_hint"));
      }
      @Override public void onFinished(String summary) {
        currentState = 3;
        setCloudText(summary, "");
        DrgPluginManager.H.postDelayed(() -> {
          if (currentState == 3 && !listening && !typingMode && !DrgAiAgent.isRunning()) {
            dismissOverlay();
          }
        }, 2600L);
      }
      @Override public void onError(String err) {
        currentState = 3;
        setCloudText(DrgLang.get("ai_dl_err"), err);
      }
    });
  }

  private static void setCloudText(final String primary, final String secondary) {
    AndroidUtilities.runOnUIThread(() -> {
      if (statusTv != null) statusTv.setText(primary != null ? primary : "");
      if (subTv != null) {
        if (secondary == null || secondary.isEmpty()) {
          subTv.setVisibility(View.GONE);
        } else {
          subTv.setText(secondary);
          subTv.setVisibility(View.VISIBLE);
        }
      }
    });
  }

  private static void setTypingMode(boolean typing) {
    typingMode = typing;
    if (displayRow != null) displayRow.setVisibility(typing ? View.GONE : View.VISIBLE);
    if (inputRow != null) inputRow.setVisibility(typing ? View.VISIBLE : View.GONE);
    if (modeBtn != null) {
      modeBtn.setImageDrawable(DrgIcons.makeSvg(typing ? DrgIcons.MIC : DrgIcons.KEYBOARD, 0xFF14181F));
    }
    if (typing && inputEt != null) {
      stopListening();
      inputEt.setText("");
      inputEt.requestFocus();
      inputEt.post(() -> AndroidUtilities.showKeyboard(inputEt));
    } else if (inputEt != null) {
      AndroidUtilities.hideKeyboard(inputEt);
    }
  }

  public static void onAppExit() {
    if (DrgAiEngine.isDownloading()) {
      removeOverlayViewsOnly();
      return;
    }
    dismissOverlay();
  }

  private static void removeOverlayViewsOnly() {
    stopListening();
    DrgAiAgent.abort();
    AndroidUtilities.runOnUIThread(() -> {
      try {
        if (activeHost != null && activeRoot != null) {
          activeHost.removeView(activeRoot);
        }
      } catch (Throwable ignored) {}
      activeRoot = null;
      activeHost = null;
      statusTv = null;
      subTv = null;
      inputEt = null;
      inputRow = null;
      displayRow = null;
      modeBtn = null;
      closeBtn = null;
    });
  }

  public static void dismissOverlay() {
    if (DrgAiEngine.isDownloading()) {
      DrgAiEngine.cancelDownload();
    }
    removeOverlayViewsOnly();
  }

  private static void ensureOverlay(final Context ctx) {
    final Activity act = getActivity(ctx);
    if (act == null || !(act.getWindow().getDecorView() instanceof ViewGroup)) return;
    final ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
    if (activeRoot != null && activeHost == decor && activeRoot.isAttachedToWindow()) {
      activeRoot.bringToFront();
      return;
    }
    View old = decor.findViewWithTag(TAG_OVERLAY);
    if (old != null) decor.removeView(old);

    activeHost = decor;
    final FrameLayout root = new FrameLayout(act);
    root.setTag(TAG_OVERLAY);
    activeRoot = root;

    LinearLayout bar = new LinearLayout(act);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);

    // Main Gemini-style glowing animated cloud/pill
    final FrameLayout cloud = new FrameLayout(act);
    cloud.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
    final Drawable geminiBg = new Drawable() {
      private final Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Paint progP = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final RectF rf = new RectF();
      private final Path clip = new Path();
      private boolean ticked = false;

      private final Runnable ticker = new Runnable() {
        @Override public void run() {
          ticked = false;
          if (!cloud.isAttachedToWindow()) return;
          invalidateSelf();
          ticked = true;
          cloud.postDelayed(this, 24L);
        }
      };

      @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float ins = AndroidUtilities.dpf2(2f);
        rf.set(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins);
        float rad = Math.min(AndroidUtilities.dp(26), rf.height() * 0.5f);
        long now = SystemClock.uptimeMillis();

        // Dark frosted Gemini cloud fill
        bgP.setStyle(Paint.Style.FILL);
        bgP.setColor(0xF20D1420);
        c.drawRoundRect(rf, rad, rad, bgP);

        // Optional download fill sheen
        if (dlPct >= 0) {
          clip.reset();
          clip.addRoundRect(rf, rad, rad, Path.Direction.CW);
          c.save();
          c.clipPath(clip);
          float fw = rf.width() * (Math.max(0, Math.min(100, dlPct)) / 100f);
          progP.setShader(new LinearGradient(rf.left, 0f, Math.max(rf.left + 2f, rf.left + fw), 0f,
              new int[]{0x551D4ED8, 0x778B5CF6, 0x6638BDF8}, null, Shader.TileMode.CLAMP));
          c.drawRect(rf.left, rf.top, rf.left + fw, rf.bottom, progP);
          c.restore();
        }

        // Animated sweeping Gemini glow border
        float shift = ((now % 2400L) / 2400f) * rf.width() * 2f - rf.width();
        int[] cols = currentState == 3
            ? new int[]{0xFF10B981, 0xFF38BDF8, 0xFF34D399, 0xFF10B981}
            : new int[]{0xFF38BDF8, 0xFF3B82F6, 0xFF8B5CF6, 0xFFEC4899, 0xFF38BDF8};
        glowP.setStyle(Paint.Style.STROKE);
        glowP.setStrokeWidth(AndroidUtilities.dpf2(2.2f + (listening ? voiceLevel * 2.2f : 0.4f)));
        glowP.setShader(new LinearGradient(rf.left + shift, rf.top, rf.left + shift + rf.width() * 1.6f, rf.bottom,
            cols, null, Shader.TileMode.MIRROR));
        c.drawRoundRect(rf, rad, rad, glowP);

        if (!ticked && cloud.isAttachedToWindow()) {
          ticked = true;
          cloud.postDelayed(ticker, 24L);
        }
      }
      @Override public void setAlpha(int a) {}
      @Override public void setColorFilter(ColorFilter cf) {}
      @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    };
    cloud.setBackground(geminiBg);
    if (Build.VERSION.SDK_INT >= 21) cloud.setElevation(AndroidUtilities.dp(14));

    // Display mode row (spark icon + streaming thought/transcript + close)
    displayRow = new LinearLayout(act);
    displayRow.setOrientation(LinearLayout.HORIZONTAL);
    displayRow.setGravity(Gravity.CENTER_VERTICAL);

    ImageView spark = new ImageView(act);
    spark.setImageDrawable(DrgIcons.makeSvg(DrgIcons.AI_SPARK, 0xFF60A5FA));
    displayRow.addView(spark, new LinearLayout.LayoutParams(AndroidUtilities.dp(22), AndroidUtilities.dp(22)));

    LinearLayout txtCol = new LinearLayout(act);
    txtCol.setOrientation(LinearLayout.VERTICAL);
    statusTv = new TextView(act);
    statusTv.setTextColor(0xFFFFFFFF);
    statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    statusTv.setTypeface(DrgStyle.fontMedium());
    statusTv.setMaxLines(3);
    statusTv.setEllipsize(TextUtils.TruncateAt.END);
    txtCol.addView(statusTv);

    subTv = new TextView(act);
    subTv.setTextColor(0xB3CBD5E1);
    subTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
    subTv.setMaxLines(1);
    subTv.setEllipsize(TextUtils.TruncateAt.END);
    subTv.setVisibility(View.GONE);
    txtCol.addView(subTv);

    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
    tlp.leftMargin = AndroidUtilities.dp(10);
    tlp.rightMargin = AndroidUtilities.dp(6);
    displayRow.addView(txtCol, tlp);

    closeBtn = new ImageView(act);
    closeBtn.setImageResource(R.drawable.ic_close_white);
    closeBtn.setAlpha(0.8f);
    closeBtn.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(6), AndroidUtilities.dp(6), AndroidUtilities.dp(6));
    closeBtn.setOnClickListener(v -> dismissOverlay());
    displayRow.addView(closeBtn, new LinearLayout.LayoutParams(AndroidUtilities.dp(32), AndroidUtilities.dp(32)));

    cloud.addView(displayRow, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));

    // Inline typing row (hidden initially because voice starts first!)
    inputRow = new LinearLayout(act);
    inputRow.setOrientation(LinearLayout.HORIZONTAL);
    inputRow.setGravity(Gravity.CENTER_VERTICAL);
    inputRow.setVisibility(View.GONE);

    inputEt = new EditText(act);
    inputEt.setBackground(null);
    inputEt.setHint(DrgLang.get("ai_type_hint"));
    inputEt.setHintTextColor(0x99CBD5E1);
    inputEt.setTextColor(0xFFFFFFFF);
    inputEt.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    inputEt.setSingleLine(true);
    inputEt.setImeOptions(EditorInfo.IME_ACTION_SEND);
    inputEt.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_SEND || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
        String cmd = inputEt.getText() != null ? inputEt.getText().toString().trim() : "";
        if (!cmd.isEmpty()) submitCommand(act, cmd);
        return true;
      }
      return false;
    });
    inputRow.addView(inputEt, new LinearLayout.LayoutParams(0, AndroidUtilities.dp(40), 1f));

    ImageView sendBtn = new ImageView(act);
    sendBtn.setImageResource(R.drawable.ic_send);
    sendBtn.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7));
    sendBtn.setOnClickListener(v -> {
      String cmd = inputEt.getText() != null ? inputEt.getText().toString().trim() : "";
      if (!cmd.isEmpty()) submitCommand(act, cmd);
    });
    inputRow.addView(sendBtn, new LinearLayout.LayoutParams(AndroidUtilities.dp(36), AndroidUtilities.dp(36)));

    ImageView closeInBtn = new ImageView(act);
    closeInBtn.setImageResource(R.drawable.ic_close_white);
    closeInBtn.setAlpha(0.75f);
    closeInBtn.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7));
    closeInBtn.setOnClickListener(v -> dismissOverlay());
    inputRow.addView(closeInBtn, new LinearLayout.LayoutParams(AndroidUtilities.dp(32), AndroidUtilities.dp(32)));

    cloud.addView(inputRow, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));

    // Tap cloud to re-listen when idle
    cloud.setOnClickListener(v -> {
      if (!typingMode && !listening && !DrgAiAgent.isRunning() && !DrgAiEngine.isDownloading() && DrgAiEngine.isModelDownloaded(act)) {
        startListening(act);
      }
    });

    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
    bar.addView(cloud, clp);

    // Circular WHITE keyboard / mic switch button right beside the cloud
    modeBtn = new ImageView(act);
    GradientDrawable wbg = new GradientDrawable();
    wbg.setShape(GradientDrawable.OVAL);
    wbg.setColor(0xFFFFFFFF);
    modeBtn.setBackground(wbg);
    modeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    modeBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
    modeBtn.setImageDrawable(DrgIcons.makeSvg(DrgIcons.KEYBOARD, 0xFF14181F));
    if (Build.VERSION.SDK_INT >= 21) modeBtn.setElevation(AndroidUtilities.dp(12));
    modeBtn.setOnClickListener(v -> {
      if (DrgAiEngine.isDownloading()) return;
      if (!typingMode) {
        setTypingMode(true);
      } else {
        setTypingMode(false);
        startListening(act);
      }
      v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    });
    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(AndroidUtilities.dp(48), AndroidUtilities.dp(48));
    mlp.leftMargin = AndroidUtilities.dp(10);
    bar.addView(modeBtn, mlp);

    final FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    blp.leftMargin = AndroidUtilities.dp(14);
    blp.rightMargin = AndroidUtilities.dp(14);
    final int baseBottom = Math.max(AndroidUtilities.dp(24), AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(16));
    blp.bottomMargin = baseBottom;
    if (Build.VERSION.SDK_INT >= 21) {
      root.setOnApplyWindowInsetsListener((v, insets) -> {
        int b = insets.getSystemWindowInsetBottom();
        if (Build.VERSION.SDK_INT >= 30) {
          b = Math.max(insets.getInsets(android.view.WindowInsets.Type.ime()).bottom,
              insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom);
        }
        blp.bottomMargin = Math.max(baseBottom, b + AndroidUtilities.dp(12));
        bar.setLayoutParams(blp);
        return insets;
      });
    }
    root.addView(bar, blp);

    decor.addView(root, new FrameLayout.LayoutParams(-1, -1));
    root.bringToFront();
  }
}
