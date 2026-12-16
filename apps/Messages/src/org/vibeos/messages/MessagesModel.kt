/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

/** Who is writing: a human person, or an automated sender (shortcodes / alphanumeric IDs). */
enum class SenderKind {
    Person,
    Machine,
}

/** Honest delivery state for an outgoing message. */
enum class DeliveryState {
    /** Held on-device because flight mode is on or there is no cellular connection. */
    WaitingForConnection,
    /** Handed to the radio, awaiting carrier confirmation. */
    Sending,
    /** Accepted by the carrier. */
    Sent,
    /** Carrier delivery report received. */
    Delivered,
    /** Read timestamp available (where supplied). */
    Read,
    /** Carrier or radio reported send failure. */
    Failed,
}

/** Whether a chat message is stored as SMS or MMS in TelephonyProvider. */
enum class MessageProtocol {
    Sms,
    Mms,
}

/** An attachment carried by an incoming or outgoing MMS message. */
data class MessageAttachment(
    val id: String,
    val contentUri: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long = -1L,
) {
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)
    val isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)
    val isAudio: Boolean get() = mimeType.startsWith("audio/", ignoreCase = true)
}

/** A single SMS or MMS message inside a conversation thread. */
data class ChatMessage(
    val id: Long,
    val threadId: Long,
    val address: String,
    val text: String,
    val timestampMillis: Long,
    val isMine: Boolean,
    val isRead: Boolean = true,
    val protocol: MessageProtocol = MessageProtocol.Sms,
    val deliveryState: DeliveryState? = null,
    val statusTimeMillis: Long? = null,
    val attachments: List<MessageAttachment> = emptyList(),
)

/** A conversation thread shown in the Messages list or Deleted list. */
data class MessageThread(
    val threadId: Long,
    val address: String,
    val displayName: String,
    val senderKind: SenderKind,
    val messages: List<ChatMessage>,
    val unread: Boolean = false,
    val contactLookupUri: String? = null,
    val deletedAtMillis: Long? = null,
) {
    val lastMessage: ChatMessage? get() = messages.lastOrNull()
    val lastTimestampMillis: Long get() = lastMessage?.timestampMillis ?: deletedAtMillis ?: 0L
}

/** A selectable person from ContactsContract for starting a new message. */
data class ContactEntry(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val label: String? = null,
    val lookupUri: String? = null,
)

/** Day-grouped section of threads ("Today", "Yesterday", "This week", "Earlier"). */
data class ThreadSection(
    val title: String,
    val threads: List<MessageThread>,
)

/** Parsed recipient(s) and optional initial message body from an sms:/smsto:/mms: URI. */
data class ParsedSmsIntent(
    val recipients: List<String>,
    val body: String? = null,
)
