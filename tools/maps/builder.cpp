// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0
//
// vibeos-map-builder: offline OpenStreetMap PBF -> PMTiles v3 (MVT v2.1) +
// places.tsv (for SQLite FTS5) + routing.vrg (4-mode offline routing graph).
//
// Builds with standard C++17 + zlib + pthreads only:
//   g++ -O3 -std=c++17 -pthread builder.cpp -lz -o vibeos-map-builder

#include <zlib.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <limits>
#include <map>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kEarthRadiusM = 6371008.8;
constexpr int kMvtExtent = 4096;
constexpr int kMvtBuffer = 64;

// Mode bitmask for routing.vrg (matches Kotlin RoutingMode)
constexpr uint8_t kModeFoot = 1 << 0;
constexpr uint8_t kModeBike = 1 << 1;
constexpr uint8_t kModeCar = 1 << 2;
constexpr uint8_t kModeTransit = 1 << 3;

// Road class enum (0..15) stored in top 4 bits of distAndMeta
constexpr uint8_t kClassMotorway = 0;
constexpr uint8_t kClassTrunk = 1;
constexpr uint8_t kClassPrimary = 2;
constexpr uint8_t kClassSecondary = 3;
constexpr uint8_t kClassTertiary = 4;
constexpr uint8_t kClassResidential = 5;
constexpr uint8_t kClassService = 6;
constexpr uint8_t kClassFootCycle = 7;
constexpr uint8_t kClassRail = 8;

// ---------------------------------------------------------------------------
// Low-level protobuf reader & writer helpers
// ---------------------------------------------------------------------------

inline uint64_t readVarint(const uint8_t*& p, const uint8_t* end) {
    uint64_t val = 0;
    int shift = 0;
    while (p < end) {
        uint8_t b = *p++;
        val |= uint64_t(b & 0x7Fu) << shift;
        if ((b & 0x80u) == 0) return val;
        shift += 7;
        if (shift >= 64) break;
    }
    return val;
}

inline int64_t decodeZigZag64(uint64_t v) {
    return static_cast<int64_t>((v >> 1) ^ (~(v & 1ULL) + 1ULL));
}

inline uint32_t encodeZigZag32(int32_t v) {
    return (static_cast<uint32_t>(v) << 1) ^ static_cast<uint32_t>(v >> 31);
}

inline void skipField(const uint8_t*& p, const uint8_t* end, uint32_t wire) {
    switch (wire) {
        case 0:
            (void)readVarint(p, end);
            break;
        case 1:
            p = std::min(p + 8, end);
            break;
        case 2: {
            uint64_t len = readVarint(p, end);
            p = (len > static_cast<uint64_t>(end - p)) ? end : (p + len);
            break;
        }
        case 5:
            p = std::min(p + 4, end);
            break;
        default:
            p = end;
            break;
    }
}

inline void writeVarint(std::vector<uint8_t>& out, uint64_t v) {
    while (v >= 0x80ULL) {
        out.push_back(static_cast<uint8_t>((v & 0x7Fu) | 0x80u));
        v >>= 7;
    }
    out.push_back(static_cast<uint8_t>(v));
}

inline void writeTag(std::vector<uint8_t>& out, uint32_t field, uint32_t wire) {
    writeVarint(out, (uint64_t(field) << 3) | wire);
}

inline void writeBytesField(std::vector<uint8_t>& out, uint32_t field, const void* data, size_t len) {
    writeTag(out, field, 2);
    writeVarint(out, len);
    const auto* b = static_cast<const uint8_t*>(data);
    out.insert(out.end(), b, b + len);
}

inline void writeStringField(std::vector<uint8_t>& out, uint32_t field, const std::string& s) {
    writeBytesField(out, field, s.data(), s.size());
}

inline void writeU32LE(std::vector<uint8_t>& out, uint32_t v) {
    out.push_back(static_cast<uint8_t>(v & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
}

inline void writeI32LE(std::vector<uint8_t>& out, int32_t v) {
    writeU32LE(out, static_cast<uint32_t>(v));
}

inline void writeU64LE(std::vector<uint8_t>& out, uint64_t v) {
    for (int i = 0; i < 8; ++i) {
        out.push_back(static_cast<uint8_t>((v >> (i * 8)) & 0xFF));
    }
}

// ---------------------------------------------------------------------------
// zlib / gzip helpers
// ---------------------------------------------------------------------------

bool zlibInflate(const uint8_t* src, size_t srcLen, size_t rawSizeHint, std::vector<uint8_t>& dst) {
    dst.resize(rawSizeHint > 0 ? rawSizeHint : srcLen * 4);
    z_stream strm{};
    strm.next_in = const_cast<Bytef*>(reinterpret_cast<const Bytef*>(src));
    strm.avail_in = static_cast<uInt>(srcLen);
    if (inflateInit(&strm) != Z_OK) return false;

    size_t total = 0;
    while (true) {
        if (total == dst.size()) dst.resize(dst.size() * 2 + 4096);
        strm.next_out = reinterpret_cast<Bytef*>(dst.data() + total);
        strm.avail_out = static_cast<uInt>(dst.size() - total);
        int rc = inflate(&strm, Z_NO_FLUSH);
        total = dst.size() - strm.avail_out;
        if (rc == Z_STREAM_END) {
            inflateEnd(&strm);
            dst.resize(total);
            return true;
        }
        if (rc != Z_OK) {
            inflateEnd(&strm);
            return false;
        }
    }
}

std::vector<uint8_t> gzipCompress(const uint8_t* src, size_t srcLen, int level = 6) {
    std::vector<uint8_t> out;
    z_stream strm{};
    if (deflateInit2(&strm, level, Z_DEFLATED, 15 + 16, 8, Z_DEFAULT_STRATEGY) != Z_OK) {
        return out;
    }
    out.resize(deflateBound(&strm, static_cast<uLong>(srcLen)) + 32);
    strm.next_in = const_cast<Bytef*>(reinterpret_cast<const Bytef*>(src));
    strm.avail_in = static_cast<uInt>(srcLen);
    strm.next_out = reinterpret_cast<Bytef*>(out.data());
    strm.avail_out = static_cast<uInt>(out.size());
    int rc = deflate(&strm, Z_FINISH);
    size_t written = out.size() - strm.avail_out;
    deflateEnd(&strm);
    if (rc != Z_STREAM_END) {
        out.clear();
        return out;
    }
    out.resize(written);
    return out;
}

// ---------------------------------------------------------------------------
// Geography & Mercator math
// ---------------------------------------------------------------------------

inline double clampLat(double lat) {
    return std::max(-85.05112878, std::min(85.05112878, lat));
}

inline double lonToTileX(double lon, int z) {
    return (lon + 180.0) / 360.0 * static_cast<double>(1 << z);
}

inline double latToTileY(double lat, int z) {
    double rad = clampLat(lat) * kPi / 180.0;
    return (1.0 - std::log(std::tan(rad) + 1.0 / std::cos(rad)) / kPi) * 0.5 * static_cast<double>(1 << z);
}

inline double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
    double dLat = (lat2 - lat1) * kPi / 180.0;
    double dLon = (lon2 - lon1) * kPi / 180.0;
    double a = std::sin(dLat * 0.5);
    double b = std::sin(dLon * 0.5);
    double h = a * a + std::cos(lat1 * kPi / 180.0) * std::cos(lat2 * kPi / 180.0) * b * b;
    return 2.0 * kEarthRadiusM * std::asin(std::min(1.0, std::sqrt(h)));
}

inline double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
    double phi1 = lat1 * kPi / 180.0;
    double phi2 = lat2 * kPi / 180.0;
    double dl = (lon2 - lon1) * kPi / 180.0;
    double y = std::sin(dl) * std::cos(phi2);
    double x = std::cos(phi1) * std::sin(phi2) - std::sin(phi1) * std::cos(phi2) * std::cos(dl);
    return std::atan2(y, x) * 180.0 / kPi;
}

inline double angleDiffDeg(double a, double b) {
    double d = std::fmod(std::abs(a - b), 360.0);
    return d > 180.0 ? 360.0 - d : d;
}

// PMTiles v3 Hilbert tileId encoding
inline void hilbertRot(uint64_t n, uint64_t& x, uint64_t& y, uint64_t rx, uint64_t ry) {
    if (ry == 0) {
        if (rx == 1) {
            x = n - 1 - x;
            y = n - 1 - y;
        }
        std::swap(x, y);
    }
}

inline uint64_t zxyToTileId(int z, uint64_t x, uint64_t y) {
    if (z == 0) return 0;
    uint64_t base = ((1ULL << (2 * z)) - 1ULL) / 3ULL;
    uint64_t n = 1ULL << z;
    uint64_t d = 0;
    uint64_t tx = x;
    uint64_t ty = y;
    for (uint64_t s = n >> 1; s > 0; s >>= 1) {
        uint64_t rx = (tx & s) ? 1ULL : 0ULL;
        uint64_t ry = (ty & s) ? 1ULL : 0ULL;
        d += s * s * ((3ULL * rx) ^ ry);
        hilbertRot(s, tx, ty, rx, ry);
    }
    return base + d;
}

// ---------------------------------------------------------------------------
// String utilities
// ---------------------------------------------------------------------------

std::string sanitizeTsv(const std::string& s) {
    std::string out;
    out.reserve(s.size());
    for (char c : s) {
        if (c == '\t' || c == '\n' || c == '\r') {
            out.push_back(' ');
        } else {
            out.push_back(c);
        }
    }
    // Trim leading/trailing spaces
    size_t a = 0;
    while (a < out.size() && out[a] == ' ') ++a;
    size_t b = out.size();
    while (b > a && out[b - 1] == ' ') --b;
    return out.substr(a, b - a);
}

std::string toLowerAscii(const std::string& s) {
    std::string out = s;
    for (char& c : out) {
        if (c >= 'A' && c <= 'Z') c = static_cast<char>(c - 'A' + 'a');
    }
    return out;
}

// ---------------------------------------------------------------------------
// OSM PBF Blob indexing & decompression
// ---------------------------------------------------------------------------

struct BlobLoc {
    uint64_t dataOffset;
    uint32_t dataSize;
    bool isOsmData;
};

bool indexPbfBlobs(const std::string& path, std::vector<BlobLoc>& blobs) {
    std::ifstream in(path, std::ios::binary);
    if (!in) {
        std::cerr << "builder: cannot open PBF " << path << "\n";
        return false;
    }
    in.seekg(0, std::ios::end);
    uint64_t fileSize = static_cast<uint64_t>(in.tellg());
    in.seekg(0, std::ios::beg);

    std::vector<uint8_t> hdrBuf;
    uint64_t pos = 0;
    while (pos + 4 <= fileSize) {
        uint8_t lenBytes[4];
        in.read(reinterpret_cast<char*>(lenBytes), 4);
        if (!in) break;
        uint32_t hdrLen = (uint32_t(lenBytes[0]) << 24) | (uint32_t(lenBytes[1]) << 16) |
                          (uint32_t(lenBytes[2]) << 8) | uint32_t(lenBytes[3]);
        pos += 4;
        if (hdrLen > 64 * 1024 || pos + hdrLen > fileSize) {
            std::cerr << "builder: corrupt BlobHeader length " << hdrLen << " at " << pos << "\n";
            return false;
        }
        hdrBuf.resize(hdrLen);
        in.read(reinterpret_cast<char*>(hdrBuf.data()), hdrLen);
        pos += hdrLen;

        std::string type;
        uint32_t dataSize = 0;
        const uint8_t* p = hdrBuf.data();
        const uint8_t* end = p + hdrLen;
        while (p < end) {
            uint64_t tag = readVarint(p, end);
            uint32_t field = static_cast<uint32_t>(tag >> 3);
            uint32_t wire = static_cast<uint32_t>(tag & 7);
            if (field == 1 && wire == 2) {
                uint64_t l = readVarint(p, end);
                if (l <= static_cast<uint64_t>(end - p)) {
                    type.assign(reinterpret_cast<const char*>(p), l);
                    p += l;
                } else {
                    p = end;
                }
            } else if (field == 3 && wire == 0) {
                dataSize = static_cast<uint32_t>(readVarint(p, end));
            } else {
                skipField(p, end, wire);
            }
        }
        if (pos + dataSize > fileSize) {
            std::cerr << "builder: truncated Blob at " << pos << "\n";
            return false;
        }
        if (type == "OSMData") {
            blobs.push_back(BlobLoc{pos, dataSize, true});
        }
        pos += dataSize;
        in.seekg(static_cast<std::streamoff>(pos), std::ios::beg);
    }
    return true;
}

bool readAndDecompressBlob(std::ifstream& in, const BlobLoc& loc, std::vector<uint8_t>& rawOut) {
    std::vector<uint8_t> buf(loc.dataSize);
    in.seekg(static_cast<std::streamoff>(loc.dataOffset), std::ios::beg);
    in.read(reinterpret_cast<char*>(buf.data()), loc.dataSize);
    if (!in) return false;

    const uint8_t* p = buf.data();
    const uint8_t* end = p + buf.size();
    const uint8_t* rawPtr = nullptr;
    size_t rawLen = 0;
    const uint8_t* zlibPtr = nullptr;
    size_t zlibLen = 0;
    uint32_t rawSizeHint = 0;

    while (p < end) {
        uint64_t tag = readVarint(p, end);
        uint32_t field = static_cast<uint32_t>(tag >> 3);
        uint32_t wire = static_cast<uint32_t>(tag & 7);
        if (field == 1 && wire == 2) {
            uint64_t l = readVarint(p, end);
            rawPtr = p;
            rawLen = static_cast<size_t>(std::min<uint64_t>(l, end - p));
            p += rawLen;
        } else if (field == 2 && wire == 0) {
            rawSizeHint = static_cast<uint32_t>(readVarint(p, end));
        } else if (field == 3 && wire == 2) {
            uint64_t l = readVarint(p, end);
            zlibPtr = p;
            zlibLen = static_cast<size_t>(std::min<uint64_t>(l, end - p));
            p += zlibLen;
        } else {
            skipField(p, end, wire);
        }
    }
    if (rawPtr != nullptr) {
        rawOut.assign(rawPtr, rawPtr + rawLen);
        return true;
    }
    if (zlibPtr != nullptr) {
        return zlibInflate(zlibPtr, zlibLen, rawSizeHint, rawOut);
    }
    return false;
}

struct ParsedPrimitiveBlock {
    std::vector<std::string> strings;
    int32_t granularity = 100;
    int64_t latOffset = 0;
    int64_t lonOffset = 0;
    std::vector<std::pair<const uint8_t*, const uint8_t*>> groups;
};

void parsePrimitiveBlockHeader(const uint8_t* data, size_t len, ParsedPrimitiveBlock& blk) {
    const uint8_t* p = data;
    const uint8_t* end = data + len;
    while (p < end) {
        uint64_t tag = readVarint(p, end);
        uint32_t field = static_cast<uint32_t>(tag >> 3);
        uint32_t wire = static_cast<uint32_t>(tag & 7);
        if (field == 1 && wire == 2) {
            uint64_t l = readVarint(p, end);
            const uint8_t* sp = p;
            const uint8_t* send = p + std::min<uint64_t>(l, end - p);
            p = send;
            while (sp < send) {
                uint64_t stag = readVarint(sp, send);
                uint32_t sf = static_cast<uint32_t>(stag >> 3);
                uint32_t sw = static_cast<uint32_t>(stag & 7);
                if (sf == 1 && sw == 2) {
                    uint64_t sl = readVarint(sp, send);
                    size_t slen = static_cast<size_t>(std::min<uint64_t>(sl, send - sp));
                    blk.strings.emplace_back(reinterpret_cast<const char*>(sp), slen);
                    sp += slen;
                } else {
                    skipField(sp, send, sw);
                }
            }
        } else if (field == 2 && wire == 2) {
            uint64_t l = readVarint(p, end);
            size_t glen = static_cast<size_t>(std::min<uint64_t>(l, end - p));
            blk.groups.emplace_back(p, p + glen);
            p += glen;
        } else if (field == 17 && wire == 0) {
            blk.granularity = static_cast<int32_t>(readVarint(p, end));
        } else if (field == 19 && wire == 0) {
            blk.latOffset = static_cast<int64_t>(readVarint(p, end));
        } else if (field == 20 && wire == 0) {
            blk.lonOffset = static_cast<int64_t>(readVarint(p, end));
        } else {
            skipField(p, end, wire);
        }
    }
}

// ---------------------------------------------------------------------------
// Extracted OSM domain models
// ---------------------------------------------------------------------------

enum class WayKind : uint8_t {
    Road = 1,
    WaterPoly = 2,
    WaterLine = 3,
    Rail = 4,
    Poi = 5,
    WaterRelMember = 6,
};

struct ExtractedWay {
    int64_t osmId = 0;
    WayKind kind = WayKind::Road;
    uint8_t roadClass = kClassResidential;  // 0..8
    uint8_t tileRoadRank = 2;               // 0=major, 1=named, 2=minor
    uint8_t modeFwd = 0;
    uint8_t modeRev = 0;
    std::string name;
    std::string subtitleHint;  // e.g. addr:city or category
    std::string category;
    std::vector<int64_t> nodeIds;
};

struct WaterRelation {
    int64_t osmId = 0;
    std::string name;
    std::vector<int64_t> outerWayIds;
};

struct PlaceEntry {
    std::string name;
    std::string subtitle;
    std::string category;
    int32_t latE7 = 0;
    int32_t lonE7 = 0;
    uint8_t rank = 4;  // 0=city, 1=town, 2=suburb, 3=village, 4=poi, 5=street
};

struct LocalityNode {
    std::string name;
    int32_t latE7;
    int32_t lonE7;
    uint8_t rank;  // 0=city, 1=town, 2=suburb, 3=village
};

// Classify highway tag into roadClass, tileRoadRank, default fwd/rev modes
bool classifyHighway(const std::string& hw,
                     const std::string& oneway,
                     const std::string& footTag,
                     const std::string& bikeTag,
                     const std::string& motorTag,
                     const std::string& junction,
                     const std::string& name,
                     uint8_t& roadClass,
                     uint8_t& tileRoadRank,
                     uint8_t& modeFwd,
                     uint8_t& modeRev) {
    uint8_t modes = 0;
    bool defaultOneway = (junction == "roundabout");

    if (hw == "motorway" || hw == "motorway_link") {
        roadClass = kClassMotorway;
        tileRoadRank = 0;
        modes = kModeCar;
        defaultOneway = true;
    } else if (hw == "trunk" || hw == "trunk_link") {
        roadClass = kClassTrunk;
        tileRoadRank = 0;
        modes = kModeCar | kModeTransit;
    } else if (hw == "primary" || hw == "primary_link") {
        roadClass = kClassPrimary;
        tileRoadRank = 0;
        modes = kModeFoot | kModeBike | kModeCar | kModeTransit;
    } else if (hw == "secondary" || hw == "secondary_link") {
        roadClass = kClassSecondary;
        tileRoadRank = 1;
        modes = kModeFoot | kModeBike | kModeCar | kModeTransit;
    } else if (hw == "tertiary" || hw == "tertiary_link") {
        roadClass = kClassTertiary;
        tileRoadRank = 1;
        modes = kModeFoot | kModeBike | kModeCar | kModeTransit;
    } else if (hw == "residential" || hw == "unclassified" || hw == "living_street") {
        roadClass = kClassResidential;
        tileRoadRank = name.empty() ? 2 : 1;
        modes = kModeFoot | kModeBike | kModeCar;
    } else if (hw == "service" || hw == "road") {
        roadClass = kClassService;
        tileRoadRank = 2;
        modes = kModeFoot | kModeBike | kModeCar;
    } else if (hw == "pedestrian" || hw == "footway" || hw == "path" || hw == "steps") {
        roadClass = kClassFootCycle;
        tileRoadRank = 2;
        modes = kModeFoot;
        if (hw != "steps") modes |= kModeBike;
    } else if (hw == "cycleway") {
        roadClass = kClassFootCycle;
        tileRoadRank = 2;
        modes = kModeFoot | kModeBike;
    } else if (hw == "track") {
        roadClass = kClassFootCycle;
        tileRoadRank = 2;
        modes = kModeFoot | kModeBike;
    } else {
        return false;
    }

    if (footTag == "no" || footTag == "private") modes &= ~kModeFoot;
    if (bikeTag == "no" || bikeTag == "private") modes &= ~kModeBike;
    if (motorTag == "no" || motorTag == "private") modes &= ~kModeCar;

    modeFwd = modes;
    modeRev = modes;

    bool isOneWayFwd = (oneway == "yes" || oneway == "1" || oneway == "true" ||
                        (oneway.empty() && defaultOneway));
    bool isOneWayRev = (oneway == "-1" || oneway == "reverse");

    if (isOneWayFwd) {
        // Foot can walk either direction along a one-way street
        modeRev &= kModeFoot;
    } else if (isOneWayRev) {
        modeFwd &= kModeFoot;
    }
    return true;
}

int placeTagRank(const std::string& place) {
    if (place == "city") return 0;
    if (place == "town") return 1;
    if (place == "suburb" || place == "borough") return 2;
    if (place == "village" || place == "neighbourhood" || place == "quarter") return 3;
    if (place == "hamlet" || place == "locality") return 4;
    return -1;
}

std::string prettyCategory(const std::string& raw) {
    if (raw.empty()) return "Place";
    std::string out;
    bool cap = true;
    for (char c : raw) {
        if (c == '_') {
            out.push_back(' ');
            cap = true;
        } else if (cap && c >= 'a' && c <= 'z') {
            out.push_back(static_cast<char>(c - 'a' + 'A'));
            cap = false;
        } else {
            out.push_back(c);
            cap = false;
        }
    }
    return out;
}

// ---------------------------------------------------------------------------
// 2D geometry clipping & MVT v2.1 encoding
// ---------------------------------------------------------------------------

struct Pt {
    double x;
    double y;
};

struct IPt {
    int32_t x;
    int32_t y;
};

// Liang-Barsky clip segment to [minX, maxX] x [minY, maxY]
bool clipSegment(double& x0, double& y0, double& x1, double& y1,
                 double minX, double minY, double maxX, double maxY) {
    double dx = x1 - x0;
    double dy = y1 - y0;
    double t0 = 0.0, t1 = 1.0;
    auto clip = [&](double p, double q) -> bool {
        if (p == 0.0) return q >= 0.0;
        double r = q / p;
        if (p < 0.0) {
            if (r > t1) return false;
            if (r > t0) t0 = r;
        } else {
            if (r < t0) return false;
            if (r < t1) t1 = r;
        }
        return true;
    };
    if (!clip(-dx, x0 - minX)) return false;
    if (!clip(dx, maxX - x0)) return false;
    if (!clip(-dy, y0 - minY)) return false;
    if (!clip(dy, maxY - y0)) return false;
    double nx0 = x0 + t0 * dx;
    double ny0 = y0 + t0 * dy;
    double nx1 = x0 + t1 * dx;
    double ny1 = y0 + t1 * dy;
    x0 = nx0;
    y0 = ny0;
    x1 = nx1;
    y1 = ny1;
    return true;
}

std::vector<std::vector<IPt>> clipPolylineToTile(const std::vector<Pt>& pts) {
    std::vector<std::vector<IPt>> lines;
    const double lo = -kMvtBuffer;
    const double hi = kMvtExtent + kMvtBuffer;
    std::vector<IPt> cur;

    for (size_t i = 0; i + 1 < pts.size(); ++i) {
        double x0 = pts[i].x, y0 = pts[i].y;
        double x1 = pts[i + 1].x, y1 = pts[i + 1].y;
        if (clipSegment(x0, y0, x1, y1, lo, lo, hi, hi)) {
            IPt a{static_cast<int32_t>(std::lround(x0)), static_cast<int32_t>(std::lround(y0))};
            IPt b{static_cast<int32_t>(std::lround(x1)), static_cast<int32_t>(std::lround(y1))};
            if (!cur.empty() && (cur.back().x != a.x || cur.back().y != a.y)) {
                if (cur.size() >= 2) lines.push_back(std::move(cur));
                cur.clear();
            }
            if (cur.empty()) cur.push_back(a);
            if (b.x != cur.back().x || b.y != cur.back().y) cur.push_back(b);
        } else {
            if (cur.size() >= 2) lines.push_back(std::move(cur));
            cur.clear();
        }
    }
    if (cur.size() >= 2) lines.push_back(std::move(cur));
    return lines;
}

// Sutherland-Hodgman polygon clip against [lo, hi] x [lo, hi]
std::vector<IPt> clipPolygonToTile(const std::vector<Pt>& poly) {
    if (poly.size() < 3) return {};
    const double lo = -kMvtBuffer;
    const double hi = kMvtExtent + kMvtBuffer;
    std::vector<Pt> cur = poly;
    if (cur.front().x == cur.back().x && cur.front().y == cur.back().y) cur.pop_back();
    if (cur.size() < 3) return {};

    auto clipEdge = [&](auto inside, auto intersect) {
        std::vector<Pt> next;
        if (cur.empty()) return;
        next.reserve(cur.size() + 4);
        Pt s = cur.back();
        bool sIn = inside(s);
        for (const Pt& e : cur) {
            bool eIn = inside(e);
            if (eIn) {
                if (!sIn) next.push_back(intersect(s, e));
                next.push_back(e);
            } else if (sIn) {
                next.push_back(intersect(s, e));
            }
            s = e;
            sIn = eIn;
        }
        cur.swap(next);
    };

    clipEdge([&](const Pt& p) { return p.x >= lo; },
             [&](const Pt& a, const Pt& b) {
                 double t = (lo - a.x) / (b.x - a.x);
                 return Pt{lo, a.y + t * (b.y - a.y)};
             });
    clipEdge([&](const Pt& p) { return p.x <= hi; },
             [&](const Pt& a, const Pt& b) {
                 double t = (hi - a.x) / (b.x - a.x);
                 return Pt{hi, a.y + t * (b.y - a.y)};
             });
    clipEdge([&](const Pt& p) { return p.y >= lo; },
             [&](const Pt& a, const Pt& b) {
                 double t = (lo - a.y) / (b.y - a.y);
                 return Pt{a.x + t * (b.x - a.x), lo};
             });
    clipEdge([&](const Pt& p) { return p.y <= hi; },
             [&](const Pt& a, const Pt& b) {
                 double t = (hi - a.y) / (b.y - a.y);
                 return Pt{a.x + t * (b.x - a.x), hi};
             });

    std::vector<IPt> out;
    out.reserve(cur.size());
    for (const Pt& p : cur) {
        IPt ip{static_cast<int32_t>(std::lround(p.x)), static_cast<int32_t>(std::lround(p.y))};
        if (out.empty() || out.back().x != ip.x || out.back().y != ip.y) {
            out.push_back(ip);
        }
    }
    if (out.size() >= 2 && out.front().x == out.back().x && out.front().y == out.back().y) {
        out.pop_back();
    }
    if (out.size() < 3) return {};

    // Ensure clockwise winding (signed area > 0 in y-down coordinates)
    int64_t area2 = 0;
    for (size_t i = 0; i < out.size(); ++i) {
        const IPt& a = out[i];
        const IPt& b = out[(i + 1) % out.size()];
        area2 += int64_t(a.x) * int64_t(b.y) - int64_t(b.x) * int64_t(a.y);
    }
    if (area2 == 0) return {};
    if (area2 < 0) std::reverse(out.begin(), out.end());
    return out;
}

struct MvtFeature {
    uint8_t geomType = 0;  // 1=POINT, 2=LINESTRING, 3=POLYGON
    std::vector<std::pair<std::string, std::string>> tags;
    std::vector<std::vector<IPt>> parts;
};

struct TileBucket {
    std::vector<MvtFeature> water;
    std::vector<MvtFeature> roads;
    std::vector<MvtFeature> places;
};

void encodeMvtLayer(std::vector<uint8_t>& tileBuf, const std::string& layerName,
                    const std::vector<MvtFeature>& features) {
    if (features.empty()) return;

    std::vector<std::string> keys;
    std::unordered_map<std::string, uint32_t> keyMap;
    std::vector<std::string> vals;
    std::unordered_map<std::string, uint32_t> valMap;

    auto internKey = [&](const std::string& k) -> uint32_t {
        auto it = keyMap.find(k);
        if (it != keyMap.end()) return it->second;
        uint32_t id = static_cast<uint32_t>(keys.size());
        keys.push_back(k);
        keyMap.emplace(k, id);
        return id;
    };
    auto internVal = [&](const std::string& v) -> uint32_t {
        auto it = valMap.find(v);
        if (it != valMap.end()) return it->second;
        uint32_t id = static_cast<uint32_t>(vals.size());
        vals.push_back(v);
        valMap.emplace(v, id);
        return id;
    };

    std::vector<uint8_t> layerBuf;
    layerBuf.reserve(features.size() * 32 + 256);

    // version = 2 (field 15, varint)
    writeTag(layerBuf, 15, 0);
    writeVarint(layerBuf, 2);
    // name (field 1)
    writeStringField(layerBuf, 1, layerName);

    std::vector<uint8_t> featBuf;
    std::vector<uint8_t> tagsPacked;
    std::vector<uint8_t> geomPacked;

    for (const MvtFeature& f : features) {
        featBuf.clear();
        tagsPacked.clear();
        geomPacked.clear();

        for (const auto& kv : f.tags) {
            writeVarint(tagsPacked, internKey(kv.first));
            writeVarint(tagsPacked, internVal(kv.second));
        }
        if (!tagsPacked.empty()) {
            writeBytesField(featBuf, 2, tagsPacked.data(), tagsPacked.size());
        }

        // type (field 3, varint)
        writeTag(featBuf, 3, 0);
        writeVarint(featBuf, f.geomType);

        int32_t cx = 0, cy = 0;
        if (f.geomType == 1) {
            // POINT
            uint32_t count = 0;
            for (const auto& part : f.parts) count += static_cast<uint32_t>(part.size());
            if (count == 0) continue;
            writeVarint(geomPacked, (1u) | (count << 3));
            for (const auto& part : f.parts) {
                for (const IPt& pt : part) {
                    writeVarint(geomPacked, encodeZigZag32(pt.x - cx));
                    writeVarint(geomPacked, encodeZigZag32(pt.y - cy));
                    cx = pt.x;
                    cy = pt.y;
                }
            }
        } else if (f.geomType == 2) {
            // LINESTRING
            for (const auto& part : f.parts) {
                if (part.size() < 2) continue;
                writeVarint(geomPacked, (1u) | (1u << 3));
                writeVarint(geomPacked, encodeZigZag32(part[0].x - cx));
                writeVarint(geomPacked, encodeZigZag32(part[0].y - cy));
                cx = part[0].x;
                cy = part[0].y;
                uint32_t rem = static_cast<uint32_t>(part.size() - 1);
                writeVarint(geomPacked, (2u) | (rem << 3));
                for (size_t i = 1; i < part.size(); ++i) {
                    writeVarint(geomPacked, encodeZigZag32(part[i].x - cx));
                    writeVarint(geomPacked, encodeZigZag32(part[i].y - cy));
                    cx = part[i].x;
                    cy = part[i].y;
                }
            }
        } else if (f.geomType == 3) {
            // POLYGON
            for (const auto& ring : f.parts) {
                if (ring.size() < 3) continue;
                writeVarint(geomPacked, (1u) | (1u << 3));
                writeVarint(geomPacked, encodeZigZag32(ring[0].x - cx));
                writeVarint(geomPacked, encodeZigZag32(ring[0].y - cy));
                cx = ring[0].x;
                cy = ring[0].y;
                uint32_t rem = static_cast<uint32_t>(ring.size() - 1);
                writeVarint(geomPacked, (2u) | (rem << 3));
                for (size_t i = 1; i < ring.size(); ++i) {
                    writeVarint(geomPacked, encodeZigZag32(ring[i].x - cx));
                    writeVarint(geomPacked, encodeZigZag32(ring[i].y - cy));
                    cx = ring[i].x;
                    cy = ring[i].y;
                }
                writeVarint(geomPacked, (7u) | (1u << 3));
            }
        }
        if (geomPacked.empty()) continue;
        writeBytesField(featBuf, 4, geomPacked.data(), geomPacked.size());
        writeBytesField(layerBuf, 2, featBuf.data(), featBuf.size());
    }

    for (const std::string& k : keys) {
        writeStringField(layerBuf, 3, k);
    }
    std::vector<uint8_t> valMsg;
    for (const std::string& v : vals) {
        valMsg.clear();
        writeStringField(valMsg, 1, v);
        writeBytesField(layerBuf, 4, valMsg.data(), valMsg.size());
    }
    // extent = 4096 (field 5, varint)
    writeTag(layerBuf, 5, 0);
    writeVarint(layerBuf, kMvtExtent);

    // Tile.layers (field 3)
    writeBytesField(tileBuf, 3, layerBuf.data(), layerBuf.size());
}

// ---------------------------------------------------------------------------
// PMTiles v3 writer
// ---------------------------------------------------------------------------

struct PmDirEntry {
    uint64_t tileId = 0;
    uint64_t offset = 0;
    uint32_t length = 0;
    uint32_t runLength = 1;
};

std::vector<uint8_t> serializePmDirectory(const std::vector<PmDirEntry>& entries) {
    std::vector<uint8_t> raw;
    raw.reserve(entries.size() * 12 + 16);
    writeVarint(raw, entries.size());
    uint64_t lastId = 0;
    for (const auto& e : entries) {
        writeVarint(raw, e.tileId - lastId);
        lastId = e.tileId;
    }
    for (const auto& e : entries) {
        writeVarint(raw, e.runLength);
    }
    for (const auto& e : entries) {
        writeVarint(raw, e.length);
    }
    for (size_t i = 0; i < entries.size(); ++i) {
        if (i > 0 && entries[i].offset == entries[i - 1].offset + entries[i - 1].length) {
            writeVarint(raw, 0);
        } else {
            writeVarint(raw, entries[i].offset + 1);
        }
    }
    return gzipCompress(raw.data(), raw.size(), 6);
}

// ---------------------------------------------------------------------------
// Routing graph builder
// ---------------------------------------------------------------------------

struct RawHalfEdge {
    uint32_t to;
    uint32_t distAndMeta;
    uint32_t nameOffset;
};

// ---------------------------------------------------------------------------
// Main pipeline
// ---------------------------------------------------------------------------

struct CliConfig {
    std::string pbfPath;
    std::string outDir;
    std::string regionName = "Region";
    std::vector<int> zooms = {6, 8, 10, 12, 14};
    int threads = 8;
    double minLon = -180.0, minLat = -85.0, maxLon = 180.0, maxLat = 85.0;
    double centerLon = 0.0, centerLat = 0.0;
    int centerZoom = 12;
};

bool parseArgs(int argc, char** argv, CliConfig& cfg) {
    cfg.threads = std::max(1, static_cast<int>(std::thread::hardware_concurrency()));
    for (int i = 1; i < argc; ++i) {
        std::string a = argv[i];
        auto next = [&]() -> std::string {
            if (i + 1 >= argc) {
                std::cerr << "builder: missing value for " << a << "\n";
                std::exit(2);
            }
            return argv[++i];
        };
        if (a == "--pbf") cfg.pbfPath = next();
        else if (a == "--out") cfg.outDir = next();
        else if (a == "--name") cfg.regionName = next();
        else if (a == "--threads") cfg.threads = std::max(1, std::stoi(next()));
        else if (a == "--center-zoom") cfg.centerZoom = std::stoi(next());
        else if (a == "--bbox") {
            std::string v = next();
            if (std::sscanf(v.c_str(), "%lf,%lf,%lf,%lf", &cfg.minLon, &cfg.minLat, &cfg.maxLon, &cfg.maxLat) != 4) {
                std::cerr << "builder: bad --bbox\n";
                return false;
            }
        } else if (a == "--center") {
            std::string v = next();
            if (std::sscanf(v.c_str(), "%lf,%lf", &cfg.centerLon, &cfg.centerLat) != 2) {
                std::cerr << "builder: bad --center\n";
                return false;
            }
        } else if (a == "--zooms") {
            cfg.zooms.clear();
            std::stringstream ss(next());
            std::string item;
            while (std::getline(ss, item, ',')) {
                if (!item.empty()) cfg.zooms.push_back(std::stoi(item));
            }
            std::sort(cfg.zooms.begin(), cfg.zooms.end());
        } else {
            std::cerr << "builder: unknown arg " << a << "\n";
            return false;
        }
    }
    return !cfg.pbfPath.empty() && !cfg.outDir.empty() && !cfg.zooms.empty();
}

}  // namespace

int main(int argc, char** argv) {
    CliConfig cfg;
    if (!parseArgs(argc, argv, cfg)) {
        std::cerr << "usage: vibeos-map-builder --pbf <in.osm.pbf> --out <dir> "
                     "[--name <region>] [--bbox minLon,minLat,maxLon,maxLat] "
                     "[--center lon,lat] [--zooms 6,8,10,12,14] [--threads N]\n";
        return 2;
    }

    std::vector<BlobLoc> blobs;
    if (!indexPbfBlobs(cfg.pbfPath, blobs)) return 1;
    std::cerr << "builder: indexed " << blobs.size() << " OSMData blobs (threads=" << cfg.threads << ")\n";

    const int nThreads = std::min<int>(cfg.threads, std::max<int>(1, static_cast<int>(blobs.size())));

    // -----------------------------------------------------------------------
    // Pass 1a: Scan Relations for water multipolygons
    // -----------------------------------------------------------------------
    std::vector<std::vector<WaterRelation>> threadWaterRels(nThreads);
    {
        std::atomic<size_t> nextIdx{0};
        std::vector<std::thread> workers;
        for (int t = 0; t < nThreads; ++t) {
            workers.emplace_back([&, t]() {
                std::ifstream in(cfg.pbfPath, std::ios::binary);
                std::vector<uint8_t> raw;
                while (true) {
                    size_t i = nextIdx.fetch_add(1);
                    if (i >= blobs.size()) break;
                    if (!readAndDecompressBlob(in, blobs[i], raw)) continue;
                    ParsedPrimitiveBlock blk;
                    parsePrimitiveBlockHeader(raw.data(), raw.size(), blk);
                    for (auto [gp, gend] : blk.groups) {
                        const uint8_t* p = gp;
                        while (p < gend) {
                            uint64_t tag = readVarint(p, gend);
                            uint32_t field = static_cast<uint32_t>(tag >> 3);
                            uint32_t wire = static_cast<uint32_t>(tag & 7);
                            if (field == 4 && wire == 2) {
                                uint64_t l = readVarint(p, gend);
                                const uint8_t* rp = p;
                                const uint8_t* rend = p + std::min<uint64_t>(l, gend - p);
                                p = rend;

                                int64_t relId = 0;
                                std::vector<uint32_t> keys, vals;
                                std::vector<int32_t> roles;
                                std::vector<int64_t> memIds;
                                std::vector<int32_t> memTypes;

                                while (rp < rend) {
                                    uint64_t rtag = readVarint(rp, rend);
                                    uint32_t rf = static_cast<uint32_t>(rtag >> 3);
                                    uint32_t rw = static_cast<uint32_t>(rtag & 7);
                                    if (rf == 1 && rw == 0) {
                                        relId = static_cast<int64_t>(readVarint(rp, rend));
                                    } else if (rf == 2 && rw == 2) {
                                        uint64_t pl = readVarint(rp, rend);
                                        const uint8_t* pp = rp;
                                        const uint8_t* pe = rp + std::min<uint64_t>(pl, rend - rp);
                                        rp = pe;
                                        while (pp < pe) keys.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (rf == 3 && rw == 2) {
                                        uint64_t pl = readVarint(rp, rend);
                                        const uint8_t* pp = rp;
                                        const uint8_t* pe = rp + std::min<uint64_t>(pl, rend - rp);
                                        rp = pe;
                                        while (pp < pe) vals.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (rf == 8 && rw == 2) {
                                        uint64_t pl = readVarint(rp, rend);
                                        const uint8_t* pp = rp;
                                        const uint8_t* pe = rp + std::min<uint64_t>(pl, rend - rp);
                                        rp = pe;
                                        while (pp < pe) roles.push_back(static_cast<int32_t>(readVarint(pp, pe)));
                                    } else if (rf == 9 && rw == 2) {
                                        uint64_t pl = readVarint(rp, rend);
                                        const uint8_t* pp = rp;
                                        const uint8_t* pe = rp + std::min<uint64_t>(pl, rend - rp);
                                        rp = pe;
                                        int64_t acc = 0;
                                        while (pp < pe) {
                                            acc += decodeZigZag64(readVarint(pp, pe));
                                            memIds.push_back(acc);
                                        }
                                    } else if (rf == 10 && rw == 2) {
                                        uint64_t pl = readVarint(rp, rend);
                                        const uint8_t* pp = rp;
                                        const uint8_t* pe = rp + std::min<uint64_t>(pl, rend - rp);
                                        rp = pe;
                                        while (pp < pe) memTypes.push_back(static_cast<int32_t>(readVarint(pp, pe)));
                                    } else {
                                        skipField(rp, rend, rw);
                                    }
                                }

                                bool isMultipoly = false;
                                bool isWater = false;
                                std::string rname;
                                size_t nkv = std::min(keys.size(), vals.size());
                                for (size_t k = 0; k < nkv; ++k) {
                                    if (keys[k] >= blk.strings.size() || vals[k] >= blk.strings.size()) continue;
                                    const std::string& ks = blk.strings[keys[k]];
                                    const std::string& vs = blk.strings[vals[k]];
                                    if (ks == "type" && vs == "multipolygon") isMultipoly = true;
                                    else if (ks == "natural" && (vs == "water" || vs == "bay" || vs == "strait")) isWater = true;
                                    else if (ks == "waterway" && vs == "riverbank") isWater = true;
                                    else if (ks == "landuse" && (vs == "reservoir" || vs == "basin")) isWater = true;
                                    else if (ks == "name") rname = vs;
                                }
                                if (isMultipoly && isWater) {
                                    WaterRelation wr;
                                    wr.osmId = relId;
                                    wr.name = rname;
                                    size_t nm = std::min({roles.size(), memIds.size(), memTypes.size()});
                                    for (size_t m = 0; m < nm; ++m) {
                                        if (memTypes[m] != 1) continue;  // WAY
                                        const std::string& role = (roles[m] >= 0 && static_cast<size_t>(roles[m]) < blk.strings.size())
                                                                      ? blk.strings[roles[m]]
                                                                      : "";
                                        if (role.empty() || role == "outer") {
                                            wr.outerWayIds.push_back(memIds[m]);
                                        }
                                    }
                                    if (!wr.outerWayIds.empty()) {
                                        threadWaterRels[t].push_back(std::move(wr));
                                    }
                                }
                            } else {
                                skipField(p, gend, wire);
                            }
                        }
                    }
                }
            });
        }
        for (auto& w : workers) w.join();
    }

    std::vector<WaterRelation> waterRels;
    std::unordered_set<int64_t> waterRelWaySet;
    for (auto& vec : threadWaterRels) {
        for (auto& wr : vec) {
            for (int64_t wid : wr.outerWayIds) waterRelWaySet.insert(wid);
            waterRels.push_back(std::move(wr));
        }
    }
    threadWaterRels.clear();
    std::cerr << "builder: pass 1a found " << waterRels.size() << " water multipolygons ("
              << waterRelWaySet.size() << " outer ways)\n";

    // -----------------------------------------------------------------------
    // Pass 1b: Scan Ways (roads, water, transit rail, named POIs, water rel members)
    // -----------------------------------------------------------------------
    std::vector<std::vector<ExtractedWay>> threadWays(nThreads);
    std::vector<std::vector<int64_t>> threadNeededNodes(nThreads);
    {
        std::atomic<size_t> nextIdx{0};
        std::vector<std::thread> workers;
        for (int t = 0; t < nThreads; ++t) {
            workers.emplace_back([&, t]() {
                std::ifstream in(cfg.pbfPath, std::ios::binary);
                std::vector<uint8_t> raw;
                auto& myWays = threadWays[t];
                auto& myNodes = threadNeededNodes[t];

                while (true) {
                    size_t i = nextIdx.fetch_add(1);
                    if (i >= blobs.size()) break;
                    if (!readAndDecompressBlob(in, blobs[i], raw)) continue;
                    ParsedPrimitiveBlock blk;
                    parsePrimitiveBlockHeader(raw.data(), raw.size(), blk);
                    for (auto [gp, gend] : blk.groups) {
                        const uint8_t* p = gp;
                        while (p < gend) {
                            uint64_t tag = readVarint(p, gend);
                            uint32_t field = static_cast<uint32_t>(tag >> 3);
                            uint32_t wire = static_cast<uint32_t>(tag & 7);
                            if (field == 3 && wire == 2) {
                                uint64_t l = readVarint(p, gend);
                                const uint8_t* wp = p;
                                const uint8_t* wend = p + std::min<uint64_t>(l, gend - p);
                                p = wend;

                                int64_t wayId = 0;
                                std::vector<uint32_t> keys, vals;
                                std::vector<int64_t> refs;
                                while (wp < wend) {
                                    uint64_t wtag = readVarint(wp, wend);
                                    uint32_t wf = static_cast<uint32_t>(wtag >> 3);
                                    uint32_t ww = static_cast<uint32_t>(wtag & 7);
                                    if (wf == 1 && ww == 0) {
                                        wayId = static_cast<int64_t>(readVarint(wp, wend));
                                    } else if (wf == 2 && ww == 2) {
                                        uint64_t pl = readVarint(wp, wend);
                                        const uint8_t* pp = wp;
                                        const uint8_t* pe = wp + std::min<uint64_t>(pl, wend - wp);
                                        wp = pe;
                                        while (pp < pe) keys.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (wf == 3 && ww == 2) {
                                        uint64_t pl = readVarint(wp, wend);
                                        const uint8_t* pp = wp;
                                        const uint8_t* pe = wp + std::min<uint64_t>(pl, wend - wp);
                                        wp = pe;
                                        while (pp < pe) vals.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (wf == 8 && ww == 2) {
                                        uint64_t pl = readVarint(wp, wend);
                                        const uint8_t* pp = wp;
                                        const uint8_t* pe = wp + std::min<uint64_t>(pl, wend - wp);
                                        wp = pe;
                                        int64_t acc = 0;
                                        while (pp < pe) {
                                            acc += decodeZigZag64(readVarint(pp, pe));
                                            refs.push_back(acc);
                                        }
                                    } else {
                                        skipField(wp, wend, ww);
                                    }
                                }
                                if (refs.size() < 2) continue;

                                std::string highway, waterway, naturalTag, landuse, railway, serviceTag, accessTag;
                                std::string name, oneway, footTag, bikeTag, motorTag, junction;
                                std::string poiCat, addrCity, addrStreet, addrNum, addrPost;
                                size_t nkv = std::min(keys.size(), vals.size());
                                for (size_t k = 0; k < nkv; ++k) {
                                    if (keys[k] >= blk.strings.size() || vals[k] >= blk.strings.size()) continue;
                                    const std::string& ks = blk.strings[keys[k]];
                                    const std::string& vs = blk.strings[vals[k]];
                                    if (ks == "highway") highway = vs;
                                    else if (ks == "waterway") waterway = vs;
                                    else if (ks == "natural") naturalTag = vs;
                                    else if (ks == "landuse") landuse = vs;
                                    else if (ks == "railway") railway = vs;
                                    else if (ks == "service") serviceTag = vs;
                                    else if (ks == "access") accessTag = vs;
                                    else if (ks == "name") name = vs;
                                    else if (ks == "oneway") oneway = vs;
                                    else if (ks == "foot") footTag = vs;
                                    else if (ks == "bicycle") bikeTag = vs;
                                    else if (ks == "motor_vehicle") motorTag = vs;
                                    else if (ks == "junction") junction = vs;
                                    else if (ks == "addr:city") addrCity = vs;
                                    else if (ks == "addr:street") addrStreet = vs;
                                    else if (ks == "addr:housenumber") addrNum = vs;
                                    else if (ks == "addr:postcode") addrPost = vs;
                                    else if (poiCat.empty() && (ks == "amenity" || ks == "tourism" || ks == "leisure" ||
                                                                ks == "shop" || ks == "historic" || ks == "aeroway")) {
                                        poiCat = vs;
                                    }
                                }

                                bool isWaterRelMember = (waterRelWaySet.find(wayId) != waterRelWaySet.end());
                                bool needAllRefs = false;

                                bool skipPrivateService =
                                    (highway == "service" &&
                                     (serviceTag == "driveway" || serviceTag == "parking_aisle" ||
                                      serviceTag == "emergency_access" || accessTag == "private" || accessTag == "no")) ||
                                    (accessTag == "private" && footTag != "yes" && bikeTag != "yes");

                                if (!highway.empty() && !skipPrivateService) {
                                    if (motorTag.empty() && !accessTag.empty()) motorTag = accessTag;
                                    uint8_t rc = 0, tr = 0, mf = 0, mr = 0;
                                    if (classifyHighway(highway, oneway, footTag, bikeTag, motorTag, junction, name,
                                                        rc, tr, mf, mr)) {
                                        ExtractedWay ew;
                                        ew.osmId = wayId;
                                        ew.kind = WayKind::Road;
                                        ew.roadClass = rc;
                                        ew.tileRoadRank = tr;
                                        ew.modeFwd = mf;
                                        ew.modeRev = mr;
                                        ew.name = sanitizeTsv(name);
                                        ew.subtitleHint = sanitizeTsv(addrCity);
                                        ew.nodeIds = refs;
                                        myWays.push_back(std::move(ew));
                                        needAllRefs = true;
                                    }
                                }

                                if (railway == "rail" || railway == "light_rail" || railway == "subway" ||
                                    railway == "tram" || railway == "monorail") {
                                    ExtractedWay ew;
                                    ew.osmId = wayId;
                                    ew.kind = WayKind::Rail;
                                    ew.roadClass = kClassRail;
                                    ew.modeFwd = kModeTransit;
                                    ew.modeRev = kModeTransit;
                                    ew.name = sanitizeTsv(name.empty() ? prettyCategory(railway) : name);
                                    ew.nodeIds = refs;
                                    myWays.push_back(std::move(ew));
                                    needAllRefs = true;
                                }

                                bool isWaterPoly =
                                    (naturalTag == "water" || naturalTag == "bay" || naturalTag == "strait" ||
                                     waterway == "riverbank" || landuse == "reservoir" || landuse == "basin") &&
                                    refs.size() >= 4 && refs.front() == refs.back();
                                bool isWaterLine =
                                    (waterway == "river" || waterway == "canal" || waterway == "stream");

                                if (isWaterPoly) {
                                    ExtractedWay ew;
                                    ew.osmId = wayId;
                                    ew.kind = WayKind::WaterPoly;
                                    ew.name = sanitizeTsv(name);
                                    ew.nodeIds = refs;
                                    myWays.push_back(std::move(ew));
                                    needAllRefs = true;
                                } else if (isWaterLine) {
                                    ExtractedWay ew;
                                    ew.osmId = wayId;
                                    ew.kind = WayKind::WaterLine;
                                    ew.name = sanitizeTsv(name);
                                    ew.category = waterway;
                                    ew.nodeIds = refs;
                                    myWays.push_back(std::move(ew));
                                    needAllRefs = true;
                                } else if (isWaterRelMember) {
                                    ExtractedWay ew;
                                    ew.osmId = wayId;
                                    ew.kind = WayKind::WaterRelMember;
                                    ew.nodeIds = refs;
                                    myWays.push_back(std::move(ew));
                                    needAllRefs = true;
                                }

                                if (!name.empty() && !poiCat.empty() && highway.empty()) {
                                    ExtractedWay ew;
                                    ew.osmId = wayId;
                                    ew.kind = WayKind::Poi;
                                    ew.name = sanitizeTsv(name);
                                    ew.category = prettyCategory(poiCat);
                                    std::string sub;
                                    if (!addrStreet.empty()) {
                                        sub = addrNum.empty() ? addrStreet : (addrStreet + " " + addrNum);
                                        if (!addrCity.empty()) sub += ", " + addrCity;
                                    } else if (!addrCity.empty()) {
                                        sub = addrCity;
                                    }
                                    if (!addrPost.empty()) {
                                        if (!sub.empty()) sub += " ";
                                        sub += addrPost;
                                    }
                                    ew.subtitleHint = sanitizeTsv(sub);
                                    // Only need first/middle nodes for centroid to keep node set compact
                                    ew.nodeIds.push_back(refs[0]);
                                    if (refs.size() > 2) ew.nodeIds.push_back(refs[refs.size() / 2]);
                                    if (!needAllRefs) {
                                        for (int64_t nid : ew.nodeIds) myNodes.push_back(nid);
                                    }
                                    myWays.push_back(std::move(ew));
                                }

                                if (needAllRefs) {
                                    myNodes.insert(myNodes.end(), refs.begin(), refs.end());
                                }
                            } else {
                                skipField(p, gend, wire);
                            }
                        }
                    }
                }
            });
        }
        for (auto& w : workers) w.join();
    }

    std::vector<ExtractedWay> ways;
    size_t totalWays = 0, totalNodeRefs = 0;
    for (int t = 0; t < nThreads; ++t) {
        totalWays += threadWays[t].size();
        totalNodeRefs += threadNeededNodes[t].size();
    }
    ways.reserve(totalWays);
    std::vector<int64_t> neededNodeIds;
    neededNodeIds.reserve(totalNodeRefs);
    for (int t = 0; t < nThreads; ++t) {
        for (auto& w : threadWays[t]) ways.push_back(std::move(w));
        threadWays[t].clear();
        threadWays[t].shrink_to_fit();
        neededNodeIds.insert(neededNodeIds.end(), threadNeededNodes[t].begin(), threadNeededNodes[t].end());
        threadNeededNodes[t].clear();
        threadNeededNodes[t].shrink_to_fit();
    }
    std::sort(neededNodeIds.begin(), neededNodeIds.end());
    neededNodeIds.erase(std::unique(neededNodeIds.begin(), neededNodeIds.end()), neededNodeIds.end());
    std::cerr << "builder: pass 1b kept " << ways.size() << " ways referencing "
              << neededNodeIds.size() << " unique nodes\n";

    // -----------------------------------------------------------------------
    // Pass 2: Resolve needed node coordinates + extract named place/POI nodes
    // -----------------------------------------------------------------------
    constexpr int32_t kInvalidCoord = std::numeric_limits<int32_t>::min();
    std::vector<int32_t> nodeLat(neededNodeIds.size(), kInvalidCoord);
    std::vector<int32_t> nodeLon(neededNodeIds.size(), kInvalidCoord);
    std::vector<std::vector<PlaceEntry>> threadNodePlaces(nThreads);
    std::vector<std::vector<LocalityNode>> threadLocalities(nThreads);

    {
        std::atomic<size_t> nextIdx{0};
        std::vector<std::thread> workers;
        for (int t = 0; t < nThreads; ++t) {
            workers.emplace_back([&, t]() {
                std::ifstream in(cfg.pbfPath, std::ios::binary);
                std::vector<uint8_t> raw;
                auto& myPlaces = threadNodePlaces[t];
                auto& myLocs = threadLocalities[t];

                auto recordNode = [&](int64_t nid, int32_t latE7, int32_t lonE7) {
                    auto it = std::lower_bound(neededNodeIds.begin(), neededNodeIds.end(), nid);
                    if (it != neededNodeIds.end() && *it == nid) {
                        size_t idx = static_cast<size_t>(it - neededNodeIds.begin());
                        nodeLat[idx] = latE7;
                        nodeLon[idx] = lonE7;
                    }
                };

                auto handleNodeTags = [&](int32_t latE7, int32_t lonE7,
                                          const std::vector<std::string>& strings,
                                          const std::vector<std::pair<uint32_t, uint32_t>>& kvs) {
                    std::string name, placeTag, poiCat, addrCity, addrStreet, addrNum, addrPost;
                    for (auto [ki, vi] : kvs) {
                        if (ki >= strings.size() || vi >= strings.size()) continue;
                        const std::string& ks = strings[ki];
                        const std::string& vs = strings[vi];
                        if (ks == "name") name = vs;
                        else if (ks == "place") placeTag = vs;
                        else if (ks == "addr:city") addrCity = vs;
                        else if (ks == "addr:street") addrStreet = vs;
                        else if (ks == "addr:housenumber") addrNum = vs;
                        else if (ks == "addr:postcode") addrPost = vs;
                        else if (poiCat.empty() &&
                                 (ks == "amenity" || ks == "tourism" || ks == "leisure" || ks == "shop" ||
                                  ks == "historic" || ks == "aeroway" ||
                                  (ks == "railway" && (vs == "station" || vs == "halt" || vs == "tram_stop" || vs == "subway_entrance")) ||
                                  (ks == "natural" && (vs == "peak" || vs == "beach" || vs == "bay")))) {
                            poiCat = vs;
                        }
                    }
                    if (name.empty()) return;
                    std::string cleanName = sanitizeTsv(name);
                    if (cleanName.empty()) return;

                    int pr = placeTagRank(placeTag);
                    if (pr >= 0) {
                        PlaceEntry pe;
                        pe.name = cleanName;
                        pe.subtitle = prettyCategory(placeTag) + ", " + cfg.regionName;
                        pe.category = placeTag;
                        pe.latE7 = latE7;
                        pe.lonE7 = lonE7;
                        pe.rank = static_cast<uint8_t>(pr);
                        myPlaces.push_back(std::move(pe));
                        if (pr <= 3) {
                            myLocs.push_back(LocalityNode{cleanName, latE7, lonE7, static_cast<uint8_t>(pr)});
                        }
                    } else if (!poiCat.empty()) {
                        PlaceEntry pe;
                        pe.name = cleanName;
                        std::string sub;
                        if (!addrStreet.empty()) {
                            sub = addrNum.empty() ? addrStreet : (addrStreet + " " + addrNum);
                            if (!addrCity.empty()) sub += ", " + addrCity;
                        } else if (!addrCity.empty()) {
                            sub = prettyCategory(poiCat) + ", " + addrCity;
                        } else {
                            sub = prettyCategory(poiCat);
                        }
                        if (!addrPost.empty()) sub += " " + addrPost;
                        pe.subtitle = sanitizeTsv(sub);
                        pe.category = poiCat;
                        pe.latE7 = latE7;
                        pe.lonE7 = lonE7;
                        pe.rank = 4;
                        myPlaces.push_back(std::move(pe));
                    }
                };

                while (true) {
                    size_t i = nextIdx.fetch_add(1);
                    if (i >= blobs.size()) break;
                    if (!readAndDecompressBlob(in, blobs[i], raw)) continue;
                    ParsedPrimitiveBlock blk;
                    parsePrimitiveBlockHeader(raw.data(), raw.size(), blk);
                    for (auto [gp, gend] : blk.groups) {
                        const uint8_t* p = gp;
                        while (p < gend) {
                            uint64_t tag = readVarint(p, gend);
                            uint32_t field = static_cast<uint32_t>(tag >> 3);
                            uint32_t wire = static_cast<uint32_t>(tag & 7);
                            if (field == 1 && wire == 2) {
                                // Regular Node
                                uint64_t l = readVarint(p, gend);
                                const uint8_t* np = p;
                                const uint8_t* nend = p + std::min<uint64_t>(l, gend - p);
                                p = nend;
                                int64_t nid = 0, rawLat = 0, rawLon = 0;
                                std::vector<uint32_t> keys, vals;
                                while (np < nend) {
                                    uint64_t ntag = readVarint(np, nend);
                                    uint32_t nf = static_cast<uint32_t>(ntag >> 3);
                                    uint32_t nw = static_cast<uint32_t>(ntag & 7);
                                    if (nf == 1 && nw == 0) nid = decodeZigZag64(readVarint(np, nend));
                                    else if (nf == 2 && nw == 2) {
                                        uint64_t pl = readVarint(np, nend);
                                        const uint8_t* pp = np;
                                        const uint8_t* pe = np + std::min<uint64_t>(pl, nend - np);
                                        np = pe;
                                        while (pp < pe) keys.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (nf == 3 && nw == 2) {
                                        uint64_t pl = readVarint(np, nend);
                                        const uint8_t* pp = np;
                                        const uint8_t* pe = np + std::min<uint64_t>(pl, nend - np);
                                        np = pe;
                                        while (pp < pe) vals.push_back(static_cast<uint32_t>(readVarint(pp, pe)));
                                    } else if (nf == 8 && nw == 0) rawLat = decodeZigZag64(readVarint(np, nend));
                                    else if (nf == 9 && nw == 0) rawLon = decodeZigZag64(readVarint(np, nend));
                                    else skipField(np, nend, nw);
                                }
                                int32_t latE7 = static_cast<int32_t>((blk.latOffset + int64_t(blk.granularity) * rawLat) / 100);
                                int32_t lonE7 = static_cast<int32_t>((blk.lonOffset + int64_t(blk.granularity) * rawLon) / 100);
                                recordNode(nid, latE7, lonE7);
                                if (!keys.empty() && keys.size() == vals.size()) {
                                    std::vector<std::pair<uint32_t, uint32_t>> kvs;
                                    kvs.reserve(keys.size());
                                    for (size_t k = 0; k < keys.size(); ++k) kvs.emplace_back(keys[k], vals[k]);
                                    handleNodeTags(latE7, lonE7, blk.strings, kvs);
                                }
                            } else if (field == 2 && wire == 2) {
                                // DenseNodes
                                uint64_t l = readVarint(p, gend);
                                const uint8_t* dp = p;
                                const uint8_t* dend = p + std::min<uint64_t>(l, gend - p);
                                p = dend;

                                const uint8_t* idP = nullptr; const uint8_t* idE = nullptr;
                                const uint8_t* latP = nullptr; const uint8_t* latE = nullptr;
                                const uint8_t* lonP = nullptr; const uint8_t* lonE = nullptr;
                                const uint8_t* kvP = nullptr; const uint8_t* kvE = nullptr;

                                while (dp < dend) {
                                    uint64_t dtag = readVarint(dp, dend);
                                    uint32_t df = static_cast<uint32_t>(dtag >> 3);
                                    uint32_t dw = static_cast<uint32_t>(dtag & 7);
                                    if (dw == 2 && (df == 1 || df == 8 || df == 9 || df == 10)) {
                                        uint64_t pl = readVarint(dp, dend);
                                        const uint8_t* endSub = dp + std::min<uint64_t>(pl, dend - dp);
                                        if (df == 1) { idP = dp; idE = endSub; }
                                        else if (df == 8) { latP = dp; latE = endSub; }
                                        else if (df == 9) { lonP = dp; lonE = endSub; }
                                        else if (df == 10) { kvP = dp; kvE = endSub; }
                                        dp = endSub;
                                    } else {
                                        skipField(dp, dend, dw);
                                    }
                                }

                                int64_t curId = 0, curLat = 0, curLon = 0;
                                std::vector<std::pair<uint32_t, uint32_t>> kvs;
                                while (idP < idE && latP < latE && lonP < lonE) {
                                    curId += decodeZigZag64(readVarint(idP, idE));
                                    curLat += decodeZigZag64(readVarint(latP, latE));
                                    curLon += decodeZigZag64(readVarint(lonP, lonE));
                                    int32_t latE7 = static_cast<int32_t>((blk.latOffset + int64_t(blk.granularity) * curLat) / 100);
                                    int32_t lonE7 = static_cast<int32_t>((blk.lonOffset + int64_t(blk.granularity) * curLon) / 100);
                                    recordNode(curId, latE7, lonE7);

                                    if (kvP != nullptr && kvP < kvE) {
                                        kvs.clear();
                                        while (kvP < kvE) {
                                            uint32_t k = static_cast<uint32_t>(readVarint(kvP, kvE));
                                            if (k == 0) break;
                                            if (kvP >= kvE) break;
                                            uint32_t v = static_cast<uint32_t>(readVarint(kvP, kvE));
                                            kvs.emplace_back(k, v);
                                        }
                                        if (!kvs.empty()) {
                                            handleNodeTags(latE7, lonE7, blk.strings, kvs);
                                        }
                                    }
                                }
                            } else {
                                skipField(p, gend, wire);
                            }
                        }
                    }
                }
            });
        }
        for (auto& w : workers) w.join();
    }

    auto lookupNodeIdx = [&](int64_t nid) -> int64_t {
        auto it = std::lower_bound(neededNodeIds.begin(), neededNodeIds.end(), nid);
        if (it == neededNodeIds.end() || *it != nid) return -1;
        size_t idx = static_cast<size_t>(it - neededNodeIds.begin());
        if (nodeLat[idx] == kInvalidCoord) return -1;
        return static_cast<int64_t>(idx);
    };

    // Merge localities and build 0.1-degree spatial lookup for nearest city/town
    std::vector<LocalityNode> localities;
    for (auto& v : threadLocalities) {
        for (auto& l : v) localities.push_back(std::move(l));
        v.clear();
    }
    std::unordered_map<int64_t, std::vector<size_t>> locGrid;
    auto locCellKey = [](int32_t latE7, int32_t lonE7) -> int64_t {
        int32_t r = latE7 / 1000000;  // 0.1 deg
        int32_t c = lonE7 / 1000000;
        return (int64_t(r) << 32) ^ uint32_t(c);
    };
    for (size_t i = 0; i < localities.size(); ++i) {
        locGrid[locCellKey(localities[i].latE7, localities[i].lonE7)].push_back(i);
    }

    auto nearestLocality = [&](int32_t latE7, int32_t lonE7) -> std::string {
        int32_t cr = latE7 / 1000000;
        int32_t cc = lonE7 / 1000000;
        double bestScore = 1e18;
        std::string best = cfg.regionName;
        for (int dr = -2; dr <= 2; ++dr) {
            for (int dc = -2; dc <= 2; ++dc) {
                auto it = locGrid.find((int64_t(cr + dr) << 32) ^ uint32_t(cc + dc));
                if (it == locGrid.end()) continue;
                for (size_t idx : it->second) {
                    const auto& l = localities[idx];
                    double dLat = double(l.latE7 - latE7) * 1e-7;
                    double dLon = double(l.lonE7 - lonE7) * 1e-7;
                    double dist2 = dLat * dLat + dLon * dLon;
                    // Slightly prefer cities/towns over tiny hamlets
                    double score = dist2 * (1.0 + 0.35 * l.rank);
                    if (score < bestScore) {
                        bestScore = score;
                        best = l.name;
                    }
                }
            }
        }
        return best;
    };

    // -----------------------------------------------------------------------
    // Pass 3a: Places TSV output (nodes + POI ways + deduplicated named streets)
    // -----------------------------------------------------------------------
    std::vector<PlaceEntry> allPlaces;
    for (auto& v : threadNodePlaces) {
        for (auto& p : v) allPlaces.push_back(std::move(p));
        v.clear();
    }

    // Deduplicate named streets per (lowercase name, 0.05 deg cell ~ 5 km)
    struct StreetKey {
        std::string lowerName;
        int32_t cellLat;
        int32_t cellLon;
        bool operator==(const StreetKey& o) const {
            return cellLat == o.cellLat && cellLon == o.cellLon && lowerName == o.lowerName;
        }
    };
    struct StreetKeyHash {
        size_t operator()(const StreetKey& k) const {
            size_t h = std::hash<std::string>{}(k.lowerName);
            h ^= std::hash<int32_t>{}(k.cellLat) + 0x9e3779b9 + (h << 6) + (h >> 2);
            h ^= std::hash<int32_t>{}(k.cellLon) + 0x9e3779b9 + (h << 6) + (h >> 2);
            return h;
        }
    };
    std::unordered_set<StreetKey, StreetKeyHash> seenStreets;

    for (const auto& w : ways) {
        if (w.kind == WayKind::Road && !w.name.empty()) {
            int64_t midIdx = lookupNodeIdx(w.nodeIds[w.nodeIds.size() / 2]);
            if (midIdx < 0) continue;
            int32_t latE7 = nodeLat[midIdx];
            int32_t lonE7 = nodeLon[midIdx];
            StreetKey sk{toLowerAscii(w.name), latE7 / 500000, lonE7 / 500000};
            if (seenStreets.insert(sk).second) {
                std::string loc = w.subtitleHint.empty() ? nearestLocality(latE7, lonE7) : w.subtitleHint;
                allPlaces.push_back(PlaceEntry{
                    w.name,
                    "Street, " + loc,
                    "street",
                    latE7,
                    lonE7,
                    5,
                });
            }
        } else if (w.kind == WayKind::Poi && !w.name.empty()) {
            int64_t idx = lookupNodeIdx(w.nodeIds[0]);
            if (idx < 0) continue;
            int32_t latE7 = nodeLat[idx];
            int32_t lonE7 = nodeLon[idx];
            std::string sub = w.subtitleHint;
            if (sub.empty()) {
                sub = w.category + ", " + nearestLocality(latE7, lonE7);
            }
            allPlaces.push_back(PlaceEntry{w.name, sub, toLowerAscii(w.category), latE7, lonE7, 4});
        }
    }

    {
        std::ofstream tsv(cfg.outDir + "/places.tsv", std::ios::binary);
        for (const auto& pe : allPlaces) {
            tsv << pe.name << '\t' << pe.subtitle << '\t' << pe.category << '\t'
                << pe.latE7 << '\t' << pe.lonE7 << '\t' << int(pe.rank) << '\n';
        }
    }
    std::cerr << "builder: wrote " << allPlaces.size() << " places to places.tsv\n";

    // -----------------------------------------------------------------------
    // Pass 3b: Stitch water multipolygon outer rings
    // -----------------------------------------------------------------------
    std::unordered_map<int64_t, size_t> wayIdToIdx;
    for (size_t i = 0; i < ways.size(); ++i) {
        if (ways[i].kind == WayKind::WaterRelMember || ways[i].kind == WayKind::WaterPoly ||
            ways[i].kind == WayKind::WaterLine) {
            wayIdToIdx[ways[i].osmId] = i;
        }
    }

    std::vector<std::vector<int64_t>> stitchedWaterRings;
    for (const auto& rel : waterRels) {
        std::vector<std::vector<int64_t>> segs;
        for (int64_t wid : rel.outerWayIds) {
            auto it = wayIdToIdx.find(wid);
            if (it == wayIdToIdx.end()) continue;
            const auto& nids = ways[it->second].nodeIds;
            if (nids.size() >= 2) segs.push_back(nids);
        }
        std::vector<bool> used(segs.size(), false);
        for (size_t s = 0; s < segs.size(); ++s) {
            if (used[s]) continue;
            used[s] = true;
            std::vector<int64_t> ring = segs[s];
            bool progress = true;
            while (progress && ring.front() != ring.back()) {
                progress = false;
                for (size_t j = 0; j < segs.size(); ++j) {
                    if (used[j]) continue;
                    if (segs[j].front() == ring.back()) {
                        ring.insert(ring.end(), segs[j].begin() + 1, segs[j].end());
                        used[j] = true;
                        progress = true;
                        break;
                    } else if (segs[j].back() == ring.back()) {
                        ring.insert(ring.end(), segs[j].rbegin() + 1, segs[j].rend());
                        used[j] = true;
                        progress = true;
                        break;
                    }
                }
            }
            if (ring.size() >= 4 && ring.front() == ring.back()) {
                stitchedWaterRings.push_back(std::move(ring));
            }
        }
    }
    std::cerr << "builder: stitched " << stitchedWaterRings.size() << " multipolygon water rings\n";

    // -----------------------------------------------------------------------
    // Pass 3c: Build Vector Tiles (tiles.pmtiles, PMTiles v3 + MVT v2.1)
    // -----------------------------------------------------------------------
    std::unordered_map<uint64_t, TileBucket> tiles;

    auto addPolyToZoom = [&](const std::vector<int64_t>& nids, int z) {
        std::vector<std::pair<double, double>> worldPts;
        worldPts.reserve(nids.size());
        double minTx = 1e18, maxTx = -1e18, minTy = 1e18, maxTy = -1e18;
        for (int64_t nid : nids) {
            int64_t idx = lookupNodeIdx(nid);
            if (idx < 0) continue;
            double tx = lonToTileX(nodeLon[idx] * 1e-7, z);
            double ty = latToTileY(nodeLat[idx] * 1e-7, z);
            if (!worldPts.empty()) {
                double dx = (tx - worldPts.back().first) * kMvtExtent;
                double dy = (ty - worldPts.back().second) * kMvtExtent;
                if (dx * dx + dy * dy < 4.0) continue;  // skip < 2px micro-vertices
            }
            worldPts.emplace_back(tx, ty);
            minTx = std::min(minTx, tx);
            maxTx = std::max(maxTx, tx);
            minTy = std::min(minTy, ty);
            maxTy = std::max(maxTy, ty);
        }
        if (worldPts.size() < 3) return;
        // Skip tiny water ponds (< 3x3 MVT units at this zoom)
        if ((maxTx - minTx) * kMvtExtent < 3.0 && (maxTy - minTy) * kMvtExtent < 3.0) return;

        int maxCoord = (1 << z) - 1;
        int x0 = std::max(0, static_cast<int>(std::floor(minTx)));
        int x1 = std::min(maxCoord, static_cast<int>(std::floor(maxTx)));
        int y0 = std::max(0, static_cast<int>(std::floor(minTy)));
        int y1 = std::min(maxCoord, static_cast<int>(std::floor(maxTy)));
        // Safety cap for degenerate global polygons
        if ((x1 - x0 + 1) * (y1 - y0 + 1) > 4096) return;

        std::vector<Pt> local;
        local.reserve(worldPts.size());
        for (int tx = x0; tx <= x1; ++tx) {
            for (int ty = y0; ty <= y1; ++ty) {
                local.clear();
                for (const auto& wp : worldPts) {
                    local.push_back(Pt{(wp.first - tx) * kMvtExtent, (wp.second - ty) * kMvtExtent});
                }
                auto clipped = clipPolygonToTile(local);
                if (clipped.size() < 3) continue;
                uint64_t tid = zxyToTileId(z, static_cast<uint64_t>(tx), static_cast<uint64_t>(ty));
                MvtFeature feat;
                feat.geomType = 3;
                feat.tags.emplace_back("kind", "water");
                feat.parts.push_back(std::move(clipped));
                tiles[tid].water.push_back(std::move(feat));
            }
        }
    };

    auto addLineToZoom = [&](const std::vector<int64_t>& nids, int z, bool isWater,
                             const std::string& cls, const std::string& name) {
        std::vector<std::pair<double, double>> worldPts;
        worldPts.reserve(nids.size());
        double minTx = 1e18, maxTx = -1e18, minTy = 1e18, maxTy = -1e18;
        for (size_t i = 0; i < nids.size(); ++i) {
            int64_t idx = lookupNodeIdx(nids[i]);
            if (idx < 0) continue;
            double tx = lonToTileX(nodeLon[idx] * 1e-7, z);
            double ty = latToTileY(nodeLat[idx] * 1e-7, z);
            if (!worldPts.empty() && i + 1 < nids.size()) {
                double dx = (tx - worldPts.back().first) * kMvtExtent;
                double dy = (ty - worldPts.back().second) * kMvtExtent;
                if (dx * dx + dy * dy < 4.0) continue;
            }
            worldPts.emplace_back(tx, ty);
            minTx = std::min(minTx, tx);
            maxTx = std::max(maxTx, tx);
            minTy = std::min(minTy, ty);
            maxTy = std::max(maxTy, ty);
        }
        if (worldPts.size() < 2) return;
        int maxCoord = (1 << z) - 1;
        int x0 = std::max(0, static_cast<int>(std::floor(minTx)));
        int x1 = std::min(maxCoord, static_cast<int>(std::floor(maxTx)));
        int y0 = std::max(0, static_cast<int>(std::floor(minTy)));
        int y1 = std::min(maxCoord, static_cast<int>(std::floor(maxTy)));
        if ((x1 - x0 + 1) * (y1 - y0 + 1) > 2048) return;

        std::vector<Pt> local;
        local.reserve(worldPts.size());
        for (int tx = x0; tx <= x1; ++tx) {
            for (int ty = y0; ty <= y1; ++ty) {
                local.clear();
                for (const auto& wp : worldPts) {
                    local.push_back(Pt{(wp.first - tx) * kMvtExtent, (wp.second - ty) * kMvtExtent});
                }
                auto clipped = clipPolylineToTile(local);
                if (clipped.empty()) continue;
                uint64_t tid = zxyToTileId(z, static_cast<uint64_t>(tx), static_cast<uint64_t>(ty));
                MvtFeature feat;
                feat.geomType = 2;
                if (isWater) {
                    feat.tags.emplace_back("kind", cls);
                    feat.parts = std::move(clipped);
                    tiles[tid].water.push_back(std::move(feat));
                } else {
                    feat.tags.emplace_back("class", cls);
                    if (!name.empty() && z >= 12) feat.tags.emplace_back("name", name);
                    feat.parts = std::move(clipped);
                    tiles[tid].roads.push_back(std::move(feat));
                }
            }
        }
    };

    uint64_t waterFeatureCount = 0;
    uint64_t roadFeatureCount = 0;

    for (int z : cfg.zooms) {
        // Water polygons from multipolygons
        for (const auto& ring : stitchedWaterRings) {
            addPolyToZoom(ring, z);
        }
        // Ways (water & roads)
        for (const auto& w : ways) {
            if (w.kind == WayKind::WaterPoly) {
                addPolyToZoom(w.nodeIds, z);
                if (z == cfg.zooms.back()) ++waterFeatureCount;
            } else if (w.kind == WayKind::WaterLine) {
                if (z < 12 && w.category == "stream") continue;
                if (z < 8 && w.category == "canal") continue;
                addLineToZoom(w.nodeIds, z, true, w.category.empty() ? "river" : w.category, "");
                if (z == cfg.zooms.back()) ++waterFeatureCount;
            } else if (w.kind == WayKind::Road) {
                // Filter roads cleanly by zoom
                if (z <= 6 && w.roadClass > kClassTrunk) continue;
                if (z <= 8 && w.roadClass > kClassPrimary) continue;
                if (z <= 10 && w.roadClass > kClassSecondary) continue;
                if (z <= 12 && w.roadClass > kClassTertiary) continue;
                const std::string cls = (w.tileRoadRank == 0) ? "major" : (w.tileRoadRank == 1 ? "named" : "minor");
                addLineToZoom(w.nodeIds, z, false, cls, w.name);
                if (z == cfg.zooms.back()) ++roadFeatureCount;
            }
        }
        // Places (cities/towns/suburbs/villages)
        for (const auto& loc : localities) {
            if (z <= 6 && loc.rank > 0) continue;
            if (z <= 8 && loc.rank > 1) continue;
            if (z <= 10 && loc.rank > 2) continue;
            double txD = lonToTileX(loc.lonE7 * 1e-7, z);
            double tyD = latToTileY(loc.latE7 * 1e-7, z);
            int maxCoord = (1 << z) - 1;
            int tx = std::max(0, std::min(maxCoord, static_cast<int>(std::floor(txD))));
            int ty = std::max(0, std::min(maxCoord, static_cast<int>(std::floor(tyD))));
            IPt ip{static_cast<int32_t>(std::lround((txD - tx) * kMvtExtent)),
                   static_cast<int32_t>(std::lround((tyD - ty) * kMvtExtent))};
            uint64_t tid = zxyToTileId(z, static_cast<uint64_t>(tx), static_cast<uint64_t>(ty));
            MvtFeature feat;
            feat.geomType = 1;
            feat.tags.emplace_back("name", loc.name);
            const char* pcls = loc.rank == 0 ? "city" : (loc.rank == 1 ? "town" : (loc.rank == 2 ? "suburb" : "village"));
            feat.tags.emplace_back("class", pcls);
            feat.parts.push_back({ip});
            tiles[tid].places.push_back(std::move(feat));
        }
        std::cerr << "builder: rasterized vector zoom z=" << z << " (total tiles so far: " << tiles.size() << ")\n";
    }

    // Sort tile IDs (Hilbert order) and encode+gzip in parallel
    std::vector<uint64_t> sortedTileIds;
    sortedTileIds.reserve(tiles.size());
    for (const auto& kv : tiles) sortedTileIds.push_back(kv.first);
    std::sort(sortedTileIds.begin(), sortedTileIds.end());

    std::vector<std::vector<uint8_t>> gzTiles(sortedTileIds.size());
    {
        std::atomic<size_t> nextIdx{0};
        std::vector<std::thread> workers;
        for (int t = 0; t < nThreads; ++t) {
            workers.emplace_back([&]() {
                std::vector<uint8_t> mvt;
                while (true) {
                    size_t i = nextIdx.fetch_add(1);
                    if (i >= sortedTileIds.size()) break;
                    const TileBucket& b = tiles.at(sortedTileIds[i]);
                    mvt.clear();
                    encodeMvtLayer(mvt, "water", b.water);
                    encodeMvtLayer(mvt, "roads", b.roads);
                    encodeMvtLayer(mvt, "places", b.places);
                    if (!mvt.empty()) {
                        gzTiles[i] = gzipCompress(mvt.data(), mvt.size(), 6);
                    }
                }
            });
        }
        for (auto& w : workers) w.join();
    }
    tiles.clear();

    // Assemble PMTiles v3 entries + root/leaf directories
    std::vector<PmDirEntry> tileEntries;
    tileEntries.reserve(sortedTileIds.size());
    uint64_t tileDataCursor = 0;
    for (size_t i = 0; i < sortedTileIds.size(); ++i) {
        if (gzTiles[i].empty()) continue;
        tileEntries.push_back(PmDirEntry{
            sortedTileIds[i],
            tileDataCursor,
            static_cast<uint32_t>(gzTiles[i].size()),
            1,
        });
        tileDataCursor += gzTiles[i].size();
    }

    std::vector<uint8_t> rootDirBytes;
    std::vector<uint8_t> leafDirsBytes;
    constexpr size_t kLeafSize = 4096;
    if (tileEntries.size() <= kLeafSize) {
        rootDirBytes = serializePmDirectory(tileEntries);
    } else {
        std::vector<PmDirEntry> rootEntries;
        for (size_t start = 0; start < tileEntries.size(); start += kLeafSize) {
            size_t end = std::min(tileEntries.size(), start + kLeafSize);
            std::vector<PmDirEntry> slice(tileEntries.begin() + start, tileEntries.begin() + end);
            auto leafGz = serializePmDirectory(slice);
            rootEntries.push_back(PmDirEntry{
                slice.front().tileId,
                static_cast<uint64_t>(leafDirsBytes.size()),
                static_cast<uint32_t>(leafGz.size()),
                0,  // runLength == 0 indicates leaf directory
            });
            leafDirsBytes.insert(leafDirsBytes.end(), leafGz.begin(), leafGz.end());
        }
        rootDirBytes = serializePmDirectory(rootEntries);
    }

    // Build PMTiles JSON metadata (gzip-compressed)
    std::ostringstream metaJson;
    metaJson << "{\"name\":\"" << cfg.regionName
             << "\",\"attribution\":\"© OpenStreetMap contributors (ODbL-1.0)\",\"zooms\":[";
    for (size_t i = 0; i < cfg.zooms.size(); ++i) {
        if (i > 0) metaJson << ",";
        metaJson << cfg.zooms[i];
    }
    metaJson << "],\"vector_layers\":[{\"id\":\"water\"},{\"id\":\"roads\"},{\"id\":\"places\"}]}";
    std::string metaStr = metaJson.str();
    auto metaGz = gzipCompress(reinterpret_cast<const uint8_t*>(metaStr.data()), metaStr.size(), 6);

    uint64_t rootOff = 127;
    uint64_t metaOff = rootOff + rootDirBytes.size();
    uint64_t leafOff = metaOff + metaGz.size();
    uint64_t dataOff = leafOff + leafDirsBytes.size();

    std::vector<uint8_t> pmHeader;
    pmHeader.reserve(127);
    const char magic[7] = {'P', 'M', 'T', 'i', 'l', 'e', 's'};
    pmHeader.insert(pmHeader.end(), magic, magic + 7);
    pmHeader.push_back(3);  // version 3
    writeU64LE(pmHeader, rootOff);
    writeU64LE(pmHeader, rootDirBytes.size());
    writeU64LE(pmHeader, metaOff);
    writeU64LE(pmHeader, metaGz.size());
    writeU64LE(pmHeader, leafOff);
    writeU64LE(pmHeader, leafDirsBytes.size());
    writeU64LE(pmHeader, dataOff);
    writeU64LE(pmHeader, tileDataCursor);
    writeU64LE(pmHeader, tileEntries.size());
    writeU64LE(pmHeader, tileEntries.size());
    writeU64LE(pmHeader, tileEntries.size());
    pmHeader.push_back(1);  // clustered = true
    pmHeader.push_back(2);  // internalCompression = gzip
    pmHeader.push_back(2);  // tileCompression = gzip
    pmHeader.push_back(1);  // tileType = MVT
    pmHeader.push_back(static_cast<uint8_t>(cfg.zooms.front()));
    pmHeader.push_back(static_cast<uint8_t>(cfg.zooms.back()));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.minLon * 1e7)));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.minLat * 1e7)));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.maxLon * 1e7)));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.maxLat * 1e7)));
    pmHeader.push_back(static_cast<uint8_t>(cfg.centerZoom));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.centerLon * 1e7)));
    writeI32LE(pmHeader, static_cast<int32_t>(std::lround(cfg.centerLat * 1e7)));

    {
        std::ofstream pf(cfg.outDir + "/tiles.pmtiles", std::ios::binary);
        pf.write(reinterpret_cast<const char*>(pmHeader.data()), pmHeader.size());
        pf.write(reinterpret_cast<const char*>(rootDirBytes.data()), rootDirBytes.size());
        pf.write(reinterpret_cast<const char*>(metaGz.data()), metaGz.size());
        if (!leafDirsBytes.empty()) {
            pf.write(reinterpret_cast<const char*>(leafDirsBytes.data()), leafDirsBytes.size());
        }
        for (const auto& t : gzTiles) {
            if (!t.empty()) pf.write(reinterpret_cast<const char*>(t.data()), t.size());
        }
    }
    uint64_t finalTileCount = tileEntries.size();
    gzTiles.clear();
    gzTiles.shrink_to_fit();
    std::cerr << "builder: wrote tiles.pmtiles (" << finalTileCount << " tiles, "
              << (dataOff + tileDataCursor) / (1024 * 1024) << " MB)\n";

    // -----------------------------------------------------------------------
    // Pass 3d: Build Routing Graph (routing.vrg)
    // -----------------------------------------------------------------------
    // Count how many routable ways touch each needed node
    std::vector<uint8_t> routeNodeDeg(neededNodeIds.size(), 0);
    for (const auto& w : ways) {
        if (w.kind != WayKind::Road && w.kind != WayKind::Rail) continue;
        if (w.modeFwd == 0 && w.modeRev == 0) continue;
        for (size_t i = 0; i < w.nodeIds.size(); ++i) {
            int64_t idx = lookupNodeIdx(w.nodeIds[i]);
            if (idx < 0) continue;
            uint8_t inc = (i == 0 || i + 1 == w.nodeIds.size()) ? 1 : 2;
            uint32_t next = static_cast<uint32_t>(routeNodeDeg[idx]) + inc;
            routeNodeDeg[idx] = static_cast<uint8_t>(std::min<uint32_t>(next, 255));
        }
    }

    // String table for road/rail names
    std::vector<uint8_t> nameTable;
    nameTable.push_back(0);  // offset 0 = empty string
    std::unordered_map<std::string, uint32_t> nameOffsets;
    auto internName = [&](const std::string& name) -> uint32_t {
        if (name.empty()) return 0;
        auto it = nameOffsets.find(name);
        if (it != nameOffsets.end()) return it->second;
        uint32_t off = static_cast<uint32_t>(nameTable.size());
        nameTable.insert(nameTable.end(), name.begin(), name.end());
        nameTable.push_back(0);
        nameOffsets.emplace(name, off);
        return off;
    };

    // Map neededNodeIdx -> compact vertex ID (0..numVertices-1)
    constexpr uint32_t kNoVertex = std::numeric_limits<uint32_t>::max();
    std::vector<uint32_t> nodeToVertex(neededNodeIds.size(), kNoVertex);
    std::vector<int32_t> vLat;
    std::vector<int32_t> vLon;
    std::vector<uint8_t> vIsRail;
    std::vector<uint8_t> vIsWalk;

    auto getOrCreateVertex = [&](int64_t idx, bool isRail, bool isWalk) -> uint32_t {
        uint32_t v = nodeToVertex[idx];
        if (v == kNoVertex) {
            v = static_cast<uint32_t>(vLat.size());
            nodeToVertex[idx] = v;
            vLat.push_back(nodeLat[idx]);
            vLon.push_back(nodeLon[idx]);
            vIsRail.push_back(isRail ? 1 : 0);
            vIsWalk.push_back(isWalk ? 1 : 0);
        } else {
            if (isRail) vIsRail[v] = 1;
            if (isWalk) vIsWalk[v] = 1;
        }
        return v;
    };

    struct DirEdgeRec {
        uint32_t from;
        uint32_t to;
        uint32_t distAndMeta;
        uint32_t nameOff;
    };
    std::vector<DirEdgeRec> rawEdges;
    rawEdges.reserve(ways.size() * 4);

    auto packEdgeMeta = [](uint32_t distM, uint8_t modes, uint8_t roadClass) -> uint32_t {
        uint32_t d = std::max<uint32_t>(1, std::min<uint32_t>(distM, 0xFFFFFFu));
        return d | (uint32_t(modes & 0x0Fu) << 24) | (uint32_t(roadClass & 0x0Fu) << 28);
    };

    for (const auto& w : ways) {
        if (w.kind != WayKind::Road && w.kind != WayKind::Rail) continue;
        if (w.modeFwd == 0 && w.modeRev == 0) continue;

        bool isRail = (w.kind == WayKind::Rail);
        bool isWalk = ((w.modeFwd | w.modeRev) & kModeFoot) != 0;
        uint32_t nameOff = internName(w.name);

        // Resolve valid node indices along this way
        std::vector<int64_t> idxs;
        idxs.reserve(w.nodeIds.size());
        for (int64_t nid : w.nodeIds) {
            int64_t idx = lookupNodeIdx(nid);
            if (idx >= 0) idxs.push_back(idx);
        }
        if (idxs.size() < 2) continue;

        size_t segStart = 0;
        double accDist = 0.0;
        double segBearing = bearingDeg(nodeLat[idxs[0]] * 1e-7, nodeLon[idxs[0]] * 1e-7,
                                       nodeLat[idxs[1]] * 1e-7, nodeLon[idxs[1]] * 1e-7);

        for (size_t i = 1; i < idxs.size(); ++i) {
            int64_t prev = idxs[i - 1];
            int64_t cur = idxs[i];
            double stepM = haversineMeters(nodeLat[prev] * 1e-7, nodeLon[prev] * 1e-7,
                                           nodeLat[cur] * 1e-7, nodeLon[cur] * 1e-7);
            accDist += stepM;

            bool mustBreak = (i + 1 == idxs.size()) || (routeNodeDeg[cur] != 2) || (accDist >= 250.0);
            if (!mustBreak) {
                int64_t nxt = idxs[i + 1];
                double nextBearing = bearingDeg(nodeLat[cur] * 1e-7, nodeLon[cur] * 1e-7,
                                                nodeLat[nxt] * 1e-7, nodeLon[nxt] * 1e-7);
                if (angleDiffDeg(segBearing, nextBearing) > 18.0) {
                    mustBreak = true;
                }
            }
            if (mustBreak) {
                uint32_t u = getOrCreateVertex(idxs[segStart], isRail, isWalk);
                uint32_t v = getOrCreateVertex(cur, isRail, isWalk);
                if (u != v) {
                    uint32_t dm = static_cast<uint32_t>(std::lround(std::max(1.0, accDist)));
                    if (w.modeFwd != 0) {
                        rawEdges.push_back(DirEdgeRec{u, v, packEdgeMeta(dm, w.modeFwd, w.roadClass), nameOff});
                    }
                    if (w.modeRev != 0) {
                        rawEdges.push_back(DirEdgeRec{v, u, packEdgeMeta(dm, w.modeRev, w.roadClass), nameOff});
                    }
                }
                segStart = i;
                accDist = 0.0;
                if (i + 1 < idxs.size()) {
                    segBearing = bearingDeg(nodeLat[cur] * 1e-7, nodeLon[cur] * 1e-7,
                                            nodeLat[idxs[i + 1]] * 1e-7, nodeLon[idxs[i + 1]] * 1e-7);
                }
            }
        }
    }

    // Filter disconnected micro-components (courtyards, isolated footpaths/driveways)
    // via Union-Find so endpoint snapping always lands on the connected regional network.
    {
        size_t nV = vLat.size();
        if (nV >= 200) {
            std::vector<uint32_t> parent(nV);
            std::vector<uint32_t> compSize(nV, 1);
            for (size_t i = 0; i < nV; ++i) parent[i] = static_cast<uint32_t>(i);
            auto findRoot = [&](uint32_t x) {
                uint32_t r = x;
                while (parent[r] != r) r = parent[r];
                while (parent[x] != r) {
                    uint32_t nxt = parent[x];
                    parent[x] = r;
                    x = nxt;
                }
                return r;
            };
            for (const auto& e : rawEdges) {
                uint32_t ra = findRoot(e.from);
                uint32_t rb = findRoot(e.to);
                if (ra != rb) {
                    if (compSize[ra] < compSize[rb]) std::swap(ra, rb);
                    parent[rb] = ra;
                    compSize[ra] += compSize[rb];
                }
            }

            constexpr uint32_t kMinComp = 50;
            std::vector<uint32_t> remap(nV, kNoVertex);
            std::vector<int32_t> newLat, newLon;
            std::vector<uint8_t> newRail, newWalk;
            newLat.reserve(nV);
            newLon.reserve(nV);
            newRail.reserve(nV);
            newWalk.reserve(nV);

            for (size_t i = 0; i < nV; ++i) {
                if (compSize[findRoot(static_cast<uint32_t>(i))] >= kMinComp) {
                    remap[i] = static_cast<uint32_t>(newLat.size());
                    newLat.push_back(vLat[i]);
                    newLon.push_back(vLon[i]);
                    newRail.push_back(vIsRail[i]);
                    newWalk.push_back(vIsWalk[i]);
                }
            }
            std::vector<DirEdgeRec> keptEdges;
            keptEdges.reserve(rawEdges.size());
            for (const auto& e : rawEdges) {
                uint32_t nf = remap[e.from];
                uint32_t nt = remap[e.to];
                if (nf != kNoVertex && nt != kNoVertex) {
                    keptEdges.push_back(DirEdgeRec{nf, nt, e.distAndMeta, e.nameOff});
                }
            }
            std::cerr << "builder: connected-component filter kept " << newLat.size() << " / " << nV
                      << " routing nodes (" << keptEdges.size() << " / " << rawEdges.size() << " edges)\n";
            vLat.swap(newLat);
            vLon.swap(newLon);
            vIsRail.swap(newRail);
            vIsWalk.swap(newWalk);
            rawEdges.swap(keptEdges);
        }
    }

    // Build spatial grid (0.02 deg cells ~ 2 km) over routing vertices
    int32_t gridMinLatE7 = static_cast<int32_t>(std::floor(cfg.minLat * 1e7));
    int32_t gridMinLonE7 = static_cast<int32_t>(std::floor(cfg.minLon * 1e7));
    int32_t gridMaxLatE7 = static_cast<int32_t>(std::ceil(cfg.maxLat * 1e7));
    int32_t gridMaxLonE7 = static_cast<int32_t>(std::ceil(cfg.maxLon * 1e7));
    for (size_t i = 0; i < vLat.size(); ++i) {
        gridMinLatE7 = std::min(gridMinLatE7, vLat[i]);
        gridMaxLatE7 = std::max(gridMaxLatE7, vLat[i]);
        gridMinLonE7 = std::min(gridMinLonE7, vLon[i]);
        gridMaxLonE7 = std::max(gridMaxLonE7, vLon[i]);
    }
    constexpr int32_t kCellSizeE7 = 200000;  // 0.02 deg
    uint32_t gridRows = static_cast<uint32_t>(std::max<int64_t>(1, (int64_t(gridMaxLatE7) - gridMinLatE7) / kCellSizeE7 + 1));
    uint32_t gridCols = static_cast<uint32_t>(std::max<int64_t>(1, (int64_t(gridMaxLonE7) - gridMinLonE7) / kCellSizeE7 + 1));
    uint64_t totalCells = uint64_t(gridRows) * uint64_t(gridCols);

    auto vertexCell = [&](uint32_t v) -> uint32_t {
        uint32_t r = static_cast<uint32_t>(std::min<int64_t>(gridRows - 1, std::max<int64_t>(0, (int64_t(vLat[v]) - gridMinLatE7) / kCellSizeE7)));
        uint32_t c = static_cast<uint32_t>(std::min<int64_t>(gridCols - 1, std::max<int64_t>(0, (int64_t(vLon[v]) - gridMinLonE7) / kCellSizeE7)));
        return r * gridCols + c;
    };

    std::vector<uint32_t> gridCounts(totalCells, 0);
    for (uint32_t v = 0; v < vLat.size(); ++v) gridCounts[vertexCell(v)]++;
    std::vector<uint32_t> gridOffsets(totalCells + 1, 0);
    for (size_t c = 0; c < totalCells; ++c) gridOffsets[c + 1] = gridOffsets[c] + gridCounts[c];
    std::vector<uint32_t> gridNodes(vLat.size(), 0);
    {
        std::vector<uint32_t> cursor = gridOffsets;
        for (uint32_t v = 0; v < vLat.size(); ++v) {
            uint32_t cell = vertexCell(v);
            gridNodes[cursor[cell]++] = v;
        }
    }

    // Connect rail/transit vertices to nearest walkable road vertex within 250 m
    uint32_t transferNameOff = internName("Transfer");
    uint64_t transitLinks = 0;
    for (uint32_t v = 0; v < vLat.size(); ++v) {
        if (!vIsRail[v] || vIsWalk[v]) continue;
        uint32_t r = static_cast<uint32_t>(std::min<int64_t>(gridRows - 1, std::max<int64_t>(0, (int64_t(vLat[v]) - gridMinLatE7) / kCellSizeE7)));
        uint32_t c = static_cast<uint32_t>(std::min<int64_t>(gridCols - 1, std::max<int64_t>(0, (int64_t(vLon[v]) - gridMinLonE7) / kCellSizeE7)));
        double bestM = 250.0;
        uint32_t bestU = kNoVertex;
        for (int dr = -1; dr <= 1; ++dr) {
            int nr = int(r) + dr;
            if (nr < 0 || nr >= int(gridRows)) continue;
            for (int dc = -1; dc <= 1; ++dc) {
                int nc = int(c) + dc;
                if (nc < 0 || nc >= int(gridCols)) continue;
                uint32_t cell = uint32_t(nr) * gridCols + uint32_t(nc);
                for (uint32_t k = gridOffsets[cell]; k < gridOffsets[cell + 1]; ++k) {
                    uint32_t u = gridNodes[k];
                    if (!vIsWalk[u]) continue;
                    double dm = haversineMeters(vLat[v] * 1e-7, vLon[v] * 1e-7, vLat[u] * 1e-7, vLon[u] * 1e-7);
                    if (dm < bestM) {
                        bestM = dm;
                        bestU = u;
                    }
                }
            }
        }
        if (bestU != kNoVertex) {
            uint32_t dm = static_cast<uint32_t>(std::lround(std::max(1.0, bestM)));
            uint32_t meta = packEdgeMeta(dm, kModeTransit, kClassFootCycle);
            rawEdges.push_back(DirEdgeRec{v, bestU, meta, transferNameOff});
            rawEdges.push_back(DirEdgeRec{bestU, v, meta, transferNameOff});
            ++transitLinks;
        }
    }

    // Build CSR edge table
    uint32_t numNodes = static_cast<uint32_t>(vLat.size());
    uint32_t numEdges = static_cast<uint32_t>(rawEdges.size());
    std::vector<uint32_t> outDeg(numNodes, 0);
    for (const auto& e : rawEdges) outDeg[e.from]++;
    std::vector<uint32_t> firstEdge(numNodes + 1, 0);
    for (uint32_t u = 0; u < numNodes; ++u) firstEdge[u + 1] = firstEdge[u] + outDeg[u];

    std::vector<RawHalfEdge> csrEdges(numEdges);
    {
        std::vector<uint32_t> cur = firstEdge;
        for (const auto& e : rawEdges) {
            csrEdges[cur[e.from]++] = RawHalfEdge{e.to, e.distAndMeta, e.nameOff};
        }
    }
    rawEdges.clear();
    rawEdges.shrink_to_fit();

    // Write routing.vrg
    // Header (80 bytes):
    //   0..3:   "VRG1"
    //   4..7:   version = 1 (u32)
    //   8..11:  numNodes (u32)
    //   12..15: numEdges (u32)
    //   16..19: nameTableBytes (u32)
    //   20..23: gridMinLatE7 (i32)
    //   24..27: gridMinLonE7 (i32)
    //   28..31: gridCellSizeE7 (i32)
    //   32..35: gridRows (u32)
    //   36..39: gridCols (u32)
    //   40..47: nodesOffset (u64)
    //   48..55: edgesOffset (u64)
    //   56..63: namesOffset (u64)
    //   64..71: gridOffsetsOffset (u64)
    //   72..79: gridNodesOffset (u64)
    uint64_t nodesOffset = 80;
    uint64_t edgesOffset = nodesOffset + uint64_t(numNodes + 1) * 12ULL;
    uint64_t namesOffset = edgesOffset + uint64_t(numEdges) * 12ULL;
    uint64_t gridOffsetsOffset = namesOffset + nameTable.size();
    uint64_t gridNodesOffset = gridOffsetsOffset + uint64_t(totalCells + 1) * 4ULL;

    std::vector<uint8_t> vrgHdr;
    vrgHdr.reserve(80);
    vrgHdr.insert(vrgHdr.end(), {'V', 'R', 'G', '1'});
    writeU32LE(vrgHdr, 1);
    writeU32LE(vrgHdr, numNodes);
    writeU32LE(vrgHdr, numEdges);
    writeU32LE(vrgHdr, static_cast<uint32_t>(nameTable.size()));
    writeI32LE(vrgHdr, gridMinLatE7);
    writeI32LE(vrgHdr, gridMinLonE7);
    writeI32LE(vrgHdr, kCellSizeE7);
    writeU32LE(vrgHdr, gridRows);
    writeU32LE(vrgHdr, gridCols);
    writeU64LE(vrgHdr, nodesOffset);
    writeU64LE(vrgHdr, edgesOffset);
    writeU64LE(vrgHdr, namesOffset);
    writeU64LE(vrgHdr, gridOffsetsOffset);
    writeU64LE(vrgHdr, gridNodesOffset);

    {
        std::ofstream rf(cfg.outDir + "/routing.vrg", std::ios::binary);
        rf.write(reinterpret_cast<const char*>(vrgHdr.data()), vrgHdr.size());

        // Nodes: numNodes + 1 records (latE7, lonE7, firstEdge)
        std::vector<uint8_t> nbuf;
        nbuf.reserve(12 * 4096);
        for (uint32_t u = 0; u <= numNodes; ++u) {
            writeI32LE(nbuf, u < numNodes ? vLat[u] : 0);
            writeI32LE(nbuf, u < numNodes ? vLon[u] : 0);
            writeU32LE(nbuf, firstEdge[u]);
            if (nbuf.size() >= 12 * 4096) {
                rf.write(reinterpret_cast<const char*>(nbuf.data()), nbuf.size());
                nbuf.clear();
            }
        }
        if (!nbuf.empty()) rf.write(reinterpret_cast<const char*>(nbuf.data()), nbuf.size());

        // Edges: numEdges records (to, distAndMeta, nameOffset)
        std::vector<uint8_t> ebuf;
        ebuf.reserve(12 * 4096);
        for (const auto& e : csrEdges) {
            writeU32LE(ebuf, e.to);
            writeU32LE(ebuf, e.distAndMeta);
            writeU32LE(ebuf, e.nameOffset);
            if (ebuf.size() >= 12 * 4096) {
                rf.write(reinterpret_cast<const char*>(ebuf.data()), ebuf.size());
                ebuf.clear();
            }
        }
        if (!ebuf.empty()) rf.write(reinterpret_cast<const char*>(ebuf.data()), ebuf.size());

        // Name table
        rf.write(reinterpret_cast<const char*>(nameTable.data()), nameTable.size());

        // Grid offsets + grid nodes (native LE on x86_64/arm64)
        rf.write(reinterpret_cast<const char*>(gridOffsets.data()), gridOffsets.size() * 4);
        rf.write(reinterpret_cast<const char*>(gridNodes.data()), gridNodes.size() * 4);
    }

    std::cerr << "builder: wrote routing.vrg (" << numNodes << " nodes, " << numEdges
              << " directed edges, " << transitLinks << " transit transfers, "
              << (gridNodesOffset + uint64_t(numNodes) * 4ULL) / (1024 * 1024) << " MB)\n";

    // Write stats.json
    {
        std::ofstream sf(cfg.outDir + "/stats.json", std::ios::binary);
        sf << "{\n"
           << "  \"tiles\": " << finalTileCount << ",\n"
           << "  \"places\": " << allPlaces.size() << ",\n"
           << "  \"routing_nodes\": " << numNodes << ",\n"
           << "  \"routing_edges\": " << numEdges << ",\n"
           << "  \"transit_transfers\": " << transitLinks << ",\n"
           << "  \"water_features\": " << (waterFeatureCount + stitchedWaterRings.size()) << ",\n"
           << "  \"road_features\": " << roadFeatureCount << "\n"
           << "}\n";
    }
    return 0;
}
