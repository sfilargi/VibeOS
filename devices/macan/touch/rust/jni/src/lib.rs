// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Thin JNI bridge exposing `vibeos_touch_core` to `org.vibeos.macan.touch.TouchNative`.
//!
//! Follows AOSP Rust JNI patterns:
//! - `packages/modules/NpuManager/service/jni/com_android_server_npumanager_NpuAllocator.rs`
//!   (`EnvUnowned`, `#[unsafe(no_mangle)]`, `extern "system"`)
//! - `packages/modules/Bluetooth/system/rust/src/le_audio/broadcast_sink/jni.rs`
//!   (`EnvUnowned::with_env(...).resolve::<ThrowRuntimeExAndDefault>()`)
//! - `packages/modules/DnsResolver/rust/src/doh/ffi.rs` and
//!   `packages/modules/Uwb/indev_uwb_adaptation/jni/src/api.rs`
//!   (`Box::into_raw(Box::new(Mutex::new(T))) as jlong` + explicit `Box::from_raw` destroy)

use std::sync::Mutex;

use jni::errors::{Error, Result, ThrowRuntimeExAndDefault};
use jni::objects::{JBooleanArray, JClass, JIntArray, JObjectArray, JString};
use jni::strings::JNIString;
use jni::sys::{jboolean, jfloat, jint, jlong};
use jni::{Env, EnvUnowned, jni_str};

use vibeos_touch_core::drawn_gesture::{self, ActionKind, ActionSpec, GestureConfig};
use vibeos_touch_core::gesture::{
    self, LiftToWakeStateMachine, SingleTapSynthesizer, TiltSensorInfo,
};
use vibeos_touch_core::touch_node;
use vibeos_touch_core::touch_param_config::TouchParamConfig;

fn jstring_to_option(env: &Env<'_>, value: &JString<'_>) -> Result<Option<String>> {
    if value.is_null() {
        return Ok(None);
    }
    Ok(Some(value.try_to_string(env)?))
}

fn option_to_jstring<'local>(
    env: &mut Env<'local>,
    value: Option<&str>,
) -> Result<JString<'local>> {
    match value {
        Some(s) => JString::from_str(env, s),
        None => Ok(JString::null()),
    }
}

fn action_spec_to_jstring_array<'local>(
    env: &mut Env<'local>,
    spec: &ActionSpec,
) -> Result<JObjectArray<'local, JString<'local>>> {
    let arr = JObjectArray::<JString>::new(env, 3, JString::null())?;
    let kind_str = JString::from_str(env, (spec.kind as i32).to_string())?;
    let arg1 = JString::from_str(env, &spec.arg1)?;
    let arg2 = JString::from_str(env, &spec.arg2)?;
    arr.set_element(env, 0, &kind_str)?;
    arr.set_element(env, 1, &arg1)?;
    arr.set_element(env, 2, &arg2)?;
    Ok(arr)
}

fn vec_to_jstring_array<'local>(
    env: &mut Env<'local>,
    items: &[String],
) -> Result<JObjectArray<'local, JString<'local>>> {
    let arr = JObjectArray::<JString>::new(env, items.len(), JString::null())?;
    for (i, item) in items.iter().enumerate() {
        let s = JString::from_str(env, item)?;
        arr.set_element(env, i, &s)?;
    }
    Ok(arr)
}

fn jstring_array_to_vec(
    env: &mut Env<'_>,
    arr: &JObjectArray<'_, JString<'_>>,
) -> Result<Option<Vec<Option<String>>>> {
    if arr.is_null() {
        return Ok(None);
    }
    let len = arr.len(env)?;
    let mut out = Vec::with_capacity(len);
    for i in 0..len {
        let elem = arr.get_element(env, i)?;
        out.push(jstring_to_option(env, &elem)?);
    }
    Ok(Some(out))
}

fn read_tilt_sensor_infos(
    env: &mut Env<'_>,
    present_arr: &JBooleanArray<'_>,
    types_arr: &JIntArray<'_>,
    string_types_arr: &JObjectArray<'_, JString<'_>>,
    names_arr: &JObjectArray<'_, JString<'_>>,
    wake_ups_arr: &JBooleanArray<'_>,
    reporting_modes_arr: &JIntArray<'_>,
) -> Result<Option<Vec<Option<TiltSensorInfo>>>> {
    if present_arr.is_null() {
        return Ok(None);
    }
    let len = present_arr.len(env)?;
    let mut present = vec![false; len];
    let mut types = vec![0_i32; len];
    let mut wake_ups = vec![false; len];
    let mut modes = vec![0_i32; len];
    if len > 0 {
        present_arr.get_region(env, 0, &mut present)?;
        types_arr.get_region(env, 0, &mut types)?;
        wake_ups_arr.get_region(env, 0, &mut wake_ups)?;
        reporting_modes_arr.get_region(env, 0, &mut modes)?;
    }
    let mut out = Vec::with_capacity(len);
    for i in 0..len {
        if !present[i] {
            out.push(None);
            continue;
        }
        let st_obj = string_types_arr.get_element(env, i)?;
        let nm_obj = names_arr.get_element(env, i)?;
        let string_type = jstring_to_option(env, &st_obj)?;
        let name = jstring_to_option(env, &nm_obj)?;
        out.push(Some(TiltSensorInfo {
            sensor_type: types[i],
            string_type,
            name,
            wake_up: wake_ups[i],
            reporting_mode: modes[i],
        }));
    }
    Ok(Some(out))
}

fn box_into_handle<T>(value: T) -> jlong {
    Box::into_raw(Box::new(Mutex::new(value))) as jlong
}

/// # Safety
/// `handle` must be 0 or a live handle previously returned by `box_into_handle::<T>` and not yet
/// passed to `destroy_handle::<T>`.
unsafe fn with_handle<T, R>(
    env: &mut Env<'_>,
    handle: jlong,
    f: impl FnOnce(&mut T) -> R,
) -> Result<R> {
    if handle == 0 {
        let _ = env.throw_new(
            jni_str!("java/lang/IllegalStateException"),
            jni_str!("native handle is null or already closed"),
        );
        return Err(Error::JavaException);
    }
    // SAFETY: Caller guarantees `handle` is a valid pointer returned by `box_into_handle::<T>`
    // and not yet freed by `destroy_handle::<T>`.
    let mutex = unsafe { &*(handle as *const Mutex<T>) };
    let mut guard = mutex.lock().unwrap_or_else(|e| e.into_inner());
    Ok(f(&mut guard))
}

/// # Safety
/// `handle` must be 0 or a live handle previously returned by `box_into_handle::<T>` and not yet
/// freed. It must never be dereferenced again after this call.
unsafe fn destroy_handle<T>(handle: jlong) {
    if handle != 0 {
        // SAFETY: Caller guarantees `handle` was allocated by `box_into_handle::<T>` and is freed
        // at most once.
        drop(unsafe { Box::from_raw(handle as *mut Mutex<T>) });
    }
}

// ============================================================================
// TouchNodeLogic JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.edgeImeShowingCommand(boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_edgeImeShowingCommand<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    visible: jboolean,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        JString::from_str(env, touch_node::edge_ime_showing_command(visible))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.panelDirectionForRotation(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_panelDirectionForRotation<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    rotation: jint,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        option_to_jstring(env, touch_node::panel_direction_for_rotation(rotation))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.smartTouchEncode(boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_smartTouchEncode<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    bag: jboolean,
    membrane: jboolean,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        JString::from_str(env, touch_node::smart_touch_encode(bag, membrane))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.isValidSmartTouchBits(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isValidSmartTouchBits<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let s = jstring_to_option(env, &raw)?;
        Ok(touch_node::is_valid_smart_touch_bits(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.smartTouchBagEnabled(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_smartTouchBagEnabled<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let s = jstring_to_option(env, &raw)?;
        Ok(touch_node::smart_touch_bag_enabled(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.smartTouchMembraneEnabled(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_smartTouchMembraneEnabled<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let s = jstring_to_option(env, &raw)?;
        Ok(touch_node::smart_touch_membrane_enabled(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.smartTouchClearBag(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_smartTouchClearBag<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let s = jstring_to_option(env, &raw)?;
        JString::from_str(env, touch_node::smart_touch_clear_bag(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.smartTouchNodeValue(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_smartTouchNodeValue<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let s = jstring_to_option(env, &raw)?;
        JString::from_str(env, touch_node::smart_touch_node_value(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.chargerNodesForPlugged(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_chargerNodesForPlugged<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    plugged: jint,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let pair = touch_node::charger_nodes_for_plugged(plugged);
        let array = JIntArray::new(env, 2)?;
        array.set_region(env, 0, &pair)?;
        Ok(array)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.recliningNodeValue(float)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_recliningNodeValue<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    sensor_value: jfloat,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let val = touch_node::reclining_node_value(sensor_value);
        JString::from_str(env, &val)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.isDeadlineExpired(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isDeadlineExpired<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    now_ms: jlong,
    deadline_ms: jlong,
) -> jboolean {
    touch_node::is_deadline_expired(now_ms, deadline_ms)
}

/// JNI implementation of `TouchNative.effectiveDeadline(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_effectiveDeadline<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    now_ms: jlong,
    stored_deadline_ms: jlong,
) -> jlong {
    touch_node::effective_deadline(now_ms, stored_deadline_ms)
}

// ============================================================================
// DrawnGestureLogic JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.isDrawnGestureType(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isDrawnGestureType<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    gesture_type: jint,
) -> jboolean {
    drawn_gesture::is_drawn_gesture_type(gesture_type)
}

/// JNI implementation of `TouchNative.validateTorchStrengthLevel(int, int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_validateTorchStrengthLevel<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    saved_level: jint,
    default_level: jint,
    max_level: jint,
) -> jint {
    drawn_gesture::validate_torch_strength_level(saved_level, default_level, max_level)
}

/// JNI implementation of `TouchNative.isTorchBlockedByHighTemp(int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isTorchBlockedByHighTemp<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    high_temp_protect: jint,
    flashlight_hide_icon: jint,
) -> jboolean {
    drawn_gesture::is_torch_blocked_by_high_temp(high_temp_protect, flashlight_hide_icon)
}

/// JNI implementation of `TouchNative.nativeMakeOpenAppAction(String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeMakeOpenAppAction<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    package_name: JString<'local>,
    class_name: JString<'local>,
) -> JObjectArray<'local, JString<'local>> {
    env.with_env(|env| -> Result<JObjectArray<'local, JString<'local>>> {
        let pkg = jstring_to_option(env, &package_name)?;
        let cls = jstring_to_option(env, &class_name)?;
        let spec = ActionSpec::open_app(pkg.as_deref(), cls.as_deref());
        action_spec_to_jstring_array(env, &spec)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeMakeCallAction(String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeMakeCallAction<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    display_name: JString<'local>,
    phone_number: JString<'local>,
) -> JObjectArray<'local, JString<'local>> {
    env.with_env(|env| -> Result<JObjectArray<'local, JString<'local>>> {
        let name = jstring_to_option(env, &display_name)?;
        let num = jstring_to_option(env, &phone_number)?;
        let spec = ActionSpec::call(name.as_deref(), num.as_deref());
        action_spec_to_jstring_array(env, &spec)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeActionIsBound(int, String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionIsBound<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
    arg1: JString<'local>,
    arg2: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let a1 = jstring_to_option(env, &arg1)?;
        let a2 = jstring_to_option(env, &arg2)?;
        let spec = ActionSpec::new(
            ActionKind::from_ordinal(kind_ordinal),
            a1.as_deref(),
            a2.as_deref(),
        );
        Ok(spec.is_bound())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeActionRequiresWakeUp(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionRequiresWakeUp<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
) -> jboolean {
    ActionSpec::new(ActionKind::from_ordinal(kind_ordinal), None, None).requires_wake_up()
}

/// JNI implementation of `TouchNative.nativeActionRequiresDismissKeyguard(int, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionRequiresDismissKeyguard<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
    keyguard_secure: jboolean,
) -> jboolean {
    ActionSpec::new(ActionKind::from_ordinal(kind_ordinal), None, None)
        .requires_dismiss_keyguard(keyguard_secure)
}

/// JNI implementation of `TouchNative.nativeActionDefersWhileKeyguardSecureLocked(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionDefersWhileKeyguardSecureLocked<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
) -> jboolean {
    ActionSpec::new(ActionKind::from_ordinal(kind_ordinal), None, None)
        .defers_while_keyguard_secure_locked()
}

/// JNI implementation of `TouchNative.nativeActionRequiresActiveMusic(int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionRequiresActiveMusic<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
) -> jboolean {
    ActionSpec::new(ActionKind::from_ordinal(kind_ordinal), None, None).requires_active_music()
}

/// JNI implementation of `TouchNative.nativeActionToString(int, String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeActionToString<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
    arg1: JString<'local>,
    arg2: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let a1 = jstring_to_option(env, &arg1)?;
        let a2 = jstring_to_option(env, &arg2)?;
        let spec = ActionSpec::new(
            ActionKind::from_ordinal(kind_ordinal),
            a1.as_deref(),
            a2.as_deref(),
        );
        JString::from_str(env, spec.to_string())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeEncodeCustomAction(int, String, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeEncodeCustomAction<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    kind_ordinal: jint,
    arg1: JString<'local>,
    arg2: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let a1 = jstring_to_option(env, &arg1)?;
        let a2 = jstring_to_option(env, &arg2)?;
        let spec = ActionSpec::new(
            ActionKind::from_ordinal(kind_ordinal),
            a1.as_deref(),
            a2.as_deref(),
        );
        let encoded = drawn_gesture::encode_custom_action(Some(&spec));
        JString::from_str(env, &encoded)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeDecodeCustomAction(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeDecodeCustomAction<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> JObjectArray<'local, JString<'local>> {
    env.with_env(|env| -> Result<JObjectArray<'local, JString<'local>>> {
        let s = jstring_to_option(env, &raw)?;
        let spec = drawn_gesture::decode_custom_action(s.as_deref());
        action_spec_to_jstring_array(env, &spec)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[allow(clippy::too_many_arguments)]
fn read_gesture_config(
    env: &Env<'_>,
    master_enabled: jboolean,
    o_enabled: jboolean,
    v_enabled: jboolean,
    music_enabled: jboolean,
    up_v_enabled: jboolean,
    up_v_kind: jint,
    up_v_arg1: &JString<'_>,
    up_v_arg2: &JString<'_>,
    m_enabled: jboolean,
    m_kind: jint,
    m_arg1: &JString<'_>,
    m_arg2: &JString<'_>,
    w_enabled: jboolean,
    w_kind: jint,
    w_arg1: &JString<'_>,
    w_arg2: &JString<'_>,
) -> Result<GestureConfig> {
    let up_v_action = ActionSpec::new(
        ActionKind::from_ordinal(up_v_kind),
        jstring_to_option(env, up_v_arg1)?.as_deref(),
        jstring_to_option(env, up_v_arg2)?.as_deref(),
    );
    let m_action = ActionSpec::new(
        ActionKind::from_ordinal(m_kind),
        jstring_to_option(env, m_arg1)?.as_deref(),
        jstring_to_option(env, m_arg2)?.as_deref(),
    );
    let w_action = ActionSpec::new(
        ActionKind::from_ordinal(w_kind),
        jstring_to_option(env, w_arg1)?.as_deref(),
        jstring_to_option(env, w_arg2)?.as_deref(),
    );
    Ok(GestureConfig {
        master_enabled,
        o_enabled,
        v_enabled,
        music_enabled,
        up_v_enabled,
        up_v_action,
        m_enabled,
        m_action,
        w_enabled,
        w_action,
    })
}

/// JNI implementation of `TouchNative.nativeComputeDrawnMask(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeComputeDrawnMask<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    master_enabled: jboolean,
    o_enabled: jboolean,
    v_enabled: jboolean,
    music_enabled: jboolean,
    up_v_enabled: jboolean,
    up_v_kind: jint,
    up_v_arg1: JString<'local>,
    up_v_arg2: JString<'local>,
    m_enabled: jboolean,
    m_kind: jint,
    m_arg1: JString<'local>,
    m_arg2: JString<'local>,
    w_enabled: jboolean,
    w_kind: jint,
    w_arg1: JString<'local>,
    w_arg2: JString<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let cfg = read_gesture_config(
            env,
            master_enabled,
            o_enabled,
            v_enabled,
            music_enabled,
            up_v_enabled,
            up_v_kind,
            &up_v_arg1,
            &up_v_arg2,
            m_enabled,
            m_kind,
            &m_arg1,
            &m_arg2,
            w_enabled,
            w_kind,
            &w_arg1,
            &w_arg2,
        )?;
        Ok(cfg.compute_drawn_mask())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeResolveDrawnAction(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeResolveDrawnAction<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    master_enabled: jboolean,
    o_enabled: jboolean,
    v_enabled: jboolean,
    music_enabled: jboolean,
    up_v_enabled: jboolean,
    up_v_kind: jint,
    up_v_arg1: JString<'local>,
    up_v_arg2: JString<'local>,
    m_enabled: jboolean,
    m_kind: jint,
    m_arg1: JString<'local>,
    m_arg2: JString<'local>,
    w_enabled: jboolean,
    w_kind: jint,
    w_arg1: JString<'local>,
    w_arg2: JString<'local>,
    gesture_type: jint,
) -> JObjectArray<'local, JString<'local>> {
    env.with_env(|env| -> Result<JObjectArray<'local, JString<'local>>> {
        let cfg = read_gesture_config(
            env,
            master_enabled,
            o_enabled,
            v_enabled,
            music_enabled,
            up_v_enabled,
            up_v_kind,
            &up_v_arg1,
            &up_v_arg2,
            m_enabled,
            m_kind,
            &m_arg1,
            &m_arg2,
            w_enabled,
            w_kind,
            &w_arg1,
            &w_arg2,
        )?;
        let spec = cfg.resolve_action(gesture_type);
        action_spec_to_jstring_array(env, &spec)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeIsUnlockUsedByOther(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeIsUnlockUsedByOther<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    up_v_enabled: jboolean,
    up_v_kind: jint,
    m_enabled: jboolean,
    m_kind: jint,
    w_enabled: jboolean,
    w_kind: jint,
    custom_type: jint,
) -> jboolean {
    let cfg = GestureConfig {
        master_enabled: true,
        o_enabled: false,
        v_enabled: false,
        music_enabled: false,
        up_v_enabled,
        up_v_action: ActionSpec::new(ActionKind::from_ordinal(up_v_kind), None, None),
        m_enabled,
        m_action: ActionSpec::new(ActionKind::from_ordinal(m_kind), None, None),
        w_enabled,
        w_action: ActionSpec::new(ActionKind::from_ordinal(w_kind), None, None),
    };
    cfg.is_unlock_used_by_other(custom_type)
}

// ============================================================================
// GestureLogic stateless JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.supportsSingleTapNode39(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_supportsSingleTapNode39<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let s = jstring_to_option(env, &raw)?;
        Ok(gesture::supports_single_tap_node39(s.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.isAodSingleTapActive(boolean, int, boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isAodSingleTapActive<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    aod_always_on: jboolean,
    oem_gesture_bitfield: jint,
    doze_tap_gesture: jboolean,
    panel_supports_single_tap: jboolean,
) -> jboolean {
    gesture::is_aod_single_tap_active(
        aod_always_on,
        oem_gesture_bitfield,
        doze_tap_gesture,
        panel_supports_single_tap,
    )
}

/// JNI implementation of `TouchNative.withOemAodSingleTapBit(int, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_withOemAodSingleTapBit<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    current_bitfield: jint,
    enabled: jboolean,
) -> jint {
    gesture::with_oem_aod_single_tap_bit(current_bitfield, enabled)
}

/// JNI implementation of `TouchNative.shouldArmGestureEnable(boolean, boolean, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_shouldArmGestureEnable<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    double_tap_on: jboolean,
    aod_single_tap_active: jboolean,
    drawn_mask: jint,
) -> jboolean {
    gesture::should_arm_gesture_enable(double_tap_on, aod_single_tap_active, drawn_mask)
}

/// JNI implementation of `TouchNative.computeGestureMask(boolean, boolean, boolean, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_computeGestureMask<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    double_tap_on: jboolean,
    aod_single_tap_active: jboolean,
    lockscreen_secure: jboolean,
    drawn_mask: jint,
) -> jint {
    gesture::compute_gesture_mask(
        double_tap_on,
        aod_single_tap_active,
        lockscreen_secure,
        drawn_mask,
    )
}

/// JNI implementation of `TouchNative.nativeParseGestureEvent(String)`.
///
/// Packs `[type, hasPoint(0/1), pointCount, clockwise, device, x0, y0, ...]` into `int[]`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeParseGestureEvent<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    coord: JString<'local>,
) -> JIntArray<'local> {
    env.with_env(|env| -> Result<JIntArray<'local>> {
        let s = jstring_to_option(env, &coord)?;
        let ev = gesture::parse_gesture_event(s.as_deref());
        let count = ev.point_count();
        let mut packed = Vec::with_capacity(5 + 2 * count);
        packed.push(ev.gesture_type);
        packed.push(i32::from(ev.has_point));
        packed.push(i32::try_from(count).unwrap_or(0));
        packed.push(ev.clockwise);
        packed.push(ev.device);
        for i in 0..count {
            packed.push(ev.points_x[i]);
            packed.push(ev.points_y[i]);
        }
        let array = JIntArray::new(env, packed.len())?;
        array.set_region(env, 0, &packed)?;
        Ok(array)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeSelectTiltSensor(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSelectTiltSensor<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    present: JBooleanArray<'local>,
    types: JIntArray<'local>,
    string_types: JObjectArray<'local, JString<'local>>,
    names: JObjectArray<'local, JString<'local>>,
    wake_ups: JBooleanArray<'local>,
    reporting_modes: JIntArray<'local>,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        let infos = read_tilt_sensor_infos(
            env,
            &present,
            &types,
            &string_types,
            &names,
            &wake_ups,
            &reporting_modes,
        )?;
        Ok(gesture::select_tilt_sensor(infos.as_deref()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.shouldReprobeTiltSensor(boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_shouldReprobeTiltSensor<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    has_cached_sensor: jboolean,
    cached_is_wakeup: jboolean,
) -> jboolean {
    gesture::should_reprobe_tilt_sensor(has_cached_sensor, cached_is_wakeup)
}

/// JNI implementation of `TouchNative.nativeFormatSensorSummary(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeFormatSensorSummary<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    present: JBooleanArray<'local>,
    types: JIntArray<'local>,
    string_types: JObjectArray<'local, JString<'local>>,
    names: JObjectArray<'local, JString<'local>>,
    wake_ups: JBooleanArray<'local>,
    reporting_modes: JIntArray<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let infos = read_tilt_sensor_infos(
            env,
            &present,
            &types,
            &string_types,
            &names,
            &wake_ups,
            &reporting_modes,
        )?;
        let summary = gesture::format_sensor_summary(infos.as_deref());
        JString::from_str(env, &summary)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.palmToSleepNodeValue(boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_palmToSleepNodeValue<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    keyguard_locked: jboolean,
    interactive: jboolean,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        JString::from_str(
            env,
            gesture::palm_to_sleep_node_value(keyguard_locked, interactive),
        )
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.isPalmSleepAllowedPackage(String, String[])`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_isPalmSleepAllowedPackage<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    focused_package: JString<'local>,
    allow_list: JObjectArray<'local, JString<'local>>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let pkg = jstring_to_option(env, &focused_package)?;
        let raw_list = jstring_array_to_vec(env, &allow_list)?;
        let Some(entries) = raw_list else {
            return Ok(false);
        };
        let non_null: Vec<String> = entries.into_iter().flatten().collect();
        Ok(gesture::is_palm_sleep_allowed_package(
            pkg.as_deref(),
            Some(&non_null),
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

// ============================================================================
// SingleTapSynthesizer stateful native handle JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.nativeSingleTapCreate(float)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSingleTapCreate<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    same_point_distance_square: jfloat,
) -> jlong {
    box_into_handle(SingleTapSynthesizer::new(same_point_distance_square))
}

/// JNI implementation of `TouchNative.nativeSingleTapOnTap(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSingleTapOnTap<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    x: jint,
    y: jint,
    has_point: jboolean,
    elapsed_realtime_ms: jlong,
    double_tap_enabled: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.SingleTapSynthesizer` owns the handle and serializes access/close.
        unsafe {
            with_handle::<SingleTapSynthesizer, _>(env, handle, |synth| {
                synth.on_single_tap(x, y, has_point, elapsed_realtime_ms, double_tap_enabled) as i32
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeSingleTapExpire(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSingleTapExpire<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    scheduled_tap_time_ms: jlong,
) {
    env.with_env(|env| -> Result<()> {
        // SAFETY: `TouchNative.SingleTapSynthesizer` owns the handle and serializes access/close.
        unsafe {
            with_handle::<SingleTapSynthesizer, _>(env, handle, |synth| {
                synth.expire(scheduled_tap_time_ms);
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeSingleTapClear(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSingleTapClear<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    env.with_env(|env| -> Result<()> {
        // SAFETY: `TouchNative.SingleTapSynthesizer` owns the handle and serializes access/close.
        unsafe { with_handle::<SingleTapSynthesizer, _>(env, handle, SingleTapSynthesizer::clear) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeSingleTapDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeSingleTapDestroy<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: `TouchNative.SingleTapSynthesizer.close()` zeroes the handle before calling once.
    unsafe {
        destroy_handle::<SingleTapSynthesizer>(handle);
    }
}

// ============================================================================
// LiftToWakeStateMachine stateful native handle JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.nativeLiftCreate()`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftCreate<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> jlong {
    box_into_handle(LiftToWakeStateMachine::new())
}

/// JNI implementation of `TouchNative.nativeLiftOnStart(long, boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnStart<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
    interactive: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_start(setting_enabled, interactive).to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnUserSwitched(long, boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnUserSwitched<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
    interactive: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_user_switched(setting_enabled, interactive).to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnSettingChanged(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnSettingChanged<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_setting_changed(setting_enabled).to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnScreenOff(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnScreenOff<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_screen_off(setting_enabled).to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnScreenOn(long, boolean, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnScreenOn<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
    now_ms: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_screen_on(setting_enabled, now_ms).to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnTiltEvent(long, float, boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnTiltEvent<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    value: jfloat,
    setting_enabled: jboolean,
    interactive: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_tilt_event(value, setting_enabled, interactive)
                    .to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of
/// `TouchNative.nativeLiftOnPutDownTimeout(long, boolean, boolean, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnPutDownTimeout<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    setting_enabled: jboolean,
    interactive: jboolean,
    keyguard_locked_and_in_front: jboolean,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_put_down_sleep_timeout(
                    setting_enabled,
                    interactive,
                    keyguard_locked_and_in_front,
                )
                .to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftOnUnregisterTimeout(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftOnUnregisterTimeout<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.LiftToWakeStateMachine` owns the handle and serializes access/close.
        unsafe {
            with_handle::<LiftToWakeStateMachine, _>(env, handle, |sm| {
                sm.on_unregister_tilt_timeout().to_flags()
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeLiftDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeLiftDestroy<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: `TouchNative.LiftToWakeStateMachine.close()` zeroes the handle before calling once.
    unsafe {
        destroy_handle::<LiftToWakeStateMachine>(handle);
    }
}

// ============================================================================
// TouchParamConfig stateful native handle JNI entry points
// ============================================================================

/// JNI implementation of `TouchNative.nativeTouchParamParse(String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamParse<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    xml: JString<'local>,
) -> jlong {
    env.with_env(|env| -> Result<jlong> {
        let Some(xml_str) = jstring_to_option(env, &xml)? else {
            let _ = env.throw_new(
                jni_str!("java/lang/IllegalArgumentException"),
                jni_str!("TouchParamConfig XML input is null"),
            );
            return Err(Error::JavaException);
        };
        match TouchParamConfig::parse(&xml_str) {
            Ok(cfg) => Ok(box_into_handle(cfg)),
            Err(err) => {
                let _ = env.throw_new(
                    jni_str!("java/lang/IllegalArgumentException"),
                    JNIString::new(err),
                );
                Err(Error::JavaException)
            }
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamVersion(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamVersion<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe { with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.version()) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamMinGear(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamMinGear<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe { with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.min_gear()) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamMaxGear(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamMaxGear<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe { with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.max_gear()) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamHasMultipleGears(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamHasMultipleGears<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe { with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.has_multiple_gears()) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamHasConfig(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamHasConfig<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe { with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.has_config()) }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamDefaultCommandCount(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamDefaultCommandCount<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, |cfg| {
                i32::try_from(cfg.default_command_count()).unwrap_or(i32::MAX)
            })
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamDefaultCommands(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamDefaultCommands<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> JObjectArray<'local, JString<'local>> {
    env.with_env(|env| -> Result<JObjectArray<'local, JString<'local>>> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        let cmds = unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.default_commands())?
        };
        vec_to_jstring_array(env, &cmds)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamSelectGear(long, int, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamSelectGear<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    gear: jint,
    device_id: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, |cfg| cfg.select_gear(gear, device_id))
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamResetToDefaults(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamResetToDefaults<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        let payload = unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, TouchParamConfig::reset_to_defaults)?
        };
        option_to_jstring(env, payload.as_deref())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of
/// `TouchNative.nativeTouchParamOnForegroundChanged(long, String, String, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamOnForegroundChanged<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    pkg: JString<'local>,
    activity: JString<'local>,
    fullscreen: jboolean,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let pkg_opt = jstring_to_option(env, &pkg)?;
        let act_opt = jstring_to_option(env, &activity)?;
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        let payload = unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, |cfg| {
                cfg.on_foreground_changed(pkg_opt.as_deref(), act_opt.as_deref(), fullscreen)
            })?
        };
        option_to_jstring(env, payload.as_deref())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamApplyScene(long, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamApplyScene<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    scene_pkg: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let scene_opt = jstring_to_option(env, &scene_pkg)?;
        // SAFETY: `TouchNative.TouchParamConfig` owns the handle and serializes access/close.
        let payload = unsafe {
            with_handle::<TouchParamConfig, _>(env, handle, |cfg| {
                cfg.apply_scene(scene_opt.as_deref())
            })?
        };
        option_to_jstring(env, payload.as_deref())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `TouchNative.nativeTouchParamDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_touch_TouchNative_nativeTouchParamDestroy<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: `TouchNative.TouchParamConfig.close()` zeroes the handle before calling once.
    unsafe {
        destroy_handle::<TouchParamConfig>(handle);
    }
}
