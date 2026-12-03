package io.github.kfirs.notificationstogrokbot.filter

import kotlinx.serialization.Serializable

const val WHATSAPP_PACKAGE = "com.whatsapp"
const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

enum class Source { SMS, WHATSAPP }

enum class WaKind { DIRECT, GROUP, UNKNOWN, NOT_WHATSAPP }

@Serializable
enum class TriMode { OFF, EXCLUDE, ONLY }

@Serializable
enum class WaChatMode { OFF, ONLY_DIRECT, ONLY_GROUP }

@Serializable
enum class QuietMode { OFF, ONLY_DURING, PAUSE_DURING }

@Serializable
enum class WaGroupMode { OFF, BLOCK_SELECTED, ONLY_SELECTED }

@Serializable
enum class WaGroupChoice { UNSET, FORWARD, BLOCK }

/** A WhatsApp group seen in a notification. [key] is the normalized name. */
@Serializable
data class SeenWaGroup(
    val key: String,
    val name: String,
    val lastSeen: Long,
    val count: Int = 1,
    val choice: WaGroupChoice = WaGroupChoice.UNSET,
)

enum class Category {
    BUSINESS,
    UNKNOWN,
    LINK,
    KEYWORD,
    GROUP_CHAT,
    DIRECT_CHAT,
}

enum class HoldReason {
    CHANNEL_OFF,
    BLOCK_CONTACT,
    BLOCK_GROUP,
    NOT_ON_ALLOWLIST,
    NOT_IN_ALLOW_GROUP,
    UNKNOWN_SENDER,
    NOT_UNKNOWN,
    HAS_LINK,
    NO_LINK,
    BUSINESS,
    NOT_BUSINESS,
    KEYWORD,
    NO_KEYWORD,
    WA_NOT_DIRECT,
    WA_NOT_GROUP,
    WA_GROUP_BLOCKED,
    WA_GROUP_NOT_SELECTED,
    QUIET_OUTSIDE,
    QUIET_INSIDE,
    NO_TOKEN,
    BAD_URL,
    HTTP,
}

@Serializable
data class SavedContact(
    val lookupKey: String = "",
    val name: String = "",
    val numbers: List<String> = emptyList(),
)

@Serializable
data class MonitorSettings(
    val webhookUrl: String = "",
    val monitorEnabled: Boolean = false,
    val smsEnabled: Boolean = true,
    val whatsappEnabled: Boolean = true,
    val removeAfterForward: Boolean = false,
    val unknownMode: TriMode = TriMode.OFF,
    val linksMode: TriMode = TriMode.OFF,
    val businessMode: TriMode = TriMode.OFF,
    val keywordMode: TriMode = TriMode.OFF,
    val waChatMode: WaChatMode = WaChatMode.OFF,
    val waGroupMode: WaGroupMode = WaGroupMode.OFF,
    val seenWaGroups: List<SeenWaGroup> = emptyList(),
    val quietMode: QuietMode = QuietMode.OFF,
    val quietStartMinute: Int = 22 * 60,
    val quietEndMinute: Int = 7 * 60,
    val allowlistEnabled: Boolean = false,
    val blocklistEnabled: Boolean = false,
    val groupAllowEnabled: Boolean = false,
    val groupBlockEnabled: Boolean = false,
    val keywords: List<String> = emptyList(),
    val businessEntries: List<SavedContact> = emptyList(),
    val allowContacts: List<SavedContact> = emptyList(),
    val blockContacts: List<SavedContact> = emptyList(),
    val allowGroupIds: List<Long> = emptyList(),
    val blockGroupIds: List<Long> = emptyList(),
)

data class ContactBook(
    val names: Set<String> = emptySet(),
    val numberKeys: Set<String> = emptySet(),
    val nameByKey: Map<String, String> = emptyMap(),
    val groupsByName: Map<String, Set<Long>> = emptyMap(),
    val groupsByKey: Map<String, Set<Long>> = emptyMap(),
    val canRead: Boolean = false,
)

data class Incoming(
    val source: Source,
    val fromRaw: String,
    val title: String,
    val text: String,
    val packageName: String? = null,
    val waKind: WaKind = WaKind.NOT_WHATSAPP,
    val senderNames: List<String> = emptyList(),
    val senderNumbers: List<String> = emptyList(),
    val groupName: String? = null,
    val atEpochMs: Long,
)

data class Decision(
    val forward: Boolean,
    val reason: HoldReason?,
    val categories: Set<Category>,
)
