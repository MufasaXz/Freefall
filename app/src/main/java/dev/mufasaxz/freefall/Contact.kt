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
