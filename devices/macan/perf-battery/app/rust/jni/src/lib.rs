// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Thin JNI bridge exposing `vibeos_ramexpand_core` to
//! `org.vibeos.macan.ramexpand.RamExpandNative`.
//!
//! Follows the AOSP `rust_ffi_shared` + `libjni` pattern from
//! `packages/modules/NpuManager/service/jni/com_android_server_npumanager_NpuAllocator.rs`
//! and `packages/modules/Bluetooth/system/rust/src/le_audio/broadcast_sink/jni.rs`.

use jni::errors::{Result, ThrowRuntimeExAndDefault};
use jni::objects::{JClass, JIntArray, JString};
use jni::sys::{jboolean, jint, jlong};
use jni::{Env, EnvUnowned};

fn jstring_to_option(env: &Env<'_>, value: &JString<'_>) -> Result<Option<String>> {
    if value.is_null() {
        return Ok(None);
    }
    Ok(Some(value.try_to_string(env)?))
}

/// JNI implementation of `RamExpandNative.nativeParseExpandOptions(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_nativeParseExpandOptions<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cfg_prop: JString<'local>,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let cfg = jstring_to_option(env, &cfg_prop)?;
        let options = vibeos_ramexpand_core::parse_expand_options(cfg.as_deref());
        let array = JIntArray::new(env, options.len())?;
        if !options.is_empty() {
            array.set_region(env, 0, &options)?;
        }
        Ok(array)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.isSupportRamExpand(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_isSupportRamExpand<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cfg_prop: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let cfg = jstring_to_option(env, &cfg_prop)?;
        Ok(vibeos_ramexpand_core::is_support_ram_expand(cfg.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.getExpandCurr(String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_getExpandCurr<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    condition_prop: JString<'local>,
    swapsize_curr_prop: JString<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let condition = jstring_to_option(env, &condition_prop)?;
        let swapsize_curr = jstring_to_option(env, &swapsize_curr_prop)?;
        Ok(vibeos_ramexpand_core::get_expand_curr(
            condition.as_deref(),
            swapsize_curr.as_deref(),
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.getExpandLvl(String, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_getExpandLvl<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    lvl_prop: JString<'local>,
    option_count: jint,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let lvl = jstring_to_option(env, &lvl_prop)?;
        Ok(vibeos_ramexpand_core::get_expand_lvl(
            lvl.as_deref(),
            option_count,
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.getEffectiveExpandLvl(String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_getEffectiveExpandLvl<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cfg_prop: JString<'local>,
    swapsize_prop: JString<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let cfg = jstring_to_option(env, &cfg_prop)?;
        let swapsize = jstring_to_option(env, &swapsize_prop)?;
        Ok(vibeos_ramexpand_core::get_effective_expand_lvl(
            cfg.as_deref(),
            swapsize.as_deref(),
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.isDataDirectoryEnough(String, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_isDataDirectoryEnough<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    storage_min_prop: JString<'local>,
    available_bytes: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let storage_min = jstring_to_option(env, &storage_min_prop)?;
        Ok(vibeos_ramexpand_core::is_data_directory_enough(
            storage_min.as_deref(),
            available_bytes,
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of
/// `RamExpandNative.isUserSetIneffective(boolean, int, String, String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_isUserSetIneffective<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    checked: jboolean,
    selected_lvl: jint,
    cfg_prop: JString<'local>,
    condition_prop: JString<'local>,
    swapsize_curr_prop: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let cfg = jstring_to_option(env, &cfg_prop)?;
        let condition = jstring_to_option(env, &condition_prop)?;
        let swapsize_curr = jstring_to_option(env, &swapsize_curr_prop)?;
        Ok(vibeos_ramexpand_core::is_user_set_ineffective(
            checked,
            selected_lvl,
            cfg.as_deref(),
            condition.as_deref(),
            swapsize_curr.as_deref(),
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `RamExpandNative.classifyPhysicalRamGb(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_classifyPhysicalRamGb<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    total_mem_bytes: jlong,
) -> jint {
    vibeos_ramexpand_core::classify_physical_ram_gb(total_mem_bytes)
}

/// JNI implementation of `RamExpandNative.formatAboutPhoneSummary(int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_ramexpand_RamExpandNative_formatAboutPhoneSummary<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    physical_ram_gb: jint,
    expand_curr_gb: jint,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let summary =
            vibeos_ramexpand_core::format_about_phone_summary(physical_ram_gb, expand_curr_gb);
        JString::from_str(env, &summary)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
