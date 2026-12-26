#!/usr/bin/env python3
"""Generate local PCM voice clips for OpenCalc-with-Voice.

Voice: Microsoft Edge TTS ``zh-CN-XiaoxiaoNeural``.
Output: 16 kHz, 16-bit signed little-endian, mono PCM clips under
``app/src/main/assets/voice/rate{0..5}/tXX.pcm`` (6 speech rates x 79 clips = 474).

The generated assets are bundled into the APK; the Android app never touches the
network at runtime (playback is done locally with AudioTrack).

Usage:
    python tools/generate_voice_clips.py
    python tools/generate_voice_clips.py --force --jobs 4
    python tools/generate_voice_clips.py --only-rate 2
    python tools/generate_voice_clips.py --check
"""

from __future__ import annotations

import argparse
import asyncio
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

VOICE = "zh-CN-XiaoxiaoNeural"
SAMPLE_RATE = 16000
CHANNELS = 1
SAMPLE_WIDTH = 2  # 16-bit PCM
GAP_MS = 8

# 79 tokens, index + 1 == clip id (t01..t79). Keep in sync with NumberSpeaker.kt.
TOKENS: list[tuple[str, str]] = [
    ("零", "t01"),
    ("一", "t02"),
    ("二", "t03"),
    ("三", "t04"),
    ("四", "t05"),
    ("五", "t06"),
    ("六", "t07"),
    ("七", "t08"),
    ("八", "t09"),
    ("九", "t10"),
    ("十", "t11"),
    ("百", "t12"),
    ("千", "t13"),
    ("万", "t14"),
    ("亿", "t15"),
    ("点", "t16"),
    ("负", "t17"),
    ("乘", "t18"),
    ("以", "t19"),
    ("的", "t20"),
    ("次", "t21"),
    ("方", "t22"),
    ("等", "t23"),
    ("于", "t24"),
    ("清", "t25"),
    ("空", "t26"),
    ("错", "t27"),
    ("误", "t28"),
    ("除", "t29"),
    ("数", "t30"),
    ("不", "t31"),
    ("能", "t32"),
    ("为", "t33"),
    ("语", "t34"),
    ("法", "t35"),
    ("定", "t36"),
    ("义", "t37"),
    ("域", "t38"),
    ("超", "t39"),
    ("出", "t40"),
    ("范", "t41"),
    ("围", "t42"),
    ("无", "t43"),
    ("效", "t44"),
    ("计", "t45"),
    ("算", "t46"),
    ("结", "t47"),
    ("果", "t48"),
    ("值", "t49"),
    ("加", "t50"),
    ("减", "t51"),
    ("分", "t52"),
    ("号", "t53"),
    ("阶", "t54"),
    ("根", "t55"),
    ("平", "t56"),
    ("归", "t57"),
    ("左", "t58"),
    ("右", "t59"),
    ("括", "t60"),
    ("左括号", "t61"),
    ("右括号", "t62"),
    ("百分号", "t63"),
    ("除以", "t64"),
    ("次方", "t65"),
    ("平方", "t66"),
    ("阶乘", "t67"),
    ("根号", "t68"),
    ("等于", "t69"),
    ("归零", "t70"),
    ("清空", "t71"),
    ("语法错误", "t72"),
    ("定义域错误", "t73"),
    ("无效结果", "t74"),
    ("数值超出范围", "t75"),
    ("除数不能为零", "t76"),
    ("乘以", "t77"),
    ("乘以十的", "t78"),
    ("删除", "t79"),
]

# Preset index 0..5 -> (label, edge-tts rate string). Keep in sync with SpeechRatePreference.kt.
RATES: list[tuple[str, str]] = [
    ("0.6", "-40%"),
    ("0.8", "-20%"),
    ("1.0", "+0%"),
    ("1.25", "+25%"),
    ("1.5", "+50%"),
    ("2.0", "+100%"),
]

# Trim leading/trailing silence, then resample to 16 kHz mono 16-bit PCM.
FILTER = (
    "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.003,"
    "areverse,"
    "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.003,"
    "areverse,"
    f"aresample={SAMPLE_RATE}"
)


def repo_root() -> Path:
    return Path(__file__).resolve().parent.parent


def default_out() -> Path:
    return repo_root() / "app" / "src" / "main" / "assets" / "voice"


def ffmpeg_to_pcm(mp3: Path, pcm: Path) -> None:
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg not found in PATH")
    cmd = [
        ffmpeg, "-hide_banner", "-loglevel", "error", "-y",
        "-i", str(mp3),
        "-af", FILTER,
        "-ac", str(CHANNELS),
        "-ar", str(SAMPLE_RATE),
        "-f", "s16le", "-acodec", "pcm_s16le",
        str(pcm),
    ]
    subprocess.run(cmd, check=True, capture_output=True)
    if pcm.stat().st_size == 0:
        raise RuntimeError(f"ffmpeg produced empty pcm for {mp3.name}")


async def synth_one(text: str, rate: str, mp3: Path, pcm: Path, sem: asyncio.Semaphore, retries: int = 4) -> None:
    import edge_tts

    async with sem:
        if pcm.exists() and pcm.stat().st_size > 0:
            return
        last_err: Exception | None = None
        for attempt in range(1, retries + 1):
            try:
                if not mp3.exists() or mp3.stat().st_size == 0:
                    communicate = edge_tts.Communicate(text, VOICE, rate=rate)
                    await asyncio.wait_for(communicate.save(str(mp3)), timeout=60)
                ffmpeg_to_pcm(mp3, pcm)
                return
            except Exception as exc:  # noqa: BLE001 - retry on any network/codec failure
                last_err = exc
                try:
                    if mp3.exists() and mp3.stat().st_size == 0:
                        mp3.unlink()
                except OSError:
                    pass
                if attempt < retries:
                    await asyncio.sleep(1.5 * attempt)
        raise RuntimeError(f"failed to synthesize '{text}' rate={rate}: {last_err}")


async def run(args: argparse.Namespace) -> int:
    out_dir: Path = Path(args.out).resolve()
    cache_dir: Path = Path(args.cache).resolve() if args.cache else Path(tempfile.gettempdir()) / "opencalc_voice_cache"
    cache_dir.mkdir(parents=True, exist_ok=True)

    rate_indices = [args.only_rate] if args.only_rate is not None else list(range(len(RATES)))

    if args.check:
        missing = []
        for ri in rate_indices:
            for text, clip in TOKENS:
                p = out_dir / f"rate{ri}" / f"{clip}.pcm"
                if not p.exists() or p.stat().st_size == 0:
                    missing.append(str(p))
        total = len(rate_indices) * len(TOKENS)
        print(f"expected {total} clips, missing {len(missing)}")
        for m in missing[:20]:
            print("  missing:", m)
        return 1 if missing else 0

    sem = asyncio.Semaphore(args.jobs)
    tasks = []
    total = len(rate_indices) * len(TOKENS)
    done = 0
    for ri in rate_indices:
        label, rate_str = RATES[ri]
        rate_dir = out_dir / f"rate{ri}"
        rate_dir.mkdir(parents=True, exist_ok=True)
        cache_rate = cache_dir / f"rate{ri}"
        cache_rate.mkdir(parents=True, exist_ok=True)
        for text, clip in TOKENS:
            pcm = rate_dir / f"{clip}.pcm"
            mp3 = cache_rate / f"{clip}.mp3"
            if pcm.exists() and pcm.stat().st_size > 0 and not args.force:
                done += 1
                continue
            tasks.append((ri, label, rate_str, text, clip, mp3, pcm))

    if not tasks:
        print(f"all {total} clips already present in {out_dir}")
    else:
        print(f"synthesizing {len(tasks)} clips ({len(rate_indices)} rate(s) x {len(TOKENS)} tokens) -> {out_dir}")

        async def worker(item):
            nonlocal done
            ri, label, rate_str, text, clip, mp3, pcm = item
            await synth_one(text, rate_str, mp3, pcm, sem)
            done += 1
            if done % 10 == 0 or done == total:
                print(f"  progress {done}/{total} (rate{ri} {label}x '{text}')", flush=True)

        await asyncio.gather(*(worker(t) for t in tasks))

    manifest = {
        "voice": VOICE,
        "generator": "tools/generate_voice_clips.py",
        "format": {"container": "raw pcm_s16le", "sampleRate": SAMPLE_RATE, "channels": CHANNELS, "bits": 16},
        "gapMs": GAP_MS,
        "rates": [
            {"preset": i, "speed": label, "dir": f"rate{i}", "edgeRate": rate_str}
            for i, (label, rate_str) in enumerate(RATES)
        ],
        "tokens": [{"id": i + 1, "file": f"{clip}.pcm", "text": text} for i, (text, clip) in enumerate(TOKENS)],
    }
    (out_dir / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    # Final verification
    missing = []
    total_bytes = 0
    for ri in range(len(RATES)):
        for _, clip in TOKENS:
            p = out_dir / f"rate{ri}" / f"{clip}.pcm"
            if not p.exists() or p.stat().st_size == 0:
                missing.append(p)
            else:
                total_bytes += p.stat().st_size
    print(f"done: {len(RATES) * len(TOKENS) - len(missing)}/{len(RATES) * len(TOKENS)} clips, {total_bytes / 1024:.1f} KiB")
    if missing:
        print(f"WARNING: {len(missing)} clips missing")
        return 1
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate PCM voice clips with edge-tts + ffmpeg")
    parser.add_argument("--out", default=str(default_out()), help="output assets/voice directory")
    parser.add_argument("--cache", default="", help="cache directory for intermediate mp3 files")
    parser.add_argument("--jobs", type=int, default=4, help="concurrent synthesis jobs")
    parser.add_argument("--force", action="store_true", help="regenerate existing clips")
    parser.add_argument("--only-rate", type=int, choices=range(len(RATES)), default=None, help="only build one rate preset")
    parser.add_argument("--check", action="store_true", help="only verify that all clips exist")
    args = parser.parse_args()
    return asyncio.run(run(args))


if __name__ == "__main__":
    sys.exit(main())
