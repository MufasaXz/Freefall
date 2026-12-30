package dev.mufasaxz.freefall

/** Turns the common words of a spoken Hindi request into the letters people type them with. */
internal object Devanagari {
    private val words =
        """
        इसे ise|इसको isko|इन्हें inko|यह ye|यहाँ yahan|यहां yahan|ये ye|यही ye|इस is|उसे usko|उसको usko|वो wo|को ko|का ka|की ki|के ke|से se|में mein|मे me|पर par|पे pe|तक tak|और aur|फिर phir|उसके uske|बाद baad|भी bhi|ही hi
        कार्ट cart|कार्टमें cart mein|कर्ट cart|बैग bag|बास्केट basket|ट्रॉली trolley|विशलिस्ट wishlist|विश wish|लिस्ट list|चेकआउट checkout|चेक check|आउट out|ऑर्डर orders|ऑर्डर्स orders|आर्डर orders|प्रोडक्ट product|आइटम item|सामान item|चीज item|चीज़ item
        डालो daalo|डाल daal|डालें daalo|डालिए daalo|डालना daalna|जोड़ो jodo|जोड़ jod|जोड़ें jodo|रखो rakho|रख rakh|ऐड add|एड add|एैड add|करो karo|कर kar|करें karo|करिए karo|कीजिए kijiye|कीजिये kijiye|करके karke|करना karna|दो do|दीजिए dijiye|दीजिये dijiye|देना dena|दे de|लो lo
        खोलो kholo|खोल khol|खोलें kholo|खोलिए kholo|ओपन open|दिखाओ dikhao|दिखा dikha|दिखाइए dikhao|दिखाएं dikhao|बताओ batao|जाओ jao|जाइए jao|जाना jaana|चलो chalo|ले le|देखो dekho|हटाओ hatao|हटा hata|हटाएं hatao|निकालो nikalo|निकाल nikal|रिमूव remove
        ढूंढो dhundo|ढूँढो dhundo|ढूंढ dhund|ढूँढ dhund|खोजो khojo|खोज khoj|सर्च search|चाहिए chahiye|चाहिये chahiye|मुझे mujhe|मेरा mera|मेरे mere|मेरी meri|अपना apna|अपने apne|एक ek|कोई koi|सारे saare
        पहला pehla|पहली pehli|पहले pehle|दूसरा doosra|दूसरी doosri|दूसरे doosre|तीसरा teesra|तीसरी teesri|चौथा chautha|पांचवा paanchva|पाँचवाँ paanchva|आखिरी aakhri|वाला wala|वाली wali|वाले wale|सबसे sabse|सस्ता sasta|सस्ती sasti|सस्ते saste
        मेन्यू menu|मेनू menu|मेनु menu|सेटिंग settings|सेटिंग्स settings|ऐप app|एप app|ऐप्स apps|अकाउंट account|खाता account|प्रोफाइल profile|प्रोफ़ाइल profile|भाषा language|नोटिफिकेशन notifications|पेज page|बटन button|क्लिक click|टैप tap|दबाओ dabao|दबा daba|दबाएं dabao
        चालू on|ऑन on|शुरू on|बंद off|ऑफ off|डार्क dark|मोड mode|मत mat|नहीं nahi|कृपया please|प्लीज please|ज़रा zara|जरा zara|भाई bhai|अभी abhi|जल्दी jaldi|पता address|एड्रेस address|कस्टमर customer|केयर care|कैटेगरी categories
        खरीदो kharido|ख़रीदो kharido|पेमेंट payment|पे pe|भुगतान payment
        """
            .trim()
            .split('|', '\n')
            .associate { it.trim().substringBefore(' ') to it.trim().substringAfter(' ') }

    private val letters = Regex("""[\u0900-\u0963\u0966-\u097F\u200C\u200D]+""")

    fun has(text: String) = letters.containsMatchIn(text)

    /** Words it doesn’t know, such as a product, stay as they were said. */
    fun plain(text: String) = letters.replace(text) { words[it.value] ?: it.value }
}
