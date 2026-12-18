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
