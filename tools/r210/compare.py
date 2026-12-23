"""Compare the deployed Java graph with the frozen Python runtime, without copying datasets to Android."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile

import numpy as np
import torch

ROOT = Path(__file__).resolve().parents[2]
FLAGS = "outside weak mismatch models set rare uncertain too_many none amount new_grid repeats_changed".split()


def bitset(row):
    return int(np.asarray(row, dtype=int) @ (1 << np.arange(len(row))))


def check_raw(runtime, root, temp, java):
    """Compare every admitted raw export against the original fixed-grid signal, before inference."""
    folder = root / "work/r210"
    samples = json.loads((folder / "cases.json").read_text())
    signals = np.load(folder / "raw.npy", mmap_mode="r")
    rows = [(folder / "source" / source, s["device"], index)
            for s in samples for source, index in zip(s["sources"], s["indices"])]
    paths = "".join(str(path) + "\n" for path, _, _ in rows)
    run = subprocess.run([java, "-Xmx256m", "-cp", str(temp), "com.gttcgf.nanoscan.r210.ParityRunner", "--raw"],
                         cwd=ROOT, input=paths, capture_output=True, encoding="utf-8", check=True)
    parsed = run.stdout.splitlines()
    if len(parsed) != len(rows):
        raise SystemExit("Incomplete raw scan check")
    for i, ((_, mode, index), row) in enumerate(zip(rows, parsed)):
        actual, digest, grid, repeats = row.split(",")
        expected = hashlib.sha256(signals[index].astype("<f4").tobytes()).hexdigest()
        if actual != mode or digest != expected or grid not in runtime.config(mode, "fast")["grids"] or repeats != "6":
            raise SystemExit(f"Raw acquisition mismatch at row {i}")
    print(f"Matched all {len(rows)} raw scans (mode, grid, repeats and resampled SHA-256)", flush=True)


def reference(optical, cfg, mask):
    from nir.api import rounded
    from nir.handheld import stack

    result = optical.predict(cfg, mask)
    # NanoScan intentionally retains quantitative references on uneven fabric.
    # Only lift the high-gap withholding rule. All flags and probabilities stay.
    if np.any(result["point_gap"] > 72):
        result["quantified"] = result["shown"].copy()
        result = stack.quantities(result, optical.regress)
    rows = []
    for i in range(len(result["valid"])):
        flags = bitset([result["warn_" + k][i] if "warn_" + k in result else False for k in FLAGS])
        shown = result["shown"][i]
        closed = int(result["valid"][i] or mask is not None)
        p, q = result["p"][i], result["q"][i]
        display = np.zeros_like(q, dtype=float)
        order = np.argsort(-q - p * 1.e-7, kind="stable")
        ids = order[shown[order]]
        display[ids] = rounded(q[ids], closed)
        rows.append([bitset(shown), bitset(result["sure"][i]), flags, closed, result["outside"][i],
                     result["point_gap"][i], result["model_gap"][i], *(p * shown)[:9], *q[:9], *display[:9]])
    return rows


def check(runtime, path, limit, temp, java):
    z = np.load(path)
    samples = []
    expected = []
    for mid, mode in enumerate(("column", "hadamard")):
        cfg = runtime.config(mode, "fast")
        idx = np.flatnonzero(z["mode"] == mode)[:limit]
        for start in range(0, len(idx), 128):
            sel = idx[start:start+128]
            mask = z["y"][sel] > 0
            group = [z["x"][z["case"] == j] for j in sel]
            x = np.concatenate(group)
            case = np.repeat(np.arange(len(sel)), list(map(len, group)))
            combined = runtime.optical(x, case, mode, "fast")
            single = runtime.optical(x, np.arange(len(x)), mode, "fast")
            for given in (False, True) if path.stem != "novel" else (False,):
                main = reference(combined, cfg, mask if given else None)
                points = reference(single, cfg, mask[case] if given else None)
                for i, scans in enumerate(group):
                    samples.append((mid, scans, bitset(mask[i]) if given else 0))
                    expected.append(main[i])
                    if len(scans) > 1:
                        expected.extend(points[j] for j in np.flatnonzero(case == i))
        print(path.stem, mode, "Python samples:", len(idx), flush=True)
    data = temp / "inputs.bin"
    with data.open("wb") as f:
        f.write(struct.pack(">i", len(samples)))
        for mid, scans, mask in samples:
            f.write(struct.pack(">iii", mid, len(scans), mask))
            f.write(scans.astype(">f4").tobytes())
    with (temp / "actual.csv").open("wb") as f:
        subprocess.run([java, "-Xmx256m", "-cp", str(temp), "com.gttcgf.nanoscan.r210.ParityRunner", str(data)],
                       cwd=ROOT, stdout=f, check=True)
    actual = np.loadtxt(temp / "actual.csv", delimiter=",", ndmin=2)
    expected = np.asarray(expected)
    assert actual.shape == expected.shape and np.isfinite(actual).all()
    diff = np.abs(actual - expected)
    stats = dict(reports=len(diff), samples=len(samples), over72=int((expected[:, 5] > 72).sum()),
                 decisions_different=int((diff[:, :4] != 0).any(1).sum()),
                 displays_different=int((diff[:, 25:] > 1e-7).any(1).sum()),
                 max_domain=float(diff[:, 4].max()), max_gap_pp=float(diff[:, 5:7].max()),
                 max_confidence=float(diff[:, 7:16].max()), max_amount_pp=float(diff[:, 16:25].max()),
                 p99_amount_pp=float(np.percentile(diff[:, 16:25].max(1), 99)))
    print(path.stem, json.dumps(stats), flush=True)
    return stats


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--research", type=Path, required=True)
    ap.add_argument("--limit", type=int, help="maximum sample groups per mode")
    ap.add_argument("--raw", action="store_true", help="also verify all accepted CSVs in work/r210/source")
    ap.add_argument("--sets", nargs="+", default=["test", "novel"], choices=["test", "cal", "novel"])
    args = ap.parse_args()
    root = args.research.resolve()
    sys.path.insert(0, str(root))
    from nir.handheld.runtime import Runtime, verify
    verify(code=True)
    runtime = Runtime()
    torch.set_num_threads(4)
    jdk = Path(os.environ["JAVA_HOME"]) / "bin"
    package = ROOT / "app/src/main/java/com/gttcgf/nanoscan/r210"
    with tempfile.TemporaryDirectory(prefix="nanoscan-") as tmp:
        temp = Path(tmp)
        subprocess.run([str(jdk / "javac"), "--release", "8", "-encoding", "UTF-8", "-d", str(temp),
                        *map(str, package.glob("*.java")), str(ROOT / "tools/r210/ParityRunner.java")], check=True)
        if args.raw:
            check_raw(runtime, root, temp, str(jdk / "java"))
        for name in args.sets:
            stats = check(runtime, root / "work/r210" / (name + ".npz"), args.limit, temp, str(jdk / "java"))
            if stats["decisions_different"] or stats["max_confidence"] > 0.001 or stats["max_amount_pp"] > .01:
                raise SystemExit("Parity tolerances exceeded")


if __name__ == "__main__":
    main()
