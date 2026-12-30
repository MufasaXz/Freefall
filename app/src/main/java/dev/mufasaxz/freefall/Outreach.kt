package dev.mufasaxz.freefall

import android.content.ContentProviderOperation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager

/**
 * “Find all dentists near me and send them this on WhatsApp”: one message to several businesses from a
 * map search. Numbers only ever come from the map, and nothing is sent before the person has seen the
 * whole list.
 */
internal data class Outreach(val kind: String, val place: String, val body: String, val way: Way, val limit: Int) {
    enum class Way(val label: String) { WHATSAPP("WhatsApp"), SMS("Messages"), MAIL("Gmail") }

    /** A business as the map shows it. */
    data class Place(val name: String, val number: String? = null, val mail: String? = null)

    val query
        get() = "$kind $place"

    companion object {
        /** More than this looks like spam to the people who get it, and to WhatsApp. */
        const val MOST = 10

        private const val HERE =
            """near ?by|near me|near here|around me|around here|close to me|close by|in my (?:area|city|town|locality|neighbou?rhood)|(?:near|around|close to) my (?:location|place|area|home|house|office)"""
        private const val PAAS =
            """(?:(?:mere|hamare|meri) )?(?:aas ?paas|nazdeek|najdik|area (?:me|mein|ke)|ilake (?:me|mein|ke)|location ke (?:aas ?)?paas)(?: (?:ke|ki|ka|me|mein|wale|wali))*"""
        private const val PAS_HI =
            """(?:(?:मेरे|हमारे|मेरी) )?(?:आस[ -]?पास|नज़?दीक|इलाके (?:में|के)|एरिया (?:में|के)|लोकेशन के (?:आस[ -]?)?पास)(?: (?:के|की|का|में|वाले))*"""
        private const val SEND =
            """send|message|msg|text|whats ?app|e-?mail|mail|write to|bhej(?:o|do|na|iye)?|भेज(?:ो|ना|िए)?|मैसेज|मेसेज|संदेश"""
        private const val ALL = """all|every|each|both|them|they|these|sab(?:ko|hi)?|saare|sare|sabhi|unko|unhe|unhein|सभी|सब(?:को)?|सारे|उन(?:को|्हें)|top|first|nearest|\d{1,2}"""
        private val near = Regex("""(?i)(?<![\p{L}\p{M}])(?:$HERE|$PAAS|$PAS_HI)(?![\p{L}\p{M}])""")
        private val named = Regex("""(?i)\b(?:in|near|around) (?!my\b|this\b|the\b|whats|gmail|google|maps?\b)([\p{L}][\p{L}\p{M}' .-]{2,40}?)(?=,| and | then | aur |$)""")
        private val send = Regex("""(?i)(?<![\p{L}\p{M}])(?:$SEND)(?![\p{L}\p{M}])""")
        private val all = Regex("""(?i)(?<![\p{L}\p{M}])(?:$ALL)(?![\p{L}\p{M}])""")
        private val count = Regex("""(?i)(?:\b(?:top|first|nearest|find|for|message|text|to|any|get) )(\d{1,2}) """)
        private val whatsapp = Regex("""(?i)whats ?app|व्हाट्स ?[एऐ]प|वॉट्स ?[एऐ]प|वाट्स ?[एऐ]प|व्हाट्सप्प""")
        private val sms = Regex("""(?i)\bsms\b|\btext messages?\b|\b(?:on|via|through|using|in|from) (?:my )?(?:google )?messages?(?: app)?\b|एसएमएस""")
        private val mail = Regex("""(?i)\bg-?mail\b|\be-?mails?\b|जीमेल|ईमेल""")
        private val says =
            Regex("""(?i)(?<![\p{L}\p{M}])(?:saying(?: that)?|that says|which says|and say|and tell them(?: that)?|and ask(?: them)?|asking(?: them)?|(?:this|the following)(?: message| msg)?(?: to (?:them|all|everyone))?(?: (?:on|via|through|using|from) (?:my )?(?:whats ?app|sms|messages?|gmail|e-?mail))?(?=[.,:] )|likh(?:o|na|kar)(?: ki)?|bolo(?: ki)?|ki|कि|लिखो|बोलो)(?![\p{L}\p{M}])[.:,]? *|: *|(?=[“"])""")
        private val tail = Regex("""(?i)[,.]? *(?:(?:on|via|through|using|from|with) (?:my )?(?:whats ?app|sms|messages?|gmail|e-?mail)|(?:mere |my )?(?:whats ?app|sms|gmail) (?:pe|par|se)(?: (?:bhejo|bhej do|karo))?|व्हाट्स ?[एऐ]प (?:पर|से)(?: भेजो| भेज दो)?)[.!]?$""")
        private val lead =
            Regex("""(?i)^(?:(?:hey|please|pls|kindly|can you|could you|just|now) )*(?:(?:open )?(?:google )?maps?(?: and| pe| par)? )?(?:(?:find(?: me| out)?|search(?: for)?|get(?: me)?|look(?:ing)? for|locate|list|show(?: me)?|message|msg|text|whats ?app|e-?mail|mail|contact) |send .{0,300}?\bto )(?:(?:all|every|each|any|some|of|the|top|first|nearest|closest|best|good|\d{1,2}) )*""")
        private val fill = Regex("""(?i)^(?:(?:all|every|each|of|the|top|first|best|\d{1,2}|saare|sare|sabhi|sab|jitne(?: bhi)?|सभी|सारे|सब|जितने(?: भी)?) )*""")
        private val until = Regex("""(?i) (?:ko|dhund\p{L}*|dhoond\p{L}*|khoj\p{L}*|find|search|dekho|nikalo|hai|hain|को|ढू\p{L}*[\p{L}\p{M}]*|खोज[\p{L}\p{M}]*|हैं|और)(?![\p{L}\p{M}]).*""")
        private val vague = Regex("""(?i)^(?:(?:this|that|the|a|my|same|yeh?|ye wala|यह|ये) )*(?:message|msg|text|sms|mail|e-?mail|whats ?app|मैसेज|मेसेज)?$""")
        private val loose = Regex("""(?i)\b(?:that|all|every|each|is|are|to|saying|tell|and)\b""")
        private val word = Regex("""[\p{L}\p{M}&' -]{3,40}""")

        fun parse(raw: String): Outreach? {
            val text = raw.trim().replace(Regex("""\s+"""), " ")
            if (text.length !in 12..1500) return null
            // The words of the message may say anything, so only the request itself is looked at.
            val verb = send.find(text) ?: return null
            val mark = says.findAll(text).firstOrNull { it.range.first > verb.range.last && text.substring(0, it.range.first).let { h -> near.containsMatchIn(h) || named.containsMatchIn(h) } }
            val head = if (mark == null) text.replaceFirst(tail, "").trimEnd('.', '!') else text.substring(0, mark.range.first).trim()
            if (!all.containsMatchIn(head) || !send.containsMatchIn(head)) return null
            val spot = near.find(head)
            val town = if (spot == null) named.find(head) ?: return null else null
            val at = spot?.range ?: town!!.range
            val before = head.substring(0, at.first).trim()
            val after = head.substring(at.last + 1).trim()
            val opened = lead.find("$before ")
            val kind =
                (if (opened != null && opened.value.length < before.length) "$before ".substring(opened.range.last + 1)
                else if (spot != null) "$after ".replaceFirst(fill, "").replaceFirst(until, "")
                else return null)
                    .trim().trimEnd(',').replace(Regex("(?i) (?:which|who|that)(?: is| are)?$| ke$| ki$"), "")
            if (!word.matches(kind) || kind.split(' ').size > 5 || Nearby.people(kind) || loose.containsMatchIn(kind) || vague.matches(kind)) return null
            var body = mark?.let { text.substring(it.range.last + 1).trim().replaceFirst(tail, "") }.orEmpty()
            if (body.isEmpty()) {
                // “Send I need an appointment to all dentists near me”.
                val first = Regex("""(?i)^(?:please )?(?:send|message|text) (.{2,300}?) to (?:all|every|each|the|top|first|\d)""").find(text)?.groupValues?.get(1).orEmpty()
                if (!vague.matches(first) && !near.containsMatchIn(first)) body = first
            }
            body = body.trim().removeSurrounding("\"").removeSurrounding("“", "”").trim()
            if (body.length > 1000 || body.any { it.isISOControl() && it != '\n' }) return null
            val way = when {
                whatsapp.containsMatchIn(text) -> Way.WHATSAPP
                mail.containsMatchIn(head) -> Way.MAIL
                sms.containsMatchIn(text) -> Way.SMS
                else -> Way.WHATSAPP
            }
            val limit = count.find("$head ")?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, MOST) ?: MOST
            return Outreach(kind, if (town == null) "near me" else "in ${town.groupValues[1].trim()}", body, way, limit)
        }

        /** The message in an answer such as “tell them I need an appointment”. */
        fun answer(raw: String) =
            raw.trim().replaceFirst(Regex("""(?i)^(?:(?:just )?(?:say|write|tell them|ask them|send|likho|bolo|kaho|unko bolo|लिखो|बोलो|कहो)(?: that| ki| कि)?|(?:the )?message is)[:,]? """), "")
                .removeSurrounding("\"").removeSurrounding("“", "”").trim()

        private val phone = Regex("""(?i)^(?:(?:call|phone(?: number)?|mobile|tel(?:ephone)?|फ़?ोन(?: नंबर)?|कॉल(?: करें)?)[^\w(+]{0,3})?(\+?\(?\d[\d ()\-–]{6,18}\d)(?:\W.{0,40})?$""")
        private val address = Regex("""(?i)(?<![\w.])[a-z0-9._%+-]{1,64}@[a-z0-9-]+(?:\.[a-z0-9-]+){1,4}(?!\w)""")

        /** The phone number in one label of a place’s page. Hours, ratings and post codes are not one. */
        fun number(label: String): String? {
            val found = phone.find(label.trim())?.groupValues?.get(1) ?: return null
            val digits = found.count(Char::isDigit)
            return found.replace('–', '-').trim().takeIf { digits in 8..15 && !Regex("""\d{4} ?- ?\d{4}""").matches(it) }
        }

        fun mail(label: String) = address.find(label)?.value

        /** With the country code, which WhatsApp needs. */
        fun international(context: Context, number: String): String? {
            val line = context.getSystemService(TelephonyManager::class.java)
            val country = listOf(line?.networkCountryIso, line?.simCountryIso, context.resources.configuration.locales[0]?.country)
                .firstOrNull { !it.isNullOrBlank() }.orEmpty().uppercase()
            val plain = number.filter { it.isDigit() || it == '+' }
            if (Regex("""\+[1-9]\d{6,14}""").matches(plain)) return plain
            return PhoneNumberUtils.formatNumberToE164(plain, country)?.takeIf { Regex("""\+[1-9]\d{6,14}""").matches(it) }
        }

        /** WhatsApp documents this link for a chat with a number. */
        fun chat(number: String, pkg: String): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + number.removePrefix("+"))).setPackage(pkg)

        /** Who already has this number in the person’s contacts. */
        fun saved(context: Context, number: String): String? {
            if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            return runCatching {
                context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()?.takeIf(String::isNotBlank)
        }

        fun save(context: Context, name: String, number: String): Boolean {
            if (context.checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
            fun row(type: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0).withValue(ContactsContract.Data.MIMETYPE, type)
            val all = arrayListOf(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
                row(StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, name).build(),
                row(Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, number).withValue(Phone.TYPE, Phone.TYPE_WORK).build(),
            )
            return runCatching { context.contentResolver.applyBatch(ContactsContract.AUTHORITY, all) }.isSuccess
        }

        /** “A, B and C”. */
        fun names(list: List<String>) = if (list.size < 2) list.joinToString() else list.dropLast(1).joinToString() + " and " + list.last()
    }
}
