package app.awwab.protection.fortress

/**
 * Reads what the phone's shell says before and after `dpm set-device-owner`. Same rules as the setup web page
 * (tools/fortress-web/logic.js). Only account *types* are kept, never names.
 */
object PhoneReadout {
    data class Accounts(val type: String, val count: Int)

    /** Account types and counts for the main user, from `dumpsys account`. */
    fun accounts(dumpsys: String): List<Accounts> {
        val sections = dumpsys.split(Regex("\n(?=User UserInfo\\{)"))
        val owner = sections.firstOrNull { it.contains("User UserInfo{0:") } ?: sections.firstOrNull().orEmpty()
        return Regex("""Account \{name=.*?, type=([^}\s]+)\}""").findAll(owner)
            .map { it.groupValues[1] }.groupingBy { it }.eachCount()
            .map { (type, count) -> Accounts(type, count) }
    }

    /** Users and profiles other than the owner, from `pm list users`. */
    fun extraUsers(pmUsers: String): Int =
        Regex("""UserInfo\{(\d+):""").findAll(pmUsers).count { it.groupValues[1] != "0" }

    /** The package that owns the device now, from `dumpsys device_policy`, or null. */
    fun owner(dumpsys: String): String? =
        Regex("""Device Owner:\s*\n\s*admin=ComponentInfo\{([^/}]+)/""").find(dumpsys)?.groupValues?.get(1)

    enum class Result { OK, ACCOUNTS, USERS, OWNER, XIAOMI, NOT_INSTALLED, UNKNOWN }

    fun dpm(output: String): Result = when {
        Regex("^Success", RegexOption.MULTILINE).containsMatchIn(output) -> Result.OK
        output.contains("already some accounts", ignoreCase = true) -> Result.ACCOUNTS
        Regex("several users|multiple users", RegexOption.IGNORE_CASE).containsMatchIn(output) -> Result.USERS
        Regex("already (has a|set the) device owner|device owner is already set|already a device owner", RegexOption.IGNORE_CASE)
            .containsMatchIn(output) -> Result.OWNER
        output.contains("MANAGE_DEVICE_ADMINS") || output.contains("MANAGE_PROFILE_AND_DEVICE_OWNERS") -> Result.XIAOMI
        Regex("Unknown admin|Bad admin", RegexOption.IGNORE_CASE).containsMatchIn(output) -> Result.NOT_INSTALLED
        else -> Result.UNKNOWN
    }

    /** Human names for common account types; anything else is shown as its type. */
    fun label(type: String): String = when {
        type == "com.google" -> "جوجل"
        type.startsWith("com.whatsapp") -> "واتساب"
        type.startsWith("org.telegram") -> "تيليجرام"
        type == "com.osp.app.signin" -> "حساب سامسونج"
        type == "com.xiaomi" -> "حساب شاومي"
        type.startsWith("com.hihonor.id") || type.startsWith("com.huawei.hwid") -> "حساب هونر/هواوي"
        type.startsWith("com.microsoft") -> "مايكروسوفت"
        type.startsWith("com.facebook") -> "فيسبوك/ماسنجر"
        type == "www.instagram.com" -> "إنستغرام (يُزال بحذف التطبيق)"
        type.startsWith("com.viber") -> "فايبر"
        type.startsWith("com.truecaller") -> "تروكولر"
        else -> type
    }
}
