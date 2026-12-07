package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.WindowManager;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DrgExtra {
  public static final int FOLDER_PRIVATE = 0;
  public static final int FOLDER_GROUPS = 1;
  public static final int FOLDER_CHANNELS = 2;

  private static final Map<String, TLRPC.Message> rawMsgCache = Collections.synchronizedMap(new LinkedHashMap<String, TLRPC.Message>(256, 0.75f, true) {
    @Override protected boolean removeEldestEntry(Map.Entry<String, TLRPC.Message> e) { return size() > 1500; }
  });
  private static final Set<String> restrictedMsgKeys = Collections.synchronizedSet(new HashSet<>());
  @SuppressWarnings("unchecked")
  private static final Set<String>[] ttlCache = new Set[100];
  private static final SharedPreferences[] spCache = new SharedPreferences[100];
  private static final byte[] bypassCache = new byte[100]; // 0=unset, 1=false, 2=true
  private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> fieldCache = new ConcurrentHashMap<>();
  private static final Object MISSING_FIELD = new Object();
  private static final Random RND = new Random();

  private static SharedPreferences sp(int a) {
    if (a >= 0 && a < 100) {
      SharedPreferences cached = spCache[a];
      if (cached != null) return cached;
      SharedPreferences created = ApplicationLoader.applicationContext.getSharedPreferences("drg_acc_" + a, 0);
      spCache[a] = created;
      return created;
    }
    return ApplicationLoader.applicationContext.getSharedPreferences("drg_acc_" + a, 0);
  }

  // ===== 1. BYPASS PROTECT ("Зняти захист", ON by default) =====

  public static boolean isBypassProtect() {
    return isBypassProtect(UserConfig.selectedAccount);
  }

  public static boolean isBypassProtect(int a) {
    try {
      int acc = (a >= 0 && a < 100) ? a : UserConfig.selectedAccount;
      if (acc >= 0 && acc < 100) {
        byte c = bypassCache[acc];
        if (c != 0) return c == 2;
        if (ApplicationLoader.applicationContext == null) return true;
        boolean v = sp(acc).getBoolean("bypass_protect", true);
        bypassCache[acc] = (byte) (v ? 2 : 1);
        return v;
      }
      return true;
    } catch (Throwable ignored) {
      return true;
    }
  }

  public static void setBypassProtect(int a, boolean on) {
    try {
      if (a >= 0 && a < 100) {
        bypassCache[a] = (byte) (on ? 2 : 1);
        if (ApplicationLoader.applicationContext != null) {
          sp(a).edit().putBoolean("bypass_protect", on).apply();
        }
      }
    } catch (Throwable ignored) {}
  }

  public static int flagSecure() {
    return isBypassProtect() ? 0 : WindowManager.LayoutParams.FLAG_SECURE;
  }

  // ===== 2. ANTI-DELETE 3 FOLDERS (Private / Groups / Channels) =====

  private static boolean isRealPrivateUser(TLRPC.User u, long me) {
    if (u == null) return false;
    if (u.id <= 0 || u.id == me || u.id == 777000 || u.id == 333000 || u.id == 42777 || u.id == 424000) return false;
    return !u.self && !u.bot && !u.deleted && !u.support;
  }

  public static boolean isBroadcastChannel(int a, long did) {
    if (did >= 0) return false;
    try {
      TLRPC.Chat c = MessagesController.getInstance(a).getChat(Math.abs(did));
      return (c instanceof TLRPC.TL_channel || c instanceof TLRPC.TL_channelForbidden) && !c.megagroup;
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static int folderForDialog(int a, long did) {
    if (did > 0) return FOLDER_PRIVATE;
    return isBroadcastChannel(a, did) ? FOLDER_CHANNELS : FOLDER_GROUPS;
  }

  public static int countAntiDelByFolder(int a, int folder) {
    int cnt = 0;
    long me = 0;
    try { me = UserConfig.getInstance(a).getClientUserId(); } catch (Throwable ignored) {}
    MessagesController mc = MessagesController.getInstance(a);
    for (String ws : new ArrayList<>(DrgPluginManager.antiDelWatched(a))) {
      try {
        long did = Long.parseLong(ws);
        if (did == 0 || folderForDialog(a, did) != folder) continue;
        if (folder == FOLDER_PRIVATE) {
          TLRPC.User u = mc.getUser(did);
          if (u != null && !isRealPrivateUser(u, me)) continue;
        }
        cnt++;
      } catch (Throwable ignored) {}
    }
    return cnt;
  }

  public static List<Long> collectAntiDelByFolder(int a, long currentDid, int folder) {
    List<Long> ids = new ArrayList<>();
    long me = 0;
    try { me = UserConfig.getInstance(a).getClientUserId(); } catch (Throwable ignored) {}
    MessagesController mc = MessagesController.getInstance(a);

    if (currentDid != 0 && currentDid != me && currentDid != 777000 && folderForDialog(a, currentDid) == folder) {
      if (folder != FOLDER_PRIVATE || isRealPrivateUser(mc.getUser(currentDid), me)) {
        ids.add(currentDid);
      }
    }
    for (String ws : new ArrayList<>(DrgPluginManager.antiDelWatched(a))) {
      try {
        long wId = Long.parseLong(ws);
        if (wId == 0 || wId == me || wId == 777000 || ids.contains(wId) || folderForDialog(a, wId) != folder) continue;
        if (folder == FOLDER_PRIVATE) {
          TLRPC.User wu = mc.getUser(wId);
          if (wu != null && !isRealPrivateUser(wu, me)) continue;
        }
        ids.add(wId);
      } catch (Throwable ignored) {}
    }
    ArrayList<TLRPC.Dialog> dls = mc.allDialogs;
    if (dls != null) {
      for (TLRPC.Dialog d : dls) {
        if (d == null || d.id == 0 || d.id == me || d.id == 777000 || ids.contains(d.id)) continue;
        if (folderForDialog(a, d.id) != folder) continue;
        if (d.id > 0) {
          TLRPC.User u = mc.getUser(d.id);
          if (isRealPrivateUser(u, me)) {
            ids.add(d.id);
            if (ids.size() >= 70) break;
          }
        } else {
          TLRPC.Chat c = mc.getChat(Math.abs(d.id));
          if (c != null && c.title != null && !c.title.isEmpty()) {
            ids.add(d.id);
            if (ids.size() >= 70) break;
          }
        }
      }
    }
    if (folder == FOLDER_PRIVATE && ids.size() < 70) {
      try {
        ArrayList<TLRPC.TL_contact> contacts = ContactsController.getInstance(a).contacts;
        if (contacts != null) {
          for (TLRPC.TL_contact c : contacts) {
            if (c == null || c.user_id <= 0 || c.user_id == me || ids.contains(c.user_id)) continue;
            TLRPC.User u = mc.getUser(c.user_id);
            if (isRealPrivateUser(u, me)) {
              ids.add(c.user_id);
              if (ids.size() >= 70) break;
            }
          }
        }
      } catch (Throwable ignored) {}
    }
    return ids;
  }

  // ===== 3. SELF-DESTRUCTING / VIEW-ONCE MEDIA & VOICE PROTECTION =====

  private static String msgCacheKey(int a, long did, int mid) {
    return a + "_" + did + "_" + mid;
  }

  private static String ttlKey(int a, long did, int mid) {
    return a + "_" + (did < 0 ? did : 0L) + "_" + mid;
  }

  private static Set<String> getTtlSet(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return Collections.emptySet();
    Set<String> s = ttlCache[a];
    if (s == null) {
      try { s = Collections.synchronizedSet(new HashSet<>(sp(a).getStringSet("ttl_ids", Collections.emptySet()))); }
      catch (Throwable t) { s = Collections.synchronizedSet(new HashSet<>()); }
      ttlCache[a] = s;
    }
    return s;
  }

  private static boolean markTtlMsg(int a, long did, int mid) {
    if (a < 0 || a >= 100 || mid <= 0) return false;
    String k = ttlKey(a, did, mid);
    Set<String> cur = getTtlSet(a);
    if (cur.contains(k)) return false;
    Set<String> next = new HashSet<>(cur);
    next.add(k);
    ttlCache[a] = Collections.synchronizedSet(next);
    try {
      if (ApplicationLoader.applicationContext != null) {
        sp(a).edit().putStringSet("ttl_ids", next).apply();
      }
    } catch (Throwable ignored) {}
    return true;
  }

  private static boolean isTtlMsg(int a, long did, int mid) {
    if (a < 0 || a >= 100 || mid <= 0) return false;
    Set<String> s = getTtlSet(a);
    if (s.isEmpty()) return false;
    return s.contains(ttlKey(a, did, mid)) || s.contains(ttlKey(a, 0L, mid));
  }

  public static long resolveMsgDid(int a, TLRPC.Message m) {
    if (m == null) return 0L;
    if (m.peer_id != null) {
      if (m.peer_id.channel_id != 0) return -Math.abs(m.peer_id.channel_id);
      if (m.peer_id.chat_id != 0) return -Math.abs(m.peer_id.chat_id);
      if (m.peer_id.user_id != 0) return m.peer_id.user_id;
    }
    return m.dialog_id;
  }

  public static void onObserveRawMessage(int a, TLRPC.Message m) {
    if (a < 0 || a >= 100 || m == null || m.id <= 0) return;
    try {
      long did = resolveMsgDid(a, m);
      if (did == 0) return;

      String mk = msgCacheKey(a, did, m.id);
      rawMsgCache.put(mk, m);
      if (getBoolField(m, "noforwards")) {
        restrictedMsgKeys.add(mk);
      }

      if (!m.out && m.media != null && DrgPluginManager.isAntiDelWatched(a, did)) {
        int ttl = getIntField(m.media, "ttl_seconds");
        if (ttl != 0) {
          boolean first = markTtlMsg(a, did, m.id);
          setIntField(m.media, "ttl_seconds", 0);
          if (m.media instanceof TLRPC.TL_messageMediaPhoto || m.media instanceof TLRPC.TL_messageMediaDocument) {
            int fl = getIntField(m.media, "flags");
            setIntField(m.media, "flags", fl & ~4);
          }
          if (first) {
            String title = DrgPluginManager.antiDelDialogTitle(a, did);
            DrgPluginManager.log(a, DrgLang.get("ad_ttl_saved") + ": " + title);
            try { triggerMediaDownload(a, m); } catch (Throwable ignored) {}
          }
        }
      }
    } catch (Throwable ignored) {}
  }

  public static void onObserveMessageObject(int a, MessageObject mo) {
    if (mo == null || mo.messageOwner == null || a < 0 || a >= 100) return;
    onObserveRawMessage(a, mo.messageOwner);
  }

  @SuppressWarnings("unchecked")
  public static boolean shouldBlockReadContents(int a, TLObject req) {
    if (req == null || a < 0 || a >= 100) return false;
    String cn = req.getClass().getSimpleName().toLowerCase(Locale.US);
    if (!cn.contains("readmessagecontents")) return false;
    if (getTtlSet(a).isEmpty()) return false;
    try {
      Field idF = findField(req.getClass(), "id");
      if (idF != null) {
        Object val = idF.get(req);
        if (val instanceof ArrayList) {
          ArrayList<Integer> ids = (ArrayList<Integer>) val;
          Iterator<Integer> it = ids.iterator();
          while (it.hasNext()) {
            Integer mid = it.next();
            if (mid == null || mid <= 0) continue;
            long did = DrgPluginManager.getKnownMsgDid(a, mid);
            if (isTtlMsg(a, did, mid)) {
              it.remove();
            }
          }
          return ids.isEmpty();
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  @SuppressWarnings("unchecked")
  public static boolean shouldDropDestructUpdate(int a, TLRPC.Update u) {
    if (u == null || a < 0 || a >= 100) return false;
    if (getTtlSet(a).isEmpty()) return false;
    String cn = u.getClass().getSimpleName();
    try {
      if (cn.contains("updateReadMessagesContents")) {
        Field mf = findField(u.getClass(), "messages");
        if (mf != null) {
          Object val = mf.get(u);
          if (val instanceof ArrayList) {
            ArrayList<Integer> ids = (ArrayList<Integer>) val;
            Iterator<Integer> it = ids.iterator();
            while (it.hasNext()) {
              Integer mid = it.next();
              if (mid == null || mid <= 0) continue;
              long did = DrgPluginManager.getKnownMsgDid(a, mid);
              if (isTtlMsg(a, did, mid)) {
                it.remove();
              }
            }
            if (ids.isEmpty()) return true;
          }
        }
      } else if (cn.contains("updateEditMessage") || cn.contains("updateEditChannelMessage")) {
        Field mf = findField(u.getClass(), "message");
        if (mf != null) {
          Object mo = mf.get(u);
          if (mo instanceof TLRPC.Message) {
            TLRPC.Message m = (TLRPC.Message) mo;
            long did = resolveMsgDid(a, m);
            boolean emptyMedia = (m.media == null || m.media instanceof TLRPC.TL_messageMediaEmpty);
            if (emptyMedia && did != 0 && DrgPluginManager.isAntiDelWatched(a, did) && isTtlMsg(a, did, m.id)) {
              ArrayList<Integer> single = new ArrayList<>();
              single.add(m.id);
              DrgPluginManager.markDeleted(a, did, single);
              return true;
            }
          }
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  // ===== 4. CLEAN FORWARD CHAT (NO AUTHOR + CAPTION CHOICE + AVATAR TARGETS, NO BOTS) =====

  public static List<Long> collectForwardTargets(int a, long fromId) {
    List<Long> ids = new ArrayList<>();
    try {
      long me = UserConfig.getInstance(a).getClientUserId();
      if (me > 0 && me != fromId) {
        ids.add(me);
      }
      MessagesController mc = MessagesController.getInstance(a);
      ArrayList<TLRPC.Dialog> dls = mc.allDialogs;
      if (dls != null) {
        for (TLRPC.Dialog d : dls) {
          if (d == null || d.id == 0 || d.id == me || d.id == fromId || d.id == 777000 || ids.contains(d.id)) continue;
          if (d.id > 0) {
            TLRPC.User u = mc.getUser(d.id);
            if (isRealPrivateUser(u, me)) {
              ids.add(d.id);
              if (ids.size() >= 65) break;
            }
          } else {
            TLRPC.Chat c = mc.getChat(Math.abs(d.id));
            if (c != null && c.title != null && !c.title.isEmpty()) {
              ids.add(d.id);
              if (ids.size() >= 65) break;
            }
          }
        }
      }
    } catch (Throwable ignored) {}
    return ids;
  }

  public static String forwardTargetTitle(int a, long did) {
    try {
      long me = UserConfig.getInstance(a).getClientUserId();
      if (did > 0 && did == me) {
        return DrgPluginManager.tgStr("SavedMessages", "Збережене", "Избранное", "Saved Messages");
      }
    } catch (Throwable ignored) {}
    return DrgPluginManager.antiDelDialogTitle(a, did);
  }

  public static void pickForwardTarget(final Context ctx, final int a, final long fromId) {
    try {
      final List<Long> ids = collectForwardTargets(a, fromId);
      final List<String> nms = new ArrayList<>();
      for (Long id : ids) nms.add(forwardTargetTitle(a, id));
      new AlertDialog.Builder(DrgPluginManager.safeDialogCtx(ctx))
          .setTitle(DrgLang.get("pl_fwd"))
          .setItems(nms.toArray(new String[0]), (d, ix) -> askCaptionModeAndStart(ctx, a, fromId, ids.get(ix)))
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable ignored) {}
  }

  public static void askCaptionModeAndStart(final Context ctx, final int a, final long fromId, final long toId) {
    try {
      new AlertDialog.Builder(DrgPluginManager.safeDialogCtx(ctx))
          .setTitle(DrgLang.get("fwd_cap_title"))
          .setMessage(DrgLang.get("fwd_cap_msg"))
          .setPositiveButton(DrgLang.get("fwd_keep_cap"), (d, w) -> startFetchForForward(a, fromId, toId, false))
          .setNeutralButton(DrgLang.get("fwd_drop_cap"), (d, w) -> startFetchForForward(a, fromId, toId, true))
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable t) {
      startFetchForForward(a, fromId, toId, false);
    }
  }

  private static void startFetchForForward(int a, long fromId, long toId, boolean dropCaptions) {
    DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Прогрузка історії: 0%", "Прогрузка истории: 0%", "Loading history: 0%"), false);
    fetchHist(a, fromId, toId, 0, 0, new ArrayList<>(), new ArrayList<>(), dropCaptions);
  }

  private static void fetchHist(final int a, final long f, final long t, final int off, final int totalEst, final List<Integer> colIds, final List<TLRPC.Message> colMsgs, final boolean dropCaptions) {
    TLRPC.TL_messages_getHistory r = new TLRPC.TL_messages_getHistory();
    r.peer = MessagesController.getInstance(a).getInputPeer(f);
    r.offset_id = off;
    r.limit = 100;
    ConnectionsManager.getInstance(a).sendRequest(r, (res, err) -> {
      if (err != null) {
        if (err.text != null && err.text.startsWith("FLOOD_WAIT_")) {
          DrgPluginManager.H.postDelayed(() -> fetchHist(a, f, t, off, totalEst, colIds, colMsgs, dropCaptions), (parseWait(err.text) + 2) * 1000L);
        } else {
          DrgPluginManager.updateProgressBanner("", true);
        }
        return;
      }
      if (res instanceof TLRPC.messages_Messages) {
        TLRPC.messages_Messages ms = (TLRPC.messages_Messages) res;
        if (ms.messages == null || ms.messages.isEmpty()) {
          startFwd(a, f, t, colIds, colMsgs, dropCaptions);
          return;
        }
        int tot = totalEst > 0 ? totalEst : (ms.count > 0 ? ms.count : 0);
        int min = Integer.MAX_VALUE;
        for (TLRPC.Message m : ms.messages) {
          if (m == null) continue;
          if (m.id < min) min = m.id;
          if (!(m instanceof TLRPC.TL_messageService) && m.id > 0 && !colIds.contains(m.id)) {
            colIds.add(m.id);
            colMsgs.add(m);
            rawMsgCache.put(msgCacheKey(a, f, m.id), m);
          }
        }
        int pct = tot > 0 ? Math.min(99, (colIds.size() * 100) / tot) : 100;
        DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Прогрузка чату: ", "Прогрузка чата: ", "Loading chat: ") + pct + "% (" + colIds.size() + (tot > 0 ? ("/" + tot) : "") + ")", false);
        final int nx = min, fTot = tot;
        if (nx <= 1 || nx == off || nx == Integer.MAX_VALUE) {
          startFwd(a, f, t, colIds, colMsgs, dropCaptions);
        } else {
          DrgPluginManager.H.postDelayed(() -> fetchHist(a, f, t, nx, fTot, colIds, colMsgs, dropCaptions), 300);
        }
      }
    });
  }

  private static void startFwd(final int a, final long f, final long t, final List<Integer> ids, final List<TLRPC.Message> msgs, final boolean dropCaptions) {
    if (ids.isEmpty()) {
      DrgPluginManager.updateProgressBanner("", true);
      DrgPluginManager.toast(DrgPluginManager.tr("Чат порожній", "Чат пуст", "Chat is empty"));
      return;
    }
    Collections.reverse(ids);
    Collections.reverse(msgs);
    if (isBypassProtect(a) && isSourceRestricted(a, f, ids)) {
      copySendList(a, t, msgs, 0, dropCaptions, true);
    } else {
      fwdBatch(a, f, t, ids, msgs, 0, dropCaptions);
    }
  }

  private static void fwdBatch(final int a, final long f, final long t, final List<Integer> ids, final List<TLRPC.Message> msgs, final int st, final boolean dropCaptions) {
    if (st >= ids.size()) {
      DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Переслано: 100% (", "Переслано: 100% (", "Forwarded: 100% (") + ids.size() + "/" + ids.size() + ")", false);
      DrgPluginManager.H.postDelayed(() -> DrgPluginManager.updateProgressBanner("", true), 2500);
      DrgPluginManager.toast(DrgPluginManager.tr("Пересилання завершено: 100%", "Пересылка завершена: 100%", "Forwarding complete: 100%"));
      return;
    }
    final int end = Math.min(st + 100, ids.size());
    final int pct = (end * 100) / ids.size();
    DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Пересилання: ", "Пересылка: ", "Forwarding: ") + pct + "% (" + end + "/" + ids.size() + ")", false);

    TLRPC.TL_messages_forwardMessages r = new TLRPC.TL_messages_forwardMessages();
    r.from_peer = MessagesController.getInstance(a).getInputPeer(f);
    r.to_peer = MessagesController.getInstance(a).getInputPeer(t);
    r.id = new ArrayList<>(ids.subList(st, end));
    setBoolField(r, "drop_author", true);
    setBoolField(r, "drop_media_captions", dropCaptions);
    for (int i = 0; i < r.id.size(); i++) r.random_id.add(RND.nextLong());

    ConnectionsManager.getInstance(a).sendRequest(r, (res, err) -> {
      if (res instanceof TLRPC.Updates) {
        MessagesController.getInstance(a).processUpdates((TLRPC.Updates) res, false);
      }
      if (err != null && err.text != null) {
        if (err.text.startsWith("FLOOD_WAIT_")) {
          final int w = parseWait(err.text);
          DrgPluginManager.updateProgressBanner("FloodWait " + w + "s (" + pct + "%)", false);
          DrgPluginManager.H.postDelayed(() -> fwdBatch(a, f, t, ids, msgs, st, dropCaptions), (w + 2) * 1000L);
          return;
        }
        if (err.text.contains("RESTRICTED") || err.text.contains("NOFORWARDS")) {
          if (isBypassProtect(a) && st < msgs.size()) {
            copySendList(a, t, new ArrayList<>(msgs.subList(st, msgs.size())), 0, dropCaptions, true);
            return;
          }
        }
      }
      DrgPluginManager.H.postDelayed(() -> fwdBatch(a, f, t, ids, msgs, end, dropCaptions), 2200);
    });
  }

  public static boolean interceptProtectedForward(final int a, final TLObject req) {
    if (!isBypassProtect(a) || !(req instanceof TLRPC.TL_messages_forwardMessages)) return false;
    try {
      TLRPC.TL_messages_forwardMessages fw = (TLRPC.TL_messages_forwardMessages) req;
      long fromDid = resolveInputPeerDid(a, fw.from_peer);
      long toDid = resolveInputPeerDid(a, fw.to_peer);
      if (fromDid == 0 || toDid == 0 || fw.id == null || fw.id.isEmpty()) return false;
      if (!isSourceRestricted(a, fromDid, fw.id)) return false;

      final boolean dropCaps = getBoolField(fw, "drop_media_captions");
      final List<Integer> wantedIds = new ArrayList<>(fw.id);
      DrgPluginManager.H.post(() -> copySendByIds(a, fromDid, toDid, wantedIds, dropCaps));
      return true;
    } catch (Throwable ignored) {}
    return false;
  }

  private static boolean isSourceRestricted(int a, long fromDid, List<Integer> ids) {
    try {
      if (fromDid < 0) {
        TLRPC.Chat ch = MessagesController.getInstance(a).getChat(Math.abs(fromDid));
        if (ch != null && getBoolField(ch, "noforwards")) return true;
      } else if (fromDid > 0) {
        TLRPC.UserFull uf = MessagesController.getInstance(a).getUserFull(fromDid);
        if (uf != null && (getBoolField(uf, "noforwards_peer_enabled") || getBoolField(uf, "noforwards_my_enabled"))) {
          return true;
        }
      }
      if (ids != null) {
        for (Integer mid : ids) {
          if (mid != null && restrictedMsgKeys.contains(msgCacheKey(a, fromDid, mid))) return true;
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  private static long resolveInputPeerDid(int a, TLRPC.InputPeer peer) {
    if (peer == null) return 0L;
    if (peer instanceof TLRPC.TL_inputPeerSelf) {
      return UserConfig.getInstance(a).getClientUserId();
    }
    long cid = getLongField(peer, "channel_id");
    if (cid != 0) return -Math.abs(cid);
    long chId = getLongField(peer, "chat_id");
    if (chId != 0) return -Math.abs(chId);
    long uid = getLongField(peer, "user_id");
    if (uid != 0) return uid;
    return 0L;
  }

  private static void copySendByIds(final int a, final long fromDid, final long toDid, final List<Integer> ids, final boolean dropCaptions) {
    final List<TLRPC.Message> found = new ArrayList<>();
    for (Integer mid : ids) {
      if (mid == null) continue;
      TLRPC.Message m = rawMsgCache.get(msgCacheKey(a, fromDid, mid));
      if (m != null) found.add(m);
    }
    if (found.size() == ids.size() && !found.isEmpty()) {
      copySendList(a, toDid, found, 0, dropCaptions, false);
      return;
    }
    int maxId = 0;
    for (Integer mid : ids) if (mid != null && mid > maxId) maxId = mid;
    TLRPC.TL_messages_getHistory r = new TLRPC.TL_messages_getHistory();
    r.peer = MessagesController.getInstance(a).getInputPeer(fromDid);
    r.offset_id = maxId + 1;
    r.limit = Math.min(100, Math.max(20, ids.size() + 10));
    ConnectionsManager.getInstance(a).sendRequest(r, (res, err) -> {
      List<TLRPC.Message> list = new ArrayList<>();
      if (res instanceof TLRPC.messages_Messages) {
        TLRPC.messages_Messages ms = (TLRPC.messages_Messages) res;
        if (ms.messages != null) {
          Map<Integer, TLRPC.Message> byId = new HashMap<>();
          for (TLRPC.Message m : ms.messages) {
            if (m != null) {
              byId.put(m.id, m);
              rawMsgCache.put(msgCacheKey(a, fromDid, m.id), m);
            }
          }
          for (Integer mid : ids) {
            TLRPC.Message m = byId.get(mid);
            if (m != null) list.add(m);
          }
        }
      }
      if (list.isEmpty()) list.addAll(found);
      if (!list.isEmpty()) {
        DrgPluginManager.H.post(() -> copySendList(a, toDid, list, 0, dropCaptions, false));
      }
    });
  }

  private static void copySendList(final int a, final long toDid, final List<TLRPC.Message> msgs, final int idx, final boolean dropCaptions, final boolean showProgress) {
    if (idx >= msgs.size()) {
      if (showProgress) {
        DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Переслано: 100% (", "Переслано: 100% (", "Forwarded: 100% (") + msgs.size() + "/" + msgs.size() + ")", false);
        DrgPluginManager.H.postDelayed(() -> DrgPluginManager.updateProgressBanner("", true), 2500);
        DrgPluginManager.toast(DrgPluginManager.tr("Пересилання завершено: 100%", "Пересылка завершена: 100%", "Forwarding complete: 100%"));
      }
      return;
    }
    if (showProgress) {
      int pct = ((idx + 1) * 100) / msgs.size();
      DrgPluginManager.updateProgressBanner(DrgPluginManager.tr("Пересилання: ", "Пересылка: ", "Forwarding: ") + pct + "% (" + (idx + 1) + "/" + msgs.size() + ")", false);
    }
    TLRPC.Message m = msgs.get(idx);
    sendSingleMessageCopy(a, toDid, m, dropCaptions, 0, () -> {
      DrgPluginManager.H.postDelayed(() -> copySendList(a, toDid, msgs, idx + 1, dropCaptions, showProgress), showProgress ? 700L : 250L);
    });
  }

  private static void sendSingleMessageCopy(final int a, final long toDid, final TLRPC.Message m, final boolean dropCaptions, final int attempt, final Runnable onNext) {
    if (m == null) { onNext.run(); return; }
    boolean hasAttachMedia = m.media instanceof TLRPC.TL_messageMediaPhoto || m.media instanceof TLRPC.TL_messageMediaDocument;
    if (!hasAttachMedia) {
      if (m.message != null && !m.message.isEmpty()) {
        sendPlainText(a, toDid, m.message, m.entities);
      }
      onNext.run();
      return;
    }

    File f = null;
    try { f = FileLoader.getInstance(a).getPathToMessage(m); } catch (Throwable ignored) {}
    if (f == null || !f.exists() || f.length() == 0) {
      if (attempt == 0) {
        try { triggerMediaDownload(a, m); } catch (Throwable ignored) {}
      }
      if (attempt < 14) {
        DrgPluginManager.H.postDelayed(() -> sendSingleMessageCopy(a, toDid, m, dropCaptions, attempt + 1, onNext), 650L);
        return;
      }
      if (!dropCaptions && m.message != null && !m.message.isEmpty()) {
        sendPlainText(a, toDid, m.message, m.entities);
      }
      onNext.run();
      return;
    }

    String caption = dropCaptions ? null : (m.message != null && !m.message.isEmpty() ? m.message : null);
    ArrayList<TLRPC.MessageEntity> ents = (caption != null && m.entities != null && !m.entities.isEmpty()) ? new ArrayList<>(m.entities) : null;
    boolean sent = false;
    if (m.media instanceof TLRPC.TL_messageMediaPhoto) {
      sent = sendViaPrepareMedia(a, toDid, f.getAbsolutePath(), false, caption, ents);
    } else if (m.media instanceof TLRPC.TL_messageMediaDocument) {
      TLRPC.Document doc = m.media.document;
      boolean isVid = false;
      String mime = doc != null && doc.mime_type != null ? doc.mime_type : "application/octet-stream";
      if (doc != null && doc.attributes != null) {
        for (int i = 0; i < doc.attributes.size(); i++) {
          if (doc.attributes.get(i) instanceof TLRPC.TL_documentAttributeVideo) {
            TLRPC.TL_documentAttributeVideo va = (TLRPC.TL_documentAttributeVideo) doc.attributes.get(i);
            if (!va.round_message) isVid = true;
          }
        }
      }
      if (isVid) {
        sent = sendViaPrepareMedia(a, toDid, f.getAbsolutePath(), true, caption, ents);
      }
      if (!sent) {
        sent = sendViaPrepareDocument(a, toDid, f.getAbsolutePath(), mime, caption);
      }
    }
    if (!sent && caption != null) {
      sendPlainText(a, toDid, caption, ents);
    }
    onNext.run();
  }

  private static void sendPlainText(int a, long toDid, String text, ArrayList<TLRPC.MessageEntity> entities) {
    try {
      TLRPC.TL_messages_sendMessage sm = new TLRPC.TL_messages_sendMessage();
      sm.peer = MessagesController.getInstance(a).getInputPeer(toDid);
      sm.message = text;
      sm.random_id = RND.nextLong();
      if (entities != null && !entities.isEmpty()) {
        sm.entities = new ArrayList<>(entities);
        sm.flags |= 8;
      }
      ConnectionsManager.getInstance(a).sendRequest(sm, (res, err) -> {
        if (res instanceof TLRPC.Updates) {
          MessagesController.getInstance(a).processUpdates((TLRPC.Updates) res, false);
        }
      });
    } catch (Throwable ignored) {}
  }

  private static void triggerMediaDownload(int a, TLRPC.Message m) {
    if (m == null || m.media == null) return;
    FileLoader fl = FileLoader.getInstance(a);
    if (m.media instanceof TLRPC.TL_messageMediaDocument && m.media.document != null) {
      for (Method md : FileLoader.class.getDeclaredMethods()) {
        if ("loadFile".equals(md.getName())) {
          Class<?>[] pt = md.getParameterTypes();
          if (pt.length >= 2 && pt[0] == TLRPC.Document.class) {
            try {
              Object[] args = new Object[pt.length];
              args[0] = m.media.document;
              args[1] = m;
              for (int k = 2; k < pt.length; k++) args[k] = (pt[k] == int.class && k == 2) ? 3 : defaultVal(pt[k]);
              md.setAccessible(true);
              md.invoke(fl, args);
              return;
            } catch (Throwable ignored) {}
          }
        }
      }
    } else if (m.media instanceof TLRPC.TL_messageMediaPhoto && m.media.photo != null && m.media.photo.sizes != null && !m.media.photo.sizes.isEmpty()) {
      TLRPC.PhotoSize best = FileLoader.getClosestPhotoSizeWithSize(m.media.photo.sizes, 1280);
      if (best != null) {
        try {
          Object loc = ImageLocation.getForPhoto(best, m.media.photo);
          for (Method md : FileLoader.class.getDeclaredMethods()) {
            if ("loadFile".equals(md.getName())) {
              Class<?>[] pt = md.getParameterTypes();
              if (pt.length >= 2 && pt[0] == ImageLocation.class) {
                Object[] args = new Object[pt.length];
                args[0] = loc;
                args[1] = m;
                for (int k = 2; k < pt.length; k++) args[k] = defaultVal(pt[k]);
                md.setAccessible(true);
                md.invoke(fl, args);
                return;
              }
            }
          }
        } catch (Throwable ignored) {}
      }
    }
  }

  private static boolean sendViaPrepareMedia(int a, long toDid, String path, boolean isVideo, String caption, ArrayList<TLRPC.MessageEntity> entities) {
    try {
      Class<?> smiCls = Class.forName("org.telegram.messenger.SendMessagesHelper$SendingMediaInfo");
      Object info = smiCls.getDeclaredConstructor().newInstance();
      setObjField(info, "path", path);
      setBoolField(info, "isVideo", isVideo);
      if (caption != null && !caption.isEmpty()) {
        setObjField(info, "caption", caption);
        if (entities != null) setObjField(info, "entities", entities);
      }
      ArrayList<Object> list = new ArrayList<>();
      list.add(info);
      for (Method md : SendMessagesHelper.class.getDeclaredMethods()) {
        if ("prepareSendingMedia".equals(md.getName())) {
          Class<?>[] pt = md.getParameterTypes();
          if (pt.length >= 3 && pt[0] == AccountInstance.class && pt[1] == ArrayList.class && pt[2] == long.class) {
            Object[] args = new Object[pt.length];
            args[0] = AccountInstance.getInstance(a);
            args[1] = list;
            args[2] = toDid;
            for (int k = 3; k < pt.length; k++) args[k] = defaultVal(pt[k]);
            md.setAccessible(true);
            md.invoke(null, args);
            return true;
          }
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  private static boolean sendViaPrepareDocument(int a, long toDid, String path, String mime, String caption) {
    try {
      for (Method md : SendMessagesHelper.class.getDeclaredMethods()) {
        if ("prepareSendingDocument".equals(md.getName())) {
          Class<?>[] pt = md.getParameterTypes();
          if (pt.length >= 6 && pt[0] == AccountInstance.class && pt[1] == String.class && pt[2] == String.class && pt[4] == String.class && pt[5] == long.class) {
            Object[] args = new Object[pt.length];
            args[0] = AccountInstance.getInstance(a);
            args[1] = path;
            args[2] = path;
            args[3] = null;
            args[4] = mime;
            args[5] = toDid;
            for (int k = 6; k < pt.length; k++) args[k] = defaultVal(pt[k]);
            if (caption != null && !caption.isEmpty()) {
              for (int k = 6; k < pt.length; k++) {
                if (pt[k] == String.class) { args[k] = caption; break; }
              }
            }
            md.setAccessible(true);
            md.invoke(null, args);
            return true;
          }
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  // ===== Reflection helpers =====

  private static Object defaultVal(Class<?> c) {
    if (c == boolean.class) return Boolean.FALSE;
    if (c == int.class) return 0;
    if (c == long.class) return 0L;
    if (c == float.class) return 0f;
    if (c == double.class) return 0d;
    return null;
  }

  private static Field findField(Class<?> cls, String name) {
    if (cls == null || name == null) return null;
    ConcurrentHashMap<String, Object> byName = fieldCache.get(cls);
    if (byName != null) {
      Object cached = byName.get(name);
      if (cached != null) return (cached == MISSING_FIELD) ? null : (Field) cached;
    } else {
      byName = new ConcurrentHashMap<>();
      ConcurrentHashMap<String, Object> prev = fieldCache.putIfAbsent(cls, byName);
      if (prev != null) byName = prev;
    }
    Class<?> cur = cls;
    while (cur != null && cur != Object.class) {
      try {
        Field f = cur.getDeclaredField(name);
        f.setAccessible(true);
        byName.put(name, f);
        return f;
      } catch (Throwable ignored) {}
      cur = cur.getSuperclass();
    }
    byName.put(name, MISSING_FIELD);
    return null;
  }

  private static boolean getBoolField(Object o, String name) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) return f.getBoolean(o);
    } catch (Throwable ignored) {}
    return false;
  }

  private static void setBoolField(Object o, String name, boolean val) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) f.setBoolean(o, val);
    } catch (Throwable ignored) {}
  }

  private static int getIntField(Object o, String name) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) return f.getInt(o);
    } catch (Throwable ignored) {}
    return 0;
  }

  private static void setIntField(Object o, String name, int val) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) f.setInt(o, val);
    } catch (Throwable ignored) {}
  }

  private static long getLongField(Object o, String name) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) return f.getLong(o);
    } catch (Throwable ignored) {}
    return 0L;
  }

  private static void setObjField(Object o, String name, Object val) {
    try {
      Field f = findField(o.getClass(), name);
      if (f != null) f.set(o, val);
    } catch (Throwable ignored) {}
  }

  private static int parseWait(String e) {
    try { return Integer.parseInt(e.replaceAll("[^0-9]", "")); } catch (Throwable t) { return 15; }
  }
}
