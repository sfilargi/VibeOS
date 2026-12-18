// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Thin JNI bridge exposing `vibeos_extcamcmd_core` to
//! `org.vibeos.camera.ExtCamCmdNative`.
//!
//! Follows the AOSP `rust_ffi_shared` + `libjni` pattern from
//! `packages/modules/NpuManager/service/jni/com_android_server_npumanager_NpuAllocator.rs`
//! and `packages/modules/Bluetooth/system/rust/src/le_audio/broadcast_sink/jni.rs`.

use jni::errors::{Result, ThrowRuntimeExAndDefault};
use jni::objects::{JByteArray, JClass, JIntArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlong};
use jni::{Env, EnvUnowned};

fn jstring_to_option(env: &Env<'_>, value: &JString<'_>) -> Result<Option<String>> {
    if value.is_null() {
        return Ok(None);
    }
    Ok(Some(value.try_to_string(env)?))
}

fn slice_to_jint_array<'local>(env: &mut Env<'local>, values: &[i32]) -> Result<JIntArray<'local>> {
    let array = JIntArray::new(env, values.len())?;
    if !values.is_empty() {
        array.set_region(env, 0, values)?;
    }
    Ok(array)
}

fn option_slice_to_jint_array<'local>(
    env: &mut Env<'local>,
    values: Option<&[i32]>,
) -> Result<JIntArray<'local>> {
    match values {
        Some(slice) => slice_to_jint_array(env, slice),
        None => Ok(JIntArray::default()),
    }
}

/// JNI implementation of `ExtCamCmdNative.nativeParseSupportMaskString(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_nativeParseSupportMaskString<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw_value: JString<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let raw = jstring_to_option(env, &raw_value)?;
        Ok(vibeos_extcamcmd_core::parse_support_mask_str(
            raw.as_deref(),
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `ExtCamCmdNative.nativeParseSupportMaskBytes(byte[])`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_nativeParseSupportMaskBytes<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw_bytes: JByteArray<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        if raw_bytes.is_null() {
            return Ok(vibeos_extcamcmd_core::parse_support_mask_bytes(None));
        }
        let len = raw_bytes.len(env)?;
        if len == 0 {
            return Ok(vibeos_extcamcmd_core::parse_support_mask_bytes(Some(&[])));
        }
        let mut first = [0i8; 1];
        raw_bytes.get_region(env, 0, &mut first)?;
        Ok(vibeos_extcamcmd_core::parse_support_mask_bytes(Some(&[
            first[0] as u8,
        ])))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `ExtCamCmdNative.isCmdSupported(int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_isCmdSupported<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    support_mask: jint,
    one_based_bit: jint,
) -> jboolean {
    vibeos_extcamcmd_core::is_cmd_supported(support_mask, one_based_bit)
}

/// JNI implementation of `ExtCamCmdNative.effectivePreCollectCount(int, int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_effectivePreCollectCount<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    multi_frame_count: jint,
    pre_collect_count: jint,
    feature_type: jint,
) -> jint {
    vibeos_extcamcmd_core::effective_pre_collect_count(
        multi_frame_count,
        pre_collect_count,
        feature_type,
    )
}

/// JNI implementation of `ExtCamCmdNative.buildPreOpenPayload(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_buildPreOpenPayload<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    launch_mode: jint,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let payload = vibeos_extcamcmd_core::build_pre_open_payload(launch_mode);
        slice_to_jint_array(env, &payload)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `ExtCamCmdNative.buildIoPriorityPayload(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_buildIoPriorityPayload<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    pid: jint,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let payload = vibeos_extcamcmd_core::build_io_priority_payload(pid);
        option_slice_to_jint_array(env, payload.as_ref().map(|a| a.as_slice()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `ExtCamCmdNative.buildUiEventPayload(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_buildUiEventPayload<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ui_event_ordinal: jint,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let payload = vibeos_extcamcmd_core::build_ui_event_payload(ui_event_ordinal);
        option_slice_to_jint_array(env, payload.as_ref().map(|a| a.as_slice()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `ExtCamCmdNative.buildUiEventZoomPayload(int, float)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_buildUiEventZoomPayload<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ui_event_ordinal: jint,
    zoom_ratio: jfloat,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let payload =
            vibeos_extcamcmd_core::build_ui_event_zoom_payload(ui_event_ordinal, zoom_ratio);
        option_slice_to_jint_array(env, payload.as_ref().map(|a| a.as_slice()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of
/// `ExtCamCmdNative.nativeBuildPreEvListPayload(int, int, int[], int, int, int, int, long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_org_vibeos_camera_ExtCamCmdNative_nativeBuildPreEvListPayload<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    multi_frame_count: jint,
    pre_collect_count: jint,
    capture_ev_list: JIntArray<'local>,
    livephoto_enable: jint,
    feature_type: jint,
    bracket_mode: jint,
    need_flash: jint,
    identity: jlong,
    preview_timestamp_ns: jlong,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let ev_list = if capture_ev_list.is_null() {
            None
        } else {
            let len = capture_ev_list.len(env)?;
            let mut buf = vec![0i32; len];
            if !buf.is_empty() {
                capture_ev_list.get_region(env, 0, &mut buf)?;
            }
            Some(buf)
        };
        let payload = vibeos_extcamcmd_core::build_pre_ev_list_payload_fields(
            multi_frame_count,
            pre_collect_count,
            ev_list.as_deref(),
            livephoto_enable,
            feature_type,
            bracket_mode,
            need_flash,
            identity,
            preview_timestamp_ns,
        );
        option_slice_to_jint_array(env, payload.as_deref())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
