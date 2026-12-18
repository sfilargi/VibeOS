// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Parser for Ichnaea/BeaconDB `/v1/geolocate` JSON responses:
//! `{"location":{"lat":...,"lng":...},"accuracy":...}`.
//!
//! Validates coordinate ranges and finite positive accuracy; returns `None` on any
//! malformed, deeply nested (> 16 levels in skipped values), trailing-data, or
//! out-of-range response.

use std::fmt;

use serde::de::{self, Deserialize, DeserializeSeed, Deserializer, MapAccess, SeqAccess, Visitor};

use crate::types::BeaconDbFix;

/// Lower clamp bound for reported horizontal accuracy (meters).
pub const MIN_ACCURACY_METERS: f32 = 10.0;
/// Upper clamp bound for reported horizontal accuracy (meters).
pub const MAX_ACCURACY_METERS: f32 = 1_000_000.0;

const MAX_SKIP_DEPTH: u8 = 16;

/// Parses a BeaconDB `/v1/geolocate` JSON response into a validated [`BeaconDbFix`].
/// Returns `None` on `None`, empty input, malformed JSON, missing required fields,
/// out-of-range coordinates, non-positive/non-finite accuracy, excessive nesting in
/// skipped values, or trailing non-whitespace characters.
pub fn parse(json: Option<&str>) -> Option<BeaconDbFix> {
    let json = json?;
    if json.is_empty() {
        return None;
    }
    let raw: RawResponse = serde_json::from_str(json).ok()?;
    let lat = raw.lat;
    let lng = raw.lng;
    let accuracy = raw.accuracy;
    if !lat.is_finite() || !(-90.0..=90.0).contains(&lat) {
        return None;
    }
    if !lng.is_finite() || !(-180.0..=180.0).contains(&lng) {
        return None;
    }
    if !accuracy.is_finite() || accuracy <= 0.0 {
        return None;
    }
    let acc = accuracy.clamp(
        f64::from(MIN_ACCURACY_METERS),
        f64::from(MAX_ACCURACY_METERS),
    ) as f32;
    Some(BeaconDbFix::new(lat, lng, acc))
}

struct RawResponse {
    lat: f64,
    lng: f64,
    accuracy: f64,
}

impl<'de> Deserialize<'de> for RawResponse {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        struct RootVisitor;

        impl<'de> Visitor<'de> for RootVisitor {
            type Value = RawResponse;

            fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
                f.write_str("a BeaconDB response JSON object")
            }

            fn visit_map<A: MapAccess<'de>>(self, mut map: A) -> Result<Self::Value, A::Error> {
                let mut lat: Option<f64> = None;
                let mut lng: Option<f64> = None;
                let mut accuracy: Option<f64> = None;

                while let Some(key) = map.next_key::<String>()? {
                    match key.as_str() {
                        "location" => {
                            let loc: RawLocation = map.next_value()?;
                            lat = Some(loc.lat);
                            lng = Some(loc.lng);
                        }
                        "accuracy" => {
                            let v: f64 = map.next_value()?;
                            accuracy = Some(v);
                        }
                        _ => {
                            map.next_value_seed(SkipValue(0))?;
                        }
                    }
                }

                match (lat, lng, accuracy) {
                    (Some(lat), Some(lng), Some(accuracy)) => {
                        Ok(RawResponse { lat, lng, accuracy })
                    }
                    _ => Err(de::Error::custom(
                        "missing required location/accuracy fields",
                    )),
                }
            }
        }

        deserializer.deserialize_map(RootVisitor)
    }
}

struct RawLocation {
    lat: f64,
    lng: f64,
}

impl<'de> Deserialize<'de> for RawLocation {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        struct LocationVisitor;

        impl<'de> Visitor<'de> for LocationVisitor {
            type Value = RawLocation;

            fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
                f.write_str("a BeaconDB location JSON object")
            }

            fn visit_map<A: MapAccess<'de>>(self, mut map: A) -> Result<Self::Value, A::Error> {
                let mut lat: Option<f64> = None;
                let mut lng: Option<f64> = None;

                while let Some(key) = map.next_key::<String>()? {
                    match key.as_str() {
                        "lat" => {
                            let v: f64 = map.next_value()?;
                            lat = Some(v);
                        }
                        "lng" => {
                            let v: f64 = map.next_value()?;
                            lng = Some(v);
                        }
                        _ => {
                            map.next_value_seed(SkipValue(0))?;
                        }
                    }
                }

                match (lat, lng) {
                    (Some(lat), Some(lng)) => Ok(RawLocation { lat, lng }),
                    _ => Err(de::Error::custom("missing required lat/lng fields")),
                }
            }
        }

        deserializer.deserialize_map(LocationVisitor)
    }
}

/// Depth-bounded JSON value skipper matching Java `BeaconDbResponseParser.skipValue(int depth)`:
/// rejects any non-empty container whose children exceed `MAX_SKIP_DEPTH` (16).
struct SkipValue(u8);

impl<'de> DeserializeSeed<'de> for SkipValue {
    type Value = ();

    fn deserialize<D: Deserializer<'de>>(self, deserializer: D) -> Result<(), D::Error> {
        if self.0 > MAX_SKIP_DEPTH {
            return Err(de::Error::custom("JSON skip nesting depth exceeded"));
        }
        deserializer.deserialize_any(self)
    }
}

impl<'de> Visitor<'de> for SkipValue {
    type Value = ();

    fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("any valid JSON value")
    }

    fn visit_bool<E: de::Error>(self, _v: bool) -> Result<(), E> {
        Ok(())
    }

    fn visit_i64<E: de::Error>(self, _v: i64) -> Result<(), E> {
        Ok(())
    }

    fn visit_u64<E: de::Error>(self, _v: u64) -> Result<(), E> {
        Ok(())
    }

    fn visit_f64<E: de::Error>(self, _v: f64) -> Result<(), E> {
        Ok(())
    }

    fn visit_str<E: de::Error>(self, _v: &str) -> Result<(), E> {
        Ok(())
    }

    fn visit_unit<E: de::Error>(self) -> Result<(), E> {
        Ok(())
    }

    fn visit_none<E: de::Error>(self) -> Result<(), E> {
        Ok(())
    }

    fn visit_seq<A: SeqAccess<'de>>(self, mut seq: A) -> Result<(), A::Error> {
        while seq
            .next_element_seed(SkipValue(self.0.saturating_add(1)))?
            .is_some()
        {}
        Ok(())
    }

    fn visit_map<A: MapAccess<'de>>(self, mut map: A) -> Result<(), A::Error> {
        while map.next_key::<de::IgnoredAny>()?.is_some() {
            map.next_value_seed(SkipValue(self.0.saturating_add(1)))?;
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn assert_close_f64(expected: f64, actual: f64, eps: f64) {
        assert!(
            (expected - actual).abs() <= eps,
            "expected {expected} +/- {eps}, got {actual}"
        );
    }

    fn assert_close_f32(expected: f32, actual: f32, eps: f32) {
        assert!(
            (expected - actual).abs() <= eps,
            "expected {expected} +/- {eps}, got {actual}"
        );
    }

    #[test]
    fn parses_valid_response() {
        let fix = parse(Some(
            "{\"location\": {\"lat\": 37.7749, \"lng\": -122.4194}, \"accuracy\": 45.2}",
        ))
        .expect("expected valid fix");
        assert_close_f64(37.7749, fix.latitude, 1e-6);
        assert_close_f64(-122.4194, fix.longitude, 1e-6);
        assert_close_f32(45.2, fix.accuracy_meters, 1e-3);
    }

    #[test]
    fn ignores_extra_fields_and_handles_scientific_notation() {
        let fix = parse(Some(concat!(
            "{\"fallback\":\"lacf\",\"extra\":[1,true,null,{\"a\":\"b\"}],",
            "\"accuracy\":1.5e2,\"location\":{\"lng\":13.405,\"lat\":52.52}}"
        )))
        .expect("expected valid fix");
        assert_close_f64(52.52, fix.latitude, 1e-6);
        assert_close_f64(13.405, fix.longitude, 1e-6);
        assert_close_f32(150.0, fix.accuracy_meters, 1e-3);
    }

    #[test]
    fn clamps_tiny_and_huge_accuracy() {
        let tiny = parse(Some(
            "{\"location\":{\"lat\":1.0,\"lng\":2.0},\"accuracy\":0.5}",
        ))
        .expect("expected tiny fix");
        assert_close_f32(MIN_ACCURACY_METERS, tiny.accuracy_meters, 1e-3);

        let huge = parse(Some(
            "{\"location\":{\"lat\":1.0,\"lng\":2.0},\"accuracy\":99999999}",
        ))
        .expect("expected huge fix");
        assert_close_f32(MAX_ACCURACY_METERS, huge.accuracy_meters, 1e-3);
    }

    #[test]
    fn rejects_invalid_or_out_of_range_responses() {
        assert_eq!(parse(None), None);
        assert_eq!(parse(Some("")), None);
        assert_eq!(parse(Some("{}")), None);
        assert_eq!(parse(Some("{\"error\":{\"code\":404}}")), None);
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":91.0,\"lng\":0.0},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":0.0,\"lng\":-181.0},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":0}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":-10}"
            )),
            None
        );
        assert_eq!(
            parse(Some("{\"location\":{\"lat\":10.0},\"accuracy\":50}")),
            None
        );
        assert_eq!(
            parse(Some("{\"location\":{\"lat\":10.0,\"lng\":20.0}}")),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":50} trailing"
            )),
            None
        );
    }

    #[test]
    fn handles_boundary_coordinates_and_numbers() {
        // Exact boundary coordinates and negative zero.
        let poles = parse(Some(
            "{\"location\":{\"lat\":-90.0,\"lng\":180.0},\"accuracy\":10.0}",
        ))
        .expect("south pole / antimeridian valid");
        assert_eq!(poles.latitude, -90.0);
        assert_eq!(poles.longitude, 180.0);
        assert_eq!(poles.accuracy_meters, 10.0);

        let north = parse(Some(
            "{\"location\":{\"lat\":90,\"lng\":-180},\"accuracy\":1E+6}",
        ))
        .expect("north pole / -180 valid");
        assert_eq!(north.latitude, 90.0);
        assert_eq!(north.longitude, -180.0);
        assert_eq!(north.accuracy_meters, 1_000_000.0);

        let neg_zero = parse(Some(
            "{\"location\":{\"lat\":-0.0,\"lng\":-0},\"accuracy\":2.5e-1}",
        ))
        .expect("negative zero lat/lng valid");
        assert_eq!(neg_zero.latitude, 0.0);
        assert_eq!(neg_zero.longitude, 0.0);
        assert_eq!(neg_zero.accuracy_meters, MIN_ACCURACY_METERS);

        // Invalid number syntax / non-finite / -0 accuracy rejected.
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":-0.0}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":+1,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":01,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1.,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":.5,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1e,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1e400,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":1e400}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":NaN,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
    }

    #[test]
    fn handles_string_escapes_and_rejects_control_chars() {
        // Escaped keys and all JSON string escapes in skipped fields.
        let escaped = concat!(
            "{\"\\u006cocation\":{\"\\u006cat\":12.5,\"lng\":-34.5,\"note\":\"a\\\"\\\\\\/\\b\\f\\n\\r\\t\\u0041\"},",
            "\"accuracy\":25,\"emoji\":\"\\uD83D\\uDE00\"}"
        );
        let fix = parse(Some(escaped)).expect("valid escapes");
        assert_eq!(fix.latitude, 12.5);
        assert_eq!(fix.longitude, -34.5);
        assert_eq!(fix.accuracy_meters, 25.0);

        // Reject unescaped control char (< 0x20), invalid escape, truncated unicode escape.
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50,\"bad\":\"a\nb\"}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50,\"bad\":\"\\x20\"}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50,\"bad\":\"\\u123\"}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50,\"bad\":\"\\u123g\"}"
            )),
            None
        );
    }

    #[test]
    fn rejects_nulls_wrong_types_trailing_commas_and_non_object_roots() {
        assert_eq!(parse(Some("[]")), None);
        assert_eq!(parse(Some("null")), None);
        assert_eq!(parse(Some("123")), None);
        assert_eq!(parse(Some("\"hello\"")), None);
        assert_eq!(parse(Some("{\"location\":null,\"accuracy\":50}")), None);
        assert_eq!(parse(Some("{\"location\":[1,2],\"accuracy\":50}")), None);
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":null,\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":\"1\",\"lng\":2},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":null}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":\"50\"}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2,},\"accuracy\":50}"
            )),
            None
        );
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50,}"
            )),
            None
        );
        // Leading/trailing whitespace is allowed.
        let ws = parse(Some(
            " \t\r\n{\"location\":{\"lat\":1,\"lng\":2},\"accuracy\":50}\r\n\t ",
        ));
        assert!(ws.is_some());
    }

    #[test]
    fn duplicate_keys_match_java_last_wins_semantics() {
        let dup_coords = parse(Some(
            "{\"location\":{\"lat\":999,\"lat\":10.0,\"lng\":20.0},\"accuracy\":30,\"accuracy\":40}",
        ))
        .expect("last lat and accuracy win");
        assert_eq!(dup_coords.latitude, 10.0);
        assert_eq!(dup_coords.longitude, 20.0);
        assert_eq!(dup_coords.accuracy_meters, 40.0);

        let dup_loc = parse(Some(
            "{\"location\":{\"lat\":1,\"lng\":2},\"location\":{\"lat\":3,\"lng\":4},\"accuracy\":50}",
        ))
        .expect("second valid location wins");
        assert_eq!(dup_loc.latitude, 3.0);
        assert_eq!(dup_loc.longitude, 4.0);

        // Second location missing lng must fail (matches Java readLocationObject).
        assert_eq!(
            parse(Some(
                "{\"location\":{\"lat\":1,\"lng\":2},\"location\":{\"lat\":3},\"accuracy\":50}"
            )),
            None
        );
    }

    #[test]
    fn skip_value_enforces_exact_depth_16_limit() {
        // 16 nested arrays around a scalar: outermost is depth 0, scalar is depth 16 -> accepted.
        let depth_16_scalar = format!(
            "{{\"extra\":{}1{},\"location\":{{\"lat\":1,\"lng\":2}},\"accuracy\":50}}",
            "[".repeat(16),
            "]".repeat(16)
        );
        assert!(parse(Some(&depth_16_scalar)).is_some());

        // 17 nested empty arrays: 17th `[]` is at depth 16 and has no elements -> accepted.
        let depth_17_empty = format!(
            "{{\"extra\":{}{},\"location\":{{\"lat\":1,\"lng\":2}},\"accuracy\":50}}",
            "[".repeat(17),
            "]".repeat(17)
        );
        assert!(parse(Some(&depth_17_empty)).is_some());

        // 17 nested arrays around a scalar: scalar is at depth 17 (> 16) -> rejected.
        let depth_17_scalar = format!(
            "{{\"extra\":{}1{},\"location\":{{\"lat\":1,\"lng\":2}},\"accuracy\":50}}",
            "[".repeat(17),
            "]".repeat(17)
        );
        assert_eq!(parse(Some(&depth_17_scalar)), None);

        // Extra fields inside location reset skip depth to 0 (matching Java line 115).
        let in_location = format!(
            "{{\"location\":{{\"lat\":1,\"lng\":2,\"extra\":{}true{}}},\"accuracy\":50}}",
            "[".repeat(16),
            "]".repeat(16)
        );
        assert!(parse(Some(&in_location)).is_some());

        let in_location_too_deep = format!(
            "{{\"location\":{{\"lat\":1,\"lng\":2,\"extra\":{}true{}}},\"accuracy\":50}}",
            "[".repeat(17),
            "]".repeat(17)
        );
        assert_eq!(parse(Some(&in_location_too_deep)), None);
    }
}
