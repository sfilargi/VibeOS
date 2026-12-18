// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Configuration matching stock `/my_product/etc/wifisarconfig.xml`
//! (region table V2.18) on OnePlus 15R (CPH2771 / macan).

use std::collections::HashSet;
use std::fmt;
use std::io::Read;
use std::num::ParseIntError;

use xml::reader::{EventReader, XmlEvent};

use crate::CountryGroup;

// Exact lists from /my_product/etc/wifisarconfig.xml (regions version V2.18).
const MACAN_EU_COUNTRIES: [&str; 45] = [
    "TR", "RU", "KZ", "UZ", "UA", "LI", "BG", "EE", "HR", "CY", "LV", "LT", "MT", "GR", "CZ", "SK",
    "PL", "RO", "HU", "MD", "CH", "RS", "BA", "KV", "MK", "ME", "GB", "NO", "IS", "DE", "IE", "IT",
    "ES", "PT", "NL", "DK", "SE", "FI", "LU", "BE", "AT", "SI", "FR", "AU", "NZ",
];

const MACAN_CE_COUNTRIES: [&str; 41] = [
    "TW", "ID", "VN", "TH", "SG", "LK", "PK", "BD", "MM", "NP", "LA", "HK", "KH", "PH", "MY", "AE",
    "OM", "BH", "QA", "KW", "SA", "EG", "DZ", "TZ", "GH", "KE", "MA", "ZA", "NG", "TN", "ZM", "YE",
    "AF", "PS", "LB", "SY", "IQ", "JO", "IL", "JP", "BR",
];

const MACAN_FCC_COUNTRIES: [&str; 19] = [
    "CA", "US", "DM", "DO", "CR", "CO", "HN", "SV", "GT", "VE", "EC", "BO", "PA", "PY", "UY", "AR",
    "PE", "MX", "CL",
];

const MACAN_DC_SAR_REGIONS: [&str; 4] = ["CE", "EU", "FCC", "INDIA"];

const MACAN_DC_THRESHOLDS: [i64; 3] = [20, 40, 60];
const MACAN_DC_THRESHOLD_OFFSET: i32 = 10;

/// Matches Java `String.trim()`, stripping leading and trailing code points `<= '\u{0020}'`.
pub(crate) fn trim_java(s: &str) -> &str {
    s.trim_matches(|c: char| c <= '\u{0020}')
}

/// Error returned by [`WifiSarConfig::parse_xml`].
#[derive(Debug)]
pub enum ConfigParseError {
    /// Underlying XML parsing failure from `xml-rs`.
    Xml(xml::reader::Error),
    /// Invalid integer in `Oplus_DC_SAR_Duty_Thresholds` or `Oplus_DC_SAR_Duty_Threshold_Offset`.
    InvalidInt(ParseIntError),
}

impl fmt::Display for ConfigParseError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Xml(e) => write!(f, "XML parse error: {e}"),
            Self::InvalidInt(e) => write!(f, "invalid integer in wifisarconfig.xml: {e}"),
        }
    }
}

impl std::error::Error for ConfigParseError {}

impl From<xml::reader::Error> for ConfigParseError {
    fn from(err: xml::reader::Error) -> Self {
        Self::Xml(err)
    }
}

impl From<ParseIntError> for ConfigParseError {
    fn from(err: ParseIntError) -> Self {
        Self::InvalidInt(err)
    }
}

/// Configuration matching stock `/my_product/etc/wifisarconfig.xml`
/// (region table V2.18) on OnePlus 15R (CPH2771 / macan, firmware 17.0.1.200EX01).
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct WifiSarConfig {
    eu_countries: HashSet<String>,
    ce_countries: HashSet<String>,
    fcc_countries: HashSet<String>,
    inde_countries: HashSet<String>,
    dc_sar_enabled: bool,
    dc_sar_regions: HashSet<String>,
    dc_duty_thresholds: Vec<i64>,
    dc_duty_threshold_offset: i32,
}

enum CaptureKind {
    Region(String),
    Module(String),
}

struct ActiveCapture {
    kind: CaptureKind,
    depth: usize,
    text: String,
}

impl WifiSarConfig {
    /// Constructs a configuration with explicit region sets and DC SAR parameters.
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        eu_countries: HashSet<String>,
        ce_countries: HashSet<String>,
        fcc_countries: HashSet<String>,
        inde_countries: HashSet<String>,
        dc_sar_enabled: bool,
        dc_sar_regions: HashSet<String>,
        dc_duty_thresholds: Vec<i64>,
        dc_duty_threshold_offset: i32,
    ) -> Self {
        Self {
            eu_countries,
            ce_countries,
            fcc_countries,
            inde_countries,
            dc_sar_enabled,
            dc_sar_regions,
            dc_duty_thresholds,
            dc_duty_threshold_offset,
        }
    }

    /// Returns the stock CPH2771 configuration from `/my_product/etc/wifisarconfig.xml`.
    pub fn macan_default() -> Self {
        Self {
            eu_countries: MACAN_EU_COUNTRIES.iter().map(|&s| s.to_owned()).collect(),
            ce_countries: MACAN_CE_COUNTRIES.iter().map(|&s| s.to_owned()).collect(),
            fcc_countries: MACAN_FCC_COUNTRIES.iter().map(|&s| s.to_owned()).collect(),
            inde_countries: HashSet::new(),
            dc_sar_enabled: true,
            dc_sar_regions: MACAN_DC_SAR_REGIONS.iter().map(|&s| s.to_owned()).collect(),
            dc_duty_thresholds: MACAN_DC_THRESHOLDS.to_vec(),
            dc_duty_threshold_offset: MACAN_DC_THRESHOLD_OFFSET,
        }
    }

    /// Parses a stock OxygenOS `/my_product/etc/wifisarconfig.xml` stream.
    ///
    /// Matches `com.oplus.server.wifi.sar.v2.ConfigParser` and the original
    /// `WifiSarConfig.parseXml`:
    /// `<regions><region list="Region CE|EU|FCC|INDE">...</region></regions>`
    /// and `<modules><module hardware="Oplus_DC_SAR_*">...</module></modules>`.
    ///
    /// Uses the in-tree `xml-rs` (`libxml_rust`) pull parser following
    /// `frameworks/native/services/hidservice/rust/permission_store.rs:24`.
    pub fn parse_xml<R: Read>(input: R) -> Result<Self, ConfigParseError> {
        let mut eu = HashSet::new();
        let mut ce = HashSet::new();
        let mut fcc = HashSet::new();
        let mut inde = HashSet::new();
        let mut dc_enabled = false;
        let mut dc_regions = HashSet::new();
        let mut dc_thresholds = MACAN_DC_THRESHOLDS.to_vec();
        let mut dc_offset = MACAN_DC_THRESHOLD_OFFSET;

        let parser = EventReader::new(input);
        let mut depth: usize = 0;
        let mut captures: Vec<ActiveCapture> = Vec::new();

        for event in parser {
            match event? {
                XmlEvent::StartElement {
                    name, attributes, ..
                } => {
                    depth += 1;
                    if name.prefix.is_none() && name.local_name == "region" {
                        let list_attr = attributes
                            .into_iter()
                            .find(|a| a.name.prefix.is_none() && a.name.local_name == "list")
                            .map(|a| a.value)
                            .unwrap_or_default();
                        captures.push(ActiveCapture {
                            kind: CaptureKind::Region(list_attr),
                            depth,
                            text: String::new(),
                        });
                    } else if name.prefix.is_none() && name.local_name == "module" {
                        let hw_attr = attributes
                            .into_iter()
                            .find(|a| a.name.prefix.is_none() && a.name.local_name == "hardware")
                            .map(|a| a.value)
                            .unwrap_or_default();
                        captures.push(ActiveCapture {
                            kind: CaptureKind::Module(hw_attr),
                            depth,
                            text: String::new(),
                        });
                    }
                }
                XmlEvent::Characters(s) | XmlEvent::CData(s) | XmlEvent::Whitespace(s) => {
                    for cap in &mut captures {
                        cap.text.push_str(&s);
                    }
                }
                XmlEvent::EndElement { .. } => {
                    if let Some(cap) = captures.pop_if(|cap| cap.depth == depth) {
                        match cap.kind {
                            CaptureKind::Region(list_attr) => {
                                let codes = parse_csv_upper(&cap.text);
                                match list_attr.as_str() {
                                    "Region EU" => eu.extend(codes),
                                    "Region CE" => ce.extend(codes),
                                    "Region FCC" => fcc.extend(codes),
                                    "Region INDE" => inde.extend(codes),
                                    _ => {}
                                }
                            }
                            CaptureKind::Module(hw) => {
                                let val = trim_java(&cap.text);
                                match hw.as_str() {
                                    "Oplus_DC_SAR_Enable" => {
                                        dc_enabled = val.eq_ignore_ascii_case("enable");
                                    }
                                    "Oplus_DC_SAR_Region" => {
                                        dc_regions.extend(parse_csv_upper(val));
                                    }
                                    "Oplus_DC_SAR_Duty_Thresholds" => {
                                        dc_thresholds = parse_long_csv(val)?;
                                    }
                                    "Oplus_DC_SAR_Duty_Threshold_Offset" => {
                                        dc_offset = val.parse::<i32>()?;
                                    }
                                    _ => {}
                                }
                            }
                        }
                    }
                    depth = depth.saturating_sub(1);
                }
                _ => {}
            }
        }

        Ok(Self::new(
            eu,
            ce,
            fcc,
            inde,
            dc_enabled,
            dc_regions,
            dc_thresholds,
            dc_offset,
        ))
    }

    /// Maps an ISO-3166 alpha-2 country code to its stock [`CountryGroup`],
    /// or `None` if unlisted (stock leaves the country bits unchanged and sets
    /// `current_region = ""`).
    pub fn map_country(&self, country_code: Option<&str>) -> Option<CountryGroup> {
        let raw = country_code?;
        let cc = trim_java(raw).to_uppercase();
        if cc.is_empty() {
            return None;
        }
        if cc == "IN" {
            return Some(CountryGroup::India);
        }
        if self.inde_countries.contains(&cc) {
            return Some(CountryGroup::Inde);
        }
        if self.eu_countries.contains(&cc) {
            return Some(CountryGroup::Eu);
        }
        if self.ce_countries.contains(&cc) {
            return Some(CountryGroup::Ce);
        }
        if self.fcc_countries.contains(&cc) {
            return Some(CountryGroup::Fcc);
        }
        if cc == "CN" {
            return Some(CountryGroup::Cn);
        }
        None
    }

    /// Returns the EU country set.
    pub fn eu_countries(&self) -> &HashSet<String> {
        &self.eu_countries
    }

    /// Returns the CE country set.
    pub fn ce_countries(&self) -> &HashSet<String> {
        &self.ce_countries
    }

    /// Returns the FCC country set.
    pub fn fcc_countries(&self) -> &HashSet<String> {
        &self.fcc_countries
    }

    /// Returns the INDE country set.
    pub fn inde_countries(&self) -> &HashSet<String> {
        &self.inde_countries
    }

    /// Returns whether Duty-Cycle SAR is enabled in config.
    pub fn is_dc_sar_enabled(&self) -> bool {
        self.dc_sar_enabled
    }

    /// Returns `true` if DC SAR is enabled and `region_name` is in the
    /// configured DC SAR regions (case-insensitive, without trimming, matching
    /// `WifiSarConfig.isDcSarRegion`).
    pub fn is_dc_sar_region(&self, region_name: Option<&str>) -> bool {
        if !self.dc_sar_enabled {
            return false;
        }
        let Some(name) = region_name else {
            return false;
        };
        if name.is_empty() {
            return false;
        }
        self.dc_sar_regions.contains(&name.to_uppercase())
    }

    /// Returns the configured DC SAR region names.
    pub fn dc_sar_regions(&self) -> &HashSet<String> {
        &self.dc_sar_regions
    }

    /// Returns the configured DC SAR duty thresholds (%).
    pub fn dc_duty_thresholds(&self) -> &[i64] {
        &self.dc_duty_thresholds
    }

    /// Returns the configured DC SAR hysteresis offset (%).
    pub fn dc_duty_threshold_offset(&self) -> i32 {
        self.dc_duty_threshold_offset
    }
}

fn parse_csv_upper(csv: &str) -> HashSet<String> {
    let mut out = HashSet::new();
    for part in csv.split(',') {
        let trimmed = trim_java(part).to_uppercase();
        if !trimmed.is_empty() {
            out.insert(trimmed);
        }
    }
    out
}

fn parse_long_csv(csv: &str) -> Result<Vec<i64>, ParseIntError> {
    let mut values = Vec::new();
    for part in csv.split(',') {
        let trimmed = trim_java(part);
        if !trimmed.is_empty() {
            values.push(trimmed.parse::<i64>()?);
        }
    }
    Ok(values)
}
