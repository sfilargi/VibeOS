// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

//! Parser and incremental command engine for stock edge-touch (node 23 -> node 8) and
//! effect-touch / touch-scene (node 187 -> node 188) XML configs.
//!
//! Ported 1:1 from `TouchParamConfig.java`, matching stock `OplusGestureUI` `ha/{a,b,c}.java`,
//! `fa/{b,c}.java`, and `ga/a.java`. Uses `libxml_rust` (`xml::reader::EventReader`), matching
//! AOSP `frameworks/native/services/hidservice/rust/permission_store.rs`.

use std::collections::HashMap;
use xml::attribute::OwnedAttribute;
use xml::reader::{EventReader, ParserConfig, XmlEvent};

use crate::trim_java;

/// Delimiter separating incremental HAL commands.
pub const DELIMITER: &str = ";";

/// Stock maximum command payload length (`ga/a.java:831`, `ja/a.java:765`).
pub const MAX_PAYLOAD_LEN: usize = 38_912;

/// Insertion-ordered string map preserving exact Java `LinkedHashMap<String, String>` semantics
/// (overwriting an existing key updates its value in place without moving its slot).
#[derive(Clone, Debug, Default)]
struct OrderedMap {
    entries: Vec<(String, String)>,
    index: HashMap<String, usize>,
}

impl OrderedMap {
    fn insert(&mut self, key: String, value: String) {
        if let Some(&idx) = self.index.get(&key) {
            self.entries[idx].1 = value;
        } else {
            let idx = self.entries.len();
            self.index.insert(key.clone(), idx);
            self.entries.push((key, value));
        }
    }

    fn get(&self, key: &str) -> Option<&str> {
        self.index.get(key).map(|&idx| self.entries[idx].1.as_str())
    }

    fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }

    fn len(&self) -> usize {
        self.entries.len()
    }

    fn values(&self) -> impl Iterator<Item = &str> {
        self.entries.iter().map(|(_, v)| v.as_str())
    }

    fn iter(&self) -> impl Iterator<Item = (&str, &str)> {
        self.entries.iter().map(|(k, v)| (k.as_str(), v.as_str()))
    }
}

#[derive(Clone, Debug)]
struct DeviceConfig {
    gear: i32,
    device_id: i32,
    defaults: OrderedMap,
    rules: HashMap<String, OrderedMap>,
}

impl DeviceConfig {
    fn new(gear: i32, device_id: i32) -> Self {
        Self {
            gear,
            device_id,
            defaults: OrderedMap::default(),
            rules: HashMap::new(),
        }
    }
}

/// Parsed edge-touch or effect-touch XML configuration and incremental command state machine.
#[derive(Clone, Debug)]
pub struct TouchParamConfig {
    version: i32,
    configs: Vec<DeviceConfig>,
    min_gear: i32,
    max_gear: i32,
    active: Option<usize>,
    pending_restore: Vec<String>,
    at_defaults: bool,
}

impl TouchParamConfig {
    fn new(version: i32, configs: Vec<DeviceConfig>, min_gear: i32, max_gear: i32) -> Self {
        let mut cfg = Self {
            version,
            configs,
            min_gear,
            max_gear,
            active: None,
            pending_restore: Vec::new(),
            at_defaults: false,
        };
        cfg.select_gear(0, 0);
        cfg
    }

    /// Returns the `<version>` integer from the XML (or `0` if absent/invalid).
    pub fn version(&self) -> i32 {
        self.version
    }

    /// Returns the minimum parsed gear value.
    pub fn min_gear(&self) -> i32 {
        self.min_gear
    }

    /// Returns the maximum parsed gear value.
    pub fn max_gear(&self) -> i32 {
        self.max_gear
    }

    /// Returns `true` when more than one gear level is defined.
    pub fn has_multiple_gears(&self) -> bool {
        self.max_gear > self.min_gear
    }

    /// Returns `true` when an active device config with non-empty defaults is selected.
    pub fn has_config(&self) -> bool {
        self.active_config().is_some_and(|c| !c.defaults.is_empty())
    }

    /// Selects the config matching `(gear, device_id)`. Out-of-range gear falls back to
    /// [`Self::min_gear`], matching stock `ga/a.java:423-431`.
    pub fn select_gear(&mut self, gear: i32, device_id: i32) -> bool {
        let clamped = if gear < self.min_gear || gear > self.max_gear {
            self.min_gear
        } else {
            gear
        };
        self.active = self
            .configs
            .iter()
            .position(|c| c.gear == clamped && c.device_id == device_id);
        self.pending_restore.clear();
        self.at_defaults = false;
        self.active.is_some()
    }

    /// All base default commands joined by `";"`, resetting pending incremental restores.
    pub fn reset_to_defaults(&mut self) -> Option<String> {
        self.pending_restore.clear();
        let active_idx = self.active?;
        if self.configs[active_idx].defaults.is_empty() {
            return None;
        }
        self.at_defaults = true;
        let cmds: Vec<&str> = self.configs[active_idx].defaults.values().collect();
        join_if_fits(&cmds)
    }

    /// Computes the command payload to write when the foreground app/activity changes.
    /// Returns `None` if no write is needed (no config, or already at defaults and unmatched).
    pub fn on_foreground_changed(
        &mut self,
        pkg: Option<&str>,
        activity: Option<&str>,
        fullscreen: bool,
    ) -> Option<String> {
        let active_idx = self.active?;
        if self.configs[active_idx].defaults.is_empty() {
            return None;
        }
        let Some(pkg) = pkg.filter(|p| !p.is_empty()) else {
            if self.at_defaults && self.pending_restore.is_empty() {
                return None;
            }
            return self.reset_to_defaults();
        };
        if !fullscreen {
            if self.at_defaults && self.pending_restore.is_empty() {
                return None;
            }
            return self.reset_to_defaults();
        }

        let mut rule_key: Option<String> = None;
        if let Some(act) = activity.filter(|a| !a.is_empty()) {
            let act_key = format!("{pkg}{act}");
            if self.configs[active_idx].rules.contains_key(&act_key) {
                rule_key = Some(act_key);
            }
        }
        if rule_key.is_none() {
            let def_key = format!("{pkg}default");
            if self.configs[active_idx].rules.contains_key(&def_key) {
                rule_key = Some(def_key);
            }
        }

        let Some(key) = rule_key else {
            if self.at_defaults && self.pending_restore.is_empty() {
                return None;
            }
            return self.reset_to_defaults();
        };
        if self.configs[active_idx]
            .rules
            .get(&key)
            .is_none_or(OrderedMap::is_empty)
        {
            if self.at_defaults && self.pending_restore.is_empty() {
                return None;
            }
            return self.reset_to_defaults();
        }
        self.apply_overrides_for_key(active_idx, &key)
    }

    /// Applies a named synthetic package scene (such as stock's `"oplus.inputting_method"`
    /// in `vnd_touch_scene_config_main.xml`), matching stock `ja/a.java#n(String)`.
    /// Returns `None` without resetting defaults if the XML has no rule for `scene_pkg`.
    pub fn apply_scene(&mut self, scene_pkg: Option<&str>) -> Option<String> {
        let active_idx = self.active?;
        if self.configs[active_idx].defaults.is_empty() {
            return None;
        }
        let scene_pkg = scene_pkg.filter(|s| !s.is_empty())?;
        let key = format!("{scene_pkg}default");
        if self.configs[active_idx]
            .rules
            .get(&key)
            .is_none_or(OrderedMap::is_empty)
        {
            return None;
        }
        self.apply_overrides_for_key(active_idx, &key)
    }

    fn apply_overrides_for_key(&mut self, active_idx: usize, key: &str) -> Option<String> {
        let active = &self.configs[active_idx];
        let overrides = active.rules.get(key)?;
        let mut new_cmds: Vec<&str> = Vec::with_capacity(overrides.len());
        let mut next_restore: Vec<String> = Vec::with_capacity(overrides.len());
        for (name, value) in overrides.iter() {
            new_cmds.push(value);
            if let Some(def) = active.defaults.get(name) {
                next_restore.push(def.to_owned());
            }
        }
        if new_cmds.is_empty() {
            return None;
        }
        let mut to_write: Vec<&str> =
            Vec::with_capacity(self.pending_restore.len() + new_cmds.len());
        for r in &self.pending_restore {
            to_write.push(r.as_str());
        }
        to_write.extend_from_slice(&new_cmds);
        let result = join_if_fits(&to_write);
        self.pending_restore = next_restore;
        self.at_defaults = false;
        result
    }

    /// Returns the list of all base default commands for the active gear.
    pub fn default_commands(&self) -> Vec<String> {
        let Some(active) = self.active_config() else {
            return Vec::new();
        };
        active.defaults.values().map(str::to_owned).collect()
    }

    /// Returns the number of base default commands for the active gear.
    pub fn default_command_count(&self) -> usize {
        self.active_config().map_or(0, |c| c.defaults.len())
    }

    fn active_config(&self) -> Option<&DeviceConfig> {
        self.active.and_then(|idx| self.configs.get(idx))
    }

    /// Parses edge-touch or effect-touch XML into a [`TouchParamConfig`].
    pub fn parse(xml_str: &str) -> Result<Self, String> {
        let mut cursor = XmlCursor::new(xml_str);
        let mut version = 0;
        let mut min_gear = 0;
        let mut max_gear = 0;
        let mut configs = Vec::new();

        while let Some(ev) = cursor.next()? {
            match ev {
                XmlEvent::EndDocument => break,
                XmlEvent::StartElement {
                    name, attributes, ..
                } => {
                    let depth = cursor.depth();
                    if name.local_name == "version" {
                        let txt = read_next_text(&mut cursor, depth)?;
                        if let Ok(v) = trim_java(&txt).parse::<i32>() {
                            version = v;
                        }
                    } else if name.local_name == "device" {
                        if let Some(cfg) = parse_device(&mut cursor, depth, &attributes)? {
                            if cfg.gear < min_gear {
                                min_gear = cfg.gear;
                            }
                            if cfg.gear > max_gear {
                                max_gear = cfg.gear;
                            }
                            configs.push(cfg);
                        }
                    }
                }
                _ => {}
            }
        }
        Ok(Self::new(version, configs, min_gear, max_gear))
    }
}

fn join_if_fits(cmds: &[&str]) -> Option<String> {
    if cmds.is_empty() {
        return None;
    }
    let joined = cmds.join(DELIMITER);
    // Match Java String.length() (UTF-16 code units).
    if joined.encode_utf16().count() <= MAX_PAYLOAD_LEN {
        Some(joined)
    } else {
        None
    }
}

struct XmlCursor<'a> {
    reader: EventReader<&'a [u8]>,
    depth: usize,
}

impl<'a> XmlCursor<'a> {
    fn new(xml_str: &'a str) -> Self {
        let config = ParserConfig::new()
            .ignore_comments(true)
            .whitespace_to_characters(true);
        Self {
            reader: EventReader::new_with_config(xml_str.as_bytes(), config),
            depth: 0,
        }
    }

    fn depth(&self) -> usize {
        self.depth
    }

    fn next(&mut self) -> Result<Option<XmlEvent>, String> {
        match self.reader.next() {
            Ok(ev) => {
                match &ev {
                    XmlEvent::StartElement { .. } => self.depth += 1,
                    XmlEvent::EndElement { .. } => {
                        self.depth = self.depth.saturating_sub(1);
                    }
                    _ => {}
                }
                Ok(Some(ev))
            }
            Err(e) => Err(e.to_string()),
        }
    }
}

fn attr_value<'a>(attrs: &'a [OwnedAttribute], name: &str) -> Option<&'a str> {
    attrs
        .iter()
        .find(|a| a.name.namespace.is_none() && a.name.local_name == name)
        .map(|a| a.value.as_str())
}

fn read_next_text(cursor: &mut XmlCursor<'_>, start_depth: usize) -> Result<String, String> {
    let mut text = String::new();
    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::Characters(s) | XmlEvent::Whitespace(s) | XmlEvent::CData(s) => {
                text.push_str(&s);
            }
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => {
                return Ok(text);
            }
            XmlEvent::StartElement { name, .. } => {
                return Err(format!(
                    "unexpected start tag <{}> inside text element",
                    name.local_name
                ));
            }
            XmlEvent::EndDocument => {
                return Err("unexpected end of document inside text element".to_owned());
            }
            _ => {}
        }
    }
    Ok(text)
}

fn parse_device(
    cursor: &mut XmlCursor<'_>,
    start_depth: usize,
    attrs: &[OwnedAttribute],
) -> Result<Option<DeviceConfig>, String> {
    let name = attr_value(attrs, "name");
    let gear_attr = attr_value(attrs, "gear");
    let device_id_attr = attr_value(attrs, "device_id");
    let panel_id_attr = attr_value(attrs, "panel_id");

    if name != Some("default") || panel_id_attr.is_some() {
        skip_tag(cursor, start_depth)?;
        return Ok(None);
    }

    let gear = parse_int_or(gear_attr, 0);
    let device_id = parse_int_or(device_id_attr, 0);
    let mut cfg = DeviceConfig::new(gear, device_id);

    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::EndDocument => break,
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => break,
            XmlEvent::StartElement { name, .. } => {
                let d = cursor.depth();
                if name.local_name == "default" {
                    parse_commands_into(cursor, d, &mut cfg.defaults)?;
                } else if name.local_name == "packages" {
                    parse_packages(cursor, d, &mut cfg)?;
                }
            }
            _ => {}
        }
    }
    Ok(Some(cfg))
}

fn parse_packages(
    cursor: &mut XmlCursor<'_>,
    start_depth: usize,
    cfg: &mut DeviceConfig,
) -> Result<(), String> {
    let mut pkgs: Option<Vec<String>> = None;
    let mut pkg_default: Option<OrderedMap> = None;

    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::EndDocument => break,
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => break,
            XmlEvent::StartElement {
                name, attributes, ..
            } => {
                let d = cursor.depth();
                if name.local_name == "pkg_list" {
                    pkgs = Some(parse_pkg_list(cursor, d)?);
                } else if name.local_name == "default" {
                    let mut cmds = OrderedMap::default();
                    parse_commands_into(cursor, d, &mut cmds)?;
                    pkg_default = Some(cmds);
                } else if name.local_name == "activity" {
                    let pkg_name = attr_value(&attributes, "pkg_name").map(str::to_owned);
                    let act_name = attr_value(&attributes, "activity_name").map(str::to_owned);
                    let mut act_cmds = OrderedMap::default();
                    parse_commands_into(cursor, d, &mut act_cmds)?;
                    if let (Some(p), Some(a)) = (pkg_name, act_name) {
                        if !act_cmds.is_empty() {
                            cfg.rules.insert(format!("{p}{a}"), act_cmds);
                        }
                    }
                }
            }
            _ => {}
        }
    }

    if let (Some(pkgs), Some(pkg_default)) = (pkgs, pkg_default) {
        if !pkg_default.is_empty() {
            for pkg in pkgs {
                cfg.rules
                    .insert(format!("{pkg}default"), pkg_default.clone());
            }
        }
    }
    Ok(())
}

fn parse_pkg_list(cursor: &mut XmlCursor<'_>, start_depth: usize) -> Result<Vec<String>, String> {
    let mut pkgs = Vec::new();
    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::EndDocument => break,
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => break,
            XmlEvent::StartElement {
                name, attributes, ..
            } if name.local_name == "item" => {
                if let Some(pkg) = attr_value(&attributes, "name").filter(|s| !s.is_empty()) {
                    pkgs.push(pkg.to_owned());
                }
            }
            _ => {}
        }
    }
    Ok(pkgs)
}

fn parse_commands_into(
    cursor: &mut XmlCursor<'_>,
    start_depth: usize,
    out: &mut OrderedMap,
) -> Result<(), String> {
    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::EndDocument => break,
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => break,
            XmlEvent::StartElement {
                name, attributes, ..
            } if name.local_name == "command" => {
                if let (Some(k), Some(v)) = (
                    attr_value(&attributes, "name"),
                    attr_value(&attributes, "value"),
                ) {
                    out.insert(k.to_owned(), v.to_owned());
                }
            }
            _ => {}
        }
    }
    Ok(())
}

fn skip_tag(cursor: &mut XmlCursor<'_>, start_depth: usize) -> Result<(), String> {
    while let Some(ev) = cursor.next()? {
        match ev {
            XmlEvent::EndDocument => break,
            XmlEvent::EndElement { .. } if cursor.depth() < start_depth => break,
            _ => {}
        }
    }
    Ok(())
}

fn parse_int_or(s: Option<&str>, fallback: i32) -> i32 {
    s.and_then(|raw| trim_java(raw).parse::<i32>().ok())
        .unwrap_or(fallback)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::touch_node;
    use std::fs;
    use std::path::Path;

    // 1:1 port of TouchParamConfigTest.incrementalRestoreActivityPrecedenceAndMultiGear
    #[test]
    fn incremental_restore_activity_precedence_and_multi_gear() {
        let xml = r#"<filter-conf>
  <version>2026010101</version>
  <device name="default" gear="0">
    <default>
      <command name="p1" value="mod p1:10"/>
      <command name="p2" value="mod p2:20"/>
    </default>
    <packages>
      <pkg_list><item name="com.app.a"/></pkg_list>
      <default>
        <command name="p1" value="mod p1:99"/>
      </default>
      <activity pkg_name="com.app.a" activity_name="com.app.a.Special">
        <command name="p2" value="mod p2:88"/>
      </activity>
    </packages>
    <packages>
      <pkg_list><item name="com.app.b"/></pkg_list>
      <default>
        <command name="p2" value="mod p2:77"/>
      </default>
    </packages>
  </device>
  <device name="default" gear="1">
    <default>
      <command name="p1" value="mod p1:11"/>
    </default>
  </device>
  <device name="default" panel_id="999">
    <default><command name="p1" value="mod p1:ignored"/></default>
  </device>
</filter-conf>"#;

        let mut cfg = TouchParamConfig::parse(xml).expect("valid XML");
        assert_eq!(2026010101, cfg.version());
        assert_eq!(0, cfg.min_gear());
        assert_eq!(1, cfg.max_gear());
        assert!(cfg.has_multiple_gears());
        assert!(cfg.has_config());

        // Base defaults
        assert_eq!(
            Some("mod p1:10;mod p2:20".to_owned()),
            cfg.reset_to_defaults()
        );

        // Unmatched app while already at defaults produces no write
        assert_eq!(
            None,
            cfg.on_foreground_changed(Some("com.other"), Some("com.other.Main"), true)
        );

        // Enter com.app.a default rule
        assert_eq!(
            Some("mod p1:99".to_owned()),
            cfg.on_foreground_changed(Some("com.app.a"), Some("com.app.a.Main"), true)
        );

        // Switch to com.app.a.Special (activity rule takes precedence over package default):
        // restores p1:10 from previous rule, then applies p2:88
        assert_eq!(
            Some("mod p1:10;mod p2:88".to_owned()),
            cfg.on_foreground_changed(Some("com.app.a"), Some("com.app.a.Special"), true)
        );

        // Switch to com.app.b: restores p2:20, then applies p2:77
        assert_eq!(
            Some("mod p2:20;mod p2:77".to_owned()),
            cfg.on_foreground_changed(Some("com.app.b"), Some("com.app.b.Main"), true)
        );

        // Split-screen (non-fullscreen) resets to full defaults
        assert_eq!(
            Some("mod p1:10;mod p2:20".to_owned()),
            cfg.on_foreground_changed(Some("com.app.b"), Some("com.app.b.Main"), false)
        );
        // Staying non-fullscreen does not re-write defaults
        assert_eq!(
            None,
            cfg.on_foreground_changed(Some("com.app.a"), Some("com.app.a.Main"), false)
        );

        // Switching gear selects gear 1; out-of-range gear falls back to minGear (0)
        assert!(cfg.select_gear(1, 0));
        assert_eq!(Some("mod p1:11".to_owned()), cfg.reset_to_defaults());
        assert!(cfg.select_gear(99, 0));
        assert_eq!(
            Some("mod p1:10;mod p2:20".to_owned()),
            cfg.reset_to_defaults()
        );

        // Unknown synthetic scene does nothing and preserves current rule state
        assert_eq!(
            Some("mod p1:99".to_owned()),
            cfg.on_foreground_changed(Some("com.app.a"), Some("com.app.a.Main"), true)
        );
        assert_eq!(None, cfg.apply_scene(Some("oplus.unknown_scene")));
        assert_eq!(
            Some("mod p1:10;mod p2:77".to_owned()),
            cfg.on_foreground_changed(Some("com.app.b"), Some("com.app.b.Main"), true)
        );
    }

    // 1:1 port of TouchParamConfigTest.stockMacanEdgeTouchXml
    #[test]
    fn stock_macan_edge_touch_xml() {
        let Ok(path) = std::env::var("EDGE_XML") else {
            return;
        };
        if path.is_empty() || !Path::new(&path).is_file() {
            return;
        }
        let xml = fs::read_to_string(&path).expect("read EDGE_XML");
        let mut cfg = TouchParamConfig::parse(&xml).expect("parse stock edge touch XML");
        assert_eq!(2025121901, cfg.version());
        assert!(!cfg.has_multiple_gears());
        assert!(cfg.has_config());

        let defaults = cfg.reset_to_defaults().expect("defaults");
        assert!(defaults.contains("mod para_V2 large_top_exit_distance:480"));
        assert!(defaults.contains("mod para_V2 edge_swipe_exit_distance:2080"));

        // Camera matches the first video/camera <packages> block
        let cam = cfg
            .on_foreground_changed(
                Some("com.oplus.camera"),
                Some("com.oplus.camera.Camera"),
                true,
            )
            .expect("cam");
        assert!(cam.contains("mod para_V2 large_top_exit_distance:1500"));
        assert!(cam.contains("mod para_V2 aft_txdir_node_num_thd:5"));

        // Switching to Douyin restores camera's modified defaults and applies Douyin overrides
        let aweme = cfg
            .on_foreground_changed(Some("com.ss.android.ugc.aweme"), Some("Main"), true)
            .expect("aweme");
        assert!(aweme.contains("mod para_V2 large_top_exit_distance:480"));
        assert!(aweme.contains("mod para_V2 edge_swipe_exit_distance:3000"));
        assert!(
            aweme.find("large_top_exit_distance:480").unwrap()
                < aweme.find("edge_swipe_exit_distance:3000").unwrap()
        );

        // Leaving to an unmatched app restores full defaults
        assert_eq!(
            Some(defaults),
            cfg.on_foreground_changed(Some("com.android.settings"), Some("Settings"), true)
        );
    }

    // 1:1 port of TouchParamConfigTest.stockMacanEffectTouchXml
    #[test]
    fn stock_macan_effect_touch_xml() {
        let Ok(path) = std::env::var("EFFECT_XML") else {
            return;
        };
        if path.is_empty() || !Path::new(&path).is_file() {
            return;
        }
        let xml = fs::read_to_string(&path).expect("read EFFECT_XML");
        let mut cfg = TouchParamConfig::parse(&xml).expect("parse stock effect touch XML");
        assert_eq!(2025120301, cfg.version());
        assert!(!cfg.has_multiple_gears());
        assert!(cfg.has_config());

        let defaults = cfg.reset_to_defaults().expect("defaults");
        assert_eq!(
            "mod para_effect sensitive_level:16;mod para_effect set_package_type:0",
            defaults
        );

        let calc = cfg
            .on_foreground_changed(Some("com.oneplus.calculator"), Some("Calc"), true)
            .expect("calc");
        assert_eq!(
            "mod para_effect sensitive_level:17;mod para_effect set_package_type:20480",
            calc
        );

        let pubg = cfg
            .on_foreground_changed(Some("com.tencent.ig"), Some("Game"), true)
            .expect("pubg");
        assert_eq!(
            "mod para_effect sensitive_level:16;mod para_effect set_package_type:0;mod para_effect set_package_type:4118",
            pubg
        );

        assert_eq!(
            Some(defaults.clone()),
            cfg.on_foreground_changed(Some("com.android.settings"), Some("Settings"), true)
        );

        // IME shown while in unmatched app (Settings): applies oplus.inputting_method scene
        assert_eq!(
            Some(
                "mod para_effect sensitive_level:17;mod para_effect set_package_type:20480"
                    .to_owned()
            ),
            cfg.apply_scene(Some(touch_node::IME_EFFECT_SCENE_PKG))
        );
        // IME hidden while still in Settings: restores base defaults
        assert_eq!(
            Some(defaults),
            cfg.on_foreground_changed(Some("com.android.settings"), Some("Settings"), true)
        );

        // IME shown while in matched app (PUBG): restores PUBG override then applies IME scene
        assert_eq!(
            Some("mod para_effect set_package_type:4118".to_owned()),
            cfg.on_foreground_changed(Some("com.tencent.ig"), Some("Game"), true)
        );
        assert_eq!(
            Some("mod para_effect set_package_type:0;mod para_effect sensitive_level:17;mod para_effect set_package_type:20480".to_owned()),
            cfg.apply_scene(Some(touch_node::IME_EFFECT_SCENE_PKG))
        );
        // IME hidden while still in PUBG: restores IME defaults then re-applies PUBG override
        assert_eq!(
            Some("mod para_effect sensitive_level:16;mod para_effect set_package_type:0;mod para_effect set_package_type:4118".to_owned()),
            cfg.on_foreground_changed(Some("com.tencent.ig"), Some("Game"), true)
        );
    }

    #[test]
    fn duplicate_default_command_preserves_original_insertion_order() {
        let xml = r#"<filter-conf>
  <device name="default">
    <default>
      <command name="a" value="a:1"/>
      <command name="b" value="b:1"/>
    </default>
    <default>
      <command name="a" value="a:2"/>
      <command name="c" value="c:1"/>
    </default>
  </device>
</filter-conf>"#;
        let mut cfg = TouchParamConfig::parse(xml).expect("parse");
        assert_eq!(3, cfg.default_command_count());
        assert_eq!(
            vec!["a:2".to_owned(), "b:1".to_owned(), "c:1".to_owned()],
            cfg.default_commands()
        );
        assert_eq!(Some("a:2;b:1;c:1".to_owned()), cfg.reset_to_defaults());
    }

    #[test]
    fn payload_over_max_len_returns_none_and_malformed_xml_errors() {
        let big = "x".repeat(MAX_PAYLOAD_LEN + 1);
        let xml = format!(
            r#"<filter-conf><device name="default"><default><command name="big" value="{big}"/></default></device></filter-conf>"#
        );
        let mut cfg = TouchParamConfig::parse(&xml).expect("parse");
        assert_eq!(None, cfg.reset_to_defaults());
        assert!(TouchParamConfig::parse("<filter-conf><unclosed>").is_err());
    }
}
