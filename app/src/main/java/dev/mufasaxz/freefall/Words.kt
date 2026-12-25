package dev.mufasaxz.freefall

/** What messaging apps write on their own buttons and titles, in the languages people use them in. */
internal object Words {
    private fun words(text: String) = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private val search =
        words(
            "search|खोजें|खोज|सर्च करें|खोजा|অনুসন্ধান|খুঁজুন|தேடு|தேடுக|శోధించండి|వెతకండి|शोधा|શોધો|ಹುಡುಕಿ|തിരയുക|ਖੋਜੋ|تلاش کریں|buscar|busca|pesquisar|procurar|rechercher|suchen|suche|cerca|zoeken|szukaj|wyszukaj|ara|cari|telusuri|tìm kiếm|tìm|ค้นหา|поиск|найти|пошук|بحث|جستجو|חיפוש|検索|검색|搜索|搜尋|căutare|hledat|keresés|αναζήτηση|sök|søg|søk|haku|hae|maghanap"
        )
    private val send =
        words(
            "send|send message|send now|भेजें|भेजो|भेजे|পাঠান|அனுப்பு|పంపండి|पाठवा|મોકલો|ಕಳುಹಿಸಿ|അയയ്ക്കുക|ਭੇਜੋ|بھیجیں|enviar|envoyer|senden|invia|verzenden|versturen|wyślij|gönder|kirim|hantar|gửi|ส่ง|отправить|надіслати|إرسال|ارسال|שליחה|שלח|送信|보내기|전송|发送|傳送|trimite|odeslat|küldés|αποστολή|skicka|send besked|lähetä|ipadala"
        )
    private val next =
        words(
            "next|continue|अगला|आगे|आगे बढ़ें|পরবর্তী|அடுத்து|తర్వాత|पुढील|આગળ|siguiente|continuar|próximo|avançar|seguinte|suivant|weiter|avanti|volgende|dalej|ileri|devam|berikutnya|lanjut|seterusnya|tiếp|tiếp theo|ถัดไป|далее|далі|التالي|بعدی|הבא|次へ|다음|下一步|înainte|další|tovább|επόμενο|nästa|næste|neste|seuraava|susunod"
        )
    private val messages =
        words(
            "messages|message results|messages results|मैसेज|संदेश|বার্তা|மெசேஜ்கள்|సందేశాలు|mensajes|mensagens|nachrichten|messaggi|berichten|wiadomości|mesajlar|pesan|mesej|tin nhắn|ข้อความ|сообщения|повідомлення|الرسائل|رسائل|پیام‌ها|הודעות|メッセージ|메시지|消息|訊息|mesaje|zprávy|üzenetek|μηνύματα|meddelanden|beskeder|meldinger|viestit|mga mensahe"
        )
    private val pickers =
        words(
            "send to|send to…|share with|share to|share in|share|forward|forward to|forward message|forward to…|select contact|select contacts|select a contact|choose contact|choose a contact|contact to send|select chat|select a chat|select chats|choose chat|choose a chat|choose recipient|choose recipients|select recipient|select recipients|recipients|select people|choose people|select friends|select conversation|select a conversation|select a destination|choose a conversation|new message|send file to|send document to|send photo to|send to contacts|चैट चुनें|संपर्क चुनें|इन्हें भेजें|कॉन्टैक्ट चुनें|enviar a|enviar a…|enviar para|enviar para…|seleccionar chat|seleccionar contacto|selecionar conversa|selecionar contato|compartir con|compartilhar com|envoyer à|envoyer à…|envoyer vers|sélectionner un contact|choisir une discussion|senden an|senden an…|chat auswählen|kontakt auswählen|invia a|invia a…|seleziona chat|seleziona contatto|kirim ke|kirim ke…|pilih chat|pilih obrolan|pilih kontak|gönder|sohbet seç|kişi seç|gửi đến|gửi tới|chọn liên hệ|ส่งถึง|ส่งไปยัง|отправить|отправить…|выберите чат|выбор чата|переслать|إرسال إلى|اختر محادثة|اختيار جهة اتصال|送信先|宛先を選択|보낼 대상|대화 상대 선택|发送给|選擇聊天|选择聊天|选择联系人"
        )
    private val composer =
        words(
            "message|type a message|write a message|text message|rcs message|sms message|chat message|aa|संदेश|मैसेज|मैसेज लिखें|संदेश लिखें|বার্তা|mensaje|escribe un mensaje|mensagem|digite uma mensagem|message…|écrire un message|nachricht|nachricht schreiben|messaggio|scrivi un messaggio|bericht|typ een bericht|wiadomość|mesaj|bir mesaj yazın|pesan|ketik pesan|tulis pesan|mesej|taip mesej|tin nhắn|nhập tin nhắn|ข้อความ|พิมพ์ข้อความ|сообщение|повідомлення|مراسلة|اكتب رسالة|رسالة|پیام|הודעה|メッセージ|メッセージを入力|메시지 입력|메시지|消息|输入消息|輸入訊息"
        )

    /** A notice that covers the page. These answers only close it, they never agree to anything. */
    private val dismiss =
        words(
            "not now|maybe later|later|remind me later|skip|skip for now|no thanks|no, thanks|dismiss|got it|अभी नहीं|बाद में|छोड़ें|ahora no|más tarde|omitir|agora não|depois|pular|plus tard|pas maintenant|ignorer|nicht jetzt|später|überspringen|non ora|più tardi|niet nu|nie teraz|şimdi değil|daha sonra|nanti saja|nanti|lewati|để sau|ไม่ใช่ตอนนี้|не сейчас|позже|пропустить|ليس الآن|لاحقًا|後で|今はしない|나중에|暂不|以后再说|稍後"
        )
    private val back =
        words(
            "back|navigate up|go back|वापस जाएं|वापस|पीछे जाएं|ফিরে যান|atrás|volver|voltar|retour|zurück|indietro|terug|wstecz|wróć|geri|kembali|quay lại|กลับ|назад|رجوع|بازگشت|חזרה|戻る|뒤로|返回|înapoi|zpět|vissza|πίσω|tillbaka|tilbage|tilbake|takaisin|bumalik"
        )
    private val mark = Regex("""[\u200b-\u200f\u202a-\u202e\u2060\u2066-\u2069\ufeff]""")

    /** The same words, whatever the keyboard did to capitals, spaces and invisible marks. */
    fun plain(text: String) =
        java.text.Normalizer.normalize(text.replace(mark, ""), java.text.Normalizer.Form.NFC)
            .trim()
            .lowercase()
            .replace(Regex("""[\s\u00a0]+"""), " ")

    fun same(a: String, b: String) = plain(a) == plain(b)

    private fun label(text: String) = plain(text).trimEnd('.', '…', ':', '!')

    fun search(text: String) = label(text) in search

    private val otherSearch =
        Regex("""\b(?:voice|image|camera|photo|lens|history|clear|close|cancel|recent|saved|results?|filters?|settings|by)\b""")
    private val asking =
        Regex("""^(?:what are you looking for|what do you want to (?:buy|find|eat|watch|order)|looking for something|find (?:products?|items?|anything)|type to search|start typing)\b""")

    /** A box that says what it finds, such as “Search for products” or “उत्पाद खोजें”. */
    fun searchBar(text: String): Boolean {
        val t = label(text).trimEnd('?', '"', '”')
        if (t.isEmpty() || t.length > 70 || otherSearch.containsMatchIn(t)) return false
        return t in search ||
            asking.containsMatchIn(t) ||
            search.any { w ->
                if (w.all { it.code < 128 }) w.length > 3 && (t.startsWith("$w ") || t.endsWith(" $w"))
                else t.startsWith(w) || t.endsWith(w)
            }
    }

    fun send(text: String) = label(text) in send

    fun next(text: String) = label(text) in next

    fun messages(text: String) = label(text).replace(Regex("""\s*\(?\d+\)?$"""), "") in messages

    fun picker(text: String) = label(text) in pickers

    fun composer(text: String) = label(text) in composer

    fun back(text: String) = label(text) in back

    fun dismiss(text: String) = label(text) in dismiss

    private val sendId = Regex("""(?:^|_)(?:send|sendbutton|btnsend)(?:_|$)|^(?:send|btn_?send)""")
    private val otherSend =
        Regex("""money|payment|pay_|voice|audio|gift|sticker|location|gif|like|request|invite|camera|reaction|schedule|sound""")

    /** “Send” on a payment, gift or sticker control is a different kind of sending. */
    fun otherSend(id: String) = otherSend.containsMatchIn(id.lowercase())

    /** A Send control that carries only an id, or an id this app made up. */
    fun sendId(id: String) = id.lowercase().let { sendId.containsMatchIn(it) && !otherSend.containsMatchIn(it) }

    private val searchId =
        Regex(
            """^(?:.*_)?search(?:_(?:button|btn|bar|icon|box|view|action|container|text|input|edit_text|field|src_text|menu|item|row|layout|tab))*$"""
        )

    fun searchId(id: String) = searchId.matches(id.lowercase()) && !id.contains("clear", true) && !id.contains("back", true)

    private val previews =
        Regex("""(?i)message|snippet|preview|subtitle|status|date|time|count|badge|description|about|summary|last_msg""")

    /** Row text that is not a name: the last message, a date, an unread count. */
    fun previewId(id: String) = previews.containsMatchIn(id)
}
