package org.telegram.messenger;

import android.content.Context;
import java.util.*;

public class DrgLang {
  private static final String[] LANGS={"en","uk","ru","ar","fa","tr","de","fr","es","it","pt","pl","id","hi","zh","ja","ko","uz","kk","be","az","vi","th","nl","cs","ro","he"};
  private static final Map<String,String[]> M=new HashMap<>();

  static {
    M.put("refresh",new String[]{
      "Refresh","Оновити","Обновить","تحديث","به‌روزرسانی","Yenile","Aktualisieren","Actualiser","Actualizar","Aggiorna","Atualizar","Odśwież","Segarkan","ताज़ा करें","刷新","更新","새로고침","Yangilash","Жаңарту","Абнавіць","Yenilə","Làm mới","รีเฟรช","Vernieuwen","Obnovit","Reîmprospătare","רענן"
    });
    M.put("unavailable",new String[]{
      "Unavailable","Недоступні","Недоступные","غير متاح","در دسترس نیست","Kullanılamıyor","Nicht verfügbar","Indisponible","No disponible","Non disponibile","Indisponível","Niedostępne","Tidak tersedia","अनुपलब्ध","不可用","利用不可","사용 불가","Mavjud emas","Қолжетімсіз","Недаступныя","Əlçatmaz","Không khả dụng","ไม่พร้อมใช้งาน","Niet beschikbaar","Nedostupné","Indisponibil","לא זמין"
    });
    M.put("refreshing",new String[]{
      "Refreshing proxy list...","Оновлення списку проксі...","Обновление списка прокси...","جارٍ تحديث قائمة البروكسي...","در حال به‌روزرسانی لیست پروکسی...","Proxy listesi yenileniyor...","Proxy-Liste wird aktualisiert...","Actualisation des proxys...","Actualizando lista de proxys...","Aggiornamento lista proxy...","Atualizando lista de proxies...","Odświeżanie listy proxy...","Menyegarkan daftar proxy...","प्रॉक्सी सूची ताज़ा हो रही है...","正在刷新代理列表...","プロキシ一覧を更新中...","프록시 목록 새로고침 중...","Proksi ro'yxati yangilanmoqda...","Прокси тізімі жаңартылуда...","Абнаўленне спіса проксі...","Proksi siyahısı yenilənir...","Đang làm mới danh sách proxy...","กำลังรีเฟรชรายการพร็อกซี...","Proxylijst vernieuwen...","Obnovování seznamu proxy...","Se reîmprospătează lista proxy...","מרענן רשימת פרוקסי..."
    });
    M.put("removed_n",new String[]{
      "Removed unavailable: ","Видалено недоступних: ","Удалено недоступных: ","تم حذف غير المتاح: ","پروکسی‌های نامعتبر حذف شد: ","Kullanılamayan silindi: ","Nicht verfügbare entfernt: ","Indisponibles supprimés : ","No disponibles eliminados: ","Non disponibili rimossi: ","Indisponíveis removidos: ","Usunięto niedostępne: ","Tidak tersedia dihapus: ","अनुपलब्ध हटाए गए: ","已删除不可用代理: ","利用不可を削除: ","사용 불가 삭제됨: ","Mavjud emaslar o'chirildi: ","Қолжетімсіздер өшірілді: ","Выдалена недаступных: ","Əlçatmazlar silindi: ","Đã xóa không khả dụng: ","ลบที่ใช้งานไม่ได้แล้ว: ","Niet-beschikbaar verwijderd: ","Odstraněno nedostupných: ","Indisponibile eliminate: ","הוסרו לא זמינים: "
    });
    M.put("no_unavail",new String[]{
      "No unavailable proxies","Немає недоступних проксі","Нет недоступных прокси","لا يوجد بروكسي غير متاح","پروکسی غیرفعالی وجود ندارد","Kullanılamayan proxy yok","Keine nicht verfügbaren Proxys","Aucun proxy indisponible","No hay proxys no disponibles","Nessun proxy non disponibile","Sem proxies indisponíveis","Brak niedostępnych proxy","Tidak ada proxy tidak tersedia","कोई अनुपलब्ध प्रॉक्सी नहीं","没有不可用的代理","利用不可なプロキシはありません","사용 불가 프록시 없음","Mavjud emas proksilar yo'q","Қолжетімсіз прокси жоқ","Няма недаступных проксі","Əlçatmaz proksi yoxdur","Không có proxy nào lỗi","ไม่มีพร็อกซีที่ใช้งานไม่ได้","Geen onbeschikbare proxy's","Žádné nedostupné proxy","Nu există proxy-uri indisponibile","אין שרתי פרוקסי לא זמינים"
    });
    M.put("type",new String[]{
      "Type","Тип","Тип","النوع","نوع","Tür","Typ","Type","Tipo","Tipo","Tipo","Typ","Tipe","प्रकार","类型","種類","유형","Turi","Түрі","Тып","Növ","Loại","ประเภท","Type","Typ","Tip","סוג"
    });
    M.put("mtproto",new String[]{
      "MTProto Proxy","Проксі MTProto","Прокси MTProto","بروكسي MTProto","پروکسی MTProto","MTProto Proxy","MTProto-Proxy","Proxy MTProto","Proxy MTProto","Proxy MTProto","Proxy MTProto","Proxy MTProto","Proxy MTProto","MTProto प्रॉक्सी","MTProto 代理","MTProto プロキシ","MTProto 프록시","MTProto Proksi","MTProto Прокси","Проксі MTProto","MTProto Proksi","Proxy MTProto","พร็อกซี MTProto","MTProto-proxy","MTProto Proxy","Proxy MTProto","פרוקסי MTProto"
    });
    M.put("country",new String[]{
      "Country","Країна","Страна","الدولة","کشور","Ülke","Land","Pays","País","Paese","País","Kraj","Negara","देश","国家","国","국가","Mamlakat","Ел","Краіна","Ölkə","Quốc gia","ประเทศ","Land","Země","Țară","מדינה"
    });
    M.put("bg_sel_err",new String[]{
      "This account cannot be disabled while it is selected.","Акаунт неможливо вимкнути, поки він вибраний.","Аккаунт невозможно отключить, пока он выбран.","لا يمكن إيقاف تشغيل الحساب طالما أنه محدد حالياً.","تا زمانی که این حساب انتخاب شده است، امکان غیرفعال کردن آن وجود ندارد.","Seçili olduğu sürece bu hesap devre dışı bırakılamaz.","Das Konto kann nicht deaktiviert werden, solange es ausgewählt ist.","Impossible de désactiver le compte tant qu'il est sélectionné.","No se puede desactivar la cuenta mientras esté seleccionada.","Impossibile disattivare l'account mentre è selezionato.","Não é possível desativar a conta enquanto ela estiver selecionada.","Nie można wyłączyć konta, dopóki jest wybrane.","Akun tidak dapat dinonaktifkan selama masih dipilih.","चयनित रहते समय इस खाते को अक्षम नहीं किया जा सकता।","当前选中的账号无法被关闭。","選択中のアカウントは無効にできません。","현재 선택된 계정은 비활성화할 수 없습니다.","Tanlangan vaqtda ushbu akkauntni o'chirib bo'lmaydi.","Таңдалып тұрған кезде бұл аккаунтты өшіру мүмкін емес.","Акаунт немагчыма адключыць, пакуль ён выбраны.","Seçili olduğu müddətdə bu hesabı söndürmək olmaz.","Không thể tắt tài khoản khi tài khoản này đang được chọn.","ไม่สามารถปิดบัญชีนี้ได้ในขณะที่กำลังเลือกใช้งานอยู่","Het account kan niet worden uitgeschakeld zolang het is geselecteerd.","Účet nelze vypnout, dokud je vybrán.","Contul nu poate fi dezactivat cât timp este selectat.","לא ניתן להשבית את החשבון בזמן שהוא נבחר."
    });
    M.put("bg_limit_title",new String[]{
      "Anti-Fraud Limit","Анти-фрод обмеження","Анти-фрод ограничение","حد مكافحة الاحتيال","محدودیت ضد تقلب","Anti-Fraud Sınırı","Anti-Fraud-Limit","Limite anti-fraude","Límite antifraude","Limite anti-frode","Limite antifraude","Limit antyfraudowy","Batas Anti-Penipuan","एंटी-फ्रॉड सीमा","防风控限制","アンチフラウド制限","안티 프로드 제한","Anti-frod cheklovi","Анти-фрод шектеуі","Анты-фрод абмежаванне","Anti-frod limiti","Giới hạn chống gian lận","ขีดจำกัดป้องกันแอนตี้ฟรอด","Anti-fraudelimiet","Limit anti-fraud","Limită anti-fraudă","מגבלת אנטי-הונאה"
    });
    M.put("bg_limit_msg",new String[]{
      "To prevent triggering Telegram's anti-fraud system, you can select at most 10 accounts for background operation.","Для запобігання спрацювання анти-фрод системи Telegram можна вибрати тільки 10 акаунтів для роботи у фоновому режимі.","Для предотвращения срабатывания анти-фрод системы Telegram можно выбрать только 10 акаунтів для работы в фоновом режиме.","لمنع تفعيل نظام مكافحة الاحتيال في تيليجرام، يمكنك اختيار 10 حسابات فقط للعمل في الخلفية.","برای جلوگیری از فعال شدن سیستم ضد تقلب تلگرام، حداکثر ۱۰ حساب برای کار در پس‌زمینه قابل انتخاب است.","Telegram anti-fraud sisteminin tetiklenmesini önlemek için arka planda çalışacak en fazla 10 hesap seçebilirsiniz.","Um das Anti-Fraud-System von Telegram nicht auszulösen, können maximal 10 Konten für den Hintergrundbetrieb ausgewählt werden.","Pour éviter de déclencher le système anti-fraude de Telegram, vous pouvez sélectionner au maximum 10 comptes en arrière-plan.","Para evitar activar el sistema antifraude de Telegram, solo puedes seleccionar hasta 10 cuentas en segundo plano.","Per evitare il sistema anti-frode di Telegram, puoi selezionare al massimo 10 account attivi in background.","Para evitar acionar o sistema antifraude do Telegram, você pode selecionar no máximo 10 contas em segundo plano.","Aby uniknąć blokady antyfraudowej Telegrama, możesz wybrać maksymalnie 10 kont działających w tle.","Untuk mencegah sistem anti-penipuan Telegram, maksimal 10 akun dapat dipilih untuk berjalan di latar belakang.","टेलीग्राम के एंटी-फ्रॉड सिस्टम से बचने के लिए, आप बैकग्राउंड में अधिकतम 10 खाते ही चुन सकते हैं।","为防止触发 Telegram 风控系统，后台运行最多只能选择 10 个账号。","Telegramの不正検知を防ぐため、バックグラウンド動作は最大10アカウントまで選択できます。","Telegram 안티 프로드 시스템 작동을 방지하기 위해 백그라운드 작업은 최대 10개 계정만 선택할 수 있습니다.","Telegram anti-frod tizimi ishga tushishini oldini olish uchun fonda ishlashga ko'pi bilan 10 ta akkaunt tanlash mumkin.","Telegram анти-фрод жүйесі іске қосылмауы үшін фонда жұмыс істеуге ең көбі 10 аккаунт таңдауға болады.","Каб прадухіліць спрацоўванне анты-фрод сістэмы Telegram, можна выбраць толькі 10 акаунтаў для працы ў фоне.","Telegram anti-frod sisteminin işə düşməməsi üçün arxa fonda işləmək üçün maksimum 10 hesab seçə bilərsiniz.","Để tránh kích hoạt hệ thống chống gian lận của Telegram, chỉ có thể chọn tối đa 10 tài khoản chạy nền.","เพื่อป้องกันระบบแอนตี้ฟรอดของ Telegram สามารถเลือกบัญชีทำงานเบื้องหลังได้สูงสุด 10 บัญชี","Om het anti-fraudesysteem van Telegram te voorkomen, kun je maximaal 10 accounts voor achtergrondgebruik selecteren.","Aby nedošlo ke spuštění anti-fraud systému Telegramu, lze pro práci na pozadí vybrat maximálně 10 účtů.","Pentru a preveni sistemul anti-fraudă Telegram, poți selecta maximum 10 conturi pentru rulare în fundal.","כדי למנוע הפעלת מערכת האנטי-הונאה של טלגרם, ניתן לבחור עד 10 חשבונות בלבד לפעילות ברקע."
    });

    M.put("pl_ghost",new String[]{
      "Ghost mode","Режим привида","Режим призрака","وضع الشبح","حالت روح","Hayalet modu","Geistermodus","Mode fantôme","Modo fantasma","Modalità fantasma","Modo fantasma","Tryb ducha","Mode hantu","घोस्ट मोड","幽灵模式","ゴーストモード","고스트 모드","Arvoh rejimi","Елес режимі","Рэжым здані","Kabus rejimi","Chế độ ẩn danh","โหมดผี","Spookmodus","Režim ducha","Mod fantomă","מצב רוח רפאים"
    });
    M.put("pl_fwd",new String[]{
      "Forward chat","Переслати чат","Переслать чат","إعادة توجيه الدردشة","بازارسال چت","Sohbeti ilet","Chat weiterleiten","Transférer le chat","Reenviar chat","Inoltra chat","Encaminhar chat","Przekaż czat","Teruskan obrolan","चैट फ़ॉरवर्ड करें","转发聊天","チャットを転送","채팅 전달","Chatni uzatish","Чатты жіберу","Пераслаць чат","Söhbəti yönləndir","Chuyển tiếp đoạn chat","ส่งต่อแชท","Chat doorsturen","Přeposlat chat","Redirecționează chatul","העבר צ'אט"
    });
    M.put("pl_radar",new String[]{
      "Online radar","Онлайн радар","Онлайн радар","رادار الاتصال","رادار آنلاین","Çevrimiçi radarı","Online-Radar","Radar en ligne","Radar en línea","Radar online","Radar online","Radar online","Radar online","ऑनलाइन रडार","在线雷达","オンラインレーダー","온라인 레이더","Onlayn radar","Онлайн радар","Анлайн радар","Onlayn radar","Radar trực tuyến","เรดาร์ออนไลน์","Online radar","Online radar","Radar online","רדאר אונליין"
    });
    M.put("pl_antidel",new String[]{
      "Anti-delete","Анти-видалення","Анти-удаление","منع الحذف","ضد حذف","Silme koruması","Löschschutz","Anti-suppression","Anti-eliminación","Anti-eliminazione","Anti-exclusão","Ochrona przed usuwaniem","Anti-hapus","एंटी-डिलीट","防撤回","削除防止","삭제 방지","O'chirishdan himoya","Жоюдан қорғау","Анты-выдаленне","Silinməyə qarşı","Chống xóa tin nhắn","ป้องกันการลบ","Anti-verwijderen","Ochrana proti smazání","Anti-ștergere","מניעת מחיקה"
    });
    M.put("pl_unlim",new String[]{
      "Unlimited select","Безліміт вибір","Безлимит выбор","تحديد غير محدود","انتخاب نامحدود","Sınırsız seçim","Unbegrenzte Auswahl","Sélection illimitée","Selección ilimitada","Selezione illimitata","Seleção ilimitada","Wybór bez limitu","Pilih tanpa batas","असीमित चयन","无限选择","無制限選択","무제한 선택","Cheksiz tanlash","Шексіз таңдау","Безліміт выбар","Limitsiz seçim","Chọn không giới hạn","เลือกได้ไม่จำกัด","Onbeperkt selecteren","Neomezený výběr","Selecție nelimitată","בחירה ללא הגבלה"
    });
    M.put("pl_voice",new String[]{
      "Voice changer","Зміна голосу","Изменение голоса","مغير الصوت","تغییر صدا","Ses değiştirici","Stimmenverzerrer","Modificateur de voix","Cambiador de voz","Cambia voce","Modificador de voz","Zmiana głosu","Pengubah suara","आवाज़ बदलें","变声器","ボイスチェンジャー","음성 변조","Ovozni o'zgartirish","Дауысты өзгерту","Змена голасу","Səs dəyişdirici","Đổi giọng nói","เปลี่ยนเสียง","Stemvervormer","Měnič hlasu","Schimbător de voce","משנה קול"
    });
    M.put("pl_vtime",new String[]{
      "Voice timing","Таймінг голосового","Тайминг голосового","توقيت الرسالة الصوتية","زمان‌بندی ویس","Sesli mesaj zamanı","Sprachnachricht-Timing","Minutage vocal","Tiempo del audio","Timing vocale","Tempo do áudio","Czas głosówki","Waktu pesan suara","वॉइस टाइमिंग","语音时间标记","ボイス時刻","음성 시간 표시","Ovozli xabar vaqti","Дауыс уақыты","Таймінг галасавога","Səsli mesaj vaxtı","Thời gian thoại","เวลาข้อความเสียง","Spraakbericht-timing","Časování hlasovky","Cronometru vocal","תזמון הודעה קולית"
    });
    M.put("pl_mutepm",new String[]{
      "Mute PM","Мут в ЛС","Мут в ЛС","كتم الخاص","سایلنت پی‌وی","Özel sohbeti sustur","Privat-Chat stummschalten","Muet en MP","Silenciar MP","Silenzia PM","Silenciar PV","Wycisz PW","Bisukan PM","पीएम म्यूट","私聊静音","DMをミュート","개인 채팅 음소거","Shaxsiy chatni o'chirish","Жеке чатты өшіру","Мут у ПП","Şəxsi söhbəti susdur","Tắt tiếng tin nhắn riêng","ปิดเสียงแชทส่วนตัว","Privéchat dempen","Ztlumit SZ","Dezactivează sunet PM","השתק צ'אט פרטי"
    });
    M.put("pl_delown",new String[]{
      "Delete only own messages","Видалити тільки свої повідомлення","Удалить только свои сообщения","حذف رسائلي فقط","حذف فقط پیام‌های خود","Yalnızca kendi mesajlarımı sil","Nur eigene Nachrichten löschen","Supprimer uniquement mes messages","Eliminar solo mis mensajes","Elimina solo i miei messaggi","Apagar apenas minhas mensagens","Usuń tylko własne wiadomości","Hapus hanya pesan sendiri","केवल अपने संदेश हटाएं","仅删除自己的消息","自分のメッセージのみ削除","내 메시지만 삭제","Faqat o'z xabarlarini o'chirish","Тек өз хабарларын жою","Выдаліць толькі свае паведамленні","Yalnız öz mesajlarımı sil","Chỉ xóa tin nhắn của tôi","ลบเฉพาะข้อความของตัวเอง","Alleen eigen berichten verwijderen","Smazat pouze vlastní zprávy","Șterge doar mesajele proprii","מחק רק את ההודעות שלי"
    });
    M.put("pl_autodel_own",new String[]{
      "Auto-delete own messages","Авто-видалення своїх повідомлень","Автоудаление своих сообщений","الحذف التلقائي لرسائلي","حذف خودکار پیام‌های خود","Kendi mesajlarını otomatik sil","Eigene Nachrichten automatisch löschen","Suppression auto de mes messages","Autoeliminar mis mensajes","Auto-elimina i miei messaggi","Autoexcluir minhas mensagens","Auto-usuwanie własnych wiadomości","Hapus otomatis pesan sendiri","अपने संदेश स्वतः हटाएं","自动删除自己的消息","自分のメッセージを自動削除","내 메시지 자동 삭제","O'z xabarlarini avto-o'chirish","Өз хабарларын авто-жою","Аўта-выдаленне сваіх паведамленняў","Öz mesajlarını avto-sil","Tự động xóa tin nhắn của tôi","ลบข้อความของตัวเองอัตโนมัติ","Eigen berichten automatisch verwijderen","Automatické mazání vlastních zpráv","Ștergere automată a mesajelor proprii","מחיקה אוטומטית של ההודעות שלי"
    });
    M.put("ad_own_global",new String[]{
      "Apply to all chats","Для всіх чатів","Для всех чатов","تطبيق على كل الدردشات","اعمال برای همه چت‌ها","Tüm sohbetlere uygula","Für alle Chats aktivieren","Appliquer à tous les chats","Aplicar a todos los chats","Applica a tutte le chat","Aplicar a todos os chats","Dla wszystkich czatów","Terapkan ke semua obrolan","सभी चैट पर लागू करें","应用于所有聊天","すべてのチャットに適用","모든 채팅에 적용","Barcha chatlar uchun","Барлық чаттар үшін","Для ўсіх чатаў","Bütün söhbətlər üçün","Áp dụng cho mọi đoạn chat","ใช้กับแชททั้งหมด","Toepassen op alle chats","Pro všechny chaty","Pentru toate chaturile","החל על כל הצ'אטים"
    });
    M.put("ad_own_off",new String[]{
      "Off","Вимкнено","Выключено","إيقاف","خاموش","Kapalı","Aus","Désactivé","Desactivado","Disattivato","Desativado","Wyłączone","Mati","बंद","关闭","オフ","꺼짐","O'chirilgan","Өшірулі","Выключана","Sönülü","Tắt","ปิด","Uit","Vypnuto","Oprit","כבוי"
    });
    M.put("ad_own_3s",new String[]{
      "3 seconds","3 секунди","3 секунды","3 ثوانٍ","۳ ثانیه","3 saniye","3 Sekunden","3 secondes","3 segundos","3 secondi","3 segundos","3 sekundy","3 detik","3 सेकंड","3 秒","3秒","3초","3 soniya","3 секунд","3 секунды","3 saniyə","3 giây","3 วินาที","3 seconden","3 sekundy","3 secunde","3 שניות"
    });
    M.put("ad_own_30s",new String[]{
      "30 seconds","30 секунд","30 секунд","30 ثانية","۳۰ ثانیه","30 saniye","30 Sekunden","30 secondes","30 segundos","30 secondi","30 segundos","30 sekund","30 detik","30 सेकंड","30 秒","30秒","30초","30 soniya","30 секунд","30 секунд","30 saniyə","30 giây","30 วินาที","30 seconden","30 sekund","30 secunde","30 שניות"
    });
    M.put("ad_own_5m",new String[]{
      "5 minutes","5 хвилин","5 минут","5 دقائق","۵ دقیقه","5 dakika","5 Minuten","5 minutes","5 minutos","5 minuti","5 minutos","5 minut","5 menit","5 मिनट","5 分钟","5分","5분","5 daqiqa","5 минут","5 хвілін","5 dəqiqə","5 phút","5 นาที","5 minuten","5 minut","5 minute","5 דקות"
    });
    M.put("ad_own_1h",new String[]{
      "1 hour","1 година","1 час","ساعة واحدة","۱ ساعت","1 saat","1 Stunde","1 heure","1 hora","1 ora","1 hora","1 godzina","1 jam","1 घंटा","1 小时","1時間","1시간","1 soat","1 сағат","1 гадзіна","1 saat","1 giờ","1 ชั่วโมง","1 uur","1 hodina","1 oră","שעה אחת"
    });
    M.put("ad_own_6h",new String[]{
      "6 hours","6 годин","6 часов","6 ساعات","۶ ساعت","6 saat","6 Stunden","6 heures","6 horas","6 ore","6 horas","6 godzin","6 jam","6 घंटे","6 小时","6時間","6시간","6 soat","6 сағат","6 гадзін","6 saat","6 giờ","6 ชั่วโมง","6 uur","6 hodin","6 ore","6 שעות"
    });
    M.put("ad_own_1d",new String[]{
      "1 day","1 день","1 день","يوم واحد","۱ روز","1 gün","1 Tag","1 jour","1 día","1 giorno","1 dia","1 dzień","1 hari","1 दिन","1 天","1日","1일","1 kun","1 күн","1 дзень","1 gün","1 ngày","1 วัน","1 dag","1 den","1 zi","יום אחד"
    });
    M.put("ad_own_1mo",new String[]{
      "1 month","1 місяць","1 месяц","شهر واحد","۱ ماه","1 ay","1 Monat","1 mois","1 mes","1 mese","1 mês","1 miesiąc","1 bulan","1 महीना","1 个月","1か月","1개월","1 oy","1 ай","1 месяц","1 ay","1 tháng","1 เดือน","1 maand","1 měsíc","1 lună","חודש אחד"
    });
    M.put("pl_faceblur",new String[]{
      "Face blur","Блюр обличчя","Размытие лица","تمويه الوجه","تار کردن چهره","Yüz bulanıklaştırma","Gesicht weichzeichnen","Flouter le visage","Desenfocar rostro","Sfoca volto","Desfocar rosto","Rozmycie twarzy","Buramkan wajah","चेहरा धुंधला करें","人脸模糊","顔ぼかし","얼굴 블러","Yuzni xiralashtirish","Бетті бұлдырату","Блюр твару","Üz bulanıqlaşdırma","Làm mờ khuôn mặt","เบลอใบหน้า","Gezicht vervagen","Rozmazání obličeje","Blur față","טשטוש פנים"
    });
    M.put("pl_log",new String[]{
      "Log","Журнал","Журнал","السجل","گزارش","Günlük","Protokoll","Journal","Registro","Registro","Registro","Dziennik","Log","लॉग","日志","ログ","로그","Jurnal","Журнал","Журнал","Jurnal","Nhật ký","บันทึก","Logboek","Protokol","Jurnal","יומן"
    });

    M.put("gh_msg",new String[]{
      "Don't read messages","Не читати повідомлення","Не читать сообщения","عدم قراءة الرسائل","عدم خواندن پیام‌ها","Mesajları okuma","Nachrichten nicht lesen","Ne pas lire les messages","No leer mensajes","Non leggere i messaggi","Não ler mensagens","Nie czytaj wiadomości","Jangan baca pesan","संदेश न पढ़ें","不读消息","メッセージを既読にしない","메시지 읽음 표시 안 함","Xabarlarni o'qimaslik","Хабарларды оқымау","Не чытаць паведамленні","Mesajları oxuma","Không đọc tin nhắn","ไม่อ่านข้อความ","Berichten niet lezen","Nečíst zprávy","Nu citi mesajele","אל תקרא הודעות"
    });
    M.put("gh_stories",new String[]{
      "Don't read stories","Не читати історії","Не читать истории","عدم مشاهدة القصص","عدم مشاهده استوری‌ها","Hikayeleri görme","Stories nicht ansehen","Ne pas voir les stories","No ver historias","Non vedere le storie","Não ver stories","Nie oglądaj relacji","Jangan lihat cerita","स्टोरी न देखें","不看动态","ストーリーを既読にしない","스토리 읽음 표시 안 함","Storislarni ko'rmaslik","Стористерді көрмеу","Не глядзець гісторыі","Hekayələrə baxma","Không xem tin","ไม่ดูสตอรี่","Verhalen niet bekijken","Nečíst příběhy","Nu vedea poveștile","אל תצפה בסטוריז"
    });
    M.put("gh_online",new String[]{
      "Don't send online","Не надсилати «в мережі»","Не отправлять «в сети»","عدم إرسال حالة متصل","عدم ارسال وضعیت آنلاین","Çevrimiçi gönderme","Online-Status verbergen","Masquer le statut en ligne","No enviar «en línea»","Non inviare «online»","Não enviar «online»","Nie wysyłaj «online»","Jangan kirim status online","ऑनलाइन स्थिति न भेजें","不发送在线状态","オンライン状態を送信しない","온라인 상태 전송 안 함","Onlayn holatini yubormaslik","Онлайн күйін жібермеу","Не дасылаць «у сетцы»","Onlayn statusu göndərmə","Không gửi trạng thái trực tuyến","ไม่ส่งสถานะออนไลน์","Online-status verbergen","Neposílat «online»","Nu trimite «online»","אל תשלח סטטוס מחובר"
    });
    M.put("gh_typing",new String[]{
      "Don't send typing","Не надсилати «друкую»","Не отправлять «печатаю»","عدم إرسال جاري الكتابة","عدم ارسال در حال تایپ","Yazıyor gönderme","«Schreibt» verbergen","Masquer «écrit»","No enviar «escribiendo»","Non inviare «sta scrivendo»","Não enviar «digitando»","Nie wysyłaj «pisze»","Jangan kirim status mengetik","टाइपिंग स्थिति न भेजें","不发送正在输入","入力中を送信しない","입력 중 전송 안 함","Yozmoqda holatini yubormaslik","Теру күйін жібермеу","Не дасылаць «друкуе»","Yazır statusu göndərmə","Không gửi đang nhập","ไม่ส่งสถานะกำลังพิมพ์","Typstatus verbergen","Neposílat «píše»","Nu trimite «scrie»","אל תשלח מקליד"
    });
    M.put("gh_offline",new String[]{
      "Auto offline","Автоматичний «офлайн»","Автоматический «офлайн»","غير متصل تلقائياً","آفلاین خودکار","Otomatik çevrimdışı","Auto-Offline","Hors ligne auto","Desconexión automática","Offline automatico","Offline automático","Auto offline","Offline otomatis","ऑटो ऑफ़लाइन","自动离线","自動オフライン","자동 오프라인","Avto oflayn","Авто офлайн","Аўтаматычны «афлайн»","Avto oflayn","Tự động ngoại tuyến","ออฟไลน์อัตโนมัติ","Automatisch offline","Automaticky offline","Offline automat","אופליין אוטומטי"
    });
    M.put("gh_interact",new String[]{
      "Read on interaction","Читати при взаємодіях","Читать при взаимодействиях","القراءة عند التفاعل","خواندن هنگام تعامل","Etkileşimde oku","Bei Interaktion lesen","Lire à l'interaction","Leer al interactuar","Leggi all'interazione","Ler ao interagir","Czytaj przy interakcji","Baca saat berinteraksi","इंटरैक्शन पर पढ़ें","互动时已读","操作時に既読にする","상호작용 시 읽음 처리","Aloqada o'qish","Әрекетте оқу","Чытаць пры ўзаемадзеянні","Qarşılıqlı əlaqədə oxu","Đọc khi tương tác","อ่านเมื่อมีการโต้ตอบ","Lezen bij interactie","Přečíst při interakci","Citește la interacțiune","קרא בעת אינטראקציה"
    });
    M.put("radar_empty",new String[]{
      "No people found","Немає людей у діалогах","Нет людей в диалогах","لم يتم العثور على أشخاص","هیچ شخصی یافت نشد","Kişi bulunamadı","Keine Personen gefunden","Aucune personne trouvée","No se encontraron personas","Nessuna persona trovata","Nenhuma pessoa encontrada","Nie znaleziono osób","Tidak ada orang ditemukan","कोई व्यक्ति नहीं मिला","未找到联系人","ユーザーが見つかりません","사용자를 찾을 수 없습니다","Odamlar topilmadi","Адамдар табылмады","Няма людзей у дыялогах","İnsan tapılmadı","Không tìm thấy người nào","ไม่พบบุคคล","Geen personen gevonden","Nenalezeni žádní lidé","Nu s-au găsit persoane","לא נמצאו אנשים"
    });
    M.put("antidel_empty",new String[]{
      "No chats or people found","Немає чатів чи людей","Нет чатов или людей","لم يتم العثور على محادثات","هیچ چت یا شخصی یافت نشد","Sohbet veya kişi bulunamadı","Keine Chats oder Personen gefunden","Aucun chat ou personne trouvé","No se encontraron chats ni personas","Nessuna chat o persona trovata","Nenhum chat ou pessoa encontrada","Nie znaleziono czatów ani osób","Tidak ada obrolan ditemukan","कोई चैट या व्यक्ति नहीं मिला","未找到聊天或联系人","チャットが見つかりません","채팅이나 사람을 찾을 수 없습니다","Chat yoki odamlar topilmadi","Чаттар немесе адамдар табылмады","Няма чатаў ці людзей","Söhbət və ya insan tapılmadı","Không tìm thấy đoạn chat nào","ไม่พบแชทหรือบุคคล","Geen chats of personen gevonden","Nenalezeny žádné chaty ani lidé","Nu s-au găsit chaturi sau persoane","לא נמצאו צ'אטים או אנשים"
    });
    M.put("mute_pm_only",new String[]{
      "Available in private chats only","Доступно лише в особистих чатах","Доступно только в личных чатах","متاح في المحادثات الخاصة فقط","فقط در چت‌های خصوصی در دسترس است","Yalnızca özel sohbetlerde kullanılabilir","Nur in privaten Chats verfügbar","Disponible uniquement en privé","Solo disponible en chats privados","Disponibile solo nelle chat private","Disponível apenas em chats privados","Dostępne tylko w czatach prywatnych","Hanya tersedia di obrolan pribadi","केवल निजी चैट में उपलब्ध","仅在私聊中可用","個人チャットでのみ利用可能","개인 채팅에서만 사용 가능","Faqat shaxsiy chatlarda mavjud","Тек жеке чаттарда қолжетімді","Даступна толькі ў асабістых чатах","Yalnız şəxsi söhbətlərdə mövcuddur","Chỉ khả dụng trong trò chuyện riêng tư","ใช้ได้เฉพาะในแชทส่วนตัวเท่านั้น","Alleen beschikbaar in privéchats","Dostupné pouze v soukromých chatech","Disponibil doar în chaturi private","זמין בצ'אטים פרטיים בלבד"
    });

    M.put("pl_bypass",new String[]{
      "Allow saving","Зняти захист","Снять защиту","إزالة الحماية","حذف محدودیت","Korumayı kaldır","Schutz aufheben","Lever la protection","Quitar protección","Rimuovi protezione","Remover proteção","Zdejmij ochronę","Hapus proteksi","सुरक्षा हटाएं","解除保存限制","保存制限を解除","저장 제한 해제","Himoyani olish","Қорғанысты алу","Зняць абарону","Qorumanı sil","Bỏ chặn lưu","ปลดล็อกการบันทึก","Beveiliging opheffen","Zrušit ochranu","Elimină protecția","הסר הגנה"
    });
    M.put("ad_private",new String[]{
      "Private","Особисті","Личные","الخاصة","شخصی","Kişisel","Privat","Privés","Privados","Privati","Privados","Prywatne","Pribadi","निजी","私聊","個人","개인","Shaxsiy","Жеке","Асабістыя","Şəxsi","Riêng tư","ส่วนตัว","Privé","Soukromé","Private","פרטיים"
    });
    M.put("ad_groups",new String[]{
      "Groups","Групи","Группы","المجموعات","گروه‌ها","Gruplar","Gruppen","Groupes","Grupos","Gruppi","Grupos","Grupy","Grup","समूह","群组","グループ","그룹","Guruhlar","Топтар","Групы","Qruplar","Nhóm","กลุ่ม","Groepen","Skupiny","Grupuri","קבוצות"
    });
    M.put("ad_channels",new String[]{
      "Channels","Канали","Каналы","القنوات","کانال‌ها","Kanallar","Kanäle","Chaînes","Canales","Canali","Canais","Kanały","Saluran","चैनल","频道","チャンネル","채널","Kanallar","Арналар","Каналы","Kanallar","Kênh","ช่อง","Kanalen","Kanály","Canale","ערוצים"
    });
    M.put("fwd_cap_title",new String[]{
      "Media captions","Опис до медіа","Описание к медиа","وصف الوسائط","توضیحات رسانه","Medya açıklaması","Medien-Text","Légendes média","Descripción media","Didascalie media","Legendas de mídia","Opisy mediów","Keterangan media","मीडिया कैप्शन","媒体说明","メディアの説明","미디어 설명","Media izohi","Медиа сипаттамасы","Апісанне да медыя","Media açıqlaması","Chú thích media","คำอธิบายสื่อ","Mediabijschriften","Popisky médií","Descrieri media","כיתובי מדיה"
    });
    M.put("fwd_cap_msg",new String[]{
      "Messages will be sent cleanly without \"Forwarded from\". Keep media captions?","Повідомлення перешлються чисто без «Переслано від». Залишити опис до медіа?","Сообщения перешлются чисто без «Переслано от». Оставить описание к медиа?","سيتم الإرسال بدون «معاد توجيهه». الاحتفاظ بوصف الوسائط؟","پیام‌ها بدون نام فرستنده ارسال می‌شوند. توضیحات رسانه بماند؟","Mesajlar gönderen olmadan iletilecek. Medya açıklamaları kalsın mı?","Nachrichten werden ohne Autor weitergeleitet. Medien-Text behalten?","Envoi sans l'auteur. Garder les légendes des médias ?","Se enviará sin autor. ¿Mantener la descripción de los medios?","Invio senza autore. Mantenere le didascalie dei media?","Envio sem autor. Manter legendas das mídias?","Wysyłka bez autora. Zachować opisy mediów?","Pesan dikirim tanpa pengirim. Pertahankan keterangan media?","संदेश बिना लेखक के भेजे जाएंगे। मीडिया कैप्शन रखें?","将不显示转发来源。是否保留媒体说明文字？","転送元なしで送信します。メディアの説明を残しますか？","작성자 표시 없이 전달됩니다. 미디어 설명을 유지할까요?","Xabarlar muallifsiz yuboriladi. Media izohlari qolsinmi?","Хабарлар авторсыз жіберіледі. Медиа сипаттамасы қалсын ба?","Паведамленні прыйдуць без аўтара. Пакінуць апісанне да медыя?","Mesajlar müəllifsiz göndəriləcək. Media açıqlaması qalsın?","Tin nhắn sẽ gửi sạch không hiện nguồn. Giữ lại chú thích media?","ข้อความจะถูกส่งแบบไม่แสดงผู้ส่ง ต้องการเก็บคำอธิบายสื่อหรือไม่?","Berichten worden zonder afzender verzonden. Bijschriften behouden?","Zprávy se odešlou bez autora. Ponechat popisky médií?","Mesajele se trimit fără autor. Păstrezi descrierile media?","ההודעות יישלחו ללא שם שולח. לשמור כיתובי מדיה?"
    });
    M.put("fwd_keep_cap",new String[]{
      "Keep captions","Залишити опис","Оставить описание","إبقاء الوصف","نگه داشتن","Açıklama kalsın","Text behalten","Garder","Con descripción","Mantieni","Manter","Z opisem","Simpan teks","कैप्शन रखें","保留说明","説明を残す","설명 유지","Izoh bilan","Сипаттамамен","З апісаннем","Açıqlama ilə","Giữ chú thích","เก็บคำอธิบาย","Met tekst","S popiskem","Cu descriere","שמור כיתוב"
    });
    M.put("fwd_drop_cap",new String[]{
      "No captions","Без опису","Без описания","بدون وصف","بدون توضیح","Açıklamasız","Ohne Text","Sans légende","Sin descripción","Senza","Sem legenda","Bez opisu","Tanpa teks","बिना कैप्शन","无说明","説明なし","설명 없음","Izohsiz","Сипаттамасыз","Без апісання","Açıqlamasız","Không chú thích","ไม่มีคำอธิบาย","Zonder tekst","Bez popisku","Fără descriere","ללא כיתוב"
    });
    M.put("ad_ttl_saved",new String[]{
      "View-once media saved","Збережено одноразове медіа","Сохранено одноразовое медиа","تم حفظ وسائط العرض مرة واحدة","رسانه یک‌بارمصرف ذخیره شد","Tek seferlik medya kaydedildi","Einmal-Medium gespeichert","Média éphémère enregistré","Media efímero guardado","Media effimero salvato","Mídia única salva","Zapisano media jednorazowe","Media sekali lihat disimpan","एक बार देखने वाला मीडिया सहेजा गया","已保存阅后即焚媒体","一度きりメディアを保存","일회성 미디어 저장됨","Bir martalik media saqlandi","Бір реттік медиа сақталды","Захавана аднаразовае медыя","Bir dəfəlik media saxlandı","Đã lưu media xem một lần","บันทึกสื่อดูครั้งเดียวแล้ว","Eenmalige media opgeslagen","Jednorázové médium uloženo","Media unică salvată","מדיה חד-פעמית נשמרה"
    });

    // ===== TDATA IMPORT / EXPORT (27 languages) =====
    M.put("td_login",new String[]{
      "Login via TData","Увійти по TData","Войти по TData","الدخول عبر TData","ورود با TData","TData ile giriş","Per TData anmelden","Connexion TData","Entrar con TData","Accedi con TData","Entrar via TData","Zaloguj przez TData","Masuk via TData","TData से लॉगिन","通过 TData 登录","TDataでログイン","TData로 로그인","TData orqali kirish","TData арқылы кіру","Увайсці па TData","TData ilə giriş","Đăng nhập TData","เข้าสู่ระบบด้วย TData","Inloggen via TData","Přihlásit přes TData","Autentificare TData","התחבר עם TData"
    });
    M.put("td_import_instr",new String[]{
      "1. Pack one account's \"tdata\" folder into a .zip file.\n2. Close this account on PC first so the session key does not conflict (AUTH_KEY_DUPLICATED).\n3. Tap \"Select .zip\" and pick the archive.\n(If TData has a local passcode, you will be asked to enter it.)",
      "1. Запакуйте папку «tdata» (один акаунт) у .zip архів.\n2. Обов'язково закрийте цей акаунт на ПК, щоб ключ сесії не дублювався (AUTH_KEY_DUPLICATED).\n3. Натисніть «Вибрати .zip» і вкажіть архів.\n(Якщо на TData стоїть пароль — додаток попросить ввести його.)",
      "1. Упакуйте папку «tdata» (один аккаунт) в .zip архив.\n2. Обязательно закройте этот аккаунт на ПК, чтобы ключ сессии не дублировался (AUTH_KEY_DUPLICATED).\n3. Нажмите «Выбрать .zip» и укажите архив.\n(Если на TData стоит пароль — приложение попросит ввести его.)",
      "1. اضغط مجلد tdata لحساب واحد في ملف .zip.\n2. أغلق الحساب على الكمبيوتر أولاً لتجنب تعارض المفتاح (AUTH_KEY_DUPLICATED).\n3. اضغط «اختر .zip» وحدد الأرشيف.",
      "1. پوشه tdata یک حساب را در فایل .zip فشرده کنید.\n2. ابتدا حساب را روی کامپیوتر ببندید تا تداخل کلید رخ ندهد (AUTH_KEY_DUPLICATED).\n3. روی «انتخاب .zip» بزنید.",
      "1. Tek bir hesabın \"tdata\" klasörünü .zip yapın.\n2. Anahtar çakışmasını (AUTH_KEY_DUPLICATED) önlemek için önce PC'de kapatın.\n3. \".zip seç\" butonuna dokunun.",
      "1. Packe den Ordner \"tdata\" (1 Konto) in eine .zip-Datei.\n2. Schließe das Konto zuerst am PC, um AUTH_KEY_DUPLICATED zu vermeiden.\n3. Tippe auf \".zip wählen\".",
      "1. Compressez le dossier « tdata » (1 compte) en .zip.\n2. Fermez d'abord le compte sur PC pour éviter AUTH_KEY_DUPLICATED.\n3. Appuyez sur « Choisir .zip ».",
      "1. Comprime la carpeta «tdata» (1 cuenta) en un .zip.\n2. Cierra la cuenta en PC primero para evitar AUTH_KEY_DUPLICATED.\n3. Pulsa «Elegir .zip».",
      "1. Comprimi la cartella \"tdata\" (1 account) in un .zip.\n2. Chiudi prima l'account su PC per evitare AUTH_KEY_DUPLICATED.\n3. Tocca \"Scegli .zip\".",
      "1. Compacte a pasta \"tdata\" (1 conta) em um .zip.\n2. Feche a conta no PC antes para evitar AUTH_KEY_DUPLICATED.\n3. Toque em \"Escolher .zip\".",
      "1. Spakuj folder \"tdata\" (1 konto) do pliku .zip.\n2. Zamknij najpierw konto na PC, aby uniknąć AUTH_KEY_DUPLICATED.\n3. Kliknij \"Wybierz .zip\".",
      "1. Kompres folder \"tdata\" (1 akun) ke file .zip.\n2. Tutup akun di PC dulu agar tidak terjadi AUTH_KEY_DUPLICATED.\n3. Ketuk \"Pilih .zip\".",
      "1. एक खाते के \"tdata\" फ़ोल्डर को .zip में पैक करें।\n2. AUTH_KEY_DUPLICATED से बचने के लिए पहले PC पर बंद करें।\n3. \".zip चुनें\" पर टैप करें।",
      "1. 将单个账号的 tdata 文件夹压缩为 .zip 文件。\n2. 请先在电脑端关闭该账号，避免密钥冲突 (AUTH_KEY_DUPLICATED)。\n3. 点击“选择 .zip”导入。",
      "1. 1アカウントの「tdata」フォルダを.zipに圧縮します。\n2. キー競合(AUTH_KEY_DUPLICATED)を防ぐためPC側を閉じてください。\n3. 「.zipを選択」をタップします。",
      "1. 계정 1개의 \"tdata\" 폴더를 .zip으로 압축하세요.\n2. 키 충돌(AUTH_KEY_DUPLICATED) 방지를 위해 PC에서 먼저 닫으세요.\n3. \".zip 선택\"을 누르세요.",
      "1. Bitta akkauntning \"tdata\" papkasini .zip qiling.\n2. Kalit to'qnashuvini (AUTH_KEY_DUPLICATED) oldini olish uchun avval kompyuterda yoping.\n3. \".zip tanlash\" tugmasini bosing.",
      "1. Бір аккаунттың «tdata» бумасын .zip мұрағатына салыңыз.\n2. Кілт қайталанбауы үшін (AUTH_KEY_DUPLICATED) алдымен ПК-да жабыңыз.\n3. «.zip таңдау» батырмасын басыңыз.",
      "1. Запакуйце папку «tdata» (адзін акаунт) у .zip архіў.\n2. Закрыйце акаунт на ПК, каб не было AUTH_KEY_DUPLICATED.\n3. Націсніце «Выбраць .zip».",
      "1. Bir hesabın \"tdata\" qovluğunu .zip edin.\n2. Açar toqquşması (AUTH_KEY_DUPLICATED) olmaması üçün əvvəl PC-də bağlayın.\n3. \".zip seç\" düyməsini basın.",
      "1. Nén thư mục \"tdata\" (1 tài khoản) thành file .zip.\n2. Đóng tài khoản trên PC trước để tránh trùng khóa (AUTH_KEY_DUPLICATED).\n3. Nhấn \"Chọn .zip\".",
      "1. บีบอัดโฟลเดอร์ \"tdata\" (1 บัญชี) เป็นไฟล์ .zip\n2. ปิดบัญชีบน PC ก่อนเพื่อป้องกันคีย์ซ้ำ (AUTH_KEY_DUPLICATED)\n3. แตะ \"เลือก .zip\"",
      "1. Pak de map \"tdata\" (1 account) in als .zip.\n2. Sluit eerst op PC om AUTH_KEY_DUPLICATED te voorkomen.\n3. Tik op \".zip kiezen\".",
      "1. Zabalte složku \"tdata\" (1 účet) do .zip.\n2. Nejprve zavřete účet na PC kvůli AUTH_KEY_DUPLICATED.\n3. Klepněte na \"Vybrat .zip\".",
      "1. Arhivează folderul \"tdata\" (1 cont) într-un .zip.\n2. Închide întâi contul pe PC pentru a evita AUTH_KEY_DUPLICATED.\n3. Apasă \"Alege .zip\".",
      "1. דחוס את תיקיית \"tdata\" (חשבון אחד) לקובץ .zip.\n2. סגור קודם את החשבון במחשב כדי למנוע AUTH_KEY_DUPLICATED.\n3. לחץ על \"בחר .zip\"."
    });
    M.put("td_pick_zip",new String[]{
      "Select .zip","Вибрати .zip","Выбрать .zip","اختر .zip","انتخاب .zip",".zip seç",".zip wählen","Choisir .zip","Elegir .zip","Scegli .zip","Escolher .zip","Wybierz .zip","Pilih .zip",".zip चुनें","选择 .zip",".zipを選択",".zip 선택",".zip tanlash",".zip таңдау","Выбраць .zip",".zip seç","Chọn .zip","เลือก .zip",".zip kiezen","Vybrat .zip","Alege .zip","בחר .zip"
    });
    M.put("td_importing",new String[]{
      "Importing TData...","Імпорт TData...","Импорт TData...","جارٍ استيراد TData...","در حال وارد کردن TData...","TData içe aktarılıyor...","TData wird importiert...","Import TData...","Importando TData...","Importazione TData...","Importando TData...","Importowanie TData...","Mengimpor TData...","TData आयात हो रहा है...","正在导入 TData...","TDataをインポート中...","TData 가져오는 중...","TData import qilinmoqda...","TData импортталуда...","Імпарт TData...","TData idxal olunur...","Đang nhập TData...","กำลังนำเข้า TData...","TData importeren...","Import TData...","Se importă TData...","מייבא TData..."
    });
    M.put("td_import_ok",new String[]{
      "TData imported! Restarting...","TData імпортовано! Перезапуск...","TData импортирована! Перезапуск...","تم استيراد TData! إعادة التشغيل...","TData وارد شد! راه‌اندازی مجدد...","TData aktarıldı! Yeniden başlatılıyor...","TData importiert! Neustart...","TData importé ! Redémarrage...","¡TData importada! Reiniciando...","TData importata! Riavvio...","TData importada! Reiniciando...","TData zaimportowana! Restart...","TData diimpor! Memulai ulang...","TData आयात हो गया! रीस्टार्ट...","TData 导入成功！正在重启...","TDataをインポートしました！再起動中...","TData 가져오기 완료! 재시작 중...","TData yuklandi! Qayta ishga tushmoqda...","TData импортталды! Қайта қосылуда...","TData імпартавана! Перазапуск...","TData yükləndi! Yenidən başladılır...","Đã nhập TData! Đang khởi động lại...","นำเข้า TData แล้ว! กำลังรีสตาร์ท...","TData geïmporteerd! Herstarten...","TData importována! Restart...","TData importat! Repornire...","TData יובא! מפעיל מחדש..."
    });
    M.put("td_err_not_found",new String[]{
      "key_datas / tdata not found in .zip","У .zip не знайдено папку tdata / key_datas","В .zip не найдена папка tdata / key_datas","لم يتم العثور على tdata في الأرشيف","پوشه tdata در فایل پیدا نشد","Arşivde tdata / key_datas bulunamadı","tdata / key_datas nicht im .zip gefunden","tdata / key_datas introuvable dans le .zip","No se encontró tdata en el .zip","tdata non trovato nel file .zip","tdata não encontrada no .zip","Nie znaleziono tdata w pliku .zip","tdata tidak ditemukan di .zip","ज़िप में tdata नहीं मिला","压缩包中未找到 tdata / key_datas","zip内にtdataが見つかりません","zip에서 tdata를 찾을 수 없습니다",".zip ichida tdata topilmadi",".zip ішінде tdata табылмады","У .zip не знойдзена tdata","Arxivdə tdata tapılmadı","Không tìm thấy tdata trong .zip","ไม่พบ tdata ในไฟล์ .zip","tdata niet gevonden in .zip","tdata nebyla v .zip nalezena","tdata nu a fost găsit în .zip","לא נמצא tdata בקובץ .zip"
    });
    M.put("td_err_pass",new String[]{
      "Wrong TData password","Невірний пароль TData","Неверный пароль TData","كلمة مرور TData خاطئة","رمز TData اشتباه است","Yanlış TData şifresi","Falsches TData-Passwort","Mot de passe TData incorrect","Contraseña TData incorrecta","Password TData errata","Senha TData incorreta","Nieprawidłowe hasło TData","Kata sandi TData salah","गलत TData पासवर्ड","TData 密码错误","TDataパスワードが違います","TData 비밀번호가 틀렸습니다","TData paroli noto'g'ri","TData құпиясөзі қате","Няправільны пароль TData","Yanlış TData şifrəsi","Sai mật khẩu TData","รหัสผ่าน TData ไม่ถูกต้อง","Verkeerd TData-wachtwoord","Špatné heslo TData","Parolă TData greșită","סיסמת TData שגויה"
    });
    M.put("td_err_full",new String[]{
      "All 100 account slots are full","Усі 100 слотів акаунтів зайняті","Все 100 слотов аккаунтов заняты","جميع 100 حساب ممتلئة","هر ۱۰۰ جایگاه حساب پر است","Tüm 100 hesap dolu","Alle 100 Konten sind belegt","Les 100 emplacements sont pleins","Los 100 espacios están llenos","Tutti i 100 slot sono pieni","Todos os 100 slots estão cheios","Wszystkie 100 miejsc jest zajętych","Semua 100 slot akun penuh","सभी 100 खाते भरे हैं","100 个账号槽位已满","100アカウントの上限に達しました","100개 계정이 모두 찼습니다","Barcha 100 ta slot band","Барлық 100 орын бос емес","Усе 100 слотаў занятыя","Bütün 100 yer doludur","Đã đầy 100 tài khoản","ครบ 100 บัญชีแล้ว","Alle 100 accounts zijn vol","Všech 100 slotů je plných","Toate cele 100 de conturi sunt pline","כל 100 החשבונות תפוסים"
    });
    M.put("td_err_read",new String[]{
      "Failed to read TData","Помилка читання TData","Ошибка чтения TData","فشل قراءة TData","خطا در خواندن TData","TData okunamadı","TData konnte nicht gelesen werden","Erreur de lecture TData","Error al leer TData","Errore lettura TData","Erro ao ler TData","Błąd odczytu TData","Gagal membaca TData","TData पढ़ने में त्रुटि","读取 TData 失败","TDataの読み込みに失敗","TData 읽기 실패","TData o'qishda xatolik","TData оқу қатесі","Памылка чытання TData","TData oxunmadı","Lỗi đọc TData","อ่าน TData ไม่สำเร็จ","Fout bij lezen van TData","Chyba čtení TData","Eroare citire TData","שגיאה בקריאת TData"
    });
    M.put("td_pass_title",new String[]{
      "TData password","Пароль TData","Пароль TData","كلمة مرور TData","رمز TData","TData şifresi","TData-Passwort","Mot de passe TData","Contraseña TData","Password TData","Senha TData","Hasło TData","Sandi TData","TData पासवर्ड","TData 密码","TDataパスワード","TData 비밀번호","TData paroli","TData құпиясөзі","Пароль TData","TData şifrəsi","Mật khẩu TData","รหัสผ่าน TData","TData-wachtwoord","Heslo TData","Parolă TData","סיסמת TData"
    });
    M.put("td_pass_hint",new String[]{
      "Enter local passcode","Введіть локальний пароль","Введите локальный пароль","أدخل رمز المرور المحلي","رمز محلی را وارد کنید","Yerel parolayı girin","Lokales Passwort eingeben","Entrez le code local","Introduce la contraseña local","Inserisci password locale","Digite a senha local","Wpisz hasło lokalne","Masukkan sandi lokal","स्थानीय पासकोड दर्ज करें","输入本地密码","ローカルパスコードを入力","로컬 비밀번호 입력","Mahalliy parolni kiriting","Жергілікті құпиясөзді енгізіңіз","Увядзіце лакальны пароль","Yerli şifrəni daxil edin","Nhập mật khẩu cục bộ","ป้อนรหัสผ่านภายในเครื่อง","Voer lokaal wachtwoord in","Zadejte lokální heslo","Introdu parola locală","הזן סיסמה מקומית"
    });
    M.put("td_export",new String[]{
      "Export TData","Експорт TData","Экспорт TData","تصدير TData","خروجی TData","TData Dışa Aktar","TData exportieren","Exporter TData","Exportar TData","Esporta TData","Exportar TData","Eksportuj TData","Ekspor TData","TData निर्यात","导出 TData","TDataをエクスポート","TData 내보내기","TData eksport","TData экспорт","Экспарт TData","TData ixrac","Xuất TData","ส่งออก TData","TData exporteren","Export TData","Exportă TData","ייצוא TData"
    });
    M.put("td_export_warn",new String[]{
      "WARNING: Exported TData uses the exact same session key (authKey) as DrgGram.\n\nDo NOT open the exported account on PC or another device while it is active in DrgGram — otherwise the key will duplicate (AUTH_KEY_DUPLICATED) and Telegram will terminate the session on both devices!\n\nDisable background mode or log out of that account in DrgGram before opening it on PC.",
      "УВАГА: Експортована TData містить той самий ключ сесії (authKey), що і DrgGram.\n\nНЕ заходьте в експортований акаунт на ПК чи іншому пристрої одночасно з DrgGram — інакше ключ задублюється (AUTH_KEY_DUPLICATED) і Telegram скине сесію на обох пристроях!\n\nПеред відкриттям на ПК вимкніть фоновий режим або вийдіть із цього акаунта в DrgGram.",
      "ВНИМАНИЕ: Экспортированная TData содержит тот же ключ сессии (authKey), что и DrgGram.\n\nНЕ открывайте экспортированный аккаунт на ПК или другом устройстве одновременно с DrgGram — иначе ключ продублируется (AUTH_KEY_DUPLICATED) и Telegram сбросит сессию на обоих устройствах!\n\nПеред открытием на ПК отключите фоновый режим или выйдите из этого аккаунта в DrgGram.",
      "تحذير: تستخدم TData المصدّرة نفس مفتاح الجلسة (authKey).\n\nلا تفتح الحساب على جهاز آخر في نفس وقت تشغيله في DrgGram وإلا سيحدث تعارض (AUTH_KEY_DUPLICATED) وتنتهي الجلسة على الجهازين!",
      "هشدار: فایل TData خروجی دقیقاً همان کلید نشست (authKey) را دارد.\n\nحساب را همزمان روی کامپیوتر و DrgGram باز نکنید وگرنه خطای AUTH_KEY_DUPLICATED رخ داده و نشست در هر دو دستگاه بسته می‌شود!",
      "UYARI: Dışa aktarılan TData aynı oturum anahtarını (authKey) kullanır.\n\nAynı anda PC ve DrgGram'da açmayın, aksi halde anahtar çakışır (AUTH_KEY_DUPLICATED) ve oturum iki cihazda da kapanır!",
      "ACHTUNG: Exportierte TData nutzt denselben Sitzungsschlüssel (authKey).\n\nÖffne das Konto NICHT gleichzeitig am PC und in DrgGram, sonst führt AUTH_KEY_DUPLICATED zum sofortigen Abmelden auf beiden Geräten!",
      "ATTENTION : La TData exportée utilise la même clé de session (authKey).\n\nN'ouvrez PAS le compte sur PC en même temps que dans DrgGram, sinon AUTH_KEY_DUPLICATED réinitialisera la session sur les deux appareils !",
      "ATENCIÓN: La TData exportada usa la misma clave de sesión (authKey).\n\nNO abras la cuenta en PC al mismo tiempo que en DrgGram o AUTH_KEY_DUPLICATED cerrará la sesión en ambos dispositivos.",
      "ATTENZIONE: La TData esportata usa la stessa chiave di sessione (authKey).\n\nNON aprire l'account su PC contemporaneamente a DrgGram, altrimenti AUTH_KEY_DUPLICATED terminerà la sessione su entrambi i dispositivi!",
      "AVISO: A TData exportada usa a mesma chave de sessão (authKey).\n\nNÃO abra a conta no PC ao mesmo tempo que no DrgGram, ou AUTH_KEY_DUPLICATED encerrará a sessão nos dois dispositivos!",
      "UWAGA: Wyeksportowana TData używa tego samego klucza sesji (authKey).\n\nNIE otwieraj konta na PC jednocześnie z DrgGram — duplikat klucza (AUTH_KEY_DUPLICATED) wyloguje oba urządzenia!",
      "PERINGATAN: TData yang diekspor memakai kunci sesi (authKey) yang sama.\n\nJANGAN buka di PC bersamaan dengan DrgGram, jika tidak AUTH_KEY_DUPLICATED akan memutus sesi di kedua perangkat!",
      "चेतावनी: निर्यात की गई TData में वही सेशन कुंजी (authKey) है।\n\nइसे PC और DrgGram में एक साथ न खोलें, वरना AUTH_KEY_DUPLICATED के कारण दोनों डिवाइस से सेशन खत्म हो जाएगा!",
      "警告：导出的 TData 与 DrgGram 使用相同的会话密钥 (authKey)。\n\n切勿在电脑和其他设备上与 DrgGram 同时打开同一账号，否则会触发密钥冲突 (AUTH_KEY_DUPLICATED) 导致两端掉线！",
      "警告：エクスポートしたTDataはDrgGramと同じセッションキー(authKey)を使用します。\n\nPCとDrgGramで同時に開かないでください。AUTH_KEY_DUPLICATEDにより両端末でセッションが切断されます！",
      "경고: 내보낸 TData는 DrgGram과 동일한 세션 키(authKey)를 사용합니다.\n\nPC와 DrgGram에서 동시에 열지 마세요. 키 중복(AUTH_KEY_DUPLICATED)으로 양쪽 세션이 종료됩니다!",
      "DIQQAT: Eksport qilingan TData bir xil sessiya kalitini (authKey) ishlatadi.\n\nDrgGram bilan bir vaqtda PC da ochmang — aks holda AUTH_KEY_DUPLICATED sababli sessiya uziladi!",
      "ЕСКЕРТУ: Экспортталған TData дәл сол сессия кілтін (authKey) пайдаланады.\n\nDrgGram-мен бір уақытта ПК-да ашпаңыз — әйтпесе AUTH_KEY_DUPLICATED болып екі құрылғыда да сессия үзіледі!",
      "УВАГА: Экспартаваная TData мае той жа ключ сесіі (authKey).\n\nНЕ адкрывайце акаунт на ПК адначасова з DrgGram — інакш AUTH_KEY_DUPLICATED скіне сесію на абедзвюх прыладах!",
      "DİQQƏT: İxrac edilən TData eyni sessiya açarını (authKey) istifadə edir.\n\nDrgGram ilə eyni vaxtda PC-də açmayın, əks halda AUTH_KEY_DUPLICATED səbəbilə sessiya bağlanacaq!",
      "CẢNH BÁO: TData xuất ra dùng chung khóa phiên (authKey) với DrgGram.\n\nKHÔNG mở trên PC cùng lúc với DrgGram, nếu không sẽ trùng khóa (AUTH_KEY_DUPLICATED) và bị đăng xuất trên cả hai thiết bị!",
      "คำเตือน: TData ที่ส่งออกใช้คีย์เซสชัน (authKey) เดียวกับ DrgGram\n\nห้ามเปิดบน PC พร้อมกับ DrgGram มิฉะนั้นคีย์จะซ้ำ (AUTH_KEY_DUPLICATED) และระบบจะตัดการเชื่อมต่อทั้งสองเครื่อง!",
      "WAARSCHUWING: Geëxporteerde TData gebruikt dezelfde sessiesleutel (authKey).\n\nOpen het account NIET tegelijk op PC en in DrgGram, anders beëindigt AUTH_KEY_DUPLICATED de sessie op beide apparaten!",
      "POZOR: Exportovaná TData používá stejný klíč relace (authKey).\n\nNeotevírejte účet na PC současně s DrgGramem, jinak AUTH_KEY_DUPLICATED ukončí relaci na obou zařízeních!",
      "ATENȚIE: TData exportată folosește aceeași cheie de sesiune (authKey).\n\nNU deschide contul pe PC simultan cu DrgGram, altfel AUTH_KEY_DUPLICATED va închide sesiunea pe ambele dispozitive!",
      "אזהרה: קובץ TData המיוצא משתמש באותו מפתח הפעלה (authKey).\n\nאל תפתח את החשבון במחשב במקביל ל-DrgGram, אחרת תתרחש התנגשות (AUTH_KEY_DUPLICATED) וההפעלה תנותק בשני המכשירים!"
    });
    M.put("td_export_all",new String[]{
      "Export all","Експортувати всі","Экспортировать все","تصدير الكل","خروجی همه","Tümünü aktar","Alle exportieren","Tout exporter","Exportar todo","Esporta tutti","Exportar todos","Eksportuj wszystkie","Ekspor semua","सभी निर्यात करें","导出全部","すべてエクスポート","모두 내보내기","Hammasini eksport","Барлығын экспорттау","Экспартаваць усе","Hamısını ixrac et","Xuất tất cả","ส่งออกทั้งหมด","Alles exporteren","Exportovat vše","Exportă toate","ייצא הכל"
    });
    M.put("td_export_one",new String[]{
      "One account","Один акаунт","Один аккаунт","حساب واحد","یک حساب","Tek hesap","Ein Konto","Un compte","Una cuenta","Un account","Uma conta","Jedno konto","Satu akun","एक खाता","单个账号","1アカウント","계정 1개","Bitta akkaunt","Бір аккаунт","Адзін акаунт","Bir hesab","Một tài khoản","หนึ่งบัญชี","Één account","Jeden účet","Un cont","חשבון אחד"
    });
    M.put("td_exporting",new String[]{
      "Exporting TData:","Експорт TData:","Экспорт TData:","تصدير TData:","خروجی TData:","TData aktarılıyor:","TData-Export:","Export TData :","Exportando TData:","Esportazione TData:","Exportando TData:","Eksport TData:","Mengekspor TData:","TData निर्यात:","正在导出 TData:","TDataエクスポート:","TData 내보내기:","TData eksport:","TData экспорт:","Экспарт TData:","TData ixrac:","Đang xuất TData:","กำลังส่งออก TData:","TData exporteren:","Export TData:","Export TData:","מייצא TData:"
    });
    M.put("td_export_ok",new String[]{
      "Saved to Downloads:","Збережено в Завантаження:","Сохранено в Загрузки:","تم الحفظ في التنزيلات:","در دانلودها ذخیره شد:","İndirilenlere kaydedildi:","In Downloads gespeichert:","Enregistré dans Téléchargements :","Guardado en Descargas:","Salvato in Download:","Salvo em Downloads:","Zapisano w Pobranych:","Disimpan di Unduhan:","डाउनलोड में सहेजा गया:","已保存到下载文件夹：","ダウンロードに保存しました:","다운로드에 저장됨:","Yuklanmalarga saqlandi:","Жүктеулерге сақталды:","Захавана ў Спампоўкі:","Yükləmələrə saxlandı:","Đã lưu vào Tải xuống:","บันทึกในดาวน์โหลดแล้ว:","Opgeslagen in Downloads:","Uloženo do Stažené:","Salvat în Descărcări:","נשמר בהורדות:"
    });
    M.put("td_no_accs",new String[]{
      "No active accounts","Немає активних акаунтів","Нет активных аккаунтов","لا توجد حسابات نشطة","هیچ حساب فعالی وجود ندارد","Aktif hesap yok","Keine aktiven Konten","Aucun compte actif","No hay cuentas activas","Nessun account attivo","Nenhuma conta ativa","Brak aktywnych kont","Tidak ada akun aktif","कोई सक्रिय खाता नहीं","没有活跃账号","有効なアカウントがありません","활성 계정이 없습니다","Faol akkauntlar yo'q","Белсенді аккаунттар жоқ","Няма актыўных акаунтаў","Aktiv hesab yoxdur","Không có tài khoản nào","ไม่มีบัญชีที่ใช้งานอยู่","Geen actieve accounts","Žádné aktivní účty","Nu există conturi active","אין חשבונות פעילים"
    });
    M.put("pl_self_destruct",new String[]{
      "Account Self-Destruct","Самознищення акаунту","Самоуничтожение аккаунта","التدمير الذاتي للحساب","حذف خودکار حساب","Hesap İmhası","Konto-Selbstzerstörung","Autodestruction du compte","Autodestrucción de cuenta","Autodistruzione account","Autodestruição da conta","Samozniszczenie konta","Penghancuran Akun","खाता स्वतः नष्ट","账号自毁","アカウント自動削除","계정 자폭","Akkauntni o'z-o'zidan o'chirish","Аккаунтты өздігінен жою","Самазнішчэнне акаунта","Hesabın özünü məhv etməsi","Tự hủy tài khoản","ทำลายบัญชีอัตโนมัติ","Account zelfvernietiging","Samozničení účtu","Autodistrugere cont","השמדה עצמית לחשבון"
    });
    M.put("sd_off",new String[]{
      "Off (Cancel timer)","Вимкнено (Скасувати)","Выключено (Отменить)","إيقاف (إلغاء المؤقت)","خاموش (لغو تایمر)","Kapalı (İptal et)","Aus (Timer abbrechen)","Désactivé (Annuler)","Desactivado (Cancelar)","Disattivato (Annulla)","Desativado (Cancelar)","Wyłączony (Anuluj)","Mati (Batalkan)","बंद (रद्द करें)","关闭（取消计时）","オフ（キャンセル）","끄기 (취소)","O'chirilgan (Bekor qilish)","Өшірулі (Бас тарту)","Выключана (Адмяніць)","Sönülü (Ləğv et)","Tắt (Hủy hẹn giờ)","ปิด (ยกเลิกเวลา)","Uit (Annuleren)","Vypnuto (Zrušit)","Oprit (Anulează)","כבוי (בטל טיימר)"
    });
    M.put("sd_5m",new String[]{
      "5 minutes","5 хвилин","5 минут","5 دقائق","۵ دقیقه","5 dakika","5 Minuten","5 minutes","5 minutos","5 minuti","5 minutos","5 minut","5 menit","5 मिनट","5 分钟","5分","5분","5 daqiqa","5 минут","5 хвілін","5 dəqiqə","5 phút","5 นาที","5 minuten","5 minut","5 minute","5 דקות"
    });
    M.put("sd_1h",new String[]{
      "1 hour","1 година","1 час","ساعة واحدة","۱ ساعت","1 saat","1 Stunde","1 heure","1 hora","1 ora","1 hora","1 godzina","1 jam","1 घंटा","1 小时","1時間","1시간","1 soat","1 сағат","1 гадзіна","1 saat","1 giờ","1 ชั่วโมง","1 uur","1 hodina","1 oră","שעה אחת"
    });
    M.put("sd_6h",new String[]{
      "6 hours","6 годин","6 часов","6 ساعات","۶ ساعت","6 saat","6 Stunden","6 heures","6 horas","6 ore","6 horas","6 godzin","6 jam","6 घंटे","6 小时","6時間","6시간","6 soat","6 сағат","6 гадзін","6 saat","6 giờ","6 ชั่วโมง","6 uur","6 hodin","6 ore","6 שעות"
    });
    M.put("sd_1d",new String[]{
      "1 day","1 день","1 день","يوم واحد","۱ روز","1 gün","1 Tag","1 jour","1 día","1 giorno","1 dia","1 dzień","1 hari","1 दिन","1 天","1日","1일","1 kun","1 күн","1 дзень","1 gün","1 ngày","1 วัน","1 dag","1 den","1 zi","יום אחד"
    });
    M.put("sd_3d",new String[]{
      "3 days","3 дні","3 дня","3 أيام","۳ روز","3 gün","3 Tage","3 jours","3 días","3 giorni","3 dias","3 dni","3 hari","3 दिन","3 天","3日","3일","3 kun","3 күн","3 дні","3 gün","3 ngày","3 วัน","3 dagen","3 dny","3 zile","3 ימים"
    });
    M.put("sd_2w",new String[]{
      "2 weeks","2 тижні","2 недели","أسبوعان","۲ هفته","2 hafta","2 Wochen","2 semaines","2 semanas","2 settimane","2 semanas","2 tygodnie","2 minggu","2 सप्ताह","2 周","2週間","2주","2 hafta","2 апта","2 тыдні","2 həftə","2 tuần","2 สัปดาห์","2 weken","2 týdny","2 săptămâni","שבועיים"
    });
    M.put("sd_1mo",new String[]{
      "1 month","1 місяць","1 месяц","شهر واحد","۱ ماه","1 ay","1 Monat","1 mois","1 mes","1 mese","1 mês","1 miesiąc","1 bulan","1 महीना","1 个月","1か月","1개월","1 oy","1 ай","1 месяц","1 ay","1 tháng","1 เดือน","1 maand","1 měsíc","1 lună","חודש אחד"
    });
    M.put("sd_confirm_title",new String[]{
      "Confirm Self-Destruct","Підтвердіть самознищення","Подтвердите самоуничтожение","تأكيد التدمير الذاتي","تأیید حذف خودکار","İmhayı Onayla","Selbstzerstörung bestätigen","Confirmer l'autodestruction","Confirmar autodestrucción","Conferma autodistruzione","Confirmar autodestruição","Potwierdź samozniszczenie","Konfirmasi Penghancuran","स्वतः नष्ट की पुष्टि करें","确认账号自毁","アカウント削除の確認","계정 자폭 확인","O'chirishni tasdiqlang","Өздігінен жоюды растау","Пацвердзіце самазнішчэнне","Özünü məhv etməni təsdiqlə","Xác nhận tự hủy","ยืนยันการทำลายบัญชี","Bevestig zelfvernietiging","Potvrdit samozničení","Confirmă autodistrugerea","אשר השמדה עצמית"
    });
    M.put("sd_confirm_msg",new String[]{
      "Your Telegram account and all data will be permanently deleted in {time}. You can cancel the timer before it expires.","Ваш акаунт Telegram і всі дані будуть повністю видалені назавжди через {time}. До завершення таймера це можна скасувати.","Ваш аккаунт Telegram и все данные будут полностью удалены навсегда через {time}. До истечения таймера это можно отменить.","سيتم حذف حسابك على تيليجرام وجميع بياناتك نهائيًا خلال {time}. يمكنك إلغاء المؤقت قبل انتهائه.","حساب تلگرام و تمام داده‌های شما پس از {time} برای همیشه حذف خواهند شد. قبل از پایان زمان می‌توانید آن را لغو کنید.","Telegram hesabınız ve tüm verileriniz {time} içinde kalıcı olarak silinecek. Süre dolmadan iptal edebilirsiniz.","Dein Telegram-Konto und alle Daten werden in {time} dauerhaft gelöscht. Du kannst den Timer vorher abbrechen.","Votre compte Telegram et toutes vos données seront supprimés définitivement dans {time}. Vous pouvez annuler avant la fin.","Tu cuenta de Telegram y todos tus datos se eliminarán permanentemente en {time}. Puedes cancelar antes de que termine.","Il tuo account Telegram e tutti i dati saranno eliminati definitivamente tra {time}. Puoi annullare prima della scadenza.","Sua conta do Telegram e todos os dados serão excluídos permanentemente em {time}. Você pode cancelar antes do fim.","Twoje konto Telegram i wszystkie dane zostaną trwale usunięte za {time}. Możesz anulować przed upływem czasu.","Akun Telegram Anda dan semua data akan dihapus permanen dalam {time}. Anda dapat membatalkannya sebelum habis.","आपका टेलीग्राम खाता और सभी डेटा {time} में स्थायी रूप से हटा दिए जाएंगे। समय समाप्त होने से पहले आप इसे रद्द कर सकते हैं।","您的 Telegram 账号及所有数据将在 {time} 后永久删除。您可以在倒计时结束前取消。","Telegramアカウントとすべてのデータは {time} 後に完全に削除されます。タイマー終了前であればキャンセル可能です。","Telegram 계정과 모든 데이터가 {time} 후 영구 삭제됩니다. 만료 전에 취소할 수 있습니다.","Telegram akkauntingiz va barcha ma'lumotlar {time} dan keyin butunlay o'chiriladi. Tugashidan oldin bekor qilishingiz mumkin.","Telegram аккаунтыңыз және барлық деректер {time} ішінде біржола жойылады. Уақыт бітпей тұрып бас тарта аласыз.","Ваш акаунт Telegram і ўсе дадзеныя будуць назаўжды выдалены праз {time}. Да заканчэння таймера можна адмяніць.","Telegram hesabınız və bütün məlumatlar {time} sonra həmişəlik silinəcək. Vaxt bitməmiş ləğv edə bilərsiniz.","Tài khoản Telegram và toàn bộ dữ liệu sẽ bị xóa vĩnh viễn sau {time}. Bạn có thể hủy trước khi hết giờ.","บัญชี Telegram และข้อมูลทั้งหมดจะถูกลบถาวรภายใน {time} คุณสามารถยกเลิกได้ก่อนหมดเวลา","Je Telegram-account en alle gegevens worden over {time} permanent verwijderd. Je kunt de timer voor die tijd annuleren.","Váš účet Telegram a všechna data budou trvale smazána za {time}. Časovač můžete před vypršením zrušit.","Contul tău Telegram și toate datele vor fi șterse definitiv în {time}. Poți anula înainte de expirare.","חשבון הטלגרם וכל הנתונים שלך יימחקו לצמיתות בעוד {time}. תוכל לבטל לפני שהזמן ייגמר."
    });
    M.put("sd_arm_btn",new String[]{
      "Start Timer","Запустити таймер","Запустить таймер","بدء المؤقت","شروع تایمر","Zamanlayıcıyı Başlat","Timer starten","Démarrer le minuteur","Iniciar temporizador","Avvia timer","Iniciar temporizador","Uruchom stoper","Mulai Timer","टाइमर शुरू करें","启动倒计时","タイマー開始","타이머 시작","Taymerni boshlash","Таймерді қосу","Запусціць таймер","Taymeri başlat","Bắt đầu hẹn giờ","เริ่มนับเวลา","Timer starten","Spustit časovač","Pornește cronometrul","הפעל טיימר"
    });
    M.put("sd_armed_toast",new String[]{
      "Self-destruct timer started","Таймер самознищення запущено","Таймер самоуничтожения запущен","تم بدء مؤقت التدمير الذاتي","تایمر حذف خودکار فعال شد","İmha zamanlayıcısı başlatıldı","Selbstzerstörungs-Timer gestartet","Minuteur d'autodestruction lancé","Temporizador de autodestrucción iniciado","Timer di autodistruzione avviato","Temporizador de autodestruição iniciado","Uruchomiono samozniszczenie","Timer penghancuran dimulai","स्वतः नष्ट टाइमर शुरू हुआ","账号自毁倒计时已启动","自動削除タイマーを開始しました","계정 자폭 타이머 시작됨","O'chirish taymeri ishga tushdi","Өздігінен жою таймері қосылды","Таймер самазнішчэння запушчаны","Özünü məhv etmə taymeri başladı","Đã bật hẹn giờ tự hủy","เริ่มนับถอยหลังทำลายบัญชีแล้ว","Zelfvernietigingstimer gestart","Časovač samozničení spuštěn","Cronometrul de autodistrugere a pornit","טיימר השמדה עצמית הופעל"
    });
    M.put("sd_cancelled_toast",new String[]{
      "Self-destruct cancelled","Самознищення скасовано","Самоуничтожение отменено","تم إلغاء التدمير الذاتي","حذف خودکار لغو شد","İmha iptal edildi","Selbstzerstörung abgebrochen","Autodestruction annulée","Autodestrucción cancelada","Autodistruzione annullata","Autodestruição cancelada","Samozniszczenie anulowane","Penghancuran dibatalkan","स्वतः नष्ट रद्द किया गया","账号自毁已取消","自動削除をキャンセルしました","계정 자폭 취소됨","O'chirish bekor qilindi","Өздігінен жою тоқтатылды","Самазнішчэнне адменена","Özünü məhv etmə ləğv edildi","Đã hủy tự hủy","ยกเลิกการทำลายบัญชีแล้ว","Zelfvernietiging geannuleerd","Samozničení zrušeno","Autodistrugerea a fost anulată","ההשמדה העצמית בוטלה"
    });
    M.put("sd_2fa_title",new String[]{
      "Enter 2FA Cloud Password","Введіть хмарний 2FA пароль","Введите облачный 2FA пароль","أدخل كلمة مرور التحقق بخطوتين","رمز تایید دو مرحله‌ای را وارد کنید","2FA Bulut Şifresini Girin","2FA-Cloud-Passwort eingeben","Entrez le mot de passe 2FA","Ingresa la contraseña 2FA","Inserisci password 2FA","Digite a senha 2FA","Podaj hasło 2FA","Masukkan Kata Sandi 2FA","2FA पासवर्ड दर्ज करें","输入两步验证云密码","2段階認証パスワードを入力","2단계 인증 비밀번호 입력","2FA bulutli parolni kiriting","2FA бұлтты құпиясөзін енгізіңіз","Увядзіце хмарны 2FA пароль","2FA bulud şifrəsini daxil edin","Nhập mật khẩu đám mây 2FA","ป้อนรหัสผ่านคลาวด์ 2FA","Voer 2FA-wachtwoord in","Zadejte 2FA heslo","Introdu parola 2FA","הזן סיסמת ענן 2FA"
    });
    M.put("sd_2fa_hint",new String[]{
      "Hint","Підказка","Подсказка","تلميح","راهنما","İpucu","Hinweis","Indice","Pista","Suggerimento","Dica","Podpowiedź","Petunjuk","संकेत","提示","ヒント","힌트","Maslahat","Кеңес","Падказка","İpucu","Gợi ý","คำใบ้","Hint","Nápověda","Indiciu","רמז"
    });
    M.put("sd_2fa_wrong",new String[]{
      "Wrong 2FA password","Невірний 2FA пароль","Неверный 2FA пароль","كلمة مرور 2FA خاطئة","رمز ۲FA اشتباه است","Yanlış 2FA şifresi","Falsches 2FA-Passwort","Mot de passe 2FA incorrect","Contraseña 2FA incorrecta","Password 2FA errata","Senha 2FA incorreta","Nieprawidłowe hasło 2FA","Kata sandi 2FA salah","गलत 2FA पासवर्ड","两步验证密码错误","2段階認証パスワードが違います","잘못된 2단계 비밀번호","Noto'g'ri 2FA parol","Қате 2FA құпиясөзі","Няправільны 2FA пароль","Yanlış 2FA şifrəsi","Sai mật khẩu 2FA","รหัสผ่าน 2FA ไม่ถูกต้อง","Onjuist 2FA-wachtwoord","Nesprávné 2FA heslo","Parolă 2FA greșită","סיסמת 2FA שגויה"
    });
    M.put("sd_deleted_toast",new String[]{
      "Account deleted","Акаунт видалено","Аккаунт удалён","تم حذف الحساب","حساب حذف شد","Hesap silindi","Konto gelöscht","Compte supprimé","Cuenta eliminada","Account eliminato","Conta excluída","Konto usunięte","Akun dihapus","खाता हटा दिया गया","账号已删除","アカウントを削除しました","계정이 삭제되었습니다","Akkaunt o'chirildi","Аккаунт жойылды","Акаунт выдалены","Hesab silindi","Tài khoản đã bị xóa","ลบบัญชีแล้ว","Account verwijderd","Účet smazán","Cont șters","החשבון נמחק"
    });
    M.put("sd_remaining",new String[]{
      "Remaining:","Залишилось:","Осталось:","المتبقي:","باقی‌مانده:","Kalan:","Verbleibend:","Restant :","Restante:","Rimanente:","Restante:","Pozostało:","Tersisa:","शेष:","剩余：","残り:","남은 시간:","Qoldi:","Қалды:","Засталося:","Qaldı:","Còn lại:","เหลือเวลา:","Resterend:","Zbývá:","Rămas:","נותר:"
    });
    M.put("lock_set",new String[]{
      "Set Password","Встановити пароль","Установить пароль","تعيين كلمة مرور","تنظیم رمز عبور","Şifre Belirle","Passwort festlegen","Définir un mot de passe","Establecer contraseña","Imposta password","Definir senha","Ustaw hasło","Atur Kata Sandi","पासवर्ड सेट करें","设置密码","パスワードを設定","비밀번호 설정","Parol o'rnatish","Құпиясөз орнату","Устанавіць пароль","Şifrə təyin et","Đặt mật khẩu","ตั้งรหัสผ่าน","Wachtwoord instellen","Nastavit heslo","Setează parolă","הגדר סיסמה"
    });
    M.put("lock_manage",new String[]{
      "Chat Password","Пароль чату","Пароль чата","كلمة مرور الدردشة","رمز چت","Sohbet Şifresi","Chat-Passwort","Mot de passe du chat","Contraseña del chat","Password chat","Senha do chat","Hasło czatu","Kata Sandi Obrolan","चैट पासवर्ड","聊天密码","チャットパスワード","채팅 비밀번호","Chat paroli","Чат құпиясөзі","Пароль чата","Söhbət şifrəsi","Mật khẩu đoạn chat","รหัสผ่านแชท","Chatwachtwoord","Heslo chatu","Parolă chat","סיסמת צ'אט"
    });
    M.put("lock_enter",new String[]{
      "Enter Password","Введіть пароль","Введите пароль","أدخل كلمة المرور","رمز را وارد کنید","Şifreyi girin","Passwort eingeben","Entrez le mot de passe","Ingresa la contraseña","Inserisci password","Digite a senha","Wpisz hasło","Masukkan kata sandi","पासवर्ड दर्ज करें","输入密码","パスワードを入力","비밀번호 입력","Parolni kiriting","Құпиясөзді енгізіңіз","Увядзіце пароль","Şifrəni daxil edin","Nhập mật khẩu","ป้อนรหัสผ่าน","Voer wachtwoord in","Zadejte heslo","Introdu parola","הזן סיסמה"
    });
    M.put("lock_confirm",new String[]{
      "Confirm Password","Підтвердіть пароль","Подтвердите пароль","تأكيد كلمة المرور","تأیید رمز عبور","Şifreyi onaylayın","Passwort bestätigen","Confirmer le mot de passe","Confirmar contraseña","Conferma password","Confirmar senha","Potwierdź hasło","Konfirmasi kata sandi","पासवर्ड की पुष्टि करें","确认密码","パスワードを確認","비밀번호 확인","Parolni tasdiqlang","Құпиясөзді растаңыз","Пацвердзіце пароль","Şifrəni təsdiqləyin","Xác nhận mật khẩu","ยืนยันรหัสผ่าน","Bevestig wachtwoord","Potvrďte heslo","Confirmă parola","אמת סיסמה"
    });
    M.put("lock_change",new String[]{
      "Change Password","Змінити пароль","Изменить пароль","تغيير كلمة المرور","تغییر رمز عبور","Şifreyi Değiştir","Passwort ändern","Changer le mot de passe","Cambiar contraseña","Cambia password","Alterar senha","Zmień hasło","Ubah Kata Sandi","पासवर्ड बदलें","修改密码","パスワードを変更","비밀번호 변경","Parolni o'zgartirish","Құпиясөзді өзгерту","Змяніць пароль","Şifrəni dəyişdir","Đổi mật khẩu","เปลี่ยนรหัสผ่าน","Wachtwoord wijzigen","Změnit heslo","Schimbă parola","שנה סיסמה"
    });
    M.put("lock_remove",new String[]{
      "Remove Password","Видалити пароль","Удалить пароль","إزالة كلمة المرور","حذف رمز عبور","Şifreyi Kaldır","Passwort entfernen","Supprimer le mot de passe","Eliminar contraseña","Rimuovi password","Remover senha","Usuń hasło","Hapus Kata Sandi","पासवर्ड हटाएं","删除密码","パスワードを削除","비밀번호 삭제","Parolni o'chirish","Құпиясөзді жою","Выдаліць пароль","Şifrəni sil","Xóa mật khẩu","ลบรหัสผ่าน","Wachtwoord verwijderen","Odstranit heslo","Șterge parola","הסר סיסמה"
    });
    M.put("lock_unlock_btn",new String[]{
      "Unlock","Відкрити","Открыть","فتح","باز کردن","Kilidi Aç","Entsperren","Déverrouiller","Desbloquear","Sblocca","Desbloquear","Odblokuj","Buka","अनलॉक करें","解锁","ロック解除","잠금 해제","Ochish","Ашу","Адкрыць","Aç","Mở khóa","ปลดล็อก","Ontgrendelen","Odemknout","Deblochează","פתח נעילה"
    });
    M.put("lock_wrong",new String[]{
      "Wrong password","Невірний пароль","Неверный пароль","كلمة مرور خاطئة","رمز اشتباه است","Yanlış şifre","Falsches Passwort","Mot de passe incorrect","Contraseña incorrecta","Password errata","Senha incorreta","Nieprawidłowe hasło","Kata sandi salah","गलत पासवर्ड","密码错误","パスワードが違います","잘못된 비밀번호","Noto'g'ri parol","Қате құпиясөз","Няправільны пароль","Yanlış şifrə","Sai mật khẩu","รหัสผ่านไม่ถูกต้อง","Onjuist wachtwoord","Nesprávné heslo","Parolă greșită","סיסמה שגויה"
    });
    M.put("lock_mismatch",new String[]{
      "Passwords do not match","Паролі не співпадають","Пароли не совпадают","كلمات المرور غير متطابقة","رمزها مطابقت ندارند","Şifreler eşleşmiyor","Passwörter stimmen nicht überein","Les mots de passe ne correspondent pas","Las contraseñas no coinciden","Le password non corrispondono","As senhas não coincidem","Hasła nie są identyczne","Kata sandi tidak cocok","पासवर्ड मेल नहीं खाते","两次密码不一致","パスワードが一致しません","비밀번호가 일치하지 않습니다","Parollar mos kelmadi","Құпиясөздер сәйкес келмейді","Паролі не супадаюць","Şifrələr uyğun gəlmir","Mật khẩu không khớp","รหัสผ่านไม่ตรงกัน","Wachtwoorden komen niet overeen","Hesla se neshodují","Parolele nu se potrivesc","הסיסמאות אינן תואמות"
    });
    M.put("lock_empty",new String[]{
      "Password cannot be empty","Пароль не може бути порожнім","Пароль не может быть пустым","لا يمكن أن تكون كلمة المرور فارغة","رمز نمی‌تواند خالی باشد","Şifre boş olamaz","Passwort darf nicht leer sein","Le mot de passe ne peut pas être vide","La contraseña no puede estar vacía","La password non può essere vuota","A senha não pode estar vazia","Hasło nie może być puste","Kata sandi tidak boleh kosong","पासवर्ड खाली नहीं हो सकता","密码不能为空","パスワードを入力してください","비밀번호를 입력하세요","Parol bo'sh bo'lishi mumkin emas","Құпиясөз бос болмауы тиіс","Пароль не можа быць пустым","Şifrə boş ola bilməz","Mật khẩu không được để trống","รหัสผ่านต้องไม่ว่างเปล่า","Wachtwoord mag niet leeg zijn","Heslo nemůže být prázdné","Parola nu poate fi goală","הסיסמה לא יכולה להיות ריקה"
    });
    M.put("lock_saved",new String[]{
      "Chat password set","Пароль на чат встановлено","Пароль на чат установлен","تم تعيين كلمة مرور الدردشة","رمز چت تنظیم شد","Sohbet şifresi ayarlandı","Chat-Passwort festgelegt","Mot de passe du chat défini","Contraseña del chat establecida","Password chat impostata","Senha do chat definida","Hasło czatu ustawione","Kata sandi obrolan diatur","चैट पासवर्ड सेट हो गया","聊天密码已设置","チャットパスワードを設定しました","채팅 비밀번호 설정됨","Chat paroli o'rnatildi","Чат құпиясөзі орнатылды","Пароль на чат устаноўлены","Söhbət şifrəsi təyin edildi","Đã đặt mật khẩu đoạn chat","ตั้งรหัสผ่านแชทแล้ว","Chatwachtwoord ingesteld","Heslo chatu nastaveno","Parola chatului a fost setată","סיסמת הצ'אט הוגדרה"
    });
    M.put("lock_removed",new String[]{
      "Chat password removed","Пароль з чату видалено","Пароль с чата удалён","تمت إزالة كلمة مرور الدردشة","رمز چت حذف شد","Sohbet şifresi kaldırıldı","Chat-Passwort entfernt","Mot de passe du chat supprimé","Contraseña del chat eliminada","Password chat rimossa","Senha do chat removida","Hasło czatu usunięte","Kata sandi obrolan dihapus","चैट पासवर्ड हटाया गया","聊天密码已删除","チャットパスワードを削除しました","채팅 비밀번호 삭제됨","Chat paroli o'chirildi","Чат құпиясөзі жойылды","Пароль з чата выдалены","Söhbət şifrəsi silindi","Đã xóa mật khẩu đoạn chat","ลบรหัสผ่านแชทแล้ว","Chatwachtwoord verwijderd","Heslo chatu odstraněno","Parola chatului a fost ștearsă","סיסמת הצ'אט הוסרה"
    });
    M.put("pl_ai",new String[]{
      "DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai","DrgGram Ai"
    });
    M.put("ai_downloading",new String[]{
      "Downloading AI model","Завантаження ШІ-моделі","Загрузка ИИ-модели","جارٍ تنزيل نموذج الذكاء","در حال دانلود مدل هوش مصنوعی","YZ modeli indiriliyor","KI-Modell wird geladen","Téléchargement du modèle IA","Descargando modelo IA","Download modello IA","Baixando modelo IA","Pobieranie modelu AI","Mengunduh model AI","AI मॉडल डाउनलोड हो रहा है","正在下载 AI 模型","AIモデルをダウンロード中","AI 모델 다운로드 중","AI modeli yuklanmoqda","ЖИ моделі жүктелуде","Спампоўка ШІ-мадэлі","AI modeli yüklənir","Đang tải mô hình AI","กำลังดาวน์โหลดโมเดล AI","AI-model downloaden","Stahování AI modelu","Se descarcă modelul AI","מוריד מודל AI"
    });
    M.put("ai_dl_done",new String[]{
      "DrgGram Ai model ready","Модель DrgGram Ai готова","Модель DrgGram Ai готова","نموذج DrgGram Ai جاهز","مدل DrgGram Ai آماده است","DrgGram Ai modeli hazır","DrgGram Ai-Modell bereit","Modèle DrgGram Ai prêt","Modelo DrgGram Ai listo","Modello DrgGram Ai pronto","Modelo DrgGram Ai pronto","Model DrgGram Ai gotowy","Model DrgGram Ai siap","DrgGram Ai मॉडल तैयार","DrgGram Ai 模型已就绪","DrgGram Ai モデル準備完了","DrgGram Ai 모델 준비됨","DrgGram Ai modeli tayyor","DrgGram Ai моделі дайын","Мадэль DrgGram Ai гатовая","DrgGram Ai modeli hazırdır","Mô hình DrgGram Ai sẵn sàng","โมเดล DrgGram Ai พร้อมแล้ว","DrgGram Ai-model gereed","Model DrgGram Ai připraven","Modelul DrgGram Ai este gata","מודל DrgGram Ai מוכן"
    });
    M.put("ai_dl_err",new String[]{
      "AI Error","Помилка ШІ","Ошибка ИИ","خطأ في الذكاء","خطای هوش مصنوعی","YZ Hatası","KI-Fehler","Erreur IA","Error de IA","Errore IA","Erro de IA","Błąd AI","Kesalahan AI","AI त्रुटि","AI 错误","AIエラー","AI 오류","AI xatosi","ЖИ қатесі","Памылка ШІ","AI xətası","Lỗi AI","ข้อผิดพลาด AI","AI-fout","Chyba AI","Eroare AI","שגיאת AI"
    });
    M.put("ai_listening",new String[]{
      "Listening...","Слухаю...","Слушаю...","جارٍ الاستماع...","در حال گوش دادن...","Dinleniyor...","Höre zu...","Écoute...","Escuchando...","In ascolto...","Ouvindo...","Słucham...","Mendengarkan...","सुन रहा हूँ...","正在聆听...","聞いています...","듣는 중...","Tinglanmoqda...","Тыңдап тұрмын...","Слухаю...","Dinlənir...","Đang nghe...","กำลังฟัง...","Luisteren...","Poslouchám...","Ascult...","מקשיב..."
    });
    M.put("ai_voice_hint",new String[]{
      "Say what to do in Telegram","Скажи, що зробити в Telegram","Скажи, что сделать в Telegram","قل ما تريد فعله في تيليجرام","بگو چه کاری در تلگرام انجام شود","Telegram'da ne yapılacağını söyle","Sag, was in Telegram zu tun ist","Dis quoi faire dans Telegram","Di qué hacer en Telegram","Di cosa fare su Telegram","Diga o que fazer no Telegram","Powiedz, co zrobić w Telegramie","Katakan apa yang harus dilakukan","बताएं Telegram में क्या करना है","说出要在 Telegram 执行的操作","Telegramでやりたいことを話してください","Telegram에서 할 일을 말하세요","Telegramda nima qilishni ayting","Telegram-да не істеу керектігін айтыңыз","Скажы, што зрабіць у Telegram","Telegram-da nə etməli olduğunu de","Nói việc cần làm trên Telegram","พูดสิ่งที่ต้องการทำใน Telegram","Zeg wat er in Telegram moet gebeuren","Řekni, co udělat v Telegramu","Spune ce să fac în Telegram","אמור מה לעשות בטלגרם"
    });
    M.put("ai_thinking",new String[]{
      "Thinking...","Думаю...","Думаю...","جارٍ التفكير...","در حال تفکر...","Düşünüyor...","Denke nach...","Réflexion...","Pensando...","Sto pensando...","Pensando...","Myślę...","Berpikir...","सोच रहा हूँ...","思考中...","考えています...","생각 중...","O'ylamoqda...","Ойлануда...","Думаю...","Düşünür...","Đang nghĩ...","กำลังคิด...","Aan het denken...","Přemýšlím...","Mă gândesc...","חושב..."
    });
    M.put("ai_done",new String[]{
      "Done","Готово","Готово","تم","انجام شد","Tamamlandı","Fertig","Terminé","Hecho","Fatto","Concluído","Gotowe","Selesai","हो गया","完成","完了","완료","Bajarildi","Дайын","Гатова","Hazırdır","Xong","เสร็จแล้ว","Klaar","Hotovo","Gata","בוצע"
    });
    M.put("ai_busy",new String[]{
      "Working on previous task...","Виконую попередню дію...","Выполняю предыдущее действие...","جارٍ تنفيذ المهمة السابقة...","در حال انجام کار قبلی...","Önceki işlem sürüyor...","Vorherige Aktion läuft...","Action précédente en cours...","Ejecutando acción anterior...","Azione precedente in corso...","Executando ação anterior...","Wykonywanie poprzedniej akcji...","Menjalankan tugas sebelumnya...","पिछला कार्य जारी है...","正在执行上一个操作...","前のタスクを実行中...","이전 작업 수행 중...","Oldingi amal bajarilmoqda...","Алдыңғы әрекет орындалуда...","Выконваю папярэдняе дзеянне...","Əvvəlki əməliyyat icra edilir...","Đang thực hiện lệnh trước...","กำลังทำงานก่อนหน้า...","Vorige actie wordt uitgevoerd...","Provádím předchozí akci...","Execut acțiunea anterioară...","מבצע פעולה קודמת..."
    });
    M.put("ai_loading_model",new String[]{
      "Loading AI into memory...","Запускаю модель...","Запускаю модель...","جارٍ تحميل النموذج...","در حال بارگذاری مدل...","Model yükleniyor...","Modell wird geladen...","Chargement du modèle...","Cargando modelo...","Caricamento modello...","Carregando modelo...","Ładowanie modelu...","Memuat model...","मॉडल लोड हो रहा है...","正在加载模型...","モデルを読み込み中...","모델 불러오는 중...","Model yuklanmoqda...","Модель іске қосылуда...","Запускаю мадэль...","Model yüklənir...","Đang nạp mô hình...","กำลังโหลดโมเดล...","Model laden...","Načítám model...","Se încarcă modelul...","טוען מודל..."
    });
    M.put("ai_need_dl",new String[]{
      "Download model first","Спочатку завантажте модель","Сначала загрузите модель","قم بتنزيل النموذج أولاً","ابتدا مدل را دانلود کنید","Önce modeli indirin","Modell zuerst laden","Téléchargez d'abord le modèle","Descarga el modelo primero","Scarica prima il modello","Baixe o modelo primeiro","Najpierw pobierz model","Unduh model terlebih dahulu","पहले मॉडल डाउनलोड करें","请先下载模型","先にモデルをダウンロード","먼저 모델을 다운로드하세요","Avval modelni yuklang","Алдымен модельді жүктеңіз","Спачатку спампуйце мадэль","Əvvəl modeli yükləyin","Hãy tải mô hình trước","ดาวน์โหลดโมเดลก่อน","Download eerst het model","Nejprve stáhněte model","Descarcă mai întâi modelul","הורד את המודל תחילה"
    });
    M.put("ai_need_mic",new String[]{
      "Allow microphone permission","Надайте доступ до мікрофона","Разрешите доступ к микрофону","اسمح بإذن الميكروفون","اجازه میکروفون را بدهید","Mikrofon izni verin","Mikrofonberechtigung erteilen","Autorisez le microphone","Permite el micrófono","Consenti il microfono","Permita o microfone","Zezwól na mikrofon","Izinkan mikrofon","माइक्रोफ़ोन अनुमति दें","请允许麦克风权限","マイクの権限を許可してください","마이크 권한을 허용하세요","Mikrofon ruxsatini bering","Микрофонға рұқсат беріңіз","Дайце доступ да мікрафона","Mikrofon icazəsi verin","Cho phép micro","อนุญาตใช้ไมโครโฟน","Geef microfoontoegang","Povolte mikrofon","Permite microfonul","אשר גישה למיקרופון"
    });
    M.put("ai_no_stt",new String[]{
      "Voice recognition unavailable","Голосове розпізнавання недоступне","Голосовой ввод недоступен","التعرف الصوتي غير متاح","تشخیص صدا در دسترس نیست","Ses tanıma kullanılamıyor","Spracherkennung nicht verfügbar","Reconnaissance vocale indisponible","Reconocimiento de voz no disponible","Riconoscimento vocale non disponibile","Reconhecimento de voz indisponível","Rozpoznawanie mowy niedostępne","Pengenalan suara tidak tersedia","वॉइस पहचान अनुपलब्ध","语音识别不可用","音声認識は利用できません","음성 인식 불가","Ovozni tanish mavjud emas","Дауысты тану қолжетімсіз","Галасавы ўвод недаступны","Səs tanıması əlçatmazdır","Không hỗ trợ nhận giọng nói","ไม่รองรับการรับเสียง","Spraakherkenning niet beschikbaar","Rozpoznávání řeči není dostupné","Recunoașterea vocală nu e disponibilă","זיהוי קולי לא זמין"
    });
    M.put("ai_tap_mic_retry",new String[]{
      "Tap cloud to speak again","Торкнись хмаринки, щоб сказати","Нажми на облако, чтобы сказать","اضغط للتحدث مجدداً","برای صحبت دوباره ضربه بزن","Tekrar konuşmak için dokun","Tippen zum Sprechen","Appuyez pour parler","Toca para hablar","Tocca per parlare","Toque para falar","Dotknij, aby mówić","Ketuk untuk bicara","बोलने के लिए टैप करें","点击再次说话","タップして話す","다시 말하려면 탭하세요","Gapirish uchun bosing","Қайта сөйлеу үшін басыңыз","Націсніце, каб сказаць","Danışmaq üçün toxun","Chạm để nói lại","แตะเพื่อพูดอีกครั้ง","Tik om te spreken","Klepněte pro řeč","Atinge pentru a vorbi","הקש כדי לדבר שוב"
    });
    M.put("ai_type_hint",new String[]{
      "Tell DrgGram Ai what to do...","Напиши, що зробити...","Напиши, что сделать...","اكتب ماذا تفعل...","بنویس چه کار کند...","Ne yapılacağını yaz...","Schreibe eine Aktion...","Écrivez quoi faire...","Escribe qué hacer...","Scrivi cosa fare...","Escreva o que fazer...","Napisz, co zrobić...","Tulis perintah...","लिखें क्या करना है...","输入要执行的指令...","やることを入力...","할 일을 입력...","Nima qilishni yozing...","Не істеу керектігін жазыңыз...","Напішыце, што зрабіць...","Nə ediləcəyini yazın...","Nhập việc cần làm...","พิมพ์สิ่งที่ต้องการทำ...","Typ wat te doen...","Napiš, co udělat...","Scrie ce să fac...","כתוב מה לעשות..."
    });
    M.put("ai_launch",new String[]{
      "Start Voice","Запустити голосом","Запустить голосом","تشغيل بالصوت","شروع با صدا","Sesle Başlat","Per Sprache starten","Lancer en vocal","Iniciar por voz","Avvia con voce","Iniciar por voz","Uruchom głosem","Mulai dengan Suara","वॉइस से शुरू करें","语音启动","音声で起動","음성으로 시작","Ovoz bilan boshlash","Дауыспен бастау","Запусціць голасам","Səslə başlat","Mở bằng giọng nói","เริ่มด้วยเสียง","Start met spraak","Spustit hlasem","Pornește vocal","הפעל בקול"
    });
    M.put("ai_delete_model",new String[]{
      "Delete model","Видалити модель","Удалить модель","حذف النموذج","حذف مدل","Modeli sil","Modell löschen","Supprimer le modèle","Eliminar modelo","Elimina modello","Excluir modelo","Usuń model","Hapus model","मॉडल हटाएं","删除模型","モデルを削除","모델 삭제","Modelni o'chirish","Модельді жою","Выдаліць мадэль","Modeli sil","Xóa mô hình","ลบโมเดล","Model verwijderen","Smazat model","Șterge modelul","מחק מודל"
    });
    M.put("ai_deleted",new String[]{
      "AI model deleted","Модель видалено","Модель удалена","تم حذف النموذج","مدل حذف شد","Model silindi","Modell gelöscht","Modèle supprimé","Modelo eliminado","Modello eliminato","Modelo excluído","Model usunięty","Model dihapus","मॉडल हटाया गया","模型已删除","モデルを削除しました","모델 삭제됨","Model o'chirildi","Модель жойылды","Мадэль выдалена","Model silindi","Đã xóa mô hình","ลบโมเดลแล้ว","Model verwijderd","Model smazán","Modelul a fost șters","המודל נמחק"
    });
    M.put("ai_download_btn",new String[]{
      "Download (2.3 GB)","Завантажити (2.3 ГБ)","Скачать (2.3 ГБ)","تنزيل (2.3 ГБ)","دانلود (2.3 GB)","İndir (2.3 GB)","Download (2.3 GB)","Télécharger (2.3 Go)","Descargar (2.3 GB)","Scarica (2.3 GB)","Baixar (2.3 GB)","Pobierz (2.3 GB)","Unduh (2.3 GB)","डाउनलोड (2.3 GB)","下载 (2.3 GB)","ダウンロード (2.3 GB)","다운로드 (2.3 GB)","Yuklash (2.3 GB)","Жүктеу (2.3 ГБ)","Спампаваць (2.3 ГБ)","Yüklə (2.3 GB)","Tải xuống (2.3 GB)","ดาวน์โหลด (2.3 GB)","Download (2.3 GB)","Stáhnout (2.3 GB)","Descarcă (2.3 GB)","הורד (2.3 GB)"
    });
    M.put("ai_err_space",new String[]{
      "Not enough storage (need ~2.5 GB)","Недостатньо місця (потрібно ~2.5 ГБ)","Недостаточно места (нужно ~2.5 ГБ)","مساحة غير كافية (~2.5 GB)","فضای کافی نیست (~2.5 GB)","Yetersiz alan (~2.5 GB)","Zu wenig Speicher (~2.5 GB)","Espace insuffisant (~2.5 Go)","Espacio insuficiente (~2.5 GB)","Spazio insufficiente (~2.5 GB)","Espaço insuficiente (~2.5 GB)","Za mało miejsca (~2.5 GB)","Ruang tidak cukup (~2.5 GB)","पर्याप्त जगह नहीं (~2.5 GB)","存储空间不足（需约 2.5 GB）","空き容量不足（約2.5 GB必要）","저장 공간 부족 (~2.5 GB)","Joy yetarli emas (~2.5 GB)","Орын жеткіліксіз (~2.5 ГБ)","Недастаткова месца (~2.5 ГБ)","Yer kifayət deyil (~2.5 GB)","Không đủ bộ nhớ (~2.5 GB)","พื้นที่ไม่เพียงพอ (~2.5 GB)","Te weinig opslag (~2.5 GB)","Málo místa (~2.5 GB)","Spațiu insuficient (~2.5 GB)","אין מספיק מקום (~2.5 GB)"
    });
    M.put("ai_err_abi",new String[]{
      "64-bit ARM64 device required","Потрібен 64-бітний ARM64 смартфон","Нужен 64-битный ARM64 смартфон","يتطلب جهاز ARM64 64-bit","نیاز به دستگاه ARM64 دارد","64-bit ARM64 cihaz gerekli","64-Bit-ARM64-Gerät erforderlich","Appareil ARM64 64 bits requis","Se requiere dispositivo ARM64","Richiesto dispositivo ARM64","Requer dispositivo ARM64","Wymagane urządzenie ARM64","Perlu perangkat ARM64 64-bit","64-बिट ARM64 डिवाइस आवश्यक","需要 64 位 ARM64 设备","64bit ARM64端末が必要です","64비트 ARM64 기기 필요","64-bit ARM64 qurilma kerak","64-битті ARM64 құрылғы керек","Патрэбны 64-бітны ARM64 смартфон","64-bit ARM64 cihaz lazımdır","Cần thiết bị ARM64 64-bit","ต้องใช้อุปกรณ์ ARM64 64-bit","64-bit ARM64 apparaat vereist","Vyžadováno 64bit ARM64 zařízení","Necesită dispozitiv ARM64","נדרש מכשיר ARM64"
    });
    M.put("ai_err_gen",new String[]{
      "Could not parse action","Не вдалося виконати команду","Не удалось выполнить команду","تعذر تنفيذ الأمر","خطا در پردازش دستور","Komut işlenemedi","Befehl konnte nicht ausgeführt werden","Impossible d'exécuter","No se pudo ejecutar","Impossibile eseguire","Não foi possível executar","Nie udało się wykonać","Gagal memproses perintah","निर्देश चलाया नहीं जा सका","无法解析指令","コマンドを解析できません","명령을 처리할 수 없음","Buyruqni bajarib bo'lmadi","Пәрменді орындау мүмкін емес","Не ўдалося выканаць каманду","Əmr icra edilə bilmədi","Không thể thực thi lệnh","ไม่สามารถประมวลผลคำสั่ง","Kan actie niet uitvoeren","Příkaz nelze provést","Nu s-a putut executa","לא ניתן לבצע פעולה"
    });
    M.put("ai_err_target",new String[]{
      "Chat not found, say name again","Чат не знайдено, уточніть назву","Чат не найден, уточните название","الدردشة غير موجودة","چت پیدا نشد","Sohbet bulunamadı","Chat nicht gefunden","Chat introuvable","Chat no encontrado","Chat non trovata","Chat não encontrado","Nie znaleziono czatu","Obrolan tidak ditemukan","चैट नहीं मिली","未找到聊天","チャットが見つかりません","채팅을 찾을 수 없음","Chat topilmadi","Чат табылмады","Чат не знойдзены","Söhbət tapılmadı","Không tìm thấy đoạn chat","ไม่พบแชท","Chat niet gevonden","Chat nenalezen","Chatul nu a fost găsit","הצ'אט לא נמצא"
    });
    M.put("ai_act_open",new String[]{
      "Opening","Відкриваю","Открываю","جارٍ فتح","در حال باز کردن","Açılıyor","Öffne","Ouverture","Abriendo","Apertura","Abrindo","Otwieram","Membuka","खोल रहा हूँ","正在打开","開いています","여는 중","Ochmoqda","Ашылуда","Адкрываю","Açılır","Đang mở","กำลังเปิด","Openen","Otevírám","Deschid","פותח"
    });
    M.put("ai_act_read",new String[]{
      "Reading","Читаю","Читаю","جارٍ القراءة","در حال خواندن","Okunuyor","Lese","Lecture","Leyendo","Lettura","Lendo","Czytam","Membaca","पढ़ रहा हूँ","正在读取","読み込み中","읽는 중","O'qimoqda","Оқылуда","Чытаю","Oxuyur","Đang đọc","กำลังอ่าน","Lezen","Čtu","Citesc","קורא"
    });
    M.put("ai_act_btn",new String[]{
      "Pressing","Натискаю","Нажимаю","جارٍ الضغط","در حال فشردن","Basılıyor","Drücke","Appui","Pulsando","Premo","Pressionando","Klikam","Menekan","दबा रहा हूँ","正在点击","押しています","누르는 중","Bosmoqda","Басуда","Націскаю","Basılır","Đang nhấn","กำลังกด","Klikken","Mačkám","Apăs","לוחץ"
    });
    M.put("ai_act_sent",new String[]{
      "Sent","Надіслано","Отправлено","تم الإرسال","ارسال شد","Gönderildi","Gesendet","Envoyé","Enviado","Inviato","Enviado","Wysłano","Terkirim","भेजा गया","已发送","送信済み","전송됨","Yuborildi","Жіберілді","Адпраўлена","Göndərildi","Đã gửi","ส่งแล้ว","Verzonden","Odesláno","Trimis","נשלח"
    });
  }

  public static String lang(){
    try{
      String l=LocaleController.getInstance().getCurrentLocaleInfo().getLangCode();
      if(l==null||l.isEmpty())l=Locale.getDefault().getLanguage();
      l=l.toLowerCase(Locale.US);
      int cut=l.indexOf('-');
      if(cut<0)cut=l.indexOf('_');
      return cut>0?l.substring(0,cut):l;
    }catch(Throwable t){return "en";}
  }

  private static int langIdx(){
    String l=lang();
    if("ua".equals(l))return 1;
    for(int i=0;i<LANGS.length;i++)if(LANGS[i].equals(l))return i;
    return 0;
  }

  public static String get(String key){
    String[] arr=M.get(key);
    if(arr==null||arr.length==0)return key;
    int idx=langIdx();
    return idx<arr.length?arr[idx]:arr[0];
  }

  public static String tgRaw(String tgKey){
    if(tgKey==null||tgKey.isEmpty())return "";
    try{
      Context c=ApplicationLoader.applicationContext;
      String[] pkgs={"org.telegram.messenger","org.telegram.messenger.web",c.getPackageName()};
      for(String pkg:pkgs){
        int id=c.getResources().getIdentifier(tgKey,"string",pkg);
        if(id!=0){
          String s=LocaleController.getString(id);
          if(s!=null&&!s.isEmpty())return s;
        }
      }
    }catch(Throwable ignored){}
    return "";
  }

  public static String tg(String tgKey,String customKey){
    String s=tgRaw(tgKey);
    if(!s.isEmpty())return s;
    return get(customKey);
  }

  public static boolean isDialogsMenuLabel(String raw){
    if(raw==null||raw.isEmpty())return false;
    String l=raw.toLowerCase(Locale.ROOT).trim();
    String[] keys={"NewGroup","NewSecretChat","NewChannel","Contacts","Calls","SavedMessages","ArchivedChats","Settings","Wallet","InviteFriends","ReadAllChats"};
    for(String k:keys){
      String v=tgRaw(k);
      if(!v.isEmpty()&&l.equals(v.toLowerCase(Locale.ROOT).trim()))return true;
    }
    return l.contains("група")||l.contains("группа")||l.contains("group")||l.contains("архів")||l.contains("архив")||l.contains("archive")||l.contains("збережене")||l.contains("избранное")||l.contains("saved")||l.contains("гаманець")||l.contains("кошелек")||l.contains("wallet");
  }

  public static boolean isExcludedMenuLabel(String raw){
    if(raw==null||raw.isEmpty())return false;
    String l=raw.toLowerCase(Locale.ROOT).trim();
    if(l.contains("drgplugins")||l.contains("пошук")||l.contains("поиск")||l.contains("search"))return true;
    String sr=tgRaw("Search");
    return !sr.isEmpty()&&l.equals(sr.toLowerCase(Locale.ROOT).trim());
  }
}
