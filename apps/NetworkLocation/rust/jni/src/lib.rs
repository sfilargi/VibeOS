// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Thin JNI bridge exposing `vibeos_netloc_core` to
//! `org.vibeos.location.network.core.NetworkLocationNative`.
//!
//! Follows the AOSP `rust_ffi_shared` + `libjni` and `Arc::into_raw` / `Arc::from_raw`
//! native handle patterns from:
//! - `packages/modules/NpuManager/service/jni/com_android_server_npumanager_NpuAllocator.rs`
//! - `packages/modules/Bluetooth/system/rust/src/le_audio/broadcast_sink/jni.rs`
//! - `packages/modules/Nfc/rust/jni/src/manager.rs`

use std::sync::{Arc, Mutex};

use jni::errors::{Error, JniError, Result, ThrowRuntimeExAndDefault};
use jni::objects::{
    JBooleanArray, JClass, JDoubleArray, JIntArray, JLongArray, JObjectArray, JString,
};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlong};
use jni::{Env, EnvUnowned};
use vibeos_netloc_core::{
    BeaconDbFix, CellObservation, FilteredQuery, LocationCache, RateLimiter, WifiObservation,
};

fn jstring_to_option(env: &Env<'_>, value: &JString<'_>) -> Result<Option<String>> {
    if value.is_null() {
        return Ok(None);
    }
    Ok(Some(value.try_to_string(env)?))
}

fn read_string_array(
    env: &mut Env<'_>,
    arr: &JObjectArray<'_, JString<'_>>,
) -> Result<Vec<Option<String>>> {
    if arr.is_null() {
        return Ok(Vec::new());
    }
    let len = arr.len(env)?;
    let mut out = Vec::with_capacity(len);
    for i in 0..len {
        let item = env.with_local_frame(4, |env| -> Result<Option<String>> {
            let elem = arr.get_element(env, i)?;
            jstring_to_option(env, &elem)
        })?;
        out.push(item);
    }
    Ok(out)
}

fn read_int_array(env: &Env<'_>, arr: &JIntArray<'_>) -> Result<Vec<jint>> {
    if arr.is_null() {
        return Ok(Vec::new());
    }
    let len = arr.len(env)?;
    let mut out = vec![0; len];
    if len > 0 {
        arr.get_region(env, 0, &mut out)?;
    }
    Ok(out)
}

fn read_long_array(env: &Env<'_>, arr: &JLongArray<'_>) -> Result<Vec<jlong>> {
    if arr.is_null() {
        return Ok(Vec::new());
    }
    let len = arr.len(env)?;
    let mut out = vec![0; len];
    if len > 0 {
        arr.get_region(env, 0, &mut out)?;
    }
    Ok(out)
}

fn read_bool_array(env: &Env<'_>, arr: &JBooleanArray<'_>) -> Result<Vec<jboolean>> {
    if arr.is_null() {
        return Ok(Vec::new());
    }
    let len = arr.len(env)?;
    let mut out = vec![false; len];
    if len > 0 {
        arr.get_region(env, 0, &mut out)?;
    }
    Ok(out)
}

fn read_wifi_observations(
    env: &mut Env<'_>,
    bssids: &JObjectArray<'_, JString<'_>>,
    ssids: &JObjectArray<'_, JString<'_>>,
    dbms: &JIntArray<'_>,
    ages_ms: &JLongArray<'_>,
) -> Result<Vec<WifiObservation>> {
    let bssids = read_string_array(env, bssids)?;
    let ssids = read_string_array(env, ssids)?;
    let dbms = read_int_array(env, dbms)?;
    let ages_ms = read_long_array(env, ages_ms)?;
    let len = bssids.len();
    if ssids.len() != len || dbms.len() != len || ages_ms.len() != len {
        return Err(Error::JniCall(JniError::InvalidArguments));
    }
    let mut out = Vec::with_capacity(len);
    for (((bssid, ssid), signal_strength_dbm), age_ms) in
        bssids.into_iter().zip(ssids).zip(dbms).zip(ages_ms)
    {
        out.push(WifiObservation {
            bssid,
            ssid,
            signal_strength_dbm,
            age_ms,
        });
    }
    Ok(out)
}

#[allow(clippy::too_many_arguments)]
fn read_cell_observations(
    env: &mut Env<'_>,
    radios: &JObjectArray<'_, JString<'_>>,
    mccs: &JIntArray<'_>,
    mncs: &JIntArray<'_>,
    lacs: &JIntArray<'_>,
    cell_ids: &JLongArray<'_>,
    has_dbms: &JBooleanArray<'_>,
    dbms: &JIntArray<'_>,
    registered: &JBooleanArray<'_>,
) -> Result<Vec<CellObservation>> {
    let radios = read_string_array(env, radios)?;
    let mccs = read_int_array(env, mccs)?;
    let mncs = read_int_array(env, mncs)?;
    let lacs = read_int_array(env, lacs)?;
    let cell_ids = read_long_array(env, cell_ids)?;
    let has_dbms = read_bool_array(env, has_dbms)?;
    let dbms = read_int_array(env, dbms)?;
    let registered = read_bool_array(env, registered)?;
    let len = radios.len();
    if mccs.len() != len
        || mncs.len() != len
        || lacs.len() != len
        || cell_ids.len() != len
        || has_dbms.len() != len
        || dbms.len() != len
        || registered.len() != len
    {
        return Err(Error::JniCall(JniError::InvalidArguments));
    }
    let mut out = Vec::with_capacity(len);
    for i in 0..len {
        out.push(CellObservation {
            radio_type: radios[i].clone(),
            mcc: mccs[i],
            mnc: mncs[i],
            location_area_code: lacs[i],
            cell_id: cell_ids[i],
            signal_strength_dbm: if has_dbms[i] { Some(dbms[i]) } else { None },
            registered: registered[i],
        });
    }
    Ok(out)
}

fn into_handle<T>(value: T) -> jlong {
    Arc::into_raw(Arc::new(value)) as usize as jlong
}

/// Clones the `Arc<T>` stored in a Java native handle without consuming Java's ownership.
///
/// # Safety
/// `handle` must be `0` or a live pointer previously returned by `into_handle::<T>` that
/// has not yet been passed to `destroy_handle::<T>`. Java enforces this by synchronizing
/// every method and `close()` on the owning wrapper instance and zeroing the handle field
/// before calling `destroy_handle`.
unsafe fn borrow_handle<T>(handle: jlong) -> Option<Arc<T>> {
    if handle == 0 {
        return None;
    }
    // SAFETY: Guaranteed by caller's contract and Java monitor discipline (cf.
    // packages/modules/Nfc/rust/jni/src/manager.rs:171-179).
    let arc = unsafe { Arc::from_raw(handle as usize as *const T) };
    let cloned = Arc::clone(&arc);
    let _ = Arc::into_raw(arc);
    Some(cloned)
}

/// Consumes Java's owning reference to a native handle and drops the `Arc<T>`.
///
/// # Safety
/// `handle` must be `0` or a live pointer previously returned by `into_handle::<T>`, and
/// must never be used again after this call.
unsafe fn destroy_handle<T>(handle: jlong) {
    if handle == 0 {
        return;
    }
    // SAFETY: Reclaims the owning reference created by `into_handle::<T>` (cf.
    // packages/modules/Nfc/rust/jni/src/manager.rs:489-492).
    unsafe {
        drop(Arc::from_raw(handle as usize as *const T));
    }
}

/// JNI implementation of `NetworkLocationNative.nativeParseResponse(String)`.
/// Returns `null` on invalid/out-of-range input, or `double[3]` `[lat, lng, accuracyMeters]`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeParseResponse<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    json: JString<'local>,
) -> JDoubleArray<'local> {
    env.with_env(|env| -> Result<JDoubleArray<'local>> {
        let input = jstring_to_option(env, &json)?;
        let Some(fix) = vibeos_netloc_core::parse_response(input.as_deref()) else {
            return Ok(JDoubleArray::default());
        };
        let arr = JDoubleArray::new(env, 3)?;
        let vals = [fix.latitude, fix.longitude, f64::from(fix.accuracy_meters)];
        arr.set_region(env, 0, &vals)?;
        Ok(arr)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeFilter(...)`.
/// Returns an owned native handle to a Rust `FilteredQuery`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeFilter<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    wifi_bssids: JObjectArray<'local, JString<'local>>,
    wifi_ssids: JObjectArray<'local, JString<'local>>,
    wifi_dbms: JIntArray<'local>,
    wifi_ages_ms: JLongArray<'local>,
    cell_radios: JObjectArray<'local, JString<'local>>,
    cell_mccs: JIntArray<'local>,
    cell_mncs: JIntArray<'local>,
    cell_lacs: JIntArray<'local>,
    cell_ids: JLongArray<'local>,
    cell_has_dbms: JBooleanArray<'local>,
    cell_dbms: JIntArray<'local>,
    cell_registered: JBooleanArray<'local>,
) -> jlong {
    env.with_env(|env| -> Result<jlong> {
        let wifi =
            read_wifi_observations(env, &wifi_bssids, &wifi_ssids, &wifi_dbms, &wifi_ages_ms)?;
        let cells = read_cell_observations(
            env,
            &cell_radios,
            &cell_mccs,
            &cell_mncs,
            &cell_lacs,
            &cell_ids,
            &cell_has_dbms,
            &cell_dbms,
            &cell_registered,
        )?;
        let query = vibeos_netloc_core::filter(&wifi, &cells);
        Ok(into_handle(query))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeQueryIsQueryable(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeQueryIsQueryable<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    query_handle: jlong,
) -> jboolean {
    // SAFETY: Handle is owned and synchronized by Java `FilteredQuery`.
    let Some(query) = (unsafe { borrow_handle::<FilteredQuery>(query_handle) }) else {
        return false;
    };
    query.is_queryable()
}

/// JNI implementation of `NetworkLocationNative.nativeQueryBuildJson(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeQueryBuildJson<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    query_handle: jlong,
) -> JString<'local> {
    env.with_env(|env| -> Result<JString<'local>> {
        // SAFETY: Handle is owned and synchronized by Java `FilteredQuery`.
        let Some(query) = (unsafe { borrow_handle::<FilteredQuery>(query_handle) }) else {
            return Ok(JString::default());
        };
        let Some(json) = vibeos_netloc_core::build_json(&query) else {
            return Ok(JString::default());
        };
        JString::from_str(env, &json)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeQueryDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeQueryDestroy<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    query_handle: jlong,
) {
    // SAFETY: Java `FilteredQuery.close()` zeroes the handle under monitor before calling this.
    unsafe { destroy_handle::<FilteredQuery>(query_handle) };
}

/// JNI implementation of `NetworkLocationNative.nativeShouldTriggerBlockingWifiScan(...)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeShouldTriggerBlockingWifiScan<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    wifi_bssids: JObjectArray<'local, JString<'local>>,
    wifi_ssids: JObjectArray<'local, JString<'local>>,
    wifi_dbms: JIntArray<'local>,
    wifi_ages_ms: JLongArray<'local>,
    now_elapsed_ms: jlong,
    last_attempt_elapsed_ms: jlong,
    fresh_scan_age_ms: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let wifi =
            read_wifi_observations(env, &wifi_bssids, &wifi_ssids, &wifi_dbms, &wifi_ages_ms)?;
        Ok(vibeos_netloc_core::should_trigger_blocking_wifi_scan(
            &wifi,
            now_elapsed_ms,
            last_attempt_elapsed_ms,
            fresh_scan_age_ms,
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeHasFreshWifiScan(long[], long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeHasFreshWifiScan<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    wifi_ages_ms: JLongArray<'local>,
    max_fresh_age_ms: jlong,
) -> jboolean {
    env.with_env(|env| -> Result<jboolean> {
        let ages = read_long_array(env, &wifi_ages_ms)?;
        let obs: Vec<WifiObservation> = ages
            .into_iter()
            .map(|age_ms| WifiObservation {
                bssid: None,
                ssid: None,
                signal_strength_dbm: 0,
                age_ms,
            })
            .collect();
        Ok(vibeos_netloc_core::has_fresh_wifi_scan(
            &obs,
            max_fresh_age_ms,
        ))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeIsScanCooldownElapsed(long, long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeIsScanCooldownElapsed<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    now_elapsed_ms: jlong,
    last_attempt_elapsed_ms: jlong,
    cooldown_ms: jlong,
) -> jboolean {
    vibeos_netloc_core::is_scan_cooldown_elapsed(
        now_elapsed_ms,
        last_attempt_elapsed_ms,
        cooldown_ms,
    )
}

/// JNI implementation of `NetworkLocationNative.nativeCacheCreate(int, long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCacheCreate<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    max_entries: jint,
    positive_ttl_ms: jlong,
    negative_ttl_ms: jlong,
) -> jlong {
    let cache = LocationCache::with_manual_clock(max_entries, positive_ttl_ms, negative_ttl_ms);
    into_handle(Mutex::new(cache))
}

/// JNI implementation of `NetworkLocationNative.nativeCacheLookup(long, long, long)`.
/// Returns `null` on miss, `double[0]` on negative hit, `double[3]` `[lat, lng, acc]` on positive hit.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCacheLookup<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
    query_handle: jlong,
    now_ms: jlong,
) -> JDoubleArray<'local> {
    env.with_env(|env| -> Result<JDoubleArray<'local>> {
        // SAFETY: Cache handle is owned and synchronized by Java `NativeLocationCache`.
        let Some(cache) = (unsafe { borrow_handle::<Mutex<LocationCache>>(cache_handle) }) else {
            return Ok(JDoubleArray::default());
        };
        // SAFETY: Query handle is owned and synchronized by Java `FilteredQuery`.
        let Some(query) = (unsafe { borrow_handle::<FilteredQuery>(query_handle) }) else {
            return Ok(JDoubleArray::default());
        };
        let res = cache
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .lookup_at(&query, now_ms);
        if !res.hit {
            return Ok(JDoubleArray::default());
        }
        match res.fix {
            Some(fix) => {
                let arr = JDoubleArray::new(env, 3)?;
                let vals = [fix.latitude, fix.longitude, f64::from(fix.accuracy_meters)];
                arr.set_region(env, 0, &vals)?;
                Ok(arr)
            }
            None => JDoubleArray::new(env, 0),
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeCachePutPositive(long, long, double, double, float, long)`.
#[allow(non_snake_case, clippy::too_many_arguments)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCachePutPositive<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
    query_handle: jlong,
    latitude: jdouble,
    longitude: jdouble,
    accuracy_meters: jfloat,
    now_ms: jlong,
) {
    // SAFETY: Cache handle is owned and synchronized by Java `NativeLocationCache`.
    let Some(cache) = (unsafe { borrow_handle::<Mutex<LocationCache>>(cache_handle) }) else {
        return;
    };
    // SAFETY: Query handle is owned and synchronized by Java `FilteredQuery`.
    let Some(query) = (unsafe { borrow_handle::<FilteredQuery>(query_handle) }) else {
        return;
    };
    cache
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .put_positive_at(
            &query,
            BeaconDbFix::new(latitude, longitude, accuracy_meters),
            now_ms,
        );
}

/// JNI implementation of `NetworkLocationNative.nativeCachePutNegative(long, long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCachePutNegative<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
    query_handle: jlong,
    now_ms: jlong,
) {
    // SAFETY: Cache handle is owned and synchronized by Java `NativeLocationCache`.
    let Some(cache) = (unsafe { borrow_handle::<Mutex<LocationCache>>(cache_handle) }) else {
        return;
    };
    // SAFETY: Query handle is owned and synchronized by Java `FilteredQuery`.
    let Some(query) = (unsafe { borrow_handle::<FilteredQuery>(query_handle) }) else {
        return;
    };
    cache
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .put_negative_at(&query, now_ms);
}

/// JNI implementation of `NetworkLocationNative.nativeCacheClear(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCacheClear<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
) {
    // SAFETY: Handle is owned and synchronized by Java `NativeLocationCache`.
    let Some(cache) = (unsafe { borrow_handle::<Mutex<LocationCache>>(cache_handle) }) else {
        return;
    };
    cache.lock().unwrap_or_else(|e| e.into_inner()).clear();
}

/// JNI implementation of `NetworkLocationNative.nativeCacheSize(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCacheSize<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
    now_ms: jlong,
) -> jint {
    // SAFETY: Handle is owned and synchronized by Java `NativeLocationCache`.
    let Some(cache) = (unsafe { borrow_handle::<Mutex<LocationCache>>(cache_handle) }) else {
        return 0;
    };
    cache
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .size_at(now_ms) as jint
}

/// JNI implementation of `NetworkLocationNative.nativeCacheDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeCacheDestroy<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    cache_handle: jlong,
) {
    // SAFETY: Java `NativeLocationCache.close()` zeroes the handle under monitor before calling this.
    unsafe { destroy_handle::<Mutex<LocationCache>>(cache_handle) };
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterCreate(long, int, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterCreate<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    min_interval_ms: jlong,
    max_requests_per_window: jint,
    window_ms: jlong,
) -> jlong {
    let limiter =
        RateLimiter::with_manual_clock(min_interval_ms, max_requests_per_window, window_ms);
    into_handle(Mutex::new(limiter))
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterTryAcquire(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterTryAcquire<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    now_ms: jlong,
) -> jboolean {
    // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
    let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
        return false;
    };
    limiter
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .try_acquire_at(now_ms)
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterRemainingDelayMs(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterRemainingDelayMs<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    now_ms: jlong,
) -> jlong {
    // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
    let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
        return 0;
    };
    limiter
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .remaining_delay_ms_at(now_ms)
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterRecordNormalResponse(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterRecordNormalResponse<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
    let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
        return;
    };
    limiter
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .record_normal_response();
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterRecordServerBackoff(long, String, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterRecordServerBackoff<
    'local,
>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    retry_after_header: JString<'local>,
    now_ms: jlong,
) {
    env.with_env(|env| -> Result<()> {
        // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
        let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
            return Ok(());
        };
        let header = jstring_to_option(env, &retry_after_header)?;
        limiter
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .record_server_backoff_at(header.as_deref(), now_ms);
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterRecentRequestCount(long, long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterRecentRequestCount<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
    now_ms: jlong,
) -> jint {
    // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
    let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
        return 0;
    };
    limiter
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .recent_request_count_at(now_ms)
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterReset(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterReset<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: Handle is owned and synchronized by Java `NativeRateLimiter`.
    let Some(limiter) = (unsafe { borrow_handle::<Mutex<RateLimiter>>(handle) }) else {
        return;
    };
    limiter.lock().unwrap_or_else(|e| e.into_inner()).reset();
}

/// JNI implementation of `NetworkLocationNative.nativeRateLimiterDestroy(long)`.
#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub extern "system" fn Java_org_vibeos_location_network_core_NetworkLocationNative_nativeRateLimiterDestroy<
    'local,
>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    // SAFETY: Java `NativeRateLimiter.close()` zeroes the handle under monitor before calling this.
    unsafe { destroy_handle::<Mutex<RateLimiter>>(handle) };
}
