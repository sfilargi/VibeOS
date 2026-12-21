# SPDX-License-Identifier: Apache-2.0
"""Read-only Android sparse image reader (unsparse).

Implements the Android sparse file format defined in AOSP
system/core/libsparse/sparse_format.h:21-60 and validated per
system/core/libsparse/sparse_read.cpp:250-460.
"""

import os
import struct
import zlib
from dataclasses import dataclass

# system/core/libsparse/sparse_format.h:35-40
MAGIC = 0xED26FF3A
MAJOR_VERSION = 1
MIN_FILE_HDR_SZ = 28
MIN_CHUNK_HDR_SZ = 12

CHUNK_TYPE_RAW = 0xCAC1
CHUNK_TYPE_FILL = 0xCAC2
CHUNK_TYPE_DONT_CARE = 0xCAC3
CHUNK_TYPE_CRC32 = 0xCAC4

COPY_CHUNK = 1 << 20


class SparseError(ValueError):
    pass


@dataclass(frozen=True)
class SparseHeader:
    major_version: int
    minor_version: int
    file_hdr_sz: int
    chunk_hdr_sz: int
    blk_sz: int
    total_blks: int
    total_chunks: int
    image_checksum: int

    @property
    def output_size(self) -> int:
        return self.total_blks * self.blk_sz


def is_sparse(head: bytes) -> bool:
    return len(head) >= 4 and struct.unpack_from("<I", head, 0)[0] == MAGIC


def _read_exact(f, n: int) -> bytes:
    buf = f.read(n)
    if len(buf) != n:
        raise SparseError(f"truncated sparse image: wanted {n} bytes, got {len(buf)}")
    return buf


def parse_header(f) -> SparseHeader:
    """Parse and validate sparse_header_t (sparse_format.h:21-33)."""
    raw = _read_exact(f, MIN_FILE_HDR_SZ)
    magic, major, minor, file_hdr_sz, chunk_hdr_sz, blk_sz, total_blks, total_chunks, csum = (
        struct.unpack("<IHHHHIIII", raw)
    )
    if magic != MAGIC:
        raise SparseError(f"bad sparse magic: {magic:#x}")
    if major != MAJOR_VERSION:
        raise SparseError(f"unsupported sparse major version {major}")
    if file_hdr_sz < MIN_FILE_HDR_SZ:
        raise SparseError(f"invalid sparse file_hdr_sz {file_hdr_sz}")
    if chunk_hdr_sz < MIN_CHUNK_HDR_SZ:
        raise SparseError(f"invalid sparse chunk_hdr_sz {chunk_hdr_sz}")
    if blk_sz == 0 or blk_sz % 4 != 0:
        raise SparseError(f"invalid sparse blk_sz {blk_sz}")
    if file_hdr_sz > MIN_FILE_HDR_SZ:
        _read_exact(f, file_hdr_sz - MIN_FILE_HDR_SZ)
    return SparseHeader(major, minor, file_hdr_sz, chunk_hdr_sz, blk_sz, total_blks, total_chunks, csum)


def _crc_zero(crc: int, n: int) -> int:
    zeros = b"\0" * min(n, COPY_CHUNK)
    rem = n
    while rem > 0:
        step = min(rem, len(zeros))
        crc = zlib.crc32(zeros[:step], crc) & 0xFFFFFFFF
        rem -= step
    return crc


def unsparse(src_path: str, dst_path: str) -> SparseHeader:
    """De-sparse an Android sparse image to dst_path, validating structure and CRC32."""
    os.makedirs(os.path.dirname(os.path.abspath(dst_path)), exist_ok=True)
    with open(src_path, "rb") as src:
        hdr = parse_header(src)
        extra_chunk_hdr = hdr.chunk_hdr_sz - MIN_CHUNK_HDR_SZ
        want_crc = hdr.image_checksum != 0
        crc = 0
        out_blks = 0

        with open(dst_path, "wb") as dst:
            dst.truncate(hdr.output_size)
            for idx in range(hdr.total_chunks):
                ch_raw = _read_exact(src, MIN_CHUNK_HDR_SZ)
                ctype, _res, chunk_sz, total_sz = struct.unpack("<HHII", ch_raw)
                if extra_chunk_hdr:
                    _read_exact(src, extra_chunk_hdr)
                if total_sz < hdr.chunk_hdr_sz:
                    raise SparseError(f"chunk {idx}: total_sz {total_sz} < chunk_hdr_sz {hdr.chunk_hdr_sz}")
                data_sz = total_sz - hdr.chunk_hdr_sz
                out_bytes = chunk_sz * hdr.blk_sz

                if ctype == CHUNK_TYPE_RAW:
                    if data_sz != out_bytes:
                        raise SparseError(f"chunk {idx}: RAW data_sz {data_sz} != {out_bytes}")
                    rem = data_sz
                    while rem > 0:
                        buf = _read_exact(src, min(rem, COPY_CHUNK))
                        dst.write(buf)
                        if want_crc:
                            crc = zlib.crc32(buf, crc) & 0xFFFFFFFF
                        rem -= len(buf)
                    out_blks += chunk_sz

                elif ctype == CHUNK_TYPE_FILL:
                    if data_sz != 4:
                        raise SparseError(f"chunk {idx}: FILL data_sz {data_sz} != 4")
                    fill_word = _read_exact(src, 4)
                    # Repeat 4-byte fill pattern in COPY_CHUNK-sized buffers
                    pattern = fill_word * (max(hdr.blk_sz, min(out_bytes, COPY_CHUNK)) // 4)
                    rem = out_bytes
                    while rem > 0:
                        step = min(rem, len(pattern))
                        piece = pattern[:step]
                        dst.write(piece)
                        if want_crc:
                            crc = zlib.crc32(piece, crc) & 0xFFFFFFFF
                        rem -= step
                    out_blks += chunk_sz

                elif ctype == CHUNK_TYPE_DONT_CARE:
                    if data_sz != 0:
                        raise SparseError(f"chunk {idx}: DONT_CARE data_sz {data_sz} != 0")
                    # Preserve sparse holes via seek; output already truncated to hdr.output_size.
                    dst.seek(out_bytes, os.SEEK_CUR)
                    if want_crc:
                        # sparse_format.h:31: CRC counts DONT_CARE as zero bytes.
                        crc = _crc_zero(crc, out_bytes)
                    out_blks += chunk_sz

                elif ctype == CHUNK_TYPE_CRC32:
                    if chunk_sz != 0 or data_sz != 4:
                        raise SparseError(f"chunk {idx}: CRC32 chunk_sz={chunk_sz} data_sz={data_sz}")
                    (expected_crc,) = struct.unpack("<I", _read_exact(src, 4))
                    if want_crc and crc != expected_crc:
                        raise SparseError(f"chunk {idx}: CRC32 {crc:#010x} != {expected_crc:#010x}")

                else:
                    raise SparseError(f"chunk {idx}: unknown sparse chunk type {ctype:#x}")

            if out_blks != hdr.total_blks:
                raise SparseError(f"wrote {out_blks} blocks, header declares {hdr.total_blks}")
            if hdr.image_checksum != 0 and crc != hdr.image_checksum:
                raise SparseError(f"image CRC32 {crc:#010x} != header {hdr.image_checksum:#010x}")
    return hdr
