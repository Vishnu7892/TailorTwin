"""Download real Amazon BodyM silhouette datasets (CC BY-NC 4.0) from official S3 bucket."""
import csv
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import threading
import requests
from requests.adapters import HTTPAdapter

BASE_URL = "https://amazon-bodym.s3.amazonaws.com"
DATA_DIR = Path(__file__).resolve().parent / "data"
_tls = threading.local()


def _session() -> requests.Session:
    sess = getattr(_tls, "sess", None)
    if sess is None:
        sess = requests.Session()
        sess.mount("https://", HTTPAdapter(pool_connections=32, pool_maxsize=32))
        _tls.sess = sess
    return sess


def download_one(url: str, dest: Path) -> bool:
    if dest.exists() and dest.stat().st_size > 100:
        return True
    dest.parent.mkdir(parents=True, exist_ok=True)
    sess = _session()
    for _ in range(3):
        try:
            r = sess.get(url, timeout=15)
            if r.status_code == 200 and len(r.content) > 100:
                dest.write_bytes(r.content)
                return True
        except Exception:
            pass
    return False


def download_split(split: str) -> dict:
    split_dir = DATA_DIR / split
    for csv_name in ("hwg_metadata.csv", "measurements.csv", "subject_to_photo_map.csv"):
        download_one(f"{BASE_URL}/{split}/{csv_name}", split_dir / csv_name)

    photo_ids = set()
    with open(split_dir / "subject_to_photo_map.csv", newline="", encoding="utf-8") as f:
        for row in csv.DictReader(f):
            pid = row["photo_id"].strip()
            if pid:
                photo_ids.add(pid)

    tasks = []
    for pid in sorted(photo_ids):
        tasks.append((f"{BASE_URL}/{split}/mask/{pid}.png", split_dir / "mask" / f"{pid}.png"))
        tasks.append((f"{BASE_URL}/{split}/mask_left/{pid}.png", split_dir / "mask_left" / f"{pid}.png"))

    ok = 0
    fail = 0
    with ThreadPoolExecutor(max_workers=24) as pool:
        futures = [pool.submit(download_one, url, dest) for url, dest in tasks]
        for fut in as_completed(futures):
            if fut.result():
                ok += 1
            else:
                fail += 1
    return {"split": split, "photo_pairs": len(photo_ids), "files_ok": ok, "files_failed": fail}


if __name__ == "__main__":
    for sp in ("testA", "testB", "train"):
        stats = download_split(sp)
        print(stats, flush=True)
