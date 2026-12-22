package org.telegram.messenger;

import android.content.Context;
import android.os.Bundle;
import org.json.JSONObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.LaunchActivity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public class DrgAiAgent {
  public interface AgentListener {
    void onThoughtStream(String thought);
    void onStatus(String status);
    void onClarify(String question);
    void onFinished(String summary);
    void onError(String err);
  }

  private static final int MAX_STEPS = 5;
  private static final AtomicBoolean aborted = new AtomicBoolean(false);
  private static final AtomicBoolean running = new AtomicBoolean(false);

  private static final String ACTION_GRAMMAR =
      "root ::= \"{\" ws \"\\\"thought\\\"\" ws \":\" ws string \",\" ws \"\\\"action\\\"\" ws \":\" ws action \",\" ws \"\\\"target\\\"\" ws \":\" ws string \",\" ws \"\\\"text\\\"\" ws \":\" ws string \",\" ws \"\\\"button\\\"\" ws \":\" ws string ws \"}\"\n"
          + "action ::= \"\\\"open_chat\\\"\" | \"\\\"send_message\\\"\" | \"\\\"click_button\\\"\" | \"\\\"read_messages\\\"\" | \"\\\"forward_last\\\"\" | \"\\\"react\\\"\" | \"\\\"search\\\"\" | \"\\\"set_ghost\\\"\" | \"\\\"set_face_blur\\\"\" | \"\\\"done\\\"\" | \"\\\"clarify\\\"\"\n"
          + "string ::= \"\\\"\" ( [^\"\\\\] | \"\\\\\" ([\"\\\\/bfnrt] | \"u\" [0-9a-fA-F]{4}) )* \"\\\"\"\n"
          + "ws ::= [ \\t\\n]*\n";

  public static boolean isRunning() { return running.get(); }

  public static void abort() {
    aborted.set(true);
    DrgAiEngine.abortGeneration();
  }

  public static void runCommand(final Context ctx, final int account, final String userCommand, final AgentListener listener) {
    if (userCommand == null || userCommand.trim().isEmpty()) return;
    final String cmd = userCommand.trim();
    if (tryFastIntent(account, cmd, listener)) {
      return;
    }
    if (!running.compareAndSet(false, true)) {
      if (listener != null) listener.onStatus(DrgLang.get("ai_busy"));
      return;
    }
    aborted.set(false);
    if (listener != null) listener.onStatus(DrgLang.get("ai_loading_model"));

    DrgAiEngine.ensureLoadedAsync(ctx, () -> {
      if (aborted.get()) {
        running.set(false);
        return;
      }
      runStep(account, cmd, 0, new StringBuilder(), listener);
    }, err -> {
      running.set(false);
      if (listener != null) listener.onError(err);
    });
  }

  private static boolean tryFastIntent(final int a, final String rawCmd, final AgentListener listener) {
    try {
      String l = rawCmd.toLowerCase(Locale.ROOT).trim();
      // Ghost mode toggle
      if (l.matches(".*(невидимк|ghost).*")) {
        boolean off = l.matches(".*(вимк|выкл|off|disable|прибер|убер).*");
        boolean on = l.matches(".*(увімк|включ|вкл|on|enable|постав).*");
        if (on || off) {
          boolean val = on && !off;
          if (listener != null) listener.onThoughtStream(DrgPluginManager.tr(
              val ? "Вмикаю режим Невидимки" : "Вимикаю режим Невидимки",
              val ? "Включаю режим Невидимки" : "Выключаю режим Невидимки",
              val ? "Enabling Ghost Mode" : "Disabling Ghost Mode"));
          for (int i = 0; i < 5; i++) DrgPluginManager.sp(a).edit().putBoolean("ghost_" + i, val).apply();
          DrgPluginManager.forceOfflineNow(a);
          if (listener != null) listener.onFinished(DrgLang.get("pl_ghost") + (val ? ": ON" : ": OFF"));
          return true;
        }
      }
      // Face blur toggle
      if (l.matches(".*(блюр|blur|обличч|лиц[оа]).*")) {
        boolean off = l.matches(".*(вимк|выкл|off|disable|прибер|убер).*");
        boolean on = l.matches(".*(увімк|включ|вкл|on|enable|постав).*");
        if (on || off) {
          boolean val = on && !off;
          if (listener != null) listener.onThoughtStream(DrgPluginManager.tr(
              val ? "Вмикаю блюр обличчя" : "Вимикаю блюр обличчя",
              val ? "Включаю блюр лица" : "Выключаю блюр лица",
              val ? "Enabling Face Blur" : "Disabling Face Blur"));
          DrgFaceBlur.setEnabled(val);
          if (listener != null) listener.onFinished(DrgLang.get("pl_faceblur") + (val ? ": ON" : ": OFF"));
          return true;
        }
      }
      // Combined "відкрий <chat> та/і напиши <text>"
      java.util.regex.Matcher mOpenSend = java.util.regex.Pattern.compile(
          "^(?:відкрий|открой|open|зайди в|зайти в)\\s+(.+?)\\s+(?:та|і|и|and|,)?\\s*(?:напиши|надішли|отправь|скажи|send|write)\\s+(.+)$",
          java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(rawCmd);
      if (mOpenSend.find()) {
        String target = mOpenSend.group(1).trim();
        String msg = mOpenSend.group(2).trim();
        long did = resolveDialogId(a, target);
        if (did != 0L && !msg.isEmpty()) {
          if (DrgSecurity.needsUnlock(a, did)) {
            if (listener != null) listener.onClarify(DrgLang.get("lock_manage"));
            return true;
          }
          if (listener != null) listener.onThoughtStream(
              DrgLang.get("ai_act_open") + " " + getDialogTitle(a, did) + " → «" + msg + "»");
          openChatOnScreen(did);
          SendMessagesHelper.getInstance(a).sendMessage(SendMessagesHelper.SendMessageParams.of(msg, did));
          if (listener != null) listener.onFinished(DrgLang.get("ai_act_sent") + ": " + getDialogTitle(a, did));
          return true;
        }
      }
      // Simple "відкрий <chat>"
      java.util.regex.Matcher mOpen = java.util.regex.Pattern.compile(
          "^(?:відкрий|открой|open|зайди в)\\s+(.+)$",
          java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(rawCmd);
      if (mOpen.find() && !l.matches(".*(натис|нажм|кноп|press|click|прочит|read|пересл|forward).*")) {
        long did = resolveDialogId(a, mOpen.group(1).trim());
        if (did != 0L) {
          if (DrgSecurity.needsUnlock(a, did)) {
            if (listener != null) listener.onClarify(DrgLang.get("lock_manage"));
            return true;
          }
          if (listener != null) listener.onThoughtStream(DrgLang.get("ai_act_open") + " " + getDialogTitle(a, did));
          openChatOnScreen(did);
          if (listener != null) listener.onFinished(DrgLang.get("ai_act_open") + " " + getDialogTitle(a, did));
          return true;
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  private static final class DialogCandidate {
    final long dialogId;
    final String title;
    final String username;
    final int score;
    DialogCandidate(long did, String t, String u, int s) {
      this.dialogId = did;
      this.title = t;
      this.username = u != null ? u : "";
      this.score = s;
    }
  }

  private static final class ButtonInfo {
    final int msgId;
    final String text;
    final boolean isInline;
    final byte[] callbackData;
    ButtonInfo(int msgId, String text, boolean isInline, byte[] data) {
      this.msgId = msgId;
      this.text = text;
      this.isInline = isInline;
      this.callbackData = data;
    }
  }

  private static String getDialogTitle(int a, long did) {
    try {
      MessagesController mc = MessagesController.getInstance(a);
      if (did > 0) {
        TLRPC.User u = mc.getUser(did);
        if (u != null) {
          if (u.self) return "Saved Messages";
          String n = ((u.first_name != null ? u.first_name : "") + " " + (u.last_name != null ? u.last_name : "")).trim();
          return n.isEmpty() ? ("ID " + did) : n;
        }
      } else if (did < 0) {
        TLRPC.Chat c = mc.getChat(-did);
        if (c != null && c.title != null && !c.title.isEmpty()) return c.title;
      }
    } catch (Throwable ignored) {}
    return "ID " + did;
  }

  private static String getDialogUsername(int a, long did) {
    try {
      MessagesController mc = MessagesController.getInstance(a);
      if (did > 0) {
        TLRPC.User u = mc.getUser(did);
        if (u != null && u.username != null) return u.username;
      } else if (did < 0) {
        TLRPC.Chat c = mc.getChat(-did);
        if (c != null && c.username != null) return c.username;
      }
    } catch (Throwable ignored) {}
    return "";
  }

  private static List<DialogCandidate> findMatchingDialogs(int a, String query, int limit) {
    List<DialogCandidate> out = new ArrayList<>();
    try {
      String q = query != null ? query.toLowerCase(Locale.ROOT).replace("@", "").trim() : "";
      String[] qTokens = q.isEmpty() ? new String[0] : q.split("[\\s,;:.!?]+");
      MessagesController mc = MessagesController.getInstance(a);
      ArrayList<TLRPC.Dialog> dialogs = mc.getAllDialogs();
      if (dialogs == null) return out;
      for (int i = 0; i < dialogs.size(); i++) {
        TLRPC.Dialog d = dialogs.get(i);
        if (d == null || d instanceof TLRPC.TL_dialogFolder || d.id == 0L) continue;
        String title = getDialogTitle(a, d.id);
        String uname = getDialogUsername(a, d.id);
        String tl = title.toLowerCase(Locale.ROOT);
        String ul = uname.toLowerCase(Locale.ROOT);
        int score = 0;
        if (q.isEmpty()) {
          score = Math.max(1, 200 - i);
        } else {
          if (tl.equals(q) || (!ul.isEmpty() && ul.equals(q))) score += 100;
          else if (tl.contains(q) || (!ul.isEmpty() && ul.contains(q))) score += 60;
          for (String tok : qTokens) {
            if (tok.length() < 2) continue;
            if (tl.contains(tok)) score += 18;
            if (!ul.isEmpty() && ul.contains(tok)) score += 22;
          }
          if (score == 0 && i < 6) score = 1;
        }
        if (score > 0) out.add(new DialogCandidate(d.id, title, uname, score));
      }
      Collections.sort(out, (x, y) -> Integer.compare(y.score, x.score));
      if (out.size() > limit) return out.subList(0, limit);
    } catch (Throwable ignored) {}
    return out;
  }

  private static long resolveDialogId(int a, String target) {
    if (target == null || target.trim().isEmpty()) return DrgPluginManager.lastDialogId;
    String t = target.trim();
    if (t.equalsIgnoreCase("current") || t.equalsIgnoreCase("this")) {
      return DrgPluginManager.lastDialogId;
    }
    if (t.equalsIgnoreCase("saved") || t.equalsIgnoreCase("saved messages")
        || t.contains("обране") || t.contains("збережен") || t.contains("избранн")) {
      return UserConfig.getInstance(a).getClientUserId();
    }
    try {
      if (t.matches("-?\\d{4,}")) return Long.parseLong(t);
    } catch (Throwable ignored) {}
    List<DialogCandidate> hits = findMatchingDialogs(a, t, 3);
    if (!hits.isEmpty() && hits.get(0).score >= 18) {
      return hits.get(0).dialogId;
    }
    return 0L;
  }

  private static List<ButtonInfo> extractButtons(TLRPC.Message m) {
    List<ButtonInfo> list = new ArrayList<>();
    if (m == null || m.reply_markup == null) return list;
    try {
      if (m.reply_markup instanceof TLRPC.TL_replyInlineMarkup) {
        TLRPC.TL_replyInlineMarkup im = (TLRPC.TL_replyInlineMarkup) m.reply_markup;
        if (im.rows != null) {
          for (TL_keyboard.KeyboardInlineButtonRow row : im.rows) {
            if (row == null || row.buttons == null) continue;
            for (TL_keyboard.KeyboardInlineButton btn : row.buttons) {
              if (btn == null || btn.text == null || btn.text.isEmpty()) continue;
              byte[] data = null;
              if (btn.type instanceof TL_keyboard.TL_inlineButtonTypeCallback) {
                data = ((TL_keyboard.TL_inlineButtonTypeCallback) btn.type).data;
              }
              list.add(new ButtonInfo(m.id, btn.text, true, data));
            }
          }
        }
      } else if (m.reply_markup instanceof TLRPC.TL_replyKeyboardMarkup) {
        TLRPC.TL_replyKeyboardMarkup rm = (TLRPC.TL_replyKeyboardMarkup) m.reply_markup;
        if (rm.rows != null) {
          for (TL_keyboard.KeyboardButtonRow row : rm.rows) {
            if (row == null || row.buttons == null) continue;
            for (TL_keyboard.KeyboardButton btn : row.buttons) {
              if (btn == null || btn.text == null || btn.text.isEmpty()) continue;
              list.add(new ButtonInfo(m.id, btn.text, false, null));
            }
          }
        }
      }
    } catch (Throwable ignored) {}
    return list;
  }

  private static String buildPrompt(int a, String userCommand, String historyText) {
    List<DialogCandidate> cands = findMatchingDialogs(a, userCommand, 10);
    StringBuilder chatsSb = new StringBuilder();
    for (int i = 0; i < cands.size(); i++) {
      DialogCandidate c = cands.get(i);
      chatsSb.append("- ").append(c.title);
      if (!c.username.isEmpty()) chatsSb.append(" (@").append(c.username).append(")");
      chatsSb.append(" [id=").append(c.dialogId).append("]\n");
    }

    long curDid = DrgPluginManager.lastDialogId;
    String curInfo = curDid != 0L ? (getDialogTitle(a, curDid) + " [id=" + curDid + "]") : "none";

    String sys =
        "Action-only Telegram controller. Output ONE JSON object ONLY, no markdown:\n"
            + "{\"thought\":\"short thought in user language\",\"action\":\"open_chat|send_message|click_button|read_messages|forward_last|react|search|set_ghost|set_face_blur|done|clarify\",\"target\":\"chat id or name\",\"text\":\"msg/val\",\"button\":\"btn text\"}\n"
            + "Use exact [id=...] from chats list. Never chat conversationally.";

    StringBuilder usr = new StringBuilder();
    usr.append("Cmd: ").append(userCommand).append("\n");
    usr.append("Open: ").append(curInfo).append("\n");
    usr.append("Chats:\n").append(chatsSb.toString());
    if (historyText != null && !historyText.isEmpty()) {
      usr.append("History:\n").append(historyText).append("\n");
    }

    return "<|im_start|>system\n" + sys + "<|im_end|>\n"
        + "<|im_start|>user\n" + usr.toString() + "<|im_end|>\n"
        + "<|im_start|>assistant\n";
  }

  private static String extractLiveThought(String partialJson) {
    int key = partialJson.indexOf("\"thought\"");
    if (key < 0) return "";
    int colon = partialJson.indexOf(':', key + 9);
    if (colon < 0) return "";
    int q1 = partialJson.indexOf('"', colon + 1);
    if (q1 < 0) return "";
    StringBuilder sb = new StringBuilder();
    boolean esc = false;
    for (int i = q1 + 1; i < partialJson.length(); i++) {
      char ch = partialJson.charAt(i);
      if (esc) {
        if (ch == 'n') sb.append(' ');
        else if (ch == '"' || ch == '\\') sb.append(ch);
        esc = false;
      } else if (ch == '\\') {
        esc = true;
      } else if (ch == '"') {
        break;
      } else {
        sb.append(ch);
      }
    }
    return sb.toString().trim();
  }

  private static void runStep(final int a, final String userCommand, final int step, final StringBuilder obs, final AgentListener listener) {
    if (aborted.get() || step >= MAX_STEPS) {
      running.set(false);
      if (!aborted.get() && listener != null) listener.onFinished(DrgLang.get("ai_done"));
      return;
    }

    String prompt = buildPrompt(a, userCommand, obs.toString());
    final StringBuilder acc = new StringBuilder();
    if (listener != null) listener.onStatus(DrgLang.get("ai_thinking"));

    DrgAiEngine.generateAsync(prompt, "", 110, 0.0f, piece -> {
      if (aborted.get() || piece == null) return;
      if (piece.startsWith("__PREFILL__:")) {
        final String p = piece.substring(12);
        if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onStatus(DrgLang.get("ai_thinking") + " " + p));
        return;
      }
      acc.append(piece);
      final String th = extractLiveThought(acc.toString());
      if (!th.isEmpty() && listener != null) {
        AndroidUtilities.runOnUIThread(() -> listener.onThoughtStream(th));
      }
    }, fullOut -> {
      if (aborted.get()) {
        running.set(false);
        return;
      }
      if (fullOut == null || fullOut.trim().isEmpty()) {
        running.set(false);
        String ne = DrgAiEngine.getLastError();
        if (listener != null) listener.onError(!ne.isEmpty() ? ne : DrgLang.get("ai_err_gen"));
        return;
      }
      executeJsonStep(a, userCommand, step, obs, fullOut, listener);
    });
  }

  private static void executeJsonStep(final int a, final String userCommand, final int step, final StringBuilder obs, final String jsonStr, final AgentListener listener) {
    String thought, action, target, text, button;
    try {
      int s = jsonStr.indexOf('{');
      int e = jsonStr.lastIndexOf('}');
      JSONObject obj = new JSONObject(jsonStr.substring(s, e + 1));
      thought = obj.optString("thought", "").trim();
      action = obj.optString("action", "done").trim();
      target = obj.optString("target", "").trim();
      text = obj.optString("text", "").trim();
      button = obj.optString("button", "").trim();
    } catch (Throwable t) {
      running.set(false);
      if (listener != null) listener.onError(DrgLang.get("ai_err_gen"));
      return;
    }

    if (!thought.isEmpty() && listener != null) listener.onThoughtStream(thought);

    switch (action) {
      case "done": {
        running.set(false);
        if (listener != null) listener.onFinished(text.isEmpty() ? DrgLang.get("ai_done") : text);
        return;
      }
      case "clarify": {
        running.set(false);
        if (listener != null) listener.onClarify(text.isEmpty() ? thought : text);
        return;
      }
      case "set_ghost": {
        boolean on = text.toLowerCase(Locale.ROOT).matches("on|true|1|yes|вкл|так|увімк.*|включ.*");
        for (int i = 0; i < 5; i++) DrgPluginManager.sp(a).edit().putBoolean("ghost_" + i, on).apply();
        DrgPluginManager.forceOfflineNow(a);
        running.set(false);
        if (listener != null) listener.onFinished(DrgLang.get("pl_ghost") + (on ? ": ON" : ": OFF"));
        return;
      }
      case "set_face_blur": {
        boolean on = text.toLowerCase(Locale.ROOT).matches("on|true|1|yes|вкл|так|увімк.*|включ.*");
        DrgFaceBlur.setEnabled(on);
        running.set(false);
        if (listener != null) listener.onFinished(DrgLang.get("pl_faceblur") + (on ? ": ON" : ": OFF"));
        return;
      }
      case "search": {
        List<DialogCandidate> hits = findMatchingDialogs(a, target.isEmpty() ? text : target, 8);
        obs.append("Step ").append(step + 1).append(" search(").append(target).append(") -> ");
        for (DialogCandidate c : hits) obs.append(c.title).append(" [id=").append(c.dialogId).append("]; ");
        obs.append("\n");
        runStep(a, userCommand, step + 1, obs, listener);
        return;
      }
      case "open_chat": {
        long did = resolveDialogId(a, target);
        if (did == 0L) {
          obs.append("Step ").append(step + 1).append(" open_chat(").append(target).append(") -> not found\n");
          runStep(a, userCommand, step + 1, obs, listener);
          return;
        }
        openChatOnScreen(did);
        if (listener != null) listener.onStatus(DrgLang.get("ai_act_open") + " " + getDialogTitle(a, did));
        obs.append("Step ").append(step + 1).append(" opened ").append(getDialogTitle(a, did)).append(" [id=").append(did).append("]\n");
        DrgPluginManager.H.postDelayed(() -> runStep(a, userCommand, step + 1, obs, listener), 450L);
        return;
      }
      case "send_message": {
        long did = resolveDialogId(a, target);
        if (did == 0L || text.isEmpty()) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("ai_err_target"));
          return;
        }
        if (DrgSecurity.needsUnlock(a, did)) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("lock_manage"));
          return;
        }
        openChatOnScreen(did);
        SendMessagesHelper.getInstance(a).sendMessage(SendMessagesHelper.SendMessageParams.of(text, did));
        if (listener != null) listener.onFinished(DrgLang.get("ai_act_sent") + ": " + getDialogTitle(a, did));
        running.set(false);
        return;
      }
      case "read_messages": {
        final long did = resolveDialogId(a, target);
        if (did == 0L) {
          obs.append("Step ").append(step + 1).append(" read_messages -> chat not found\n");
          runStep(a, userCommand, step + 1, obs, listener);
          return;
        }
        if (DrgSecurity.needsUnlock(a, did)) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("lock_manage"));
          return;
        }
        if (listener != null) listener.onStatus(DrgLang.get("ai_act_read") + " " + getDialogTitle(a, did));
        fetchRecentHistory(a, did, 6, summary -> {
          obs.append("Step ").append(step + 1).append(" messages in ").append(getDialogTitle(a, did)).append(" [id=").append(did).append("]:\n").append(summary).append("\n");
          runStep(a, userCommand, step + 1, obs, listener);
        });
        return;
      }
      case "click_button": {
        final long did = resolveDialogId(a, target);
        if (did == 0L || button.isEmpty()) {
          obs.append("Step ").append(step + 1).append(" click_button -> missing target or button\n");
          runStep(a, userCommand, step + 1, obs, listener);
          return;
        }
        if (DrgSecurity.needsUnlock(a, did)) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("lock_manage"));
          return;
        }
        openChatOnScreen(did);
        if (listener != null) listener.onStatus(DrgLang.get("ai_act_btn") + " «" + button + "»");
        findAndPressButton(a, did, button, res -> {
          obs.append("Step ").append(step + 1).append(" click_button(").append(button).append(") -> ").append(res).append("\n");
          if (res.startsWith("OK:")) {
            running.set(false);
            if (listener != null) listener.onFinished(res.substring(3).trim());
          } else {
            runStep(a, userCommand, step + 1, obs, listener);
          }
        });
        return;
      }
      case "react": {
        final long did = resolveDialogId(a, target);
        final String emoji = text.isEmpty() ? "👍" : text;
        if (did == 0L) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("ai_err_target"));
          return;
        }
        TLRPC.TL_messages_getHistory gh = new TLRPC.TL_messages_getHistory();
        gh.peer = MessagesController.getInstance(a).getInputPeer(did);
        gh.limit = 1;
        ConnectionsManager.getInstance(a).sendRequest(gh, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
          if (res instanceof TLRPC.messages_Messages && !((TLRPC.messages_Messages) res).messages.isEmpty()) {
            TLRPC.Message last = ((TLRPC.messages_Messages) res).messages.get(0);
            TLRPC.TL_messages_sendReaction rq = new TLRPC.TL_messages_sendReaction();
            rq.peer = MessagesController.getInstance(a).getInputPeer(did);
            rq.msg_id = last.id;
            rq.flags |= 1;
            TLRPC.TL_reactionEmoji re = new TLRPC.TL_reactionEmoji();
            re.emoticon = emoji;
            rq.reaction.add(re);
            ConnectionsManager.getInstance(a).sendRequest(rq, (r2, e2) -> {});
          }
          running.set(false);
          if (listener != null) listener.onFinished(emoji + " → " + getDialogTitle(a, did));
        }));
        return;
      }
      case "forward_last": {
        final long dstDid = resolveDialogId(a, target);
        final long srcDid = resolveDialogId(a, text);
        if (dstDid == 0L || srcDid == 0L) {
          running.set(false);
          if (listener != null) listener.onClarify(DrgLang.get("ai_err_target"));
          return;
        }
        TLRPC.TL_messages_getHistory gh = new TLRPC.TL_messages_getHistory();
        gh.peer = MessagesController.getInstance(a).getInputPeer(srcDid);
        gh.limit = 1;
        ConnectionsManager.getInstance(a).sendRequest(gh, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
          if (res instanceof TLRPC.messages_Messages && !((TLRPC.messages_Messages) res).messages.isEmpty()) {
            TLRPC.Message last = ((TLRPC.messages_Messages) res).messages.get(0);
            TLRPC.TL_messages_forwardMessages fw = new TLRPC.TL_messages_forwardMessages();
            fw.from_peer = MessagesController.getInstance(a).getInputPeer(srcDid);
            fw.to_peer = MessagesController.getInstance(a).getInputPeer(dstDid);
            fw.id.add(last.id);
            fw.random_id.add(Utilities.random.nextLong());
            ConnectionsManager.getInstance(a).sendRequest(fw, (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
              running.set(false);
              if (listener != null) listener.onFinished("→ " + getDialogTitle(a, dstDid));
            }));
          } else {
            running.set(false);
            if (listener != null) listener.onError("No messages");
          }
        }));
        return;
      }
      default: {
        running.set(false);
        if (listener != null) listener.onFinished(DrgLang.get("ai_done"));
      }
    }
  }

  private static void openChatOnScreen(final long did) {
    AndroidUtilities.runOnUIThread(() -> {
      try {
        LaunchActivity la = LaunchActivity.instance;
        if (la == null || did == 0L) return;
        Bundle args = new Bundle();
        if (DialogObject.isEncryptedDialog(did)) args.putInt("enc_id", DialogObject.getEncryptedChatId(did));
        else if (DialogObject.isUserDialog(did)) args.putLong("user_id", did);
        else args.putLong("chat_id", -did);
        la.presentFragment(new ChatActivity(args));
      } catch (Throwable ignored) {}
    });
  }

  private static void fetchRecentHistory(final int a, final long did, int limit, final java.util.function.Consumer<String> cb) {
    TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
    req.peer = MessagesController.getInstance(a).getInputPeer(did);
    req.limit = limit;
    ConnectionsManager.getInstance(a).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
      StringBuilder sb = new StringBuilder();
      if (res instanceof TLRPC.messages_Messages) {
        ArrayList<TLRPC.Message> list = ((TLRPC.messages_Messages) res).messages;
        if (list != null) {
          for (int i = 0; i < list.size(); i++) {
            TLRPC.Message m = list.get(i);
            if (m == null) continue;
            String txt = m.message != null ? m.message.replace('\n', ' ') : "";
            if (txt.length() > 120) txt = txt.substring(0, 120) + "...";
            sb.append("#").append(m.id).append(": ").append(txt);
            List<ButtonInfo> btns = extractButtons(m);
            if (!btns.isEmpty()) {
              sb.append(" [buttons:");
              for (ButtonInfo bi : btns) sb.append(" «").append(bi.text).append("»");
              sb.append("]");
            }
            sb.append("\n");
          }
        }
      }
      cb.accept(sb.toString());
    }));
  }

  private static void findAndPressButton(final int a, final long did, final String btnQuery, final java.util.function.Consumer<String> cb) {
    TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
    req.peer = MessagesController.getInstance(a).getInputPeer(did);
    req.limit = 10;
    ConnectionsManager.getInstance(a).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
      if (!(res instanceof TLRPC.messages_Messages)) {
        cb.accept("ERROR: history unavailable");
        return;
      }
      String ql = btnQuery.toLowerCase(Locale.ROOT).trim();
      ButtonInfo match = null;
      StringBuilder avail = new StringBuilder();
      for (TLRPC.Message m : ((TLRPC.messages_Messages) res).messages) {
        List<ButtonInfo> btns = extractButtons(m);
        for (ButtonInfo bi : btns) {
          avail.append("«").append(bi.text).append("» ");
          String bl = bi.text.toLowerCase(Locale.ROOT);
          if (bl.equals(ql)) { match = bi; break; }
          if (match == null && (bl.contains(ql) || ql.contains(bl))) match = bi;
        }
        if (match != null && match.text.toLowerCase(Locale.ROOT).equals(ql)) break;
      }
      if (match == null) {
        cb.accept("NOT_FOUND; available buttons: " + avail.toString());
        return;
      }
      final ButtonInfo chosen = match;
      if (chosen.isInline && chosen.callbackData != null) {
        TLRPC.TL_messages_getBotCallbackAnswer cbReq = new TLRPC.TL_messages_getBotCallbackAnswer();
        cbReq.peer = MessagesController.getInstance(a).getInputPeer(did);
        cbReq.msg_id = chosen.msgId;
        cbReq.data = chosen.callbackData;
        cbReq.flags |= 1;
        ConnectionsManager.getInstance(a).sendRequest(cbReq, (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
          if (e2 == null) {
            String alert = (r2 instanceof TLRPC.TL_messages_botCallbackAnswer && ((TLRPC.TL_messages_botCallbackAnswer) r2).message != null)
                ? (" — " + ((TLRPC.TL_messages_botCallbackAnswer) r2).message) : "";
            cb.accept("OK: «" + chosen.text + "»" + alert);
          } else {
            cb.accept("ERROR: " + e2.text);
          }
        }));
      } else {
        SendMessagesHelper.getInstance(a).sendMessage(SendMessagesHelper.SendMessageParams.of(chosen.text, did));
        cb.accept("OK: «" + chosen.text + "»");
      }
    }));
  }
}
