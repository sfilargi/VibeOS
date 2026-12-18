// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Pure logic for stock OxygenOS RAM Expansion (`RamExpandUtils` /
//! `RamInfoPreferenceController`), ported 1:1 from `RamExpandCore.java` with no
//! Android runtime dependencies so host tests verify this crate directly.

#![forbid(unsafe_code)]

/// Stock toggle property (`"true"` or `"false"`).
pub const PROP_NANDSWAP: &str = "persist.sys.oplus.nandswap";
/// Stock comma-separated RAM expansion sizes in GiB (e.g. `"4,8,12"`).
pub const PROP_NANDSWAP_CFG: &str = "persist.sys.oplus.nandswap.cfg";
/// Stock active-on-current-boot condition property (`"true"` when active).
pub const PROP_NANDSWAP_CONDITION: &str = "persist.sys.oplus.nandswap.condition";
/// Stock selected expansion option index (`"0"`, `"1"`, `"2"`).
pub const PROP_NANDSWAP_LVL: &str = "persist.sys.oplus.nandswap.lvl";
/// Stock minimum free `/data` storage required in GiB (e.g. `"19"`).
pub const PROP_NANDSWAP_STORAGE_MIN: &str = "persist.sys.oplus.nandswap.storage.min";
/// Stock configured swap size in GiB.
pub const PROP_NANDSWAP_SWAPSIZE: &str = "persist.sys.oplus.nandswap.swapsize";
/// Stock currently active swap size on this boot in GiB.
pub const PROP_NANDSWAP_SWAPSIZE_CURR: &str = "persist.sys.oplus.nandswap.swapsize.curr";

/// Number of bytes in one GiB (`1024^3`).
pub const BYTES_PER_GIB: i64 = 1_073_741_824;

/// Matches Java `String.trim()`, stripping leading and trailing code points `<= '\u{0020}'`.
fn trim_java(s: &str) -> &str {
    s.trim_matches(|c: char| c <= '\u{0020}')
}

/// Parses a non-negative 32-bit decimal integer after Java-style trimming,
/// returning `fallback` on `None`, empty, malformed, negative, or out-of-range inputs.
fn parse_non_negative_int(raw: Option<&str>, fallback: i32) -> i32 {
    let Some(s) = raw.map(trim_java).filter(|s| !s.is_empty()) else {
        return fallback;
    };
    match s.parse::<i32>() {
        Ok(v) if v >= 0 => v,
        _ => fallback,
    }
}

/// Parses `persist.sys.oplus.nandswap.cfg` (e.g. `"4,8,12"`).
///
/// Returns an empty vector if fewer than two positive integer options are present.
pub fn parse_expand_options(cfg_prop: Option<&str>) -> Vec<i32> {
    let Some(cfg) = cfg_prop.filter(|s| !s.is_empty()) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for raw in cfg.split(',') {
        let s = trim_java(raw);
        if s.is_empty() {
            continue;
        }
        // Skip malformed or non-positive tokens, matching stock RamExpandUtils.getExpandList().
        if let Ok(v) = s.parse::<i32>() {
            if v > 0 {
                out.push(v);
            }
        }
    }
    if out.len() > 1 { out } else { Vec::new() }
}

/// Matches stock `RamExpandUtils.isSupportRamExpand()`.
pub fn is_support_ram_expand(cfg_prop: Option<&str>) -> bool {
    parse_expand_options(cfg_prop).len() > 1
}

/// Matches stock `RamExpandUtils.getExpandCurr()`.
pub fn get_expand_curr(condition_prop: Option<&str>, swapsize_curr_prop: Option<&str>) -> i32 {
    if condition_prop != Some("true") {
        return 0;
    }
    parse_non_negative_int(swapsize_curr_prop, 0)
}

/// Matches stock `RamExpandUtils.getExpandLvl()`.
pub fn get_expand_lvl(lvl_prop: Option<&str>, option_count: i32) -> i32 {
    let lvl = parse_non_negative_int(lvl_prop, 0);
    if option_count <= 0 {
        return 0;
    }
    lvl.min(option_count - 1)
}

/// Matches stock `RamExpandUtils.getEffectiveExpandlvl()`.
pub fn get_effective_expand_lvl(cfg_prop: Option<&str>, swapsize_prop: Option<&str>) -> i32 {
    let options = parse_expand_options(cfg_prop);
    if options.is_empty() {
        return 0;
    }
    let swapsize = parse_non_negative_int(swapsize_prop, -1);
    options
        .iter()
        .position(|&v| v == swapsize)
        .and_then(|idx| i32::try_from(idx).ok())
        .unwrap_or(0)
}

/// Matches stock `RamExpandUtils.isDataDirectoryEnough()`.
pub fn is_data_directory_enough(storage_min_prop: Option<&str>, available_bytes: i64) -> bool {
    let Some(s) = storage_min_prop.map(trim_java).filter(|s| !s.is_empty()) else {
        return false;
    };
    let Ok(min_gb) = s.parse::<i64>() else {
        return false;
    };
    if min_gb <= 0 || min_gb > i64::MAX / BYTES_PER_GIB {
        return false;
    }
    min_gb
        .checked_mul(BYTES_PER_GIB)
        .is_some_and(|needed| needed <= available_bytes)
}

/// Matches stock `RamExpandUtils.isRamExpandUserSetIneffective()`: returns `true` when
/// the user's pending enabled/level setting differs from the currently active boot size.
pub fn is_user_set_ineffective(
    checked: bool,
    selected_lvl: i32,
    cfg_prop: Option<&str>,
    condition_prop: Option<&str>,
    swapsize_curr_prop: Option<&str>,
) -> bool {
    let expand_curr = get_expand_curr(condition_prop, swapsize_curr_prop);
    let mut desired_gb = 0;
    if checked {
        let options = parse_expand_options(cfg_prop);
        if let Ok(idx) = usize::try_from(selected_lvl) {
            if let Some(&gb) = options.get(idx) {
                desired_gb = gb;
            }
        }
    }
    expand_curr != desired_gb
}

/// Maps kernel `totalMem` bytes to marketed RAM capacity in GiB.
pub fn classify_physical_ram_gb(total_mem_bytes: i64) -> i32 {
    if total_mem_bytes <= 0 {
        return 0;
    }
    let kib = total_mem_bytes / 1024;
    if kib <= 3_145_728 {
        return 3;
    }
    if kib <= 4_194_304 {
        return 4;
    }
    if kib <= 6_291_456 {
        return 6;
    }
    if kib <= 8_388_608 {
        return 8;
    }
    if kib <= 12_582_912 {
        return 12;
    }
    if kib <= 16_777_216 {
        return 16;
    }
    24
}

/// Formats the About phone > RAM summary string matching stock `RamInfoPreferenceController`.
pub fn format_about_phone_summary(physical_ram_gb: i32, expand_curr_gb: i32) -> String {
    if physical_ram_gb <= 0 {
        return String::new();
    }
    if expand_curr_gb > 0 {
        return format!("{physical_ram_gb} GB + {expand_curr_gb} GB");
    }
    format!("{physical_ram_gb} GB")
}

#[cfg(test)]
mod tests {
    use super::*;

    // 1:1 port of RamExpandCoreTest.parsesStockExpandOptions
    #[test]
    fn parses_stock_expand_options() {
        assert_eq!(vec![4, 8, 12], parse_expand_options(Some("4,8,12")));
        assert!(is_support_ram_expand(Some("4,8,12")));
        assert!(!is_support_ram_expand(Some("4")));
        assert!(!is_support_ram_expand(Some("")));
        assert!(!is_support_ram_expand(None));
    }

    // 1:1 port of RamExpandCoreTest.expandCurrRespectsConditionProperty
    #[test]
    fn expand_curr_respects_condition_property() {
        assert_eq!(12, get_expand_curr(Some("true"), Some("12")));
        assert_eq!(0, get_expand_curr(Some("false"), Some("12")));
        assert_eq!(0, get_expand_curr(Some("true"), Some("0")));
        assert_eq!(0, get_expand_curr(Some("true"), Some("bad")));
    }

    // 1:1 port of RamExpandCoreTest.effectiveExpandLvlMatchesSwapsizeIndex
    #[test]
    fn effective_expand_lvl_matches_swapsize_index() {
        assert_eq!(0, get_effective_expand_lvl(Some("4,8,12"), Some("4")));
        assert_eq!(1, get_effective_expand_lvl(Some("4,8,12"), Some("8")));
        assert_eq!(2, get_effective_expand_lvl(Some("4,8,12"), Some("12")));
        assert_eq!(0, get_effective_expand_lvl(Some("4,8,12"), Some("0")));
    }

    // 1:1 port of RamExpandCoreTest.storageThresholdMatchesStock19GiB
    #[test]
    fn storage_threshold_matches_stock_19_gib() {
        let gib = BYTES_PER_GIB;
        assert!(is_data_directory_enough(Some("19"), 19 * gib));
        assert!(is_data_directory_enough(Some("19"), 100 * gib));
        assert!(!is_data_directory_enough(Some("19"), 19 * gib - 1));
        assert!(!is_data_directory_enough(Some(""), 100 * gib));
        // Overflow guard: huge storage.min must not wrap around to negative and pass.
        let overflow_min = (i64::MAX / gib + 1).to_string();
        assert!(!is_data_directory_enough(Some(&overflow_min), 100 * gib));
        let max_min = i64::MAX.to_string();
        assert!(!is_data_directory_enough(Some(&max_min), 100 * gib));
    }

    // 1:1 port of RamExpandCoreTest.pendingChangeDetectionMatchesStock
    #[test]
    fn pending_change_detection_matches_stock() {
        // Active 12 GB, user keeps enabled + lvl 2 (12 GB) -> no reboot needed.
        assert!(!is_user_set_ineffective(
            true,
            2,
            Some("4,8,12"),
            Some("true"),
            Some("12"),
        ));
        // Active 12 GB, user switches to lvl 1 (8 GB) -> reboot needed.
        assert!(is_user_set_ineffective(
            true,
            1,
            Some("4,8,12"),
            Some("true"),
            Some("12"),
        ));
        // Active 12 GB, user toggles off -> reboot needed.
        assert!(is_user_set_ineffective(
            false,
            2,
            Some("4,8,12"),
            Some("true"),
            Some("12"),
        ));
        // Active 0 GB (off), user toggles off -> no reboot needed.
        assert!(!is_user_set_ineffective(
            false,
            2,
            Some("4,8,12"),
            Some("false"),
            Some("0"),
        ));
        // Active 0 GB (off), user toggles on lvl 0 (4 GB) -> reboot needed.
        assert!(is_user_set_ineffective(
            true,
            0,
            Some("4,8,12"),
            Some("false"),
            Some("0"),
        ));
    }

    // 1:1 port of RamExpandCoreTest.physicalRamTierAndSummaryFormat
    #[test]
    fn physical_ram_tier_and_summary_format() {
        assert_eq!(12, classify_physical_ram_gb(11_700_000 * 1024));
        assert_eq!(16, classify_physical_ram_gb(15_800_000 * 1024));
        assert_eq!("12 GB + 12 GB", format_about_phone_summary(12, 12));
        assert_eq!("16 GB + 8 GB", format_about_phone_summary(16, 8));
        assert_eq!("16 GB", format_about_phone_summary(16, 0));
    }

    // Additional JNI-free API & edge-case tests verifying exact Java parity.
    #[test]
    fn property_constants_match_stock() {
        assert_eq!("persist.sys.oplus.nandswap", PROP_NANDSWAP);
        assert_eq!("persist.sys.oplus.nandswap.cfg", PROP_NANDSWAP_CFG);
        assert_eq!(
            "persist.sys.oplus.nandswap.condition",
            PROP_NANDSWAP_CONDITION
        );
        assert_eq!("persist.sys.oplus.nandswap.lvl", PROP_NANDSWAP_LVL);
        assert_eq!(
            "persist.sys.oplus.nandswap.storage.min",
            PROP_NANDSWAP_STORAGE_MIN
        );
        assert_eq!(
            "persist.sys.oplus.nandswap.swapsize",
            PROP_NANDSWAP_SWAPSIZE
        );
        assert_eq!(
            "persist.sys.oplus.nandswap.swapsize.curr",
            PROP_NANDSWAP_SWAPSIZE_CURR
        );
        assert_eq!(1_073_741_824, BYTES_PER_GIB);
    }

    #[test]
    fn parse_expand_options_edge_cases() {
        assert_eq!(vec![4, 8, 12], parse_expand_options(Some(" 4 , 8 , 12 ")));
        assert_eq!(
            vec![4, 12],
            parse_expand_options(Some("4,bad,0,-8,999999999999,12"))
        );
        assert!(parse_expand_options(Some("4,")).is_empty());
        assert!(parse_expand_options(Some(",")).is_empty());
        assert!(parse_expand_options(Some("0,0")).is_empty());
        assert!(parse_expand_options(Some("4,bad")).is_empty());
        assert_eq!(vec![4, 8], parse_expand_options(Some(",4,8,")));
        // Java String.trim() strips ASCII control chars <= 0x20, not U+00A0.
        assert_eq!(vec![4, 8], parse_expand_options(Some("\x014\t,\n8\r")));
        assert!(parse_expand_options(Some("\u{00A0}4,8")).is_empty());
    }

    #[test]
    fn get_expand_lvl_clamps_and_handles_invalid() {
        assert_eq!(0, get_expand_lvl(Some("0"), 3));
        assert_eq!(2, get_expand_lvl(Some("2"), 3));
        assert_eq!(2, get_expand_lvl(Some("99"), 3));
        assert_eq!(0, get_expand_lvl(Some("-1"), 3));
        assert_eq!(0, get_expand_lvl(Some("bad"), 3));
        assert_eq!(0, get_expand_lvl(None, 3));
        assert_eq!(0, get_expand_lvl(Some("2"), 0));
        assert_eq!(0, get_expand_lvl(Some("2"), -5));
        assert_eq!(1, get_expand_lvl(Some(" 1 "), 3));
    }

    #[test]
    fn get_expand_curr_and_effective_lvl_edge_cases() {
        assert_eq!(0, get_expand_curr(None, Some("12")));
        assert_eq!(0, get_expand_curr(Some(" true "), Some("12")));
        assert_eq!(0, get_expand_curr(Some("TRUE"), Some("12")));
        assert_eq!(0, get_expand_curr(Some("true"), None));
        assert_eq!(0, get_expand_curr(Some("true"), Some("-4")));
        assert_eq!(8, get_expand_curr(Some("true"), Some(" 8 ")));

        assert_eq!(0, get_effective_expand_lvl(None, Some("8")));
        assert_eq!(0, get_effective_expand_lvl(Some("4"), Some("4")));
        assert_eq!(0, get_effective_expand_lvl(Some("4,8,12"), None));
        assert_eq!(0, get_effective_expand_lvl(Some("4,8,12"), Some("bad")));
        assert_eq!(0, get_effective_expand_lvl(Some("4,8,12"), Some("-8")));
    }

    #[test]
    fn storage_threshold_edge_cases() {
        let gib = BYTES_PER_GIB;
        assert!(!is_data_directory_enough(None, 100 * gib));
        assert!(!is_data_directory_enough(Some("   "), 100 * gib));
        assert!(!is_data_directory_enough(Some("bad"), 100 * gib));
        assert!(!is_data_directory_enough(Some("0"), 100 * gib));
        assert!(!is_data_directory_enough(Some("-1"), 100 * gib));
        assert!(is_data_directory_enough(Some(" 19 "), 19 * gib));
        assert!(!is_data_directory_enough(Some("19"), -1));
    }

    #[test]
    fn pending_change_detection_edge_cases() {
        // Out-of-range selected_lvl -> desired_gb = 0.
        assert!(is_user_set_ineffective(
            true,
            -1,
            Some("4,8,12"),
            Some("true"),
            Some("12"),
        ));
        assert!(!is_user_set_ineffective(
            true,
            99,
            Some("4,8,12"),
            Some("false"),
            Some("0"),
        ));
        assert!(!is_user_set_ineffective(true, 0, None, None, None));
    }

    #[test]
    fn classify_physical_ram_all_tiers_and_boundaries() {
        assert_eq!(0, classify_physical_ram_gb(-1));
        assert_eq!(0, classify_physical_ram_gb(0));
        assert_eq!(3, classify_physical_ram_gb(1));
        assert_eq!(3, classify_physical_ram_gb(3_145_728 * 1024));
        assert_eq!(4, classify_physical_ram_gb(3_145_729 * 1024));
        assert_eq!(4, classify_physical_ram_gb(4_194_304 * 1024));
        assert_eq!(6, classify_physical_ram_gb(4_194_305 * 1024));
        assert_eq!(6, classify_physical_ram_gb(6_291_456 * 1024));
        assert_eq!(8, classify_physical_ram_gb(6_291_457 * 1024));
        assert_eq!(8, classify_physical_ram_gb(8_388_608 * 1024));
        assert_eq!(12, classify_physical_ram_gb(8_388_609 * 1024));
        assert_eq!(12, classify_physical_ram_gb(12_582_912 * 1024));
        assert_eq!(16, classify_physical_ram_gb(12_582_913 * 1024));
        assert_eq!(16, classify_physical_ram_gb(16_777_216 * 1024));
        assert_eq!(24, classify_physical_ram_gb(16_777_217 * 1024));
    }

    #[test]
    fn format_about_phone_summary_edge_cases() {
        assert_eq!("", format_about_phone_summary(0, 12));
        assert_eq!("", format_about_phone_summary(-4, 12));
        assert_eq!("12 GB", format_about_phone_summary(12, -4));
    }
}
