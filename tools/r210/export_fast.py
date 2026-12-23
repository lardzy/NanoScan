"""Rebuild the offline Android assets using the frozen research checkout.

Only the two R210 fast routes are exported. No training CSVs, sample IDs,
absolute reference compositions, TabICL weights or development splits.
"""
import argparse
import hashlib
import json
from pathlib import Path
import struct

import numpy as np
from scipy.signal import savgol_filter
import torch

PIN = "cbfbecebedaf098c58e3b048b425a3fdb853690b7222fda7cfdae8b530eb170b"
MODES = ("column", "hadamard")
GROUPS = ["shared", "multi", "resmlp", "batchkernel", "kernel", "transfer", "both",
          "localplain", "localdetail"]
VIEWS = {"std": "snv,d7,s9", "spec": "raw,snv,d9,s11", "combo": "snv,d7,s9,d13,s15,detrend"}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


class Table:
    """ASCII key, type, count (network order), little-endian contiguous data."""
    def __init__(self):
        self.items = {}

    def add(self, key, data, kind="d"):
        if key in self.items or kind not in ("d", "f"):
            raise ValueError(key)
        v = np.asarray(data, dtype="<" + kind)
        if not v.size or not np.isfinite(v).all():
            raise ValueError("Invalid tensor " + key)
        self.items[key] = (kind, v)

    def save(self, path):
        with path.open("wb") as f:
            f.write(b"R210\x00\x01")
            for key, (kind, v) in sorted(self.items.items()):
                f.write(struct.pack(">H", len(key)) + key.encode("ascii"))
                f.write(struct.pack(">cI", kind.encode("ascii"), v.size))
                f.write(v.tobytes(order="C"))
            f.write(b"\x00\x00")
        return digest(path)


def calibration(table, meta, cfg):
    prefix = cfg["mode"] + "."
    meta[prefix + "grids"] = ",".join(cfg["grids"])
    for k in ("limited", "low", "high"):
        table.add(prefix + k, cfg["grades"][k][:9])
    table.add(prefix + "support", cfg["support_cal"][:9])
    for kind in ("single_", ""):
        name = prefix + ("one." if kind else "many.")
        for j, item in enumerate(cfg[kind + "calibration"][:9]):
            key = name + str(j)
            method = item["method"]
            if method == "logistic":
                table.add(key, [item["scale"], item["offset"]])
            elif method == "isotonic":
                table.add(key + ".x", item["x"])
                table.add(key + ".y", item["y"])
            elif method != "raw":
                raise ValueError(method)
        for role, bands in cfg[kind + "error_bands"].items():
            table.add(name + role, [[b["p90"] if b["p90"] is not None else -1, b["n"]]
                                    for b in bands[:9]])


def export(root, out):
    base = root / "artifacts" / "NIRQ-R210-1.0"
    if digest(base / "manifest.json") != PIN:
        raise ValueError("Review the new release before changing the pinned manifest")
    manifest = json.loads((base / "manifest.json").read_text())

    def source(name):
        path = base / name
        if digest(path) != manifest["files"][name]:
            raise ValueError("Checksum mismatch: " + name)
        return path

    routes = json.loads(source("routes.json").read_text())
    cfg = routes["column_fast"]
    meta = {"version": cfg["version"], "source": PIN, "fibers": ",".join(manifest["fibers"]),
            "groups": ",".join(GROUPS)}
    neural, reference = Table(), Table()
    for mode in MODES:
        other = routes[mode + "_fast"]
        for field in ("experts", "guard", "classifier", "regressor", "pool", "domain"):
            if cfg[field] != other[field]:
                raise ValueError(field)
        calibration(neural, meta, other)
    if (cfg["pool"] != "mean" or cfg["domain"] != "joint" or cfg["classifier"]["ranked"]
            or cfg["regressor"]["detail"] != "fiber" or GROUPS != cfg["classifier"]["names"]
            or GROUPS != cfg["regressor"]["base"]["names"]):
        raise ValueError("Unsupported fusion architecture")
    for key in ("base", "bias", "local"):
        neural.add("id." + key, cfg["classifier"][key])
    neural.add("reg.weights", cfg["regressor"]["base"]["weights"])
    neural.add("reg.coef", cfg["regressor"]["coef"])
    for key, value in cfg["guard"].items():
        neural.add("guard." + key, value)
    # SG mode='interp' has a fixed linear operator at each edge. The middle
    # row is also the convolution for every interior point.
    for key in ("d7", "d9", "d13", "s9", "s11", "s13", "s15"):
        n = int(key[1:])
        op = savgol_filter(np.eye(n), n, 3, deriv=1 if key[0] == "d" else 2, axis=-1)
        neural.add("sg." + key, op.T)
    t = np.linspace(-1, 1, 224)
    neural.add("qr", np.linalg.qr(np.stack([t**i for i in range(3)], 1))[0], "f")

    for group in GROUPS:
        entries = cfg["experts"][group]
        if entries[0]["kind"] in ("kernel", "local"):
            with np.load(source(entries[0]["file"])) as z:
                prefix = group + "."
                meta[prefix + "channels"] = ",".join(z["keys"])
                for key in z["keys"]:
                    for suffix in ("_center", "_rot"):
                        reference.add(prefix + key + suffix, z[key + suffix])
                for key in ("width", "ref", "prior", "coeff"):
                    reference.add(prefix + key, z[key])
                local = "" if group == "kernel" else "loc_"
                for key in ("beta", "rho"):
                    reference.add(prefix + key, z[local + key])
                if local:
                    reference.add(prefix + "bias", z["loc_bias"])
                # The conditional and KNN heads require membership only.
                reference.add(prefix + "mask", (z["yref"] > 0) @ (1 << np.arange(12)), "f")
            continue
        for ix, entry in enumerate(entries):
            ck = torch.load(source(entry["file"]), map_location="cpu", weights_only=True)
            if ck["names"][:9] != manifest["fibers"]:
                raise ValueError("Unexpected class order")
            if group == "batchkernel":
                prefix = group + "."
                meta[prefix + "channels"] = ",".join(ck["channels"])
                for k, v in ck["projection"].items():
                    neural.add(prefix + k, v.numpy())
                for k, v in ck["weights"].items():
                    if k in ("read.w", "delta.w"):
                        v = v.transpose(1, 2)
                    neural.add(prefix + k, v.numpy(), "f")
            else:
                prefix = f"{group}.{ix}."
                meta[group + ".channels"] = VIEWS[ck["view"]]
                meta[group + ".start"] = str(ck["start"])
                if ck["stride"] != 1 or len(entries) != 3:
                    raise ValueError(group)
                for k in ("mu", "sd"):
                    neural.add(prefix + k, ck[k].numpy(), "f")
                for k, v in ck["state"].items():
                    if not k.endswith("num_batches_tracked"):
                        neural.add(prefix + k, v.numpy(), "f")
    with np.load(source("risk.npz")) as z:
        for key in z.files:
            if key != "method":
                reference.add("risk." + key, z[key], "f" if key.endswith("_lib") else "d")
    out.mkdir(exist_ok=True, parents=True)
    for name, table in (("neural.nirq", neural), ("reference.nirq", reference)):
        meta[name] = table.save(out / name)
        print(name, (out / name).stat().st_size, meta[name])
    (out / "model.properties").write_bytes(
        "".join(f"{k}={v}\n" for k, v in sorted(meta.items())).encode("utf-8"))
    examples = out / "examples"
    examples.mkdir(exist_ok=True)
    for mode in MODES:
        for i in (1, 2):
            file = f"{mode}-0{i}.csv"
            data = (root / "examples" / "r210" / file).read_bytes().replace(b"\r\n", b"\n")
            (examples / file).write_bytes(data)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--research", required=True, type=Path)
    ap.add_argument("--out", type=Path,
                    default=Path(__file__).resolve().parents[2] / "app/src/main/assets/r210")
    args = ap.parse_args()
    export(args.research.resolve(), args.out)
