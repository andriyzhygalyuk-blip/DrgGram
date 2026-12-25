import os, re, json, copy, shutil, subprocess, urllib.request
from PIL import Image, ImageDraw

run_no = int(os.environ.get("RUN_NO", "1") or "1")
new_vc = str(950000 + run_no)
if os.path.exists("gradle.properties"):
  with open("gradle.properties", "r", encoding="utf-8") as f: gp = f.read()
  gp = re.sub(r"APP_VERSION_CODE\s*=\s*\d+", f"APP_VERSION_CODE={new_vc}", gp)
  with open("gradle.properties", "w", encoding="utf-8") as f: f.write(gp)
for _du in ["TMessagesProj/src/main/java/org/telegram/messenger/DrgUpdate.java", "DrgUpdate.java"]:
  if os.path.exists(_du):
    with open(_du, "r", encoding="utf-8") as f: _ds = f.read()
    _ds2 = re.sub(r"(public\s+static\s+final\s+int\s+CURRENT_BUILD_NO\s*=\s*)\d+\s*;", rf"\g<1>{run_no};", _ds)
    if _ds2 != _ds:
      with open(_du, "w", encoding="utf-8") as f: f.write(_ds2)
print("[DrgUpdate] stamped CURRENT_BUILD_NO =", run_no)

def install_google_sans_brand():
  def fetch_bytes(url, ua="Mozilla/4.0"):
    try:
      req = urllib.request.Request(url, headers={"User-Agent": ua})
      with urllib.request.urlopen(req, timeout=15) as resp: return resp.read()
    except Exception: return None
  def is_valid_ttf(data):
    return data is not None and len(data) > 20000 and data[:4] in (b"\x00\x01\x00\x00", b"OTTO", b"true")
  bold_url = None
  css_data = fetch_bytes("https://fonts.googleapis.com/css?family=Google+Sans:700&subset=cyrillic,latin", ua="Mozilla/4.0")
  if css_data:
    css = css_data.decode("utf-8", errors="ignore")
    for blk in re.findall(r"@font-face\s*\{[^}]+\}", css, flags=re.S):
      wm = re.search(r"font-weight\s*:\s*(\d+)", blk)
      um = re.search(r"url\((https://[^)'\"]+\.ttf)\)", blk)
      if wm and um and wm.group(1) == "700": bold_url = um.group(1)
  data = None
  for u in [bold_url, "https://raw.githubusercontent.com/hprobotic/Google-Sans-Font/master/GoogleSans-Bold.ttf"]:
    if not u: continue
    d = fetch_bytes(u)
    if is_valid_ttf(d): data = d; break
  if data:
    for fd in ["TMessagesProj/assets/fonts", "TMessagesProj/src/main/assets/fonts"]:
      os.makedirs(fd, exist_ok=True)
      with open(os.path.join(fd, "drg_gs_bold.ttf"), "wb") as f: f.write(data)
  print("[DrgFont] Google Sans Bold (brand-only) installed:", len(data) if data else 0)
install_google_sans_brand()

wav_src = next((f for f in os.listdir(".") if f.lower().endswith((".wav", ".mp3", ".m4a", ".ogg"))), None)
for a_dir in ["TMessagesProj/assets", "TMessagesProj/src/main/assets", "TMessagesProj_AppStandalone/assets", "TMessagesProj_AppStandalone/src/main/assets", "TMessagesProj/src/main/res/raw"]:
  os.makedirs(a_dir, exist_ok=True)
  mp3_dst = os.path.join(a_dir, "drg_intro.mp3")
  if wav_src:
    try: subprocess.run(["ffmpeg", "-y", "-i", wav_src, "-vn", "-ar", "44100", "-ac", "2", "-b:a", "192k", mp3_dst], check=True)
    except Exception: shutil.copyfile(wav_src, mp3_dst)

cyr = str.maketrans("сСіІїЇоОаАеЕуУрРмМхХкКвВнНтТ", "cciiiiooaaeeyyppmmxxkkbbhhtt")
def norm(s): return s.translate(cyr).lower().replace(" ", "").replace("_", "").replace("-", "")
def find_user_img(keys):
  for f in os.listdir("."):
    if not f.lower().endswith(".png"): continue
    clean = norm(f)
    for k in keys:
      if clean == k or clean == "drggram" + k or k.replace(".png","") in clean: return f
  return None

def extract_arrow_transparent(im):
  im = im.convert("RGBA").resize((432, 432), Image.LANCZOS)
  mask = Image.new("L", (432, 432), 0)
  ImageDraw.Draw(mask).rounded_rectangle([46, 46, 386, 386], radius=80, fill=255)
  px, mx = im.load(), mask.load()
  for y in range(432):
    for x in range(432):
      if mx[x, y] == 0: px[x, y] = (0, 0, 0, 0)
      else:
        r, g, b, a = px[x, y]
        br = max(r, g, b)
        if br <= 38: px[x, y] = (0, 0, 0, 0)
        elif br < 72: px[x, y] = (r, g, b, int((br - 38) * 255 / 34))
  out = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
  scaled = im.resize((330, 330), Image.LANCZOS)
  out.paste(scaled, (51, 51), scaled)
  return out

f_map = {1:["drggrammain.png","main.png"],2:["drggramcrimson.png","crimson.png"],3:["drggramsunset.png","sunset.png"],4:["drggramcyan.png","cyan.png"],5:["drggramglitch.png","glitch.png"],6:["drggramvintage.png","vintage.png","matrix.png"]}
arrows, used_files = {}, set()
for idx, keys in f_map.items():
  fn = find_user_img(keys)
  if fn and os.path.exists(fn):
    try:
      with Image.open(fn) as im_in:
        ar = extract_arrow_transparent(im_in.copy()); ar.load(); arrows[idx] = ar; used_files.add(fn)
    except Exception: pass
rem_pngs = [f for f in sorted(os.listdir(".")) if f.lower().endswith(".png") and f not in used_files]
for idx in range(1, 7):
  if idx not in arrows and rem_pngs:
    try:
      with Image.open(rem_pngs.pop(0)) as im_in:
        ar = extract_arrow_transparent(im_in.copy()); ar.load(); arrows[idx] = ar
    except Exception: pass
if 1 not in arrows and len(arrows) > 0: arrows[1] = next(iter(arrows.values()))

res_xx = "TMessagesProj/src/main/res/drawable-xxhdpi"
os.makedirs(res_xx, exist_ok=True)
Image.new("RGBA", (432, 432), (10, 10, 12, 255)).save(os.path.join(res_xx, "drg_bg_black.png"))
def make_full_ic(ar, sz=(192, 192)):
  full_ic = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
  ImageDraw.Draw(full_ic).rounded_rectangle([16, 16, 416, 416], radius=96, fill=(10, 10, 12, 255))
  full_ic.paste(ar, (0, 0), ar)
  return full_ic.resize(sz, Image.LANCZOS)
if 1 in arrows:
  make_full_ic(arrows[1], (432, 432)).save(os.path.join(res_xx, "drg_intro_clean.png"))
  # Round splash icon for Android 12+ system splash screen (replaces blue Telegram plane)
  # Use original ultra-HD source image directly (3464x3464) + 2048px supersampling strictly inside 58% safe zone!
  _sp_src_fn = find_user_img(f_map[1])
  if _sp_src_fn and os.path.exists(_sp_src_fn):
    with Image.open(_sp_src_fn) as _sp_raw:
      _sp_raw = _sp_raw.convert("RGBA")
      sp_hi = 2048
      sp_pad = int(sp_hi * 0.21) # 58% diameter (strictly inside Android 12 66.6% circular splash mask)
      sp_diam = sp_hi - sp_pad * 2
      _sp_inner = _sp_raw.resize((sp_diam, sp_diam), Image.LANCZOS)
      _sp_mask = Image.new("L", (sp_hi, sp_hi), 0)
      ImageDraw.Draw(_sp_mask).ellipse([sp_pad, sp_pad, sp_hi - sp_pad, sp_hi - sp_pad], fill=255)
      _sp_bg = Image.new("RGBA", (sp_hi, sp_hi), (0, 0, 0, 0))
      _sp_bg.paste(_sp_inner, (sp_pad, sp_pad), _sp_inner)
      sp_im = Image.new("RGBA", (sp_hi, sp_hi), (0, 0, 0, 0))
      sp_im.paste(_sp_bg, (0, 0), _sp_mask)
      ImageDraw.Draw(sp_im).ellipse([sp_pad, sp_pad, sp_hi - sp_pad, sp_hi - sp_pad], outline=(56, 189, 248, 175), width=16)
      for _mod in ["TMessagesProj", "TMessagesProj_AppStandalone"]:
        for _dpi, _sz in [("drawable-xhdpi", 576), ("drawable-xxhdpi", 864), ("drawable-xxxhdpi", 1024)]:
          _sd = f"{_mod}/src/main/res/{_dpi}"
          os.makedirs(_sd, exist_ok=True)
          sp_im.resize((_sz, _sz), Image.LANCZOS).save(os.path.join(_sd, "drg_splash_round.png"))
for _st in ["TMessagesProj/src/main/res/values-v31/styles.xml", "TMessagesProj/src/main/res/values-night/styles.xml"]:
  if os.path.exists(_st):
    with open(_st, "r", encoding="utf-8") as _sf: _sc = _sf.read()
    _sc2 = _sc.replace("@drawable/tg_splash_320", "@drawable/drg_splash_round")
    if "values-night" in _st:
      _sc2 = _sc2.replace('<item name="android:windowSplashScreenBackground">#1f2732</item>', '<item name="android:windowSplashScreenBackground">#0a0a0e</item>')
    if _sc2 != _sc:
      with open(_st, "w", encoding="utf-8") as _sf: _sf.write(_sc2)
      print("[DrgSplash] Patched", _st)

fg_names = {1:"icon_foreground_sa.png",2:"icon_2_foreground_sa.png",3:"icon_3_foreground_sa.png",4:"icon_4_foreground_sa.png",5:"icon_5_foreground_sa.png",6:"icon_6_foreground_sa.png"}
for idx in range(1, 7):
  ar = arrows.get(idx, arrows.get(1))
  if ar:
    ar.save(os.path.join(res_xx, f"drg_fg_{idx}.png"))
    ar.save(os.path.join(res_xx, fg_names[idx]))

black_shape = '<?xml version="1.0" encoding="utf-8"?><shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle"><solid android:color="#FF0A0A0C"/><corners android:radius="24dp"/></shape>'
def make_adaptive_xml(idx):
  return f'<?xml version="1.0" encoding="utf-8"?><adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@drawable/drg_bg_black"/><foreground android:drawable="@drawable/drg_fg_{idx}"/></adaptive-icon>'

for m_dir in ["TMessagesProj/src/main/res/mipmap-anydpi-v26", "TMessagesProj_AppStandalone/src/main/res/mipmap-anydpi-v26"]:
  os.makedirs(m_dir, exist_ok=True)
  for idx in range(1, 7):
    with open(os.path.join(m_dir, f"drg_ic_{idx}.xml"), "w", encoding="utf-8") as f: f.write(make_adaptive_xml(idx))
for m_dir in ["TMessagesProj/src/main/res/mipmap-xxhdpi", "TMessagesProj_AppStandalone/src/main/res/mipmap-xxhdpi"]:
  os.makedirs(m_dir, exist_ok=True)
  for idx in range(1, 7):
    ar = arrows.get(idx, arrows.get(1))
    if ar: make_full_ic(ar, (144, 144)).save(os.path.join(m_dir, f"drg_ic_{idx}.png"))
  # Built-in Calculator icon for App Disguise drawer alias
  calc_ic = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
  cdraw = ImageDraw.Draw(calc_ic)
  cdraw.rounded_rectangle([8, 8, 248, 248], radius=56, fill=(26, 29, 36, 255))
  cdraw.rounded_rectangle([38, 38, 218, 96], radius=16, fill=(46, 53, 64, 255))
  cdraw.rounded_rectangle([38, 114, 118, 166], radius=14, fill=(64, 71, 86, 255))
  cdraw.rounded_rectangle([138, 114, 218, 166], radius=14, fill=(64, 71, 86, 255))
  cdraw.rounded_rectangle([38, 180, 118, 224], radius=14, fill=(64, 71, 86, 255))
  cdraw.rounded_rectangle([138, 180, 218, 224], radius=14, fill=(255, 159, 10, 255))
  calc_ic.resize((144, 144), Image.LANCZOS).save(os.path.join(m_dir, "drg_calc_ic.png"))

def get_dim(path):
  try:
    with Image.open(path) as im: return im.size
  except Exception: return (144, 144)

tg_title_keys = {"AppName", "AppNameBeta", "Page1Title"}
for root, _, files in os.walk("."):
  for f in files:
    if f == "strings.xml":
      try:
        with open(os.path.join(root, f), "r", encoding="utf-8") as file: sc = file.read()
        for km in re.finditer(r'<string\b[^>]*\bname="([A-Za-z_][A-Za-z0-9_]*)"[^>]*>\s*(?:Telegram(?:\s+Beta)?|Телеграм)\s*</string>', sc):
          tg_title_keys.add(km.group(1))
      except Exception: pass
tg_keys_alt = "|".join(sorted(tg_title_keys, key=len, reverse=True))
tg_getstr_re = re.compile(rf'(?:(?:org\.telegram\.messenger\.)?LocaleController\.|(?<![.\w]))getString\s*\(\s*(?:"(?:{tg_keys_alt})"\s*,\s*)?R\.string\.(?:{tg_keys_alt})\s*\)')
print("[DrgTitle] keys:", sorted(tg_title_keys))

rev_fg = {v: k for k, v in fg_names.items()}
mip_png_map = {"ic_launcher.png":1,"ic_launcher_round.png":1,"ic_launcher_drg.png":1,"ic_launcher_sa.png":1,"icon_2_sa.png":2,"icon_3_sa.png":3,"icon_4_sa.png":4,"icon_5_sa.png":5,"icon_6_sa.png":6,"icon_2_round_sa.png":2,"icon_3_round_sa.png":3,"icon_4_round_sa.png":4,"icon_5_round_sa.png":5,"icon_6_round_sa.png":6,"icon_2_launcher.png":2,"icon_3_launcher.png":3,"icon_4_launcher.png":4,"icon_5_launcher.png":5,"icon_6_launcher.png":6,"icon_2_launcher_round.png":2,"icon_3_launcher_round.png":3,"icon_4_launcher_round.png":4,"icon_5_launcher_round.png":5,"icon_6_launcher_round.png":6}
mip_xml_map = {k.replace(".png",".xml"): v for k, v in mip_png_map.items()}
ctrl_slots = {"DEFAULT":1,"NOX":2,"PREMIUM":3,"AQUA":4,"TURBO":5,"VINTAGE":6}
man_slots = {"DefaultIcon":1,"NoxIcon":2,"PremiumIcon":3,"AquaIcon":4,"TurboIcon":5,"VintageIcon":6}
logo_files = []

for root, _, files in os.walk("."):
  for f in files:
    p = os.path.join(root, f)
    try:
      if f.startswith("icon_") and "foreground" in f and f.endswith(".xml"): os.remove(p); continue
      if ("icon_" in f or "ic_launcher") and "background" in f and f.endswith(".xml"):
        with open(p, "w", encoding="utf-8") as file: file.write(black_shape); continue
      if f in mip_xml_map and "mipmap" in root:
        with open(p, "w", encoding="utf-8") as file: file.write(make_adaptive_xml(mip_xml_map[f])); continue
      if f in rev_fg:
        ar = arrows.get(rev_fg[f], arrows.get(1))
        if ar: ar.resize(get_dim(p), Image.LANCZOS).save(p)
      elif f in mip_png_map or f == "intro_tg_plane.png":
        ar = arrows.get(mip_png_map.get(f, 1), arrows.get(1))
        if ar: make_full_ic(ar, get_dim(p)).save(p)
      elif f == "notification.png" and 1 in arrows: arrows[1].resize(get_dim(p), Image.LANCZOS).save(p)
      elif "background" in f and f.endswith(".png") and ("icon_" in f or "ic_launcher" in f): Image.new("RGBA", get_dim(p), (10, 10, 12, 255)).save(p)
      if f == "LauncherIconController.java":
        with open(p, "r", encoding="utf-8") as file: s = file.read()
        for k, idx in ctrl_slots.items():
          s = re.sub(rf"{k}\s*\(\s*\"[^\"]+\"\s*,\s*[^,]+\s*,\s*[^,]+", f'{k}("DrgIcon{idx}", R.drawable.drg_bg_black, R.drawable.drg_fg_{idx}', s)
        s = s.replace(", true)", ", false)")
        s = re.sub(r"(public\s+static\s+void\s+tryFixLauncherIconIfNeeded\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isDrawerDisguised()) return;", s, count=1)
        with open(p, "w", encoding="utf-8") as file: file.write(s)
      elif f in ("build.gradle", "build.gradle.kts"):
        with open(p, "r", encoding="utf-8") as file: c = file.read()
        c = c.replace('applicationIdSuffix ".web"', 'applicationIdSuffix ".drggram"').replace("applicationIdSuffix '.web'", "applicationIdSuffix '.drggram'")
        c = re.sub(rf'(resValue[\s(]+["\']string["\']\s*,\s*["\'](?:{tg_keys_alt})["\']\s*,\s*)["\'][^"\']*["\']', r'\1"DrgGram"', c)
        c = re.sub(r'(?m)^(\s*minSdk(?:Version)?\s+)23\b', r'\g<1>24', c)
        if os.environ.get("FAST_BUILD") == "1" and ("TMessagesProj" + os.sep) in p: c = re.sub(r"path\s+['\"]jni/CMakeLists\.txt['\"]", "// prebuilt", c)
        with open(p, "w", encoding="utf-8") as file: file.write(c)
      elif f == "google-services.json":
        with open(p, "r", encoding="utf-8") as file: gs = json.load(file)
        if "client" in gs and len(gs["client"]) > 0:
          for pkg in ["org.telegram.messenger.drggram", "org.telegram.messenger.drggram.web"]:
            nc = copy.deepcopy(gs["client"][0])
            nc["client_info"]["android_client_info"]["package_name"] = pkg
            gs["client"].append(nc)
        with open(p, "w", encoding="utf-8") as file: json.dump(gs, file, indent=2)
      elif f == "AndroidManifest.xml":
        with open(p, "r", encoding="utf-8") as file: m = file.read()
        m = m.replace("org.telegram.messenger.web.", "org.telegram.messenger.drggram.")
        if "FOREGROUND_SERVICE_REMOTE_MESSAGING" not in m and "<application" in m:
          m = m.replace("<application", '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_REMOTE_MESSAGING"/>\n    <application', 1)
        if "largeHeap" not in m: m = m.replace("<application", '<application android:largeHeap="true"', 1)
        for perm in ["RECEIVE_SMS", "READ_SMS"]:
          m = re.sub(rf'<uses-permission\b(?:(?!</uses-permission>|/>|>).)*?android\.permission\.{perm}(?:(?!</uses-permission>|/>|>).)*?(?:/>|>\s*</uses-permission>)\s*', '', m, flags=re.S)
        def fix_notif_svc(mt):
          tag = mt.group(0)
          if "foregroundServiceType" in tag:
            return re.sub(r'android:foregroundServiceType\s*=\s*"[^"]*"', 'android:foregroundServiceType="remoteMessaging"', tag)
          return (tag[:-2] + ' android:foregroundServiceType="remoteMessaging"/>') if tag.endswith("/>") else (tag[:-1] + ' android:foregroundServiceType="remoteMessaging">')
        m = re.sub(r'<service\b[^>]*android:name\s*=\s*"(?:org\.telegram\.messenger\.)?\.?NotificationsService"[^>]*(?:/>|>)', fix_notif_svc, m, flags=re.S)
        for al, idx in man_slots.items():
          def fix_al(mt, i=idx):
            t = re.sub(r'\s*android:(roundIcon|icon|name)="[^"]*"', '', mt.group(0))
            return t[:-1] + f' android:name="org.telegram.messenger.DrgIcon{i}" android:icon="@mipmap/drg_ic_{i}" android:roundIcon="@mipmap/drg_ic_{i}">'
          m = re.sub(rf"<activity-alias[^>]*{al}[^>]*>", fix_al, m, flags=re.S)
        if "DrgCrashActivity" not in m and "</application>" in m and ("TMessagesProj" + os.sep + "src") in p:
          m = m.replace("</application>", '<activity android:name="org.telegram.messenger.DrgCrashActivity" android:process=":drg_crash" android:exported="false" android:theme="@android:style/Theme.DeviceDefault.NoActionBar"/></application>')
        if "DrgCalcIcon" not in m and "</application>" in m and ("TMessagesProj" + os.sep + "src") in p:
          m = m.replace("</application>", '<activity-alias android:enabled="false" android:name="org.telegram.messenger.DrgCalcIcon" android:label="Calculator" android:targetActivity="org.telegram.ui.LaunchActivity" android:icon="@mipmap/drg_calc_ic" android:roundIcon="@mipmap/drg_calc_ic" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/><category android:name="android.intent.category.MULTIWINDOW_LAUNCHER"/></intent-filter></activity-alias></application>')
        if "DrgSecurityReceiver" not in m and "</application>" in m and ("TMessagesProj" + os.sep + "src") in p:
          m = m.replace("</application>", '<receiver android:name="org.telegram.messenger.DrgSecurityReceiver" android:exported="false"><intent-filter><action android:name="android.intent.action.BOOT_COMPLETED"/><action android:name="org.telegram.messenger.DRG_SEC_ALARM"/></intent-filter></receiver></application>')
        if "TelemetryInitializer" not in m and "xmlns:tools" in m and "</application>" in m and ("TMessagesProj_AppStandalone" + os.sep + "src") in p:
          m = m.replace("</application>", '<provider android:name="ai.onnxruntime.TelemetryInitializer" android:authorities="${applicationId}.onnxruntime_telemetry_initializer" tools:node="remove"/></application>')
        with open(p, "w", encoding="utf-8") as file: file.write(m)
      elif f == "strings.xml":
        with open(p, "r", encoding="utf-8") as file: c = file.read()
        for k in tg_title_keys: c = re.sub(rf'(<string\b[^>]*\bname="{k}"[^>]*>).*?(</string>)', r'\1DrgGram\2', c, flags=re.S)
        c = re.sub(r'(<string\b[^>]*>)\s*(?:Telegram(?:\s+Beta)?|Телеграм)\s*(</string>)', r'\1DrgGram\2', c)
        c = re.sub(r'(<string\b[^>]*\bname="Page\d+(?:Title|Message)"[^>]*>)(.*?)(</string>)', lambda m: m.group(1) + m.group(2).replace("Telegram", "DrgGram") + m.group(3), c, flags=re.S)
        with open(p, "w", encoding="utf-8") as file: file.write(c)
      elif f.endswith(".java") and ("TMessagesProj" + os.sep) in p and not f.startswith("Drg"):
        with open(p, "r", encoding="utf-8") as file: jc = file.read()
        orig = jc
        jc = re.sub(r"\b(audioRecorder|audioRecord)\.read\s*\(", r"org.telegram.messenger.DrgPluginManager.readAudio(\1, ", jc)
        jc = jc.replace("LocaleController.getString(R.string.AddAccount)", "org.telegram.messenger.DrgPluginManager.formatAddAccountLabel(LocaleController.getString(R.string.AddAccount))")
        jc = jc.replace("getString(R.string.AddAccount)", "org.telegram.messenger.DrgPluginManager.formatAddAccountLabel(getString(R.string.AddAccount))")
        jc = tg_getstr_re.sub('"DrgGram"', jc)
        if "telegram_logo_2" in jc:
          jc2 = re.sub(r"\.setImageResource\s*\(\s*(?:org\.telegram\.messenger\.)?R\.drawable\.telegram_logo_2\s*\)", ".setImageDrawable(org.telegram.ui.ActionBar.ActionBar.drgLogoDrawable())", jc)
          jc2 = re.sub(r"\bContextCompat\.getDrawable\s*\(\s*[^,)]+,\s*(?:org\.telegram\.messenger\.)?R\.drawable\.telegram_logo_2\s*\)", "org.telegram.ui.ActionBar.ActionBar.drgLogoDrawable()", jc2)
          jc2 = re.sub(r"(?<![.\w])(?:(?:getContext\(\)|context|getParentActivity\(\)|ApplicationLoader\.applicationContext)\.)?(?:getResources\(\)\.)?getDrawable\s*\(\s*(?:org\.telegram\.messenger\.)?R\.drawable\.telegram_logo_2\s*\)", "org.telegram.ui.ActionBar.ActionBar.drgLogoDrawable()", jc2)
          if jc2 != jc: jc = jc2; logo_files.append(f)
          else: logo_files.append(f + "(UNMATCHED)")
        if jc != orig:
          with open(p, "w", encoding="utf-8") as file: file.write(jc)
    except Exception: pass
print("[DrgLogo] files:", logo_files)

J = "TMessagesProj/src/main/java/org/telegram/"
def patch(rel, pat, rep, cnt=1):
  p = J + rel
  if os.path.exists(p):
    with open(p, "r", encoding="utf-8") as f: s = f.read()
    s2, k = re.subn(pat, rep, s, count=cnt, flags=re.S)
    if k > 0:
      with open(p, "w", encoding="utf-8") as f: f.write(s2)
    return k
  return 0

def patch_apk_mime():
  p = J + "messenger/AndroidUtilities.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "fixApkMime" in s: return
  out, i, n = [], 0, len(s)
  tok = ".setDataAndType("
  while i < n:
    idx = s.find(tok, i)
    if idx < 0: out.append(s[i:]); break
    out.append(s[i:idx])
    j = idx + len(tok); depth, comma, end = 1, -1, -1; in_str, esc = False, False
    while j < n and depth > 0:
      ch = s[j]
      if in_str:
        if esc: esc = False
        elif ch == "\\": esc = True
        elif ch == '"': in_str = False
      else:
        if ch == '"': in_str = True
        elif ch == "(": depth += 1
        elif ch == ")":
          depth -= 1
          if depth == 0: end = j; break
        elif ch == "," and depth == 1 and comma < 0: comma = j
      j += 1
    if comma > 0 and end > comma:
      a1, a2 = s[idx + len(tok):comma].strip(), s[comma + 1:end].strip()
      if re.match(r"^[A-Za-z_][A-Za-z0-9_]*$", a1): out.append(f".setDataAndType({a1}, org.telegram.messenger.DrgPluginManager.fixApkMime({a1}, {a2}))")
      else: out.append(s[idx:end + 1])
      i = end + 1
    else: out.append(tok); i = idx + len(tok)
  with open(p, "w", encoding="utf-8") as f: f.write("".join(out))
patch_apk_mime()

# Original Telegram fonts preserved (no Google Sans hooks)

# Disable smooth transitions ("view_animations") by default; users can still enable them in Power Saving / Chat Settings
va_cnt = 0
for r, _, fs in os.walk(J):
  for fn in fs:
    if fn.endswith(".java"):
      rel_va = os.path.relpath(os.path.join(r, fn), J).replace("\\", "/")
      va_cnt += patch(rel_va, r'getBoolean\s*\(\s*"view_animations"\s*,\s*true\s*\)', 'getBoolean("view_animations", false)', 0)
print("[DrgAnim] view_animations default=false patched:", va_cnt)

# Keep animated emojis in chat list & messages looping continuously
for rel_anim in ["ui/Components/AnimatedEmojiDrawable.java", "ui/Cells/DialogCell.java"]:
  patch(rel_anim, r"(\.setAutoRepeatTimeout\s*\()[^;{}]*?(\)\s*;)", r"\g<1>0L\2", 0)
  patch(rel_anim, r"(\.setAutoRepeatCount\s*\()[^;{}]*?(\)\s*;)", r"\g<1>-1\2", 0)
  patch(rel_anim, r"\.setAutoRepeat\s*\(\s*[23]\s*\)", ".setAutoRepeat(1)", 0)

def find_brace_end(s, start_after_open):
  i, n, depth = start_after_open, len(s), 1
  in_str = in_chr = in_lc = in_bc = esc = False
  while i < n and depth > 0:
    ch, nx = s[i], (s[i + 1] if i + 1 < n else "")
    if in_lc:
      if ch == "\n": in_lc = False
      i += 1
    elif in_bc:
      if ch == "*" and nx == "/": in_bc = False; i += 2
      else: i += 1
    elif in_str:
      if esc: esc = False
      elif ch == "\\": esc = True
      elif ch == '"': in_str = False
      i += 1
    elif in_chr:
      if esc: esc = False
      elif ch == "\\": esc = True
      elif ch == "'": in_chr = False
      i += 1
    else:
      if ch == "/" and nx == "/": in_lc = True; i += 2
      elif ch == "/" and nx == "*": in_bc = True; i += 2
      elif ch == '"': in_str = True; i += 1
      elif ch == "'": in_chr = True; i += 1
      elif ch == "{": depth += 1; i += 1
      elif ch == "}":
        depth -= 1
        if depth == 0: return i
        i += 1
      else: i += 1
  return i

def patch_record_circle_orb():
  p = J + "ui/Components/ChatActivityEnterView.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "drgOnDrawOrig" in s: return
  m_rc = re.search(r"\bclass\s+RecordCircle\s+extends\s+View\b[^{]*\{", s)
  if not m_rc:
    print("[DrgEffects] RecordCircle class not found")
    return
  rc_end = find_brace_end(s, m_rc.end())
  rc_body = s[m_rc.end():rc_end]
  m_od = re.search(r"((?:@Override\s+)?(?:public|protected)\s+void\s+onDraw\s*\(\s*(?:final\s+)?Canvas\s+(\w+)\s*\)\s*\{)", rc_body)
  if not m_od:
    print("[DrgEffects] RecordCircle.onDraw not found")
    return
  hdr, cv = m_od.group(1), m_od.group(2)
  rep = (
    f"{hdr} drawingCircleRadius = 0f; drgOnDrawOrig({cv}); "
    f"if (drawingCircleRadius > org.telegram.messenger.AndroidUtilities.dp(3)) "
    f"org.telegram.messenger.DrgEffects.drawRecordOrbOnCanvas({cv}, getAlpha(), drawingCx, drawingCy, drawingCircleRadius, progressToSendButton, progressToSeekbarStep3, hasRecordVideo && isInVideoMode(), micDrawable, cameraDrawable, sendDrawable); "
    f"}} private void drgOnDrawOrig(Canvas {cv}) {{"
  )
  rc_body2 = rc_body[:m_od.start()] + rep + rc_body[m_od.end():]
  with open(p, "w", encoding="utf-8") as f:
    f.write(s[:m_rc.end()] + rc_body2 + s[rc_end:])
  print("[DrgEffects] RecordCircle.onDraw patched OK")
patch_record_circle_orb()

def patch_send_button_orb():
  p = J + "ui/Components/ChatActivityEnterView.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "drawSendButtonOrb(" in s: return
  m_sb = re.search(r"\bclass\s+SendButton\s+extends\s+View\b[^{]*\{", s)
  if not m_sb:
    print("[DrgEffects] SendButton class not found")
    return
  sb_end = find_brace_end(s, m_sb.end())
  sb_body = s[m_sb.end():sb_end]
  pat = r"canvas\.drawRoundRect\s*\(\s*backgroundRect\s*,\s*dp\s*\(\s*RADIUS\s*\)\s*,\s*dp\s*\(\s*RADIUS\s*\)\s*,\s*backgroundPaint\s*\)\s*;"
  sb_body2, k = re.subn(pat, "org.telegram.messenger.DrgEffects.drawSendButtonOrb(canvas, backgroundRect, dp(RADIUS), this);", sb_body, count=1)
  if k == 0:
    print("[DrgEffects] SendButton backgroundRect draw not found")
    return
  with open(p, "w", encoding="utf-8") as f:
    f.write(s[:m_sb.end()] + sb_body2 + s[sb_end:])
  print("[DrgEffects] SendButton.onDraw patched OK")
patch_send_button_orb()

def parse_simple_params(params):
  if "<" in params: return None
  parts = [x.strip() for x in params.split(",") if x.strip()]
  if not parts: return None
  parsed = []
  for x in parts:
    clean = re.sub(r"@[A-Za-z0-9_.]+(?:\([^)]*\))?\s*", "", x).strip()
    toks = clean.split()
    if len(toks) < 2 or not re.match(r"^[A-Za-z_][A-Za-z0-9_]*$", toks[-1]): return None
    parsed.append((toks[:-1], toks[-1]))
  return parsed

def patch_actionbar_helpers():
  p = J + "ui/ActionBar/ActionBar.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "drgLogoDrawable(" in s: return
  helper = '''
  public static android.graphics.drawable.Drawable drgLogoDrawable() {
    return org.telegram.messenger.DrgStyle.makeShimmerLogoDrawable(21.5f, false);
  }
  public org.telegram.ui.ActionBar.BaseFragment drgGetParentFragment() {
    return parentFragment;
  }
  public boolean drgIsChatActionBar() {
    return parentFragment instanceof org.telegram.ui.ChatActivity;
  }
  public boolean drgIsMainTitleBar() {
    return !(parentFragment instanceof org.telegram.ui.ChatActivity) && !(parentFragment instanceof org.telegram.ui.ProfileActivity);
  }
  public static CharSequence drgFixTitle(CharSequence v) {
    if (v == null) return null;
    String s = v.toString();
    String t = s.trim();
    if ("Telegram".equalsIgnoreCase(t) || "Telegram Beta".equalsIgnoreCase(t) || "\\u0422\\u0435\\u043b\\u0435\\u0433\\u0440\\u0430\\u043c".equalsIgnoreCase(t)) return "DrgGram";
    int idx = s.indexOf("Telegram");
    if (idx >= 0 && idx <= 2) {
      int end = s.startsWith("Telegram Beta", idx) ? (idx + 13) : (idx + 8);
      String rest = s.substring(end).trim();
      boolean blocked = rest.length() > 3 && rest.matches("^[A-Za-z\\u0400-\\u04FF].*");
      if (!blocked) {
        if (v instanceof android.text.Spanned) {
          android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(v);
          sb.replace(idx, end, "DrgGram");
          return sb;
        } else if (rest.isEmpty()) {
          return "DrgGram";
        }
      }
    }
    return v;
  }
'''
  lb = s.rfind("}")
  if lb > 0:
    with open(p, "w", encoding="utf-8") as f: f.write(s[:lb] + helper + s[lb:])
patch_actionbar_helpers()

def patch_title_methods(rel, is_actionbar):
  p = J + rel
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "DrgTitlePatched" in s: return
  cnt = [0]
  def repl(m):
    hdr, mname, params, tail = m.group(1), m.group(2), m.group(3), m.group(4)
    parsed = parse_simple_params(params)
    if not parsed: return m.group(0)
    t0s, vname = " ".join(parsed[0][0]), parsed[0][1]
    if "CharSequence" not in t0s and "String" not in t0s: return m.group(0)
    extras = [nm for _, nm in parsed[1:]]
    arg0 = "_drgF.toString()" if ("String" in t0s and "CharSequence" not in t0s) else "_drgF"
    call_args = ", ".join([arg0] + extras)
    cond = "drgIsMainTitleBar() && " if is_actionbar else ""
    cnt[0] += 1
    return f'{hdr}{mname}({params}{tail} /*DrgTitlePatched*/ if ({cond}{vname} != null) {{ CharSequence _drgF = org.telegram.ui.ActionBar.ActionBar.drgFixTitle({vname}); if (_drgF != {vname}) {{ {mname}({call_args}); return; }} }}'
  s2 = re.sub(r"(?m)^([ \t]*(?:@[A-Za-z0-9_.]+(?:\([^)]*\))?\s+)*(?:public|protected)\s+(?:final\s+)?void\s+)(setTitle|setTitleAnimated)\s*\(([^)]*)(\)\s*\{)", repl, s)
  print(f"[DrgTitle] {rel} patched={cnt[0]}")
  if s2 != s:
    with open(p, "w", encoding="utf-8") as f: f.write(s2)

patch_title_methods("ui/ActionBar/ActionBar.java", True)
patch_title_methods("ui/Stories/DialogStoriesCell.java", False)
patch("ui/Stories/DialogStoriesCell.java", r"addView\s*\(\s*telegramLogoView\s*,\s*LayoutHelper\.createFrame\s*\(\s*90\s*,\s*22\s*\)\s*\)\s*;", "addView(telegramLogoView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 26));", 0)
patch("ui/Stories/DialogStoriesCell.java", r"(telegramLogoView\.setTranslationY\s*\([^;]*?)4\.333f", r"\g<1>2.333f", 0)

patch("ui/ActionBar/SimpleTextView.java", r"(public\s+boolean\s+setText\s*\(\s*CharSequence\s+(\w+)\s*,\s*boolean\s+(\w+)\s*\)\s*\{)", r'\1 if (\2 != null) { android.view.ViewParent _p = getParent(); for (int _k = 0; _k < 6 && _p != null; _k++, _p = _p.getParent()) { String _cn = _p.getClass().getSimpleName(); if (_cn.contains("ChatAvatarContainer") || _cn.contains("DialogCell")) break; if (_p instanceof org.telegram.ui.ActionBar.ActionBar) { if (((org.telegram.ui.ActionBar.ActionBar) _p).drgIsMainTitleBar()) \2 = org.telegram.ui.ActionBar.ActionBar.drgFixTitle(\2); break; } if (_cn.contains("DialogStoriesCell")) { \2 = org.telegram.ui.ActionBar.ActionBar.drgFixTitle(\2); break; } } }', 1)

def patch_animated_text_view():
  p = J + "ui/Components/AnimatedTextView.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "DrgAtvPatched" in s: return
  drw_ranges = [(dm.start(), find_brace_end(s, dm.end())) for dm in re.finditer(r"\bclass\s+AnimatedTextDrawable\b[^{]*\{", s)]
  cnt = [0]
  def repl(m):
    in_drw = any(a <= m.start() < b for a, b in drw_ranges)
    hdr, params, tail = m.group(1), m.group(2), m.group(3)
    parsed = parse_simple_params(params)
    if not parsed: return m.group(0)
    t0s, vname = " ".join(parsed[0][0]), parsed[0][1]
    if "CharSequence" not in t0s: return m.group(0)
    call_args = ", ".join(["_drgF"] + [nm for _, nm in parsed[1:]])
    cnt[0] += 1
    if in_drw:
      return f'{hdr}{params}{tail} /*DrgAtvPatched*/ if ({vname} != null) {{ android.graphics.drawable.Drawable.Callback _cb = getCallback(); if (_cb instanceof android.view.View) {{ android.view.ViewParent _p = ((android.view.View) _cb).getParent(); String _vcn = _cb.getClass().getSimpleName(); boolean _ok = _vcn.contains("DialogStoriesCell") || _vcn.contains("ActionBar") || _vcn.contains("DialogsActivity"); for (int _k = 0; !_ok && _k < 6 && _p != null; _k++, _p = _p.getParent()) {{ String _cn = _p.getClass().getSimpleName(); if (_cn.contains("ChatAvatarContainer") || _cn.contains("DialogCell")) break; if ((_p instanceof org.telegram.ui.ActionBar.ActionBar && ((org.telegram.ui.ActionBar.ActionBar) _p).drgIsMainTitleBar()) || _cn.contains("DialogStoriesCell")) _ok = true; }} if (_ok) {{ CharSequence _drgF = org.telegram.ui.ActionBar.ActionBar.drgFixTitle({vname}); if (_drgF != {vname}) {{ setText({call_args}); return; }} }} }} }}'
    return f'{hdr}{params}{tail} /*DrgAtvPatched*/ if ({vname} != null) {{ android.view.ViewParent _p = getParent(); for (int _k = 0; _k < 6 && _p != null; _k++, _p = _p.getParent()) {{ String _cn = _p.getClass().getSimpleName(); if (_cn.contains("ChatAvatarContainer") || _cn.contains("DialogCell")) break; if ((_p instanceof org.telegram.ui.ActionBar.ActionBar && ((org.telegram.ui.ActionBar.ActionBar) _p).drgIsMainTitleBar()) || _cn.contains("DialogStoriesCell")) {{ CharSequence _drgF = org.telegram.ui.ActionBar.ActionBar.drgFixTitle({vname}); if (_drgF != {vname}) {{ setText({call_args}); return; }} break; }} }} }}'
  s2 = re.sub(r"(?m)^([ \t]*(?:@[A-Za-z0-9_.]+(?:\([^)]*\))?\s+)*(?:public|protected)\s+(?:final\s+)?void\s+setText\s*\()([^)]*)(\)\s*\{)", repl, s)
  print(f"[DrgTitle] AnimatedTextView patched={cnt[0]}")
  if s2 != s:
    with open(p, "w", encoding="utf-8") as f: f.write(s2)
patch_animated_text_view()

def patch_locale_controller():
  p = J + "messenger/LocaleController.java"
  if not os.path.exists(p): return
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "drgBrand(" in s: return
  has_beta_res = False
  for r, _, fs in os.walk("TMessagesProj/src/main/res"):
    if "strings.xml" in fs:
      try:
        if 'name="AppNameBeta"' in open(os.path.join(r, "strings.xml"), encoding="utf-8").read(): has_beta_res = True; break
      except Exception: pass
  beta_cond = " || stringRes == R.string.AppNameBeta" if has_beta_res else ""
  s = re.sub(r"(@Nullable\s+private\s+String\s+)getStringV2(\s*\(\s*String\s+key\s*,\s*@StringRes\s+int\s+stringRes\s*,\s*String\s+fallback\s*\)\s*\{)", f'@Nullable\n    private String getStringV2(String key, @StringRes int stringRes, String fallback) {{\n        if (stringRes == R.string.AppName{beta_cond} || "AppName".equals(key) || "AppNameBeta".equals(key)) return "DrgGram";\n        return drgBrand(getStringV2Raw(key, stringRes, fallback));\n    }}\n\n    \\1getStringV2Raw\\2', s, count=1)
  s = re.sub(r"(public\s+static\s+String\s+)getServerString(\s*\(\s*String\s+key\s*\)\s*\{)", 'public static String getServerString(String key) {\n        if ("AppName".equals(key) || "AppNameBeta".equals(key)) return "DrgGram";\n        return drgBrand(getServerStringRaw(key));\n    }\n\n    private static String getServerStringRaw\\2', s, count=1)
  s = re.sub(r"(private\s+String\s+)getLocalizedString(\s*\(\s*String\s+key\s*\)\s*\{)", 'private String getLocalizedString(String key) {\n        if ("AppName".equals(key) || "AppNameBeta".equals(key)) return "DrgGram";\n        return drgBrand(getLocalizedStringRaw(key));\n    }\n\n    \\1getLocalizedStringRaw\\2', s, count=1)
  helper = r'''
    private static final java.util.regex.Pattern DRG_BRAND_PAT = java.util.regex.Pattern.compile(
        "(?<![./@\\w])Telegram(?:\\s+Beta)?(?!\\.(?:org|me|com|dog|dev)\\b)(?![/\\w])|(?<![\\p{L}\\d_])(?:\\u0422\\u0435\\u043b\\u0435\\u0433\\u0440\\u0430\\u043c|\\u0422\\u0435\\u043b\\u0435\\u0433\\u0440\\u0430\\u043c\\u043c)(?![\\p{L}\\d_])",
        java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
    );
    private static String drgBrand(String s) {
        if (s == null || s.isEmpty()) return s;
        if (s.indexOf('T') < 0 && s.indexOf('t') < 0 && s.indexOf('\u0422') < 0 && s.indexOf('\u0442') < 0) return s;
        return DRG_BRAND_PAT.matcher(s).replaceAll("DrgGram");
    }
'''
  lb = s.rfind("}")
  if lb > 0:
    with open(p, "w", encoding="utf-8") as f: f.write(s[:lb] + helper + s[lb:])
    print("[DrgTitle] LocaleController getStringV2 patched OK")

patch("ui/IntroActivity.java", r"return\s+fragmentView\s*;", "org.telegram.messenger.DrgPluginManager.applyIntroLogoOverlay(fragmentView); return fragmentView;", 0)
patch("ui/IntroActivity.java", r"headerTextView\.setText\([^)]*\);", 'headerTextView.setText("DrgGram");', 0)
patch("ui/IntroActivity.java", r"LocaleController\.getString\(messages\[(\w+)\]\)", r'LocaleController.getString(messages[\1]).replace("Telegram", "DrgGram")', 0)
patch("ui/ActionBar/ActionBarMenuSubItem.java", r"(public\s+void\s+setTextAndIcon\s*\(\s*CharSequence\s+(\w+)\s*,\s*int\s+(\w+)[^)]*\)\s*\{)", r'\1 if (\2 != null && \2.toString().contains("/100)")) { org.telegram.messenger.DrgPluginManager.attachAccountReorderHook(this, textView); }', 0)
patch("ui/ActionBar/ActionBarPopupWindow.java", r"(public\s+void\s+showAsDropDown\s*\([^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgProxy.onPopupShown(this); org.telegram.messenger.DrgEffects.stylePopupGlass(this);", 0)
patch("ui/ActionBar/ActionBarPopupWindow.java", r"(public\s+void\s+showAtLocation\s*\([^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgProxy.onPopupShown(this); org.telegram.messenger.DrgEffects.stylePopupGlass(this);", 0)
patch("ui/ActionBar/BottomSheet.java", r"(public\s+void\s+show\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isGateLocked()) return; org.telegram.messenger.DrgProxy.onBottomSheetShown(this);", 0)
patch("ui/ActionBar/AlertDialog.java", r"(public\s+void\s+show\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isGateLocked()) return;", 1)
patch("ui/ActionBar/BaseFragment.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 if (this instanceof org.telegram.ui.ProxyListActivity) { org.telegram.messenger.DrgProxy.attachToNativeProxyList(this, fragmentView); } else if (this instanceof org.telegram.ui.LoginActivity) { org.telegram.messenger.DrgProxy.attachLoginProxyButton(this, fragmentView); }", 0)
patch("ui/ActionBar/BaseFragment.java", r"(public\s+void\s+onTransitionAnimationEnd\s*\(\s*boolean\s+(\w+)\s*,\s*boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (\2 && this instanceof org.telegram.ui.ProxyListActivity) { org.telegram.messenger.DrgProxy.attachToNativeProxyList(this, fragmentView); } else if (\2 && this instanceof org.telegram.ui.LoginActivity) { org.telegram.messenger.DrgProxy.attachLoginProxyButton(this, fragmentView); }", 0)
patch("ui/LoginActivity.java", r"(return\s+fragmentView\s*;)", r"org.telegram.messenger.DrgProxy.attachLoginProxyButton(LoginActivity.this, fragmentView); \1", 0)
patch("ui/LoginActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgProxy.attachLoginProxyButton(LoginActivity.this, fragmentView);", 0)
patch("ui/ProxyListActivity.java", r"(return\s+fragmentView\s*;)", r"org.telegram.messenger.DrgProxy.attachToNativeProxyList(this, fragmentView); \1", 0)
patch("ui/ProxyListActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgProxy.attachToNativeProxyList(this, fragmentView);", 0)
patch("ui/ProxyListActivity.java", r"((?:private|public|protected)\s+void\s+checkProxyList\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgProxy.regRecheck(this, () -> checkProxyList());", 0)
patch("messenger/ApplicationLoader.java", r"(super\.onCreate\s*\(\s*\)\s*;)", r'\1 org.telegram.messenger.DrgCrash.install(this); if (org.telegram.messenger.DrgCrash.isCrashProcess(this)) return; org.telegram.messenger.DrgCrash.stage("app_onCreate");', 1)
patch("messenger/ApplicationLoader.java", r"((?:public|private|protected)?\s*(?:static\s+)?(?:synchronized\s+)?void\s+postInitApplication\s*\(\s*\)\s*\{)", r'\1 org.telegram.messenger.DrgCrash.stage("postInit");', 1)
patch("messenger/ApplicationLoader.java", r"(UserConfig\.getInstance\s*\(\s*(\w+)\s*\)\.loadConfig\s*\(\s*\)\s*;)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldInitAccountInPostInit(\2)) continue;", 1)
patch("messenger/ApplicationLoader.java", r"(ContactsController\.getInstance\s*\(\s*(\w+)\s*\)\.checkAppAccount\s*\(\s*\)\s*;)", r"if (!org.telegram.messenger.DrgPluginManager.shouldInitAccountInPostInit(\2)) continue; \1", 1)
patch("messenger/ApplicationLoader.java", r"(ConnectionsManager\.getInstance\s*\(\s*(\w+)\s*\)\.checkConnection\s*\(\s*\)\s*;)", r"if (!org.telegram.messenger.DrgPluginManager.isNativeInit(\2) || !org.telegram.messenger.DrgPluginManager.isAccountEffectivelyActive(\2)) continue; \1", 1)
patch("messenger/ApplicationLoader.java", r"Build\.MANUFACTURER\s*\+\s*Build\.MODEL", "org.telegram.messenger.DrgPluginManager.getFakeDeviceModel(UserConfig.selectedAccount)", 0)
patch("messenger/ApplicationLoader.java", r'"SDK\s*"\s*\+\s*Build\.VERSION\.SDK_INT', "org.telegram.messenger.DrgPluginManager.getFakeSystemVersion(UserConfig.selectedAccount)", 0)
patch("messenger/BuildVars.java", r'APP_ID\s*=\s*\d+\s*;', 'APP_ID = 20904539;')
patch("messenger/BuildVars.java", r'APP_HASH\s*=\s*"[^"]*"\s*;', 'APP_HASH = "bd8349bb595e55fd6cd5e0e8bfc83faf";')
patch("messenger/BuildVars.java", r'SAFETYNET_KEY\s*=\s*"[^"]*"\s*;', 'SAFETYNET_KEY = "";')
patch("messenger/BuildVars.java", r'SUPPORTS_PASSKEYS\s*=\s*true\s*;', 'SUPPORTS_PASSKEYS = false;')
patch("messenger/BuildVars.java", r'SUPPORTS_FPNV\s*=\s*true\s*;', 'SUPPORTS_FPNV = false;')
patch("messenger/LocaleController.java", r"(public\s+static\s+String\s+formatUserStatus\s*\(\s*(?:final\s+)?int\s+(\w+)\s*,\s*(?:final\s+)?TLRPC\.User\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.checkOnline(\2, \3);", 0)
patch("messenger/LocaleController.java", r"((?:@[A-Za-z0-9_.]+(?:\([^)]*\))?\s+)*public\s+static\s+(?:final\s+)?String\s+getString\s*\(\s*(?:(?:final|@[A-Za-z0-9_.]+(?:\([^)]*\))?)\s+)*String\s+(\w+)\s*,\s*(?:(?:final|@[A-Za-z0-9_.]+(?:\([^)]*\))?)\s+)*int\s+(\w+)\s*\)\s*\{)", r'\1 if ("AddAccount".equals(\2)) return org.telegram.messenger.DrgPluginManager.formatAddAccountLabel(null); if (\2 != null && \2.startsWith("Page")) { String v = getInstance().getStringInternal(\2, \3); return v != null ? v.replace("Telegram", "DrgGram") : v; }', 0)
patch_locale_controller()
patch("messenger/UserConfig.java", r"MAX_ACCOUNT_DEFAULT_COUNT\s*=\s*\d+\s*;", "MAX_ACCOUNT_DEFAULT_COUNT = 100;")
patch("messenger/UserConfig.java", r"MAX_ACCOUNT_COUNT\s*=\s*\d+\s*;", "MAX_ACCOUNT_COUNT = 100;")
patch("messenger/UserConfig.java", r"(public\s+static\s+int\s+getMaxAccountCount\s*\(\s*\)\s*\{)", r"\1 if (true) return 100;")
patch("utils/wallpaper/WallpaperMaskLoader.java", r"new\s+WallpaperMaskLoader\s*\[\s*\d+\s*\]", "new WallpaperMaskLoader[org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT]")
patch("utils/wallpaper/WallpaperMaskLoader.java", r"(private\s+static\s+WallpaperMaskLoader\s+getInstance\s*\(\s*int\s+(\w+)\s*\)\s*\{)", r"\1 if (\2 < 0 || \2 >= instances.length) \2 = 0;")
patch("tgnet/ConnectionsManager.java", r"(public\s+void\s+init\s*\([^)]*String\s+deviceModel\s*,\s*String\s+systemVersion[^)]*\)\s*\{)", r"\1 deviceModel = org.telegram.messenger.DrgPluginManager.getFakeDeviceModel(currentAccount); systemVersion = org.telegram.messenger.DrgPluginManager.getFakeSystemVersion(currentAccount); regId = org.telegram.messenger.DrgPluginManager.getIsolatedRegId(currentAccount, regId);", 0)
patch("tgnet/ConnectionsManager.java", r"(public\s+void\s+init\s*\([^)]*boolean\s+(\w+)\s*\)\s*\{)", r"\1 \2 = false;", 0)
patch("tgnet/ConnectionsManager.java", r"native_init\s*\(\s*currentAccount\s*,\s*version\s*,\s*layer\s*,\s*apiId\s*,\s*deviceModel\s*,\s*systemVersion", "native_init(currentAccount, version, layer, apiId, org.telegram.messenger.DrgPluginManager.getFakeDeviceModel(currentAccount), org.telegram.messenger.DrgPluginManager.getFakeSystemVersion(currentAccount)", 0)
patch("tgnet/ConnectionsManager.java", r"(native_init\s*\(\s*currentAccount\b[^;]*;)", r"\1 org.telegram.messenger.DrgPluginManager.markNativeInit(currentAccount); if (!org.telegram.messenger.DrgPluginManager.shouldKeepAwake(currentAccount)) { appPaused = true; appResumeCount = 0; if (lastPauseTime == 0) lastPauseTime = System.currentTimeMillis(); try { native_pauseNetwork(currentAccount); } catch (Throwable ignored) {} }", 0)
patch("tgnet/ConnectionsManager.java", r"(public\s+void\s+setAppPaused\s*\(\s*(?:final\s+)?boolean\s+(\w+)\s*,\s*(?:final\s+)?boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgPluginManager.shouldKeepAwake(currentAccount)) { if (\2 || \3) { appPaused = false; if (appResumeCount <= 0) appResumeCount = 1; lastPauseTime = 0; if (org.telegram.messenger.DrgPluginManager.isNativeInit(currentAccount)) { try { native_resumeNetwork(currentAccount, false); } catch (Throwable ignored) {} } return; } } else if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount)) { appPaused = true; appResumeCount = 0; if (lastPauseTime == 0) lastPauseTime = System.currentTimeMillis(); if (org.telegram.messenger.DrgPluginManager.isNativeInit(currentAccount)) { try { native_pauseNetwork(currentAccount); } catch (Throwable ignored) {} } return; }", 0)
patch("tgnet/ConnectionsManager.java", r"((?:@[A-Za-z0-9_.]+\s+)*public\s+(?:final\s+|synchronized\s+)*void\s+setPushConnectionEnabled\s*\(\s*(?:final\s+)?boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (true) return;", 0)
patch("tgnet/ConnectionsManager.java", r"((?:@[A-Za-z0-9_.]+\s+)*public\s+static\s+(?:synchronized\s+)?void\s+getHostByName\s*\(\s*(?:final\s+)?String\s+(\w+)\s*,\s*(?:final\s+)?long\s+(\w+)\s*\)\s*\{)", r"\1 if (\2 == null || org.telegram.messenger.ApplicationLoader.applicationHandler == null) return;", 0)
patch("tgnet/ConnectionsManager.java", r"(public\s+void\s+setIsUpdating\s*\(\s*(?:final\s+)?boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount)) { return; }", 0)
patch("tgnet/ConnectionsManager.java", r"((?:(?:public|private|protected)\s+)?void\s+checkConnection\s*\(\s*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount)) { return; }", 0)
patch("tgnet/ConnectionsManager.java", r"(public\s+void\s+resumeNetworkMaybe\s*\(\s*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount)) { return; }", 0)
patch("tgnet/ConnectionsManager.java", r"(public\s+static\s+void\s+onInternalPushReceived\s*\(\s*(?:final\s+)?int\s+(\w+)[^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(\2)) { return; }", 0)
patch("tgnet/ConnectionsManager.java", r"(private\s+void\s+sendRequestInternal\s*\(\s*TLObject\s+(\w+)[^)]*?\bint\s+(\w+)\s*,\s*int\s+(\w+)\s*,\s*boolean\s+(\w+)\s*,\s*int\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgPluginManager.shouldBlockRequest(currentAccount, \2)) return; final boolean _drgAutoOff = org.telegram.messenger.DrgPluginManager.shouldTriggerAutoOffline(currentAccount, \2); final boolean _drgBatchOff = _drgAutoOff && (\4 & 0xffff) == ConnectionTypeGeneric && \3 == DEFAULT_DATACENTER_ID;")
patch("tgnet/ConnectionsManager.java", r"(Utilities\.stageQueue\.postRunnable\s*\(\s*\(\s*\)\s*->\s*\{\s*if\s*\(\s*onComplete\s*!=\s*null\s*\))", r"Utilities.stageQueue.postRunnable(() -> { if (_drgAutoOff) { org.telegram.messenger.DrgPluginManager.sendImmediateOfflineSync(currentAccount); } if (onComplete != null)", 1)
patch("tgnet/ConnectionsManager.java", r"(native_sendRequest\s*\(\s*currentAccount\s*,\s*buffer\.address\s*,\s*)flags(\s*,\s*datacenterId\s*,\s*connectionType\s*,\s*)immediate(\s*,\s*requestToken\s*,\s*downloadSize\s*\)\s*;)", r"\1(_drgBatchOff ? (flags | RequestFlagInvokeAfter) : flags)\2(_drgBatchOff ? false : immediate)\3 if (_drgAutoOff) { org.telegram.messenger.DrgPluginManager.onOnlineTriggerSent(currentAccount, _drgBatchOff); }", 1)
patch("messenger/PushListenerController.java", r"(UserConfig\.getInstance\s*\(\s*(\w+)\s*\)\.isClientActivated\s*\(\s*\))", r"(\1 && org.telegram.messenger.DrgPluginManager.shouldAllowPush(\2))", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+processNewMessages\s*\([^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount) || org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+processLoadedUnreadMessages\s*\([^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount) || org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+processRemoteNotification\s*\([^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount) || org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+showOrUpdateNotification\s*\([^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount) || org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+showSingleNotification\s*\([^)]*\)\s*\{)", r"\1 if (!org.telegram.messenger.DrgPluginManager.shouldAllowPush(currentAccount) || org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
patch("messenger/NotificationsController.java", r"((?:public|private|protected)\s+void\s+playInChatSound\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) return;", 0)
nf_inc = patch("messenger/NotificationsController.java", r"(delayedPushMessages\.add\s*\(\s*messageObject\s*\)\s*;)", r"\1 org.telegram.messenger.DrgEffects.onIncomingNotification(currentAccount, dialogId, topicId, messageObject);", 1)
nf_aud = patch("messenger/NotificationsController.java", r"(showExtraNotifications\s*\(\s*mBuilder\s*,)", r'if (!notifyDisabled && silent != 1 && (soundPath == null || !soundPath.equalsIgnoreCase("NoSound"))) { org.telegram.messenger.DrgEffects.onAudibleNotification(currentAccount, override_dialog_id, topicId, lastMessageObject); } \1', 1)
nf_chat = patch("messenger/NotificationsController.java", r"(playInChatSound\s*\(\s*\)\s*;)", r"\1 org.telegram.messenger.DrgEffects.onInChatNotification(currentAccount, dialogId, topicId, isChannel, messageObject, inChatSoundEnabled, getNotifyOverride(preferences, dialogId, topicId));", 1)
print("[DrgEffects] notif hooks:", {"processNewMessages": nf_inc, "showOrUpdateNotification": nf_aud, "playInChatSound": nf_chat})
patch("ui/ActionBar/ActionBarMenuItem.java", r"public\s+void\s+toggleSubMenu\s*\(", 'public boolean drgInjected = false; public android.view.View drgSubBtn = null; private org.telegram.ui.ActionBar.BaseFragment drgOwnerFrag() { return (parentMenu != null && parentMenu.parentActionBar != null) ? parentMenu.parentActionBar.drgGetParentFragment() : null; } private void injectDrgMenuIfNeeded() { org.telegram.ui.ActionBar.BaseFragment _pf = drgOwnerFrag(); if (!drgInjected && hasSubMenu()) { drgInjected = true; try { drgSubBtn = addSubItem(999777, org.telegram.messenger.R.drawable.msg_settings, org.telegram.messenger.DrgPluginManager.getMenuButtonTitle(_pf, this)); if (drgSubBtn != null) { drgSubBtn.setOnClickListener(v -> { org.telegram.messenger.DrgPluginManager.openDrgMenu(this, drgSubBtn, popupLayout, popupWindow, drgOwnerFrag()); }); } } catch (Throwable ignored) {} } if (drgSubBtn != null) { org.telegram.messenger.DrgPluginManager.relocateSubItemToSwipeBack(drgSubBtn, popupLayout, _pf, this); } } public void toggleSubMenu(')
patch("ui/ActionBar/ActionBarMenuItem.java", r"(\blayoutLazyItems\s*\(\s*\)\s*;)", r"\1 injectDrgMenuIfNeeded();", 0)
patch("ui/ActionBar/ActionBarMenuItem.java", r"(public\s+void\s+toggleSubMenu\s*\([^)]*\)\s*\{)", r"\1 injectDrgMenuIfNeeded(); new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> injectDrgMenuIfNeeded());", 0)
patch("ui/Cells/ChatMessageCell.java", r"(public\s+void\s+measureTime\s*\(\s*MessageObject\s+(\w+)\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onMessageObserved(currentAccount, \2);")
patch("ui/Cells/ChatMessageCell.java", r"(?m)(^\s*(?:public|protected|private)\s+void\s+setMessageObject\s*\(\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*MessageObject\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onMessageObserved(currentAccount, \2);", 0)
patch("ui/Cells/ChatMessageCell.java", r"(currentTimeString\s*=\s*[^;]+;)", r"\1 if (currentMessageObject != null && org.telegram.messenger.DrgPluginManager.isMessageDeleted(currentAccount, currentMessageObject)) { currentTimeString = org.telegram.messenger.DrgPluginManager.prependSvgTrashSpan(currentTimeString); }", 0)
patch("ui/DialogsActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r'\1 org.telegram.messenger.DrgCrash.stage("dialogs_onResume"); org.telegram.messenger.DrgPluginManager.onDialogsResume(); org.telegram.messenger.DrgStyle.attachDialogsHeaderGlow(fragmentView); org.telegram.messenger.DrgDisguise.attachRelockPill(fragmentSearchField); org.telegram.messenger.DrgPluginManager.H.postDelayed(() -> org.telegram.messenger.DrgTdata.syncImportedUserIfNeeded(org.telegram.messenger.UserConfig.selectedAccount), 1500L);', 0)
for rel_ui in ["ui/DialogsActivity.java", "ui/Stories/DialogStoriesCell.java", "ui/MainTabsActivity.java"]:
  patch(rel_ui, r"(?:LocaleController\.)?getString\s*\(\s*(?:\"AppName(?:Beta)?\"\s*,\s*)?R\.string\.AppName(?:Beta)?\s*\)", '"DrgGram"', 0)
  patch(rel_ui, r"(\breturn\s+|[=?:,(]\s*)\"Telegram(?: Beta)?\"", r'\1"DrgGram"', 0)
patch("ui/ChatActivity.java", r"(return\s+fragmentView\s*;)", r"org.telegram.messenger.DrgEffects.attachChatInputGlow(fragmentView); \1", 0)
patch("ui/ChatActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgSecurity.needsUnlock(currentAccount, getDialogId())) { if (getParentActivity() instanceof org.telegram.ui.LaunchActivity) { org.telegram.messenger.DrgSecurity.scrubLockedRightPane((org.telegram.ui.LaunchActivity) getParentActivity()); } finishFragment(false); return; } org.telegram.messenger.DrgSecurity.onChatResume(currentAccount, getDialogId()); org.telegram.messenger.DrgPluginManager.onChatResume(getDialogId(), currentAccount, getParentActivity()); org.telegram.messenger.DrgEffects.attachChatInputGlow(fragmentView);", 0)
patch("ui/ChatActivity.java", r">=\s*100\b", ">= (org.telegram.messenger.DrgPluginManager.isUnlimitedSelect(currentAccount) ? 100000 : 100)", 0)
patch("ui/ChatActivity.java", r">\s*100\b", "> (org.telegram.messenger.DrgPluginManager.isUnlimitedSelect(currentAccount) ? 100000 : 100)", 0)
patch("ui/ProfileActivity.java", r"(return\s+fragmentView\s*;)", r"org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, userId); \1", 0)
patch("ui/ProfileActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, userId); org.telegram.messenger.DrgProfileAccounts.refreshAllActive();", 0)
patch("ui/ProfileActivity.java", r"(public\s+void\s+onBecomeFullyVisible\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, userId);", 0)
patch("ui/ProfileActivity.java", r"(private int usernameRow;)", r"\1\n    private int drgAccountsRow = -1;", 1)
patch("ui/ProfileActivity.java", r"(infoStartRow = -1;)", r"drgAccountsRow = -1;\n        \1", 1)
patch("ui/ProfileActivity.java", r"(if \(!isBot && \(hasPhone \|\| !hasInfo\)\) \{\s*phoneRow = rowCount\+\+;\s*\}\s*)(if \(userInfo != null && !TextUtils\.isEmpty\(userInfo\.about\)\) \{\s*userInfoRow = rowCount\+\+;\s*\}\s*)(if \(user != null && username != null\) \{\s*usernameRow = rowCount\+\+;\s*\})", r"\1if (myProfile && !isBot && (user == null || username == null)) { drgAccountsRow = rowCount++; }\n                \2if (user != null && username != null) {\n                    usernameRow = rowCount++;\n                    if (myProfile && !isBot) { drgAccountsRow = rowCount++; }\n                }", 1)
patch("ui/ProfileActivity.java", r"(VIEW_TYPE_LINKED_COMMUNITY = 33)", r"\1,\n                VIEW_TYPE_DRG_ACCOUNTS = 99", 1)
patch("ui/ProfileActivity.java", r"(case VIEW_TYPE_LINKED_COMMUNITY:\s*view = new CommunityLinkView\(mContext, resourcesProvider\);\s*break;)", r"\1\n                case VIEW_TYPE_DRG_ACCOUNTS:\n                    view = org.telegram.messenger.DrgProfileAccounts.createCardView(mContext, ProfileActivity.this);\n                    break;", 1)
patch("ui/ProfileActivity.java", r"(case VIEW_TYPE_LINKED_COMMUNITY:\s*CommunityLinkView linkView = \(CommunityLinkView\) holder\.itemView;)", r"case VIEW_TYPE_DRG_ACCOUNTS:\n                    org.telegram.messenger.DrgProfileAccounts.bindCardView(holder.itemView, ProfileActivity.this);\n                    break;\n                \1", 1)
patch("ui/ProfileActivity.java", r"(type != VIEW_TYPE_TEXT2;)", r"type != VIEW_TYPE_TEXT2 && type != VIEW_TYPE_DRG_ACCOUNTS;", 1)
patch("ui/ProfileActivity.java", r"(else if \(position == infoHeaderRowEmpty \|\| position == infoEndRowEmpty\) \{\s*return VIEW_TYPE_HEADER_EMPTY;\s*\})", r"\1 else if (position == drgAccountsRow) {\n                return VIEW_TYPE_DRG_ACCOUNTS;\n            }", 1)
patch("ui/SettingsActivity.java", r"(return\s+fragmentView\s*;)", r"org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, 0L); \1", 0)
patch("ui/SettingsActivity.java", r"(public\s+void\s+onResume\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, 0L);", 0)
patch("ui/SettingsActivity.java", r"(public\s+void\s+onBecomeFullyVisible\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgStyle.attachProfileBadge(fragmentView, currentAccount, 0L);", 0)
patch("ui/LaunchActivity.java", r"(super\.onCreate\s*\([^)]*\)\s*;)", r'\1 org.telegram.messenger.DrgDisguise.ensureCloneSeedLoaded(this); if (org.telegram.messenger.DrgCrash.checkAndShowOnLaunch(this)) { finish(); return; } org.telegram.messenger.DrgCrash.stage("launch_onCreate"); org.telegram.messenger.DrgAccessGuard.checkOfflineNow(this);', 1)
patch("ui/LaunchActivity.java", r"((?:public|protected)\s+void\s+onResume\s*\(\s*\)\s*\{)", r'\1 org.telegram.messenger.DrgCrash.stage("launch_onResume"); org.telegram.messenger.DrgDisguise.onActivityResume(this); org.telegram.messenger.DrgStyle.showLaunchBrandSplash(this); org.telegram.messenger.DrgPluginManager.onLaunchResume(this); org.telegram.messenger.DrgPluginManager.H.postDelayed(() -> org.telegram.messenger.DrgTdata.syncImportedUserIfNeeded(org.telegram.messenger.UserConfig.selectedAccount), 2500L);', 0)
patch("ui/LaunchActivity.java", r"(public\s+void\s+checkAppUpdate\s*\(\s*boolean\s+(\w+)\s*,\s*Browser\.Progress\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isGateLocked()) { if (\3 != null) { \3.end(); } return; } if (\3 != null) { \3.end(); } org.telegram.messenger.DrgUpdate.checkOnLaunch(this, \2); if (true) return;", 1)
patch("ui/LaunchActivity.java", r"(private\s+void\s+showLanguageAlert\s*\(\s*boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isGateLocked() || org.telegram.messenger.DrgDisguise.isCloneApp()) return;", 1)
patch("ui/LaunchActivity.java", r"(ActivityCompat\.requestPermissions\s*\([^;]+;)", r"if (!org.telegram.messenger.DrgDisguise.isGateLocked() && !org.telegram.messenger.DrgDisguise.isCloneApp()) { \1 }", 1)
patch("ui/DialogsActivity.java", r"(if\s*\(\s*tosAccepted\s*&&\s*folderId\s*==\s*0\s*&&\s*communityId\s*==\s*0\s*&&\s*checkPermission\s*&&\s*!onlySelect\s*&&\s*Build\.VERSION\.SDK_INT\s*>=\s*23\s*\))", r"if (tosAccepted && folderId == 0 && communityId == 0 && checkPermission && !onlySelect && !org.telegram.messenger.DrgDisguise.isCloneApp() && !org.telegram.messenger.DrgDisguise.isGateLocked() && Build.VERSION.SDK_INT >= 23)", 1)
patch("ui/DialogsActivity.java", r"(private\s+void\s+askForPermissons\s*\(\s*boolean\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isCloneApp() || org.telegram.messenger.DrgDisguise.isGateLocked()) return;", 1)
patch("messenger/MediaDataController.java", r"(public\s+void\s+buildShortcuts\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.isCloneApp() || org.telegram.messenger.DrgDisguise.isEnabled()) return;", 1)
patch("messenger/NotificationsController.java", r"(ShortcutManagerCompat\.pushDynamicShortcut\s*\([^;]+;)", r"if (!org.telegram.messenger.DrgDisguise.isCloneApp() && !org.telegram.messenger.DrgDisguise.isEnabled()) { \1 }", 1)
patch("messenger/ApplicationLoader.java", r"(if\s*\(\s*enabled\s*\)\s*\{\s*try\s*\{\s*applicationContext\.startService\s*\(\s*new\s+Intent\s*\(\s*applicationContext\s*,\s*NotificationsService\.class\s*\)\s*\)\s*;)", r"if (org.telegram.messenger.DrgDisguise.areNotificationsBlocked()) { enabled = false; } \1", 1)
patch("ui/ExternalActionActivity.java", r"(\}\s*else\s*\{\s*if\s*\(\s*AndroidUtilities\.isTablet\s*\(\s*\)\s*\)\s*\{\s*if\s*\(\s*layersActionBarLayout\.getFragmentStack\s*\(\s*\)\.isEmpty\s*\(\s*\)\s*\)\s*\{\s*layersActionBarLayout\.addFragmentToStack\s*\(\s*new\s+CacheControlActivity\s*\(\s*\)\s*\)\s*;)", r"} else { if (org.telegram.messenger.DrgDisguise.handleStealthManageSpace(this)) return true; if (AndroidUtilities.isTablet()) { if (layersActionBarLayout.getFragmentStack().isEmpty()) { layersActionBarLayout.addFragmentToStack(new CacheControlActivity());", 1)
patch("ui/LaunchActivity.java", r"((?:public|protected)\s+void\s+onActivityResult\s*\(\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*int\s+(\w+)\s*,\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*int\s+(\w+)\s*,\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*Intent\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.onActivityResult(this, \2, \3, \4)) return; if (org.telegram.messenger.DrgTdata.onActivityResult(this, \2, \3, \4)) return;", 0)
patch("ui/LaunchActivity.java", r"(public\s+void\s+onBackPressed\s*\(\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgDisguise.onBackPressed(this)) return;", 1)
patch("ui/LaunchActivity.java", r"((?:public|private|protected)\s+void\s+switchToAccount\s*\(\s*(?:final\s+)?int\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onSwitchAccount(\2);", 0)

def patch_drg_update_layout():
  ul_path = "TMessagesProj_AppStandalone/src/main/java/org/telegram/ui/Components/UpdateLayout.java"
  if not os.path.exists(ul_path):
    print("[DrgUpdate] UpdateLayout.java not found")
    return
  ul_code = '''package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DrgUpdate;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.IUpdateLayout;

public class UpdateLayout extends IUpdateLayout {

    private FrameLayout updateLayout;
    private RadialProgress2 updateLayoutIcon;
    private AnimatedTextView updateTextView;
    private AnimatedTextView.AnimatedTextDrawable updateSizeTextView;

    private final Activity activity;
    private final ViewGroup sideMenuContainer;

    public UpdateLayout(Activity activity, ViewGroup sideMenuContainer) {
        super(activity, sideMenuContainer);
        this.activity = activity;
        this.sideMenuContainer = sideMenuContainer;
    }

    @Override
    public void updateFileProgress(Object[] args) {
        if (updateTextView == null) return;
        if (DrgUpdate.hasUpdate() && DrgUpdate.isDownloading()) {
            float loadProgress = DrgUpdate.getProgress();
            updateLayoutIcon.setProgress(loadProgress, true);
            updateTextView.setText(LocaleController.formatString(R.string.AppUpdateDownloading, (int) (loadProgress * 100)));
        }
    }

    @Override
    public void createUpdateUI(int currentAccount) {
        if (sideMenuContainer == null || updateLayout != null) {
            return;
        }
        updateLayout = new FrameLayout(activity);
        updateLayout.setVisibility(View.INVISIBLE);
        updateLayout.setTranslationY(dp(44));
        updateLayout.setPadding(sideMenuContainer.getPaddingLeft(), sideMenuContainer.getPaddingTop(), sideMenuContainer.getPaddingRight(), sideMenuContainer.getPaddingBottom());
        updateLayout.setBackground(Theme.getSelectorDrawable(0x40ffffff, false));
        sideMenuContainer.addView(updateLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.LEFT | Gravity.BOTTOM));
        updateLayout.setOnClickListener(v -> {
            if (!DrgUpdate.hasUpdate()) {
                return;
            }
            if (DrgUpdate.isReadyToInstall()) {
                DrgUpdate.installDownloadedApk(activity);
            } else if (DrgUpdate.isDownloading()) {
                DrgUpdate.cancelDownload();
                updateAppUpdateViews(currentAccount, true);
            } else {
                DrgUpdate.startDownload(activity);
                updateAppUpdateViews(currentAccount, true);
            }
        });

        updateTextView = new AnimatedTextView(activity, true, true, true) {
            @Override
            protected void onDraw(Canvas canvas) {
                updateSizeTextView.setBounds(0, 0, getMeasuredWidth() - dp(20), getMeasuredHeight());
                updateSizeTextView.draw(canvas);

                canvas.save();
                canvas.translate(dp(15), 0);
                super.onDraw(canvas);
                canvas.translate((getMeasuredWidth() - width()) / 2f - dp(30), dp(11));
                updateLayoutIcon.draw(canvas);
                canvas.restore();
            }

            @Override
            protected boolean verifyDrawable(@NonNull Drawable who) {
                return super.verifyDrawable(who) || who == updateSizeTextView;
            }
        };
        updateTextView.setTextSize(dp(15));
        updateTextView.setTypeface(AndroidUtilities.bold());
        updateTextView.setTextColor(0xffffffff);
        updateTextView.setGravity(Gravity.CENTER);
        updateLayout.addView(updateTextView, LayoutHelper.createFrameMatchParent());
        updateTextView.setText(LocaleController.getString(R.string.AppUpdate), false);

        updateLayoutIcon = new RadialProgress2(updateTextView);
        updateLayoutIcon.setColors(0xffffffff, 0xffffffff, Theme.getColor(Theme.key_featuredStickers_addButton), Theme.getColor(Theme.key_featuredStickers_addButton));
        updateLayoutIcon.setProgressRect(0, 0, dp(22), dp(22));
        updateLayoutIcon.setCircleRadius(dp(11));
        updateLayoutIcon.setAsMini();

        updateSizeTextView = new AnimatedTextView.AnimatedTextDrawable(true, true, true);
        updateSizeTextView.setCallback(updateTextView);
        updateSizeTextView.setTextSize(dp(14));
        updateSizeTextView.setTypeface(AndroidUtilities.bold());
        updateSizeTextView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        updateSizeTextView.setTextColor(0xccffffff);
    }

    @Override
    public void updateAppUpdateViews(int currentAccount, boolean animated) {
        if (sideMenuContainer == null) {
            return;
        }
        if (DrgUpdate.hasUpdate()) {
            createUpdateUI(currentAccount);
            boolean showSize;
            if (DrgUpdate.isReadyToInstall()) {
                updateLayoutIcon.setIcon(MediaActionDrawable.ICON_UPDATE, true, animated);
                setUpdateText(LocaleController.getString(R.string.AppUpdateNow), animated);
                showSize = false;
            } else if (DrgUpdate.isDownloading()) {
                updateLayoutIcon.setIcon(MediaActionDrawable.ICON_CANCEL, true, animated);
                float p = DrgUpdate.getProgress();
                updateLayoutIcon.setProgress(p, animated);
                setUpdateText(LocaleController.formatString(R.string.AppUpdateDownloading, (int) (p * 100)), animated);
                showSize = false;
            } else {
                updateLayoutIcon.setIcon(MediaActionDrawable.ICON_DOWNLOAD, true, animated);
                setUpdateText(LocaleController.getString(R.string.AppUpdate), animated);
                showSize = true;
            }
            long sz = DrgUpdate.getApkSize();
            updateSizeTextView.setText((showSize && sz > 0) ? AndroidUtilities.formatFileSize(sz) : null, animated);
            if (updateLayout.getTag() != null) {
                return;
            }
            updateLayout.setVisibility(View.VISIBLE);
            updateLayout.setTag(1);
            sideMenuContainer.requestLayout();
            androidx.core.view.ViewCompat.requestApplyInsets(sideMenuContainer);
            if (animated) {
                updateLayout.animate().translationY(0).setInterpolator(CubicBezierInterpolator.EASE_OUT).setListener(null).setDuration(140).start();
            } else {
                updateLayout.setTranslationY(0);
            }
        } else {
            if (updateLayout == null || updateLayout.getTag() == null) {
                return;
            }
            updateLayout.setTag(null);
            if (animated) {
                updateLayout.animate().translationY(dp(44)).setInterpolator(CubicBezierInterpolator.EASE_OUT).setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (updateLayout.getTag() == null) {
                            updateLayout.setVisibility(View.INVISIBLE);
                            sideMenuContainer.requestLayout();
                            androidx.core.view.ViewCompat.requestApplyInsets(sideMenuContainer);
                        }
                    }
                }).setDuration(140).start();
            } else {
                updateLayout.setTranslationY(dp(44));
                updateLayout.setVisibility(View.INVISIBLE);
                sideMenuContainer.requestLayout();
                androidx.core.view.ViewCompat.requestApplyInsets(sideMenuContainer);
            }
        }
    }

    private void setUpdateText(String text, boolean animate) {
        updateTextView.setText(text, animate);
    }
}
'''
  with open(ul_path, "w", encoding="utf-8") as f:
    f.write(ul_code)
  print("[DrgUpdate] UpdateLayout.java patched OK")
patch_drg_update_layout()

# Slightly faster UI transitions (~25-30% snappier navigation, sheets & popups)
anim_log = {}
anim_log["abl_dur"] = patch("ui/ActionBar/ActionBarLayout.java", r"float\s+duration\s*=\s*preview\s*&&\s*open\s*\?\s*190\.0f\s*:\s*150\.0f\s*;", "float duration = preview && open ? 135.0f : 108.0f;", 0)
anim_log["abl_200"] = patch("ui/ActionBar/ActionBarLayout.java", r"\.setDuration\s*\(\s*200\s*\)", ".setDuration(145)", 0)
anim_log["abl_150"] = patch("ui/ActionBar/ActionBarLayout.java", r"\.setDuration\s*\(\s*150\s*\)", ".setDuration(110)", 0)
anim_log["abl_back1"] = patch("ui/ActionBar/ActionBarLayout.java", r"newBackTransitions\s*\(\s*\)\s*\?\s*380\s*:\s*50", "newBackTransitions() ? 250 : 40", 0)
anim_log["abl_back2"] = patch("ui/ActionBar/ActionBarLayout.java", r"newBackTransitions\s*\(\s*\)\s*\?\s*320\s*:\s*120", "newBackTransitions() ? 220 : 85", 0)
anim_log["bs_250"] = patch("ui/ActionBar/BottomSheet.java", r"currentSheetAnimation\.setDuration\s*\(\s*250\s*\)", "currentSheetAnimation.setDuration(175)", 0)
anim_log["bs_200"] = patch("ui/ActionBar/BottomSheet.java", r"currentSheetAnimation\.setDuration\s*\(\s*200\s*\)", "currentSheetAnimation.setDuration(145)", 0)
anim_log["bs_320"] = patch("ui/ActionBar/BottomSheet.java", r"(?:dimAnimator|animator)\.setDuration\s*\(\s*320\s*\)", lambda m: m.group(0).replace("320", "225"), 0)
anim_log["bs_220"] = patch("ui/ActionBar/BottomSheet.java", r"animator\.setDuration\s*\(\s*220\s*\)", "animator.setDuration(160)", 0)
anim_log["bs_call"] = patch("ui/ActionBar/BottomSheet.java", r"cellType\s*==\s*Builder\.CELL_TYPE_CALL\s*\?\s*330\s*:\s*180", "cellType == Builder.CELL_TYPE_CALL ? 240 : 130", 0)
anim_log["pop_150"] = patch("ui/ActionBar/ActionBarPopupWindow.java", r"150\s*\+\s*16\s*\*\s*visibleCount", "105 + 10 * visibleCount", 0)
anim_log["pop_180"] = patch("ui/ActionBar/ActionBarPopupWindow.java", r"animatorSet\.setDuration\s*\(\s*180\s*\)", "animatorSet.setDuration(125)", 0)
print("[DrgAnim] snappier UI transitions:", anim_log)
patch("ui/Components/ChatActivityEnterView.java", r"(public\s+boolean\s+processSendingText\s*\(\s*)(?:final\s+)?(CharSequence\s+(\w+)[^)]*\)\s*\{)", r"\1\2 \3 = org.telegram.messenger.DrgPluginManager.processOutgoingWithTiming(currentAccount, \3); org.telegram.messenger.DrgEffects.triggerEdgeGlow(1);")
patch("ui/Components/ChatActivityEnterView.java", r"(private\s+void\s+updateFieldRight\s*\([^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgEffects.notifyInputBarTransition();", 1)
patch("ui/Components/ChatActivityEnterView.java", r"(private\s+void\s+createBotButton\s*\(\s*\)\s*\{)", r"\1 org.telegram.messenger.DrgEffects.notifyInputBarTransition();", 1)
patch("ui/Components/ChatActivityEnterView.java", r"(botButton\s*=\s*new\s+ImageView\s*\(\s*getContext\s*\(\s*\)\s*\)\s*\{)", r"\1 @Override protected void onDraw(android.graphics.Canvas canvas) { if (org.telegram.messenger.DrgEffects.drawBotButtonDirect(canvas, this)) return; super.onDraw(canvas); }", 1)
patch("messenger/MessagesStorage.java", r"(?m)(^\s*(?:@[A-Za-z0-9_.]+(?:\([^)]*\))?\s+)*(?:(?:public|private|protected)\s+)?(?:final\s+)?(?:synchronized\s+)?void\s+putMessages\s*\(\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*TLRPC\.messages_Messages\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onMessagesObserved(currentAccount, \2);", 0)
patch("messenger/MessagesStorage.java", r"(?m)(^\s*(?:@[A-Za-z0-9_.]+(?:\([^)]*\))?\s+)*(?:(?:public|private|protected)\s+)?(?:final\s+)?(?:synchronized\s+)?void\s+putMessages(?:Internal)?\s*\(\s*(?:(?:final|@[A-Za-z0-9_.]+)\s+)*(?:ArrayList|List)<TLRPC\.Message>\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onMessagesListObserved(currentAccount, \2);", 0)
patch("messenger/MessagesController.java", r"(public\s+void\s+deleteMessages\s*\(\s*ArrayList<Integer>\s+(\w+)\s*,\s*ArrayList<Long>\s+(\w+)\s*,\s*TLRPC\.EncryptedChat\s+(\w+)\s*,\s*long\s+(\w+)\s*,\s*int\s+(\w+)\s*,\s*boolean\s+(\w+)\s*,\s*int\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgPluginManager.handleChunkedDelete(currentAccount, \2, \3, \4, \5, \6, \7, \8)) return;")
patch("messenger/MessagesController.java", r"(public\s+boolean\s+putUser\s*\(\s*(?:final\s+)?TLRPC\.User\s+(\w+)\s*,\s*(?:final\s+)?boolean\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onUserPut(currentAccount, \2, \3);", 0)
patch("messenger/MessagesController.java", r"(public\s+void\s+putUsers\s*\(\s*(?:final\s+)?ArrayList<TLRPC\.User>\s+(\w+)\s*,\s*(?:final\s+)?boolean\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgPluginManager.onUsersPut(currentAccount, \2, \3);", 0)
patch("messenger/MessagesController.java", r"(public\s+boolean\s+processUpdateArray\s*\(\s*ArrayList<TLRPC\.Update>\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgEffects.onUpdates(currentAccount, \2); org.telegram.messenger.DrgPluginManager.onProcessUpdates(currentAccount, \2);")
patch("messenger/MessagesController.java", r"(private\s+void\s+updateInterfaceWithMessages\s*\(\s*long\s+(\w+)\s*,\s*ArrayList<MessageObject>\s+(\w+)[^)]*\)\s*\{)", r"\1 org.telegram.messenger.DrgEffects.onInterfaceMessages(currentAccount, \3); if (\3 != null) { for (MessageObject mo : \3) org.telegram.messenger.DrgPluginManager.onMessageObserved(currentAccount, mo); }")
patch("messenger/MessagesController.java", r"(public\s+void\s+deleteMessagesByPush\s*\([^)]*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgPluginManager.isAntiDelete(currentAccount)) return;")
patch("messenger/MessagesController.java", r"(!ignoreSetOnline\s*&&\s*getConnectionsManager\(\)\.getPauseTime\(\)\s*==\s*0\s*&&\s*ApplicationLoader\.isScreenOn\s*&&\s*!ApplicationLoader\.mainInterfacePausedStageQueue)", r"!ignoreSetOnline && !org.telegram.messenger.DrgPluginManager.isGhostOnlineHidden(currentAccount) && getConnectionsManager().getPauseTime() == 0 && ApplicationLoader.isScreenOn && !ApplicationLoader.mainInterfacePausedStageQueue", 1)
patch("messenger/MessagesController.java", r"(statusSettingState\s*!=\s*2\s*&&\s*!offlineSent\s*&&\s*)(Math\.abs\s*\(\s*System\.currentTimeMillis\(\)\s*-\s*getConnectionsManager\(\)\.getPauseTime\(\)\s*\)\s*>=\s*2000)", r"\1(org.telegram.messenger.DrgPluginManager.isGhostOnlineHidden(currentAccount) || \2)", 1)

vl_stt = patch("messenger/MessagesController.java", r"((?:(?:public|protected|private)\s+)?(?:final\s+|synchronized\s+)*boolean\s+speechToTextAllowed\s*\([^)]*\)\s*\{)", r"\1 if (true) return true;", 0)
vl_alw, vl_sup, vl_usa = 0, 0, 0
for r, _, fs in os.walk(J):
  if "DictationAsr.java" in fs:
    rel_da = os.path.relpath(os.path.join(r, "DictationAsr.java"), J).replace("\\", "/")
    vl_alw += patch(rel_da, r"((?:(?:public|protected|private)\s+)?static\s+(?:final\s+)?boolean\s+isAllowed\s*\(\s*(?:final\s+)?int\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.UserConfig.isValidAccount(\2)) return true;", 0)
    vl_sup += patch(rel_da, r"((?:(?:public|protected|private)\s+)?static\s+(?:final\s+)?boolean\s+isSupported\s*\(\s*\)\s*\{)", r"\1 DictationModels.hasModels(); if (true) return true;", 0)
    vl_usa += patch(rel_da, r"((?:(?:public|protected|private)\s+)?static\s+(?:final\s+)?boolean\s+isUsable\s*\(\s*\)\s*\{)", r"\1 if (isSupported() && DictationModels.hasModels()) return true;", 0)
print("[DrgVoiceLive] patched:", {"speechToTextAllowed": vl_stt, "isAllowed": vl_alw, "isSupported": vl_sup, "isUsable": vl_usa})

patch("messenger/NotificationsService.java", r"(public\s+void\s+onCreate\s*\(\s*\)\s*\{)", r'\1 org.telegram.messenger.DrgCrash.stage("notif_svc_onCreate"); org.telegram.messenger.DrgPluginManager.ensureForegroundService(this);')
patch("messenger/NotificationsService.java", r"(public\s+int\s+onStartCommand\s*\([^)]*\)\s*\{)", r'\1 org.telegram.messenger.DrgPluginManager.ensureForegroundService(this);')

# === DrgBypass: зняття noforwards + FLAG_SECURE ===
def patch_noforwards_reads(rel):
  p = J + rel
  if not os.path.exists(p): return 0
  with open(p, "r", encoding="utf-8") as f: s = f.read()
  if "&& !org.telegram.messenger.DrgExtra.isBypassProtect()" in s: return 0
  pat = re.compile(r"(?<![.)\w])([A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)\.(noforwards|noforwards_peer_enabled)\b(?!\s*(?:=(?!=)|[|&^]=|\())")
  out, i, n, cnt = [], 0, len(s), 0
  in_str = in_chr = in_lc = in_bc = esc = False
  seg_start = 0
  def flush_code(end_idx):
    nonlocal cnt
    if end_idx <= seg_start: return
    chunk = s[seg_start:end_idx]
    chunk2, k = pat.subn(r"(\1.\2 && !org.telegram.messenger.DrgExtra.isBypassProtect())", chunk)
    cnt += k; out.append(chunk2)
  while i < n:
    ch, nx = s[i], (s[i + 1] if i + 1 < n else "")
    if in_lc:
      if ch == "\n": in_lc = False; out.append(s[seg_start:i + 1]); seg_start = i + 1
      i += 1
    elif in_bc:
      if ch == "*" and nx == "/": in_bc = False; out.append(s[seg_start:i + 2]); seg_start = i + 2; i += 2
      else: i += 1
    elif in_str:
      if esc: esc = False
      elif ch == "\\": esc = True
      elif ch == '"': in_str = False; out.append(s[seg_start:i + 1]); seg_start = i + 1
      i += 1
    elif in_chr:
      if esc: esc = False
      elif ch == "\\": esc = True
      elif ch == "'": in_chr = False; out.append(s[seg_start:i + 1]); seg_start = i + 1
      i += 1
    else:
      if ch == "/" and nx == "/": flush_code(i); seg_start = i; in_lc = True; i += 2
      elif ch == "/" and nx == "*": flush_code(i); seg_start = i; in_bc = True; i += 2
      elif ch == '"': flush_code(i); seg_start = i; in_str = True; i += 1
      elif ch == "'": flush_code(i); seg_start = i; in_chr = True; i += 1
      else: i += 1
  if not (in_lc or in_bc or in_str or in_chr): flush_code(n)
  else: out.append(s[seg_start:n])
  if cnt > 0:
    with open(p, "w", encoding="utf-8") as f: f.write("".join(out))
  return cnt

nf_log = {}
for rel_nf in ["ui/ChatActivity.java", "ui/PhotoViewer.java", "ui/DialogsActivity.java", "ui/Components/SharedMediaLayout.java", "ui/Stories/StoryViewer.java", "messenger/MessageObject.java", "messenger/MessagesController.java"]:
  c = patch_noforwards_reads(rel_nf)
  if c > 0: nf_log[rel_nf] = c
patch("messenger/MessagesController.java", r"((?:public|protected|private)\s+(?:static\s+)?boolean\s+is\w*NoForwards\s*\([^)]*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgExtra.isBypassProtect()) return false;", 0)
patch("messenger/MessageObject.java", r"((?:public|protected|private)\s+(?:static\s+)?boolean\s+(?:is\w*NoForwards|isFo?r?wardingRestricted)\s*\([^)]*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgExtra.isBypassProtect()) return false;", 0)
for rel_sec in ["ui/ChatActivity.java", "ui/PhotoViewer.java", "ui/SecretMediaViewer.java", "ui/Stories/StoryViewer.java", "ui/LaunchActivity.java", "messenger/AndroidUtilities.java"]:
  patch(rel_sec, r"\.addFlags\s*\(\s*(?:android\.view\.)?WindowManager\.LayoutParams\.FLAG_SECURE\s*\)", ".addFlags(org.telegram.messenger.DrgExtra.flagSecure())", 0)
  patch(rel_sec, r"\.setFlags\s*\(\s*(?:android\.view\.)?WindowManager\.LayoutParams\.FLAG_SECURE\s*,\s*(?:android\.view\.)?WindowManager\.LayoutParams\.FLAG_SECURE\s*\)", ".setFlags(org.telegram.messenger.DrgExtra.flagSecure(), android.view.WindowManager.LayoutParams.FLAG_SECURE)", 0)
print("[DrgBypass] noforwards patched:", nf_log)

# === DrgFaceBlur: кружечки, камера (відео), відеодзвінки ===
fb_log = {}
fb_log["rv_fld"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(private\s+float\s+newSwitchBlurRadius\s*=\s*-1f\s*;)", r"\1 private org.telegram.messenger.DrgFaceBlur.GlBlurSession drgFaceBlur; private org.telegram.messenger.DrgFaceBlur.GlBlurSession drgPreviewFaceBlur; private int drgOutFbo() { if (drgFaceBlur != null && drgFaceBlur.isCaptureActive()) return drgFaceBlur.getFboId(); if (drgPreviewFaceBlur != null && drgPreviewFaceBlur.isCaptureActive()) return drgPreviewFaceBlur.getFboId(); return 0; }", 1)
fb_log["rv_ren"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(void\s+render\s*\([^)]*int\s+outputWidth\s*,\s*int\s+outputHeight\s*\)\s*\{\s*GLES20\.glDisable\s*\(\s*GLES20\.GL_BLEND\s*\)\s*;)", r"\1 if (drgFaceBlur == null) drgFaceBlur = new org.telegram.messenger.DrgFaceBlur.GlBlurSession(); drgFaceBlur.beginFrame(outputWidth, outputHeight);", 1)
fb_log["rv_wm"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(\}\s*renderWatermarks\s*\(\s*\)\s*;)", r"} if (drgFaceBlur != null && drgFaceBlur.isCaptureActive()) drgFaceBlur.endFrameAndDrawToFbo(0, outputWidth, outputHeight); renderWatermarks();", 1)
fb_log["rv_prv"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(void\s+renderPreview\s*\([^)]*int\s+outputWidth\s*,\s*int\s+outputHeight\s*\)\s*\{\s*GLES20\.glDisable\s*\(\s*GLES20\.GL_BLEND\s*\)\s*;\s*renderRawCameraToOutput\s*\([^)]*\)\s*;)", r"void renderPreview(int cameraTexture, @NonNull float[] textureMatrix, int outputWidth, int outputHeight) { GLES20.glDisable(GLES20.GL_BLEND); if (drgPreviewFaceBlur == null) drgPreviewFaceBlur = new org.telegram.messenger.DrgFaceBlur.GlBlurSession(); drgPreviewFaceBlur.beginFrame(outputWidth, outputHeight); renderRawCameraToOutput(cameraTexture, textureMatrix, outputWidth, outputHeight); if (drgPreviewFaceBlur != null && drgPreviewFaceBlur.isCaptureActive()) drgPreviewFaceBlur.endFrameAndDrawToFbo(0, outputWidth, outputHeight);", 1)
fb_log["rv_fbo"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(private\s+void\s+(?:renderMix|renderRawCameraToOutput)\s*\([^)]*\)\s*\{\s*)GLES20\.glBindFramebuffer\s*\(\s*GLES20\.GL_FRAMEBUFFER\s*,\s*0\s*\)\s*;", r"\1GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, drgOutFbo());", 0)
fb_log["rv_rel"] = patch("utils/recorder/round/RoundVideoOverlayRenderer.java", r"(void\s+release\s*\(\s*\)\s*\{)", r"\1 if (drgFaceBlur != null) { drgFaceBlur.release(); drgFaceBlur = null; } if (drgPreviewFaceBlur != null) { drgPreviewFaceBlur.release(); drgPreviewFaceBlur = null; }", 1)

fb_log["cv_f1"] = patch("messenger/camera/CameraView.java", r"(public\s+CameraGLThread\s*\(\s*SurfaceTexture\s+surface\s*\))", r"private org.telegram.messenger.DrgFaceBlur.GlBlurSession drgFaceBlur; \1", 1)
fb_log["cv_b1"] = patch("messenger/camera/CameraView.java", r"(int\s+drawnHeight\s*=\s*array\[0\]\s*;\s*GLES20\.glViewport\s*\(\s*0\s*,\s*0\s*,\s*drawnWidth\s*,\s*drawnHeight\s*\)\s*;)", r"\1 if (drgFaceBlur == null) drgFaceBlur = new org.telegram.messenger.DrgFaceBlur.GlBlurSession(); drgFaceBlur.beginFrame(drawnWidth, drawnHeight);", 1)
fb_log["cv_e1"] = patch("messenger/camera/CameraView.java", r"(egl10\.eglSwapBuffers\s*\(\s*eglDisplay\s*,\s*eglSurface\s*\)\s*;)", r"if (drgFaceBlur != null && drgFaceBlur.isCaptureActive()) drgFaceBlur.endFrameAndDrawToFbo(0, drawnWidth, drawnHeight); \1", 1)
fb_log["cv_r1"] = patch("messenger/camera/CameraView.java", r"(if\s*\(\s*eglSurface\s*!=\s*null\s*\)\s*\{\s*egl10\.eglMakeCurrent)", r"if (drgFaceBlur != null) { drgFaceBlur.release(); drgFaceBlur = null; } \1", 1)

fb_log["cv_f2"] = patch("messenger/camera/CameraView.java", r"(private\s+long\s+lastCommitedFrameTime\s*;)", r"\1 private org.telegram.messenger.DrgFaceBlur.GlBlurSession drgRecFaceBlur;", 1)
fb_log["cv_b2"] = patch("messenger/camera/CameraView.java", r"(final\s+boolean\s+isDual\s*=\s*dual\s*;)", r"if (drgRecFaceBlur == null) drgRecFaceBlur = new org.telegram.messenger.DrgFaceBlur.GlBlurSession(); drgRecFaceBlur.beginFrame(videoWidth, videoHeight); \1", 1)
fb_log["cv_e2"] = patch("messenger/camera/CameraView.java", r"(EGLExt\.eglPresentationTimeANDROID\s*\(\s*eglDisplay\s*,\s*eglSurface\s*,\s*currentTimestamp\s*\)\s*;)", r"if (drgRecFaceBlur != null && drgRecFaceBlur.isCaptureActive()) drgRecFaceBlur.endFrameAndDrawToFbo(0, videoWidth, videoHeight); \1", 1)
fb_log["cv_r2"] = patch("messenger/camera/CameraView.java", r"(EGL14\.eglDestroySurface\s*\(\s*eglDisplay\s*,\s*eglSurface\s*\)\s*;)", r"if (drgRecFaceBlur != null) { drgRecFaceBlur.release(); drgRecFaceBlur = null; } \1", 1)

fb_log["voip_f"] = patch("messenger/voip/CameraRotationObserver.java", r"(private\s+OrientationHelper\s+orientationHelper\s*;)", r"\1 private org.telegram.messenger.DrgFaceBlur.WebRtcBlur drgWebRtcBlur;", 1)
fb_log["voip_s"] = patch("messenger/voip/CameraRotationObserver.java", r"(public\s+void\s+onCapturerStopped\s*\(\s*\)\s*\{)", r"\1 if (drgWebRtcBlur != null) { drgWebRtcBlur.release(); drgWebRtcBlur = null; }", 1)
fb_log["voip_c"] = patch("messenger/voip/CameraRotationObserver.java", r"(final\s+int\s+rotation\s*=\s*\(\([^;]+;\s*)(if\s*\(\s*rotation\s*==\s*frame\.getRotation\s*\(\s*\)\s*\))", r"\1 if (org.telegram.messenger.DrgFaceBlur.isEnabled()) { if (drgWebRtcBlur == null) drgWebRtcBlur = new org.telegram.messenger.DrgFaceBlur.WebRtcBlur(); VideoFrame _drgB = drgWebRtcBlur.processFrame(frame, rotation); if (_drgB != null) { target.onFrameCaptured(_drgB); _drgB.release(); return; } } \2", 1)
print("[DrgFaceBlur] hooks:", fb_log)

# === DrgSecurity: Chat Password Lock + Foldable Pane Guard ===
sec_log = {}
sec_log["abl_pres"] = patch("ui/ActionBar/ActionBarLayout.java", r"(public\s+boolean\s+presentFragment\s*\(\s*NavigationParams\s+(\w+)\s*\)\s*\{)", r"\1 if (org.telegram.messenger.DrgSecurity.interceptPresentFragment(this, \2)) return false;", 1)
sec_log["abl_close"] = patch("ui/ActionBar/ActionBarLayout.java", r"(public\s+void\s+closeLastFragment\s*\(\s*boolean\s+animated\s*,\s*boolean\s+forceNoAnimation\s*\).*?final\s+BaseFragment\s+currentFragment\s*=\s*fragmentsStack\.get\s*\(\s*fragmentsStack\.size\s*\(\s*\)\s*-\s*1\s*\)\s*;)", r"\1 long _drgCloseDid = org.telegram.messenger.DrgSecurity.extractDialogId(currentFragment); if (_drgCloseDid != 0L) org.telegram.messenger.DrgSecurity.lockChatSession(currentFragment.getCurrentAccount(), _drgCloseDid);", 1)
sec_log["la_pause"] = patch("ui/LaunchActivity.java", r"(protected\s+void\s+onPause\s*\(\s*\)\s*\{\s*super\.onPause\s*\(\s*\)\s*;)", r"\1 if (!isChangingConfigurations()) { org.telegram.messenger.DrgSecurity.onAppPause(this); } org.telegram.messenger.DrgDisguise.onActivityPause(this);", 1)
sec_log["la_layout"] = patch("ui/LaunchActivity.java", r"(private\s+void\s+checkLayout\s*\(\s*\)\s*\{\s*if\s*\(\s*!AndroidUtilities\.isTablet\s*\([^)]*\)[^}]*?\})", r"\1 org.telegram.messenger.DrgSecurity.scrubLockedRightPane(this);", 1)

sec_log["da_fields"] = patch("ui/DialogsActivity.java", r"(private\s+ActionBarMenuSubItem\s+blockItem\s*;)", r"\1 private ActionBarMenuItem drgLockBarItem; private ActionBarMenuSubItem drgLockItem;", 1)
sec_log["da_am1"] = patch("ui/DialogsActivity.java", r"(deleteItem\s*=\s*actionMode\.addItemWithWidth\s*\([^;]+\)\s*;)", r"\1 drgLockBarItem = actionMode.addItemWithWidth(9101, R.drawable.msg_secret, dp(40));", 1)
sec_log["da_am2"] = patch("ui/DialogsActivity.java", r"(blockItem\s*=\s*otherItem\.addSubItem\s*\([^;]+\)\s*;)", r'\1 drgLockItem = otherItem.addSubItem(9102, R.drawable.msg_secret, org.telegram.messenger.DrgLang.get("lock_set"));', 1)
sec_log["da_amv"] = patch("ui/DialogsActivity.java", r"(actionModeViews\.add\s*\(\s*deleteItem\s*\)\s*;)", r"\1 actionModeViews.add(drgLockBarItem);", 1)
sec_log["da_cnt"] = patch("ui/DialogsActivity.java", r"(if\s*\(\s*deleteItem\s*!=\s*null\s*\)\s*\{.*?deleteItem\.setVisibility\s*\(\s*View\.VISIBLE\s*\)\s*;\s*\}\s*\})", r'\1 if (drgLockBarItem != null || drgLockItem != null) { boolean _drgCanLock = !onlySelect && selectedDialogs != null && selectedDialogs.size() == 1 && communitiesCount == 0 && !org.telegram.messenger.DialogObject.isFolderDialogId(selectedDialogs.get(0)); int _drgLockVis = _drgCanLock ? View.VISIBLE : View.GONE; if (drgLockBarItem != null) drgLockBarItem.setVisibility(_drgLockVis); if (drgLockItem != null) { drgLockItem.setVisibility(_drgLockVis); if (_drgCanLock) { boolean _isL = org.telegram.messenger.DrgSecurity.isChatLocked(currentAccount, selectedDialogs.get(0)); drgLockItem.setText(_isL ? org.telegram.messenger.DrgLang.get("lock_manage") : org.telegram.messenger.DrgLang.get("lock_set")); } } }', 1)
sec_log["da_amclick"] = patch("ui/DialogsActivity.java", r"(\}\s*else\s+if\s*\(\s*id\s*==\s*pin\s*\|\|\s*id\s*==\s*read\s*\|\|\s*id\s*==\s*delete)", r"} else if (id == 9101 || id == 9102) { if (selectedDialogs != null && selectedDialogs.size() == 1) { long _drgDid = selectedDialogs.get(0); hideActionMode(true); org.telegram.messenger.DrgSecurity.openChatLockMenu(getParentActivity(), currentAccount, _drgDid); } \1", 1)
sec_log["da_click"] = patch("ui/DialogsActivity.java", r"(if\s*\(\s*dialogId\s*==\s*0\s*\)\s*\{\s*return;\s*\})", r"\1 if (!onlySelect && org.telegram.messenger.DrgSecurity.needsUnlock(currentAccount, dialogId)) { org.telegram.messenger.DrgSecurity.scrubLockedRightPane(null); final android.view.View _v = view; final int _pos = position; final RecyclerListView.Adapter _ad = adapter; final float _x = x, _y = y; org.telegram.messenger.DrgSecurity.promptUnlockChat(getParentActivity(), currentAccount, dialogId, () -> onItemClick(_v, _pos, _ad, _x, _y)); return; }", 1)
sec_log["da_prev_guard"] = patch("ui/DialogsActivity.java", r"(if\s*\(\s*cell\.isPointInsideAvatar\s*\(\s*x\s*,\s*y\s*\)\s*\))", r"if (cell.isPointInsideAvatar(x, y) && !org.telegram.messenger.DrgSecurity.isChatLocked(currentAccount, cell.getDialogId()))", 1)
sec_log["da_prev_menu"] = patch("ui/DialogsActivity.java", r"(ActionBarMenuSubItem\s+deleteItem\s*=\s*new\s+ActionBarMenuSubItem\s*\(\s*getParentActivity\(\)\s*,\s*false\s*,\s*)true(\s*\)\s*;.*?previewMenu\[0\]\.addView\s*\(\s*deleteItem\s*\)\s*;)", r'\1false\2 { final boolean _drgPL = org.telegram.messenger.DrgSecurity.isChatLocked(currentAccount, dialogId); ActionBarMenuSubItem _drgLockPrev = new ActionBarMenuSubItem(getParentActivity(), false, true); _drgLockPrev.setTextAndIcon(_drgPL ? org.telegram.messenger.DrgLang.get("lock_manage") : org.telegram.messenger.DrgLang.get("lock_set"), R.drawable.msg_secret); _drgLockPrev.setMinimumWidth(160); _drgLockPrev.setOnClickListener(_ev -> { finishPreviewFragment(); org.telegram.messenger.DrgSecurity.openChatLockMenu(getParentActivity(), currentAccount, dialogId); }); previewMenu[0].addView(_drgLockPrev); }', 1)
print("[DrgSecurity] hooks:", sec_log)

# === DrgApkCloner: apksig dependency + R8 keep + dynamic getPackageName() for clones ===
_bg_path = "TMessagesProj/build.gradle"
if os.path.exists(_bg_path):
  with open(_bg_path, "r", encoding="utf-8") as _f: _bg = _f.read()
  if "com.android.tools.build:apksig" not in _bg:
    _bg = re.sub(r"(dependencies\s*\{)", r"\1\n    implementation 'com.android.tools.build:apksig:9.5.2'", _bg, count=1)
    print("[DrgApkCloner] Added apksig:9.5.2 to TMessagesProj/build.gradle")
  if "com.microsoft.onnxruntime:onnxruntime-android" not in _bg:
    _bg = re.sub(r"(dependencies\s*\{)", r"\1\n    implementation 'com.microsoft.onnxruntime:onnxruntime-android:1.32.0'", _bg, count=1)
    print("[DrgVoiceAI] Added onnxruntime-android:1.32.0 to TMessagesProj/build.gradle")
  with open(_bg_path, "w", encoding="utf-8") as _f: _f.write(_bg)
_pg_path = "TMessagesProj/proguard-rules.pro"
if os.path.exists(_pg_path):
  with open(_pg_path, "r", encoding="utf-8") as _f: _pg = _f.read()
  if "com.android.apksig" not in _pg:
    _pg += "\n-keep class com.android.apksig.** { *; }\n-dontwarn com.android.apksig.**\n"
    print("[DrgApkCloner] Added apksig keep rules to proguard-rules.pro")
  if "ai.onnxruntime" not in _pg:
    _pg += "\n-keep class ai.onnxruntime.** { *; }\n-dontwarn ai.onnxruntime.**\n"
    print("[DrgVoiceAI] Added onnxruntime keep rules to proguard-rules.pro")
  if "DrgVoice" not in _pg:
    _pg += "\n-keep class org.telegram.messenger.DrgVoice { public static void processCallAudioBuffer(java.nio.ByteBuffer, int, int); }\n"
    print("[DrgVoiceAI] Added DrgVoice call hook keep rule to proguard-rules.pro")
  with open(_pg_path, "w", encoding="utf-8") as _f: _f.write(_pg)

# === DrgVoice: Calls & Video Calls hook inside WebRtcAudioRecord.java (via cached reflection) ===
_wrtc_path = "TMessagesProj_Modules/webrtc/src/main/java/org/webrtc/audio/WebRtcAudioRecord.java"
if os.path.exists(_wrtc_path):
  with open(_wrtc_path, "r", encoding="utf-8", errors="ignore") as _f: _wr = _f.read()
  if "drgCallVoiceMethod" not in _wr:
    _helper = """  private static volatile java.lang.reflect.Method drgCallVoiceMethod;
  private static volatile boolean drgCallVoiceTried = false;
  private static void drgProcessCallBuffer(ByteBuffer buf, int len, int sr) {
    try {
      java.lang.reflect.Method m = drgCallVoiceMethod;
      if (m == null && !drgCallVoiceTried) {
        drgCallVoiceTried = true;
        Class<?> c = Class.forName("org.telegram.messenger.DrgVoice");
        m = c.getMethod("processCallAudioBuffer", ByteBuffer.class, int.class, int.class);
        drgCallVoiceMethod = m;
      }
      if (m != null) m.invoke(null, buf, len, sr);
    } catch (Throwable ignored) {}
  }
"""
    _wr, _wn1 = re.subn(r"((?:public\s+)?class WebRtcAudioRecord\b[^{]*\{)", r"\1\n" + _helper, _wr, count=1)
    _wr, _wn2 = re.subn(
        r"(if \(microphoneMute\) \{\s*byteBuffer\.clear\(\);\s*byteBuffer\.put\(emptyBytes\);\s*\})",
        r"\1 else { drgProcessCallBuffer(byteBuffer, bytesRead, audioRecord.getSampleRate()); }",
        _wr, count=1)
    if _wn1 > 0 and _wn2 > 0:
      with open(_wrtc_path, "w", encoding="utf-8") as _f: _f.write(_wr)
      print(f"[DrgVoiceAI] Patched WebRtcAudioRecord.java for calls & video calls ({_wn1},{_wn2})")

# === DrgVoiceAI: Round video notes raw PCM capture & MP4 AI post-processing ===
_rvr_path = "TMessagesProj/src/main/java/org/telegram/utils/recorder/round/RoundVideoCodecRecorder.java"
if os.path.exists(_rvr_path):
  with open(_rvr_path, "r", encoding="utf-8", errors="ignore") as _f: _rv = _f.read()
  if "beginRoundVideoCapture" not in _rv:
    _rv, _rn1 = re.subn(r"(audioRecord\.startRecording\(\);)", r"org.telegram.messenger.DrgVoiceAI.beginRoundVideoCapture(); \1", _rv, count=1)
    _rv, _rn2 = re.subn(r"(if \(audioRecord != null\) \{ audioRecord\.release\(\); audioRecord = null; \})", r"org.telegram.messenger.DrgVoiceAI.endRoundVideoCapture(); \1", _rv, count=1)
    if _rn1 > 0:
      with open(_rvr_path, "w", encoding="utf-8") as _f: _f.write(_rv)
      print(f"[DrgVoiceAI] Patched RoundVideoCodecRecorder.java ({_rn1},{_rn2})")

_icv2_path = "TMessagesProj/src/main/java/org/telegram/ui/Components/InstantCameraView2.java"
if os.path.exists(_icv2_path):
  with open(_icv2_path, "r", encoding="utf-8", errors="ignore") as _f: _ic = _f.read()
  if "processMp4VideoNoteIfNeeded" not in _ic:
    _ic, _in1 = re.subn(
        r"(private void completeSend\(@NonNull RoundVideoSession\.Result result\) \{\s*SendOptions options = pendingSend;\s*if \(options == null\) return;\s*pendingSend = null;\s*sent = true;)",
        r"""\1
        if (result.hasAudio() && org.telegram.messenger.DrgVoiceAI.shouldProcessVideoNote(currentAccount)) {
            if (upload != null) { upload.release(false); upload = null; }
            final File rawMp4 = result.getFile();
            final long durMs = result.getDurationMs();
            final boolean detachedNow = sendDetached;
            sendDetached = false;
            if (detachedNow) session = null;
            new Thread(() -> {
                final File finalMp4 = org.telegram.messenger.DrgVoiceAI.processMp4VideoNoteIfNeeded(currentAccount, rawMp4);
                org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                    try {
                        VideoEditedInfo aiInfo = createVideoEditedInfo(finalMp4, durMs, null);
                        aiInfo.muted = false;
                        MediaController.PhotoEntry aiEntry = new MediaController.PhotoEntry(0, 0, 0, finalMp4.getAbsolutePath(), 0, true, 0, 0, 0);
                        aiEntry.ttl = options.ttl;
                        aiEntry.effectId = options.effectId;
                        delegate.sendMedia(aiEntry, aiInfo, options.notify, options.scheduleDate, options.scheduleRepeatPeriod, false, options.stars);
                        MediaController.getInstance().requestRecordAudioFocus(false);
                    } catch (Throwable ignored) {}
                });
            }, "DrgVoiceAIRound").start();
            return;
        }""",
        _ic, count=1)
    if _in1 > 0:
      with open(_icv2_path, "w", encoding="utf-8") as _f: _f.write(_ic)
      print(f"[DrgVoiceAI] Patched InstantCameraView2.java for AI round video notes ({_in1})")

# === DrgVoiceAI: MediaController raw capture, post-record OpenVoice V2 conversion & native Opus re-encode ===
_mc_path = "TMessagesProj/src/main/java/org/telegram/messenger/MediaController.java"
if os.path.exists(_mc_path):
  with open(_mc_path, "r", encoding="utf-8", errors="ignore") as _f: _mc = _f.read()
  _mc_orig = _mc
  if "drgEncodePcmToOgg" not in _mc:
    _mc, _n1 = re.subn(
        r"(private native void stopRecord\(\);)",
        r"\1\n    public boolean drgEncodePcmToOgg(short[] pcm, int sr, File outFile) {\n        if (pcm == null || pcm.length == 0 || outFile == null) return false;\n        boolean started = false;\n        try {\n            if (startRecord(outFile.getAbsolutePath(), sr) == 0) return false;\n            started = true;\n            ByteBuffer fb = ByteBuffer.allocateDirect(1920);\n            fb.order(java.nio.ByteOrder.LITTLE_ENDIAN);\n            int pos = 0;\n            while (pos < pcm.length) {\n                int chunk = Math.min(960, pcm.length - pos);\n                fb.clear();\n                for (int i = 0; i < chunk; i++) fb.putShort(pcm[pos + i]);\n                while (fb.position() < 1920) fb.putShort((short) 0);\n                fb.rewind();\n                writeFrame(fb, 1920);\n                pos += chunk;\n            }\n            return outFile.exists() && outFile.length() > 100;\n        } catch (Throwable ignored) {\n            return false;\n        } finally {\n            if (started) { try { stopRecord(); } catch (Throwable ignored) {} }\n        }\n    }",
        _mc, count=1)
    _mc, _n2 = re.subn(
        r"(public void startRecording\([^)]*\)\s*\{)",
        r"\1\n        org.telegram.messenger.DrgVoiceAI.beginCapture(recordingPrevAudioFile != null);",
        _mc, count=1)
    _mc, _n3 = re.subn(
        r"(final File recordingAudioFileToSend = joinRecord\(recordingPrevAudioFileToSend_, recordingAudioFileToSend_, audioToSend\);)",
        r"final File recordingAudioFileToSend = org.telegram.messenger.DrgVoiceAI.processAfterJoin(recordingCurrentAccount, joinRecord(recordingPrevAudioFileToSend_, recordingAudioFileToSend_, audioToSend), MediaController.this, sampleRate);",
        _mc, count=1)
    _mc, _n4 = re.subn(
        r"(final File recordingAudioFileToSend = joinRecord\(recordingPrevAudioFile, recordingAudioFile, audioToSend\);)",
        r"final File recordingAudioFileToSend = org.telegram.messenger.DrgVoiceAI.processAfterJoin(recordingCurrentAccount, joinRecord(recordingPrevAudioFile, recordingAudioFile, audioToSend), MediaController.this, sampleRate);",
        _mc, count=1)
    _mc, _n5 = re.subn(
        r"(AutoDeleteMediaTask\.unlockFile\(recordingAudioFile\);\s*if \(recordingAudioFile != null\) \{)",
        r"org.telegram.messenger.DrgVoiceAI.cancelCapture();\n            \1",
        _mc, count=1)
    _mc, _n6 = re.subn(
        r"(private void startRecordingV2\([^)]*\)\s*\{)",
        r"\1\n        org.telegram.messenger.DrgVoiceAI.beginCapture(false);",
        _mc, count=1)
    _mc, _n7 = re.subn(
        r"(private void completeAudioRecordingV2\(AudioRecordingSession\.Result result\) \{\s*File file = result\.getFile\(\);\s*recordingAudioFile = file;\s*recordTimeCount = result\.getDurationMs\(\);\s*updateAudioRecorderV2Document\(file, result\.getDurationMs\(\), result\.getWaveform\(\)\);)",
        r"""\1
        if (sendAfterDone != 3 && sendAfterDone != 0 && org.telegram.messenger.DrgVoiceAI.shouldProcessVoiceMessage(recordingCurrentAccount)) {
            final int _aiAcc = recordingCurrentAccount;
            final TLRPC.TL_document _aiDoc = recordingAudio;
            final File _aiRawFile = file;
            final long _aiDurMs = result.getDurationMs();
            final byte[] _aiOrigWf = result.getWaveform();
            final long _aiDlgId = recordDialogId;
            final long _aiTopicId = recordTopicId;
            final MessageObject _aiRepMsg = recordReplyingMsg;
            final MessageObject _aiRepTop = recordReplyingTopMsg;
            final TL_stories.StoryItem _aiRepStory = recordReplyingStory;
            final int _aiGuid = recordingGuid;
            final int _aiSend = sendAfterDone;
            final boolean _aiNotify = sendAfterDoneNotify;
            final int _aiSched = sendAfterDoneScheduleDate;
            final boolean _aiOnce = sendAfterDoneOnce;
            final long _aiStars = sendAfterDonePayStars;
            final long _aiMono = recordMonoForumPeerId;
            final MessageSuggestionParams _aiSug = recordMonoForumSuggestionParams;
            final SendMessageChatArguments _aiArgs = recordSendMessageChatArguments;
            final int _aiSr = sampleRate;
            MediaDataController.getInstance(_aiAcc).pushDraftVoiceMessage(_aiDlgId, _aiTopicId, null);
            finishAudioRecorderV2Lifecycle(true);
            new Thread(() -> {
                final File _aiOut = org.telegram.messenger.DrgVoiceAI.processAfterJoin(_aiAcc, _aiRawFile, MediaController.this, _aiSr);
                final byte[] _aiNewWf = (_aiOut != null) ? getWaveform(_aiOut.getAbsolutePath()) : null;
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        if (_aiDoc != null && _aiOut != null) {
                            _aiDoc.date = ConnectionsManager.getInstance(_aiAcc).getCurrentTime();
                            _aiDoc.size = (int) _aiOut.length();
                            TLRPC.TL_documentAttributeAudio _attr = new TLRPC.TL_documentAttributeAudio();
                            _attr.voice = true;
                            _attr.waveform = (_aiNewWf != null) ? _aiNewWf : _aiOrigWf;
                            if (_attr.waveform != null) _attr.flags |= 4;
                            _attr.duration = _aiDurMs / 1000.0;
                            _aiDoc.attributes.clear();
                            _aiDoc.attributes.add(_attr);
                        }
                        if (_aiSend == 1 && _aiOut != null) {
                            SendMessagesHelper.SendMessageParams _p = SendMessagesHelper.SendMessageParams.of(_aiDoc, null, _aiOut.getAbsolutePath(), _aiDlgId, _aiRepMsg, _aiRepTop, null, null, null, null, _aiNotify, _aiSched, 0, _aiOnce ? 0x7FFFFFFF : 0, null, null, false);
                            _p.monoForumPeer = _aiMono;
                            _p.suggestionParams = _aiSug;
                            _p.replyToStoryItem = _aiRepStory;
                            _p.sendMessageChatArguments = _aiArgs;
                            _p.payStars = _aiStars;
                            SendMessagesHelper.getInstance(_aiAcc).sendMessage(_p);
                        }
                        NotificationCenter.getInstance(_aiAcc).postNotificationName(NotificationCenter.audioDidSent, _aiGuid, _aiSend == 2 ? _aiDoc : null, (_aiSend == 2 && _aiOut != null) ? _aiOut.getAbsolutePath() : null);
                    } catch (Throwable _t) {
                        FileLog.e("DrgVoiceAI V2 send failed", _t);
                    }
                });
            }, "DrgVoiceAIV2").start();
            return;
        }""",
        _mc, count=1)
    if _mc != _mc_orig:
      with open(_mc_path, "w", encoding="utf-8") as _f: _f.write(_mc)
      print(f"[DrgVoiceAI] Patched MediaController.java (enc={_n1}, start={_n2}, stop={_n3}, pause={_n4}, cancel={_n5}, startV2={_n6}, completeV2={_n7})")
_al_impl = "TMessagesProj_AppStandalone/src/main/java/org/telegram/messenger/ApplicationLoaderImpl.java"
if os.path.exists(_al_impl):
  with open(_al_impl, "r", encoding="utf-8") as _f: _ai = _f.read()
  _ai2, _ak = re.subn(r"(protected\s+String\s+onGetApplicationId\s*\(\s*\)\s*\{\s*)return\s+BuildConfig\.APPLICATION_ID\s*;", r"\1return getPackageName();", _ai, count=1)
  if _ak > 0:
    with open(_al_impl, "w", encoding="utf-8") as _f: _f.write(_ai2)
    print("[DrgApkCloner] Patched ApplicationLoaderImpl.onGetApplicationId() -> getPackageName()")

# === DrgCore: 100-Account C++ Core (tgnet) ===
if os.environ.get("FAST_BUILD") != "1":
  for r, _, fs in os.walk("TMessagesProj/jni"):
    for fn in fs:
      if fn.endswith((".h", ".hpp", ".cpp", ".c")):
        fp = os.path.join(r, fn)
        try:
          with open(fp, "r", encoding="utf-8", errors="ignore") as f: s = f.read()
          s2 = re.sub(r"(#define\s+MAX_ACCOUNT_COUNT\s+)\d+", r"\g<1>100", s)
          if s2 != s:
            with open(fp, "w", encoding="utf-8") as f: f.write(s2)
            print("[DrgCore] MAX_ACCOUNT_COUNT=100 in", fp)
        except Exception: pass
  cm_cpp = "TMessagesProj/jni/tgnet/ConnectionsManager.cpp"
  if os.path.exists(cm_cpp):
    with open(cm_cpp, "r", encoding="utf-8") as f: s = f.read()
    if "static ConnectionsManager *instances[MAX_ACCOUNT_COUNT]" not in s:
      new_gi = """ConnectionsManager& ConnectionsManager::getInstance(int32_t instanceNum) {
    static pthread_mutex_t instMutex = PTHREAD_MUTEX_INITIALIZER;
    static ConnectionsManager *instances[MAX_ACCOUNT_COUNT] = {nullptr};
    if (instanceNum < 0 || instanceNum >= MAX_ACCOUNT_COUNT) {
        instanceNum = 0;
    }
    ConnectionsManager *inst = instances[instanceNum];
    if (inst == nullptr) {
        pthread_mutex_lock(&instMutex);
        inst = instances[instanceNum];
        if (inst == nullptr) {
            inst = new ConnectionsManager(instanceNum);
            instances[instanceNum] = inst;
        }
        pthread_mutex_unlock(&instMutex);
    }
    return *inst;
}"""
      s2, n_rep = re.subn(r"ConnectionsManager&\s+ConnectionsManager::getInstance\s*\(\s*int32_t\s+instanceNum\s*\)\s*\{.*?\n\}", new_gi, s, count=1, flags=re.S)
      if n_rep > 0:
        with open(cm_cpp, "w", encoding="utf-8") as f: f.write(s2)
        print("[DrgCore] ConnectionsManager::getInstance patched for 100 accounts")
