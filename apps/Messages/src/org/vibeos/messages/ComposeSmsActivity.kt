/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

/**
 * ROLE_SMS required component #4: handles `ACTION_SENDTO` and `ACTION_VIEW` for
 * `sms:`, `smsto:`, `mms:`, and `mmsto:` URIs by hosting [MessagesActivity] directly.
 */
class ComposeSmsActivity : MessagesActivity()
