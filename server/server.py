#!/usr/bin/env python3
"""
Theft Alert community report server. Python standard library only, one SQLite file.

  POST /report     {"url": "...", "verdict": "phish"|"safe", "device": "<random install id>"}
  GET  /blocklist?since=<unix seconds>  ->  {"entries": [{"key","kind"}...], "now": <unix seconds>}
  GET  /health

Abuse protection: a link (or website) only goes on the shared blocklist once at least
CONFIRM_THRESHOLD different installs report it, and phishing reports clearly outnumber
"it's safe" reports. Big well-known domains (google.com, whatsapp.com ...) can never be
blocked as a whole site. Each install can send at most DAILY_LIMIT reports per day.

Run:  python3 server.py            (listens on 0.0.0.0:8080, env PORT / DB_PATH / CONFIRM_THRESHOLD)
Put it behind HTTPS (e.g. Cloud Run, Fly.io, Render, or nginx + Let's Encrypt).
"""
import json
import os
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

DB_PATH = os.environ.get("DB_PATH", "reports.db")
PORT = int(os.environ.get("PORT", "8080"))
CONFIRM_THRESHOLD = int(os.environ.get("CONFIRM_THRESHOLD", "3"))
DAILY_LIMIT = int(os.environ.get("DAILY_LIMIT", "50"))

# Same list as UrlNormalizer.SHARED_HOSTS in the app: never block these whole hosts.
SHARED_HOSTS = {
    "docs.google.com", "drive.google.com", "sites.google.com", "forms.gle", "goo.gl",
    "dropbox.com", "www.dropbox.com", "onedrive.live.com", "1drv.ms",
    "bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "shorturl.at", "tiny.cc",
    "wa.me", "t.me", "linktr.ee", "github.com", "medium.com",
}
# Well-known sites: individual links can be reported, but never the whole website.
PROTECTED_DOMAINS = {
    "google.com", "youtube.com", "whatsapp.com", "facebook.com", "instagram.com", "apple.com",
    "microsoft.com", "live.com", "amazon.com", "amazon.in", "flipkart.com", "paypal.com",
    "netflix.com", "linkedin.com", "twitter.com", "x.com", "wikipedia.org", "github.com",
    "sbi.co.in", "onlinesbi.sbi", "hdfcbank.com", "icicibank.com", "axisbank.com", "paytm.com",
    "phonepe.com", "gov.in", "nic.in",
}

_lock = threading.Lock()


def db():
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.executescript("""
        CREATE TABLE IF NOT EXISTS reports(
            key TEXT NOT NULL, kind TEXT NOT NULL, device TEXT NOT NULL,
            verdict TEXT NOT NULL, ts INTEGER NOT NULL,
            UNIQUE(key, kind, device));
        CREATE TABLE IF NOT EXISTS confirmed(
            key TEXT NOT NULL, kind TEXT NOT NULL, at INTEGER NOT NULL,
            PRIMARY KEY(key, kind));
        CREATE INDEX IF NOT EXISTS confirmed_at ON confirmed(at);
        CREATE INDEX IF NOT EXISTS reports_device ON reports(device, ts);
    """)
    return conn


CONN = db()


def host_of(url):
    if "://" not in url:
        url = "http://" + url
    host = (urlsplit(url).hostname or "").lower().rstrip(".")
    return host[4:] if host.startswith("www.") else host


def normalize(url):
    if "://" not in url:
        url = "http://" + url
    return host_of(url) + urlsplit(url).path.rstrip("/").lower()


def registrable(host):
    labels = [l for l in host.split(".") if l]
    if len(labels) <= 2:
        return host
    two_part = len(labels[-1]) == 2 and labels[-2] in {"co", "com", "net", "org", "gov", "ac", "edu", "gen", "firm", "ind"}
    return ".".join(labels[-3:] if two_part else labels[-2:])


def is_protected(host):
    return any(host == d or host.endswith("." + d) for d in PROTECTED_DOMAINS)


def record_report(url, verdict, device):
    host = host_of(url)
    if not host or "." not in host or verdict not in ("phish", "safe") or not device:
        return 400, {"error": "bad request"}
    now = int(time.time())
    with _lock:
        cur = CONN.cursor()
        sent_today = cur.execute(
            "SELECT COUNT(*) FROM reports WHERE device=? AND ts>?", (device, now - 86400)).fetchone()[0]
        if sent_today >= DAILY_LIMIT:
            return 429, {"error": "too many reports today"}

        targets = [(normalize(url), "url")]
        if host not in SHARED_HOSTS and not is_protected(host):
            targets.append((host, "host"))

        newly_confirmed = []
        for key, kind in targets:
            cur.execute(
                "INSERT INTO reports(key, kind, device, verdict, ts) VALUES(?,?,?,?,?) "
                "ON CONFLICT(key, kind, device) DO UPDATE SET verdict=excluded.verdict, ts=excluded.ts",
                (key, kind, device, verdict, now))
            phish, safe = cur.execute(
                "SELECT SUM(verdict='phish'), SUM(verdict='safe') FROM reports WHERE key=? AND kind=?",
                (key, kind)).fetchone()
            phish, safe = phish or 0, safe or 0
            if phish >= CONFIRM_THRESHOLD and phish > 2 * safe:
                if cur.execute("INSERT OR IGNORE INTO confirmed(key, kind, at) VALUES(?,?,?)", (key, kind, now)).rowcount:
                    newly_confirmed.append({"key": key, "kind": kind})
        CONN.commit()
    return 200, {"ok": True, "confirmed": newly_confirmed}


def blocklist_since(since):
    rows = CONN.execute(
        "SELECT key, kind FROM confirmed WHERE at >= ? ORDER BY at LIMIT 50000", (since,)).fetchall()  # >= : re-sending a few is harmless, missing one isn't
    return {"entries": [{"key": k, "kind": t} for k, t in rows], "now": int(time.time())}


class Handler(BaseHTTPRequestHandler):
    def _send(self, code, obj):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parts = urlsplit(self.path)
        if parts.path == "/health":
            return self._send(200, {"ok": True})
        if parts.path == "/blocklist":
            try:
                since = int(parse_qs(parts.query).get("since", ["0"])[0])
            except ValueError:
                since = 0
            return self._send(200, blocklist_since(since))
        self._send(404, {"error": "not found"})

    def do_POST(self):
        if urlsplit(self.path).path != "/report":
            return self._send(404, {"error": "not found"})
        try:
            length = min(int(self.headers.get("Content-Length", 0)), 8192)
            data = json.loads(self.rfile.read(length) or b"{}")
            url = str(data.get("url", ""))[:2048]
            verdict = str(data.get("verdict", "phish"))
            device = str(data.get("device", ""))[:64]
        except (ValueError, TypeError):
            return self._send(400, {"error": "bad json"})
        code, obj = record_report(url, verdict, device)
        self._send(code, obj)

    def log_message(self, *args):  # don't log request lines (they'd contain nothing private, but keep it quiet)
        pass


if __name__ == "__main__":
    print(f"Theft Alert report server on :{PORT}  (db={DB_PATH}, confirm after {CONFIRM_THRESHOLD} users)")
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
