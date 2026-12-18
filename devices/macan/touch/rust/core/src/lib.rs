// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure Rust core logic for `VibeOSMacanTouch` (OnePlus 15R / macan).
//!
//! Ported 1:1 from `GestureLogic.java`, `DrawnGestureLogic.java`, `TouchParamConfig.java`, and
//! `TouchNodeLogic.java` with no Android runtime dependencies so host tests verify this crate
//! directly.

#![forbid(unsafe_code)]

pub mod drawn_gesture;
pub mod gesture;
pub mod touch_node;
pub mod touch_param_config;

/// Matches Java `String.trim()`, stripping leading and trailing code points `<= '\u{0020}'`.
pub(crate) fn trim_java(s: &str) -> &str {
    s.trim_matches(|c: char| c <= '\u{0020}')
}
