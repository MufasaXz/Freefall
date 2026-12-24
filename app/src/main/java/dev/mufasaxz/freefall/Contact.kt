package dev.mufasaxz.freefall

import android.content.ContentResolver
import android.provider.ContactsContract.CommonDataKinds.Phone

internal fun shareable(value: String) =
    !Regex(
            """(?i)\b(?:otp|one.time(?: password| code)?|password|passcode|verification code|pin|2fa|security code|authenticator|recovery code|api key|[0-9]{4,8})\b"""
        )
        .containsMatchIn(value)

internal fun contactNumber(resolver: ContentResolver, name: String, sms: Boolean = false): String? {
    val numbers = mutableSetOf<String>()
    resolver
        .query(
            Phone.CONTENT_URI,
            arrayOf(Phone.NORMALIZED_NUMBER, Phone.NUMBER),
            Phone.DISPLAY_NAME + " = ? COLLATE NOCASE",
            arrayOf(name),
            null,
        )
        ?.use { cursor ->
            while (cursor.moveToNext()) {
                val value = cursor.getString(0) ?: cursor.getString(1) ?: return null
                val number = value.replace(Regex("""[ \-()]"""), "")
                if (sms) {
                    numbers.add(MessageAddress.number(number) ?: return null)
                    if (numbers.size > 1) return null
                    continue
                }
                if (!number.matches(Regex("""\+[1-9]\d{6,14}"""))) return null
                numbers.add(number.drop(1))
                if (numbers.size > 1) return null
            }
        }
    return numbers.singleOrNull()
}

/** Messengers add their own row to a saved contact. Viewing it opens that person's chat. */
internal object ChatContact {
    private val rows =
        mapOf(
            Apps.WA to "vnd.android.cursor.item/vnd.com.whatsapp.profile",
            Apps.BUSINESS to "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile",
            Apps.TG to "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile",
            "org.thoughtcrime.securesms" to
                "vnd.android.cursor.item/vnd.org.thoughtcrime.securesms.contact",
        )

    fun open(context: android.content.Context, pkg: String, name: String): android.content.Intent? {
        val type = rows[pkg] ?: return null
        if (
            context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            return null
        val data = android.provider.ContactsContract.Data.CONTENT_URI
        val found = mutableMapOf<Long, Long>()
        context.contentResolver
            .query(
                data,
                arrayOf("_id", "contact_id"),
                "mimetype = ? AND display_name = ? COLLATE NOCASE",
                arrayOf(type, name),
                null,
            )
            ?.use { while (it.moveToNext()) found.putIfAbsent(it.getLong(1), it.getLong(0)) }
        // Two people with one name need the in-app list, where the owner can choose.
        val id = found.values.singleOrNull() ?: return null
        return android.content
            .Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(android.content.ContentUris.withAppendedId(data, id), type)
            .setPackage(pkg)
            .takeIf { it.resolveActivity(context.packageManager) != null }
    }
}
