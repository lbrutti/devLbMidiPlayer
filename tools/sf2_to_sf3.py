#!/usr/bin/env python3
"""
Convert a SoundFont 2 (.sf2) to SF3: the same SoundFont with each sample compressed as Ogg Vorbis.

FluidSynth (built with libsndfile) loads SF3 and decodes the samples once at load time.
SF3 layout, as FluidSynth reads it (src/sfloader/fluid_sffile.c, fluid_defsfont.c):
  - ifil version 3.x
  - a compressed sample has sampleType bit 0x10 (FLUID_SAMPLETYPE_OGG_VORBIS)
  - its shdr start/end are BYTE offsets of the Ogg stream in the smpl chunk, end exclusive
    (FluidSynth uses end - 1 as the last byte, like the last frame of an SF2 sample)
  - its loop points are in frames relative to the start of the decoded sample
  - uncompressed samples can be mixed in: start/end/loops in 16-bit frames of the smpl chunk,
    as in SF2. Short samples (single-cycle waveforms, clicks) are kept uncompressed: a lossy
    codec on a waveform looped thousands of times per second turns its error into a buzz,
    and they are tiny anyway.
  - sm24 (24-bit extension) is not used

Requirements: pip install soundfile numpy   (soundfile bundles libsndfile with Vorbis)

Usage: python3 tools/sf2_to_sf3.py in.sf2 out.sf3 [--quality 0.6]
"""
import argparse
import io
import struct
import sys

import numpy as np
import soundfile as sf

OGG_VORBIS = 0x10
ROM = 0x8000
SHDR_SIZE = 46
PCM_PADDING_FRAMES = 46  # zero frames after each uncompressed sample, as the SF2 spec requires


def read_chunks(data, start, end):
    """Yield (id, payload_start, payload_size) for consecutive RIFF chunks in data[start:end]."""
    pos = start
    while pos + 8 <= end:
        cid = data[pos:pos + 4]
        size = struct.unpack_from("<I", data, pos + 4)[0]
        yield cid, pos + 8, size
        pos += 8 + size + (size & 1)


def chunk(cid, payload):
    out = cid + struct.pack("<I", len(payload)) + payload
    return out + (b"\0" if len(payload) & 1 else b"")


def list_chunk(kind, payload):
    return chunk(b"LIST", kind + payload)


def encode_vorbis(frames, rate, quality):
    buf = io.BytesIO()
    # libsndfile: compression level 0 = best quality, 1 = smallest.
    with sf.SoundFile(buf, "w", samplerate=rate, channels=1, format="OGG", subtype="VORBIS",
                      compression_level=1.0 - quality) as f:
        f.write(frames)
    return buf.getvalue()


def convert(src, dst, quality, min_compressed_frames):
    data = open(src, "rb").read()
    if data[:4] != b"RIFF" or data[8:12] != b"sfbk":
        sys.exit("not a SoundFont 2 file")

    lists = {}
    for cid, p, size in read_chunks(data, 12, len(data)):
        if cid == b"LIST":
            lists[data[p:p + 4]] = (p + 4, p + size)

    info_start, info_end = lists[b"INFO"]
    sdta_start, sdta_end = lists[b"sdta"]
    pdta_start, pdta_end = lists[b"pdta"]

    smpl = next((p, s) for c, p, s in read_chunks(data, sdta_start, sdta_end) if c == b"smpl")
    pcm = np.frombuffer(data, dtype="<i2", count=smpl[1] // 2, offset=smpl[0])

    # INFO: same entries, version 3.1
    info = b""
    for cid, p, size in read_chunks(data, info_start, info_end):
        payload = struct.pack("<HH", 3, 1) if cid == b"ifil" else data[p:p + size]
        info += chunk(cid, payload)

    # Samples
    pdta = [(cid, bytearray(data[p:p + size])) for cid, p, size in read_chunks(data, pdta_start, pdta_end)]
    shdr = next(b for c, b in pdta if c == b"shdr")
    count = len(shdr) // SHDR_SIZE - 1  # last record is the EOS terminator
    records = []
    for i in range(count):
        o = i * SHDR_SIZE
        start, end, loop_start, loop_end = struct.unpack_from("<4I", shdr, o + 20)
        sample_type = struct.unpack_from("<H", shdr, o + 44)[0]
        if not (sample_type & ROM) and end > start:
            records.append((o, start, end, loop_start, loop_end, sample_type))

    # Uncompressed samples first, so their frame offsets stay 2-byte aligned.
    out = bytearray()
    placed = {}
    for o, start, end, loop_start, loop_end, sample_type in records:
        if end - start >= min_compressed_frames:
            continue
        if (start, end) not in placed:
            placed[(start, end)] = len(out) // 2
            out += pcm[start:end].tobytes() + bytes(2 * PCM_PADDING_FRAMES)
        new_start = placed[(start, end)]
        struct.pack_into("<4I", shdr, o + 20, new_start, new_start + end - start,
                         new_start + loop_start - start, new_start + loop_end - start)
    pcm_bytes = len(out)

    raw_bytes = 0
    rate_of = lambda o: struct.unpack_from("<I", shdr, o + 36)[0]
    for n, (o, start, end, loop_start, loop_end, sample_type) in enumerate(records):
        if end - start < min_compressed_frames:
            continue
        key = (start, end)
        if key not in placed:
            frames = pcm[start:end].astype(np.int16)
            raw_bytes += frames.nbytes
            ogg = encode_vorbis(frames, rate_of(o), quality)
            placed[key] = (len(out), len(ogg))
            out += ogg
        offset, length = placed[key]
        struct.pack_into("<4I", shdr, o + 20, offset, offset + length, loop_start - start, loop_end - start)
        struct.pack_into("<H", shdr, o + 44, sample_type | OGG_VORBIS)
        name = shdr[o:o + 20].split(b"\0")[0].decode("latin1")
        print(f"\r{n + 1}/{len(records)} {name:<20}", end="", file=sys.stderr)
    print(file=sys.stderr)
    # EOS terminator stays as in the source (all zero).
    # FluidSynth rejects uncompressed samples unless the smpl chunk holds whole 16-bit frames.
    if len(out) % 2:
        out += b"\0"

    body = (b"sfbk"
            + list_chunk(b"INFO", info)
            + list_chunk(b"sdta", chunk(b"smpl", bytes(out)))
            + list_chunk(b"pdta", b"".join(chunk(c, bytes(b)) for c, b in pdta)))
    with open(dst, "wb") as f:
        f.write(chunk(b"RIFF", body))
    print(f"{count} samples: {raw_bytes / 1e6:.1f} MB PCM -> {(len(out) - pcm_bytes) / 1e6:.1f} MB Vorbis "
          f"(quality {quality}), {pcm_bytes / 1e6:.2f} MB kept uncompressed", file=sys.stderr)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("src")
    ap.add_argument("dst")
    ap.add_argument("--quality", type=float, default=0.6, help="Vorbis quality 0..1 (default 0.6)")
    ap.add_argument("--min-compressed-frames", type=int, default=2048,
                    help="samples shorter than this stay uncompressed (default 2048)")
    a = ap.parse_args()
    convert(a.src, a.dst, a.quality, a.min_compressed_frames)
