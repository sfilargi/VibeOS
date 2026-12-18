// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Thin JNI bridge exposing `vibeos_wifisar_core` to
//! `org.vibeos.macan.wifisar.WifiSarEngineNative`.
//!
//! Follows the AOSP `rust_ffi_shared` + `libjni` pattern from
//! `packages/modules/NpuManager/service/jni/com_android_server_npumanager_NpuAllocator.rs`
//! and `packages/modules/Bluetooth/system/rust/src/le_audio/broadcast_sink/jni.rs`,
//! and the `Arc<Mutex<T>>` + `Arc::into_raw`/`Arc::from_raw` native handle pattern from
//! `frameworks/base/core/jni/hid/android_hardware_hid_HidDevice.rs:198-200,222-225,399-413`
//! and `packages/modules/Nfc/rust/jni/src/manager.rs:174-178,491`.

use std::sync::{Arc, Mutex};

use jni::errors::{Error, Result, ThrowRuntimeExAndDefault};
use jni::objects::{JClass, JIntArray, JLongArray, JString};
use jni::sys::{jboolean, jint, jlong};
use jni::{Env, EnvUnowned, jni_str};
use vibeos_wifisar_core::{RadioCounter, WifiSarConfig, WifiSarEngine};

struct NativeEngine {
    engine: Mutex<WifiSarEngine>,
}

fn jstring_to_option(env: &Env<'_>, value: &JString<'_>) -> Result<Option<String>> {
    if value.is_null() {
        return Ok(None);
    }
    Ok(Some(value.try_to_string(env)?))
}

fn with_engine<T, F>(env: &mut Env<'_>, handle: jlong, f: F) -> Result<T>
where
    F: FnOnce(&mut Env<'_>, &mut WifiSarEngine) -> Result<T>,
{
    if handle == 0 {
        env.throw_new(
            jni_str!("java/lang/IllegalStateException"),
            jni_str!("WifiSarEngineNative handle is closed"),
        )?;
        return Err(Error::JavaException);
    }
    let ptr = handle as usize as *const NativeEngine;
    // SAFETY: `handle` was produced by `Arc::into_raw` in `nativeCreateMacanDefault`,
    // and `WifiSarEngineNative` synchronizes all method calls against `close()` so
    // `nativeDestroy` cannot run concurrently with this call. Incrementing the strong
    // count before `Arc::from_raw` borrows an owned `Arc` clone without transferring
    // Java's ownership.
    let engine_arc = unsafe {
        Arc::increment_strong_count(ptr);
        Arc::from_raw(ptr)
    };
    let mut guard = match engine_arc.engine.lock() {
        Ok(g) => g,
        Err(_) => {
            env.throw_new(
                jni_str!("java/lang/IllegalStateException"),
                jni_str!("WifiSarEngine mutex poisoned"),
            )?;
            return Err(Error::JavaException);
        }
    };
    f(env, &mut guard)
}

/// JNI implementation of `WifiSarEngineNative.nativeCreateMacanDefault()`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeCreateMacanDefault<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> jlong {
    let native = Arc::new(NativeEngine {
        engine: Mutex::new(WifiSarEngine::new(WifiSarConfig::macan_default())),
    });
    Arc::into_raw(native) as usize as jlong
}

/// JNI implementation of `WifiSarEngineNative.nativeDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeDestroy<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    if handle != 0 {
        let ptr = handle as usize as *const NativeEngine;
        // SAFETY: `handle` was produced by `Arc::into_raw` in `nativeCreateMacanDefault`,
        // and `Cleaner` / `close()` guarantees `nativeDestroy` runs at most once per handle.
        unsafe {
            drop(Arc::from_raw(ptr));
        }
    }
}

/// JNI implementation of `WifiSarEngineNative.nativeSetCountryCode(long, String)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetCountryCode<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    country_code: JString<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let cc = jstring_to_option(env, &country_code)?;
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_country_code(cc.as_deref()))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetSettingsHeadSar(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetSettingsHeadSar<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    active: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_settings_head_sar(active))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetAudioManagerHeadSar(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetAudioManagerHeadSar<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    active: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_audio_manager_head_sar(active))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetCallState(long, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetCallState<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    call_state: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_call_state(call_state))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetDataActivity(long, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetDataActivity<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    direction: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_data_activity(direction))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetNrState(long, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetNrState<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    nr_state: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(
            env,
            handle,
            |_env, engine| Ok(engine.set_nr_state(nr_state)),
        )
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetWifiEnabled(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetWifiEnabled<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    enabled: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_wifi_enabled(enabled))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetStaState(long, boolean, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetStaState<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    connected: jboolean,
    freq_mhz: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_sta_state(connected, freq_mhz))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetSoftApFrequencies(long, int[])`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetSoftApFrequencies<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    freqs_mhz: JIntArray<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let freqs = if freqs_mhz.is_null() {
            None
        } else {
            let len = freqs_mhz.len(env)?;
            let mut buf = vec![0i32; len];
            if len > 0 {
                freqs_mhz.get_region(env, 0, &mut buf)?;
            }
            Some(buf)
        };
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_soft_ap_frequencies(freqs.as_deref()))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetP2pState(long, boolean, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetP2pState<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    connected: jboolean,
    freq_mhz: jint,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_p2p_state(connected, freq_mhz))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetBluetoothTxBroadcast(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetBluetoothTxBroadcast<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    transmitting: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_bluetooth_tx_broadcast(transmitting))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetBluetoothAdapterOn(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetBluetoothAdapterOn<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    on: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_bluetooth_adapter_on(on))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetTestModeSarDisabled(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetTestModeSarDisabled<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    disabled: jboolean,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.set_test_mode_sar_disabled(disabled))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetDcStatsAvailable(long, boolean)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetDcStatsAvailable<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    available: jboolean,
) {
    env.with_env(|env| -> Result<()> {
        with_engine(env, handle, |_env, engine| {
            engine.dc_tracker_mut().set_stats_available(available);
            Ok(())
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeSetDcTestConfig(long, boolean, int)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeSetDcTestConfig<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    enabled: jboolean,
    duty_state: jint,
) {
    env.with_env(|env| -> Result<()> {
        with_engine(env, handle, |_env, engine| {
            engine.dc_tracker_mut().set_test_config(enabled, duty_state);
            Ok(())
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of
/// `WifiSarEngineNative.nativeOnRadioStatsSample(long, long[], long[], long[])`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeOnRadioStatsSample<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    radio_ids: JLongArray<'local>,
    on_times_ms: JLongArray<'local>,
    tx_times_ms: JLongArray<'local>,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        if radio_ids.is_null() || on_times_ms.is_null() || tx_times_ms.is_null() {
            return Ok(false);
        }
        let len = radio_ids.len(env)?;
        if on_times_ms.len(env)? != len || tx_times_ms.len(env)? != len {
            env.throw_new(
                jni_str!("java/lang/IllegalArgumentException"),
                jni_str!("Radio counter array lengths must match"),
            )?;
            return Err(Error::JavaException);
        }
        let mut ids = vec![0i64; len];
        let mut ons = vec![0i64; len];
        let mut txs = vec![0i64; len];
        if len > 0 {
            radio_ids.get_region(env, 0, &mut ids)?;
            on_times_ms.get_region(env, 0, &mut ons)?;
            tx_times_ms.get_region(env, 0, &mut txs)?;
        }
        let counters: Vec<RadioCounter> = ids
            .into_iter()
            .zip(ons)
            .zip(txs)
            .map(|((id, on), tx)| RadioCounter::new(id, on, tx))
            .collect();
        with_engine(env, handle, |_env, engine| {
            Ok(engine.dc_tracker_mut().on_radio_stats_sample(&counters))
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeIsWifi2g(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeIsWifi2g<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| Ok(engine.is_wifi_2g()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeGetActive5gBandCode(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeGetActive5gBandCode<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jint {
    env.with_env(|env| -> Result<jint> {
        with_engine(env, handle, |_env, engine| {
            Ok(engine.active_5g_band().code())
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeIsWifiSarActive(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeIsWifiSarActive<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| Ok(engine.is_wifi_sar_active()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeIsDbsEnabled(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeIsDbsEnabled<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        with_engine(env, handle, |_env, engine| Ok(engine.is_dbs_enabled()))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeComputePropertyValue(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeComputePropertyValue<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let value = with_engine(env, handle, |_env, engine| {
            Ok(engine.compute_property_value())
        })?;
        JString::from_str(env, &value)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `WifiSarEngineNative.nativeDescribeState(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_macan_wifisar_WifiSarEngineNative_nativeDescribeState<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        let value = with_engine(env, handle, |_env, engine| Ok(engine.describe_state()))?;
        JString::from_str(env, &value)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
